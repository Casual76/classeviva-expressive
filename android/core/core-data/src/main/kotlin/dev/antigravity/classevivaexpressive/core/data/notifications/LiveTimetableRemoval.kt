package dev.antigravity.classevivaexpressive.core.data.notifications

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.annotation.RequiresApi
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dev.antigravity.classevivaexpressive.core.domain.model.SettingsRepository
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val PrefsName = "school_live_timetable"
private const val DismissedDayKey = "dismissed_day"
private const val AnnouncedDayKey = "announced_day"
private const val RefreshTimeoutMillis = 8_000L

/** L'orario dal vivo e' uno solo per tutta la mattina (la barra le conta tutte le ore): si toglie e si annuncia per giornata. */
internal fun liveTimetableDayKey(scope: NotificationScope?, date: LocalDate): String = "${scope?.studentId.orEmpty()}:$date"

/** Che cosa ne e' stato dell'orario dal vivo di oggi. Vale solo per la giornata scritta: domani si riparte. */
internal object LiveTimetableMemory {
  fun isDismissed(context: Context, day: String): Boolean = read(context, DismissedDayKey) == day
  fun markDismissed(context: Context, day: String) = write(context, DismissedDayKey, day)
  fun wasAnnounced(context: Context, day: String): Boolean = read(context, AnnouncedDayKey) == day
  fun markAnnounced(context: Context, day: String) {
    if (!wasAnnounced(context, day)) write(context, AnnouncedDayKey, day)
  }

  fun clear(context: Context) {
    runCatching { prefs(context).edit().clear().commit() }
  }

  private fun prefs(context: Context) = context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)
  private fun read(context: Context, key: String): String? = prefs(context).getString(key, null)
  private fun write(context: Context, key: String, day: String) {
    prefs(context).edit().putString(key, day).commit()
  }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface LiveTimetableEntryPoint {
  fun settingsRepository(): SettingsRepository
}

/**
 * L'orario dal vivo non c'e' piu': l'ha tolto la persona, o e' scaduto a fine ora (`setTimeoutAfter` manda lo stesso
 * segnale). Tolto, non torna per oggi: ripubblicarlo a ogni ora lo farebbe togliere cinque volte al giorno. Scaduto, si
 * passa all'ora dopo senza aspettare il giro seguente e senza un allarme.
 */
class LiveTimetableRemovedReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val day = intent.getStringExtra(ExtraDay) ?: return
    if (SystemClock.elapsedRealtime() < intent.getLongExtra(ExtraExpiresAt, 0L)) {
      if (!LiveTimetableMemory.wasAnnounced(context, day)) return
      LiveTimetableMemory.markDismissed(context, day)
      val pending = goAsync()
      CoroutineScope(Dispatchers.IO).launch(start = CoroutineStart.UNDISPATCHED) {
        try {
          withTimeoutOrNull(RefreshTimeoutMillis) {
            withSchoolNotificationDeliveryLock {
              // Un giro può averla rimessa fra il gesto e la consegna del segnale.
              if (LiveTimetableMemory.wasAnnounced(context, day) && LiveTimetableMemory.isDismissed(context, day)) {
                runCatching { context.getSystemService(NotificationManager::class.java)?.cancel(LiveTimetableNotificationId) }
              }
            }
          }
        } finally {
          pending?.finish()
        }
      }
      return
    }
    val pending = goAsync()
    CoroutineScope(Dispatchers.Default).launch {
      try {
        withTimeoutOrNull(RefreshTimeoutMillis) {
          EntryPointAccessors.fromApplication(context.applicationContext, LiveTimetableEntryPoint::class.java)
            .settingsRepository().refreshLiveTimetable()
        }
      } catch (_: Exception) {
        // Al giro dopo la ripubblica il worker.
      } finally {
        pending?.finish()
      }
    }
  }

  internal companion object {
    private const val ExtraDay = "day"
    private const val ExtraExpiresAt = "expires_at"

    /** Un intent per ogni ora: quello di un'ora scaduta non deve prendere la scadenza della successiva. */
    @RequiresApi(29)
    fun pendingIntent(context: Context, day: String, countdownToEpochMillis: Long, timeoutMillis: Long): PendingIntent {
      val intent = Intent(context, LiveTimetableRemovedReceiver::class.java)
        .setIdentifier("$day@$countdownToEpochMillis")
        .putExtra(ExtraDay, day)
        .putExtra(ExtraExpiresAt, SystemClock.elapsedRealtime() + timeoutMillis)
      return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
  }
}
