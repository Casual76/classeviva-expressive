package dev.antigravity.classevivaexpressive.core.data.sync

import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Period

/**
 * Il registro nei voti non mette il codice del periodo, ma la sua posizione, la stessa che ha nell'elenco dei periodi.
 *
 * Il codice si aggiunge solo se la posizione indica un periodo solo e il nome scritto sul voto non ne indica un altro:
 * nel dubbio resta il confronto dei nomi e delle date.
 */
internal fun Grade.withPeriodCode(periods: List<Period>): Grade {
  if (!periodCode.isNullOrBlank() || periodPosition == null) return this
  val byPosition = periods.filter { it.order == periodPosition }.singleOrNull()?.takeIf { it.code.isNotBlank() } ?: return this
  val named = periods.filter { it.isNamed(period) }.singleOrNull()
  return if (named != null && named != byPosition) this else copy(periodCode = byPosition.code)
}

private fun Period.isNamed(name: String?): Boolean =
  !name.isNullOrBlank() && (name.equals(label, ignoreCase = true) || name.equals(description, ignoreCase = true))
