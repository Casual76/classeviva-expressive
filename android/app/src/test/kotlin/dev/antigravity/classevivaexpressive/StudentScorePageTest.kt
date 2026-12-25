package dev.antigravity.classevivaexpressive

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreSnapshot
import dev.antigravity.classevivaexpressive.feature.dashboard.StudentScoreRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.StudentScoreViewModel
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.robolectric.annotation.Config

/** La pagina «Punteggio»: un nome, un giudizio, e niente finche' non ci sono voti. */
@Config(qualifiers = "en-rUS-w360dp-h1400dp-xhdpi")
class StudentScorePageTest : PageTest() {
  private val about = "Lo calcola l'app da media, assenze, ritardi, uscite e voti dal 7 in su: non è un dato del registro."

  private fun score(value: Double, label: String, day: Long) =
    StudentScoreSnapshot(value, label, day * 86_400_000L, emptyList(), "")

  private fun open(current: Flow<StudentScoreSnapshot?>, saved: List<StudentScoreSnapshot> = emptyList(), fontScale: Float = 1f) {
    val repository = mockk<StudentScoreRepository>(relaxed = true)
    every { repository.observeCurrentScore() } returns current
    every { repository.observeSnapshots() } returns flowOf(saved)
    val viewModel = StudentScoreViewModel(repository)
    show(fontScale) { StudentScoreRoute(onBack = {}, viewModel = viewModel) }
  }

  @Test
  fun withoutGradesThePageSaysWhyItIsEmpty() {
    open(flowOf(null))
    assertShown("Punteggio")
    assertShown("Ancora nessun punteggio")
    assertShown("Arriva con i primi voti che fanno media. $about")
    assertGone("Condividi")
    assertGone("Confronta")
  }

  @Test
  fun withLargeTextOnANarrowPhoneTheWholeSentenceIsRead() {
    open(flowOf(score(72.0, "Molto buono", 20_002)), fontScale = 1.5f)
    val layouts = mutableListOf<TextLayoutResult>()
    compose.onNodeWithText(about, useUnmergedTree = true).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    val layout = layouts.single()
    assertFalse(layout.hasVisualOverflow || layout.isLineEllipsized(layout.lineCount - 1))
  }

  @Test
  fun beforeTheDataItDoesNotSayThereAreNoGrades() {
    open(MutableSharedFlow())
    assertFalse(words(), words().contains("Ancora nessun punteggio"))
  }

  @Test
  fun theOldScoresUseTheSameWordsAsToday() {
    // Il 72 di ieri era salvato come «Solido», mentre sotto l'arco lo stesso 72 era «Molto buono».
    open(flowOf(score(72.0, "Molto buono", 20_002)), listOf(score(72.0, "Solido", 20_001), score(50.0, "Da rilanciare", 20_000)))
    assertShown("Molto buono")
    assertShown(about)
    tap("Tutti i calcoli")
    assertShown("Discreto")
    assertFalse(words(), words().contains("Solido") || words().contains("Da rilanciare") || words().contains("Media studente"))
    assertEquals(1, buttons("Condividi"))
  }
}
