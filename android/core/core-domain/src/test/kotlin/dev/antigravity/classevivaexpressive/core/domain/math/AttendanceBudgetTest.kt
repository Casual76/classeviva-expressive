package dev.antigravity.classevivaexpressive.core.domain.math

import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttendanceBudgetTest {

  // Lun 6, Mar 5, Mer 6, Gio 5, Ven 6 = 28 ore; sabato libero. Media giornaliera 28 / 5 = 5.6.
  private val template = TimetableTemplate(
    slots = day(1, 6) + day(2, 5) + day(3, 6) + day(4, 5) + day(5, 6),
  )

  private fun day(dayOfWeek: Int, hours: Int) = List(hours) { index ->
    TemplateSlot(dayOfWeek = dayOfWeek, time = "%02d:00".format(8 + index), durationMinutes = 60, subject = "S$index")
  }

  private var nextId = 0
  private fun record(date: String, type: AbsenceType = AbsenceType.ABSENCE, hours: Int? = null) =
    AbsenceRecord(id = "r${nextId++}", date = date, type = type, hours = hours, justified = false)

  @Test
  fun `con l'orario tipico le assenze valgono le ore di quel giorno`() {
    val budget = calculateAttendanceBudget(
      absences = listOf(
        record("2026-11-09"), // lunedi': 6 ore dall'orario
        record("2026-11-10", hours = 4), // il registro dice 4 ore
        record("2026-11-14"), // sabato senza lezioni: media giornaliera 5.6
      ),
      template = template,
    )
    assertEquals(3, budget.absentDays)
    assertEquals(15.6, budget.estimatedHoursMissed, 1e-9)
    assertEquals(28.0 * 33, budget.estimatedAnnualTotalHours, 1e-9)
    assertEquals(28.0 * 33 * 0.25, budget.estimatedAnnualHoursLimit, 1e-9)
    assertEquals((15.6 / (28.0 * 33)).toFloat(), budget.ratio, 1e-6f)
    assertFalse(budget.isWarning)
    assertFalse(budget.isCritical)
  }

  @Test
  fun `con l'orario vuoto si contano 30 ore a settimana e 6 al giorno`() {
    val budget = calculateAttendanceBudget(
      absences = listOf(
        record("2026-11-09"),
        record("2026-11-10", hours = 0), // fuori scala: si usa la media
        record("2026-11-11", hours = 11), // fuori scala: si usa la media
      ),
      template = TimetableTemplate(),
    )
    assertEquals(18.0, budget.estimatedHoursMissed, 1e-9)
    assertEquals(990.0, budget.estimatedAnnualTotalHours, 1e-9)
    assertEquals(247.5, budget.estimatedAnnualHoursLimit, 1e-9)
  }

  @Test
  fun `ritardi e uscite stimano solo le ore perse`() {
    val budget = calculateAttendanceBudget(
      absences = listOf(
        record("2026-11-09", AbsenceType.LATE, hours = 3), // entra alla terza: 2 ore
        record("2026-11-09", AbsenceType.LATE), // senza ora: 1
        record("2026-11-10", AbsenceType.LATE, hours = 9), // fuori scala: 1
        record("2026-11-10", AbsenceType.LATE, hours = 1), // fuori scala: 1
        record("2026-11-16", AbsenceType.EXIT, hours = 4), // lunedi' (6 ore), esce alla quarta: 3
        record("2026-11-16", AbsenceType.EXIT), // senza ora: 1
        record("2026-11-10", AbsenceType.EXIT, hours = 6), // martedi' ha 5 ore: almeno 1
      ),
      template = template,
    )
    assertEquals(0, budget.absentDays)
    assertEquals(4, budget.lateCount)
    assertEquals(3, budget.earlyExitCount)
    assertEquals(10.0, budget.estimatedHoursMissed, 1e-9)
    assertNull(budget.weekdayHotspot)
  }

  @Test
  fun `un ritardo breve si conta ma non pesa sulle ore`() {
    val budget = calculateAttendanceBudget(
      absences = listOf(record("2026-11-09", AbsenceType.LATE, hours = 0), record("2026-11-10", AbsenceType.LATE)),
      template = template,
    )
    assertEquals(2, budget.lateCount)
    assertEquals(1.0, budget.estimatedHoursMissed, 1e-9) // solo il ritardo senza ora
  }

  @Test
  fun `il giorno ricorrente compare solo dalla terza assenza`() {
    val three = listOf(record("2026-11-09"), record("2026-11-16"), record("2026-11-23"), record("2026-11-11"))
    assertEquals(1, calculateAttendanceBudget(three, template).weekdayHotspot)

    // due lunedi' di assenza e un ritardo di lunedi': i ritardi non fanno il giorno ricorrente
    val two = listOf(record("2026-11-09"), record("2026-11-16"), record("2026-11-23", AbsenceType.LATE, hours = 2))
    assertNull(calculateAttendanceBudget(two, template).weekdayHotspot)
    assertNull(calculateAttendanceBudget(emptyList(), template).weekdayHotspot)
  }

  @Test
  fun `soglie al 15 e al 25 per cento`() {
    // orario vuoto: 990 ore l'anno; ogni assenza vale 10 ore
    fun budgetFor(count: Int, maxRatio: Double = 0.25) = calculateAttendanceBudget(
      absences = List(count) { record(LocalDate.of(2026, 9, 14).plusDays(it.toLong()).toString(), hours = 10) },
      template = TimetableTemplate(),
      maxRatio = maxRatio,
    )
    budgetFor(14).let { assertFalse(it.isWarning); assertFalse(it.isCritical) } // 14.1%
    budgetFor(15).let { assertTrue(it.isWarning); assertFalse(it.isCritical) } // 15.2%
    budgetFor(24).let { assertTrue(it.isWarning); assertFalse(it.isCritical) } // 24.2%
    budgetFor(25).let { assertTrue(it.isWarning); assertTrue(it.isCritical) } // 25.3%
    budgetFor(15, maxRatio = 0.10).let { assertTrue(it.isCritical) }
    assertEquals(0f, budgetFor(0).ratio, 0f)
  }

  @Test
  fun `le settimane di scuola cambiano il monte ore`() {
    val budget = calculateAttendanceBudget(emptyList(), template, schoolWeeks = 30)
    assertEquals(840.0, budget.estimatedAnnualTotalHours, 1e-9)
    assertEquals(210.0, budget.estimatedAnnualHoursLimit, 1e-9)
  }
}
