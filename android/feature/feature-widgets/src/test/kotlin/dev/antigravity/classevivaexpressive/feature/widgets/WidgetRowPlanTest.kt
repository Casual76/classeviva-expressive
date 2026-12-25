package dev.antigravity.classevivaexpressive.feature.widgets

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which rows the widget asks the host for, cell by cell. The bug this guards: with no upcoming
 * items but a new grade, the compact cell (one row, no footer) used to say "Nessun impegno in
 * arrivo" and hide the only reason the widget had something new to say.
 */
class WidgetRowPlanTest {
  private val today = LocalDate.parse("2026-06-23")
  private val evening = LocalTime.of(18, 0)

  @Test
  fun `compact cell without upcoming promotes the first new grade instead of an empty message`() {
    val model = model(grades = listOf(grade("g1", "MATEMATICA", "8.5")))
    val layout = resolveWidgetLayout(DpSize(180.dp, 110.dp), hasCounters = true, fontScale = 1f)
    assertFalse("the compact cell has no room for the counters footer", layout.showCounters)

    val plan = planWidgetRows(model, layout.rowLimit, layout.columns, layout.showCounters)

    val row = plan.single().single()
    assertEquals(WidgetRowKind.GRADE, row.kind)
    assertEquals("Matematica", row.title)
    assertEquals("8,5", row.trailing)
    assertEquals("Matematica · 8,5", row.foldedTitle)
    assertEquals("classevivaexpressive://open/grades?gradeId=g1", row.deepLink)
  }

  @Test
  fun `compact cell with mixed signals shows a one-line summary`() {
    val model = model(
      grades = listOf(grade("g1", "Matematica", "8"), grade("g2", "Fisica", "7")),
      communications = listOf(communication("c1", "Sciopero")),
    )

    val row = planWidgetRows(model, rowLimit = 1, columns = 1, hasFooter = false).single().single()

    assertEquals("2 voti nuovi · 1 circolare", row.title)
    assertEquals("classevivaexpressive://open/home", row.deepLink)
  }

  @Test
  fun `compact cell with several signals of one kind shows the first and how many more`() {
    val model = model(communications = listOf(communication("c1", "Sciopero"), communication("c2", "Gita")))

    val row = planWidgetRows(model, rowLimit = 1, columns = 1, hasFooter = false).single().single()

    assertEquals("Sciopero", row.title)
    assertEquals("+1", row.trailing)
    assertEquals("classevivaexpressive://open/communications?tab=board", row.deepLink)
  }

  @Test
  fun `compact cell keeps upcoming first when there is one`() {
    val model = model(
      upcoming = listOf(agenda("a1", AgendaCategory.ASSESSMENT, "Verifica")),
      grades = listOf(grade("g1", "Matematica", "8")),
    )

    val row = planWidgetRows(model, rowLimit = 1, columns = 1, hasFooter = false).single().single()

    assertEquals("a1", row.id)
  }

  @Test
  fun `compact cell gives the current lesson priority and badges the novelties`() {
    val model = model(
      lessons = timetable(),
      now = LocalTime.of(9, 30),
      grades = listOf(grade("g1", "Matematica", "8")),
      communications = listOf(communication("c1", "Sciopero")),
    )

    val row = planWidgetRows(model, rowLimit = 1, columns = 1, hasFooter = false).single().single()

    assertEquals(WidgetRowKind.LESSON_NOW, row.kind)
    assertEquals("Ora: Matematica · fino 10:05", row.title)
    assertEquals("2 novità", row.trailing)
    assertEquals("2 novità · Ora: Matematica · fino 10:05", row.foldedTitle)
    assertEquals("classevivaexpressive://open/lessons", row.deepLink)
  }

  @Test
  fun `compact cell prefers a new grade over the next lesson`() {
    val model = model(
      lessons = timetable(),
      now = LocalTime.of(7, 30),
      grades = listOf(grade("g1", "Matematica", "8")),
    )

    val row = planWidgetRows(model, rowLimit = 1, columns = 1, hasFooter = false).single().single()

    assertEquals(WidgetRowKind.GRADE, row.kind)
  }

