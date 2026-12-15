package dev.antigravity.classevivaexpressive.wear

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.wear.tiles.TileService
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import dev.antigravity.fluidengine.wear.tiles.FluidWearSurfaces
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object WatchSurfaces {
  val Tiles: List<Class<out TileService>> = listOf(LessonTileService::class.java, OverviewTileService::class.java)
  val Complications: List<Class<*>> = listOf(LessonComplicationService::class.java, AverageComplicationService::class.java)

  private val lessonKeys = setOf(SchoolWearKeys.TodaySchedule, SchoolWearKeys.Lesson)
  private val taskKeys = setOf(SchoolWearKeys.OpenTasks, SchoolWearKeys.NextUp)

  internal fun targets(keys: Set<String>): Pair<List<Class<out TileService>>, List<Class<*>>> {
    val lesson = keys.any { it in lessonKeys }
    val tasks = keys.any { it in taskKeys }
    return Tiles.filter { if (it == LessonTileService::class.java) lesson else tasks } to
      Complications.filter { if (it == LessonComplicationService::class.java) lesson else SchoolWearKeys.Average in keys }
  }

  internal fun changed(context: Context, archive: WatchArchive, keys: Set<String>) {
    if (keys.any { it in lessonKeys }) schedule(context, archive)
    refresh(context, keys)
  }

  internal fun refresh(context: Context, keys: Set<String>) {
    val (tiles, complications) = targets(keys)
    if (tiles.isEmpty() && complications.isEmpty()) return
    runCatching { FluidWearSurfaces.refresh(context, tiles, complications) }
      .onFailure { Log.w("ClassevivaWear", "Ridisegno non riuscito") }
  }

  /** Un solo allarme non esatto, senza risveglio, al prossimo inizio o fine. */
  internal fun schedule(context: Context, archive: WatchArchive) {
    val now = archive.sync.now()
    val snapshot = archive.snapshot(archive.sync.statuses.statuses.value, now)
    val next = snapshot.nextBoundaryMillis ?: snapshot.lesson?.staleAfterMillis?.takeIf { it > now }
    val alarm = context.getSystemService(AlarmManager::class.java) ?: return
    val intent = PendingIntent.getBroadcast(
      context, 0, Intent(context, LessonBoundaryReceiver::class.java), PendingIntent.FLAG_IMMUTABLE,
    )
    if (next == null) alarm.cancel(intent) else alarm.setWindow(AlarmManager.RTC, next, 10 * 60_000L, intent)
  }
}

class LessonBoundaryReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.IO).launch {
      try {
        val keys = if (intent.action == null) setOf(SchoolWearKeys.TodaySchedule)
          else setOf(SchoolWearKeys.TodaySchedule, SchoolWearKeys.OpenTasks)
        WatchSurfaces.changed(context, WatchArchive.get(context), keys)
      } finally {
        pending.finish()
      }
    }
  }
}
