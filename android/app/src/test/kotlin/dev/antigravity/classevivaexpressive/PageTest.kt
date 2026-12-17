package dev.antigravity.classevivaexpressive

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ClassevivaExpressiveTheme
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Le pagine vere, col loro view model e dati finti, su un telefono in inglese: cosi' si vede anche una parola rimasta
 * nella lingua del telefono.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "en-rUS-w412dp-h900dp-xhdpi")
abstract class PageTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  protected fun advance(ms: Long) {
    Snapshot.sendApplyNotifications()
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  protected fun show(
    fontScale: Float = 1f,
    direction: LayoutDirection = LayoutDirection.Ltr,
    content: @Composable () -> Unit,
  ) {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      val modals = rememberFluidGlassModalHostState()
      ClassevivaExpressiveTheme(AppSettings()) {
        CompositionLocalProvider(
          LocalDensity provides Density(LocalDensity.current.density, fontScale),
          LocalLayoutDirection provides direction,
          LocalFluidGlassModalHostState provides modals,
        ) {
          content()
          FluidGlassModalHost(state = modals, backdrop = null)
        }
      }
    }
    advance(1_500)
  }

  private fun labelled(label: String): SemanticsMatcher =
    hasClickAction() and (hasContentDescription(label) or hasText(label))

  protected fun button(label: String): SemanticsNodeInteraction = compose.onNode(labelled(label))

  protected fun buttons(label: String): Int = compose.onAllNodes(labelled(label)).fetchSemanticsNodes().size

  protected fun tap(label: String, settle: Long = 1_500) {
    button(label).performClick()
    advance(settle)
  }

  /** Tutto quello che c'e' scritto o che TalkBack direbbe. */
  protected fun words(): String =
    compose.onAllNodes(SemanticsMatcher("tutti") { true }).fetchSemanticsNodes().joinToString(" · ", transform = ::wordsOf)

  private fun wordsOf(node: SemanticsNode): String =
    (node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() } +
      node.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text }).joinToString(" ")

  protected fun assertShown(text: String) = assertTrue("«$text» in: ${words()}", words().contains(text))

  protected fun assertGone(label: String) = assertEquals("«$label» non c'e' piu'", 0, buttons(label))
}
