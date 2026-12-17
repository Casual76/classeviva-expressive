package dev.antigravity.classevivaexpressive.feature.communications

import dev.antigravity.fluidengine.ui.fluid.FluidSelectionMode
import dev.antigravity.fluidengine.ui.fluid.FluidSelectionState

/*
 * La selezione delle circolari non lette.
 *
 * «Seleziona tutto» vuol dire le circolari che si vedono in quel momento: una arrivata un attimo dopo non si segna
 * letta da sola. Il testimone che l'engine conserva con la selezione e' quindi l'elenco di quelle circolari.
 */

private const val ScopeSeparator = "\n"

private fun FluidSelectionState<String>.scope(): Set<String> =
  snapshot.orEmpty().split(ScopeSeparator).filterTo(linkedSetOf(), String::isNotEmpty)

private fun FluidSelectionState<String>.chosen(): Set<String> = when (val current = mode) {
  is FluidSelectionMode.Explicit -> current.keys
  is FluidSelectionMode.AllExcept -> scope() - current.excluded
}

/** Sceglie tutte le circolari di [selectable], e solo quelle. */
internal fun FluidSelectionState<String>.selectAllOf(selectable: Set<String>) {
  selectAll(snapshot = selectable.sorted().joinToString(ScopeSeparator))
}

/** Le circolari scelte fra quelle che si possono ancora segnare. */
internal fun FluidSelectionState<String>.chosenAmong(selectable: Set<String>): Set<String> =
  chosen() intersect selectable

/**
 * Riporta la selezione sulle circolari di adesso, dopo una sincronizzazione o un filtro: quelle uscite dall'elenco
 * escono anche dalla selezione, quelle nuove non ci entrano.
 *
 * @return vero se la selezione e' finita, perche' tutto quello che era scelto e' stato letto.
 */
internal fun FluidSelectionState<String>.settleOn(selectable: Set<String>): Boolean {
  val before = chosen()
  val after = before intersect selectable
  if (before.isNotEmpty() && after.isEmpty()) return true
  val listChanged = isAllExcept && scope() != selectable
  if (listChanged || before != after) {
    clear()
    after.forEach(::select)
  }
  return false
}
