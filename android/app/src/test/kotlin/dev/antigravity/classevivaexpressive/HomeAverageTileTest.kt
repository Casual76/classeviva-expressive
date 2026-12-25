package dev.antigravity.classevivaexpressive

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.feature.dashboard.DashboardRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.DashboardUiState
import dev.antigravity.classevivaexpressive.feature.dashboard.DashboardViewModel
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** La media di Home e' un numero: su un telefono stretto, col testo grande e coi voti nuovi accanto, si legge intera. */
@Config(application = Application::class, sdk = [35], qualifiers = "en-rUS-w360dp-h900dp-xhdpi")
class HomeAverageTileTest : PageTest() {

  @Test fun largeTextWithManyNewGrades() = assertWhole("7,46", fontScale = 1.3f, newGrades = 123)

  @Test fun aLittleLargerTextWithManyNewGrades() = assertWhole("10,00", fontScale = 1.15f, newGrades = 123)

  @Test fun largerTextWithSomeNewGrades() = assertWhole("10,00", fontScale = 1.49f, newGrades = 12)

  private fun assertWhole(average: String, fontScale: Float, newGrades: Int) {
    val viewModel = mockk<DashboardViewModel>(relaxed = true)
    val snapshot = DashboardSnapshot(
      averageLabel = average,
      averageNumeric = average.replace(',', '.').toDouble(),
      unseenGrades = List(newGrades) { Grade("$it", "Storia", "8", 8.0, date = "2026-10-12", type = "Orale") },
    )
    every { viewModel.state } returns MutableStateFlow(DashboardUiState(snapshot = snapshot))
    show(fontScale) { DashboardRoute({}, {}, {}, {}, {}, viewModel = viewModel) }

    val layouts = mutableListOf<TextLayoutResult>()
    compose.onNodeWithText(average, useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    val layout = layouts.single()
    assertTrue("larghezza ${layout.size.width}, massimo ${layout.layoutInput.constraints.maxWidth}", layout.size.width > 0 && !layout.isLineEllipsized(0) && !layout.hasVisualOverflow)
  }
}
