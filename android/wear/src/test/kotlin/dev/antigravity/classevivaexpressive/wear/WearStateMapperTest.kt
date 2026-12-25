package dev.antigravity.classevivaexpressive.wear

import androidx.compose.ui.graphics.luminance
import dev.antigravity.classevivaexpressive.core.domain.wear.WearDueCounts
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearCodec
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearEvents
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearUris
import dev.antigravity.classevivaexpressive.core.domain.wear.WearGradeEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearGradesPayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearLessonEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearNoticeboardPayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearSchedulePayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearScope
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskKind
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTasksPayload
import dev.antigravity.fluidengine.wear.sync.FluidWearDelivery
import dev.antigravity.fluidengine.wear.sync.FluidWearDeliveryState
import dev.antigravity.fluidengine.wear.sync.FluidWearEvent
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** La logica dell'orologio senza Android: rotte, ricevute dei compiti, payload vuoti o rotti, righe e medie. */
class WearStateMapperTest {

  // --- Rotte ---

  @Test
  fun `ogni deep-link apre la sua schermata`() {
    assertEquals(WearRoute.Home, WearRoute.parse(SchoolWearUris.Home))
    assertEquals(WearRoute.Schedule, WearRoute.parse(SchoolWearUris.Schedule))
    assertEquals(WearRoute.Tasks, WearRoute.parse(SchoolWearUris.Tasks))
    assertEquals(WearRoute.Grades, WearRoute.parse(SchoolWearUris.Grades))
    for (route in WearRoute.entries) assertEquals(route, WearRoute.parse(route.uri))
  }

  @Test
  fun `i deep-link tollerano barra finale, query e maiuscole`() {
    assertEquals(WearRoute.Tasks, WearRoute.parse("classeviva-wear://tasks/"))
    assertEquals(WearRoute.Grades, WearRoute.parse("classeviva-wear://grades?periodo=1"))
    assertEquals(WearRoute.Schedule, WearRoute.parse("  CLASSEVIVA-WEAR://Schedule  "))
  }

  @Test
  fun `un indirizzo sconosciuto o vuoto non apre niente di strano`() {
    assertNull(WearRoute.parse(null))
    assertNull(WearRoute.parse(""))
    assertNull(WearRoute.parse("classeviva-wear://"))
    assertNull(WearRoute.parse("classeviva-wear://bacheca"))
    assertNull(WearRoute.parse("https://web.spaggiari.eu/tasks"))
    assertEquals(WearRoute.Home, WearRoute.fromUri("rotto"))
    assertEquals(WearRoute.Home, WearRoute.fromUri(null))
  }

  // --- Ricevute dei compiti ---

  private fun delivery(
    id: String,
    homeworkId: String,
    type: String = SchoolWearEvents.MarkHomeworkDone,
    state: FluidWearDeliveryState = FluidWearDeliveryState.Queued,
    createdAt: Long = 1_000,
    settledAt: Long? = null,
  ) = FluidWearDelivery(
    event = FluidWearEvent(id = id, type = type, payload = homeworkId, createdAtMillis = createdAt),
    state = state,
    settledAtMillis = settledAt,
    confirmedByPhone = settledAt != null,
  )

  @Test
  fun `lo stato di consegna va da nessuno a In coda a Registrato o Non registrato`() {
    assertNull(WearStateMapper.homeworkDeliveryState("hw-1", emptyList()))

    val queued = listOf(delivery("e1", "hw-1"))
    assertEquals(FluidWearDeliveryState.Queued, WearStateMapper.homeworkDeliveryState("hw-1", queued))

    val registered = listOf(delivery("e1", "hw-1", state = FluidWearDeliveryState.Registered, settledAt = 2_000))
    assertEquals(FluidWearDeliveryState.Registered, WearStateMapper.homeworkDeliveryState("hw-1", registered))

    val refused = listOf(delivery("e1", "hw-1", state = FluidWearDeliveryState.Refused, settledAt = 2_000))
    assertEquals(FluidWearDeliveryState.Refused, WearStateMapper.homeworkDeliveryState("hw-1", refused))
  }

