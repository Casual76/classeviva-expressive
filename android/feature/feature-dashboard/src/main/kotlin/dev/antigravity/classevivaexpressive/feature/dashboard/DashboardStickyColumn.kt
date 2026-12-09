package dev.antigravity.classevivaexpressive.feature.dashboard

/**
 * Di quanto scendere la colonna piu' corta della Home a due colonne, perche' resti in vista mentre la lunga scorre.
 *
 * Le due colonne stanno in un elemento solo della lista: a fine scorrimento la corta era gia' finita in alto, con la
 * sua testata sotto la barra compattata e il suo titolo («In arrivo» sotto «Media 7,0», collaudo Tab S9). Ora la corta
 * segue la pagina finche' la sua cima arriva sotto la barra e li' si ferma; se e' piu' alta della fascia libera,
 * scorre finche' il suo fondo non arriva sopra la tab bar. Non scende mai oltre il fondo della riga ([rowHeight]), dove
 * finisce la colonna lunga: a fine pagina le due colonne finiscono insieme.
 *
 * Tutto in pixel, nelle coordinate della lista (0 dove finisce la barra in alto).
 *
 * @param columnTop dove sta la cima della colonna (e della riga) adesso.
 * @param bandTop, bandBottom la fascia libera fra la barra in alto (col suo velo) e lo spazio della tab bar.
 * @return lo spostamento verso il basso, fra 0 e `rowHeight - columnHeight`.
 */
internal fun stickyColumnShift(
  columnTop: Float,
  columnHeight: Float,
  rowHeight: Float,
  bandTop: Float,
  bandBottom: Float,
): Float {
  val room = rowHeight - columnHeight
  if (room <= 0f) return 0f
  val wanted = if (columnHeight <= bandBottom - bandTop) {
    bandTop - columnTop
  } else {
    bandBottom - (columnTop + columnHeight)
  }
  return wanted.coerceIn(0f, room)
}
