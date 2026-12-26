package dev.antigravity.classevivaexpressive.feature.grades

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ClassevivaExpressiveTheme
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Il simulatore nella finestra di una materia, su un telefono largo 360 dp: i comandi ci stanno e si leggono. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "it-rIT-w360dp-h780dp-xhdpi")
class GradeSimulatorLayoutTest {
  @get:Rule
  val compose = createAndroidComposeRule<ComponentActivity>()

  /** Quanto resta dentro la finestra: 360 meno il margine della finestra e il suo, per lato. */
  private val window = 280.dp

  private fun show(fontScale: Float) = compose.setContent {
    ClassevivaExpressiveTheme(AppSettings()) {
      CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
        Box(Modifier.verticalScroll(rememberScrollState()).width(window)) {
          SubjectDetailBody(
            subject = "FISICA",
            grades = listOf(Grade(id = "v1", subject = "FISICA", valueLabel = "7", numericValue = 7.0, date = "2026-12-01", type = "Scritto")),
            goal = null,
            onOpenGrade = {},
            onSetGoal = {},
            simulatorInitiallyOpen = true,
          )
        }
      }
    }
  }

  private fun assertTheControlsFit(fontScale: Float) {
    show(fontScale)
    val add = compose.onNode(hasText("Aggiungi voto") and hasClickAction()).performScrollTo()
    val bounds = add.getUnclippedBoundsInRoot()
    assertTrue("«Aggiungi voto» e' alto ${bounds.height} e largo ${bounds.width}", bounds.height < 60.dp * fontScale && bounds.width > 120.dp)
    compose.onNodeWithText("Peso 50%").performScrollTo().performClick()
    add.performScrollTo().performClick()
    // Il voto messo da parte, col peso scelto.
    compose.onNodeWithText("Con 2 voti ipotetici").assertExists()
  }

  /** I tasti in fondo alla finestra dell'obiettivo: tre quando un obiettivo c'e' gia'. */
  private fun assertTheGoalButtonsFit(fontScale: Float) {
    compose.setContent {
      ClassevivaExpressiveTheme(AppSettings()) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
          // Qui il margine della finestra e' dentro il contenuto. La finestra non scorre e puo' essere piu' bassa del
          // contenuto: ai tasti si arriva solo se scorre lui.
          Box(Modifier.width(window + 48.dp).height(320.dp)) {
            GoalContent(
              subject = "FISICA", grades = emptyList(), initialValue = 8.0, hasGoal = true, periodLabel = "Trimestre",
              actionState = FluidActionState.Idle, onEdit = {}, onDismiss = {}, onClear = {}, onSave = {},
            )
          }
        }
      }
    }
    for (label in listOf("Rimuovi", "Annulla", "Salva")) {
      val bounds = compose.onNode((hasText(label) or hasContentDescription(label)) and hasClickAction()).performScrollTo().getUnclippedBoundsInRoot()
      assertTrue("«$label» e' alto ${bounds.height} e largo ${bounds.width}, da ${bounds.left} a ${bounds.right}",
        bounds.height < 60.dp * fontScale && bounds.width > 60.dp && bounds.left >= 24.dp && bounds.right <= window + 24.dp)
    }
  }

  @Test
  fun theGoalButtonsFitOnANarrowPhone() = assertTheGoalButtonsFit(1f)

  @Test
  fun theGoalButtonsFitWithLargeText() = assertTheGoalButtonsFit(1.3f)

  @Test
  fun theButtonsFitOnANarrowPhone() = assertTheControlsFit(1f)

  @Test
  fun theButtonsFitWithLargeText() = assertTheControlsFit(1.3f)
}
