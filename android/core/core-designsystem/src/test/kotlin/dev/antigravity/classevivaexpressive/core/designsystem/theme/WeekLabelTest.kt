package dev.antigravity.classevivaexpressive.core.designsystem.theme

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class WeekLabelTest {
  private fun label(start: LocalDate, days: Long = 6) = weekLabel(start, start.plusDays(days))

  @Test
  fun theMonthIsSaidOnceWhenTheWeekStaysInside() {
    assertEquals(WeekLabel("14 – 20 dicembre"), label(LocalDate.of(2026, 12, 14)))
    assertEquals(WeekLabel("15 – 20 settembre"), label(LocalDate.of(2025, 9, 15), days = 5))
  }

  @Test
  fun acrossTwoMonthsTheyAreShortOnScreenAndWholeForTalkBack() {
    assertEquals(
      WeekLabel("30 nov – 6 dic", spoken = "30 novembre – 6 dicembre"),
      label(LocalDate.of(2026, 11, 30)),
    )
    assertEquals(
      WeekLabel("28 dic – 3 gen", spoken = "28 dicembre – 3 gennaio"),
      label(LocalDate.of(2026, 12, 28)),
    )
  }
}
