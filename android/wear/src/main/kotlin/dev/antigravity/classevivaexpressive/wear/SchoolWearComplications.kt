package dev.antigravity.classevivaexpressive.wear

import android.app.PendingIntent
import android.os.RemoteException
import androidx.wear.protolayout.expression.DynamicBuilders.DynamicInstant
import androidx.wear.watchface.complications.data.*
import androidx.wear.watchface.complications.datasource.*
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import dev.antigravity.fluidengine.wear.tiles.FluidComplications
import dev.antigravity.fluidengine.wear.tiles.FluidStatusComplicationService
import dev.antigravity.fluidengine.wear.tiles.fluidTileColors
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** La complicazione «Lezione»: materia e orario della lezione attuale o prossima; il tocco apre l'orario. */
class LessonComplicationService : ComplicationDataSourceService() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onDestroy() {
    scope.cancel()
    super.onDestroy()
  }

  override fun onComplicationRequest(request: ComplicationRequest, listener: ComplicationRequestListener) {
    scope.launch {
      val archive = WatchBridge(this@LessonComplicationService).archiveForSurface()
      val timeline = timeline(request.complicationType, archive, archive.sync.now())
      try {
        listener.onComplicationDataTimeline(timeline)
      } catch (_: RemoteException) {
        // Il quadrante si è scollegato durante la lettura.
      }
    }
  }

  /** Un'unica lettura anche se l'allarme arriva tardi. Ogni intervallo è [inizio, fine). */
  internal fun timeline(type: ComplicationType, archive: WatchArchive, now: Long): ComplicationDataTimeline {
    val all = archive.sync.statuses.statuses.value
    // Non rileggere i compiti e i voti a ogni cambio d'ora.
    val statuses = all.filterKeys { it == SchoolWearKeys.TodaySchedule || it == SchoolWearKeys.Lesson || it == SchoolWearKeys.Sync }
    val decoder = WatchSnapshotDecoder()
    val expiry = statuses[SchoolWearKeys.TodaySchedule]?.staleAfterMillis
    val tap = mainActivityPendingIntent(this, WearRoute.Schedule)
    val entries = mutableListOf<TimelineEntry>()
    val zone = ZoneId.systemDefault()
    fun snapshotAt(at: Long) =
      if (statuses.isEmpty()) archive.snapshot(all, at) else decoder.snapshot(statuses, at, zone)

    fun nextBoundary(snapshot: SchoolWearSnapshot, at: Long): Long? {
      val boundary = listOfNotNull(snapshot.nextBoundaryMillis, snapshot.lesson?.staleAfterMillis,
        snapshot.schedule?.currentLessonEndMillis, expiry).filter { it > at }.minOrNull() ?: return null
      // Anche «Domani» può cambiare prima della prossima lezione.
      if (snapshot.schedule?.date == null || snapshot.lesson == null) return boundary
      val midnight = Instant.ofEpochMilli(at).atZone(zone).toLocalDate().plusDays(1).atStartOfDay(zone).toInstant()
      return minOf(boundary, midnight.toEpochMilli())
    }

    // I quadranti senza timeline leggono solo il valore predefinito.
    val current = snapshotAt(now)
    val default = lessonData(type, current, now, tap)
    var at = nextBoundary(current, now) ?: return ComplicationDataTimeline(default, entries)
    // Due giornate da dodici ore con gli intervalli e fino a sette cambi di data.
    repeat(64) {
      val snapshot = snapshotAt(at)
      val next = nextBoundary(snapshot, at)
      val interval = TimeInterval(Instant.ofEpochMilli(at), next?.let(Instant::ofEpochMilli) ?: Instant.MAX)
      entries += TimelineEntry(interval, lessonData(type, snapshot, at, tap))
      at = next ?: return ComplicationDataTimeline(default, entries)
    }
    val expired = lessonData(type, SchoolWearSnapshot(scheduleStale = true), at, tap)
    entries += TimelineEntry(TimeInterval(Instant.ofEpochMilli(at), Instant.MAX), expired)
    return ComplicationDataTimeline(default, entries)
  }

  private fun lessonData(
    type: ComplicationType, snapshot: SchoolWearSnapshot, now: Long, tap: PendingIntent,
  ): ComplicationData {
    val status = snapshot.lesson
    val stale = snapshot.staleSchedule(now)
    val title = when {
      snapshot.signedOut -> "Accedi sul telefono"
      stale -> StaleSchedule
      snapshot.isEmpty -> SchoolStatusTileService.WaitingDetail
      else -> status?.title ?: "Nessuna lezione"
    }
    val end = snapshot.schedule?.currentLessonEndMillis
    val local = snapshot.schedule?.date != null
    val time = if (stale) "—" else status?.value ?: "—"
    val line = when {
      stale -> WearStateMapper.StaleText
      snapshot.isEmpty && !snapshot.signedOut -> "Se mancano i dati, apri sul telefono"
      local && end != null -> "Fino alle $time"
      local && status != null -> "Alle $time"
      else -> time
    }
    val detail = status?.roomDetail()?.takeUnless { stale }
    val long = listOfNotNull(line, detail).joinToString(" · ")
    val spoken = text("$title. $long")
    val short = if (local && end != null && end > now && !stale) {
      TimeDifferenceComplicationText.Builder(
        TimeDifferenceStyle.SHORT_SINGLE_UNIT, CountDownTimeReference(Instant.ofEpochMilli(end)),
      ).setMinimumTimeUnit(TimeUnit.MINUTES).build()
    } else text(time.take(7))
    return when (type) {
      ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(short, spoken)
        .setTitle(text(title)).setTapAction(tap).build()
      ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(text(long), spoken)
        .setTitle(text(title)).setTapAction(tap).build()
      ComplicationType.RANGED_VALUE -> {
        val ring = WearStateMapper.lessonRing(snapshot, now)
        val start = ring?.startMillis
        val fallback = ring?.let { it.positionAt(now).toFloat() / it.durationMs } ?: 0f
        val builder = if (start != null && ring.durationMs >= 60_000) {
          val elapsed = DynamicInstant.withSecondsPrecision(Instant.ofEpochMilli(start))
            .durationUntil(DynamicInstant.platformTimeWithSecondsPrecision()).toIntMinutes()
          RangedValueComplicationData.Builder(elapsed.div(ring.durationMs / 60_000f), fallback, 0f, 1f, spoken)
        } else RangedValueComplicationData.Builder(fallback, 0f, 1f, spoken)
        builder.setText(short).setTitle(text(title)).setTapAction(tap)
          .setColorRamp(FluidComplications.accentRamp(fluidTileColors(ClassevivaWearBrand))).build()
      }
      else -> NoDataComplicationData()
    }
  }

  override fun getPreviewData(type: ComplicationType): ComplicationData? {
    if (type !in FluidComplications.SupportedTypes) return null
    val lesson = FluidWearStatus(SchoolWearKeys.Lesson, "Matematica", "11:00", "Aula 12", .4f, 0)
    return FluidComplications.dataFor(type, lesson, 0, fluidTileColors(ClassevivaWearBrand))
  }

  private fun text(value: String) = PlainComplicationText.Builder(value).build()
}

