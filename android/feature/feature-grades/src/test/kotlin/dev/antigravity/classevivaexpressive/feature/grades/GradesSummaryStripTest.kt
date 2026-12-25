package dev.antigravity.classevivaexpressive.feature.grades

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ClassevivaExpressiveTheme
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h900dp-xhdpi")
class GradesSummaryStripTest {
  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  /** Il quadrante lavora in `Float`, dove 7,075 è 7,0749998: scriveva «7,07» accanto al «7,08» del resto della pagina. */
  @Test
  fun theDialWritesTheSameAverageAsTheRestOfThePage() {
    compose.setContent {
      ClassevivaExpressiveTheme(AppSettings()) {
        GradesSummaryStrip(
          periodAverage = 7.075,
          heading = "Primo quadrimestre",
          summaryLine = "Anno ${7.075.format2()}",
          riskCount = 0,
          riskActive = false,
          onRiskClick = {},
        )
      }
    }
    compose.waitForIdle()
    val written = compose.onAllNodes(SemanticsMatcher("ogni nodo") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
      node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
        node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() +
        listOfNotNull(node.config.getOrNull(SemanticsProperties.StateDescription))
    }
    assertTrue("$written", written.any { it == "7,08" } && written.none { "7,07" in it })
  }
}
