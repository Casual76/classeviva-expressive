package dev.antigravity.classevivaexpressive

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaRepository
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardSnapshot
import dev.antigravity.classevivaexpressive.feature.communications.CommunicationsRoute
import dev.antigravity.classevivaexpressive.feature.communications.CommunicationsViewModel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.annotation.Config

/** La Bacheca dentro l'app con le sue schede: si sceglie, si segna letto e si torna, su ogni schermo. */
class BoardSelectionUiTest : PageTest() {

  private val marked = mutableListOf<String>()
  private val board = MutableStateFlow((1..4).map(::notice))
  private var left = 0

  private fun notice(i: Int) = Communication(
    id = "c$i", pubId = "c$i", evtCode = "CIR", title = "Circolare $i", contentPreview = "Testo", sender = "Scuola",
    date = "2026-12-1$i", read = i == 4, capabilityState = CapabilityState(),
  )

  private fun board(fontScale: Float = 1f, direction: LayoutDirection = LayoutDirection.Ltr) {
    val repository = mockk<CommunicationsRepository>(relaxed = true)
    every { repository.observeCommunications() } returns board
    every { repository.observeNotes() } returns flowOf(emptyList())
    coEvery { repository.markCommunicationsRead(any()) } answers {
      val ids = firstArg<Set<String>>()
      marked += ids
      board.value = board.value.map { if (it.id in ids) it.copy(read = true) else it }
      Result.success(Unit)
    }
    val dashboard = mockk<DashboardRepository>(relaxed = true)
    every { dashboard.observeDashboard() } returns flowOf(DashboardSnapshot())
    every { dashboard.latestDashboard() } returns null
    val viewModel = CommunicationsViewModel(repository, dashboard, mockk<AgendaRepository>(relaxed = true))
    show(fontScale, direction) {
      TopLevelNavigationSuite(currentRoute = "communications", showNavigationSuite = true, onNavigateRoute = { left++ }) {
        CommunicationsRoute(viewModel = viewModel)
      }
    }
  }

  private fun startSelecting() {
    // Con poco posto «Seleziona» sta nel menu della barra in alto, che ha lo stesso nome della scheda «Altro».
    if (buttons("Seleziona") == 0) {
      compose.onAllNodes(hasClickAction() and hasContentDescription("Altro"))[0].performClick()
      advance(1_500)
    }
    tap("Seleziona")
  }

  private fun chooseAndMark() {
    startSelecting()
    val words = words()
    listOf("Select", "Done", "selected", "More", "Back", "Close", "Search", "Updated", "Never").forEach {
      assertFalse("«$it» in: $words", Regex("\\b$it\\b").containsMatchIn(words))
    }
    val screen = compose.onAllNodes(isRoot()).fetchSemanticsNodes().first().boundsInRoot
    val action = button("Segna lette").fetchSemanticsNode().boundsInRoot
    assertTrue("«Segna lette» in vista: $action in $screen", action.width > 0 && action.left >= 0 && action.right <= screen.right && action.bottom <= screen.bottom)
    button("Fine").assertExists()

    compose.onNode(hasClickAction() and hasText("Circolare 1", substring = true)).performClick()
    advance(600)
    tap("Segna lette")
    assertEquals(listOf("c1"), marked)
    assertGone("Fine")
    assertEquals("nessuna scheda toccata per sbaglio", 0, left)
  }

  @Test
  fun onAPhone() {
    board()
    chooseAndMark()
  }

  @Test
  @Config(qualifiers = "en-rUS-w320dp-h700dp-xhdpi")
  fun onASmallPhoneWithTheTextAtTwoHundredPercent() {
    board(fontScale = 2f)
    chooseAndMark()
  }

  @Test
  @Config(qualifiers = "en-rUS-w360dp-h800dp-night-xhdpi")
  fun inRightToLeftInTheDark() {
    board(direction = LayoutDirection.Rtl)
    chooseAndMark()
  }

  @Test
  @Config(qualifiers = "en-rUS-w1280dp-h800dp-xhdpi")
  fun onATablet() {
    board()
    chooseAndMark()
  }

  @Test
  fun aNoticeArrivedMeanwhileIsNotMarked() {
    board()
    startSelecting()
    tap("Seleziona tutte")
    board.value = board.value + notice(5).copy(read = false)
    advance(600)
    tap("Segna lette")
    assertEquals(listOf("c1", "c2", "c3"), marked.sorted())
  }

  @Test
  fun theSelectionEndsByItselfWhenEverythingChosenWasReadElsewhere() {
    board()
    startSelecting()
    compose.onNode(hasClickAction() and hasText("Circolare 1", substring = true)).performClick()
    advance(600)
    board.value = board.value.map { if (it.id == "c1") it.copy(read = true) else it }
    advance(1_500)
    assertGone("Fine")
    button("Seleziona").assertExists()
  }

  @Test
  fun backLeavesTheSelectionAndNotThePage() {
    board()
    startSelecting()
    compose.activity.onBackPressedDispatcher.onBackPressed()
    advance(1_500)
    assertFalse("l'app resta aperta", compose.activity.isFinishing)
    button("Seleziona").assertExists()
    button("Aggiorna").assertExists()
  }
}