/** La complicazione «Media voti»: la media generale, con l'anello da 0 a 10; il tocco apre i voti. */
class AverageComplicationService : FluidStatusComplicationService(
  key = SchoolWearKeys.Average,
  brand = ClassevivaWearBrand,
) {
  public override fun tapAction(): PendingIntent? = mainActivityPendingIntent(this, WearRoute.Grades)

  override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData = withContext(Dispatchers.IO) {
    val archive = WatchBridge(this@AverageComplicationService).archiveForSurface()
    val now = archive.sync.now()
    val status = archive.snapshot(archive.sync.statuses.statuses.value, now).average
      ?: return@withContext NoDataComplicationData()
    FluidComplications.dataFor(request.complicationType, status, now, fluidTileColors(ClassevivaWearBrand), tapAction())
  }

  /** L'anteprima nel selettore del quadrante: una media vera, non la lezione di serie dell'engine. */
  override fun getPreviewData(type: ComplicationType): ComplicationData? =
    if (type in FluidComplications.SupportedTypes) {
      FluidComplications.dataFor(type, PreviewStatus, nowMillis = 0L, colors = fluidTileColors(ClassevivaWearBrand))
    } else {
      null
    }

  companion object {
    val PreviewStatus: FluidWearStatus = FluidWearStatus(
      key = SchoolWearKeys.Average,
      title = "Media",
      value = "8,3",
      detail = "12 voti",
      progress = 0.83f,
      updatedAtMillis = 0L,
    )
  }
}