  @Test
  fun `compact cell with only the next lesson shows it`() {
    val model = model(lessons = timetable(), now = LocalTime.of(10, 30))

    val row = planWidgetRows(model, rowLimit = 1, columns = 1, hasFooter = false).single().single()

    assertEquals(WidgetRowKind.LESSON_NEXT, row.kind)
    assertEquals("Prossima: Fisica", row.title)
    assertEquals("11:00", row.trailing)
    assertEquals("Prossima: Fisica · 11:00", row.foldedTitle)
  }

  @Test
  fun `larger cell puts the lesson on top then upcoming then a reserved signal row`() {
    val model = model(
      lessons = timetable(),
      now = LocalTime.of(9, 30),
      upcoming = listOf(
        agenda("a1", AgendaCategory.ASSESSMENT, "Verifica"),
        agenda("a2", AgendaCategory.HOMEWORK, "Esercizi"),
        agenda("a3", AgendaCategory.HOMEWORK, "Ripasso"),
      ),
      grades = listOf(grade("g1", "Matematica", "8")),
    )

    val rows = planWidgetRows(model, rowLimit = 4, columns = 1, hasFooter = true).single()

    assertEquals(
      listOf(WidgetRowKind.LESSON_NOW, WidgetRowKind.ASSESSMENT, WidgetRowKind.HOMEWORK, WidgetRowKind.GRADE),
      rows.map { it.kind },
    )
    assertEquals("Ora: Matematica", rows.first().title)
    assertEquals("fino 10:05", rows.first().trailing)
  }

  @Test
  fun `with a footer two slots stay all upcoming, without one a signal takes the second`() {
    val model = model(
      upcoming = listOf(agenda("a1", AgendaCategory.ASSESSMENT, "Verifica"), agenda("a2", AgendaCategory.HOMEWORK, "Esercizi")),
      communications = listOf(communication("c1", "Sciopero")),
    )

    val withFooter = planWidgetRows(model, rowLimit = 2, columns = 1, hasFooter = true).single()
    val withoutFooter = planWidgetRows(model, rowLimit = 2, columns = 1, hasFooter = false).single()

    assertEquals(listOf("a1", "a2"), withFooter.map { it.id })
    assertEquals(listOf("a1", "c1"), withoutFooter.map { it.id })
  }

  @Test
  fun `medium cell without upcoming lists grades and circulars with a summary for the rest`() {
    val model = model(
      grades = listOf(grade("g1", "Matematica", "8"), grade("g2", "Fisica", "7"), grade("g3", "Storia", "9")),
      communications = listOf(communication("c1", "Sciopero")),
    )

    val rows = planWidgetRows(model, rowLimit = 3, columns = 1, hasFooter = true).single()

    assertEquals(listOf("Matematica", "Fisica", "Altro: 1 voto nuovo · 1 circolare"), rows.map { it.title })
    assertEquals("classevivaexpressive://open/home", rows.last().deepLink)
  }

  @Test
  fun `every signal is drawn when it fits, each with its own deep link`() {
    val model = model(
      grades = listOf(grade("g1", "Matematica", "8")),
      communications = listOf(communication("c1", "Sciopero")),
      pendingJustifications = 1,
    )

    val rows = planWidgetRows(model, rowLimit = 4, columns = 1, hasFooter = true).single()

    assertEquals(listOf(WidgetRowKind.GRADE, WidgetRowKind.COMMUNICATION, WidgetRowKind.ABSENCE), rows.map { it.kind })
    assertEquals(
      listOf(
        "classevivaexpressive://open/grades?gradeId=g1",
        "classevivaexpressive://open/communications?tab=board&pubId=c1&evtCode=CIR",
        "classevivaexpressive://open/absences",
      ),
      rows.map { it.deepLink },
    )
    assertEquals("Sciopero", rows[1].title)
    assertEquals("Segreteria", rows[1].subtitle)
  }

