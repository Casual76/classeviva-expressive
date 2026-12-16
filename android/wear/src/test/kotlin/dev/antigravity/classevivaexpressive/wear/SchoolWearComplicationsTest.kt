package dev.antigravity.classevivaexpressive.wear

import android.app.PendingIntent
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationText
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.NoDataComplicationData
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.protolayout.expression.pipeline.DynamicTypeBindingRequest
import androidx.wear.protolayout.expression.pipeline.DynamicTypeEvaluator
import androidx.wear.protolayout.expression.pipeline.DynamicTypeValueReceiver
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearCodec
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearEvents
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import dev.antigravity.classevivaexpressive.core.domain.wear.WearLessonEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearSchedulePayload
import dev.antigravity.fluidengine.wear.sync.FluidWearFormat
import dev.antigravity.fluidengine.wear.sync.FluidWearPaths
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import dev.antigravity.fluidengine.wear.sync.FluidWearSync
import dev.antigravity.fluidengine.wear.tiles.FluidStatusComplicationService
import dev.antigravity.fluidengine.wear.tiles.FluidTileContent
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Le complicazioni di Classeviva: testo breve, testo lungo e intervallo dallo stato del telefono, il trattino quando lo
 * stato è vecchio, il tocco che apre [MainActivity] sulla schermata giusta e l'anteprima della media («8,3»).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SchoolWearComplicationsTest {

  private val app = RuntimeEnvironment.getApplication()
  private val resources = app.resources
  private val sync: FluidWearSync get() = WatchArchive.get(app).sync

  @Before
  fun clearStatuses() {
    SchoolWearKeys.All.forEach { sync.statuses.remove(it) }
  }

  private fun ComplicationText.read(): String = getTextAt(resources, Instant.EPOCH).toString()

  private fun publish(status: FluidWearStatus) {
    sync.route(FluidWearPaths.status(status.key), FluidWearFormat.encode(status))
  }

  private fun <T : ComplicationDataSourceService> service(type: Class<T>): T =
    Robolectric.buildService(type).create().get()

  private fun FluidStatusComplicationService.request(type: ComplicationType): ComplicationData? =
    runBlocking { onComplicationRequest(ComplicationRequest(1, type, false)) }

  private fun LessonComplicationService.requestTimeline(type: ComplicationType): ComplicationDataTimeline {
    val result = CompletableFuture<ComplicationDataTimeline>()
    onComplicationRequest(ComplicationRequest(1, type, false),
      object : ComplicationDataSourceService.ComplicationRequestListener {
        override fun onComplicationData(complicationData: ComplicationData?) {
          result.completeExceptionally(AssertionError("Manca la sequenza temporale"))
        }
        override fun onComplicationDataTimeline(complicationDataTimeline: ComplicationDataTimeline?) {
          result.complete(checkNotNull(complicationDataTimeline))
        }
      })
    return result.get(5, TimeUnit.SECONDS)
  }

  private fun ComplicationDataTimeline.at(time: Instant) = timelineEntries.singleOrNull {
    time >= it.validity.start && time < it.validity.end
  }?.complicationData ?: defaultComplicationData

  private fun LessonComplicationService.request(type: ComplicationType) = requestTimeline(type).at(Instant.now())

  private fun lesson(now: Long, staleAfter: Long? = null) = FluidWearStatus(
    key = SchoolWearKeys.Lesson,
    title = "Matematica",
    value = "10:00",
    detail = "Aula 3",
    progress = 0.4f,
    updatedAtMillis = now,
    staleAfterMillis = staleAfter,
  )

  @Test
  fun `senza stato Lezione apre Orario e la Media rimane nascosta`() {
    val lesson = service(LessonComplicationService::class.java)
    for (type in listOf(ComplicationType.SHORT_TEXT, ComplicationType.LONG_TEXT, ComplicationType.RANGED_VALUE)) {
      val empty = lesson.request(type)
      assertEquals(type, empty.type)
      assertOpens(empty.tapAction, WearRoute.Schedule)
    }
    val text = lesson.request(ComplicationType.LONG_TEXT) as LongTextComplicationData
    assertEquals("Tocca per aggiornare", text.title?.read())
    assertEquals("Se mancano i dati, apri sul telefono", text.text.read())
    val average = service(AverageComplicationService::class.java)
    assertTrue(average.request(ComplicationType.LONG_TEXT) is NoDataComplicationData)
    assertEquals(1, sync.outbox.deliveries.value.count { it.event.type == SchoolWearEvents.RequestSync })
  }

  @Test fun averageAloneCanDiscoverPhone() {
    val average = service(AverageComplicationService::class.java)
    assertTrue(average.request(ComplicationType.SHORT_TEXT) is NoDataComplicationData)
    assertEquals(SchoolWearEvents.RequestSync, sync.outbox.deliveries.value.single().event.type)
  }

  @Test
  fun `Lezione da testo breve, testo lungo e intervallo, col tocco verso MainActivity`() {
    publish(lesson(System.currentTimeMillis()))
    val service = service(LessonComplicationService::class.java)

    val short = service.request(ComplicationType.SHORT_TEXT) as ShortTextComplicationData
    assertTrue(sync.outbox.deliveries.value.none { it.event.type == SchoolWearEvents.RequestSync })
    assertEquals("10:00", short.text.read())
    assertEquals("Matematica", short.title?.read())
    assertNotNull(short.tapAction)

    val long = service.request(ComplicationType.LONG_TEXT) as LongTextComplicationData
    assertEquals("10:00 · Aula 3", long.text.read())

    val ranged = service.request(ComplicationType.RANGED_VALUE) as RangedValueComplicationData
    assertEquals(0.4f, ranged.value, 0.0001f)
    assertEquals(0f, ranged.min, 0f)
    assertEquals(1f, ranged.max, 0f)

    assertOpens(ranged.tapAction, WearRoute.Schedule)
  }

  @Test
  fun `uno stato vecchio mostra il trattino e Non aggiornato`() {
    val now = System.currentTimeMillis()
    publish(lesson(now = now - 60_000, staleAfter = now - 1_000))
    val service = service(LessonComplicationService::class.java)

    val short = service.request(ComplicationType.SHORT_TEXT) as ShortTextComplicationData
    assertEquals("—", short.text.read())
    val long = service.request(ComplicationType.LONG_TEXT) as LongTextComplicationData
    assertEquals(FluidTileContent.StaleDetail, long.text.read())
    val ranged = service.request(ComplicationType.RANGED_VALUE) as RangedValueComplicationData
    assertEquals(0f, ranged.value, 0f)
  }

  @Test
  fun `Media voti dallo stato del telefono, col tocco verso i voti`() {
    publish(
      FluidWearStatus(
        key = SchoolWearKeys.Average,
        title = "Media",
        value = "7,6",
        detail = "Secondo periodo",
        progress = 0.76f,
        updatedAtMillis = System.currentTimeMillis(),
      ),
    )
    val service = service(AverageComplicationService::class.java)
    val short = service.request(ComplicationType.SHORT_TEXT) as ShortTextComplicationData
    assertEquals("7,6", short.text.read())
    assertEquals("Media", short.title?.read())
    val ranged = service.request(ComplicationType.RANGED_VALUE) as RangedValueComplicationData
    assertEquals(0.76f, ranged.value, 0.0001f)
    assertNotNull(ranged.tapAction)
    assertOpens(service.tapAction(), WearRoute.Grades)
  }

  @Test
  fun `l'anteprima della media e' 8,3 su tutti i tipi supportati`() {
    val service = service(AverageComplicationService::class.java)
    val short = service.getPreviewData(ComplicationType.SHORT_TEXT) as ShortTextComplicationData
    assertEquals("8,3", short.text.read())
    assertEquals("Media", short.title?.read())
    val long = service.getPreviewData(ComplicationType.LONG_TEXT) as LongTextComplicationData
    assertEquals("8,3 · 12 voti", long.text.read())
    val ranged = service.getPreviewData(ComplicationType.RANGED_VALUE) as RangedValueComplicationData
    assertEquals(0.83f, ranged.value, 0.0001f)
    assertNull(service.getPreviewData(ComplicationType.SMALL_IMAGE))
  }

  @Test
  fun `l'anteprima della lezione mostra materia ora e aula`() {
    val service = service(LessonComplicationService::class.java)
    for (type in listOf(ComplicationType.SHORT_TEXT, ComplicationType.LONG_TEXT, ComplicationType.RANGED_VALUE)) {
      assertEquals(type, service.getPreviewData(type)?.type)
    }
    val long = service.getPreviewData(ComplicationType.LONG_TEXT) as LongTextComplicationData
    assertEquals("Matematica", long.title?.read())
    assertEquals("11:00 · Aula 12", long.text.read())
    assertNull(service.getPreviewData(ComplicationType.SMALL_IMAGE))
  }

  @Test fun dettagliPrecedentiNonRipetonoOraONascondonoScadenza() {
    val now = System.currentTimeMillis()
    val service = service(LessonComplicationService::class.java)
    publish(lesson(now).copy(detail = "In corso · fino alle 10:00"))
    val live = service.request(ComplicationType.LONG_TEXT) as LongTextComplicationData
    assertEquals("10:00", live.text.read())
    publish(FluidWearStatus(SchoolWearKeys.TodaySchedule, "", "", "", updatedAtMillis = now, staleAfterMillis = now - 1))
    val expired = service.request(ComplicationType.LONG_TEXT) as LongTextComplicationData
    assertEquals(WearStateMapper.StaleText, expired.text.read())
    assertEquals(StaleSchedule, expired.title?.read())
    assertNotNull(expired.tapAction)
  }

  @Test fun datedLessonHasAnExpiryAndTheLongTextMentionsTheTimeOnlyOnce() {
    val now = java.time.ZonedDateTime.now()
    val start = now.toLocalTime().truncatedTo(java.time.temporal.ChronoUnit.MINUTES)
    val end = start.plusMinutes(2)
    val date = if (end < start) now.toLocalDate().plusDays(1) else now.toLocalDate()
    val first = if (end < start) "00:00" else start.toString()
    val last = if (end < start) "01:00" else end.toString()
    val payload = WearSchedulePayload("Oggi", listOf(WearLessonEntry(first, last, "Arte", "3")), date = date.toString())
    publish(FluidWearStatus(SchoolWearKeys.TodaySchedule, "", "", SchoolWearCodec.encodeSchedule(payload),
      updatedAtMillis = now.toInstant().toEpochMilli()))
    val service = service(LessonComplicationService::class.java)
    val timeline = service.requestTimeline(ComplicationType.LONG_TEXT)
    val long = timeline.at(Instant.now()) as LongTextComplicationData
    val time = if (end < start) first else last
    if (end >= start) assertNotNull((service.request(ComplicationType.RANGED_VALUE) as RangedValueComplicationData).dynamicValue)
    assertEquals(1, Regex(time).findAll(long.text.read()).count())
    assertEquals(date.atTime(java.time.LocalTime.parse(time)).atZone(now.zone).toInstant(), timeline.timelineEntries.first().validity.start)
    assertNotNull(long.tapAction)
  }

  @Test fun rangedAlwaysHasATapAndHidingGradesAlsoHidesComplication() {
    val service = service(LessonComplicationService::class.java)
    val empty = service.request(ComplicationType.RANGED_VALUE) as RangedValueComplicationData
    assertNotNull(empty.tapAction)
    assertEquals(0f, empty.value, 0f)
    publish(lesson(System.currentTimeMillis()).copy(progress = null))
    val upcoming = service.request(ComplicationType.RANGED_VALUE) as RangedValueComplicationData
    assertNotNull(upcoming.tapAction)
    assertEquals(0f, upcoming.value, 0f)
    val archive = WatchArchive.get(app)
    val average = service(AverageComplicationService::class.java)
    publish(AverageComplicationService.PreviewStatus)
    try {
      archive.setShowGrades(false)
      assertTrue(average.request(ComplicationType.SHORT_TEXT) is NoDataComplicationData)
      assertNull(archive.snapshot(sync.statuses.statuses.value, sync.now()).average)
      assertFalse(WatchArchive(dev.antigravity.fluidengine.wear.sync.FluidWearMemoryStore(), app).showGrades.value)
    } finally {
      archive.setShowGrades(true)
    }
    assertTrue(average.request(ComplicationType.SHORT_TEXT) is ShortTextComplicationData)
  }

  @Test fun defaultIsCurrentLessonWithCurrentProgressAndOnlyFutureIntervalsFollow() {
    val date = LocalDate.of(2026, 12, 10)
    fun at(hour: Int, minute: Int = 0) = date.atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant()
    val schedule = WearSchedulePayload("Oggi", listOf(WearLessonEntry("08:00", "09:00", "Arte")), date = date.toString())
    publish(FluidWearStatus(SchoolWearKeys.TodaySchedule, "", "", SchoolWearCodec.encodeSchedule(schedule),
      updatedAtMillis = at(7).toEpochMilli(), staleAfterMillis = at(12).toEpochMilli()))
    val timeline = service(LessonComplicationService::class.java)
      .timeline(ComplicationType.RANGED_VALUE, WatchArchive.get(app), at(8, 30).toEpochMilli())
    val current = timeline.defaultComplicationData as RangedValueComplicationData
    assertEquals("Arte", current.title?.read())
    assertEquals(.5f, current.value, .001f)
    assertEquals(at(9), timeline.timelineEntries.first().validity.start)
    assertEquals(at(12), timeline.timelineEntries.last().validity.start)
    assertEquals(StaleSchedule, (timeline.at(at(12).plusSeconds(86_400)) as RangedValueComplicationData).title?.read())
  }

  @Test @Config(sdk = [33])
  fun oneRequestCoversConsecutiveLessonsABreakAndExpiryWithATap() {
    val date = LocalDate.of(2026, 12, 10)
    fun at(hour: Int, minute: Int = 0) = date.atTime(hour, minute).atZone(ZoneId.systemDefault()).toInstant()
    val schedule = WearSchedulePayload("Oggi", listOf(
      WearLessonEntry("08:00", "09:00", "Arte"),
      WearLessonEntry("09:00", "10:00", "Storia"),
      WearLessonEntry("10:15", "11:00", "Latino"),
    ), date = date.toString())
    publish(FluidWearStatus(SchoolWearKeys.TodaySchedule, "", "", SchoolWearCodec.encodeSchedule(schedule),
      updatedAtMillis = at(7).toEpochMilli(), staleAfterMillis = at(12).toEpochMilli()))
    val service = service(LessonComplicationService::class.java)
    val archive = WatchArchive.get(app)
    val timeline = service.timeline(ComplicationType.RANGED_VALUE, archive, at(7).toEpochMilli())
    fun read(time: Instant) = (timeline.at(time) as RangedValueComplicationData).also {
      assertOpens(it.tapAction, WearRoute.Schedule)
      assertTrue(it.validTimeRange.contains(time))
    }
    assertNull(read(at(7)).dynamicValue)
    assertEquals("Arte", read(at(8)).title?.read())
    val arc = checkNotNull(read(at(8)).dynamicValue)
    fun evaluate(time: Instant): Float {
      var result: Float? = null
      val evaluator = DynamicTypeEvaluator(DynamicTypeEvaluator.Config.Builder().setClock { time }.build())
      val request = DynamicTypeBindingRequest.forDynamicFloat(arc, Runnable::run,
        object : DynamicTypeValueReceiver<Float> {
          override fun onData(value: Float) { result = value }
          override fun onInvalidated() = fail("Valore dinamico non valido")
        })
      evaluator.bind(request).use { it.startEvaluation() }
      return checkNotNull(result)
    }
    assertEquals(.25f, evaluate(at(8, 15)), .001f)
    assertEquals(.25f, evaluate(at(8, 15).plusSeconds(59)), .001f)
    assertEquals(.75f, evaluate(at(8, 45)), .001f)
    assertEquals("Storia", read(at(9)).title?.read())
    assertEquals("Latino", read(at(10)).title?.read())
    assertNull(read(at(10, 5)).dynamicValue)
    assertNotNull(read(at(10, 15)).dynamicValue)
    assertEquals("Nessuna lezione", read(at(11)).title?.read())
    assertEquals(StaleSchedule, read(at(12)).title?.read())
    for (type in listOf(ComplicationType.SHORT_TEXT, ComplicationType.LONG_TEXT)) {
      val text = service.timeline(type, archive, at(8).toEpochMilli())
      for (time in listOf(at(9), at(11), at(13))) assertOpens(text.at(time).tapAction, WearRoute.Schedule)
    }
  }

  private fun assertOpens(intent: PendingIntent?, route: WearRoute) {
    assertNotNull("tocco", intent)
    val saved = shadowOf(intent!!).savedIntent
    assertEquals(MainActivity::class.java.name, saved.component?.className)
    assertEquals(route.uri, saved.getStringExtra(MainActivity.ExtraRoute))
  }
}
