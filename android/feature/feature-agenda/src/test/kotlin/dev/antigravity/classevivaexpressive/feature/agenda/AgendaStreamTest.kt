package dev.antigravity.classevivaexpressive.feature.agenda

import androidx.compose.ui.unit.dp
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgendaStreamTest {

  private val today = LocalDate.of(2026, 12, 8)

  private data class Row(
    val id: String,
    val date: LocalDate?,
    val category: AgendaCategory,
    val time: String? = null,
  )

  private fun groups(rows: List<Row>, filter: AgendaFilter = AgendaFilter.All) =
    upcomingAgendaGroups(rows, today, { it.date }, { it.category }, { it.time }, filter)

  // ─── Prossimi 14 giorni ──────────────────────────────────────────────────

  @Test
  fun upcoming_coversFourteenDaysFromToday() {
    val rows = listOf(
      Row("ieri", today.minusDays(1), AgendaCategory.HOMEWORK),
      Row("oggi", today, AgendaCategory.HOMEWORK),
      Row("ultimo", today.plusDays(13), AgendaCategory.EVENT),
      Row("fuori", today.plusDays(14), AgendaCategory.EVENT),
      Row("senza-data", null, AgendaCategory.EVENT),
    )
    val ids = groups(rows).flatMap { group -> group.items.map { it.id } }
    assertEquals(listOf("oggi", "ultimo"), ids)
  }

  @Test
  fun upcoming_saysEachDayOnce_withItsItemsUnderneath() {
    val rows = listOf(
      Row("b", today.plusDays(2), AgendaCategory.HOMEWORK),
      Row("a1", today, AgendaCategory.ASSESSMENT),
      Row("a2", today, AgendaCategory.HOMEWORK),
      Row("c", today.plusDays(2), AgendaCategory.EVENT),
    )
    val result = groups(rows)
    assertEquals(listOf(today, today.plusDays(2)), result.map { it.date })
    assertEquals(listOf("a1", "a2"), result[0].items.map { it.id })
    assertEquals(listOf("b", "c"), result[1].items.map { it.id })
    // Una data, un gruppo: nessun giorno ripetuto.
    assertEquals(result.size, result.map { it.date }.toSet().size)
  }

  @Test
  fun upcoming_leavesLessonsOut() {
    val rows = listOf(
      Row("lezione", today, AgendaCategory.LESSON),
      Row("compito", today, AgendaCategory.HOMEWORK),
    )
    assertEquals(listOf("compito"), groups(rows).single().items.map { it.id })
  }

  @Test
  fun upcoming_putsRealTimesFirst_inOrder_andMidnightWithTheRest() {
    val rows = listOf(
      Row("mezzanotte", today, AgendaCategory.EVENT, "00:00"),
      Row("dieci", today, AgendaCategory.EVENT, "10:00"),
      Row("senza-ora", today, AgendaCategory.HOMEWORK),
      Row("otto", today, AgendaCategory.ASSESSMENT, "08:15:00"),
    )
    assertEquals(listOf("otto", "dieci", "mezzanotte", "senza-ora"), groups(rows).single().items.map { it.id })
  }

  // ─── Filtri per genere ───────────────────────────────────────────────────

  @Test
  fun filters_keepOnlyTheirFamily() {
    val rows = listOf(
      Row("verifica", today, AgendaCategory.ASSESSMENT),
      Row("compito", today, AgendaCategory.HOMEWORK),
      Row("evento", today.plusDays(1), AgendaCategory.EVENT),
      Row("personale", today.plusDays(1), AgendaCategory.CUSTOM),
    )
    fun ids(filter: AgendaFilter) = groups(rows, filter).flatMap { g -> g.items.map { it.id } }
    assertEquals(listOf("verifica"), ids(AgendaFilter.Assessments))
    assertEquals(listOf("compito"), ids(AgendaFilter.Homework))
    assertEquals(listOf("evento", "personale"), ids(AgendaFilter.Events))
    assertEquals(4, ids(AgendaFilter.All).size)
  }

  @Test
  fun filterLabel_countsTheUpcomingAssessments() {
    val rows = listOf(
      Row("v1", today, AgendaCategory.ASSESSMENT),
      Row("v2", today.plusDays(10), AgendaCategory.ASSESSMENT),
      Row("lontana", today.plusDays(20), AgendaCategory.ASSESSMENT),
      Row("compito", today, AgendaCategory.HOMEWORK),
    )
    val count = upcomingAssessmentCount(rows, today, { it.date }, { it.category })
    assertEquals(2, count)
    assertEquals("Verifiche (2)", agendaFilterLabel(AgendaFilter.Assessments, count))
    assertEquals("Verifiche", agendaFilterLabel(AgendaFilter.Assessments, 0))
    assertEquals("Tutti", agendaFilterLabel(AgendaFilter.All, count))
  }

  @Test
  fun lessonsAreNeverACommitment() {
    AgendaFilter.entries.forEach { assertFalse(it.matches(AgendaCategory.LESSON)) }
  }

  // ─── L'ora vera ──────────────────────────────────────────────────────────

  @Test
  fun explicitTime_hidesMidnightAndNonsense() {
    assertNull(agendaExplicitTime(null))
    assertNull(agendaExplicitTime(""))
    assertNull(agendaExplicitTime("  "))
    assertNull(agendaExplicitTime("00:00"))
    assertNull(agendaExplicitTime("00:00:00"))
    assertNull(agendaExplicitTime("tutto il giorno"))
    assertEquals("08:15", agendaExplicitTime("08:15"))
    assertEquals("14:30", agendaExplicitTime(" 14:30:00 "))
    assertEquals("00:30", agendaExplicitTime("00:30"))
  }

  @Test
  fun relativeDay_namesOnlyTodayAndTomorrow() {
    assertEquals("Oggi", agendaRelativeDay(today, today))
    assertEquals("Domani", agendaRelativeDay(today.plusDays(1), today))
    assertNull(agendaRelativeDay(today.plusDays(2), today))
  }

  // ─── Schermi larghi ──────────────────────────────────────────────────────

  @Test
  fun weekFits_fromTabletWidth_andGrowsWithText() {
    assertTrue(agendaWeekFits(840.dp, 1f))
    assertFalse(agendaWeekFits(839.dp, 1f))
    assertFalse(agendaWeekFits(900.dp, 1.3f))
    assertTrue(agendaWeekFits(1100.dp, 1.3f))
    // Un testo piu' piccolo del normale non rende la settimana possibile su un telefono.
    assertFalse(agendaWeekFits(700.dp, 0.85f))
  }

  // ─── «Ripassa» ────────────────────────────────────────────────────────────

  private fun lesson(subject: String, date: String, topic: String?, time: String = "09:00") = Lesson(
    id = "$subject-$date-$time",
    subject = subject,
    date = date,
    time = time,
    durationMinutes = 60,
    topic = topic,
  )

  @Test
  fun relatedTopics_sameSubject_newestFirst_untilTheAssessment() {
    val lessons = listOf(
      lesson("STORIA", "2026-11-20", "Napoleone"),
      lesson("STORIA", "2026-11-25", "Restaurazione"),
      lesson("STORIA", "2026-12-15", "Dopo la verifica"),
      lesson("MATEMATICA", "2026-11-26", "Derivate"),
      lesson("Storia", "2026-11-27", "Moti del '20"),
      lesson("STORIA", "2026-11-28", "  "),
    )
    val topics = relatedLessonTopics("Storia", "Verifica di storia", LocalDate.of(2026, 12, 10), lessons)
    assertEquals(listOf("Moti del '20", "Restaurazione", "Napoleone"), topics.map { it.topic })
    assertEquals(LocalDate.of(2026, 11, 27), topics.first().date)
  }

  @Test
  fun relatedTopics_countRepeatedHoursOnce_andStopAtTheLimit() {
    val lessons = (1..9).flatMap { day ->
      val date = "2026-11-%02d".format(day)
      listOf(lesson("FISICA", date, "Argomento $day", "08:00"), lesson("FISICA", date, "Argomento $day", "09:00"))
    }
    val topics = relatedLessonTopics("FISICA", null, null, lessons)
    assertEquals(ReviewTopicLimit, topics.size)
    assertEquals((9 downTo 5).map { "Argomento $it" }, topics.map { it.topic })
  }

  @Test
  fun relatedTopics_fallBackOnTheTitle_whenTheSubjectIsMissing() {
    val lessons = listOf(lesson("CHIMICA", "2026-11-20", "Legami covalenti"))
    assertEquals(
      listOf("Legami covalenti"),
      relatedLessonTopics(null, "Verifica di chimica", null, lessons).map { it.topic },
    )
    assertTrue(relatedLessonTopics(null, "Verifica", null, lessons).isEmpty())
  }

  @Test
  fun reviewNeedsOneExactSubject() {
    val math = Grade(id = "a", subject = "MATEMATICA", valueLabel = "4", numericValue = 4.0, date = "2026-10-01", type = "Orale")
    val other = math.copy(id = "b", subject = "Complementi di matematica", valueLabel = "10", numericValue = 10.0)
    val grades = listOf(other, math)
    assertEquals(4.0, relatedSubjectAverage(" Matematìca ", null, grades)!!, 0.001)
    assertNull(relatedSubjectAverage(null, "Verifica di matematica", grades))
    assertNull(relatedSubjectAverage("Matematica", null, listOf(other)))
  }

  @Test
  fun review_onlyForAssessments_withTheSubjectAverage() {
    val sources = AgendaReviewSources(
      lessons = listOf(lesson("STORIA", "2026-11-20", "Napoleone")),
      grades = listOf(
        Grade(id = "1", subject = "STORIA", valueLabel = "6", numericValue = 6.0, date = "2026-10-01", type = "Orale"),
        Grade(id = "2", subject = "STORIA", valueLabel = "8", numericValue = 8.0, date = "2026-11-01", type = "Scritto"),
        Grade(id = "3", subject = "MATEMATICA", valueLabel = "4", numericValue = 4.0, date = "2026-11-01", type = "Scritto"),
      ),
    )
    val date = LocalDate.of(2026, 12, 10)
    assertNull(assessmentReview(AgendaCategory.HOMEWORK, "STORIA", "Studiare", date, sources))
    val review = assessmentReview(AgendaCategory.ASSESSMENT, "STORIA", "Verifica", date, sources)
    assertNotNull(review)
    assertEquals(7.0, review!!.average!!, 0.001)
    assertEquals(listOf("Napoleone"), review.topics.map { it.topic })
    assertFalse(review.isEmpty)
  }

  @Test
  fun review_withoutAKnownSubject_isNothing() {
    assertNull(assessmentReview(AgendaCategory.ASSESSMENT, null, "Verifica", null, AgendaReviewSources()))
  }

  @Test
  fun reviewDoesNotBorrowTheOnlyGradeFromAnotherSubject() {
    val math = Grade(id = "m", subject = "Matematica", valueLabel = "4", numericValue = 4.0, date = "2026-10-01", type = "Orale")
    val other = math.copy(id = "c", subject = "Complementi di matematica", valueLabel = "10", numericValue = 10.0)
    fun review(subject: String?, vararg grades: Grade) = assessmentReview(
      AgendaCategory.ASSESSMENT, subject, "Verifica di matematica", null, AgendaReviewSources(grades = grades.toList()),
    )
    assertEquals(4.0, review("Matematica", other, math)!!.average!!, 0.001)
    assertNull(review(null, other)?.average)
    assertNull(review(null, other, math)?.average)
  }

  // ─── Segni del calendario ────────────────────────────────────────────────

  @Test
  fun markDescription_saysEachFamily() {
    assertEquals(
      "1 verifica, 2 compiti, 2 eventi",
      agendaMarkDescription(
        listOf(
          AgendaCategory.HOMEWORK,
          AgendaCategory.ASSESSMENT,
          AgendaCategory.HOMEWORK,
          AgendaCategory.EVENT,
          AgendaCategory.CUSTOM,
          AgendaCategory.LESSON,
        ),
      ),
    )
  }

  @Test
  fun resolveUpcomingDetailEntry_prefersSelectedAndFallsBackToFirst() {
    val a = Row("a", today, AgendaCategory.ASSESSMENT)
    val b = Row("b", today.plusDays(1), AgendaCategory.HOMEWORK)
    val grouped = groups(listOf(a, b))

    assertEquals(a, resolveUpcomingDetailEntry(null, grouped) { it.id })
    assertEquals(b, resolveUpcomingDetailEntry("b", grouped) { it.id })
    assertEquals(a, resolveUpcomingDetailEntry("missing", grouped) { it.id })
    assertNull(resolveUpcomingDetailEntry("a", emptyList<AgendaDayGroup<Row>>()) { it.id })
  }

  @Test
  fun calendarToday_isOfferedOnlyWhenLookingElsewhere() {
    val month = YearMonth.from(today)
    assertFalse(calendarTodayOffered(today, today, month, weekStrip = false))
    assertTrue("un altro giorno scelto", calendarTodayOffered(today.minusDays(1), today, month, weekStrip = false))
    assertTrue("un altro mese mostrato", calendarTodayOffered(today, today, month.plusMonths(1), weekStrip = false))
    assertTrue("la striscia puo' stare su un'altra settimana", calendarTodayOffered(today, today, month, weekStrip = true))
  }
}
