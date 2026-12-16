package dev.antigravity.classevivaexpressive.wear

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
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
import dev.antigravity.classevivaexpressive.core.domain.wear.WearNoticeboardPayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTasksPayload
import dev.antigravity.fluidengine.wear.ambient.FluidAmbientState
import dev.antigravity.fluidengine.wear.ambient.LocalFluidWearAmbient
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import dev.antigravity.fluidengine.wear.theme.FluidWearTheme
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Il ritorno alla Home con il gesto vero di Wear OS: la lista deve restare dov'era. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "it-rIT-w227dp-h227dp-round-watch-xhdpi")
class WearNavigationTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val app = RuntimeEnvironment.getApplication()
  private val bridge = WatchBridge(app)
  private val store = runBlocking { bridge.load().sync.statuses }
  private var route by mutableStateOf(WearRoute.Home)

  init {
    val host = ComponentName(app, ComponentActivity::class.java)
    shadowOf(app.packageManager).addActivityIfNotPresent(host).theme = R.style.Theme_ClassevivaWear
  }

  @After fun clear() = (SchoolWearKeys.All + SchoolWearKeys.Sync).forEach(store::remove)

  private fun open() {
    val now = bridge.sync.now()
    fun put(key: String, value: String, detail: String) = store.put(FluidWearStatus(key, key, value, detail, updatedAtMillis = now))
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
      CompositionLocalProvider(LocalFluidWearAmbient provides FluidAmbientState.preview(false, false, false)) {
        FluidWearTheme(brand = ClassevivaWearBrand) {
          WearApp(bridge, installer = null, route = route, onNavigate = { route = it })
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
}
