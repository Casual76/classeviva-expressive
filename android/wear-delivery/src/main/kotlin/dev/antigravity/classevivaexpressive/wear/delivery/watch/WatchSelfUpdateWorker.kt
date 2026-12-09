package dev.antigravity.classevivaexpressive.wear.delivery.watch

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * L'orologio che si aggiorna da solo quando il telefono non c'e': ogni tre giorni, in carica, con la batteria non bassa
 * e su una rete che non costa (il Wi-Fi). Con il telefono visto nell'ultima settimana non fa niente
 * ([WatchInstallRules.selfUpdateDue]): la strada normale e' il telefono.
 */
public class WatchSelfUpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result {
    val installer = (applicationContext as? WatchInstallerHost)?.watchInstaller ?: return Result.success()
    return if (installer.selfUpdate()) Result.success() else Result.retry()
  }

  public companion object {
    private const val Work = "watch-delivery-self-update"

    public fun schedule(context: Context) {
      val request = PeriodicWorkRequestBuilder<WatchSelfUpdateWorker>(3, TimeUnit.DAYS)
        .setConstraints(
          Constraints.Builder()
            .setRequiresCharging(true)
            .setRequiresBatteryNotLow(true)
            .setRequiredNetworkType(NetworkType.UNMETERED)
            .build(),
        )
        .build()
      runCatching {
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(Work, ExistingPeriodicWorkPolicy.KEEP, request)
      }
    }
  }
}
