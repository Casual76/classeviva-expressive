package dev.antigravity.classevivaexpressive

import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.FluidColumnsDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La barra delle schede centrata sul tablet in orizzontale (collaudo Tab S9, 8.0.0-beta.1): aperta era larga 448 dp
 * (5 schede da 88 piu' il bordo) sopra una pagina a tre colonne da 360 dp, e sporgeva di 24 dp nelle colonne ai lati,
 * coprendo il bordo destro della card «Prossima scadenza» della Home.
 */
class FloatingTabBarWidthTest {

  private val tabS9Landscape = 1205.dp
  private val margins = FluidFloatingTabBarDefaults.HorizontalMargin * 2

  @Test
  fun `sul tablet in orizzontale la barra sta dentro la colonna centrale`() {
    val max = floatingTabBarMaxWidth(windowWidth = tabS9Landscape, fontScale = 1f)
    val column = (FluidColumnsDefaults.WideContentMaxWidth - FluidColumnsDefaults.Spacing * 2) / 3
    assertEquals(column + margins, max)
    // Il vetro della barra (senza i margini di chi la posa) non passa il bordo della colonna.
    assertTrue(max - margins <= column)
  }

  @Test
  fun `una finestra appena larga per tre colonne usa la colonna vera, non quella massima`() {
    val window = 1110.dp
    val content = window - 40.dp
    val column = (content - FluidColumnsDefaults.Spacing * 2) / 3
    assertEquals(column + margins, floatingTabBarMaxWidth(windowWidth = window, fontScale = 1f))
  }

  @Test
  fun `con una o due colonne la barra resta quella di sempre`() {
    // Telefono, tablet in verticale (due colonne: la barra sta a cavallo dello spazio fra le due, simmetrica).
    assertEquals(TabBarMaxWidth, floatingTabBarMaxWidth(windowWidth = 412.dp, fontScale = 1f))
    assertEquals(TabBarMaxWidth, floatingTabBarMaxWidth(windowWidth = 800.dp, fontScale = 1f))
  }

  @Test
  fun `col testo grande le colonne calano e la barra si riprende il suo spazio`() {
    // Al 130% la colonna minima cresce e la pagina passa a due colonne: niente bordo di colonna sotto la barra.
    assertEquals(TabBarMaxWidth, floatingTabBarMaxWidth(windowWidth = tabS9Landscape, fontScale = 1.3f))
    assertEquals(TabBarMaxWidth, floatingTabBarMaxWidth(windowWidth = tabS9Landscape, fontScale = 2f))
  }

  @Test
  fun `una larghezza non nota non stringe la barra`() {
    assertEquals(TabBarMaxWidth, floatingTabBarMaxWidth(windowWidth = androidx.compose.ui.unit.Dp.Infinity, fontScale = 1f))
    assertEquals(TabBarMaxWidth, floatingTabBarMaxWidth(windowWidth = 0.dp, fontScale = 1f))
  }
}
