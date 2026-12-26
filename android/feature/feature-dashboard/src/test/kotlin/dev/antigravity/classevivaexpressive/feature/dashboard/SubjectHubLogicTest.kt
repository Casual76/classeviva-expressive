package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.domain.model.SubjectKeys
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectSummary
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.Subject
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectGoal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubjectHubLogicTest {

  private val today = LocalDate.of(2026, 3, 10)

  private val periods = listOf(
    Period("Q1", 1, "1° PERIODO", "1° PERIODO", false, "2025-09-10", "2026-01-31"),
    Period("Q2", 2, "2° PERIODO", "2° PERIODO", true, "2026-02-01", "2026-06-10"),
  )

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
      periods = emptyList(),
      today = today,
    )

    assertEquals("Matematica", hub.title)
    assertEquals(listOf("g2", "g1"), hub.grades.map { it.id })
    assertEquals(7.0, hub.average!!, 0.001)
    assertEquals(7.5, hub.yearTarget!!, 0.001)
    assertEquals("a-next", hub.nextAssessment?.id)
    assertEquals(listOf("h2", "h1"), hub.openHomework.map { it.id })
    assertEquals(listOf("l1", "l3"), hub.recentTopics.map { it.id })
    assertEquals(listOf("m2", "m1"), hub.materials.map { it.id })
    assertEquals(listOf("ROSSI MARIO"), hub.teacherNames)
    assertEquals(2, hub.trend.size)
    assertEquals(6.0, hub.trend.first().average, 0.001)
    assertEquals(7.0, hub.trend.last().average, 0.001)
  }

  private fun goal(target: Double, periodCode: String? = null) =
    SubjectGoal(studentId = "me", subject = "MATEMATICA", periodCode = periodCode, targetAverage = target)

  /** Due voti per periodo: riconosciuti dalla data, dal nome o dal codice, che valgono piu' della data. */
  private fun goalHub(
    vararg goals: SubjectGoal,
    grades: List<Grade> = listOf(
      grade("date-1", "MATEMATICA", 8.0, "2025-11-10"),
      grade("late-1", "MATEMATICA", 9.0, "2026-02-03").copy(period = "1° PERIODO"),
      grade("date-2", "MATEMATICA", 6.0, "2026-02-20"),
      grade("code-2", "MATEMATICA", 7.0, "2026-01-30").copy(periodCode = "Q2"),
    ),
  ) = buildSubjectHub(
    subjectKey = "matematica",
    grades = grades, lessons = emptyList(), homeworks = emptyList(), agenda = emptyList(),
    materials = emptyList(), subjects = emptyList(), goals = goals.toList(), periods = periods, today = today,
  )

  @Test
  fun aLessonNameWithoutGradesOffersTheActualGradeNames() {
    for ((short, full) in listOf(
      "ITALIANO" to "LINGUA E LETTERATURA ITALIANA",
      "SCIENZE MOTORIE" to "SCIENZE MOTORIE E SPORTIVE",
      "INGLESE (ROSSI) A24" to "INGLESE",
      "DIRITTO ECONOMIA" to "Diritto-Economia",
    )) {
      val marks = listOf(grade("a", full, 6.0, "2026-03-01"), grade("b", full.lowercase(), 8.0, "2026-03-02"))
      fun open(key: String) = buildSubjectHub(
        key, marks, listOf(lesson("l", "2026-03-03", null, "ROSSI", short).copy(isSigned = true)),
        emptyList(), emptyList(), emptyList(), listOf(Subject("s", full, 1, listOf("ROSSI"))),
        listOf(goal(9.0).copy(subject = short), goal(8.0).copy(subject = full)), periods, today,
      )
      val fromTeacher = open(SubjectKeys.exactKey(short))
      assertEquals(listOf(full), fromTeacher.choices)
      assertNull(fromTeacher.goal)
      val chosen = open(SubjectKeys.exactKey(fromTeacher.choices.single()))
      assertEquals(open(SubjectSummary(full).hubKey()), chosen)
      assertTrue(chosen.choices.isEmpty())
      assertEquals(listOf("b", "a"), chosen.grades.map { it.id })
      assertEquals(7.0, chosen.average!!, 0.001)
      assertEquals(8.0, chosen.yearTarget!!, 0.001)
    }
  }

  @Test
  fun similarSubjectsKeepTheirOwnGradesGoalsAndSimulation() {
    val pairs = listOf(
      "matematica" to "Complementi di matematica",
      "Fisica" to "Fisica applicata",
      "Lingua italiana" to "Lingua straniera (inglese)",
      "Lingua straniera (inglese)" to "Seconda lingua straniera (inglese)",
      "Storia" to "Storia dell'arte",
      "Scienze naturali" to "Scienze motorie",
      "Diritto" to "Economia",
      "Diritto ed economia" to "Diritto",
      "Informatica" to "Laboratorio di informatica",
      "Chimica" to "Laboratorio di chimica",
    )
    for ((first, second) in pairs) {
      val variant = "  ${first.uppercase().replace(" ", "   ").replace('A', 'À')}  "
      val grades = listOf(grade("a", variant, 4.0, "2026-03-01"), grade("b", second, 10.0, "2026-03-02"))
      fun open(name: String, marks: List<Grade> = grades) = buildSubjectHub(
        SubjectSummary(name).hubKey(), marks, emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
        listOf(goal(9.0).copy(subject = second), goal(6.0).copy(subject = first)), periods, today,
      )
      val hub = open(first)
      assertEquals(first, 4.0, hub.average!!, 0.001)
      assertEquals(6.0, simulateNextGrade(hub.grades, 8.0).simulatedAverage!!, 0.001)
      assertEquals(8.0, hub.goal!!.needed!!, 0.001)
      assertEquals(10.0, open(second).average!!, 0.001)
      assertEquals(9.0, open(second).yearTarget!!, 0.001)
      assertEquals(5.0, open(first, grades + grade("c", first, 6.0, "2026-03-03")).average!!, 0.001)
      assertNull(open(first, grades.drop(1)).average)
    }
  }

  @Test
  fun similarSubjectsKeepTheirOwnTeachersAndTheirMaterials() {
    val first = "MATEMATICA"
    val second = "MATEMATICA E COMPLEMENTI"
    fun open(key: String, grades: List<Grade> = listOf(grade("a", first, 7.0, "2026-03-01"), grade("b", second, 8.0, "2026-03-02"))) =
      buildSubjectHub(
        key, grades,
        listOf(lesson("l1", "2026-03-03", "Derivate", "ROSSI MARIO", first), lesson("l2", "2026-03-04", "Matrici", "VERDI ANNA", second)),
        emptyList(), emptyList(),
        listOf(material("m1", "Rossi Mario", "Varie", "2026-03-01"), material("m2", "Verdi Anna", "Varie", "2026-03-02")),
        listOf(Subject("1", first, 1, listOf("ROSSI MARIO", "NERI LUCA")), Subject("2", second, 2, listOf("VERDI ANNA"))),
        emptyList(), periods, today,
      )

    val maths = open(SubjectKeys.exactKey(first))
    assertEquals(listOf("ROSSI MARIO", "NERI LUCA"), maths.teacherNames)
    assertEquals(listOf("m1"), maths.materials.map { it.id })
    val more = open(SubjectKeys.exactKey(second))
    assertEquals(listOf("VERDI ANNA"), more.teacherNames)
    assertEquals(listOf("m2"), more.materials.map { it.id })
    // Gli argomenti restano della famiglia, come il colore.
    assertEquals(listOf("l2", "l1"), maths.recentTopics.map { it.id })
    // Aperta dalla famiglia, prima di scegliere, la scheda e' ancora di tutte e due.
    val both = open("matematica")
    assertEquals(2, both.choices.size)
    assertEquals(listOf("ROSSI MARIO", "NERI LUCA", "VERDI ANNA"), both.teacherNames)
  }

  /** Il registro scrive la stessa materia in modi diversi nei voti e nelle lezioni: il docente resta. */
  @Test
  fun aSubjectWrittenInTwoWaysKeepsItsTeacherAndMaterials() {
    for ((marks, taught) in listOf(
      "INGLESE" to "LINGUA E CULTURA STRANIERA INGLESE",
      "FISICA" to "FISICA / MATEMATICA",
      "STORIA DELL'ARTE" to "STORIA DELL’ARTE",
    )) {
      fun open(registry: List<Subject>) = buildSubjectHub(
        SubjectKeys.exactKey(marks), listOf(grade("a", marks, 7.0, "2026-03-01")),
        listOf(lesson("l1", "2026-03-03", "Argomento", "ROSSI MARIO", taught)), emptyList(), emptyList(),
        listOf(material("m1", "Rossi Mario", "Dispense", "2026-03-01")), registry, emptyList(), periods, today,
      )
      for (registry in listOf(emptyList(), listOf(Subject("1", taught, 1, listOf("ROSSI MARIO"))))) {
        assertEquals(marks, listOf("ROSSI MARIO"), open(registry).teacherNames)
        assertEquals(marks, listOf("m1"), open(registry).materials.map { it.id })
      }
    }
  }

  @Test
  fun aSimilarSubjectNeverHidesTheRightTeacher() {
    fun teachers(name: String, marks: List<String>, registry: List<Pair<String, String>>, signed: List<Pair<String, String>>) =
      buildSubjectHub(
        SubjectKeys.exactKey(name), marks.mapIndexed { i, subject -> grade("g$i", subject, 7.0, "2026-03-01") },
        signed.mapIndexed { i, (subject, teacher) -> lesson("l$i", "2026-03-03", null, teacher, subject) },
        emptyList(), emptyList(), emptyList(),
        registry.mapIndexed { i, (subject, teacher) -> Subject("s$i", subject, i, listOf(teacher)) }, emptyList(), periods, today,
      ).teacherNames

    // Due materie della stessa famiglia, una scritta in due modi.
    val sciences = listOf("SCIENZE INTEGRATE (CHIMICA)" to "ROSSI", "BIOLOGIA" to "VERDI")
    assertEquals(listOf("ROSSI"), teachers("CHIMICA", listOf("CHIMICA", "BIOLOGIA"), sciences, sciences))
    assertEquals(listOf("VERDI"), teachers("BIOLOGIA", listOf("CHIMICA", "BIOLOGIA"), sciences, sciences))
    // Una sola materia, con le ore in compresenza scritte in un altro modo.
    assertEquals(
      listOf("ROSSI", "BIANCHI"),
      teachers("FISICA", listOf("FISICA"), emptyList(), listOf("FISICA" to "ROSSI", "FISICA / MATEMATICA" to "BIANCHI")),
    )
    // Da Docenti, col nome delle lezioni: il secondo docente sta sotto il nome dei voti.
    assertEquals(
      listOf("SMITH", "ROSSI"),
      teachers("LINGUA E CULTURA STRANIERA INGLESE", listOf("INGLESE"), listOf("INGLESE" to "SMITH"),
        listOf("LINGUA E CULTURA STRANIERA INGLESE" to "ROSSI")),
    )
    // Aperta col nome dell'elenco delle materie, che nei voti e in una parte delle lezioni e' scritto in un altro modo.
    assertEquals(
      listOf("ROSSI", "SMITH"),
      teachers("LINGUA E CULTURA STRANIERA INGLESE", listOf("INGLESE"), listOf("LINGUA E CULTURA STRANIERA INGLESE" to "ROSSI"),
        listOf("LINGUA E CULTURA STRANIERA INGLESE" to "ROSSI", "INGLESE" to "SMITH")),
    )
    // Dalle lezioni, senza l'elenco delle materie.
    assertEquals(
      setOf("ROSSI", "BIANCHI"),
      teachers("FISICA / MATEMATICA", listOf("FISICA"), emptyList(),
        listOf("FISICA" to "ROSSI", "FISICA / MATEMATICA" to "BIANCHI")).toSet(),
    )
    // Senza voti nella seconda, l'elenco delle materie basta a distinguerle, in tutti e due i versi.
    val maths = listOf("MATEMATICA" to "ROSSI", "COMPLEMENTI DI MATEMATICA" to "VERDI")
    assertEquals(listOf("ROSSI"), teachers("MATEMATICA", listOf("MATEMATICA"), maths, maths))
    assertEquals(listOf("VERDI"), teachers("COMPLEMENTI DI MATEMATICA", listOf("MATEMATICA"), maths, maths))
  }

  @Test
  fun aGoalNeverUsesGradesOfADifferentSubjectInTheSameFamily() {
    val hub = goalHub(goal(7.0, "Q2"), grades = listOf(
      grade("a", "MATEMATICA", 4.0, "2026-03-01"),
      grade("b", "COMPLEMENTI DI MATEMATICA", 10.0, "2026-03-02"),
    ))
    assertNull(hub.goal)
    assertNull(hub.average)
    assertTrue(hub.grades.isEmpty() && hub.trend.isEmpty())
    assertEquals("Non basta un voto solo", goalAriaLines(goalHub(goal(9.0, "Q2")).goal!!).last())
  }

  @Test
  fun aGoalOfAFinishedPeriodIsNotUsed() {
    val hub = goalHub(goal(9.0, "Q1"))
    assertNull(hub.goal)
    assertNull(hub.yearTarget)
  }

  @Test
  fun theGoalOfTheCurrentPeriodIsMeasuredOnItsOwnGrades() {
    val hub = goalHub(goal(9.0, "Q1"), goal(5.0), goal(7.0, "Q2"))

    // L'anno fa 7,50; i voti del secondo periodo sono 6 e 7, e dicono tutt'altro dell'obiettivo.
    assertEquals(7.5, hub.average!!, 0.001)
    assertEquals("Media 2° PERIODO 6,50 · per il 7 serve almeno 8", goalLabel(hub.goal!!))
    assertEquals(
      listOf("Obiettivo (2° PERIODO): 7", "Media (2° PERIODO): 6.5", "Per l'obiettivo serve al prossimo voto: 8"),
      goalAriaLines(hub.goal!!),
    )
    // Il quadrante e' la media dell'anno: la soglia di un periodo li' direbbe un'altra cosa.
    assertNull(hub.yearTarget)

    assertEquals("Media 2° PERIODO 6,50 · obiettivo 6,5 raggiunto", goalLabel(goalHub(goal(6.5, "Q2")).goal!!))
    assertEquals("Media 2° PERIODO 6,50 · per il 9 non basta un voto solo", goalLabel(goalHub(goal(9.0, "Q2")).goal!!))
  }

  @Test
  fun aGoalWithoutAPeriodIsAboutTheWholeYear() {
    val hub = goalHub(goal(9.0, "Q1"), goal(7.0))
    assertEquals("Obiettivo 7 raggiunto", goalLabel(hub.goal!!))
    assertEquals("Obiettivo (tutto l'anno): 7", goalAriaLines(hub.goal!!).first())
    assertEquals(7.0, hub.yearTarget!!, 0.001)
    assertEquals("Per il 7,6 serve almeno 8", goalLabel(goalHub(goal(7.6)).goal!!))
  }

  @Test
  fun aPeriodWithoutAnAverageKeepsItsGoalInSight() {
    // Il voto del secondo periodo c'e', ma non fa media: ad Aria non si dice che non ci sono voti.
    val hub = goalHub(goal(7.0, "Q2"), grades = listOf(
      grade("g", "MATEMATICA", 8.0, "2025-11-10"),
      grade("out", "MATEMATICA", 8.0, "2026-02-20", weight = 0.0),
    ))
    assertEquals("2° PERIODO · obiettivo 7, ancora senza media", goalLabel(hub.goal!!))
    assertEquals(
      listOf("Obiettivo (2° PERIODO): 7", "Media (2° PERIODO): nessun voto che fa media"),
      goalAriaLines(hub.goal!!),
    )
  }

  @Test
  fun anUnknownSubjectIsEmptyNotBroken() {
    val hub = buildSubjectHub(
      subjectKey = "x:astronomia",
      grades = emptyList(), lessons = emptyList(), homeworks = emptyList(), agenda = emptyList(),
      materials = emptyList(), subjects = emptyList(), goals = emptyList(), periods = periods, today = today,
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
  fun hubAndAriaGiveTheSameSufficientMinimum() {
    val result = goalHub(goal(7.0), grades = listOf(grade("g", "MATEMATICA", 6.75, "2026-03-01", 50.0))).goal!!
    assertEquals("Per il 7 serve almeno 7,2", goalLabel(result))
    assertEquals("Per l'obiettivo serve al prossimo voto: 7.2", goalAriaLines(result).last())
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