  @Test
  fun `conta l'ultimo tocco sul compito, e solo sui compiti`() {
    val deliveries = listOf(
      delivery("e1", "hw-1", state = FluidWearDeliveryState.Registered, settledAt = 2_000),
      delivery("e2", "hw-2"),
      FluidWearDelivery(
        event = FluidWearEvent("e3", SchoolWearEvents.RequestSync, payload = "hw-1", createdAtMillis = 3_000),
        state = FluidWearDeliveryState.Expired,
      ),
      delivery("e4", "hw-1", type = SchoolWearEvents.UndoHomeworkDone, createdAt = 4_000),
    )
    val latest = WearStateMapper.latestHomeworkDelivery("hw-1", deliveries)
    assertEquals("e4", latest?.event?.id)
    assertEquals(FluidWearDeliveryState.Queued, WearStateMapper.homeworkDeliveryState("hw-1", deliveries))
    assertEquals(FluidWearDeliveryState.Queued, WearStateMapper.homeworkDeliveryState("hw-2", deliveries))
    assertNull(WearStateMapper.homeworkDeliveryState("hw-3", deliveries))
  }

  @Test
  fun `il tocco al polso vince finche' il telefono non ripubblica`() {
    val entry = WearTaskEntry(id = "hw-1", title = "Esercizi p. 12", dueDate = "Domani", done = false, canMarkDone = true)
    assertFalse(WearStateMapper.isHomeworkDone(entry, null, payloadUpdatedAtMillis = 500))

    val queued = delivery("e1", "hw-1")
    assertTrue(WearStateMapper.isHomeworkDone(entry, queued, payloadUpdatedAtMillis = 500))

    val registered = delivery("e1", "hw-1", state = FluidWearDeliveryState.Registered, settledAt = 2_000)
    assertTrue(WearStateMapper.isHomeworkDone(entry, registered, payloadUpdatedAtMillis = 500))
    assertEquals(FluidWearDeliveryState.Registered, WearStateMapper.visibleReceipt(registered, 500))
    // Il telefono ha ripubblicato dopo la ricevuta: parla il suo dato, e la ricevuta sparisce.
    assertFalse(WearStateMapper.isHomeworkDone(entry, registered, payloadUpdatedAtMillis = 3_000))
    assertNull(WearStateMapper.visibleReceipt(registered, 3_000))

    val refused = delivery("e1", "hw-1", state = FluidWearDeliveryState.Refused, settledAt = 2_000)
    assertFalse(WearStateMapper.isHomeworkDone(entry, refused, payloadUpdatedAtMillis = 500))
    assertEquals(FluidWearDeliveryState.Refused, WearStateMapper.visibleReceipt(refused, 500))
    assertNull(WearStateMapper.visibleReceipt(refused, 3_000))
    assertNull(WearStateMapper.visibleReceipt(refused.copy(state = FluidWearDeliveryState.Expired), 3_000))

    val undo = delivery("e2", "hw-1", type = SchoolWearEvents.UndoHomeworkDone)
    assertFalse(WearStateMapper.isHomeworkDone(entry.copy(done = true), undo, payloadUpdatedAtMillis = 500))
  }

  @Test
  fun `il tocco alterna fatto e da fare`() {
    assertEquals(SchoolWearEvents.MarkHomeworkDone, WearStateMapper.toggleEventType(currentlyDone = false))
    assertEquals(SchoolWearEvents.UndoHomeworkDone, WearStateMapper.toggleEventType(currentlyDone = true))
    assertEquals("Segnato come fatto", WearStateMapper.enqueuedToast(markedDone = true))
    assertEquals("Segnato da fare", WearStateMapper.enqueuedToast(markedDone = false))
  }

