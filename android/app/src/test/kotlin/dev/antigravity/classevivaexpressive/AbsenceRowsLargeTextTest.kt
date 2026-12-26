package dev.antigravity.classevivaexpressive

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.classevivaexpressive.core.domain.model.AbsencesRepository
import dev.antigravity.classevivaexpressive.feature.absences.AbsencesRoute
import dev.antigravity.classevivaexpressive.feature.absences.AbsencesViewMode
import dev.antigravity.classevivaexpressive.feature.absences.AbsencesViewModel
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** Su un telefono stretto col testo al 200% la pillola lasciava alla data una colonna di due lettere. */
@Config(qualifiers = "en-rUS-w360dp-h640dp-xhdpi")
class AbsenceRowsLargeTextTest : PageTest() {
  private val exit = AbsenceRecord("sito", "2026-11-20", AbsenceType.EXIT, hours = 4, justified = false)

  private fun open(): AbsencesViewModel {
    val repository = mockk<AbsencesRepository>(relaxed = true)
    every { repository.observeAbsences() } returns flowOf(
      listOf(exit, AbsenceRecord("fatta", "2026-11-10", AbsenceType.ABSENCE, hours = 5, justified = true)),
    )
    every { repository.observeAbsencesStuckSince() } returns flowOf(null)
    val viewModel = AbsencesViewModel(repository)
    show(fontScale = 2f) { AbsencesRoute(viewModel = viewModel) }
    return viewModel
  }

  private fun scrollTo(value: String) {
    compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(value, substring = true))
    advance(600)
  }

  /** L'ultima, dall'alto: nel calendario la stessa riga sta anche sopra, sotto «Da giustificare». */
  private fun text(value: String): SemanticsNode =
    compose.onAllNodes(hasText(value), useUnmergedTree = true).fetchSemanticsNodes().maxBy { it.positionInRoot.y }

  private fun assertReadable(value: String) {
    val layouts = mutableListOf<TextLayoutResult>()
    text(value).config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
    val layout = layouts.single()
    assertTrue("«$value» su ${layout.lineCount} righe, largo ${layout.size.width} px", layout.lineCount <= 2)
  }

  @Test
  fun theDateAndTheKindKeepTheRowInTheList() {
    open()
    scrollTo("Ven 20 nov 2026")
    assertReadable("Ven 20 nov 2026")
    assertReadable("Uscita · 4ª ora")
  }

  @Test
  fun inTheCalendarTheLabelGoesUnderTheDate() {
    val viewModel = open()
    viewModel.setViewMode(AbsencesViewMode.Calendar)
    viewModel.selectCalendarDate(exit.date)
    advance(1_500)
    // La legenda, che sta solo nel calendario.
    scrollTo("Ritardo")
    assertReadable("Ven 20 nov 2026")
    val date = text("Ven 20 nov 2026")
    val label = text("Da giustificare")
    assertTrue(
      "la pillola parte a ${label.positionInRoot.y}, la data finisce a ${date.positionInRoot.y + date.size.height}",
      label.positionInRoot.y >= date.positionInRoot.y + date.size.height,
    )
  }
}
