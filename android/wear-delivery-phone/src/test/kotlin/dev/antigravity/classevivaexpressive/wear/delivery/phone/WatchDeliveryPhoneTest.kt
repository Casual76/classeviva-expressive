package dev.antigravity.classevivaexpressive.wear.delivery.phone

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.classevivaexpressive.wear.delivery.ApkFacts
import dev.antigravity.classevivaexpressive.wear.delivery.WatchApkIdentity
import dev.antigravity.classevivaexpressive.wear.delivery.WatchDeliveryCodec
import dev.antigravity.classevivaexpressive.wear.delivery.WatchDeliveryPaths
import dev.antigravity.classevivaexpressive.wear.delivery.WatchHello
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallPhase
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallStatus
import dev.antigravity.classevivaexpressive.wear.delivery.WatchManifestFetch
import dev.antigravity.classevivaexpressive.wear.delivery.WatchManifestFetcher
import dev.antigravity.classevivaexpressive.wear.delivery.WatchManifestSource
import dev.antigravity.fluidengine.foundation.FluidConditionReason
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferDirection
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferItem
import dev.antigravity.fluidengine.foundation.transfer.FluidTransferState
import dev.antigravity.fluidengine.transfer.FluidTransferRequest
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * La consegna dal telefono vera, col Data Layer, la coda dei download e Android finti. `runCurrent` e non
 * `advanceUntilIdle`: il secondo farebbe scorrere il tempo fino alle scadenze.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WatchDeliveryPhoneTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val paths = WatchDeliveryPaths.under("/test/watch-delivery")
  private val apkBytes = ByteArray(2_000) { (it % 251).toByte() }
  private val sha = MessageDigest.getInstance("SHA-256").digest(apkBytes).joinToString("") { "%02x".format(it) }
  private val code = 2026121051L
  private val transferId = "watch-apk-$code"
  private val directory: File get() = File(context.filesDir, "watch-delivery")
  private val base = 1_765_000_000_000L
  private var fetches = 0

  private class FakeWear : PhoneWearPort {
    val sent = mutableListOf<Pair<String, ByteArray>>()
    val node = WatchNode("w1", "Watch", nearby = true)

    /** L'invio del file: per le prove che lo usano; le altre non ci arrivano. */
    var onSendFile: suspend (onProgress: (Float) -> Unit) -> String? = { throw IOException("non nelle prove") }

    override suspend fun connectedNodes(): List<WatchNode> = listOf(node)
    override suspend fun capableNodes(capability: String): List<WatchNode> = listOf(node)
    override suspend fun send(nodeId: String, path: String, data: ByteArray) {
      sent += path to data
    }

    override suspend fun sendFile(nodeId: String, path: String, file: File, sizeBytes: Long, onProgress: (Float) -> Unit): String? =
      onSendFile(onProgress)
  }

  private class FakeQueue : WatchDownloadQueue {
    override val items = MutableStateFlow<List<FluidTransferItem>>(emptyList())
    val enqueued = mutableListOf<FluidTransferRequest>()
    val removed = mutableListOf<String>()

    override fun enqueue(request: FluidTransferRequest) {
      enqueued += request
    }

    override fun remove(id: String) {
      removed += id
    }

    override fun retry(id: String) = Unit
  }

  private class FakeScheduler : WatchSendScheduler {
    val scheduled = mutableListOf<String>()
    var cancelled = 0

    override fun schedule(nodeId: String, replace: Boolean) {
      scheduled += nodeId
    }

    override fun cancel() {
      cancelled++
    }
  }

  private inner class FakeIdentity : WatchApkIdentity {
    override fun inspect(file: File): ApkFacts = ApkFacts(context.packageName, "8.0.1", code, setOf("aa"), watchBuild = true)
    override fun ownSigners(): Set<String> = setOf("aa")
    override fun ownVersionCode(): Long = 2026120801L
    override fun ownVersionName(): String = "8.0.0"
  }

  private fun manifestJson(): String =
    """{"app":{"packageName":"${context.packageName}","stable":{"version":"8.0.1","versionCode":$code,""" +
      """"sizeBytes":${apkBytes.size},"sha256":"$sha","downloadUrl":"https://example.org/w.apk"}}}"""

  private fun TestScope.phone(
    clockOffset: Long = 0L,
    wear: FakeWear = FakeWear(),
    queue: FakeQueue = FakeQueue(),
    scheduler: FakeScheduler = FakeScheduler(),
  ) = WatchDeliveryPhone(
    context = context,
    config = WatchDeliveryPhoneConfig(
      paths = paths,
      capability = "test_capability",
      manifest = WatchManifestSource(
        fetcher = WatchManifestFetcher {
          fetches++
          WatchManifestFetch.Body(manifestJson())
        },
        url = "https://example.org/manifest-wear.json",
        expectedPackage = context.packageName,
      ),
      markerKey = "test.WEAR_APK",
    ),
    notifier = WatchDeliveryNotifier.None,
    scope = backgroundScope,
    wear = wear,
    downloadQueue = { queue },
    sendScheduler = scheduler,
    identity = FakeIdentity(),
    io = StandardTestDispatcher(testScheduler),
    now = { base + clockOffset + testScheduler.currentTime },
  )

  private fun hello(autoUpdate: Boolean = true) =
    WatchDeliveryCodec.encode(WatchHello(versionName = "8.0.0", versionCode = 2026120851L, autoUpdate = autoUpdate))

  private fun item(state: FluidTransferState, waitingFor: List<FluidConditionReason> = emptyList()) = FluidTransferItem(
    id = transferId,
    title = "Orologio",
    direction = FluidTransferDirection.Download,
    state = state,
    bytesTotal = apkBytes.size.toLong(),
    waitingFor = waitingFor,
  )

  /** Saluto, download automatico finito, verifica e offerta: l'orologio non ha ancora risposto. */
  private suspend fun TestScope.reachOffered(phone: WatchDeliveryPhone, queue: FakeQueue) {
    phone.onMessage("w1", paths.hello, hello())
    runCurrent()
    directory.mkdirs()
    File(directory, "download-$code.apk").writeBytes(apkBytes)
    queue.items.value = listOf(item(FluidTransferState.Completed))
    runCurrent()
    assertTrue("si aspettava l'offerta, c'e' ${phone.state.value.phase}", phone.state.value.phase is WatchUpdatePhase.Offered)
  }

  @Test
  fun `«Scarica ora» rimette in coda il download senza aspettare il Wi-Fi`() = runTest {
    val queue = FakeQueue()
    val phone = phone(queue = queue)
    phone.start()
    runCurrent()
    phone.onMessage("w1", paths.hello, hello())
    runCurrent()
    assertTrue("l'aggiornamento automatico aspetta il Wi-Fi", queue.enqueued.single().wifiOnly)
    queue.items.value = listOf(item(FluidTransferState.Waiting, listOf(FluidConditionReason.NotWifi)))
    runCurrent()
    assertTrue((phone.state.value.phase as WatchUpdatePhase.Downloading).waitingForWifi)

    phone.updateNow()
    runCurrent()
    assertEquals(listOf(transferId), queue.removed)
    assertEquals(2, queue.enqueued.size)
    assertFalse("chiesto a mano: su qualunque rete", queue.enqueued.last().wifiOnly)
  }

  @Test
  fun `un'offerta senza risposta scade e si puo' riprovare`() = runTest {
    val queue = FakeQueue()
    val phone = phone(queue = queue)
    phone.start()
    runCurrent()
    reachOffered(phone, queue)

    advanceTimeBy(2 * 60_000L + 1_000L)
    runCurrent()
    val failed = phone.state.value.phase as WatchUpdatePhase.Failed
    assertEquals(WatchDeliveryFailure.OfferNotDelivered, failed.failure)
    assertEquals(code, failed.release?.versionCode)
  }

  @Test
  fun `dopo un riavvio un'offerta vecchia non resta in sospeso`() = runTest {
    val queue = FakeQueue()
    val first = phone(queue = queue)
    first.start()
    runCurrent()
    reachOffered(first, queue)

    // Un processo nuovo tre minuti dopo: l'offerta di prima e' scaduta anche se nessuno l'ha vista scadere.
    val second = phone(clockOffset = 3 * 60_000L)
    second.start()
    runCurrent()
    val failed = second.state.value.phase as WatchUpdatePhase.Failed
    assertEquals(WatchDeliveryFailure.OfferNotDelivered, failed.failure)
  }

  @Test
  fun `annullare un'offerta la ferma anche se l'orologio accetta dopo`() = runTest {
    val queue = FakeQueue()
    val scheduler = FakeScheduler()
    val phone = phone(queue = queue, scheduler = scheduler)
    phone.start()
    runCurrent()
    reachOffered(phone, queue)

    phone.cancel()
    runCurrent()
    assertTrue(phone.state.value.phase is WatchUpdatePhase.Available)
    phone.onMessage("w1", paths.status, WatchDeliveryCodec.encode(WatchInstallStatus(WatchInstallPhase.Accept, code, "8.0.1")))
    runCurrent()
    assertTrue(phone.state.value.phase is WatchUpdatePhase.Available)
    assertTrue("niente invio dopo «Annulla»", scheduler.scheduled.isEmpty())
  }

  @Test
  fun `un «accetto» arrivato dopo la scadenza dell'offerta non fa partire l'invio`() = runTest {
    val queue = FakeQueue()
    val scheduler = FakeScheduler()
    val phone = phone(queue = queue, scheduler = scheduler)
    phone.start()
    runCurrent()
    reachOffered(phone, queue)
    advanceTimeBy(2 * 60_000L + 1_000L)
    runCurrent()
    assertTrue(phone.state.value.phase is WatchUpdatePhase.Failed)

    // L'orologio risponde al terzo minuto (e lo ripete a ogni saluto): la pagina dice gia' «non arrivata».
    val accept = WatchDeliveryCodec.encode(WatchInstallStatus(WatchInstallPhase.Accept, code, "8.0.1"))
    phone.onMessage("w1", paths.status, accept)
    runCurrent()
    phone.onMessage("w1", paths.status, accept)
    runCurrent()
    val failed = phone.state.value.phase as WatchUpdatePhase.Failed
    assertEquals(WatchDeliveryFailure.OfferNotDelivered, failed.failure)
    assertTrue("niente invio dopo la scadenza: ${scheduler.scheduled}", scheduler.scheduled.isEmpty())

    // «Riprova» rifa' l'offerta, e allora l'«accetto» vale.
    phone.retryAndWait()
    runCurrent()
    assertTrue(phone.state.value.phase is WatchUpdatePhase.Offered)
    phone.onMessage("w1", paths.status, accept)
    runCurrent()
    assertEquals(listOf("w1"), scheduler.scheduled)
  }

  @Test
  fun `annullare durante l'invio non lascia la pagina su «Invio»`() = runTest {
    val queue = FakeQueue()
    val scheduler = FakeScheduler()
    val wear = FakeWear()
    val gate = CompletableDeferred<Unit>()
    wear.onSendFile = { onProgress ->
      gate.await()
      // La scrittura bloccante finisce dopo «Annulla» e riporta l'avanzamento.
      onProgress(0.5f)
      null
    }
    val phone = phone(queue = queue, scheduler = scheduler, wear = wear)
    phone.start()
    runCurrent()
    reachOffered(phone, queue)
    phone.onMessage("w1", paths.status, WatchDeliveryCodec.encode(WatchInstallStatus(WatchInstallPhase.Accept, code, "8.0.1")))
    runCurrent()
    backgroundScope.launch { phone.sendPrepared("w1") }
    runCurrent()
    assertTrue(phone.state.value.phase is WatchUpdatePhase.Sending)

    phone.cancel()
    runCurrent()
    assertEquals("«Annulla» ferma anche il lavoro d'invio", 1, scheduler.cancelled)
    gate.complete(Unit)
    runCurrent()
    assertTrue("si aspettava «disponibile», c'e' ${phone.state.value.phase}", phone.state.value.phase is WatchUpdatePhase.Available)
  }

  @Test
  fun `un download finito dopo «Annulla» non viene offerto`() = runTest {
    val queue = FakeQueue()
    val phone = phone(queue = queue)
    phone.start()
    runCurrent()
    phone.onMessage("w1", paths.hello, hello())
    runCurrent()
    phone.cancel()
    runCurrent()
    directory.mkdirs()
    File(directory, "download-$code.apk").writeBytes(apkBytes)
    queue.items.value = listOf(item(FluidTransferState.Completed))
    runCurrent()
    assertTrue("si aspettava «disponibile», c'e' ${phone.state.value.phase}", phone.state.value.phase is WatchUpdatePhase.Available)
  }

  @Test
  fun `annullare un download lo toglie dalla coda`() = runTest {
    val queue = FakeQueue()
    val phone = phone(queue = queue)
    phone.start()
    runCurrent()
    phone.onMessage("w1", paths.hello, hello())
    runCurrent()
    assertTrue(phone.state.value.phase is WatchUpdatePhase.Downloading)

    phone.cancel()
    runCurrent()
    assertEquals(listOf(transferId), queue.removed)
    assertTrue(phone.state.value.phase is WatchUpdatePhase.Available)
  }

  @Test
  fun `un saluto arrivato prima della lettura dello stato la aspetta`() = runTest {
    val first = phone()
    first.setAutoUpdate(false)
    val second = phone()
    // Il servizio del Data Layer puo' svegliare il processo con un messaggio prima di start(): vale cio' che era salvato.
    second.dispatch("w1", paths.hello, hello(autoUpdate = true))
    runCurrent()
    assertEquals("aggiornamento automatico spento: nessun controllo", 0, fetches)
  }

  @Test
  fun `all'avvio i download rimasti di build vecchie si tolgono`() = runTest {
    directory.mkdirs()
    val old = File(directory, "download-2026110151.apk").apply { writeBytes(ByteArray(10)) }
    val phone = phone()
    phone.start()
    runCurrent()
    assertFalse(old.exists())
  }
}