  @Test
  fun `le etichette delle ricevute sono quelle del polso`() {
    assertNull(WearStateMapper.receiptLabel(null))
    assertEquals("In coda…", WearStateMapper.receiptLabel(FluidWearDeliveryState.Queued))
    assertEquals("Registrato", WearStateMapper.receiptLabel(FluidWearDeliveryState.Registered))
    assertEquals("Non registrato", WearStateMapper.receiptLabel(FluidWearDeliveryState.Refused))
    assertEquals("Scaduto", WearStateMapper.receiptLabel(FluidWearDeliveryState.Expired))

    assertNull(WearStateMapper.settledToast(delivery("e1", "hw-1")))
    assertEquals(
      "Registrato sul telefono",
      WearStateMapper.settledToast(delivery("e1", "hw-1", state = FluidWearDeliveryState.Registered, settledAt = 1)),
    )
  }

  @Test
  fun `il sottotitolo del compito mostra la ricevuta al posto della materia`() {
    val entry = WearTaskEntry(id = "hw-1", title = "Esercizi", subject = "Matematica", dueDate = "Domani", canMarkDone = true)
    assertEquals("Matematica · Domani", WearStateMapper.taskSubtitle(entry, null))
    assertEquals("In coda… · Domani", WearStateMapper.taskSubtitle(entry, FluidWearDeliveryState.Queued))
    assertEquals("Registrato · Domani", WearStateMapper.taskSubtitle(entry, FluidWearDeliveryState.Registered))
    val assessment = WearTaskEntry(id = "a-1", title = "Storia", dueDate = "Ven 12", kind = WearTaskKind.ASSESSMENT)
    assertEquals("Verifica · Ven 12", WearStateMapper.taskSubtitle(assessment, null))
  }

  // --- Payload ---

  private fun status(key: String, detail: String? = null, value: String = "—", updatedAt: Long = 1_000) =
    FluidWearStatus(key = key, title = key, value = value, detail = detail, updatedAtMillis = updatedAt)

  @Test
  fun `senza stati l'istantanea e' vuota`() {
    val snapshot = WearStateMapper.snapshot(emptyMap())
    assertTrue(snapshot.isEmpty)
    assertEquals(SchoolWearSnapshot.Empty, snapshot)
  }

  @Test
  fun `i payload vuoti o rotti diventano null senza perdere il resto`() {
    val statuses = mapOf(
      SchoolWearKeys.Lesson to status(SchoolWearKeys.Lesson, detail = "Aula 3", value = "10:00"),
      SchoolWearKeys.TodaySchedule to status(SchoolWearKeys.TodaySchedule, detail = "{non e' json"),
      SchoolWearKeys.OpenTasks to status(SchoolWearKeys.OpenTasks, detail = ""),
      SchoolWearKeys.RecentGrades to status(SchoolWearKeys.RecentGrades, detail = null),
    )
    val snapshot = WearStateMapper.snapshot(statuses)
    assertFalse(snapshot.isEmpty)
    assertEquals("10:00", snapshot.lesson?.value)
    assertNull(snapshot.schedule)
    assertNull(snapshot.tasks)
    assertNull(snapshot.grades)
    assertEquals(1_000L, snapshot.tasksUpdatedAtMillis)
    assertEquals("Non ancora sincronizzato", WearStateMapper.scheduleSubtitle(snapshot.schedule))
  }

