package dev.antigravity.classevivaexpressive.core.domain.model

import java.time.LocalDate

/** Il periodo che le pagine aprono da sole: quello scelto, o quello di oggi, o l'ultimo iniziato. */
fun selectCurrentPeriodCode(
  periods: List<Period>,
  selectedCode: String?,
  today: LocalDate = LocalDate.now(),
): String? {
  if (!selectedCode.isNullOrBlank() && periods.any { it.code == selectedCode }) return selectedCode
  return periods
    .sortedBy { it.order }
    .firstOrNull { period ->
      val start = period.startDate.toLocalDateOrNull()
      val end = period.endDate.toLocalDateOrNull()
      start != null && end != null && !today.isBefore(start) && !today.isAfter(end)
    }?.code
    ?: periods
      .sortedBy { it.order }
      .lastOrNull { period ->
        val start = period.startDate.toLocalDateOrNull()
        start != null && !today.isBefore(start)
      }?.code
    ?: periods.sortedBy { it.order }.firstOrNull()?.code
}

/** I voti di un periodo: quello dichiarato dal registro (codice o nome), altrimenti quello della data. */
fun filterGradesByPeriod(
  grades: List<Grade>,
  periods: List<Period>,
  periodCode: String?,
): List<Grade> {
  if (periodCode.isNullOrBlank()) return grades
  val period = periods.firstOrNull { it.code == periodCode } ?: return grades
  val start = period.startDate.toLocalDateOrNull()
  val end = period.endDate.toLocalDateOrNull()
  return grades.filter { grade ->
    // The register's declared period wins over its registration date. Teachers can publish a
    // first-period mark after the next period has started; it must not count in both periods.
    val declaredPeriod = periods.firstOrNull { it.code == grade.periodCode }
      ?: grade.period?.takeIf(String::isNotBlank)?.let { label ->
        periods.filter {
          label.equals(it.label, ignoreCase = true) || label.equals(it.description, ignoreCase = true)
        }.singleOrNull()
      }
    when {
      declaredPeriod != null -> declaredPeriod.code == periodCode
      start != null && end != null -> {
        val date = grade.date.toLocalDateOrNull()
        date != null && !date.isBefore(start) && !date.isAfter(end)
      }
      else -> false
    }
  }
}

private fun String.toLocalDateOrNull(): LocalDate? {
  return runCatching { LocalDate.parse(this) }.getOrNull()
}
