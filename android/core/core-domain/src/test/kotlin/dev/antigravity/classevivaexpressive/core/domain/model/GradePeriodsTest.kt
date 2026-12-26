package dev.antigravity.classevivaexpressive.core.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class GradePeriodsTest {
  private val past = SchoolYearRef(2025, 2026)

  @Test fun periodsOfAnotherYearAreNotShown() {
    val current = listOf(period("Q1", "2026-09-14", "2027-01-31"), period("Q3", "2027-02-01", "2027-06-08"))
    assertEquals(emptyList<Period>(), current.ofSchoolYear(past))
    assertEquals(current, current.ofSchoolYear(SchoolYearRef(2026, 2027)))
    val before = listOf(period("Q1", "2024-09-11", "2025-01-31"), period("Q3", "2025-02-01", "2025-06-10"))
    assertEquals(emptyList<Period>(), before.ofSchoolYear(past))
  }

  /** Una data strana o una che manca non basta per nascondere i periodi giusti. */
  @Test fun aStrangeOrMissingDateDoesNotHideTheRightOnes() {
    val edges = listOf(period("Q1", "2025-08-31", "2026-01-31"), period("Q3", "2026-02-01", "2026-09-30"))
    assertEquals(edges, edges.ofSchoolYear(past))
    val oneWrong = listOf(period("Q1", "2025-09-11", "2026-01-31"), period("Q3", "2027-02-01", "2027-06-08"))
    assertEquals(oneWrong, oneWrong.ofSchoolYear(past))
    val undated = listOf(period("Q1", "", ""), period("Q3", "", ""))
    assertEquals(undated, undated.ofSchoolYear(past))
    assertEquals(emptyList<Period>(), emptyList<Period>().ofSchoolYear(past))
  }

  private fun period(code: String, start: String, end: String) =
    Period(code = code, order = 1, description = code, label = code, isFinal = false, startDate = start, endDate = end)
}