  @Test
  fun `i payload ricchi si decodificano dal dettaglio`() {
    val schedule = WearSchedulePayload(
      dayLabel = "Lunedì 7",
      lessons = listOf(
        WearLessonEntry("08:00", "09:00", "Italiano", room = "Aula 3"),
        WearLessonEntry("09:00", "10:00", "Matematica", live = true),
      ),
    )
    val tasks = WearTasksPayload(
      listOf(
        WearTaskEntry("hw-1", "Esercizi", dueDate = "Domani", canMarkDone = true),
        WearTaskEntry("hw-2", "Tema", dueDate = "Ven", done = true, canMarkDone = true),
        WearTaskEntry("a-1", "Storia", dueDate = "Gio", kind = WearTaskKind.ASSESSMENT),
      ),
    )
    val grades = WearGradesPayload(
      overallAverage = 7.856,
      periodLabel = "Primo periodo",
      grades = listOf(WearGradeEntry("Matematica", "8", 8.0, "02/12"), WearGradeEntry("Fisica", "5½", 5.5, "01/12", "Scritto")),
    )
    val snapshot = WearStateMapper.snapshot(
      mapOf(
        SchoolWearKeys.TodaySchedule to status(SchoolWearKeys.TodaySchedule, SchoolWearCodec.encodeSchedule(schedule)),
        SchoolWearKeys.OpenTasks to status(SchoolWearKeys.OpenTasks, SchoolWearCodec.encodeTasks(tasks)),
        SchoolWearKeys.RecentGrades to status(SchoolWearKeys.RecentGrades, SchoolWearCodec.encodeGrades(grades)),
      ),
    )
    assertEquals(schedule, snapshot.schedule)
    assertEquals(tasks, snapshot.tasks)
    assertEquals(grades, snapshot.grades)

    assertEquals("Ora: Matematica", WearStateMapper.scheduleSubtitle(snapshot.schedule))
    assertEquals("1 compito · 1 verifica", WearStateMapper.tasksSubtitle(snapshot.tasks))
    assertEquals("Media 7,86 · 2 voti", WearStateMapper.gradesSubtitle(snapshot.grades))
    assertEquals("08:00–09:00 · Aula 3", WearStateMapper.lessonSubtitle(schedule.lessons[0]))
    assertEquals("01/12 · Scritto", WearStateMapper.gradeSubtitle(grades.grades[1]))
  }

  @Test
  fun `i sottotitoli della Home al plurale giusto e senza dati`() {
    assertEquals("Nessuna lezione", WearStateMapper.scheduleSubtitle(WearSchedulePayload("Oggi")))
    assertEquals(
      "2 lezioni",
      WearStateMapper.scheduleSubtitle(
        WearSchedulePayload("Oggi", listOf(WearLessonEntry("08:00", "09:00", "A"), WearLessonEntry("09:00", "10:00", "B"))),
      ),
    )
    assertEquals("Niente in scadenza", WearStateMapper.tasksSubtitle(WearTasksPayload()))
    assertEquals("Non ancora sincronizzato", WearStateMapper.tasksSubtitle(null))
    assertEquals(
      "Domani · Storia",
      WearStateMapper.tasksSubtitle(null, status(SchoolWearKeys.NextUp, detail = "Storia", value = "Dom.")),
    )
    assertEquals("Non ancora sincronizzato", WearStateMapper.gradesSubtitle(null))
    assertEquals("Nessun voto", WearStateMapper.gradesSubtitle(WearGradesPayload()))
    assertEquals("Media 8,3", WearStateMapper.gradesSubtitle(null, status(SchoolWearKeys.Average, value = "8,3")))
  }

  @Test
  fun `la bacheca dice le non lette o Nessuna novita'`() {
    val board = status(SchoolWearKeys.Noticeboard, detail = "Uscita anticipata", value = "3")
    assertEquals("1 non letta", WearStateMapper.noticeboardSubtitle(board.copy(value = "1", detail = null), 2_000))
    assertEquals("3 non lette · Uscita anticipata", WearStateMapper.noticeboardSubtitle(board, 2_000))
    assertEquals("Nessuna novità", WearStateMapper.noticeboardSubtitle(board.copy(value = "0", detail = null), 2_000))
    assertEquals(
      WearStateMapper.StaleText,
      WearStateMapper.noticeboardSubtitle(board.copy(staleAfterMillis = 1_500), 2_000),
    )
  }

  @Test
  fun `la media all'italiana senza zeri inutili`() {
    assertEquals("8,3", WearStateMapper.formatAverage(8.3))
    assertEquals("7,86", WearStateMapper.formatAverage(7.856))
    assertEquals("8", WearStateMapper.formatAverage(8.0))
    assertEquals("10", WearStateMapper.formatAverage(10.0))
    assertNull(WearStateMapper.formatAverage(null))
    assertNull(WearStateMapper.formatAverage(Double.NaN))
  }

  // --- Lezione ---

