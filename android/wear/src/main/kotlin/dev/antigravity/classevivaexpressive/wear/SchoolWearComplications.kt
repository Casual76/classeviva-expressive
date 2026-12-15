package dev.antigravity.classevivaexpressive.wear

import android.app.PendingIntent
import androidx.wear.watchface.complications.data.*
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import dev.antigravity.fluidengine.wear.tiles.FluidComplications
import dev.antigravity.fluidengine.wear.tiles.FluidStatusComplicationService
import dev.antigravity.fluidengine.wear.tiles.fluidTileColors
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** La complicazione «Lezione»: materia e orario della lezione attuale o prossima; il tocco apre l'orario. */
class LessonComplicationService : FluidStatusComplicationService(
  key = SchoolWearKeys.Lesson,
  brand = ClassevivaWearBrand,
) {
  public override fun tapAction(): PendingIntent? = mainActivityPendingIntent(this, WearRoute.Schedule)

  override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData = withContext(Dispatchers.IO) {
    val archive = WatchArchive.get(this@LessonComplicationService)
    val now = archive.sync.now()
    val snapshot = archive.snapshot(archive.sync.statuses.statuses.value, now)
    val status = snapshot.lesson
    if (status == null && snapshot.schedule == null && !snapshot.scheduleStale &&
      request.complicationType != ComplicationType.RANGED_VALUE) return@withContext NoDataComplicationData()
    val stale = snapshot.staleSchedule(now)
    val title = when {
      snapshot.signedOut -> "Accedi sul telefono"
      stale -> StaleSchedule
      else -> status?.title ?: "Nessuna lezione"
    }
    val end = snapshot.schedule?.currentLessonEndMillis
    val local = snapshot.schedule?.date != null
    val time = if (stale) "—" else status?.value ?: "—"
    val line = when {
      stale -> WearStateMapper.StaleText
      local && end != null -> "Fino alle $time"
      local && status != null -> "Alle $time"
      else -> time
    }
    val detail = status?.roomDetail()?.takeUnless { stale }
    val long = listOfNotNull(line, detail).joinToString(" · ")
    val spoken = text("$title. $long")
    val valid = status?.staleAfterMillis?.takeIf { it > now }?.let { TimeRange.before(Instant.ofEpochMilli(it)) }
      ?: TimeRange.ALWAYS
    val short = if (local && end != null && end > now && !stale) {
      TimeDifferenceComplicationText.Builder(
        TimeDifferenceStyle.SHORT_SINGLE_UNIT, CountDownTimeReference(Instant.ofEpochMilli(end)),
      ).setMinimumTimeUnit(TimeUnit.MINUTES).build()
    } else text(time.take(7))
    when (request.complicationType) {
      ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(short, spoken)
        .setTitle(text(title)).setValidTimeRange(valid).setTapAction(tapAction()).build()
      ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(text(long), spoken)
        .setTitle(text(title)).setValidTimeRange(valid).setTapAction(tapAction()).build()
      ComplicationType.RANGED_VALUE -> RangedValueComplicationData.Builder(
        if (stale) 0f else status?.progress ?: 0f, 0f, 1f, spoken,
      ).setText(short).setTitle(text(title)).setTapAction(tapAction()).setValidTimeRange(valid)
        .setColorRamp(FluidComplications.accentRamp(fluidTileColors(ClassevivaWearBrand))).build()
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
    val archive = WatchArchive.get(this@AverageComplicationService)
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
