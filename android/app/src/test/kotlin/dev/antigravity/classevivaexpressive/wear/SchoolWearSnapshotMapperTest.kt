package dev.antigravity.classevivaexpressive.wear

import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.overallGradeAverage
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearCodec
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearUris
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskKind
import dev.antigravity.fluidengine.wear.sync.FluidWearFormat
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardReply
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SchoolWearSnapshotMapperTest {
  private val zone: ZoneId = ZoneId.of("Europe/Rome")

  // Giovedi' 10 dicembre 2026.
  private val thursday = LocalDate.of(2026, 12, 10)

  private val week = TimetableTemplate(
    slots = listOf(
      TemplateSlot(dayOfWeek = 4, time = "08:00", durationMinutes = 60, subject = "INGLESE", room = "12"),
      TemplateSlot(dayOfWeek = 4, time = "09:00", durationMinutes = 60, subject = "MATEMATICA", teacher = "Rossi"),
      TemplateSlot(dayOfWeek = 5, time = "08:00", durationMinutes = 60, subject = "FISICA", room = "Lab 2"),
      TemplateSlot(dayOfWeek = 1, time = "08:00", durationMinutes = 60, subject = "LINGUA E LETTERATURA ITALIANA"),
    ),
  )

  private fun millis(at: LocalDateTime): Long = at.atZone(zone).toInstant().toEpochMilli()

  private fun input(
    now: LocalDateTime,
    timetable: TimetableTemplate = week,
    lessons: List<Lesson> = emptyList(),
    grades: List<Grade> = emptyList(),
    periods: List<Period> = emptyList(),
    homeworks: List<Homework> = emptyList(),
    agenda: List<AgendaItem> = emptyList(),
    communications: List<Communication> = emptyList(),
    notes: List<Note> = emptyList(),
  ) = SchoolWearInput(
    timetable = timetable,
    lessons = lessons,
    grades = grades,
    periods = periods,
    homeworks = homeworks,
    agenda = agenda,
    communications = communications,
    notes = notes,
    now = now,
    nowMillis = millis(now),
    zoneId = zone,
  )

  private fun grade(id: String, subject: String, value: Double, date: String = "2026-12-01") = Grade(
    id = id,
    subject = subject,
    valueLabel = value.toString().removeSuffix(".0"),
    numericValue = value,
    date = date,
    type = "Scritto",
  )

  private fun homework(id: String, due: LocalDate, done: Boolean = false, description: String = "Esercizi pag. 12") = Homework(
    id = id,
    subject = "MATEMATICA",
    description = description,
    dueDate = due.toString(),
    done = done,
  )

  private fun agendaItem(id: String, date: LocalDate, category: AgendaCategory, title: String, done: Boolean = false) = AgendaItem(
    id = id,
    title = title,
    subtitle = "FISICA",
    date = date.toString(),
    subject = "FISICA",
    category = category,
    done = done,
  )

  private fun communication(id: String, read: Boolean) = Communication(
    id = id,
    pubId = id,
    evtCode = "CF",
    title = "Circolare $id",
    contentPreview = "",
    sender = "Dirigente",
    date = "2026-12-09",
    read = read,
  )

  private fun note(id: String, read: Boolean) = Note(
    id = id,
    categoryCode = "NTCL",
    categoryLabel = "Nota",
    title = "Nota $id",
    contentPreview = "",
    date = "2026-12-09",
    author = "Prof",
    read = read,
    severity = "info",
  )

  private fun List<FluidWearStatus>.byKey(key: String): FluidWearStatus = first { it.key == key }

  // --- Lezione -----------------------------------------------------------------------------------

  @Test
  fun lessonInProgressShowsEndTimeProgressAndExpiresAtTheEnd() {
    val now = thursday.atTime(8, 30)
    val status = SchoolWearSnapshotMapper.lesson(input(now))

    assertEquals(SchoolWearKeys.Lesson, status.key)
    assertEquals("Inglese", status.title)
    assertEquals("09:00", status.value)
    assertEquals("Aula 12 · fino alle 09:00", status.detail)
    val progress = assertNotNullAndGet(status.progress)
    assertTrue(progress in 0f..1f)
    assertEquals(0.5f, progress, 0.0001f)
    assertEquals(millis(thursday.atTime(9, 0)), status.staleAfterMillis)
    assertEquals(SchoolWearUris.Schedule, status.openUri)
    assertEquals(millis(now), status.updatedAtMillis)
  }

  @Test
  fun registerLessonWinsOverTheTemplateAtTheSameHour() {
    val signed = Lesson(
      id = "l1",
      subject = "STORIA",
      date = thursday.toString(),
      time = "08:00",
      durationMinutes = 60,
      room = "Aula Magna",
    )
    val status = SchoolWearSnapshotMapper.lesson(input(thursday.atTime(8, 10), lessons = listOf(signed)))

    assertEquals("Storia", status.title)
    assertEquals("Aula Magna · fino alle 09:00", status.detail)
  }

  @Test
  fun registerWithinTenMinutesDoesNotDuplicateTheTemplate() {
    val signed = Lesson(id = "s", subject = "STORIA", date = thursday.toString(), time = "08:05", durationMinutes = 55)
    val windows = SchoolWearSnapshotMapper.todayWindows(input(thursday.atTime(8, 10), lessons = listOf(signed)))
    assertEquals(listOf("STORIA", "MATEMATICA"), windows.map { it.subject })
  }

  @Test
  fun summerBreakDoesNotRepeatTheTemplate() {
    assertEquals("—", SchoolWearSnapshotMapper.lesson(input(LocalDate.of(2027, 7, 1).atTime(8, 30))).value)
  }

  @Test
  fun beforeSchoolTheNextLessonTodayShowsItsStartTime() {
    val status = SchoolWearSnapshotMapper.lesson(input(thursday.atTime(7, 30)))

    assertEquals("Inglese", status.title)
    assertEquals("08:00", status.value)
    assertEquals("Prossima · Aula 12", status.detail)
    assertNull(status.progress)
    assertEquals(millis(thursday.atTime(8, 15)), status.staleAfterMillis)
  }

  @Test
  fun afterSchoolFallsBackToTheFirstLessonOfTheNextSchoolDay() {
    val status = SchoolWearSnapshotMapper.lesson(input(thursday.atTime(14, 0)))

    assertEquals("Domani", status.title)
    assertEquals("08:00", status.value)
    assertEquals("Fisica · Lab 2", status.detail)
    assertNull(status.progress)
    assertEquals(millis(thursday.plusDays(1).atTime(8, 0)), status.staleAfterMillis)
  }

  @Test
  fun onFridayAfternoonTheNextSchoolDayIsMonday() {
    val friday = thursday.plusDays(1)
    val status = SchoolWearSnapshotMapper.lesson(input(friday.atTime(14, 0)))

    assertEquals("Lun", status.title)
    assertEquals("08:00", status.value)
  }

  @Test
  fun withoutAnyTimetableTheLessonSaysSo() {
    val status = SchoolWearSnapshotMapper.lesson(input(thursday.atTime(10, 0), timetable = TimetableTemplate()))

    assertEquals("Orario", status.title)
    assertEquals("—", status.value)
    assertEquals("Nessuna lezione", status.detail)
    assertNull(status.progress)
    assertNull(status.staleAfterMillis)
    assertEquals(SchoolWearUris.Schedule, status.openUri)
  }

  // --- Orario del giorno -------------------------------------------------------------------------

  @Test
  fun todayScheduleRoundTripsThroughTheCodecAndMarksTheLiveLesson() {
    val now = thursday.atTime(9, 20)
    val status = SchoolWearSnapshotMapper.todaySchedule(input(now))

    assertEquals("Oggi", status.title)
    assertEquals("2", status.value)
    val payload = assertNotNullAndGet(SchoolWearCodec.decodeSchedule(status.detail))
    assertEquals("Oggi", payload.dayLabel)
    assertEquals(listOf("Inglese", "Matematica"), payload.lessons.map { it.subject })
    assertEquals(listOf(false, true), payload.lessons.map { it.live })
    assertEquals("09:00", payload.lessons[1].startTime)
    assertEquals("10:00", payload.lessons[1].endTime)
    assertEquals("Rossi", payload.lessons[1].teacher)
    assertEquals(millis(thursday.atTime(9, 0)), payload.currentLessonStartMillis)
    assertEquals(millis(thursday.atTime(10, 0)), payload.currentLessonEndMillis)
  }

  @Test
  fun afterTheLastLessonTheScheduleShowsTomorrow() {
    val status = SchoolWearSnapshotMapper.todaySchedule(input(thursday.atTime(15, 0)))
    val payload = assertNotNullAndGet(SchoolWearCodec.decodeSchedule(status.detail))

    assertEquals("Domani", status.title)
    assertEquals("Domani", payload.dayLabel)
    assertEquals(listOf("Fisica"), payload.lessons.map { it.subject })
    assertNull(payload.currentLessonStartMillis)
  }

  // --- Media e voti ------------------------------------------------------------------------------

  @Test
  fun averageMatchesTheHomeAndUsesTheItalianComma() {
    val grades = listOf(
      grade("g1", "MATEMATICA", 8.0),
      grade("g2", "MATEMATICA", 9.0),
      grade("g3", "INGLESE", 8.0),
    )
    val status = SchoolWearSnapshotMapper.average(input(thursday.atTime(10, 0), grades = grades))

    // Matematica 8,5 e Inglese 8 contano una volta ciascuna, come in Home.
    assertEquals(8.25, overallGradeAverage(grades)!!, 1e-9)
    assertEquals("Media", status.title)
    assertEquals("8,25", status.value)
    assertEquals("3 voti", status.detail)
    assertEquals(0.825f, assertNotNullAndGet(status.progress), 0.0001f)
    assertEquals(SchoolWearUris.Grades, status.openUri)
  }

  @Test
  fun averageCountsOnlyTheGradesThatMakeIt() {
    val grades = listOf(
      grade("g1", "MATEMATICA", 8.0),
      grade("blue", "MATEMATICA", 4.0).copy(weight = 100.0, color = "blue"),
      grade("canceled", "MATEMATICA", 3.0).copy(weight = 100.0, color = "red+canceled"),
      grade("zero", "MATEMATICA", 3.0).copy(weight = 0.0),
    )
    val status = SchoolWearSnapshotMapper.average(input(thursday.atTime(10, 0), grades = grades))

    assertEquals("8", status.value)
    assertEquals("1 voto", status.detail)
  }

  @Test
  fun excludedGradesAreStillThere() {
    val grades = listOf(grade("blue", "FISICA", 4.0).copy(color = "blue"))
    val status = SchoolWearSnapshotMapper.average(input(thursday.atTime(10, 0), grades = grades))
    assertEquals("—", status.value)
    assertEquals("Nessun voto che fa media", status.detail)
  }

  @Test
  fun averageWithoutGradesShowsADash() {
    val status = SchoolWearSnapshotMapper.average(input(thursday.atTime(10, 0)))

    assertEquals("Media", status.title)
    assertEquals("—", status.value)
    assertEquals("Nessun voto", status.detail)
    assertNull(status.progress)
  }

  @Test
  fun recentGradesAreNewestFirstAndCapped() {
    val grades = (1..20).map { day -> grade("g$day", "INGLESE", 6.0 + day % 4, date = "2026-11-%02d".format(day)) }
    val periods = listOf(
      Period(code = "Q1", order = 1, description = "Primo periodo", label = "Trimestre", isFinal = false, startDate = "2026-09-14", endDate = "2026-12-22"),
    )
    val status = SchoolWearSnapshotMapper.recentGrades(input(thursday.atTime(10, 0), grades = grades, periods = periods))
    val payload = assertNotNullAndGet(SchoolWearCodec.decodeGrades(status.detail))

    assertEquals("Voti", status.title)
    assertEquals(SchoolWearSnapshotMapper.MaxGrades, payload.grades.size)
    assertEquals("2026-11-20", payload.grades.first().date)
    assertEquals("Anno scolastico", payload.periodLabel)
    assertEquals(overallGradeAverage(grades)!!, payload.overallAverage!!, 1e-9)
    assertEquals(SchoolWearSnapshotMapper.formatAverage(overallGradeAverage(grades)!!), status.value)
  }

  // --- Compiti e verifiche -----------------------------------------------------------------------

  @Test
  fun openTasksListHomeworkThenAgendaWithoutDuplicatesOrPastItems() {
    val today = thursday
    val homeworks = listOf(
      homework("hw-today", today),
      homework("hw-done", today.plusDays(1), done = true),
      homework("hw-late", today.minusDays(1)),
    )
    val agenda = listOf(
      agendaItem("homework-hw-today", today, AgendaCategory.HOMEWORK, "Esercizi pag. 12"),
      agendaItem("ver-1", today.plusDays(1), AgendaCategory.ASSESSMENT, "Verifica di fisica"),
      agendaItem("lesson-1", today, AgendaCategory.LESSON, "Lezione"),
      agendaItem("evt-1", today.plusDays(5), AgendaCategory.EVENT, "Uscita didattica"),
      agendaItem("evt-old", today.minusDays(2), AgendaCategory.EVENT, "Vecchio"),
    )
    val status = SchoolWearSnapshotMapper.openTasks(input(today.atTime(10, 0), homeworks = homeworks, agenda = agenda))
    val payload = assertNotNullAndGet(SchoolWearCodec.decodeTasks(status.detail))

    assertEquals("Compiti", status.title)
    assertEquals("3", status.value)
    assertEquals(listOf("hw-today", "ver-1", "evt-1", "hw-done"), payload.items.map { it.id })
    val homework = payload.items.first()
    assertEquals(WearTaskKind.HOMEWORK, homework.kind)
    assertTrue(homework.canMarkDone)
    assertFalse(homework.done)
    assertEquals("Matematica", homework.subject)
    val assessment = payload.items[1]
    assertEquals(WearTaskKind.ASSESSMENT, assessment.kind)
    assertFalse(assessment.canMarkDone)
    assertEquals(WearTaskKind.EVENT, payload.items[2].kind)
    val done = payload.items.last()
    assertTrue(done.done)
    assertTrue(done.canMarkDone)
  }

  @Test
  fun openTasksAreCappedAndTextsAreTrimmed() {
    val homeworks = (0 until 30).map { i ->
      homework("hw$i", thursday.plusDays(i.toLong()), description = "Esercizio ".repeat(40))
    }
    val status = SchoolWearSnapshotMapper.openTasks(input(thursday.atTime(10, 0), homeworks = homeworks))
    val payload = assertNotNullAndGet(SchoolWearCodec.decodeTasks(status.detail))

    assertEquals(SchoolWearSnapshotMapper.MaxTasks, payload.items.size)
    assertTrue(payload.items.all { it.title == "Esercizio ".repeat(40).trim() })
    assertEquals("30", status.value)
  }

  @Test fun onlyHomeworkAssessmentsAndPendingTitlesGetMoreSpace() {
    val long = "è".repeat(450)
    val raw = input(thursday.atTime(8, 0), homeworks = listOf(homework("h", thursday, description = long)),
      agenda = listOf(agendaItem("a", thursday, AgendaCategory.ASSESSMENT, long),
        agendaItem("e", thursday, AgendaCategory.EVENT, long), agendaItem("c", thursday, AgendaCategory.HOMEWORK, long)),
      communications = listOf(communication("1", false).copy(title = long, needsJoin = true)))
    val tasks = SchoolWearCodec.decodeTasks(SchoolWearSnapshotMapper.openTasks(raw).detail)!!
    assertEquals(4, tasks.items.size)
    for (task in tasks.items) {
      val limit = if (task.kind == WearTaskKind.EVENT) 80 else 400
      assertEquals(long.take(limit - 1) + "…", task.title)
    }
    assertEquals(80, SchoolWearSnapshotMapper.nextUp(raw).detail!!.length)
    val requests = SchoolWearCodec.decodeNoticeboard(SchoolWearSnapshotMapper.requests(raw).detail)!!
    assertEquals(long.take(199) + "…", requests.pendingTitles.single())
  }

  /** Lette con la 7.17.1, che non salvava le risposte: al polso non tornano tutte le adesioni dell'anno. */
  @Test fun onlyRequestsKnownToBeOpenReachTheWrist() {
    val board = SchoolWearCodec.decodeNoticeboard(SchoolWearSnapshotMapper.requests(input(thursday.atTime(8, 0), communications = listOf(
      communication("vecchia", true).copy(title = "Vecchia", needsJoin = true, joinReply = null),
      communication("aperta", true).copy(title = "Aperta", needsJoin = true, joinReply = NoticeboardReply.PENDING),
      communication("nuova", false).copy(title = "Nuova", needsJoin = true, joinReply = null),
      communication("data", true).copy(title = "Data", needsJoin = true, joinReply = NoticeboardReply.YES),
    ))).detail)!!
    assertEquals(setOf("Aperta", "Nuova"), board.pendingTitles.toSet())
    assertEquals(2, board.joins)
  }

  @Test fun fullListsFitTheDataLayerIncludingUtf8JsonEscapesAndWireEnvelope() {
    // Sei byte JSON per carattere, più di qualunque testo UTF-8 normale.
    val text = "\u0001".repeat(450)
    val fullWeek = TimetableTemplate(slots = (4..5).flatMap { day ->
      List(12) { TemplateSlot(day, "%02d:00".format(it + 7), durationMinutes = 60, subject = text, teacher = text, room = text) }
    })
    val raw = input(thursday.atTime(8, 0), timetable = fullWeek,
      homeworks = List(365) { homework("h$it", thursday.plusDays(it.toLong()), description = text).copy(subject = text) },
      agenda = listOf(agendaItem("a", thursday, AgendaCategory.ASSESSMENT, text)),
      grades = List(12) { grade("$it", text, 7.5).copy(type = text, valueLabel = text) },
      communications = List(30) { communication("$it", false).copy(title = text, needsJoin = true) })
    val statuses = SchoolWearSnapshotMapper.map(raw)
    val board = SchoolWearCodec.decodeNoticeboard(statuses.byKey(SchoolWearKeys.Requests).detail)!!
    assertEquals(30, board.pendingTitles.size)
    assertTrue(board.pendingTitles.all { it.length == 200 })
    val day = SchoolWearCodec.decodeSchedule(statuses.byKey(SchoolWearKeys.TodaySchedule).detail)!!
    assertEquals(12, day.lessons.size)
    assertEquals(12, day.following.single().lessons.size)
    assertEquals(12, SchoolWearCodec.decodeGrades(statuses.byKey(SchoolWearKeys.RecentGrades).detail)!!.grades.size)
    val tasks = SchoolWearCodec.decodeTasks(statuses.byKey(SchoolWearKeys.OpenTasks).detail)!!
    assertEquals(15, tasks.items.size)
    assertEquals(400, tasks.nextAssessment!!.title.length)
    assertEquals(thursday.toString(), tasks.counts.first().date)
    for (status in statuses) {
      val bytes = FluidWearFormat.encode(status).size
      assertTrue("${status.key}: $bytes byte", bytes < 64 * 1024)
    }
  }

  @Test
  fun nextUpPrefersTheAssessmentOnTheSameDay() {
    val homeworks = listOf(homework("hw1", thursday.plusDays(1)))
    val agenda = listOf(agendaItem("ver-1", thursday.plusDays(1), AgendaCategory.ASSESSMENT, "Verifica di fisica"))
    val status = SchoolWearSnapshotMapper.nextUp(input(thursday.atTime(10, 0), homeworks = homeworks, agenda = agenda))

    assertEquals("Verifica", status.title)
    assertEquals("Domani", status.value)
    assertEquals("Fisica · Verifica di fisica", status.detail)
    assertEquals(SchoolWearUris.Tasks, status.openUri)
    assertEquals(millis(thursday.plusDays(2).atStartOfDay()), status.staleAfterMillis)
  }

  @Test
  fun nextUpShowsTodayHomeworkAndFarDatesAsDayMonth() {
    val today = SchoolWearSnapshotMapper.nextUp(
      input(thursday.atTime(10, 0), homeworks = listOf(homework("hw1", thursday))),
    )
    assertEquals("Compito", today.title)
    assertEquals("Oggi", today.value)
    assertEquals("Matematica · Esercizi pag. 12", today.detail)

    val far = SchoolWearSnapshotMapper.nextUp(
      input(thursday.atTime(10, 0), agenda = listOf(agendaItem("e", LocalDate.of(2027, 1, 14), AgendaCategory.EVENT, "Gita"))),
    )
    assertEquals("Agenda", far.title)
    assertEquals("14/01", far.value)
  }

  @Test
  fun nextUpWithNothingOpenSaysAllDone() {
    val status = SchoolWearSnapshotMapper.nextUp(
      input(thursday.atTime(10, 0), homeworks = listOf(homework("hw1", thursday, done = true))),
    )

    assertEquals("Compiti", status.title)
    assertEquals("0", status.value)
    assertEquals("Tutto fatto", status.detail)
    assertEquals(SchoolWearUris.Tasks, status.openUri)
  }

  // --- Bacheca -----------------------------------------------------------------------------------

  @Test
  fun noticeboardCountsUnreadCommunicationsAndNotes() {
    val status = SchoolWearSnapshotMapper.noticeboard(
      input(
        thursday.atTime(10, 0),
        communications = listOf(communication("c1", read = false), communication("c2", read = false), communication("c3", read = true)),
        notes = listOf(note("n1", read = false), note("n2", read = true)),
      ),
    )

    assertEquals("Bacheca", status.title)
    assertEquals("3", status.value)
    assertEquals("2 circolari · 1 nota", status.detail)
    assertEquals(SchoolWearUris.Home, status.openUri)
  }

  @Test
  fun noticeboardWithEverythingReadSaysSo() {
    val status = SchoolWearSnapshotMapper.noticeboard(
      input(thursday.atTime(10, 0), communications = listOf(communication("c1", read = true))),
    )

    assertEquals("0", status.value)
    assertEquals("Tutto letto", status.detail)
  }

  // --- Insieme -----------------------------------------------------------------------------------

  @Test
  fun mapCoversEveryKeyWithShortValuesAndBoundedDetails() {
    val inputs = listOf(
      input(thursday.atTime(8, 30)),
      input(thursday.atTime(7, 0)),
      input(thursday.atTime(18, 0)),
      input(thursday.atTime(18, 0), timetable = TimetableTemplate()),
      input(
        thursday.atTime(9, 30),
        grades = listOf(grade("g1", "MATEMATICA", 10.0), grade("g2", "INGLESE", 7.33)),
        homeworks = (0 until 200).map { homework("hw$it", thursday.plusDays(1)) },
        communications = (0 until 150).map { communication("c$it", read = false) },
      ),
    )
    val richKeys = setOf(SchoolWearKeys.TodaySchedule, SchoolWearKeys.OpenTasks, SchoolWearKeys.RecentGrades, SchoolWearKeys.Requests)
    for (input in inputs) {
      val statuses = SchoolWearSnapshotMapper.map(input)
      assertEquals(SchoolWearKeys.All, statuses.map { it.key })
      for (status in statuses) {
        assertTrue("${status.key}: «${status.value}»", status.value.length <= SchoolWearSnapshotMapper.MaxValueLength)
        assertTrue(status.progress == null || status.progress!! in 0f..1f)
        if (status.key !in richKeys) {
          assertTrue("${status.key}: ${status.detail}", (status.detail?.length ?: 0) <= SchoolWearSnapshotMapper.MaxTextLength)
        } else {
          assertTrue(status.detail!!.toByteArray(Charsets.UTF_8).size < 16 * 1024)
        }
      }
    }
    val busy = SchoolWearSnapshotMapper.map(inputs.last())
    assertEquals("99+", busy.byKey(SchoolWearKeys.Noticeboard).value)
    assertEquals("200", busy.byKey(SchoolWearKeys.OpenTasks).value)
  }

  @Test
  fun sameInputGivesTheSameStatuses() {
    val input = input(thursday.atTime(8, 45), grades = listOf(grade("g1", "MATEMATICA", 7.0)))
    assertEquals(SchoolWearSnapshotMapper.map(input), SchoolWearSnapshotMapper.map(input))
  }

  @Test
  fun cleanCollapsesWhitespaceAndTruncates() {
    assertEquals("a b c", SchoolWearSnapshotMapper.clean("  a\n b\t\tc ", 80))
    val long = SchoolWearSnapshotMapper.clean("x".repeat(200), 80)
    assertEquals(80, long.length)
    assertTrue(long.endsWith("…"))
  }

  @Test
  fun cleanNeverSplitsAnEmoji() {
    for (pad in 0..3) for (max in listOf(1, 2, 8, 80, 200, 400)) {
      val text = SchoolWearSnapshotMapper.clean("a".repeat(pad) + "\uD83D\uDE00".repeat(400), max)
      assertTrue("$pad, $max: ${text.length}", text.length <= max)
      assertEquals("$pad, $max", text, String(text.toByteArray(), Charsets.UTF_8))
    }
  }

  @Test fun scheduleIncludesDatesSourceAndNextDayButOmitsHolidays() {
    val now = thursday.atTime(8, 25)
    val raw = SchoolWearSnapshotMapper.todaySchedule(input(now))
    val day = SchoolWearCodec.decodeSchedule(raw.detail)!!
    assertEquals("2026-12-10", day.date)
    assertTrue(day.lessons.all { it.fromTemplate })
    assertEquals("2026-12-11", day.following.single().date)
    val closed = agendaItem("e", thursday, AgendaCategory.EVENT, "Sospensione delle lezioni")
    assertTrue(SchoolWearSnapshotMapper.todayWindows(input(now, agenda = listOf(closed))).isEmpty())
    val christmas = LocalDate.of(2026, 12, 25).atTime(8, 0)
    assertTrue(SchoolWearSnapshotMapper.todayWindows(input(christmas)).isEmpty())
    val ended = Period("q", 1, "", "", false, "2026-09-10", "2027-06-08")
    val june = LocalDate.of(2027, 6, 10).atTime(8, 25)
    assertTrue(SchoolWearSnapshotMapper.todayWindows(input(june, periods = listOf(ended))).isEmpty())
  }

  @Test fun personalAndRecategorizedHomeworkMatchTheAgenda() {
    val work = homework("a", thursday)
    val changed = agendaItem("homework-a", thursday, AgendaCategory.ASSESSMENT, "Interrogazione")
    val personal = agendaItem("b", thursday, AgendaCategory.HOMEWORK, "Tema")
    val raw = SchoolWearSnapshotMapper.openTasks(input(thursday.atTime(9, 0), homeworks = listOf(work), agenda = listOf(changed, personal)))
    val tasks = SchoolWearCodec.decodeTasks(raw.detail)!!
    assertEquals(listOf(WearTaskKind.ASSESSMENT, WearTaskKind.HOMEWORK), tasks.items.map { it.kind })
    assertEquals("homework-a", tasks.nextAssessment?.id)
    assertTrue(tasks.items.none { it.canMarkDone })
    assertEquals(1, tasks.counts.single().totalHomework)
  }

  @Test fun mostRecentTickStaysUndoableBeyondFifteenAndTotalsAreExact() {
    val work = (1..25).map { homework("h$it", thursday, done = it in 23..25) }
    val raw = SchoolWearSnapshotMapper.openTasks(input(thursday.atTime(9, 0), homeworks = work).copy(lastCompletedId = "h25"))
    val tasks = SchoolWearCodec.decodeTasks(raw.detail)!!
    assertEquals(15, tasks.items.size)
    assertTrue(tasks.items.last().done && tasks.items.last().canMarkDone)
    assertEquals("h25", tasks.items.last().id)
    assertEquals("22", raw.value)
    assertEquals(22, tasks.counts.single().homework)
    assertEquals(25, tasks.counts.single().totalHomework)
  }

  @Test fun readNoticeMayStillNeedSignatureAndJoin() {
    val notice = communication("a", read = true).copy(needsAck = true, signReply = NoticeboardReply.PENDING, needsJoin = true)
    val raw = SchoolWearSnapshotMapper.requests(input(thursday.atTime(10, 0), communications = listOf(notice)))
    val board = SchoolWearCodec.decodeNoticeboard(raw.detail)!!
    assertEquals(0, board.unread)
    assertEquals(1, board.signatures)
    assertEquals(1, board.joins)
    assertEquals(listOf(notice.title), board.pendingTitles)
  }

  private fun <T : Any> assertNotNullAndGet(value: T?): T {
    assertNotNull(value)
    return value!!
  }

  private fun event(date: String, title: String) =
    agendaItem(date, LocalDate.parse(date), AgendaCategory.EVENT, title)

  private fun windows(date: String, agenda: List<AgendaItem>) =
    SchoolWearSnapshotMapper.todayWindows(input(LocalDate.parse(date).atTime(8, 15), agenda = agenda))

  @Test fun returnAfterHolidaysIsNeitherAClosureNorANewBreak() {
    val start = event("2026-12-23", "Vacanze di Natale")
    for (title in listOf("Ripresa delle lezioni dopo le vacanze di Natale", "Rientro dalle vacanze",
      "Riprendono le lezioni dopo le vacanze", "Ripresa", "Rientro")) {
      val back = event("2027-01-07", title)
      for (events in listOf(listOf(start, back), listOf(back, start))) {
        assertTrue(title, windows("2027-01-04", events).isEmpty())
        for (day in listOf("2027-01-07", "2027-01-08", "2027-01-14", "2027-01-21")) {
          val slots = windows(day, events)
          assertTrue("$title $day", slots.isNotEmpty() && slots.none { it.uncertain })
        }
      }
    }
  }

  @Test fun firstReturnEndsOnlyThePreviousBreakRegardlessOfEventOrder() {
    val events = listOf(event("2026-12-23", "Vacanze di Natale"), event("2027-01-04", "Ripresa delle lezioni"),
      event("2027-01-14", "Rientro a scuola"))
    for (agenda in listOf(events, events.reversed())) {
      val slots = windows("2027-01-04", agenda)
      assertTrue(slots.isNotEmpty() && slots.none { it.uncertain })
    }
    val anotherBreak = events.take(2) + event("2027-01-07", "Vacanze invernali")
    for (agenda in listOf(anotherBreak, anotherBreak.reversed())) {
      val slots = windows("2027-01-08", agenda)
      assertTrue(slots.isNotEmpty() && slots.all { it.uncertain })
    }
  }

  @Test fun isolatedSuspensionDoesNotExtendToAnUnrelatedReturn() {
    val election = event("2026-12-10", "Sospensione delle lezioni per elezioni")
    val back = event("2027-01-07", "Ripresa delle lezioni")
    for (agenda in listOf(listOf(election, back), listOf(back, election))) {
      assertTrue(windows("2026-12-10", agenda).let { day -> day.isNotEmpty() && day.all { it.uncertain } })
      val slots = windows("2026-12-11", agenda)
      assertTrue(slots.isNotEmpty() && slots.none { it.uncertain })
    }
    for (dates in listOf("dal 10/12 al 14/12", "dal 10 al 14 dicembre")) {
      val range = event("2026-12-10", "Sospensione delle lezioni $dates")
      assertTrue(windows("2026-12-14", listOf(range, back)).let { day -> day.isNotEmpty() && day.all { it.uncertain } })
      assertTrue(windows("2026-12-17", listOf(range, back)).isNotEmpty())
    }
  }

  @Test fun christmasBreakUntilSchoolReturnsAndSignedLessonsStillWin() {
    val closed = agendaItem("c", LocalDate.parse("2026-12-23"), AgendaCategory.EVENT, "Vacanze di Natale")
    val back = agendaItem("r", LocalDate.parse("2027-01-07"), AgendaCategory.EVENT, "Ripresa delle lezioni")
    fun day(date: String) = input(LocalDate.parse(date).atTime(8, 15), agenda = listOf(closed, back))
    for (date in listOf("2026-12-24", "2026-12-28", "2026-12-31", "2027-01-04")) {
      assertTrue(date, SchoolWearSnapshotMapper.todayWindows(day(date)).isEmpty())
    }
    assertTrue(SchoolWearSnapshotMapper.todayWindows(day("2027-01-07")).isNotEmpty())
    val holiday = agendaItem("e", LocalDate.parse("2026-12-08"), AgendaCategory.EVENT, "Festività")
    val regular = day("2026-12-10").copy(agenda = listOf(holiday, closed, back))
    assertTrue(SchoolWearSnapshotMapper.todayWindows(regular).isNotEmpty())
    assertTrue(SchoolWearSnapshotMapper.todayWindows(regular).none { it.uncertain })
    val noReturn = day("2026-12-24").copy(agenda = listOf(closed))
    val possible = SchoolWearCodec.decodeSchedule(SchoolWearSnapshotMapper.todaySchedule(noReturn).detail)!!
    assertTrue(possible.lessons.isNotEmpty())
    assertTrue(possible.lessons.all { it.fromTemplate && it.uncertain })
    val signed = Lesson("l", "Arte", "2026-12-24", "08:00", 60, isSigned = true)
    val withLesson = day("2026-12-24").copy(lessons = listOf(signed))
    assertEquals("Arte", SchoolWearSnapshotMapper.todayWindows(withLesson).single().subject)
  }
}