  @Test
  fun `l'anello segue gli orari della lezione in corso`() {
    val snapshot = SchoolWearSnapshot(
      schedule = WearSchedulePayload("Oggi", currentLessonStartMillis = 10_000, currentLessonEndMillis = 20_000),
    )
    val ring = WearStateMapper.lessonRing(snapshot, nowMillis = 12_500)
    assertNotNull(ring)
    assertTrue(ring!!.running)
    assertEquals(10_000L, ring.durationMs)
    assertEquals(2_500L, ring.positionAt(12_500))
    assertEquals(0.25f, WearStateMapper.lessonProgress(snapshot, 12_500)!!, 0.0001f)
    assertEquals("Adesso", WearStateMapper.lessonHeading(snapshot, 12_500))
    // Fuori dalla lezione niente anello.
    assertNull(WearStateMapper.lessonRing(snapshot, nowMillis = 25_000))
  }

  @Test
  fun `senza orari l'anello viene dall'avanzamento della lezione, se non e' vecchia`() {
    val lesson = status(SchoolWearKeys.Lesson, detail = "Aula 3", value = "10:00").copy(progress = 0.6f)
    val snapshot = SchoolWearSnapshot(lesson = lesson)
    val ring = WearStateMapper.lessonRing(snapshot, nowMillis = 2_000)!!
    assertFalse(ring.running)
    assertEquals(0.6f, WearStateMapper.lessonProgress(snapshot, 2_000)!!, 0.001f)
    assertEquals("Prossima", WearStateMapper.lessonHeading(snapshot, 2_000))

    val stale = SchoolWearSnapshot(lesson = lesson.copy(staleAfterMillis = 1_500))
    assertNull(WearStateMapper.lessonRing(stale, nowMillis = 2_000))
    assertEquals(WearStateMapper.StaleText, WearStateMapper.statusDetail(stale.lesson, 2_000))
    assertEquals("Aula 3", WearStateMapper.statusDetail(lesson, 2_000))
    assertNull(WearStateMapper.lessonRing(SchoolWearSnapshot(lesson = lesson.copy(progress = null)), 2_000))
  }

  @Test fun orarioSenzaRipetizioniEConProvenienza() {
    val lesson = status(SchoolWearKeys.Lesson, "Aula 3 · fino alle 11:00", "11:00")
    val snapshot = SchoolWearSnapshot(lesson = lesson)
    assertEquals("Aula 3", lesson.roomDetail())
    assertEquals("Alle 11:00", snapshot.lessonTime())
    assertEquals("Fino alle 11:00", snapshot.copy(lesson = lesson.copy(progress = .4f)).lessonTime())
    assertNull(snapshot.copy(lesson = lesson.copy(value = "—")).lessonTime())
    assertEquals("Aula 3 · fino alle 11 · Orario tipo",
      WearStateMapper.lessonDetail(WearLessonEntry("10:00", "11:00", "Arte", "3", fromTemplate = true)))
    assertEquals("fino alle 9", WearStateMapper.lessonDetail(WearLessonEntry("08:00", "09:00", "Arte")))
    assertEquals("fino alle 12:45", WearStateMapper.lessonDetail(WearLessonEntry("11:45", "12:45", "Arte")))
    val stale = snapshot.copy(scheduleStale = true, schedule = WearSchedulePayload("Oggi",
      currentLessonStartMillis = 1, currentLessonEndMillis = 100))
    assertNull(WearStateMapper.lessonRing(stale, 50))
  }

  @Test fun riepilogoCompitiApertiOggiESulTotale() {
    val snapshot = SchoolWearSnapshot(todayHomework = 2, openTasksCount = 18)
    assertEquals("18 compiti da fare\n2 per oggi", WearStateMapper.tasksSummary(snapshot))
    assertEquals("1 compito da fare\nNessuno per oggi",
      WearStateMapper.tasksSummary(snapshot.copy(todayHomework = 0, openTasksCount = 1)))
    assertEquals("Niente in scadenza", WearStateMapper.tasksSummary(snapshot.copy(todayHomework = 0, openTasksCount = 0)))
    val task = WearTaskEntry("1", "Esercizi 1–3", "Matematica", "Domani")
    assertEquals("Domani · Matematica", WearStateMapper.taskHeading(task))
    assertEquals("Interrogazione", WearStateMapper.assessmentLabel(task.copy(title = "Interrogazioni di storia")))
    assertEquals("Prossima verifica", WearStateMapper.assessmentLabel(task.copy(title = "Verifica sui polinomi")))
    assertEquals("Domani · Verifica", WearStateMapper.taskHeading(task.copy(subject = null, kind = WearTaskKind.ASSESSMENT)))
  }

