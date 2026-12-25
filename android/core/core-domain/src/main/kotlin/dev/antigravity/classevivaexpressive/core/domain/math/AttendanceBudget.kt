package dev.antigravity.classevivaexpressive.core.domain.math

import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import java.time.LocalDate

/**
 * Quanto del monte ore annuale e' gia' stato perso: la regola del 25% (art. 14 DPR 122/2009) per
 * cui oltre un quarto di ore di assenza l'anno non e' valido.
 *
 * E' una **stima**: le ore perse si ricavano dall'orario tipico ([TimetableTemplate]) quando il
 * registro non le dice, e il monte ore e' ore settimanali per settimane di scuola.
 */
data class AttendanceBudgetSnapshot(
  /** Giorni di assenza intera (date distinte). */
  val absentDays: Int,
  val lateCount: Int,
  val earlyExitCount: Int,
  val estimatedHoursMissed: Double,
  /** Le ore che si possono perdere nell'anno ([estimatedAnnualTotalHours] per la soglia). */
  val estimatedAnnualHoursLimit: Double,
  val estimatedAnnualTotalHours: Double,
  /** Ore perse sul monte ore annuale (0.25 = 25%). */
  val ratio: Float,
  /** Oltre il 15%: da tenere d'occhio. */
  val isWarning: Boolean,
  /** Alla soglia o oltre. */
  val isCritical: Boolean,
  /** Il giorno della settimana ISO (1 = lunedi' .. 7 = domenica) in cui si manca piu' spesso, se ricorre almeno 3 volte. */
  val weekdayHotspot: Int?,
)

/** Ore settimanali usate quando l'orario tipico e' ancora vuoto. */
const val FallbackWeeklyHours: Double = 30.0

/** Soglia di attenzione, prima di quella critica. */
const val AttendanceWarningRatio: Float = 0.15f

private const val HotspotMinimumCount = 3

fun calculateAttendanceBudget(
  absences: List<AbsenceRecord>,
  template: TimetableTemplate,
  schoolWeeks: Int = 33,
  maxRatio: Double = 0.25,
): AttendanceBudgetSnapshot {
  val hoursByDay: Map<Int, Double> = template.withOverridesApplied().slots
    .filter { it.durationMinutes > 0 }
    .groupBy { it.dayOfWeek.coerceIn(1, 7) }
    .mapValues { (_, slots) -> slots.sumOf { it.durationMinutes / 60.0 } }
  val templateWeeklyHours = hoursByDay.values.sum()
  val weeklyHours = if (templateWeeklyHours > 0.0) templateWeeklyHours else FallbackWeeklyHours
  val activeDays = hoursByDay.count { it.value > 0.0 }
  val dailyAverage = weeklyHours / activeDays.coerceAtLeast(5)

  fun hoursOn(date: String): Double {
    val day = isoWeekday(date) ?: return dailyAverage
    return hoursByDay[day]?.takeIf { it > 0.0 } ?: dailyAverage
  }

  var hoursMissed = 0.0
  absences.forEach { record ->
    val hours = record.hours
    hoursMissed += when (record.type) {
      AbsenceType.ABSENCE ->
        if (hours != null && hours in 1..10) hours.toDouble() else hoursOn(record.date)
      // Per un ritardo il registro da' l'ora di entrata: entrare alla terza vuol dire averne perse due.
      // Zero e' un ritardo breve: si conta fra i ritardi, ma non toglie un'ora.
      AbsenceType.LATE -> when {
        hours == 0 -> 0.0
        hours != null && hours in 2..8 -> (hours - 1).toDouble()
        else -> 1.0
      }
      // Per un'uscita da' l'ora in cui si esce: da quella in poi, fino alla fine della giornata.
      AbsenceType.EXIT ->
        if (hours != null && hours in 1..10) (hoursOn(record.date) - (hours - 1)).coerceAtLeast(1.0) else 1.0
    }
  }

  val annualTotal = weeklyHours * schoolWeeks.coerceAtLeast(1)
  val ratio = (hoursMissed / annualTotal).toFloat()
  val hotspot = absences
    .asSequence()
    .filter { it.type == AbsenceType.ABSENCE }
    .mapNotNull { isoWeekday(it.date) }
    .groupingBy { it }
    .eachCount()
    .entries
    .sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })
    .firstOrNull()
    ?.takeIf { it.value >= HotspotMinimumCount }
    ?.key

  return AttendanceBudgetSnapshot(
    absentDays = absences.filter { it.type == AbsenceType.ABSENCE }.map { it.date.take(10) }.distinct().size,
    lateCount = absences.count { it.type == AbsenceType.LATE },
    earlyExitCount = absences.count { it.type == AbsenceType.EXIT },
    estimatedHoursMissed = hoursMissed,
    estimatedAnnualHoursLimit = annualTotal * maxRatio,
    estimatedAnnualTotalHours = annualTotal,
    ratio = ratio,
    isWarning = ratio >= AttendanceWarningRatio,
    isCritical = ratio >= maxRatio.toFloat(),
    weekdayHotspot = hotspot,
  )
}

private fun isoWeekday(date: String): Int? =
  runCatching { LocalDate.parse(date.take(10)).dayOfWeek.value }.getOrNull()