  @Test
  fun `tablet layout puts upcoming on the left and new grades and circulars on the right`() {
    val model = model(
      lessons = timetable(),
      now = LocalTime.of(9, 30),
      upcoming = listOf(agenda("a1", AgendaCategory.ASSESSMENT, "Verifica"), agenda("a2", AgendaCategory.HOMEWORK, "Esercizi")),
      grades = listOf(grade("g1", "Matematica", "8")),
      communications = listOf(communication("c1", "Sciopero")),
    )

    val plan = planWidgetRows(model, rowLimit = 3, columns = 2, hasFooter = true)

    assertEquals(2, plan.size)
    assertEquals(listOf("lesson-now", "a1", "a2"), plan[0].map { it.id })
    assertEquals(listOf("g1", "c1"), plan[1].map { it.id })
  }

  @Test
  fun `tablet layout without signals keeps flowing upcoming into the second column`() {
    val model = model(upcoming = (1..5).map { agenda("a$it", AgendaCategory.HOMEWORK, "Compito $it") })

    val plan = planWidgetRows(model, rowLimit = 3, columns = 2, hasFooter = false)

    assertEquals(listOf(listOf("a1", "a2", "a3"), listOf("a4", "a5")), plan.map { column -> column.map { it.id } })
  }

  @Test
  fun `non-content states plan nothing`() {
    val empty = SchoolWidgetMapper.map(DashboardSnapshot(), SchoolWidgetPreferences(), hasSession = true, today = today, now = evening)

    assertEquals(WidgetStatus.EMPTY, empty.status)
    assertTrue(planWidgetRows(empty, rowLimit = 2, columns = 1, hasFooter = false).isEmpty())
  }

  @Test
  fun `beside the lesson the badge does not call lates and exits absences`() {
    val model = model(lessons = timetable(), now = LocalTime.of(9, 30), pendingJustifications = 3)

    assertEquals("3 novità", planWidgetRows(model, rowLimit = 1, columns = 1, hasFooter = false).single().single().trailing)
  }

  @Test
  fun `signal summary counts absences by their total`() {
    val model = model(grades = listOf(grade("g1", "Matematica", "8")), pendingJustifications = 3)

    assertEquals("1 voto nuovo · 3 giustificazioni", signalSummary(model.signals))
  }

  @Test
  fun `lesson boundary repaint waits until just after the boundary and skips the past`() {
    val now = LocalDateTime.of(today, LocalTime.of(9, 30))

    assertEquals(
      Duration.ofMinutes(35).plusSeconds(30),
      lessonBoundaryDelay(LocalDateTime.of(today, LocalTime.of(10, 5)), now),
    )
    assertNull(lessonBoundaryDelay(LocalDateTime.of(today, LocalTime.of(9, 0)), now))
  }

  private fun model(
    upcoming: List<AgendaItem> = emptyList(),
    grades: List<Grade> = emptyList(),
    communications: List<Communication> = emptyList(),
    pendingJustifications: Int = 0,
    lessons: List<Lesson> = emptyList(),
    now: LocalTime = evening,
  ): SchoolWidgetModel = SchoolWidgetMapper.map(
    snapshot = DashboardSnapshot(
      todayLessons = lessons,
      unseenGrades = grades,
      upcomingItems = upcoming,
      unreadCommunications = communications,
      pendingAbsenceJustificationsCount = pendingJustifications,
    ),
    preferences = SchoolWidgetPreferences(),
    hasSession = true,
    today = today,
    now = now,
  )

  private fun timetable(): List<Lesson> = listOf(
    Lesson(id = "l1", subject = "Matematica", date = today.toString(), time = "09:05", durationMinutes = 60, endTime = "10:05"),
    Lesson(id = "l2", subject = "Fisica", date = today.toString(), time = "11:00", durationMinutes = 60, endTime = "12:00"),
  )

  private fun agenda(id: String, category: AgendaCategory, title: String): AgendaItem = AgendaItem(
    id = id,
    title = title,
    subtitle = "Matematica",
    date = today.plusDays(1).toString(),
    subject = "Matematica",
    category = category,
  )

  private fun grade(id: String, subject: String, value: String): Grade = Grade(
    id = id,
    subject = subject,
    valueLabel = value,
    date = "2026-06-20",
    type = "Scritto",
  )

  private fun communication(id: String, title: String): Communication = Communication(
    id = id,
    pubId = id,
    evtCode = "CIR",
    title = title,
    contentPreview = "Preview",
    sender = "Segreteria",
    date = "2026-06-22",
    read = false,
  )
}
