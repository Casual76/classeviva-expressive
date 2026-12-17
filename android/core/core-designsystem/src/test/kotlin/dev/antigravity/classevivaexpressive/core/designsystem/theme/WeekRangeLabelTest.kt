package dev.antigravity.classevivaexpressive.core.designsystem.theme

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class WeekRangeLabelTest {
  private val today = LocalDate.of(2026, 12, 17)

  private fun label(start: LocalDate, days: Long = 6) = weekRangeLabel(start, start.plusDays(days), today)

  @Test
  fun theMonthIsSaidOnceWhenTheWeekStaysInside() {
    assertEquals("14 – 20 dicembre", label(LocalDate.of(2026, 12, 14)))
    assertEquals("30 novembre – 6 dicembre", label(LocalDate.of(2026, 11, 30)))
  }

  @Test
  fun theYearIsSaidOnlyWhenItIsNotThisOne() {
    assertEquals("28 dicembre – 3 gennaio 2027", label(LocalDate.of(2026, 12, 28)))
    assertEquals("15 – 20 settembre 2025", label(LocalDate.of(2025, 9, 15), days = 5))
  }
}
