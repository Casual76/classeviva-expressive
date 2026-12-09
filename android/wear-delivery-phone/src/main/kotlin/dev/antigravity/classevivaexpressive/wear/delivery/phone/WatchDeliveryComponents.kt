package dev.antigravity.classevivaexpressive.wear.delivery.phone

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private fun Context.delivery(): WatchDeliveryPhone? = (applicationContext as? WatchDeliveryPhoneHost)?.watchDeliveryPhone

/**
 * L'invio dell'APK all'orologio, in WorkManager: va avanti con la pagina chiusa e l'app in sottofondo, col servizio in
 * primo piano di tipo `dataSync` (quello che `engine-transfer` dichiara gia' per WorkManager). Se il sistema non lo
 * concede (Android 12+ con l'app in sottofondo) l'invio prova lo stesso: l'APK verificato resta per «Riprova».
 */
public class WatchApkSendWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result {
    val node = inputData.getString(InputNode) ?: return Result.failure()
    val delivery = applicationContext.delivery() ?: return Result.failure()
    try {
      delivery.sendingForeground()?.let { setForeground(it) }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      // Primo piano negato: si continua senza.
    }
    return if (delivery.sendPrepared(node)) Result.success() else Result.failure()
  }

  override suspend fun getForegroundInfo(): ForegroundInfo =
    applicationContext.delivery()?.sendingForeground() ?: throw IllegalStateException("nessuna notifica per l'invio")

  public companion object {
    public const val InputNode: String = "node"
  }
}

/** Il tasto «Riprova» della notifica. Non esportato: lo chiama solo il PendingIntent dell'app. */
public class WatchDeliveryRetryReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != ActionRetry) return
    val delivery = context.delivery() ?: return
    val pending = goAsync()
    scope.launch {
      try {
        // Un ricevitore ha una decina di secondi: si aspetta che l'offerta parta, il resto va avanti da se'.
        withTimeoutOrNull(BudgetMillis) { delivery.retryAndWait() }
      } finally {
        pending.finish()
      }
    }
  }

  public companion object {
    public const val ActionRetry: String = "dev.antigravity.classevivaexpressive.wear.delivery.phone.RETRY"
    private const val RequestRetry = 0x5743
    private const val BudgetMillis = 9_000L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Il PendingIntent del tasto «Riprova», per la notifica dell'app. */
    public fun retryIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
      context,
      RequestRetry,
      Intent(context, WatchDeliveryRetryReceiver::class.java).setAction(ActionRetry),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
  }
}
