package dev.antigravity.classevivaexpressive.wear.delivery.phone

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.google.android.gms.tasks.Task
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.transfer.FluidTransferRequest
import dev.antigravity.fluidengine.transfer.FluidTransfers
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Un orologio collegato, come lo dice il Data Layer. */
internal data class WatchNode(val id: String, val name: String, val nearby: Boolean)

/**
 * Il Data Layer visto dalla consegna dal telefono. Ogni metodo lancia se non riesce (chi chiama lo assorbe). Separato
 * per provare la macchina a stati senza Play services.
 */
internal interface PhoneWearPort {
  suspend fun connectedNodes(): List<WatchNode>

  suspend fun capableNodes(capability: String): List<WatchNode>

  suspend fun send(nodeId: String, path: String, data: ByteArray)

  /**
   * Manda [file] all'orologio [nodeId] su un canale nuovo, all'indirizzo [path]. Null se l'orologio l'ha avuto tutto,
   * se no la parola del guasto (`send-timeout`, `transfer-interrupted`).
   */
  suspend fun sendFile(nodeId: String, path: String, file: File, sizeBytes: Long, onProgress: (Float) -> Unit): String?
}

/** La coda dei download (quella di `engine-transfer`). */
internal interface WatchDownloadQueue {
  val items: Flow<List<FluidTransferItem>>

  fun enqueue(request: FluidTransferRequest)

  fun remove(id: String)

  fun retry(id: String)
}

/** Il lavoro che manda l'APK all'orologio ([WatchApkSendWorker]). */
internal interface WatchSendScheduler {
  /** Mette in coda l'invio a [nodeId]; [replace] toglie quello di prima (un'altra build o un altro orologio). */
  fun schedule(nodeId: String, replace: Boolean)

  fun cancel()
}

internal class FluidTransfersQueue(private val transfers: FluidTransfers) : WatchDownloadQueue {
  override val items: Flow<List<FluidTransferItem>> get() = transfers.items

  override fun enqueue(request: FluidTransferRequest) {
    transfers.enqueue(request)
  }

  override fun remove(id: String) = transfers.remove(id)

  override fun retry(id: String) = transfers.retry(id)
}

internal class WorkManagerSendScheduler(private val context: Context) : WatchSendScheduler {
  override fun schedule(nodeId: String, replace: Boolean) {
    val request = OneTimeWorkRequestBuilder<WatchApkSendWorker>()
      .setInputData(workDataOf(WatchApkSendWorker.InputNode to nodeId))
      .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
      .build()
    WorkManager.getInstance(context).enqueueUniqueWork(
      SendWork,
      if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
      request,
    )
  }

  override fun cancel() {
    WorkManager.getInstance(context).cancelUniqueWork(SendWork)
  }

  private companion object {
    const val SendWork = "watch-delivery-send"
  }
}

/** Il Data Layer vero, coi client di Play services di [context]. */
internal class PlayServicesPhoneWear(private val context: Context) : PhoneWearPort {
  private val messages by lazy { Wearable.getMessageClient(context) }
  private val channels by lazy { Wearable.getChannelClient(context) }
  private val nodes by lazy { Wearable.getNodeClient(context) }
  private val capabilities by lazy { Wearable.getCapabilityClient(context) }

  override suspend fun connectedNodes(): List<WatchNode> =
    nodes.connectedNodes.awaitTask().map { WatchNode(it.id, it.displayName.orEmpty(), it.isNearby) }

  override suspend fun capableNodes(capability: String): List<WatchNode> =
    capabilities.getCapability(capability, CapabilityClient.FILTER_REACHABLE).awaitTask().nodes
      .map { WatchNode(it.id, it.displayName.orEmpty(), it.isNearby) }

  override suspend fun send(nodeId: String, path: String, data: ByteArray) {
    messages.sendMessage(nodeId, path, data).awaitTask()
  }

  override suspend fun sendFile(
    nodeId: String,
    path: String,
    file: File,
    sizeBytes: Long,
    onProgress: (Float) -> Unit,
  ): String? {
    var opened: ChannelClient.Channel? = null
    val finished = CompletableDeferred<Int>()
    val callback = object : ChannelClient.ChannelCallback() {
      override fun onOutputClosed(channel: ChannelClient.Channel, closeReason: Int, appSpecificErrorCode: Int) {
        finished.complete(closeReason)
      }

      override fun onChannelClosed(channel: ChannelClient.Channel, closeReason: Int, appSpecificErrorCode: Int) {
        finished.complete(closeReason)
      }
    }
    val watchdogScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      val completed = withTimeoutOrNull(SendBudgetMillis) {
        val channel = channels.openChannel(nodeId, path).awaitTask()
        opened = channel
        channels.registerChannelCallback(channel, callback).awaitTask()
        val output = channels.getOutputStream(channel).awaitTask()
        withContext(Dispatchers.IO) {
          val lastWrite = AtomicLong(System.currentTimeMillis())
          // Un Bluetooth che non prende piu' byte blocca la scrittura: chiudere il canale la sblocca.
          watchdogScope.launch {
            while (true) {
              delay(WatchdogStepMillis)
              if (System.currentTimeMillis() - lastWrite.get() > StallMillis) {
                runCatching { channels.close(channel).awaitTask() }
                return@launch
              }
            }
          }
          output.use { out ->
            file.inputStream().use { input ->
              val buffer = ByteArray(BufferBytes)
              var sent = 0L
              var lastPercent = -1
              while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                out.write(buffer, 0, count)
                lastWrite.set(System.currentTimeMillis())
                sent += count
                val fraction = (sent.toFloat() / sizeBytes.coerceAtLeast(1)).coerceIn(0f, 1f)
                val percent = (fraction * 100).toInt()
                if (percent != lastPercent) {
                  lastPercent = percent
                  onProgress(fraction)
                }
              }
              out.flush()
            }
          }
        }
        val reason = withTimeoutOrNull(CloseWaitMillis) { finished.await() }
        if (reason != null && reason != ChannelClient.ChannelCallback.CLOSE_REASON_NORMAL) throw IOException("transfer-interrupted")
        true
      }
      return if (completed == null) "send-timeout" else null
    } finally {
      watchdogScope.cancel()
      withContext(NonCancellable) {
        opened?.let { channel ->
          runCatching { channels.unregisterChannelCallback(channel, callback).awaitTask() }
          runCatching { channels.close(channel).awaitTask() }
        }
      }
    }
  }

  private companion object {
    /** Tutto l'APK sul Bluetooth, dall'apertura del canale all'orologio che l'ha. */
    const val SendBudgetMillis = 15 * 60_000L
    const val StallMillis = 30_000L
    const val WatchdogStepMillis = 1_000L
    const val CloseWaitMillis = 60_000L
    const val BufferBytes = 64 * 1024
  }
}

/**
 * Un `Task` di Play services come sospensione, per questo modulo (quella di `:wear-delivery` e' interna, come la sua
 * gemella in `engine-wear-sync`: vedi android/STATO.md, API dell'engine che mancano).
 */
internal suspend fun <T> Task<T>.awaitTask(): T {
  if (isComplete) {
    exception?.let { throw it }
    if (isCanceled) throw kotlinx.coroutines.CancellationException("Task annullato")
    @Suppress("UNCHECKED_CAST")
    return result as T
  }
  return suspendCancellableCoroutine { continuation ->
    addOnCompleteListener { task ->
      val error = task.exception
      when {
        error != null -> continuation.resumeWithException(error)
        task.isCanceled -> continuation.cancel()
        else -> {
          @Suppress("UNCHECKED_CAST")
          continuation.resume(task.result as T)
        }
      }
    }
  }
}
