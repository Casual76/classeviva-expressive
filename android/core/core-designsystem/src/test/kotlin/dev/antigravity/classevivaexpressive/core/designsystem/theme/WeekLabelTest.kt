package dev.antigravity.classevivaexpressive.core.designsystem.theme

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class WeekLabelTest {
  private val today = LocalDate.of(2026, 12, 17)

  private fun label(start: LocalDate, days: Long = 6) = weekLabel(start, start.plusDays(days), today)

  @Test
  fun theMonthIsSaidOnceWhenTheWeekStaysInside() {
    assertEquals(WeekLabel("14 – 20 dicembre"), label(LocalDate.of(2026, 12, 14)))
    assertEquals(WeekLabel("15 – 20 settembre"), label(LocalDate.of(2026, 9, 15), days = 5))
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

  @Test
  fun anotherSchoolYearIsSaid() {
    assertEquals(
      WeekLabel("17 – 23 nov ’25", spoken = "17 – 23 novembre 2025"),
      label(LocalDate.of(2025, 11, 17)),
    )
    assertEquals(
      WeekLabel("29 set – 5 ott ’25", spoken = "29 settembre – 5 ottobre 2025"),
      label(LocalDate.of(2025, 9, 29)),
    )
    assertEquals("l'estate prima di questo anno", "1 – 7 giu ’26", label(LocalDate.of(2026, 6, 1)).text)
    assertEquals("gennaio e' dello stesso anno scolastico", "11 – 17 gennaio", label(LocalDate.of(2027, 1, 11)).text)
    assertEquals("a Capodanno l'anno e' quello in cui finisce", "29 dic – 4 gen ’26", label(LocalDate.of(2025, 12, 29)).text)
  }

  @Test
  fun theSchoolYearOpensWithTheWeekThatReachesSeptember() {
    assertEquals("31 ago – 6 set", label(LocalDate.of(2026, 8, 31)).text)
    assertEquals("24 – 30 ago ’26", label(LocalDate.of(2026, 8, 24)).text)
  }

  @Test
  fun theWeekOfTodayIsNeverOfAnotherYear() {
    val monday = LocalDate.of(2026, 8, 31)
    assertEquals("31 ago – 6 set", weekLabel(monday, monday.plusDays(6), monday).text)
  }
}
