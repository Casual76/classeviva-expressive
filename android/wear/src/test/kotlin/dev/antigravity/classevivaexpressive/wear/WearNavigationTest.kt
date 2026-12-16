package dev.antigravity.classevivaexpressive.wear

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearCodec
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import dev.antigravity.classevivaexpressive.core.domain.wear.WearGradeEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearGradesPayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearLessonEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearNoticeboardPayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearSchedulePayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearSchoolDay
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTasksPayload
import dev.antigravity.fluidengine.wear.ambient.FluidAmbientState
import dev.antigravity.fluidengine.wear.ambient.LocalFluidWearAmbient
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import dev.antigravity.fluidengine.wear.theme.FluidWearTheme
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.SimpleTimeZone
import java.util.TimeZone
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Dove si trovano le liste dopo il gesto vero di Wear OS, lo schermo spento e una nuova apertura. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "it-rIT-w227dp-h227dp-round-watch-xhdpi")
class WearNavigationTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val app = RuntimeEnvironment.getApplication()
  private val bridge = WatchBridge(app)
  private val store = runBlocking { bridge.load().sync.statuses }
  private val zone = TimeZone.getDefault()
  private var route by mutableStateOf(WearRoute.Home)
  private var opening by mutableLongStateOf(0L)
  private var ambient by mutableStateOf(false)
  private val registry = SaveableStateRegistry(null) { true }

  init {
    val host = ComponentName(app, ComponentActivity::class.java)
    shadowOf(app.packageManager).addActivityIfNotPresent(host).theme = R.style.Theme_ClassevivaWear
  }

  @After fun clear() {
    TimeZone.setDefault(zone)
    (SchoolWearKeys.All + SchoolWearKeys.Sync).forEach(store::remove)
  }

  private fun put(key: String, value: String, detail: String) =
    store.put(FluidWearStatus(key, key, value, detail, updatedAtMillis = bridge.sync.now()))

  /** Porta l'ora locale a [hour]:[minute] spostando il fuso: l'orologio di sistema resta quello vero. */
  private fun localTime(hour: Int, minute: Int) {
    val offset = (hour * 60 + minute) * 60_000 - (System.currentTimeMillis() % 86_400_000L).toInt()
    offset(if (offset > 12 * 3_600_000) offset - 86_400_000 else offset)
  }

  private fun passHours(hours: Int) = offset(TimeZone.getDefault().rawOffset + hours * 3_600_000)

  private fun offset(millis: Int) = TimeZone.setDefault(SimpleTimeZone(millis, ZoneOffset.ofTotalSeconds(millis / 1000).id))

  /** Una lezione all'ora dalle 8, «Ora0»…«Ora7», tranne quelle in [free]. Il giorno dopo «Poi0»…«Poi7». */
  private fun schedule(vararg free: Int) {
    fun lessons(name: String) = (0..7).map { WearLessonEntry("%02d:00".format(8 + it), "%02d:00".format(9 + it), "$name$it", "A$it") }
    val today = LocalDate.now()
    put(SchoolWearKeys.TodaySchedule, "8", SchoolWearCodec.encodeSchedule(WearSchedulePayload(
      "Oggi", lessons("Ora").filterIndexed { index, _ -> index !in free }, date = today.toString(),
      following = listOf(WearSchoolDay(today.plusDays(1).toString(), lessons("Poi"))),
    )))
  }

  private fun sleepAndWake(meanwhile: () -> Unit) {
    compose.runOnIdle { ambient = true }
    settle()
    meanwhile()
    compose.runOnIdle { ambient = false }
    settle()
  }

  private fun open(start: WearRoute = WearRoute.Home) {
    route = start
    put(SchoolWearKeys.NextUp, "Domani", "Matematica")
    put(SchoolWearKeys.OpenTasks, "1", SchoolWearCodec.encodeTasks(WearTasksPayload(
      listOf(WearTaskEntry("1", "Sistemi lineari", "Matematica", LocalDate.now().plusDays(1).toString(), canMarkDone = true)),
    )))
    put(SchoolWearKeys.Average, "7,25", "4 voti")
    put(SchoolWearKeys.RecentGrades, "7,25", SchoolWearCodec.encodeGrades(
      WearGradesPayload(overallAverage = 7.25, grades = listOf(WearGradeEntry("Italiano", "8½", 8.5, "2026-12-14", "Orale"))),
    ))
    put(SchoolWearKeys.Noticeboard, "1", "1 circolare")
    put(SchoolWearKeys.Requests, "1", SchoolWearCodec.encodeNoticeboard(
      WearNoticeboardPayload(unread = 1, signatures = 1, pendingTitles = listOf("Autorizzazione per la gita a Firenze")),
    ))
    put(SchoolWearKeys.Absences, "1", "")
    compose.setContent {
      CompositionLocalProvider(
        LocalSaveableStateRegistry provides registry,
        LocalFluidWearAmbient provides FluidAmbientState.preview(ambient, false, false),
      ) {
        FluidWearTheme(brand = ClassevivaWearBrand) {
          WearApp(bridge, installer = null, route = route, opening = opening, onNavigate = { route = it })
        }
      }
    }
    settle()
  }

  private fun settle() {
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(800)
    compose.waitForIdle()
  }

  private fun scrollHome() {
    val list = hasScrollToIndexAction()
    if (compose.onAllNodes(list).fetchSemanticsNodes().isNotEmpty()) compose.onNode(list).performScrollToIndex(4)
    else compose.onRoot().performTouchInput { swipeUp(startY = height * .8f, endY = height * .25f, durationMillis = 600) }
    settle()
  }

  private val board get() = compose.onNode(hasText("Bacheca") and hasClickAction())
  private fun boardTop() = board.assertIsDisplayed().getUnclippedBoundsInRoot().top.value

  private fun openBoard() {
    board.performClick()
    settle()
    assertEquals(WearRoute.Noticeboard, route)
    compose.onNodeWithText("Autorizzazione per la gita a Firenze").assertIsDisplayed()
  }

  @Test
  fun `lo scorrimento di ritorno lascia la Home dov era`() {
    open()
    scrollHome()
    val before = boardTop()
    repeat(2) {
      openBoard()
      compose.onRoot().performTouchInput { swipeRight(startX = width * .1f, endX = width * .95f, durationMillis = 250) }
      settle()
      assertEquals(WearRoute.Home, route)
      assertEquals(before, boardTop(), 2f)
    }
  }

  @Test
  fun `uno scorrimento lasciato a meta non perde la posizione`() {
    open()
    scrollHome()
    val before = boardTop()
    openBoard()
    compose.onRoot().performTouchInput { swipeRight(startX = width * .1f, endX = width * .3f, durationMillis = 900) }
    settle()
    assertEquals(WearRoute.Noticeboard, route)
    compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
    settle()
    assertEquals(WearRoute.Home, route)
    assertEquals(before, boardTop(), 2f)
  }

  @Test
  fun `durante il gesto la Home dietro e gia al suo posto`() {
    open()
    scrollHome()
    val before = boardTop()
    openBoard()
    compose.onRoot().performTouchInput {
      down(Offset(width * .1f, centerY))
      repeat(10) { moveTo(Offset(width * (.1f + .04f * (it + 1)), centerY), 30) }
    }
    assertEquals(before, boardTop(), 2f)
    compose.onRoot().performTouchInput { moveTo(Offset(width * .97f, centerY), 40); up() }
    compose.mainClock.autoAdvance = false
    repeat(60) { frame ->
      compose.mainClock.advanceTimeByFrame()
      val rows = compose.onAllNodes(hasText("Bacheca") and hasClickAction()).fetchSemanticsNodes()
      rows.firstOrNull()?.let { assertEquals("fotogramma $frame", before, it.positionInRoot.y / compose.density.density, 2f) }
    }
    compose.mainClock.autoAdvance = true
    settle()
    assertEquals(WearRoute.Home, route)
  }

  @Test
  fun `Orario mostra la lezione in corso quando lo schermo si riaccende ore dopo`() {
    localTime(9, 24)
    schedule()
    open(WearRoute.Schedule)
    compose.onNodeWithText("Ora1").assertIsDisplayed()
    sleepAndWake { passHours(4) }
    compose.onNodeWithText("Ora5").assertIsDisplayed()
  }

  @Test
  fun `nell'ora buca Orario mostra la prossima lezione`() {
    localTime(9, 24)
    schedule(5)
    open(WearRoute.Schedule)
    sleepAndWake { passHours(4) }
    compose.onNodeWithText("Ora6").assertIsDisplayed()
    compose.runOnIdle { opening++ }
    settle()
    compose.onNodeWithText("Ora6").assertIsDisplayed()
  }

  @Test
  fun `Orario non si muove se la lezione cambia mentre leggi`() {
    localTime(9, 24)
    schedule()
    open(WearRoute.Schedule)
    val row = { compose.onNodeWithText("Ora1").getUnclippedBoundsInRoot().top.value }
    val before = row()
    passHours(1)
    compose.runOnIdle { put(SchoolWearKeys.Absences, "2", "") }
    settle()
    compose.onNode(hasStateDescription("Lezione in corso")).assert(hasText("Ora2"))
    assertEquals(before, row(), 2f)
  }

  @Test
  fun `con la stessa lezione Orario resta dov era anche dopo lo schermo spento`() {
    localTime(9, 24)
    schedule()
    open(WearRoute.Schedule)
    compose.onRoot().performTouchInput { swipeUp(startY = height * .8f, endY = height * .2f, durationMillis = 600) }
    settle()
    val row = { compose.onNodeWithText("Ora4").assertIsDisplayed().getUnclippedBoundsInRoot().top.value }
    val before = row()
    sleepAndWake { }
    assertEquals(before, row(), 2f)
  }

  @Test
  fun `il giorno dopo Orario parte dalla prima lezione`() {
    localTime(15, 24)
    schedule()
    open(WearRoute.Schedule)
    compose.onNodeWithText("Ora7").assertIsDisplayed()
    sleepAndWake { passHours(1) }
    compose.onNodeWithText("Poi0").assertIsDisplayed()
  }

  @Test
  fun `dopo una nuova apertura le liste ricominciano a ricordare la posizione`() {
    localTime(9, 24)
    schedule()
    open(WearRoute.Schedule)
    compose.runOnIdle { opening++ }
    settle()
    compose.onRoot().performTouchInput { swipeUp(startY = height * .8f, endY = height * .2f, durationMillis = 600) }
    settle()
    val row = { compose.onNodeWithText("Ora4").assertIsDisplayed().getUnclippedBoundsInRoot().top.value }
    val before = row()
    compose.runOnIdle { route = WearRoute.Home }
    settle()
    compose.runOnIdle { route = WearRoute.Schedule }
    settle()
    assertEquals(before, row(), 2f)
  }

  @Test
  fun `le aperture non accumulano posizioni vecchie`() {
    fun weight(value: Any?): Int = when (value) {
      is Map<*, *> -> value.values.sumOf { 1 + weight(it) }
      is Iterable<*> -> value.sumOf { weight(it) }
      else -> 1
    }
    fun visitAll(): Int {
      for (next in listOf(WearRoute.Tasks, WearRoute.Grades, WearRoute.Home)) {
        compose.runOnIdle { route = next }
        settle()
      }
      return compose.runOnIdle { weight(registry.performSave()) }
    }
    open()
    val first = visitAll()
    var last = first
    repeat(5) {
      compose.runOnIdle { opening++ }
      last = visitAll()
    }
    assertTrue("stato salvato: $first, dopo cinque aperture $last", last <= first)
  }
}
