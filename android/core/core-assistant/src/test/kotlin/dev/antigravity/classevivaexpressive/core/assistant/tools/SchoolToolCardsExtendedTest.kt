package dev.antigravity.classevivaexpressive.core.assistant.tools

import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.GradeDistribution
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDataAccess
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDataPage
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.StatsSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectSummary
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.usecase.PredictiveTimetableUseCase
import dev.antigravity.fluidengine.ai.bridge.BridgeProtocol
import dev.antigravity.fluidengine.ai.bridge.RemoteResult
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.ToolCard
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * W5-B · Le schede `school` v1 anche sulle domande settimanali, imminenti, statistiche e sugli elenchi
 * di circolari. Ogni scheda passa dal validatore dell'engine (`open == null`, v1) e dal filo tipizzato.
 */
class SchoolToolCardsExtendedTest {

  private val today = LocalDate.of(2026, 11, 16) // lunedi'

  private fun context(
    agenda: List<AgendaItem> = emptyList(),
    homework: List<Homework> = emptyList(),
    grades: List<Grade> = emptyList(),
    slots: List<PredictiveTimetableUseCase.TimetableSlot> = emptyList(),
  ): AssistantToolContext {
    val ctx = mockk<AssistantToolContext>(relaxed = true)
    every { ctx.today } returns today
    every { ctx.agenda.observeAgenda() } returns flowOf(agenda)
    every { ctx.agenda.observeCustomEvents() } returns flowOf(emptyList())
    every { ctx.homework.observeHomeworks() } returns flowOf(homework)
    every { ctx.grades.observeGrades() } returns flowOf(grades)
    every { ctx.grades.observeSubjects() } returns flowOf(emptyList())
    every { ctx.grades.observeSubjectGoals() } returns flowOf(emptyList())
    every { ctx.grades.observePeriods() } returns flowOf(emptyList())
    coEvery { ctx.matchPeriod(any()) } returns null
    every { ctx.lessons.observeLessons() } returns flowOf(emptyList<Lesson>())
    every { ctx.lessons.observeTimetableTemplate() } returns flowOf(TimetableTemplate())
    every { ctx.timetable.getScheduleForDate(any(), any(), any()) } returns emptyList()
    slots.takeIf { it.isNotEmpty() }?.let { every { ctx.timetable.getScheduleForDate(today, any(), any()) } returns it }
    return ctx
  }

  private fun agendaItem(id: String, date: String, title: String, category: AgendaCategory, time: String? = null, subject: String? = null) =
    AgendaItem(id = id, title = title, subtitle = "", date = date, time = time, subject = subject, category = category)

  @Test fun impegniOnAWeekShowsTheNearestDayCardAndKeepsTheHonestLegacyOutcome() = runTest {
    val ctx = context(
      agenda = listOf(
        agendaItem("a3", "2026-11-20", "Gita", AgendaCategory.EVENT),
        agendaItem("a2", "2026-11-18", "Verifica di storia", AgendaCategory.ASSESSMENT, time = "10:00", subject = "Storia"),
        agendaItem("a1", "2026-11-18", "Interrogazione", AgendaCategory.ASSESSMENT, time = "08:10", subject = "Inglese"),
        agendaItem("old", "2026-11-10", "Passato", AgendaCategory.EVENT),
      ),
    )
    val out = AllTools.registry().find("impegni")!!.run(buildJsonObject {}, ctx)
    val card = assertValidSchoolCard(out, "agenda")
    assertEquals("2026-11-18", card.fields["date"]!!.jsonPrimitive.content)
    val items = card.fields["items"]!!.jsonArray
    assertEquals(2, items.size)
    // Ordinate per ora dentro la giornata.
    assertEquals("08:10", items[0].jsonObject["time"]!!.jsonPrimitive.content)
    assertEquals("test", items[0].jsonObject["kind"]!!.jsonPrimitive.content)
    // Lo strumento legacy non dimostra copertura: l'esito resta UNCERTAIN anche con la scheda.
    assertEquals(ToolOutcome.UNCERTAIN, out.result?.outcome)
    assertEquals(LEGACY_EVIDENCE_CODE, out.result?.error?.code)
    assertTrue(out.text.contains("impegni: 3"))
    assertBridgeRoundTrip(out)

    // Nessun impegno nell'intervallo: nessuna scheda, e l'esito legacy lo aggiunge TracedTool come prima.
    val empty = AllTools.registry().find("impegni")!!.run(buildJsonObject {}, context())
    assertNull(empty.result?.card)
    assertEquals(ToolOutcome.UNCERTAIN, empty.result?.outcome)
  }

