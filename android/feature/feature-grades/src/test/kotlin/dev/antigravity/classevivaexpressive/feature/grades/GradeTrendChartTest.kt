package dev.antigravity.classevivaexpressive.feature.grades

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ClassevivaExpressiveTheme
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h900dp-xhdpi")
class GradeTrendChartTest {
  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun theLatestGradeIsWrittenAsTheTeacherDid() {
    val grades = listOf(
      Grade(id = "1", subject = "Matematica", valueLabel = "6", numericValue = 6.0, date = "2026-10-12", type = "Scritto"),
      Grade(id = "2", subject = "Matematica", valueLabel = "8-", numericValue = 7.75, date = "2026-10-20", type = "Scritto"),
    )
    compose.setContent { ClassevivaExpressiveTheme(AppSettings()) { GradeTrendChart(grades) } }

    compose.onNodeWithText("8-").assertExists()
    compose.onNodeWithText("7,75").assertDoesNotExist()
  }
}
