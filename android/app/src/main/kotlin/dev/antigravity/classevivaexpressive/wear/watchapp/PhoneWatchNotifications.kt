package dev.antigravity.classevivaexpressive.wear.watchapp

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.work.ForegroundInfo
import dev.antigravity.classevivaexpressive.BuildConfig
import dev.antigravity.classevivaexpressive.R
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchDeliveryNotifier
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchDeliveryRetryReceiver
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchUpdatePhase

/**
 * Le notifiche dell'aggiornamento dell'orologio sul telefono: una sola, che cambia, e solo per cio' che chiede
 * attenzione ([WatchAppTexts.notification]): la conferma sull'orologio, l'esito, un errore con «Riprova». Il tocco apre
 * la pagina «Orologio». Durante l'invio c'e' la notifica del servizio in primo piano.
 */
object PhoneWatchNotifications : WatchDeliveryNotifier {
  private const val ChannelId = "watch_app_update"
  private const val NotificationId = 0x5741
  private const val ForegroundId = 0x5742

  override fun onPhase(context: Context, phase: WatchUpdatePhase, watchName: String?) {
    val text = WatchAppTexts.notification(phase)
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    if (text == null) {
      // Le fasi in corso non tolgono l'esito precedente finche' non ce n'e' uno nuovo, tranne l'inizio di un'altra consegna.
      if (phase is WatchUpdatePhase.Downloading || phase is WatchUpdatePhase.Offered || phase is WatchUpdatePhase.Sending) {
        runCatching { manager.cancel(NotificationId) }
      }
      return
    }
    if (!canNotify(context)) return
    ensureChannel(manager)
    val builder = NotificationCompat.Builder(context, ChannelId)
      .setSmallIcon(R.drawable.ic_stat_logo)
      .setContentTitle(text.title)
      .setContentText(text.text)
      .setStyle(NotificationCompat.BigTextStyle().bigText(text.text))
      .setContentIntent(openPage(context))
      .setAutoCancel(true)
      .setOnlyAlertOnce(true)
      .setCategory(NotificationCompat.CATEGORY_STATUS)
    watchName?.let { builder.setSubText(it) }
    if (text.retry) builder.addAction(0, "Riprova", WatchDeliveryRetryReceiver.retryIntent(context))
    runCatching { manager.notify(NotificationId, builder.build()) }
  }

  override fun sendingForeground(context: Context, phase: WatchUpdatePhase): ForegroundInfo? {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return null
    ensureChannel(manager)
    val sending = phase as? WatchUpdatePhase.Sending
    val version = phase.release?.versionName
    val notification = NotificationCompat.Builder(context, ChannelId)
      .setSmallIcon(R.drawable.ic_stat_logo)
      .setContentTitle("Invio dell'aggiornamento all'orologio")
      .setContentText(version?.let { "Versione $it. Tieni l'orologio vicino al telefono." } ?: "Tieni l'orologio vicino al telefono.")
      .setContentIntent(openPage(context))
      .setOngoing(true)
      .setOnlyAlertOnce(true)
      .setSilent(true)
      .setProgress(100, ((sending?.progress ?: 0f) * 100).toInt(), sending?.progress == null)
      .build()
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      ForegroundInfo(ForegroundId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    } else {
      ForegroundInfo(ForegroundId, notification)
    }
  }

  private fun canNotify(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

  private fun openPage(context: Context): PendingIntent = PendingIntent.getActivity(
    context,
    NotificationId,
    Intent(Intent.ACTION_VIEW, WatchAppDestination.DeepLink.toUri()).setPackage(context.packageName)
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
  )

  private fun ensureChannel(manager: NotificationManager) {
    if (manager.getNotificationChannel(ChannelId) != null) return
    manager.createNotificationChannel(
      NotificationChannel(ChannelId, "App sull'orologio", NotificationManager.IMPORTANCE_DEFAULT).apply {
        description = "Aggiornamenti dell'app Classeviva sull'orologio: conferme, esiti ed errori"
        setSound(null, null)
      },
    )
  }
}

/** La pagina «Orologio» nella navigazione dell'app. */
object WatchAppDestination {
  const val Name: String = "settings/watch"
  const val DeepLink: String = "classevivaexpressive://open/settings/watch"

  /**
   * Se la voce sta nelle Impostazioni. No finche' l'app per l'orologio non esce: la pagina prometterebbe un invio dal
   * telefono che non c'e'. La pagina resta raggiungibile dalle sue notifiche, se [Available].
   */
  const val InSettings: Boolean = false

  /** Se la pagina si apre. A ponte spento no: chiederebbe a Play services, che non c'e'. */
  const val Available: Boolean = BuildConfig.WATCH_BRIDGE
}