  @Test fun theGradeToolsLeaveOutTheSameGradesAsTheApp() = runTest {
    fun grade(id: String, value: Double, color: String) = Grade(
      id = id, subject = "Fisica", valueLabel = "$value", numericValue = value, date = "2026-11-1$id", type = "Orale", weight = 100.0, color = color,
    )
    val blue = grade("1", 4.0, "blue")
    val ctx = context(grades = listOf(blue, grade("3", 3.0, "red+canceled"), grade("2", 8.0, "green")))
    val average = VotiMediaTool().run(buildJsonObject { put("materia", "Fisica") }, ctx)
    assertTrue(average.text, average.text.contains("voti: 1 che fanno media su 3"))
    assertTrue(average.text, average.text.contains("insufficienze: 0"))
    val card = assertValidSchoolCard(average, "average")
    assertEquals(8.0, card.fields["average"]!!.jsonPrimitive.double, 0.0)
    assertEquals(1, card.fields["gradesCount"]!!.jsonPrimitive.int)
    val simulated = MediaSimulaTool().run(buildJsonObject { put("materia", "Fisica"); put("voto", "6") }, ctx)
    assertTrue(simulated.text, simulated.text.contains("con 1 voto da 6: media 7"))

    // Solo voti esclusi: non c'e' una media da cui partire, e «ci si arriva con un voto solo» non vuol dire niente.
    val needed = VotiServeTool().run(buildJsonObject { put("materia", "Fisica"); put("obiettivo", "7") }, context(grades = listOf(blue)))
    assertTrue(needed.text, needed.text.contains("nessun voto che fa media in Fisica"))
  }

  @Test fun upcomingTestsAndHomeworkAlsoCarryTheNearestDayCard() = runTest {
    val ctx = context(
      agenda = listOf(
        agendaItem("t2", "2026-11-25", "Verifica di fisica", AgendaCategory.ASSESSMENT),
        agendaItem("t1", "2026-11-17", "Verifica di latino", AgendaCategory.ASSESSMENT, subject = "Latino"),
        agendaItem("h", "2026-11-17", "Compito", AgendaCategory.HOMEWORK),
      ),
      homework = listOf(
        Homework(id = "hw2", subject = "Matematica", description = "Esercizi pag. 42", dueDate = "2026-11-19"),
        Homework(id = "hw1", subject = "Italiano", description = "Tema argomentativo", dueDate = "2026-11-17"),
      ),
    )
    val tests = VerificheProssimeTool().run(buildJsonObject {}, ctx)
    val testsCard = assertValidSchoolCard(tests, "agenda")
    assertEquals("2026-11-17", testsCard.fields["date"]!!.jsonPrimitive.content)
    val testItems = testsCard.fields["items"]!!.jsonArray
    assertEquals(1, testItems.size)
    assertEquals("Verifica di latino", testItems[0].jsonObject["title"]!!.jsonPrimitive.content)

    val homework = CompitiTool().run(buildJsonObject {}, ctx)
    val hwCard = assertValidSchoolCard(homework, "agenda")
    assertEquals("2026-11-17", hwCard.fields["date"]!!.jsonPrimitive.content)
    val hwItem = hwCard.fields["items"]!!.jsonArray.single().jsonObject
    assertEquals("homework", hwItem["kind"]!!.jsonPrimitive.content)
    assertEquals("Tema argomentativo", hwItem["title"]!!.jsonPrimitive.content)
    assertEquals("Italiano", hwItem["subject"]!!.jsonPrimitive.content)
    assertBridgeRoundTrip(homework)
  }

