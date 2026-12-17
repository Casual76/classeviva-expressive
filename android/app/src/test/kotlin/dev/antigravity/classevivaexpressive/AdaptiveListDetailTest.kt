package dev.antigravity.classevivaexpressive

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ClassevivaExpressiveTheme
import dev.antigravity.classevivaexpressive.core.designsystem.theme.DetailScreen
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Sul tablet il pannello accanto ha due tasti: la «X» e quello della pagina. Si vedono e si toccano tutti e due. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [35], qualifiers = "w1280dp-h800dp-xhdpi")
class AdaptiveListDetailTest {

  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private var shared = 0

  private fun advance(ms: Long) {
    Snapshot.sendApplyNotifications()
    var left = ms
    while (left > 0) {
      compose.mainClock.advanceTimeBy(16)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16))
      left -= 16
    }
  }

  private fun button(label: String): SemanticsNodeInteraction =
    compose.onNode(hasClickAction() and (hasContentDescription(label) or hasText(label)))

  @Test
  fun thePaneCloseNeverCoversThePageActions() {
    compose.mainClock.autoAdvance = false
    compose.setContent {
      ClassevivaExpressiveTheme(AppSettings()) {
        AdaptiveListDetail(
          ambient = FeatureIdentity.Materials.ambient(),
          emptyTitle = "Niente aperto",
          emptyMessage = "Scegli una riga.",
          emptyIcon = FluidIcons.Forum,
          onOpenPage = {},
          list = { _, _, onOpen -> FluidButton(text = "Apri il materiale", onClick = { onOpen("m1") }) },
          detail = {
            DetailScreen(
              title = "Dettaglio materiale",
              onBack = null,
              toolbar = { button("share", FluidIcons.Share, "Condividi", onClick = { shared++ }) },
              hero = { Text("Dispensa") },
            )
          },
        )
      }
    }
    advance(1_000)
    button("Apri il materiale").performClick()
    advance(1_500)

    val close = button("Chiudi il dettaglio").fetchSemanticsNode().boundsInRoot
    val share = button("Condividi").fetchSemanticsNode().boundsInRoot
    assertFalse("«X» in $close sopra «Condividi» in $share", close.overlaps(share))

    button("Condividi").performClick()
    advance(200)
    assertEquals("«Condividi» risponde al suo tocco", 1, shared)

    button("Chiudi il dettaglio").performClick()
    advance(1_500)
    compose.onNode(hasText("Niente aperto")).assertExists()
  }
}
