package dev.antigravity.classevivaexpressive.wear

import android.app.PendingIntent
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationText
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.NoDataComplicationData
import androidx.wear.watchface.complications.data.RangedValueComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import dev.antigravity.fluidengine.wear.sync.FluidWearFormat
import dev.antigravity.fluidengine.wear.sync.FluidWearPaths
import dev.antigravity.fluidengine.wear.sync.FluidWearRole
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import dev.antigravity.fluidengine.wear.sync.FluidWearSync
import dev.antigravity.fluidengine.wear.tiles.FluidStatusComplicationService
import dev.antigravity.fluidengine.wear.tiles.FluidTileContent
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
  private val sync: FluidWearSync get() = FluidWearSync.get(app, FluidWearRole.Watch)

  @Before
  fun clearStatuses() {
    SchoolWearKeys.All.forEach { sync.statuses.remove(it) }
  }

  private fun ComplicationText.read(): String = getTextAt(resources, Instant.EPOCH).toString()

  private fun publish(status: FluidWearStatus) {
    sync.route(FluidWearPaths.status(status.key), FluidWearFormat.encode(status))
  }

  private fun <T : FluidStatusComplicationService> service(type: Class<T>): T =
    Robolectric.buildService(type).create().get()

  private fun FluidStatusComplicationService.request(type: ComplicationType): ComplicationData? =
    runBlocking { onComplicationRequest(ComplicationRequest(1, type, false)) }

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
  fun `senza stato del telefono la complicazione non ha dati`() {
    val lesson = service(LessonComplicationService::class.java)
    assertTrue(lesson.request(ComplicationType.SHORT_TEXT) is NoDataComplicationData)
    val average = service(AverageComplicationService::class.java)
    assertTrue(average.request(ComplicationType.LONG_TEXT) is NoDataComplicationData)
  }

  @Test
  fun `Lezione da testo breve, testo lungo e intervallo, col tocco verso MainActivity`() {
    publish(lesson(System.currentTimeMillis()))
    val service = service(LessonComplicationService::class.java)

    val short = service.request(ComplicationType.SHORT_TEXT) as ShortTextComplicationData
    assertEquals("10:00", short.text.read())
    assertEquals("Matematica", short.title?.read())
    assertNotNull(short.tapAction)

    val long = service.request(ComplicationType.LONG_TEXT) as LongTextComplicationData
    assertEquals("10:00 · Aula 3", long.text.read())

    val ranged = service.request(ComplicationType.RANGED_VALUE) as RangedValueComplicationData
    assertEquals(0.4f, ranged.value, 0.0001f)
    assertEquals(0f, ranged.min, 0f)
    assertEquals(1f, ranged.max, 0f)

    assertOpens(service.tapAction(), WearRoute.Schedule)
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
    assertEquals("8,3 · Primo periodo", long.text.read())
    val ranged = service.getPreviewData(ComplicationType.RANGED_VALUE) as RangedValueComplicationData
    assertEquals(0.83f, ranged.value, 0.0001f)
    assertNull(service.getPreviewData(ComplicationType.SMALL_IMAGE))
  }

  @Test
  fun `l'anteprima della lezione resta quella dell'engine`() {
    val service = service(LessonComplicationService::class.java)
    for (type in listOf(ComplicationType.SHORT_TEXT, ComplicationType.LONG_TEXT, ComplicationType.RANGED_VALUE)) {
      assertEquals(type, service.getPreviewData(type)?.type)
    }
  }

  private fun assertOpens(intent: PendingIntent?, route: WearRoute) {
    assertNotNull("tocco", intent)
    val saved = shadowOf(intent!!).savedIntent
    assertEquals(MainActivity::class.java.name, saved.component?.className)
    assertEquals(route.uri, saved.getStringExtra(MainActivity.ExtraRoute))
  }
}
