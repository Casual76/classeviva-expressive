package dev.antigravity.classevivaexpressive.core.data.sync

import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GradePeriodCodeTest {
  /** Con due periodi le posizioni sono 1 e 3, non 1 e 2. */
  private val first = period("Q1", 1, "1° PERIODO")
  private val second = period("Q3", 3, "2° PERIODO")

  @Test fun thePositionGivesTheCode() {
    assertEquals("Q1", code(grade(1, "1° PERIODO"), first, second))
    assertEquals("Q3", code(grade(3, "2° periodo"), first, second))
    assertEquals("senza nome", "Q3", code(grade(3, null), first, second))
    assertEquals("nomi uguali", "Q3", code(grade(3, "PERIODO"), period("Q1", 1, "PERIODO"), period("Q3", 3, "PERIODO")))
  }

  @Test fun inDoubtTheGradeStaysAsItWas() {
    assertNull("posizione sconosciuta", code(grade(2, "2° PERIODO"), first, second))
    assertNull("senza posizione", code(grade(null, "1° PERIODO"), first, second))
    assertNull("il nome dice un altro periodo", code(grade(1, "2° PERIODO"), first, second))
    assertNull("posizione ripetuta", code(grade(0, null), period("Q1", 0, "A"), period("Q3", 0, "B")))
    assertNull("periodi non ancora letti", code(grade(1, "1° PERIODO")))
    assertEquals("un codice del registro vince", "X", code(grade(1, "1° PERIODO").copy(periodCode = "X"), first, second))
  }

  private fun code(grade: Grade, vararg periods: Period) = grade.withPeriodCode(periods.toList()).periodCode

  private fun period(code: String, position: Int, name: String) =
    Period(code, position, name, name, isFinal = false, startDate = "", endDate = "")

  private fun grade(position: Int?, name: String?) = Grade(
    id = "1", subject = "Storia", valueLabel = "7", numericValue = 7.0, date = "2026-10-24", type = "Orale",
    period = name, periodPosition = position,
  )
}
