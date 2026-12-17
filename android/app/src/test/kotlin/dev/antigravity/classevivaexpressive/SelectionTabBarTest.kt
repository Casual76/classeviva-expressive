package dev.antigravity.classevivaexpressive

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ClassevivaExpressiveTheme
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionState
import dev.antigravity.fluidengine.ui.fluid.icons.MarkEmailRead
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidSelectionLabels
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.selectButton
import dev.antigravity.fluidengine.ui.fluid.toolbar.selection
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * In una selezione la barra delle schede diventa l'azione, e poi torna: una barra sola in fondo, mai la capsula
 * dell'azione appoggiata sopra le schede.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w412dp-h900dp-xhdpi")
class SelectionTabBarTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private var selecting by mutableStateOf(false)
  private val selection = FluidSelectionState<String>()
  private var marked = 0

  private fun advance(ms: Long) {
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun change(block: () -> Unit) {
    block()
    Snapshot.sendApplyNotifications()
    advance(1_200)
  }

  private fun tabs(): Int =
    compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)).fetchSemanticsNodes().size

  @Test
  fun theTabsBecomeTheSelectionActionAndComeBack() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      ClassevivaExpressiveTheme(AppSettings()) {
        TopLevelNavigationSuite(currentRoute = "communications", showNavigationSuite = true, onNavigateRoute = {}) {
          FluidScreen(
            title = "Bacheca",
            toolbar = {
              if (selecting) {
                selection(
                  selection,
                  count = 1,
                  onSelectAll = null,
                  onDone = { selecting = false },
                  labels = FluidSelectionLabels(),
                ) {
                  button(
                    "mark",
                    FluidIcons.MarkEmailRead,
                    "Segna lette",
                    onClick = { marked++ },
                    placement = FluidToolbarPlacement.BottomBar,
                    caption = "Segna lette",
                  )
                }
              } else {
                selectButton(onClick = { selecting = true })
              }
            },
          ) {}
        }
      }
    }
    advance(1_000)
    assertEquals("le cinque schede", topLevelRouteOrder.size, tabs())

    change { selecting = true }
    assertEquals("le schede hanno lasciato il posto all'azione", 0, tabs())
    compose.onNode(hasContentDescription("Segna lette") or hasText("Segna lette")).performClick()
    assertEquals("una capsula sola, e si tocca", 1, marked)

    compose.onNode(hasContentDescription("Fine") or hasText("Fine")).performClick()
    change { }
    assertEquals("le schede sono tornate", topLevelRouteOrder.size, tabs())
  }
}
