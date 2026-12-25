package dev.antigravity.classevivaexpressive.core.domain.model

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class SchoolDataPagingTest {
  private val query = SchoolDataQuery("grades", SchoolYearRef(2026, 2027), limit = 1)
  private fun row(id: String, value: Double = 6.0, subject: String = "Math") = buildJsonObject {
    put("id", id); put("date", "2026-11-01"); put("subject", subject); put("periodCode", "1"); put("numericValue", value)
  }
  /** Una riga com'e' salvata: tutti i campi di [Grade]. */
  private fun gradeRow(id: String, value: Double?, subject: String = "Math", date: String = "2026-11-01", period: String? = null) =
    Json { encodeDefaults = true }.encodeToJsonElement(
      Grade(id = id, subject = subject, valueLabel = "$value", numericValue = value, date = date, type = "Orale", period = period),
    ) as JsonObject
  @Test fun tiedDatesUseStableIdsAndCursorCanBeRepeated() {
    val rows = listOf(row("b"), row("a"), row("c"))
    val first = SchoolDataPaging.page(query, rows, "v1")
    assertEquals("a", first.first.single()["id"]!!.jsonPrimitive.content)
    val second = SchoolDataPaging.page(query.copy(cursor = first.third), rows.reversed(), "v1")
    assertEquals(second, SchoolDataPaging.page(query.copy(cursor = first.third), rows, "v1"))
    assertEquals("b", second.first.single()["id"]!!.jsonPrimitive.content)
    assertNull(SchoolDataPaging.page(query.copy(cursor = second.third), rows, "v1").third)
  }
  @Test fun emptyIsKnownAndHasNoCursor() {
    assertEquals(Triple(emptyList<JsonObject>(), 0, null), SchoolDataPaging.page(query, emptyList(), "v1"))
  }
  @Test fun filtersAndAggregatesUseAllMatchingRows() {
    val rows = listOf(row("a", 4.0), row("b", 8.0), row("c", 10.0, "Italian"))
    val filtered = SchoolDataPaging.matching(query.copy(subject = "Math", period = "1", from = "2026-10-01", to = "2026-12-01"), rows)
    assertEquals(2, filtered.size)
    assertEquals(6.0, SchoolDataPaging.aggregates(filtered)["weightedAverage"]!!.jsonPrimitive.double, 0.0)
    assertTrue(SchoolDataPaging.matching(query.copy(period = "2"), rows).isEmpty())
  }
  @Test fun aggregatesLeaveOutGradesThatDoNotCount() {
    fun marked(id: String, color: String, weight: Int) = JsonObject(row(id, 2.0) + mapOf("color" to JsonPrimitive(color), "weight" to JsonPrimitive(weight)))
    val aggregate = SchoolDataPaging.aggregates(listOf(row("a", 8.0), marked("blue", "blue", 100), marked("zero", "red", 0)))
    assertEquals(8.0, aggregate["weightedAverage"]!!.jsonPrimitive.double, 0.0)
    assertEquals(3, aggregate["count"]!!.jsonPrimitive.int)
    assertEquals(1, aggregate["numericCount"]!!.jsonPrimitive.int)
  }
  @Test fun changedScopeSnapshotOrFiltersRejectCursor() {
    val rows = listOf(row("a"), row("b")); val cursor = SchoolDataPaging.page(query, rows, "v1").third
    for (changed in listOf(query.copy(account = "other"), query.copy(student = "other"), query.copy(year = SchoolYearRef(2025, 2026)), query.copy(subject = "Math"))) {
      assertThrows(IllegalArgumentException::class.java) { SchoolDataPaging.page(changed.copy(cursor = cursor), rows, "v1") }
    }
    assertThrows(IllegalArgumentException::class.java) { SchoolDataPaging.page(query.copy(cursor = cursor), rows, "v2") }
  }
  @Test fun malformedCursorAndRangeFail() {
    for (cursor in listOf("oops", "x:-1", "x:999999999999999")) assertThrows(IllegalArgumentException::class.java) { SchoolDataPaging.page(query.copy(cursor = cursor), listOf(row("a")), "v1") }
    assertThrows(IllegalArgumentException::class.java) { query.copy(from = "2026-12-01", to = "2026-11-01").validate() }
  }
  @Test fun changedContentsAtSameTimestampRejectCursor() {
    val rows = listOf(row("a"), row("b"))
    val cursor = SchoolDataPaging.page(query, rows, "same-timestamp").third
    assertThrows(IllegalArgumentException::class.java) {
      SchoolDataPaging.page(query.copy(cursor = cursor), listOf(row("a", 10.0), row("b")), "same-timestamp")
    }
  }
  @Test fun severalSubjectsCarryTheAverageShownByTheApp() {
    val rows = listOf(gradeRow("a", 4.0), gradeRow("b", 8.0), gradeRow("c", 10.0, "Italian"))
    // Matematica 6 e Italiano 10: 8, mentre i tre voti insieme fanno 7,33.
    assertEquals(8.0, SchoolDataPaging.aggregates(rows)["appAverage"]!!.jsonPrimitive.double, 1e-9)
    assertEquals(6.0, SchoolDataPaging.aggregates(rows.take(2))["appAverage"]!!.jsonPrimitive.double, 1e-9)
    assertNull(SchoolDataPaging.aggregates(listOf(JsonObject(emptyMap()), gradeRow("a", null)))["appAverage"])
  }
  @Test fun aPeriodHoldsTheGradesOfTheGradesPage() {
    val periods = listOf(
      Period("Q1", 1, "", "1° PERIODO", false, "2026-09-10", "2026-12-31"),
      Period("Q2", 2, "", "2° PERIODO", true, "2027-01-01", "2027-06-10"),
    )
    val rows = listOf(
      gradeRow("a", 6.0, date = "2026-11-01"),
      gradeRow("late", 8.0, date = "2027-01-20", period = "1° Periodo"),
      gradeRow("b", 9.0, date = "2027-02-01"),
    )
    fun ids(query: SchoolDataQuery) = SchoolDataPaging.matching(query, rows).map { it["id"]!!.jsonPrimitive.content }.toSet()
    assertEquals(setOf("a", "late"), ids(query.copy(period = "Q1", periods = periods)))
    assertEquals(setOf("b"), ids(query.copy(period = "Q2", periods = periods)))
    // Senza i periodi dell'anno resta quello che il voto porta scritto.
    assertEquals(setOf("late"), ids(query.copy(period = "1° Periodo")))
  }
}
