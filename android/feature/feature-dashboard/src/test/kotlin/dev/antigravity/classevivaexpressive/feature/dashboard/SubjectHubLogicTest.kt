package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.Subject
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectGoal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubjectHubLogicTest {

  private val today = LocalDate.of(2026, 3, 10)

  @Test
  fun routeKeyIsCanonicalWhetherItIsAKeyOrAName() {
    assertEquals("matematica", canonicalSubjectKey("matematica"))
    assertEquals("matematica", canonicalSubjectKey("MATEMATICA E COMPLEMENTI"))
    assertEquals("x:tecnologia musicale", canonicalSubjectKey("x:tecnologia musicale"))
    assertTrue(matchesSubject("Matematica", "matematica"))
    assertTrue(!matchesSubject("FISICA", "matematica"))
  }

  @Test
  fun hubGathersEverySectionForTheSubject() {
    val hub = buildSubjectHub(
      subjectKey = "matematica",
      grades = listOf(
        grade("g1", "MATEMATICA", 6.0, "2026-02-01"),
        grade("g2", "MATEMATICA", 8.0, "2026-03-01"),
        grade("g3", "FISICA", 4.0, "2026-03-02"),
      ),
      lessons = listOf(
        lesson("l1", "2026-03-09", "Derivate", teacher = "ROSSI MARIO"),
        lesson("l2", "2026-03-08", "derivate", teacher = "ROSSI MARIO"),
        lesson("l3", "2026-03-07", "Limiti", teacher = "ROSSI MARIO"),
        lesson("l4", "2026-03-06", null, teacher = "ROSSI MARIO"),
        lesson("l5", "2026-03-05", "Ottica", subject = "FISICA"),
      ),
      homeworks = listOf(
        Homework(id = "h1", subject = "MATEMATICA", description = "Es. 4", dueDate = "2026-03-12"),
        Homework(id = "h2", subject = "", description = "Matematica: pag. 30", dueDate = "2026-03-11"),
        Homework(id = "h3", subject = "MATEMATICA", description = "Fatto", dueDate = "2026-03-11", done = true),
      ),
      agenda = listOf(
        agenda("a-past", "2026-03-01", AgendaCategory.ASSESSMENT),
        agenda("a-next", "2026-03-15", AgendaCategory.ASSESSMENT),
        agenda("a-later", "2026-04-02", AgendaCategory.ASSESSMENT),
        agenda("a-event", "2026-03-12", AgendaCategory.EVENT),
      ),
      materials = listOf(
        material("m1", teacherName = "Rossi Mario", folder = "Varie", sharedAt = "2026-03-01"),
        material("m2", teacherName = "Altro", folder = "Matematica - esercizi", sharedAt = "2026-03-03"),
        material("m3", teacherName = "Altro", folder = "Inglese", sharedAt = "2026-03-04"),
      ),
      subjects = listOf(Subject(id = "s", description = "MATEMATICA", order = 1, teachers = listOf("ROSSI MARIO"))),
      goals = listOf(SubjectGoal(studentId = "me", subject = "MATEMATICA", targetAverage = 7.5)),
      today = today,
    )

    assertEquals("Matematica", hub.title)
    assertEquals(listOf("g2", "g1"), hub.grades.map { it.id })
    assertEquals(7.0, hub.average!!, 0.001)
    assertEquals(7.5, hub.target!!, 0.001)
    assertEquals("a-next", hub.nextAssessment?.id)
    assertEquals(listOf("h2", "h1"), hub.openHomework.map { it.id })
    assertEquals(listOf("l1", "l3"), hub.recentTopics.map { it.id })
    assertEquals(listOf("m2", "m1"), hub.materials.map { it.id })
    assertEquals(listOf("ROSSI MARIO"), hub.teacherNames)
    assertEquals(2, hub.trend.size)
    assertEquals(6.0, hub.trend.first().average, 0.001)
    assertEquals(7.0, hub.trend.last().average, 0.001)
  }

  @Test
  fun anUnknownSubjectIsEmptyNotBroken() {
    val hub = buildSubjectHub(
      subjectKey = "x:astronomia",
      grades = emptyList(), lessons = emptyList(), homeworks = emptyList(), agenda = emptyList(),
      materials = emptyList(), subjects = emptyList(), goals = emptyList(), today = today,
    )
    assertTrue(hub.isEmpty)
    assertNull(hub.average)
    assertEquals("Astronomia", hub.title)
  }

  @Test
  fun runningAverageIsWeighted() {
    val points = runningAverage(
      listOf(
        grade("1", "MATEMATICA", 4.0, "2026-01-10", weight = 50.0),
        grade("2", "MATEMATICA", 8.0, "2026-01-20", weight = 100.0),
        grade("3", "MATEMATICA", null, "2026-01-25"),
      ),
    )
    assertEquals(2, points.size)
    assertEquals(4.0, points[0].average, 0.001)
    // (4 * 0.5 + 8 * 1) / 1.5
    assertEquals(6.6667, points[1].average, 0.001)
  }

  @Test
  fun simulatorAndTargetUseTheWeightedMath() {
    val grades = listOf(grade("1", "MATEMATICA", 6.0, "2026-01-10"), grade("2", "MATEMATICA", 7.0, "2026-01-20"))

    val simulation = simulateNextGrade(grades, 9.0)
    assertEquals(7.3333, simulation.simulatedAverage!!, 0.001)
    assertEquals(0.8333, simulation.delta!!, 0.001)

    assertEquals(8.0, neededForTarget(grades, 7.0)!!, 0.001)
    assertNull(neededForTarget(grades, null))
  }

  @Test
  fun theGaugeWritesTheAverageLikeTheGradesPage() {
    val text = averageGaugeText(7.455)
    assertEquals("7,46", text(7.455f))
    assertEquals("7,50", averageGaugeText(7.5)(7.5f))
    // La soglia resta corta.
    assertEquals(listOf("6", "8,5"), listOf(text(6f), text(8.5f)))
    assertEquals("—", averageGaugeText(null)(0f))
  }

  @Test
  fun dateLabelsAreShortAndItalian() {
    assertEquals("domani", daysUntilLabel("2026-03-11", today))
    assertEquals("oggi", daysUntilLabel("2026-03-10", today))
    assertEquals("fra 5 giorni", daysUntilLabel("2026-03-15", today))
    assertNull(daysUntilLabel("2026-03-01", today))
    assertEquals("", compactDateLabel(null))
  }

  private fun grade(id: String, subject: String, value: Double?, date: String, weight: Double? = null) = Grade(
    id = id,
    subject = subject,
    valueLabel = value?.toString() ?: "+",
    numericValue = value,
    date = date,
    type = "Scritto",
    weight = weight,
  )

  private fun lesson(id: String, date: String, topic: String?, teacher: String? = null, subject: String = "MATEMATICA") =
    Lesson(id = id, subject = subject, date = date, time = "08:00", durationMinutes = 60, topic = topic, teacher = teacher)

  private fun agenda(id: String, date: String, category: AgendaCategory) =
    AgendaItem(id = id, title = "Verifica", subtitle = "", date = date, subject = "MATEMATICA", category = category)

  private fun material(id: String, teacherName: String, folder: String, sharedAt: String) = MaterialItem(
    id = id,
    teacherId = teacherName,
    teacherName = teacherName,
    folderId = folder,
    folderName = folder,
    title = "File $id",
    objectId = id,
    objectType = "file",
    sharedAt = sharedAt,
    capabilityState = CapabilityState(),
  )
}