  @Test fun orarioParteDallaLezioneInCorsoODallaProssima() {
    val day = WearSchedulePayload("Oggi", date = "2026-12-16", lessons = listOf(
      WearLessonEntry("08:00", "09:00", "Arte"), WearLessonEntry("09:00", "10:00", "Storia"), WearLessonEntry("11:00", "12:00", "Fisica")))
    fun start(next: String, live: Int? = null, date: String? = day.date) = WearStateMapper.scheduleStart(SchoolWearSnapshot(
      lesson = status(SchoolWearKeys.Lesson, null, next),
      schedule = day.copy(date = date, lessons = day.lessons.mapIndexed { index, entry -> entry.copy(live = index == live) })))
    assertEquals("prima di scuola", 0, start("08:00"))
    assertEquals("in corso", 1, start("09:00", live = 0))
    assertEquals("ora buca", 3, start("11:00"))
    assertEquals("giornata senza data", 0, start("11:00", date = null))
    assertEquals(0, WearStateMapper.scheduleStart(SchoolWearSnapshot()))
  }

  @Test fun testoDelleScadenzeVuoteEDelleVerifiche() {
    val test = WearTaskEntry("1", "Sistemi lineari", "Matematica", "2026-12-17", WearTaskKind.ASSESSMENT)
    assertEquals("Verifica: Sistemi lineari", WearStateMapper.tileTaskText(test))
    for (text in listOf("Verifica sui sistemi", "INTERROGAZIONI programmate")) {
      assertEquals(text, WearStateMapper.tileTaskText(test.copy(title = text)))
    }
    assertEquals("Verifica: Verificare i calcoli", WearStateMapper.tileTaskText(test.copy(title = "Verificare i calcoli")))
    assertEquals("Sistemi lineari", WearStateMapper.tileTaskText(test.copy(subject = null)))
    assertEquals("Sistemi lineari", WearStateMapper.tileTaskText(test.copy(kind = WearTaskKind.HOMEWORK)))
    assertEquals("Verifica", WearStateMapper.tileTaskText(test.copy(title = " ")))
    val blank = WearTaskEntry("2", "", "Arte", "2026-12-17")
    assertEquals("Compito", WearStateMapper.taskText(blank))
    assertEquals("Da fare", WearStateMapper.taskText(blank.copy(subject = null)))
    val now = java.time.LocalDate.parse("2026-12-16").atTime(8, 0).atZone(java.time.ZoneOffset.UTC).toInstant().toEpochMilli()
    val next = WatchSnapshotDecoder().snapshot(mapOf(SchoolWearKeys.OpenTasks to
      status(SchoolWearKeys.OpenTasks, SchoolWearCodec.encodeTasks(WearTasksPayload(listOf(blank), WearScope("s", "y"))))), now, java.time.ZoneOffset.UTC)
    assertEquals("Arte", next.nextUp?.detail)
  }

  @Test fun bachecaEAssenzeRispettanoSingolareEPlurale() {
    val requests = WearNoticeboardPayload(1, 1, 2)
    val snapshot = SchoolWearSnapshot(requests = requests,
      noticeboard = status(SchoolWearKeys.Noticeboard, "1 circolare", "1"))
    assertEquals("1 da firmare\n2 adesioni\n1 circolare da leggere", WearStateMapper.boardSummary(snapshot, 0))
    assertEquals("2 da firmare\n1 adesione\n3 da leggere",
      WearStateMapper.boardSummary(snapshot.copy(requests = WearNoticeboardPayload(3, 2, 1)), 0))
    assertEquals("Tutto letto", WearStateMapper.boardSummary(snapshot.copy(requests = WearNoticeboardPayload()), 0))
    assertEquals("1 giustificazione da fare\nApri Assenze sul telefono", WearStateMapper.absenceLabel(1))
    assertEquals("3 giustificazioni da fare\nApri Assenze sul telefono", WearStateMapper.absenceLabel(3))
  }

