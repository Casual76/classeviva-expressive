package dev.antigravity.classevivaexpressive.core.designsystem.theme

import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.fluidengine.ui.fluid.FluidBarChart
import dev.antigravity.fluidengine.ui.fluid.FluidBarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidChartSeries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** I grafici parlano italiano a TalkBack anche su un telefono in inglese, come il resto dell'app. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "en-rUS-w400dp-h900dp-xhdpi")
class ChartLanguageTest {
  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun chartsSpeakItalianOnAnEnglishPhone() {
    compose.setContent {
      ClassevivaExpressiveTheme(AppSettings()) {
        FluidBarChart(
          groups = listOf(FluidBarGroup("Matematica", listOf(7.5f)), FluidBarGroup("Storia", listOf(6f))),
          series = listOf(FluidChartSeries("Media", Color.Blue)),
          contentDescription = "Medie",
        )
      }
    }
    val chart = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).fetchSemanticsNode().config
    assertEquals(listOf("Valore precedente", "Valore successivo"), chart[SemanticsActions.CustomActions].map { it.label })
    val summary = chart[SemanticsProperties.ContentDescription].joinToString(" ")
    assertTrue(summary, "Il valore più basso: Storia" in summary && "7,5" in summary)
  }
}
