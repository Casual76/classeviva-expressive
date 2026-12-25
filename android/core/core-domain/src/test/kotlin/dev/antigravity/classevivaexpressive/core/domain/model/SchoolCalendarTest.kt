package dev.antigravity.classevivaexpressive.core.domain.model

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class SchoolCalendarTest {
  // Giovedi' 10 dicembre 2026.
  private val today = LocalDate.of(2026, 12, 10)

  private fun event(date: String, title: String, category: AgendaCategory = AgendaCategory.EVENT) =
    AgendaItem(id = "$date-$title", title = title, subtitle = "", date = date, category = category)

  private fun period(start: String, end: String) = Period("p", 1, "", "", false, start, end)

  private fun days(calendar: SchoolCalendar, vararg dates: String) =
    dates.associateWith { calendar.on(LocalDate.parse(it), today) }

  private fun all(day: SchoolDay, vararg dates: String) = dates.associateWith { day }

  @Test
  fun sundaysFixedHolidaysAndSummerAreClosed() {
    val dates = arrayOf(
      "2026-12-13", "2026-12-25", "2026-12-26", "2027-01-01", "2027-01-06", "2027-04-25", "2027-05-01", "2027-06-02",
      "2027-07-05", "2027-08-30",
    )
    assertEquals(all(SchoolDay.Closed, *dates), days(SchoolCalendar(), *dates))
  }

  @Test
  fun anOrdinaryDayIsRegular() {
    val dates = arrayOf("2026-12-10", "2026-12-22", "2027-01-07", "2027-04-26")
    assertEquals(all(SchoolDay.Regular, *dates), days(SchoolCalendar(), *dates))
  }

  @Test
  fun christmasWithoutDatesIsToConfirm() {
    val dates = arrayOf("2026-12-23", "2026-12-24", "2026-12-31", "2027-01-04", "2027-01-05")
    assertEquals(all(SchoolDay.Uncertain, *dates), days(SchoolCalendar(), *dates))
  }

  @Test
  fun christmasWithItsDatesIsClosedUntilTheReturn() {
    val calendar = SchoolCalendar.of(
      emptyList(), listOf(event("2026-12-23", "Vacanze di Natale"), event("2027-01-07", "Rientro dalle vacanze")),
    )
    assertEquals(
      mapOf("2026-12-22" to SchoolDay.Regular, "2026-12-24" to SchoolDay.Closed, "2027-01-05" to SchoolDay.Closed, "2027-01-07" to SchoolDay.Regular),
      days(calendar, "2026-12-22", "2026-12-24", "2027-01-05", "2027-01-07"),
    )
  }

  @Test
  fun periodsLimitTheYearAndBrokenOnesDoNotCount() {
    val year = listOf(period("2026-09-14", "2027-01-31"), period("2027-02-01", "2027-06-08"))
    val expected = mapOf("2026-09-11" to SchoolDay.Closed, "2027-03-01" to SchoolDay.Regular, "2027-06-09" to SchoolDay.Closed)
    assertEquals(expected, days(SchoolCalendar.of(year, emptyList()), *expected.keys.toTypedArray()))
    // L'ultimo e' un periodo senza date come lo da' il parser: inizio e fine nel giorno in cui l'ha letto.
    val broken = listOf(period("", ""), period("2027-06-08", "2026-09-14"), period("2026-12-09", "2026-12-09"))
    assertEquals(all(SchoolDay.Regular, "2026-12-10", "2027-03-01"), days(SchoolCalendar.of(broken, emptyList()), "2026-12-10", "2027-03-01"))
  }

  /** A settembre, o con un anno passato scelto, i periodi salvati possono essere di un altro anno: non chiudono tutto. */
  @Test
  fun periodsOfAnotherSchoolYearDecideNothing() {
    val lastYear = listOf(period("2025-09-15", "2026-01-31"), period("2026-02-01", "2026-06-10"))
    val days = arrayOf("2026-09-14", "2026-12-10", "2027-06-09")
    assertEquals(all(SchoolDay.Regular, *days), days(SchoolCalendar.of(lastYear, emptyList()), *days))
    // Se c'e' anche quello di quest'anno, vale solo lui.
    val mixed = SchoolCalendar.of(lastYear + period("2026-09-14", "2027-06-08"), emptyList())
    assertEquals(all(SchoolDay.Closed, "2026-09-11", "2027-06-09"), days(mixed, "2026-09-11", "2027-06-09"))
  }

  @Test
  fun aSuspensionLastsOneDayUnlessItsTitleSaysMore() {
    val one = SchoolCalendar.of(emptyList(), listOf(event("2027-03-08", "Sospensione delle lezioni per elezioni")))
    assertEquals(mapOf("2027-03-08" to SchoolDay.Closed, "2027-03-09" to SchoolDay.Regular), days(one, "2027-03-08", "2027-03-09"))
    val range = SchoolCalendar.of(emptyList(), listOf(event("2027-03-08", "Sospensione delle lezioni dal 8 al 10 marzo")))
    assertEquals(mapOf("2027-03-10" to SchoolDay.Closed, "2027-03-11" to SchoolDay.Regular), days(range, "2027-03-10", "2027-03-11"))
  }

  @Test
  fun onlySchoolEventsCloseTheSchool() {
    val mine = listOf(
      event("2027-03-08", "Vacanze con gli amici", AgendaCategory.CUSTOM),
      event("2027-03-08", "Testo sulle vacanze", AgendaCategory.HOMEWORK),
      event("2027-03-08", "Uscita al museo"),
    )
    assertEquals(SchoolCalendar(), SchoolCalendar.of(emptyList(), mine))
    assertEquals(all(SchoolDay.Regular, "2027-03-08"), days(SchoolCalendar.of(emptyList(), mine), "2027-03-08"))
  }

  /** Una nota di un docente che nomina le vacanze non chiude la scuola quel giorno, ne' rende incerte le due settimane dopo. */
  @Test
  fun talkingAboutTheHolidaysIsNotAClosure() {
    val mentions = listOf(
      "Relazione sulle vacanze", "Buone vacanze!", "Festa prima delle vacanze di Natale", "Per le vacanze: vedere il film",
      "Riconsegna dei lavori delle vacanze", "Discussione del libro letto durante le vacanze",
    )
    for (title in mentions) {
      val calendar = SchoolCalendar.of(emptyList(), listOf(event("2027-01-08", title)))
      assertEquals(title, all(SchoolDay.Regular, "2027-01-08", "2027-01-11"), days(calendar, "2027-01-08", "2027-01-11"))
    }
    val closures = listOf(
      "Vacanze di Carnevale", "Inizio delle vacanze di Carnevale", "Chiusura della scuola per le vacanze", "Vacanze per le festività",
      "Sospensione delle lezioni per le vacanze",
    )
    for (title in closures) {
      val calendar = SchoolCalendar.of(emptyList(), listOf(event("2027-02-08", title)))
      val expected = mapOf("2027-02-08" to SchoolDay.Closed, "2027-02-09" to SchoolDay.Uncertain)
      assertEquals(title, expected, days(calendar, "2027-02-08", "2027-02-09"))
    }
  }

  @Test
  fun anotherSchoolYearIsClosed() {
    assertEquals(all(SchoolDay.Closed, "2026-05-14", "2027-09-20"), days(SchoolCalendar(), "2026-05-14", "2027-09-20"))
  }
}