  @Test fun bachecaDistingueNoteECircolariAncheSenzaRichieste() {
    val board = status(SchoolWearKeys.Noticeboard, "2 circolari · 1 nota", "3")
    val snapshot = SchoolWearSnapshot(requests = WearNoticeboardPayload(3), noticeboard = board)
    assertEquals("2 circolari da leggere\n1 nota da leggere", WearStateMapper.boardSummary(snapshot, 0))
    assertEquals("2 circolari da leggere\n1 nota da leggere", WearStateMapper.boardSummary(snapshot.copy(requests = null), 0))
    assertEquals("3 da leggere", WearStateMapper.boardSummary(snapshot.copy(noticeboard = null), 0))
  }

  @Test fun riepilogoCercaIlPrimoGiornoConCompitiAperti() {
    val today = java.time.LocalDate.of(2026, 12, 16)
    val dates = listOf(WearDueCounts(today.toString(), totalHomework = 1),
      WearDueCounts(today.plusDays(1).toString(), assessments = 1),
      WearDueCounts(today.plusDays(3).toString(), homework = 2))
    fun summary(counts: List<WearDueCounts>) = WearStateMapper.tasksSummary(SchoolWearSnapshot(
      todayHomework = 0, openTasksCount = counts.sumOf { it.homework }, tasks = WearTasksPayload(counts = counts)), today)
    assertEquals("2 compiti da fare\n2 per sab 19 dic", summary(dates))
    assertEquals("3 compiti da fare\n1 per domani", summary(dates + dates[1].copy(homework = 1)))
  }

  @Test fun ultimoAggiornamentoNelFusoDelPolso() {
    val zone = java.time.ZoneId.of("Pacific/Kiritimati")
    val today = java.time.LocalDate.of(2026, 12, 16)
    fun label(days: Long) = WearStateMapper.updatedLabel(SchoolWearSnapshot(updatedAtMillis =
      today.minusDays(days).atTime(18, 2).atZone(zone).toInstant().toEpochMilli()), zone, today.atTime(19, 0).atZone(zone).toInstant().toEpochMilli())
    assertEquals("Aggiornato alle 18:02", label(0))
    assertEquals("Aggiornato ieri alle 18:02", label(1))
    assertEquals("Aggiornato il 14 dic alle 18:02", label(2))
  }

  @Test fun coloriDeiVotiPerFasciaEContrastoSulNero() {
    val green = gradeColor(6.0)
    val orange = gradeColor(5.0)
    val red = gradeColor(4.99)
    val neutral = gradeColor(null)
    assertEquals(green, gradeColor(8.5))
    assertEquals(orange, gradeColor(5.5))
    assertEquals(neutral, gradeColor(Double.NaN))
    assertTrue(green.green > green.red && green.green > green.blue)
    assertTrue(orange.red > orange.green && orange.green > orange.blue)
    assertTrue(red.red > red.green && red.green <= red.blue)
    assertTrue(neutral.red == neutral.green && neutral.green == neutral.blue)
    for (color in listOf(green, orange, red, neutral)) assertTrue((color.luminance() + .05f) / .05f >= 4.5f)
  }

  @Test fun dateBreviEPeriodoDellaMedia() {
    assertEquals("14 dic · Orale", WearStateMapper.gradeSubtitle(WearGradeEntry("Arte", "8", 8.0, "2026-12-14", "Orale")))
    assertEquals("Media annua", WearStateMapper.averageLabel("Anno scolastico"))
    assertEquals("Media · 1° quadr.", WearStateMapper.averageLabel("Primo quadrimestre"))
    assertEquals("Media · 2° quadr.", WearStateMapper.averageLabel("Secondo quadrimestre"))
    assertEquals("Media", WearStateMapper.averageLabel(null))
  }
}
