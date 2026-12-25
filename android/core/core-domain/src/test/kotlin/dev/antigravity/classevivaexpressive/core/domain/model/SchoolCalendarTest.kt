package dev.antigravity.classevivaexpressive.core.domain.model

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
    assertEquals(mapOf("2027-03-08" to SchoolDay.Uncertain, "2027-03-09" to SchoolDay.Regular), days(one, "2027-03-08", "2027-03-09"))
    val range = SchoolCalendar.of(emptyList(), listOf(event("2027-03-08", "Sospensione delle lezioni dal 8 al 10 marzo")))
    assertEquals(mapOf("2027-03-10" to SchoolDay.Uncertain, "2027-03-11" to SchoolDay.Regular), days(range, "2027-03-10", "2027-03-11"))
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
      val first = if (title == "Vacanze di Carnevale") SchoolDay.Closed else SchoolDay.Uncertain
      val expected = mapOf("2027-02-08" to first, "2027-02-09" to SchoolDay.Uncertain)
      assertEquals(title, expected, days(calendar, "2027-02-08", "2027-02-09"))
    }
  }

  /** Un periodo che manca, senza date o con l'anno sbagliato non toglie dalla Home mesi di lezioni vere. */
  @Test
  fun aMissingOrWrongPeriodDoesNotCloseHalfTheYear() {
    val first = period("2026-09-14", "2027-01-23")
    val second = period("2027-02-15", "2027-06-08")
    val days = arrayOf("2026-12-10", "2027-01-29", "2027-02-10", "2027-05-10")
    for (periods in listOf(
      listOf(first), listOf(second), listOf(first, second), listOf(first, period("2026-12-10", "2026-12-10")),
      listOf(first, period("2026-02-01", "2026-06-08")), listOf(period("2026-09-14", "2026-11-30")),
    )) assertEquals("$periods", all(SchoolDay.Regular, *days), days(SchoolCalendar.of(periods, emptyList()), *days))
    // Senza date, letto ai primi di giugno: il giorno dopo si va ancora a scuola.
    val read = SchoolCalendar.of(listOf(first, period("2027-06-03", "2027-06-03")), emptyList())
    assertEquals(all(SchoolDay.Regular, "2027-06-04"), days(read, "2027-06-04"))
  }

  /** L'agenda si scrive anche giorni prima, e «rientro» non e' sempre quello dalle vacanze: da sole non nascondono una lezione. */
  @Test
  fun freeTextNeverHidesASchoolDay() {
    val christmas = event("2026-12-23", "Vacanze di Natale")
    val agendas = listOf(
      "2026-12-11" to listOf(event("2026-12-10", "Vacanze di Natale dal 23/12 al 06/01")),
      "2026-12-10" to listOf(event("2026-12-10", "Vacanze di Natale dal 23/12 al 06/01")),
      "2027-01-07" to listOf(christmas, event("2027-01-12", "Rientro pomeridiano")),
      "2027-01-07" to listOf(event("2027-01-07", "Inizio delle lezioni dopo le vacanze di Natale")),
      "2027-01-08" to listOf(event("2027-01-08", "Consegna lavori vacanze")),
      "2026-10-30" to listOf(event("2026-10-30", "Lunedì 2 novembre scuola chiusa")),
    )
    for ((day, agenda) in agendas) {
      assertNotEquals("$day ${agenda.map { it.title }}", SchoolDay.Closed, SchoolCalendar.of(emptyList(), agenda).on(LocalDate.parse(day), today))
    }
  }

  /** Un avviso scritto prima, con le sue date: si chiude dal giorno che dice, non da quando l'hanno scritto. */
  @Test
  fun aBreakStartsOnTheDayItsTitleSays() {
    for (dates in listOf("dal 24/12 al 06/01", "dal 24 dicembre al 6 gennaio")) {
      val calendar = SchoolCalendar.of(emptyList(), listOf(event("2026-12-18", "Vacanze di Natale $dates")))
      val expected = mapOf(
        "2026-12-23" to SchoolDay.Uncertain, "2026-12-24" to SchoolDay.Closed, "2027-01-05" to SchoolDay.Closed, "2027-01-07" to SchoolDay.Regular,
      )
      assertEquals(dates, expected, days(calendar, *expected.keys.toTypedArray()))
    }
  }

  /** Chiude solo il titolo che dice la chiusura e nient'altro: una frase più lunga può parlare di un altro giorno o di altre persone. */
  @Test
  fun onlyAPlainTitleHidesTheHours() {
    fun dayOf(title: String) = SchoolCalendar.of(emptyList(), listOf(event("2027-03-08", title))).on(LocalDate.of(2027, 3, 8), today)
    val plain = listOf("Sospensione delle lezioni", "SOSPENSIONE LEZIONI", "Scuola chiusa.", "Sospensione delle attività didattiche", "Vacanze di Pasqua")
    val maybe = listOf(
      "Sospensione delle lezioni 3A e 3B", "Domani scuola chiusa", "Sospensione delle lezioni per gli alunni in PCTO",
      "Sospensione delle attività didattiche per il referendum",
    )
    assertEquals(plain.associateWith { SchoolDay.Closed }, plain.associateWith(::dayOf))
    assertEquals(maybe.associateWith { SchoolDay.Uncertain }, maybe.associateWith(::dayOf))
  }

  @Test
  fun anotherSchoolYearIsClosed() {
    assertEquals(all(SchoolDay.Closed, "2026-05-14", "2027-09-20"), days(SchoolCalendar(), "2026-05-14", "2027-09-20"))
  }
}
