package dev.antigravity.classevivaexpressive.core.data.repository

import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class RepositoryHelpersTest {
  @Test
  fun buildLessonsWithFallback_usesAgendaLessonsWhenNativeLessonsAreMissing() {
    val agenda = listOf(
      AgendaItem(
        id = "a1",
        title = "Lezione di chimica",
        subtitle = "Chimica",
        date = "2026-03-31",
        time = "09:00",
        detail = "Acidi e basi",
        subject = "Chimica",
        teacher = "Rossi",
        category = AgendaCategory.LESSON,
      ),
    )

    val lessons = buildLessonsWithFallback(emptyList(), agenda)

    assertEquals(1, lessons.size)
    assertEquals("Chimica", lessons.first().subject)
    assertEquals("09:00", lessons.first().time)
    assertEquals("Acidi e basi", lessons.first().topic)
  }

  @Test
  fun buildLessonsWithFallback_assignsDerivedSlotsWhenTimeIsMissing() {
    val lessons = listOf(
      Lesson(
        id = "native-1",
        subject = "Italiano",
        date = "2026-03-30",
        time = "08:00",
        durationMinutes = 60,
        teacher = "Bianchi",
      ),
      Lesson(
        id = "native-2",
        subject = "Matematica",
        date = "2026-03-31",
        time = "",
        durationMinutes = 60,
        teacher = "Verdi",
      ),
    )

    val rebuilt = buildLessonsWithFallback(lessons, emptyList())

    assertEquals("08:00", rebuilt.first { it.id == "native-2" }.time)
  }

  @Test
  fun buildLessonsWithFallback_preservesMiddleHoleWhenSignedLessonIsMissing() {
    val lessons = listOf(
      Lesson(
        id = "lesson-1",
        subject = "Italiano",
        date = "2026-04-06",
        time = "08:00",
        durationMinutes = 60,
        teacher = "Rossi",
      ),
      Lesson(
        id = "lesson-2",
        subject = "Matematica",
        date = "2026-04-06",
        time = "09:00",
        durationMinutes = 60,
        teacher = "Rossi",
      ),
      Lesson(
        id = "lesson-4",
        subject = "Inglese",
        date = "2026-04-06",
        time = "11:00",
        durationMinutes = 60,
        teacher = "Rossi",
      ),
      Lesson(
        id = "lesson-5",
        subject = "Storia",
        date = "2026-04-06",
        time = "12:00",
        durationMinutes = 60,
        teacher = "Rossi",
      ),
      Lesson(
        id = "lesson-1-next-day",
        subject = "Scienze",
        date = "2026-04-07",
        time = "",
        durationMinutes = 60,
        teacher = "Rossi",
      ),
      Lesson(
        id = "lesson-2-next-day",
        subject = "Arte",
        date = "2026-04-07",
        time = "",
        durationMinutes = 60,
        teacher = "Rossi",
      ),
      Lesson(
        id = "lesson-4-next-day",
        subject = "Fisica",
        date = "2026-04-07",
        time = "",
        durationMinutes = 60,
        teacher = "Rossi",
      ),
      Lesson(
        id = "lesson-5-next-day",
        subject = "Filosofia",
        date = "2026-04-07",
        time = "",
        durationMinutes = 60,
        teacher = "Rossi",
      ),
    )

    val rebuilt = buildLessonsWithFallback(lessons, emptyList())

    assertEquals("08:00", rebuilt.first { it.id == "lesson-1-next-day" }.time)
    assertEquals("09:00", rebuilt.first { it.id == "lesson-2-next-day" }.time)
    assertEquals("11:00", rebuilt.first { it.id == "lesson-4-next-day" }.time)
    assertEquals("12:00", rebuilt.first { it.id == "lesson-5-next-day" }.time)
  }

  @Test
  fun buildLessonsWithFallback_ignoresTeacherlessDaysAsSchoolClosed() {
    val lessons = listOf(
      Lesson(
        id = "closed-1",
        subject = "Matematica",
        date = "2026-04-08",
        time = "",
        durationMinutes = 60,
      ),
      Lesson(
        id = "closed-2",
        subject = "Italiano",
        date = "2026-04-08",
        time = "",
        durationMinutes = 60,
      ),
      Lesson(
        id = "open-1",
        subject = "Inglese",
        date = "2026-04-09",
        time = "",
        durationMinutes = 60,
        teacher = "Neri",
      ),
    )

    val rebuilt = buildLessonsWithFallback(lessons, emptyList())

    assertEquals(listOf("open-1"), rebuilt.map { it.id })
  }

  @Test
  fun buildLessonsWithFallback_usesMorningDefaultWhenDatasetHasNoTimes() {
    val lessons = listOf(
      Lesson(
        id = "native-3",
        subject = "Fisica",
        date = "2026-04-01",
        time = "",
        durationMinutes = 0,
        teacher = "Gialli",
      ),
    )

    val rebuilt = buildLessonsWithFallback(lessons, emptyList())

    assertEquals("08:00", rebuilt.first().time)
    assertEquals(60, rebuilt.first().durationMinutes)
  }

  /** L'ordine di Orario e «Altro»: giorno, poi ora. La pagina non riordina piu', quindi deve uscire gia' cosi'. */
  @Test
  fun buildLessonsWithFallback_isInDayAndTimeOrder() {
    fun lesson(id: String, date: String, time: String, teacher: String? = "Rossi") =
      Lesson(id = id, subject = "Materia $id", date = date, time = time, durationMinutes = 60, teacher = teacher)
    fun agenda(id: String, date: String, time: String?, category: AgendaCategory = AgendaCategory.LESSON) = AgendaItem(
      id = id, title = "Voce $id", subtitle = "Materia $id", date = date, time = time, teacher = "Bianchi", category = category,
    )

    val shown = buildLessonsWithFallback(
      lessons = listOf(
        lesson("l-12", "2026-12-10", "10:00"),
        lesson("l-20", "2026-12-14", "09:00"),
        lesson("l-3", "2026-12-10", ""),
        lesson("senza-numero", "2026-12-09", "11:00"),
        lesson("l-7", "2026-12-10", "08:00"),
        lesson("l-15", "2026-12-11", "08:00", teacher = null),
        lesson("l-1", "2026-12-09", "09:00"),
        // Firmata prima, ma e' l'ultima ora: il numero del registro non e' l'ordine della giornata.
        lesson("l-0", "2026-12-09", "12:00"),
        lesson("l-21", "2026-12-14", "09:00"),
      ),
      agenda = listOf(
        agenda("9", "2026-12-12", null),
        agenda("4", "2026-12-08", "10:00"),
        agenda("5", "2026-12-10", "12:00"),
        agenda("2", "2026-12-12", "08:00"),
        agenda("6", "2026-12-11", "09:00"),
        agenda("7", "2026-12-13", "08:00", AgendaCategory.HOMEWORK),
      ),
    )

    assertEquals(
      listOf(
        "2026-12-08 10:00 agenda-4",
        "2026-12-09 09:00 l-1",
        "2026-12-09 11:00 senza-numero",
        "2026-12-09 12:00 l-0",
        "2026-12-10 07:00 l-3",
        "2026-12-10 08:00 l-7",
        "2026-12-10 10:00 l-12",
        "2026-12-12 08:00 agenda-2",
        "2026-12-12 09:00 agenda-9",
        "2026-12-14 09:00 l-20",
        "2026-12-14 09:00 l-21",
      ),
      shown.map { "${it.date} ${it.time} ${it.id}" },
    )
    assertEquals(shown.sortedBy { "${it.date}-${it.time}" }, shown)
  }

  /** Un anno intero si scorre un numero fisso di volte, non una volta per ogni giorno di scuola. */
  @Test
  fun buildLessonsWithFallback_doesNotRereadTheYearForEveryDay() {
    fun reads(days: Int): Int {
      val year = (0 until days).map { day ->
        Lesson(
          id = "l$day",
          subject = "Fisica",
          date = LocalDate.of(2026, 9, 14).plusDays(day.toLong()).toString(),
          time = "08:00",
          durationMinutes = 60,
          teacher = "Rossi",
        )
      }
      val counted = CountingList(year)
      assertEquals(days, buildLessonsWithFallback(counted, emptyList()).size)
      return counted.reads
    }

    assertEquals(reads(days = 1), reads(days = 200))
  }

  private class CountingList<T>(private val items: List<T>) : AbstractList<T>() {
    var reads = 0
      private set
    override val size: Int get() = items.size
    override fun get(index: Int): T = items[index]
    override fun iterator(): Iterator<T> {
      reads++
      return items.iterator()
    }
  }
}