  @Test fun dayAndWeekSummariesEmitCardsWithoutRepeatingLinkedHomework() = runTest {
    val slots = listOf(
      PredictiveTimetableUseCase.TimetableSlot(
        time = LocalTime.of(9, 0), durationMinutes = 60, subject = "Storia", teacher = "Prof. Rossi", confidence = 1f, isPredicted = false,
      ),
      PredictiveTimetableUseCase.TimetableSlot(
        time = LocalTime.of(8, 0), durationMinutes = 60, subject = "Matematica", confidence = 1f, isPredicted = true,
      ),
    )
    val ctx = context(
      agenda = listOf(agendaItem("ag-1", "2026-11-16", "Esercizi pag. 10", AgendaCategory.HOMEWORK, subject = "Matematica")),
      homework = listOf(
        // Gemello della riga d'agenda: non si ripete.
        Homework(id = "hw-twin", subject = "Matematica", description = "Esercizi pag. 10", dueDate = "2026-11-16", linkedAgendaIds = listOf("ag-1")),
        Homework(id = "hw-2", subject = "Inglese", description = "Reading", dueDate = "2026-11-16"),
      ),
      slots = slots,
    )
    val day = GiornataScuolaTool().run(buildJsonObject {}, ctx)
    val dayCard = assertValidSchoolCard(day, "agenda")
    assertEquals("2026-11-16", dayCard.fields["date"]!!.jsonPrimitive.content)
    assertEquals(2, dayCard.fields["items"]!!.jsonArray.size)
    assertBridgeRoundTrip(day)

    // Un giorno senza impegni ne' compiti: la scheda e' l'orario, in ordine di ora.
    val lessonsOnly = GiornataScuolaTool().run(buildJsonObject {}, context(slots = slots))
    val timetable = assertValidSchoolCard(lessonsOnly, "timetable")
    assertEquals("08:00", timetable.fields["lessons"]!!.jsonArray[0].jsonObject["time"]!!.jsonPrimitive.content)

    // La settimana: il primo giorno con impegni o compiti (la domenica, come nel testo, non c'e').
    val weekCtx = context(
      agenda = listOf(
        agendaItem("sun", "2026-11-22", "Evento di domenica", AgendaCategory.CUSTOM),
        agendaItem("thu", "2026-11-19", "Verifica", AgendaCategory.ASSESSMENT),
      ),
      homework = listOf(Homework(id = "w", subject = "Storia", description = "Capitolo 3", dueDate = "2026-11-18")),
    )
    val week = SettimanaScuolaTool().run(buildJsonObject {}, weekCtx)
    val weekCard = assertValidSchoolCard(week, "agenda")
    assertEquals("2026-11-18", weekCard.fields["date"]!!.jsonPrimitive.content)
    assertNull(SettimanaScuolaTool().run(buildJsonObject {}, context()).result?.card)
  }

  @Test fun archiveDoesNotPredictTodayOrMoveItsSignedLessons() = runTest {
    val ctx = context()
    val old = TimetableTemplate(
      sourceSchoolYear = SchoolYearRef(2025, 2026),
      slots = listOf(TemplateSlot(dayOfWeek = 1, time = "08:00", subject = "Storia", durationMinutes = 60)),
    )
    every { ctx.lessons.observeTimetableTemplate() } returns flowOf(old)
    every { ctx.timetable } returns PredictiveTimetableUseCase()
    assertTrue(ctx.scheduleOn(today).slots.isEmpty())
    val real = Lesson("l", "Recupero", date = today.toString(), time = "09:00", durationMinutes = 60, isSigned = true)
    every { ctx.lessons.observeLessons() } returns flowOf(listOf(real))
    assertEquals(listOf("Recupero"), ctx.scheduleOn(today).slots.map { it.subject })
  }

  @Test fun closedDaysHaveNoPredictedLessons() = runTest {
    fun slot(subject: String, hour: Int, predicted: Boolean) = PredictiveTimetableUseCase.TimetableSlot(
      time = LocalTime.of(hour, 0), durationMinutes = 60, subject = subject, confidence = 1f, isPredicted = predicted,
    )
    val ctx = context()
    every { ctx.timetable.getScheduleForDate(any(), any(), any()) } returns listOf(slot("Storia", 8, true), slot("Recupero", 9, false))
    suspend fun on(tool: AiTool<AssistantToolContext>, day: String) = tool.run(buildJsonObject { put("data", day); put("da", day) }, ctx).text

    for (tool in listOf(OrarioGiornoTool(), GiornataScuolaTool())) {
      val christmas = on(tool, "2026-12-25")
      assertTrue(christmas, "Storia" !in christmas && "Recupero" in christmas)
      val eve = on(tool, "2026-12-24")
      assertTrue(eve, "prevista, da confermare" in eve)
      val ordinary = on(tool, "2026-12-10")
      assertTrue(ordinary, "prevista" in ordinary && "da confermare" !in ordinary)
    }
    val week = on(SettimanaScuolaTool(), "2026-12-24")
    assertTrue(week, "2: Storia, Recupero (da confermare" in week && "1: Recupero" in week)

    every { ctx.timetable.getScheduleForDate(any(), any(), any()) } returns listOf(slot("Storia", 8, true))
    assertTrue("scuola chiusa" in on(OrarioGiornoTool(), "2027-07-05"))
  }

