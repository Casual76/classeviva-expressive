package dev.antigravity.classevivaexpressive.feature.lessons

import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LessonsSearchTest {

  private fun lesson(id: String, date: String, time: String, subject: String, topic: String? = null, teacher: String? = null) =
    Lesson(id = id, subject = subject, date = date, time = time, durationMinutes = 60, topic = topic, teacher = teacher)

  @Test
  fun searchFindsTopicsAcrossTheWholeYear_newestDayFirst() {
    val lessons = listOf(
      lesson("a", "2026-10-02", "09:00", "STORIA", topic = "La rivoluzione francese"),
      lesson("b", "2026-11-20", "10:00", "STORIA", topic = "Napoleone e la rivoluzione"),
      lesson("c", "2026-11-20", "08:00", "STORIA", topic = "Rivoluzione industriale"),
      lesson("d", "2026-12-01", "08:00", "MATEMATICA", topic = "Derivate"),
    )

    val sections = searchLessonsByDay(lessons, "rivoluzione")

    assertEquals(listOf(LocalDate.parse("2026-11-20"), LocalDate.parse("2026-10-02")), sections.map { it.date })
    assertEquals(listOf("c", "b"), sections.first().lessons.map { it.id })
  }

  @Test
  fun searchMatchesTeacherAndSubject() {
    val lessons = listOf(
      lesson("a", "2026-10-02", "09:00", "FISICA", teacher = "Bianchi"),
      lesson("b", "2026-10-03", "09:00", "INGLESE", teacher = "Rossi"),
    )

    assertEquals(listOf("a"), searchLessonsByDay(lessons, "bianchi").flatMap { it.lessons }.map { it.id })
    assertEquals(listOf("b"), searchLessonsByDay(lessons, "inglese").flatMap { it.lessons }.map { it.id })
  }

  @Test
  fun blankQueryOrUndatedLessons_produceNoSections() {
    val lessons = listOf(lesson("a", "non-una-data", "09:00", "STORIA", topic = "Roma"))

    assertTrue(searchLessonsByDay(lessons, "  ").isEmpty())
    assertTrue(searchLessonsByDay(lessons, "roma").isEmpty())
  }
}
