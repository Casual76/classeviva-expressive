package dev.antigravity.classevivaexpressive.core.designsystem.theme

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberGlassBackdrop
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Un chip senza fondale non e' di vetro: senza vetro non c'e' un inchiostro che possa restare trasparente. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PaintedChipsTest {
  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun insideASheetTheChipsHaveNoGlassToLookThrough() {
    val seen = mutableListOf<Boolean>()
    compose.setContent {
      val sheet = rememberGlassBackdrop()
      CompositionLocalProvider(LocalFluidCanvasBackdrop provides sheet, LocalGlassBackdrop provides sheet) {
        seen += LocalFluidCanvasBackdrop.current != null && LocalGlassBackdrop.current != null
        PaintedChips { seen += LocalFluidCanvasBackdrop.current != null || LocalGlassBackdrop.current != null }
      }
    }
    compose.waitForIdle()
    assertEquals(listOf(true, false), seen.take(2))
  }
}