  @Test fun statisticsAndAveragesEmitAverageCards() = runTest {
    val ctx = context(
      grades = listOf(
        Grade(id = "g1", subject = "Matematica", valueLabel = "8", numericValue = 8.0, date = "2026-11-02", type = "Scritto", period = "1° Quadrimestre"),
        Grade(id = "g2", subject = "Matematica", valueLabel = "6", numericValue = 6.0, date = "2026-11-09", type = "Orale", period = "1° Quadrimestre"),
        Grade(id = "g3", subject = "Storia", valueLabel = "9", numericValue = 9.0, date = "2026-11-10", type = "Orale", period = "1° Quadrimestre"),
      ),
    )
    every { ctx.stats.observeStats() } returns flowOf(
      StatsSnapshot(
        overallAverage = 7.6,
        // Il terzo voto di matematica non fa media. La scheda conta i tre voti utili.
        gradeDistribution = GradeDistribution(sufficient = 1, veryGood = 1, excellent = 1),
        subjectSummaries = listOf(SubjectSummary("Matematica", 7.0, count = 3), SubjectSummary("Storia", 9.0, count = 1)),
      ),
    )
    val stats = StatisticheTool().run(buildJsonObject {}, ctx)
    val statsCard = assertValidSchoolCard(stats, "average")
    assertEquals("Media generale", statsCard.fields["subject"]!!.jsonPrimitive.content)
    assertEquals(7.6, statsCard.fields["average"]!!.jsonPrimitive.double, 0.001)
    assertEquals(3, statsCard.fields["gradesCount"]!!.jsonPrimitive.int)
    assertBridgeRoundTrip(stats)

    every { ctx.stats.observeStats() } returns flowOf(StatsSnapshot())
    assertNull(StatisticheTool().run(buildJsonObject {}, ctx).result?.card)

    val subject = VotiMediaTool().run(buildJsonObject { put("materia", "Matematica") }, ctx)
    val subjectCard = assertValidSchoolCard(subject, "average")
    assertEquals("Matematica", subjectCard.fields["subject"]!!.jsonPrimitive.content)
    assertEquals(7.0, subjectCard.fields["average"]!!.jsonPrimitive.double, 0.001)
    assertEquals(2, subjectCard.fields["gradesCount"]!!.jsonPrimitive.int)
    // Periodo non richiesto: mai inventato.
    assertNull(subjectCard.fields["period"])

    val overall = VotiMediaTool().run(buildJsonObject {}, ctx)
    val overallCard = assertValidSchoolCard(overall, "average")
    assertEquals("Media generale", overallCard.fields["subject"]!!.jsonPrimitive.content)
    // La media delle due materie (7 e 9), non quella dei tre voti (7,67).
    assertEquals(8.0, overallCard.fields["average"]!!.jsonPrimitive.double, 0.001)
  }

  @Test fun communicationsPageWithManyRowsShowsThePriorityNotice() = runTest {
    val ctx = mockk<AssistantToolContext>(relaxed = true)
    val access = mockk<SchoolDataAccess>()
    every { ctx.schoolData } returns access
    every { ctx.schoolYear.observeSelectedSchoolYear() } returns flowOf(SchoolYearRef(2026, 2027))
    coEvery { access.read(any()) } returns SchoolDataPage(
      records = listOf(
        buildJsonObject { put("id", "c1"); put("title", "Orario ricevimento"); put("date", "2026-11-15"); put("read", true) },
        buildJsonObject { put("id", "c2"); put("title", "Sciopero"); put("date", "2026-11-14"); put("read", false) },
        buildJsonObject {
          put("id", "c3"); put("title", "Uscita didattica: autorizzazione"); put("date", "2026-11-10"); put("read", false)
          put("needsAck", true); put("sender", "Dirigenza")
          put("attachments", JsonArray(listOf(buildJsonObject { put("id", "a1") })))
        },
      ),
      total = 3, nextCursor = null, aggregate = buildJsonObject { put("count", 3) },
      account = "acc", student = "s1", year = "2026-2027", section = "communications",
      syncedAt = 1L, observedAt = 2L, stale = false, refreshed = false, complete = true, authValid = true,
      from = "2026-09-01", to = "2027-08-31",
    )
    val out = RegistroDatiTool().run(buildJsonObject { put("sezione", "communications"); put("anno", "2026-2027") }, ctx)
    val card = assertValidSchoolCard(out, "notice")
    // Non letta con un'azione richiesta batte la piu' recente gia' letta.
    assertEquals("Uscita didattica: autorizzazione", card.fields["title"]!!.jsonPrimitive.content)
    assertEquals("Dirigenza", card.fields["sender"]!!.jsonPrimitive.content)
    assertEquals(true, card.fields["hasAttachment"]!!.jsonPrimitive.content.toBoolean())
    assertBridgeRoundTrip(out)
  }

