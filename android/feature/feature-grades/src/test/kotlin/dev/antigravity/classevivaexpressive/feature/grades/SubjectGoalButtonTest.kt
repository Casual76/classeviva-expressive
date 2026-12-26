package dev.antigravity.classevivaexpressive.feature.grades

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.platform.LocalDensity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ClassevivaExpressiveTheme
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** «Imposta obiettivo» in cima alla scheda di una materia: si legge e si tocca, con o senza un obiettivo. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w400dp-h900dp-xhdpi")
class SubjectGoalButtonTest {
  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  private var taps = 0

  private fun show(goal: SubjectGoalHint?, fontScale: Float = 1f) = compose.setContent {
    ClassevivaExpressiveTheme(AppSettings()) {
      CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
        SubjectDetailBody(
          subject = "FISICA",
          grades = listOf(Grade(id = "v1", subject = "FISICA", valueLabel = "7", numericValue = 7.0, date = "2026-12-01", type = "Scritto")),
          goal = goal,
          onOpenGrade = {},
          onSetGoal = { taps++ },
        )
      }
    }
  }

  @Test
  fun withoutAGoalTheButtonSaysWhatItDoes() {
    show(goal = null)
    compose.onNode(hasText("Imposta obiettivo") and hasClickAction()).assertIsDisplayed().performClick()
    assertEquals(1, taps)
  }

  @Test
  fun theButtonIsStillThereWithLargeText() {
    show(goal = null, fontScale = 2f)
    compose.onNode(hasText("Imposta obiettivo") and hasClickAction()).assertIsDisplayed().performClick()
    assertEquals(1, taps)
  }

  @Test
  fun theGoalChipKeepsTheQuarter() {
    show(goal = subjectGoalHint(emptyList(), 7.25))
    compose.onNode(hasText("Obiettivo 7,25") and hasClickAction()).assertIsDisplayed()
  }

  @Test
  fun withAGoalItShowsTheGoalAndOpensItAgain() {
    show(goal = SubjectGoalHint(target = 8.0, progress = 0.5f, label = "Ti manca 1,0", reached = false))
    compose.onNode(hasText("Obiettivo 8,0") and hasClickAction()).assertIsDisplayed().performClick()
    compose.onNode(hasText("Ti manca 1,0")).assertIsDisplayed()
    assertEquals(1, taps)
  }

  @Test
  fun withOnlyABlueGradeTheGoalDoesNotSayThereAreNoGrades() {
    compose.setContent {
      ClassevivaExpressiveTheme(AppSettings()) {
        GoalContent(
          subject = "FISICA",
          grades = listOf(
            Grade(id = "v1", subject = "FISICA", valueLabel = "4", numericValue = 4.0, date = "2026-09-20", type = "Scritto", color = "blue"),
          ),
          initialValue = 7.0,
          hasGoal = false,
          periodLabel = "Trimestre",
          actionState = FluidActionState.Idle,
          onEdit = {},
          onDismiss = {},
          onClear = {},
          onSave = {},
        )
      }
    }
    compose.onNode(hasText("Nessun voto che fa media: l'obiettivo vale dal primo.")).assertIsDisplayed()
  }
}
