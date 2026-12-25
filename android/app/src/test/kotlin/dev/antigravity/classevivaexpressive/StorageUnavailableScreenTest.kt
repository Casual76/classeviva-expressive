package dev.antigravity.classevivaexpressive

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Test

/** L'accesso che non si apre: prima si riprova, e solo dopo un tentativo fallito si puo' ricominciare, sapendo che cosa si perde. */
class StorageUnavailableScreenTest : PageTest() {
  private var canStartOver by mutableStateOf(false)
  private var startOvers = 0

  private fun page(fontScale: Float = 1f, direction: LayoutDirection = LayoutDirection.Ltr) = show(fontScale, direction) {
    StorageUnavailableScreen(isRetrying = false, error = null, onRetry = {}, canStartOver = canStartOver, onStartOver = { startOvers++ })
  }

  @Test
  fun startingOverAppearsAfterAFailureAndTheOtherButtonStaysStill() {
    page()
    assertGone("Ricomincia")
    val before = button("Riprova").getUnclippedBoundsInRoot()
    canStartOver = true
    advance(1_500)
    button("Ricomincia").assertIsDisplayed()
    assertEquals(before, button("Riprova").getUnclippedBoundsInRoot())
  }

  @Test
  fun nothingIsDeletedWithoutSayingWhatAndAskingAgain() {
    canStartOver = true
    page()
    tap("Ricomincia")
    assertShown("si cancellano da questo dispositivo l’orario personalizzato, gli eventi che hai aggiunto, i colori delle materie, i punteggi, i «Fatto» dei compiti e i file scaricati")
    assertShown("Per rientrare ti serviranno le credenziali di Classeviva o la CIE")
    assertEquals(0, startOvers)
    tap("Annulla")
    assertEquals(0, startOvers)
    tap("Ricomincia")
    tap("Cancella e ricomincia")
    assertEquals(1, startOvers)
  }

  /** L'app chiusa con la conferma aperta: al ritorno si riparte da «Riprova», e la conferma non torna quando torna il tasto. */
  @Test
  fun theConfirmationNeverComesBackByItself() {
    canStartOver = true
    page()
    tap("Ricomincia")
    assertShown("Ricominciare da capo?")
    canStartOver = false
    advance(1_500)
    assertGone("Cancella e ricomincia")
    canStartOver = true
    advance(1_500)
    button("Ricomincia").assertIsDisplayed()
    assertGone("Cancella e ricomincia")
    assertEquals(0, startOvers)
  }

  @Test
  fun bothButtonsAreReachableWithLargeTextRightToLeft() {
    canStartOver = true
    page(fontScale = 2f, direction = LayoutDirection.Rtl)
    button("Riprova").assertExists()
    button("Ricomincia").assertExists()
  }
}