  @Test fun communicationSearchCarriesThePriorityNoticeEvenWithManyResults() = runTest {
    val rows = listOf(
      Communication(id = "c1", pubId = "p1", evtCode = "CF", title = "Gita a Firenze", contentPreview = "", sender = "Scuola", date = "2026-11-15", read = true),
      Communication(id = "c2", pubId = "p2", evtCode = "CF", title = "Gita: costi", contentPreview = "", sender = "Scuola", date = "2026-11-12", read = false),
      Communication(id = "c3", pubId = "p3", evtCode = "CF", title = "Gita: adesione", contentPreview = "", sender = "Scuola", date = "2026-11-01", read = true),
    )
    val ctx = mockk<AssistantToolContext>(relaxed = true)
    every { ctx.today } returns today
    every { ctx.communications.observeCommunications() } returns flowOf(rows)
    val out = AllTools.registry().find("comunicazioni_cerca")!!.run(buildJsonObject { put("testo", "gita") }, ctx)
    val card = assertValidSchoolCard(out, "notice")
    assertEquals("Gita: costi", card.fields["title"]!!.jsonPrimitive.content)
    assertEquals(ToolOutcome.UNCERTAIN, out.result?.outcome)
    assertBridgeRoundTrip(out)

    // Direttamente: a parita' di priorita' vince la piu' recente; elenco vuoto -> nessuna scheda.
    val allRead = rows.map { it.copy(read = true) }
    assertEquals("Gita a Firenze", SchoolToolCards.priorityNotice(allRead)!!.fields["title"]!!.jsonPrimitive.content)
    assertNull(SchoolToolCards.priorityNotice(emptyList()))
    // Una comunicazione senza data valida viene saltata, non rompe la scheda.
    val broken = rows[1].copy(date = "non-una-data")
    assertEquals("Gita a Firenze", SchoolToolCards.priorityNotice(listOf(broken, rows[0]))!!.fields["title"]!!.jsonPrimitive.content)
  }

  @Test fun nextAgendaDayIgnoresPastItemsAndCapsToTwelve() {
    val many = (1..15).map { agendaItem("x$it", "2026-11-17", "Impegno $it", AgendaCategory.EVENT) } +
      agendaItem("past", "2026-11-01", "Passato", AgendaCategory.EVENT)
    val card = requireNotNull(SchoolToolCards.nextAgendaDay(many, today))
    assertTrue(card.validate())
    assertNull(card.open)
    assertEquals(12, card.fields["items"]!!.jsonArray.size)
    assertNull(SchoolToolCards.nextAgendaDay(listOf(agendaItem("p", "2026-11-01", "Passato", AgendaCategory.EVENT)), today))
  }

  private fun assertValidSchoolCard(output: ToolOutput, view: String): ToolCard {
    val card = requireNotNull(output.result?.card) { "manca la scheda $view in: ${output.text}" }
    assertEquals("school", card.domain)
    assertEquals(view, card.view)
    assertEquals(1, card.version)
    // Contratto R35 di engine-ai/ToolCard: in v1 `open` e' ammesso solo per bus/departures.
    assertNull(card.open)
    assertTrue(card.validate())
    return card
  }

  private fun assertBridgeRoundTrip(output: ToolOutput) {
    val negotiated = buildJsonObject {
      put("protocol", 2)
      put("capabilities", JsonArray(listOf(JsonPrimitive("typed_results"))))
    }
    val bare = BridgeProtocol.resultResponse(output.text, false, emptyList())
    val wire = BridgeProtocol.withResult(bare, output, negotiated)
    val decoded = BridgeProtocol.resultOf(BridgeProtocol.parse(wire.toString())) as RemoteResult.Done
    assertEquals(output.result, decoded.result)
  }
}
