package dev.antigravity.classevivaexpressive.feature.dashboard

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Home a due colonne sul tablet (collaudo Tab S9, 8.0.0-beta.1): a fine scorrimento la colonna piu' corta finiva sotto
 * la barra in alto compattata, con la sua testata «In arrivo» sotto il titolo «Media 7,0». La colonna corta segue la
 * pagina finche' puo' e poi si ferma sotto la barra (o, se e' piu' alta della fascia libera, col fondo sopra la tab bar),
 * senza mai uscire dalla riga delle due colonne.
 *
 * Le misure sono in pixel, nelle coordinate della lista: 0 e' dove finisce la barra in alto.
 */
class DashboardStickyColumnTest {

  // La fascia libera fra la barra in alto e lo spazio della tab bar.
  private val bandTop = 0f
  private val bandBottom = 600f

  @Test
  fun `a riposo, con la colonna sotto la barra, non si sposta niente`() {
    assertEquals(0f, stickyColumnShift(columnTop = 180f, columnHeight = 400f, rowHeight = 900f, bandTop, bandBottom))
    assertEquals(0f, stickyColumnShift(columnTop = 0f, columnHeight = 400f, rowHeight = 900f, bandTop, bandBottom))
  }

  @Test
  fun `una colonna che sta nella fascia si ferma sotto la barra`() {
    assertEquals(120f, stickyColumnShift(columnTop = -120f, columnHeight = 400f, rowHeight = 900f, bandTop, bandBottom))
    // Con la barra piu' bassa (il velo) si ferma piu' giu'.
    assertEquals(150f, stickyColumnShift(columnTop = -120f, columnHeight = 400f, rowHeight = 900f, bandTop = 30f, bandBottom))
  }

  @Test
  fun `non passa mai il fondo della riga`() {
    // A fine riga la colonna corta finisce dove finisce la lunga.
    assertEquals(500f, stickyColumnShift(columnTop = -700f, columnHeight = 400f, rowHeight = 900f, bandTop, bandBottom))
  }

  @Test
  fun `una colonna piu' alta della fascia scorre finche' il suo fondo non arriva sopra la tab bar`() {
    // Il fondo (a 300 + 700 = 1000) e' ancora sotto la fascia: scorre con la pagina.
    assertEquals(0f, stickyColumnShift(columnTop = 300f, columnHeight = 700f, rowHeight = 1100f, bandTop, bandBottom))
    assertEquals(0f, stickyColumnShift(columnTop = -100f, columnHeight = 700f, rowHeight = 1100f, bandTop, bandBottom))
    // Il fondo arriverebbe a 500, sopra la fascia che finisce a 600: si ferma li'.
    assertEquals(100f, stickyColumnShift(columnTop = -200f, columnHeight = 700f, rowHeight = 1100f, bandTop, bandBottom))
  }

  @Test
  fun `la colonna lunga, o due colonne uguali, non si spostano`() {
    assertEquals(0f, stickyColumnShift(columnTop = -300f, columnHeight = 900f, rowHeight = 900f, bandTop, bandBottom))
    assertEquals(0f, stickyColumnShift(columnTop = -300f, columnHeight = 0f, rowHeight = 0f, bandTop, bandBottom))
  }
}
