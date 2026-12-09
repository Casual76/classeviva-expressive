package dev.antigravity.classevivaexpressive.wear

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallPhase
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallStatus
import dev.antigravity.classevivaexpressive.wear.delivery.watch.WatchInstallNotifier

/**
 * Le notifiche dell'aggiornamento sull'orologio: una sola, che cambia. La conferma di Android e «Riprova» stanno nel
 * tocco della notifica, cosi' restano recuperabili anche ore dopo; la Home dell'app mostra la stessa riga.
 */
object WatchUpdateNotifications : WatchInstallNotifier {
  private const val ChannelId = "watch_app_update"
  private const val NotificationId = 0x5745

  override fun show(context: Context, status: WatchInstallStatus, confirm: PendingIntent?, retry: PendingIntent?) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
      ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
      return
    }
    val line = WatchUpdateTexts.line(status, canRetry = retry != null) ?: run {
      clear(context)
      return
    }
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    ensureChannel(manager)
    val tap = confirm ?: retry ?: mainActivityPendingIntent(context, WearRoute.Home)
    val ongoing = status.phase == WatchInstallPhase.Receiving || status.phase == WatchInstallPhase.Accept ||
      status.phase == WatchInstallPhase.Installing
    val builder = NotificationCompat.Builder(context, ChannelId)
      .setSmallIcon(R.drawable.ic_wear_complication)
      .setContentTitle(line.title)
      .setContentText(line.subtitle)
      .setContentIntent(tap)
      .setOnlyAlertOnce(true)
      .setOngoing(ongoing)
      .setAutoCancel(!ongoing)
      .setCategory(NotificationCompat.CATEGORY_STATUS)
    if (status.phase == WatchInstallPhase.Receiving) {
      builder.setProgress(100, (status.progress.coerceIn(0f, 1f) * 100).toInt(), status.progress <= 0f)
    }
    runCatching { manager.notify(NotificationId, builder.build()) }
  }

  override fun clear(context: Context) {
    runCatching { context.getSystemService(NotificationManager::class.java)?.cancel(NotificationId) }
  }

  private fun ensureChannel(manager: NotificationManager) {
    if (manager.getNotificationChannel(ChannelId) != null) return
    manager.createNotificationChannel(
      NotificationChannel(ChannelId, "Aggiornamenti dell'app", NotificationManager.IMPORTANCE_DEFAULT).apply {
        description = "Ricezione e installazione degli aggiornamenti mandati dal telefono"
        setSound(null, null)
      },
    )
  }
}
