package dev.antigravity.classevivaexpressive.core.designsystem.theme

import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Bacheca, Compiti, Didattica, Documenti e Docenti nel pannello stretto accanto al dettaglio (Tab S9 in orizzontale):
 * il campo di ricerca sempre aperto teneva libero, fra «indietro» e «aggiorna», il posto del titolo agganciato anche
 * col titolo grande in vista, un vuoto di circa 100 dp. Nel pannello la ricerca a riposo e' la lente.
 */
class ListPaneSearchTest {

  @Test
  fun `nel pannello stretto la ricerca a riposo e' la lente`() {
    assertEquals(FluidSearchBehavior.CollapseToButton, listPaneSearchBehavior(inPane = true, query = ""))
  }

  @Test
  fun `a tutta larghezza la ricerca resta quella di sempre`() {
    assertEquals(FluidSearchBehavior.Automatic, listPaneSearchBehavior(inPane = false, query = ""))
    assertEquals(FluidSearchBehavior.Automatic, listPaneSearchBehavior(inPane = false, query = "verifica"))
  }

  @Test
  fun `una ricerca con del testo non si nasconde dentro la lente`() {
    assertEquals(FluidSearchBehavior.Automatic, listPaneSearchBehavior(inPane = true, query = "verifica"))
    assertEquals(FluidSearchBehavior.CollapseToButton, listPaneSearchBehavior(inPane = true, query = "   "))
  }
}
