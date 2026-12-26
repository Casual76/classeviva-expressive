package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolCalendar
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DashboardTodayMomentTest {

  private fun lesson(time: String, end: String?, subject: String, duration: Int = 60) = Lesson(
    id = "$time-$subject",
    subject = subject,
    date = "2026-09-23",
    time = time,
    durationMinutes = duration,
    endTime = end,
  )

  private val day = listOf(
    lesson("08:00", "09:00", "ITALIANO"),
    lesson("09:00", "10:00", "STORIA"),
    lesson("10:00", "11:00", "STORIA"),
    lesson("11:10", null, "FISICA", duration = 50),
  )

  @Test
  fun live_fromTheFirstInstant() {
    assertEquals(TodayMoment.Live(index = 0, minutesLeft = 60, next = 1), todayMoment(day, LocalTime.of(8, 0)))
  }

  @Test
  fun live_countsDownToTheEndOfBackToBackHoursOfTheSameSubject() {
    assertEquals(TodayMoment.Live(index = 1, minutesLeft = 90, next = 3), todayMoment(day, LocalTime.of(9, 30)))
  }

  @Test
  fun breakTime_pointsAtTheNextLesson() {
    assertEquals(TodayMoment.Next(index = 3, minutesUntil = 5), todayMoment(day, LocalTime.of(11, 5)))
  }

  @Test
  fun beforeSchool_pointsAtTheFirstLesson() {
    assertEquals(TodayMoment.Next(index = 0, minutesUntil = 30), todayMoment(day, LocalTime.of(7, 30)))
  }

  @Test
  fun missingEndTime_usesTheDuration() {
    assertEquals(TodayMoment.Over, todayMoment(day, LocalTime.of(12, 0)))
    assertEquals(TodayMoment.Live(index = 3, minutesLeft = 1, next = null), todayMoment(day, LocalTime.of(11, 59)))
  }

  @Test
  fun noLessons_isEmpty() {
    assertEquals(TodayMoment.Empty, todayMoment(emptyList(), LocalTime.NOON))
  }

  // ─── Progresso della lezione in corso ─────────────────────────────────────

  @Test
  fun liveProgress_isZeroAtTheStartAndHalfwayInTheMiddle() {
    val atStart = todayMoment(day, LocalTime.of(8, 0)) as TodayMoment.Live
    assertEquals(0f, liveProgress(day, atStart, LocalTime.of(8, 0)), 0.001f)
    val middle = todayMoment(day, LocalTime.of(8, 30)) as TodayMoment.Live
    assertEquals(0.5f, liveProgress(day, middle, LocalTime.of(8, 30)), 0.001f)
  }

  @Test
  fun liveProgress_spansBackToBackHoursOfTheSameSubject() {
    // Storia 9-11 in due ore: alle 9:30 e' a un quarto del blocco, non a meta' della prima ora.
    val live = todayMoment(day, LocalTime.of(9, 30)) as TodayMoment.Live
    assertEquals(0.25f, liveProgress(day, live, LocalTime.of(9, 30)), 0.001f)
  }

  @Test
  fun liveProgress_staysInRange() {
    val live = TodayMoment.Live(index = 0, minutesLeft = 0, next = null)
    assertEquals(1f, liveProgress(day, live, LocalTime.of(9, 0)), 0.001f)
    assertEquals(0f, liveProgress(emptyList(), live, LocalTime.of(9, 0)), 0.001f)
  }

  // ─── Domani ───────────────────────────────────────────────────────────────

  // Martedi' 8 dicembre 2026.
  private val tuesday = LocalDate.of(2026, 12, 8)

  private fun slot(day: Int, time: String, subject: String) =
    TemplateSlot(dayOfWeek = day, time = time, durationMinutes = 60, subject = subject)

  private val week = TimetableTemplate(
    sourceSchoolYear = SchoolYearRef(2026, 2027),
    slots = listOf(
      slot(3, "09:00", "STORIA"),
      slot(3, "08:00", "MATEMATICA"),
      slot(3, "10:00", "FISICA"),
      slot(5, "08:00", "ITALIANO"),
    ),
  )

  private fun agenda(id: String, date: String, category: AgendaCategory, done: Boolean = false) =
    AgendaItem(id = id, title = id, subtitle = "", date = date, category = category, done = done)

  @Test
  fun tomorrowIgnoresOtherSchoolYearsButKeepsDatedCommitments() {
    val items = listOf(agenda("v", "2026-12-10", AgendaCategory.ASSESSMENT))
    for (year in listOf(SchoolYearRef(2025, 2026), SchoolYearRef(2027, 2028))) {
      val other = week.copy(sourceSchoolYear = year)
      assertEquals(TodayMoment.Empty, resolveTodayMoment(emptyList(), LocalTime.NOON, tuesday, other, emptyList()))
      val next = nextSchoolDay(tuesday, other, items)!!
      assertEquals(LocalDate.of(2026, 12, 10), next.date)
      assertNull(next.firstSubject)
      assertEquals(0, next.lessonCount)
    }
  }

  @Test
  fun dayOver_pivotsToTomorrowWithTheFirstLessonAndWhatIsDue() {
    val items = listOf(
      agenda("v", "2026-12-09", AgendaCategory.ASSESSMENT),
      agenda("c1", "2026-12-09", AgendaCategory.HOMEWORK),
      agenda("c2", "2026-12-09", AgendaCategory.HOMEWORK, done = true),
      agenda("altro", "2026-12-10", AgendaCategory.ASSESSMENT),
    )
    val moment = resolveTodayMoment(day, LocalTime.of(13, 0), tuesday, week, items)

    assertEquals(
      TodayMoment.Tomorrow(
        date = LocalDate.of(2026, 12, 9),
        daysAhead = 1,
        firstSubject = "MATEMATICA",
        firstStart = 8 * 60,
        lessonCount = 3,
        assessments = 1,
        homework = 1,
      ),
      moment,
    )
    assertEquals("Domani", tomorrowCaption(moment as TodayMoment.Tomorrow))
    assertEquals("1 verifica · 1 compito", tomorrowAgendaSummary(moment))
  }

  @Test
  fun noLessonsToday_alsoPivotsToTheNextSchoolDay() {
    // Giovedi' senza lezioni: il prossimo giorno di scuola e' venerdi'.
    val thursday = LocalDate.of(2026, 12, 10)
    val moment = resolveTodayMoment(emptyList(), LocalTime.of(9, 0), thursday, week, emptyList())
    assertEquals(LocalDate.of(2026, 12, 11), (moment as TodayMoment.Tomorrow).date)
    assertEquals("ITALIANO", moment.firstSubject)
  }

  @Test
  fun fromFriday_theNextSchoolDayIsNamed() {
    val friday = LocalDate.of(2026, 12, 11)
    val moment = nextSchoolDay(friday, week, emptyList())!!
    assertEquals(LocalDate.of(2026, 12, 16), moment.date)
    assertEquals(5, moment.daysAhead)
    assertEquals("Mercoledì 16 dic", tomorrowCaption(moment))
    assertNull(tomorrowAgendaSummary(moment))
  }

  /** Lezioni da lunedi' a sabato. */
  private val everyDay = TimetableTemplate(
    slots = (1..6).map { slot(it, "08:00", "GIORNO $it") },
    sourceSchoolYear = SchoolYearRef(2026, 2027),
  )

  @Test
  fun closedDays_areNotTheNextSchoolDay() {
    fun next(date: LocalDate, vararg events: Pair<String, String>) = nextSchoolDay(
      date, everyDay, emptyList(),
      SchoolCalendar.of(emptyList(), events.map { (day, title) -> agenda(title, day, AgendaCategory.EVENT) }),
    )
    val christmasEve = LocalDate.of(2026, 12, 24)
    val vacation = arrayOf("2026-12-23" to "Vacanze di Natale", "2027-01-07" to "Rientro dalle vacanze")

    // Senza date certe: Natale, Santo Stefano e domenica no; lunedi' 28 e' da confermare.
    val unconfirmed = next(christmasEve)!!
    assertEquals(LocalDate.of(2026, 12, 28), unconfirmed.date)
    assertEquals("Lunedì 28 dic · da confermare", tomorrowCaption(unconfirmed))
    // Con le date: niente «Domani» in vacanza, il rientro quando e' vicino.
    assertNull(next(christmasEve, *vacation))
    val back = next(LocalDate.of(2027, 1, 6), *vacation)!!
    assertEquals("Domani", tomorrowCaption(back))
    assertEquals(LocalDate.of(2027, 1, 7), back.date)
    // Sabato 24 aprile: domenica 25 e' anche festa, si torna lunedi'. D'estate niente.
    assertEquals(LocalDate.of(2027, 4, 26), next(LocalDate.of(2027, 4, 24))!!.date)
    assertNull(next(LocalDate.of(2027, 7, 5)))
    assertEquals(
      TodayMoment.Empty,
      resolveTodayMoment(emptyList(), LocalTime.of(8, 30), LocalDate.of(2027, 7, 5), everyDay, emptyList()),
    )
  }

  /** Di giovedi', «Compito per giovedi'» e' oggi: a sette giorni ci vuole la data. */
  @Test
  fun homeworkForTheReturnAWeekAwaySaysTheDate() {
    val today = LocalDate.of(2026, 12, 31)
    val notice = agenda("Vacanze di Natale dal 23/12 al 06/01", "2026-12-23", AgendaCategory.EVENT)
    val homework = agenda("Es. 1", "2027-01-07", AgendaCategory.HOMEWORK).copy(subject = "Matematica")
    val next = nextSchoolDay(today, everyDay, listOf(homework), SchoolCalendar.of(emptyList(), listOf(notice)))!!
    val todos = buildDashboardTodos(DashboardSnapshot(upcomingItems = listOf(homework)), today, next.date)
    assertEquals(listOf("Compito per giovedì 7 gennaio: Matematica"), todos.map { it.label })
    assertEquals("mercoledì", dueDayWord(LocalDate.of(2027, 1, 6), today))
  }

  @Test
  fun liveOrNext_isNeverReplacedByTomorrow() {
    assertEquals(
      TodayMoment.Next(index = 0, minutesUntil = 30),
      resolveTodayMoment(day, LocalTime.of(7, 30), tuesday, week, emptyList()),
    )
  }

  @Test
  fun withoutTemplate_fallsBackToTheAgenda() {
    val items = listOf(agenda("v", "2026-12-10", AgendaCategory.ASSESSMENT))
    val moment = nextSchoolDay(tuesday, TimetableTemplate(), items)!!
    assertEquals(LocalDate.of(2026, 12, 10), moment.date)
    assertNull(moment.firstSubject)
    assertEquals(1, moment.assessments)
  }

  @Test
  fun nothingAhead_keepsTheDayState() {
    assertEquals(TodayMoment.Over, resolveTodayMoment(day, LocalTime.of(13, 0), tuesday, TimetableTemplate(), emptyList()))
    assertEquals(TodayMoment.Empty, resolveTodayMoment(emptyList(), LocalTime.NOON, tuesday, TimetableTemplate(), emptyList()))
  }

  @Test
  fun clockParsing_toleratesRegistryFormats() {
    assertEquals(8 * 60, parseClockMinutes("8:00"))
    assertEquals(8 * 60 + 5, parseClockMinutes("08:05:00"))
    assertEquals(9 * 60, parseClockMinutes("09.00"))
    assertNull(parseClockMinutes("2026-12-09T00:00:00"))
    assertNull(parseClockMinutes(""))
    assertNull(parseClockMinutes(null))
  }
}
