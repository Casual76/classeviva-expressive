package dev.antigravity.classevivaexpressive

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Test

/** Chi arriva con una password disattivata trova scritto che cosa fare, prima ancora di sbagliare. */
class LoginMethodsNoteTest : PageTest() {
  @Test
  fun theLoginPageSaysPasswordsMayBeOffAndSpidIsMissing() {
    show { LoginScreen(isLoading = false, error = null, onClearError = {}, onLogin = { _, _ -> }) }
    assertNote()
  }

  @Test
  fun theReauthenticationSheetSaysItToo() {
    show { AuthenticationSheet(true, "S1234567X", false, null, {}, {}, { _, _ -> }, {}) }
    assertNote()
    button("Accedi").assertExists()
  }

  /** Il foglio con l'errore, il testo grande e da destra a sinistra: la riga in piu' non spinge fuori i tasti. */
  @Test
  fun theButtonsStayReachableWithAnErrorAndLargeText() {
    show(fontScale = 2f, direction = LayoutDirection.Rtl) {
      AuthenticationSheet(true, "S1234567X", false, "Classeviva non ha accettato username e password.", {}, {}, { _, _ -> }, {})
    }
    for (label in listOf("Entra con Carta d’Identità (CIE)", "Continua offline")) button(label).assertIsDisplayed()
  }

  private fun assertNote() {
    assertShown("Molte scuole hanno disattivato username e password")
    assertShown("entrare con la CIE")
    assertShown("SPID non è ancora supportato")
  }
}
