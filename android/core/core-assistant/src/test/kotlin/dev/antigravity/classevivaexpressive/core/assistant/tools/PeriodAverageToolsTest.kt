package dev.antigravity.classevivaexpressive.core.assistant.tools

import dev.antigravity.classevivaexpressive.core.assistant.actions.ActionOutcome
import dev.antigravity.classevivaexpressive.core.assistant.actions.ActionResult
import dev.antigravity.classevivaexpressive.core.assistant.actions.AssistantAction
import dev.antigravity.classevivaexpressive.core.assistant.actions.AssistantActionSink
import dev.antigravity.classevivaexpressive.core.assistant.math.GradeMath
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDataAccess
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDataPage
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDataPaging
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDataQuery
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectGoal
import dev.antigravity.classevivaexpressive.core.domain.model.filterGradesByPeriod
import dev.antigravity.classevivaexpressive.core.domain.model.overallGradeAverage
import dev.antigravity.fluidengine.ai.tools.AiTool
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Per un periodo l'assistente conta gli stessi voti della pagina Voti: prima il codice, poi il nome, poi la data. */
class PeriodAverageToolsTest {
  private val first = Period("Q1", 1, "", "1° QUADRIMESTRE", false, "2026-09-14", "2027-01-29")
  private val second = Period("Q2", 3, "", "2° QUADRIMESTRE", true, "2027-02-08", "2027-06-08")

  private val grades = listOf(
    grade("8", 8.0, "2026-11-10", period = "1° QUADRIMESTRE"),
    // Pubblicato quando il secondo era gia' cominciato: per il registro e per Voti resta del primo.
    grade("4", 4.0, "2027-02-10", period = "1° Quadrimestre"),
    grade("9", 9.0, "2027-01-10", code = "Q2"),
    grade("6", 6.0, "2027-02-20"),
    // Un codice che il registro non elenca non dice niente: decide la data.
    grade("7", 7.0, "2026-12-01", code = "vecchio"),
    grade("s", 10.0, "2027-02-11", period = "1° QUADRIMESTRE").copy(subject = "Storia"),
  )

  private fun grade(id: String, value: Double, date: String, period: String? = null, code: String? = null) = Grade(
    id = id, subject = "Matematica", valueLabel = GradeMath.format(value), numericValue = value, date = date, type = "Orale",
    period = period, periodCode = code,
  )

  private val performed = mutableListOf<AssistantAction>()
  private val sink = object : AssistantActionSink {
    override suspend fun perform(action: AssistantAction) = ActionResult(ActionOutcome.DONE).also { performed += action }
  }

  private fun goal(target: Double, code: String?) = SubjectGoal(studentId = "me", subject = "Matematica", periodCode = code, targetAverage = target)

  private fun context(today: String = "2027-03-01", goals: List<SubjectGoal> = emptyList(), periods: List<Period> = listOf(second, first)): AssistantToolContext {
    val repository = mockk<GradesRepository>(relaxed = true)
    every { repository.observeGrades() } returns flowOf(grades)
    every { repository.observeSubjects() } returns flowOf(emptyList())
    every { repository.observePeriods() } returns flowOf(periods)
    every { repository.observeSubjectGoals() } returns flowOf(goals)
    return AssistantToolContext(
      grades = repository, today = LocalDate.parse(today), zone = ZoneId.of("Europe/Rome"), actionsEnabled = true,
      agenda = mockk(), homework = mockk(), lessons = mockk(), communications = mockk(), absences = mockk(), stats = mockk(),
      studentScore = mockk(), materials = mockk(), documents = mockk(), dashboard = mockk(), settings = mockk(), timetable = mockk(),
      schoolYear = mockk { every { observeSelectedSchoolYear() } returns flowOf(SchoolYearRef(2026, 2027)) },
      schoolData = SavedGrades(grades), capabilities = mockk(), attachments = mockk(), actions = sink, deepCapabilities = mockk(),
    )
  }

  private suspend fun AiTool<AssistantToolContext>.say(ctx: AssistantToolContext, vararg args: Pair<String, String>) =
    run(JsonObject(args.associate { (key, value) -> key to JsonPrimitive(value) }), ctx)

  /** Le righe salvate, filtrate dal codice vero. */
  private class SavedGrades(grades: List<Grade>) : SchoolDataAccess {
    private val rows = grades.map { Json { encodeDefaults = true }.encodeToJsonElement(it) as JsonObject }
    override suspend fun read(query: SchoolDataQuery): SchoolDataPage {
      val (page, total, next) = SchoolDataPaging.page(query, rows, "v1")
      return SchoolDataPage(
        page, total, next, SchoolDataPaging.aggregates(SchoolDataPaging.matching(query, rows)), "account", "me", query.year.id,
        query.section, 1L, 2L, false, false, true, true, null, null,
      )
    }
  }

  private fun assertSays(text: String, vararg parts: String) = parts.forEach { assertTrue("manca «$it» in:\n$text", text.contains(it)) }

  @Test fun theAverageOfAPeriodIsTheOneOfTheGradesPage() = runTest {
    val ctx = context()
    for ((asked, code) in listOf("primo" to "Q1", "secondo" to "Q2")) {
      val shown = overallGradeAverage(filterGradesByPeriod(grades, listOf(first, second), code))!!
      val out = VotiMediaTool().say(ctx, "periodo" to asked)
      assertSays(out.text, "media generale (come nell'app: la media delle materie): ${GradeMath.format(shown)}\n")
      val card = out.result!!.card!!.fields
      assertEquals(shown, card["average"]!!.jsonPrimitive.double, 1e-9)
      assertEquals(if (code == "Q1") "1° QUADRIMESTRE" else "2° QUADRIMESTRE", card["period"]!!.jsonPrimitive.content)
    }
    // 8, 4 e 7 nel primo; 9 e 6 nel secondo.
    assertSays(VotiMediaTool().say(ctx, "materia" to "Matematica", "periodo" to "primo").text, "media (come nell'app): 6.33\n", "voti: 3 ")
    assertSays(VotiMediaTool().say(ctx, "materia" to "Matematica", "periodo" to "secondo").text, "media (come nell'app): 7.5\n", "voti: 2 ")
    assertSays(VotiElencoTool().say(ctx, "periodo" to "secondo").text, "voti trovati: 2\n")
    assertSays(VotiServeTool().say(ctx, "materia" to "Matematica", "periodo" to "secondo", "obiettivo" to "8").text, "periodo: 2° QUADRIMESTRE\n", "media attuale (come nell'app): 7.5\n", "(peso 1): 9\n")
    assertSays(MediaSimulaTool().say(ctx, "materia" to "Matematica", "periodo" to "secondo", "voto" to "9").text, "periodo: 2° QUADRIMESTRE\n", "media di adesso (come nell'app): 7.5\n", "media 8\n")
    assertSays(VotiAndamentoTool().say(ctx, "periodo" to "secondo", "minimo" to "2").text, "Matematica: 9 → 6")
  }

  @Test fun theSavedDataSplitThePeriodsInTheSameWay() = runTest {
    // Con un anno o una pagina voti_media passa dai dati salvati: «primo» non trovava niente.
    val media = AllTools.registry().find("voti_media")!!
    val expected = overallGradeAverage(filterGradesByPeriod(grades, listOf(first, second), "Q1"))!!
    for (asked in listOf("primo", "Q1", "1° quadrimestre")) {
      val fields = media.say(context(), "anno" to "2026-2027", "periodo" to asked).result!!.card!!.fields
      assertEquals(expected, fields["average"]!!.jsonPrimitive.double, 1e-9)
      assertEquals("1° QUADRIMESTRE", fields["period"]!!.jsonPrimitive.content)
      assertEquals("4", fields["gradesCount"]!!.jsonPrimitive.content)
    }
    // I periodi di un altro anno l'app non li ha: resta il nome scritto sui voti, senza inventare.
    assertSays(media.say(context(), "anno" to "2025-2026", "periodo" to "1° QUADRIMESTRE").text, "grades: 2 di 2")
  }

  @Test fun aGoalIsMeasuredOnTheGradesOfItsPeriod() = runTest {
    val goals = listOf(goal(6.0, "Q1"), goal(8.0, "Q2"), goal(6.5, null))
    assertSays(
      ObiettiviTool().say(context(goals = goals)).text,
      "Matematica (1° QUADRIMESTRE): obiettivo 6, media 6.33, raggiunto", "Matematica (2° QUADRIMESTRE): obiettivo 8, media 7.5, mancano 0.5",
      "Matematica: obiettivo 6.5, media 6.8, raggiunto",
    )
    // Un periodo che il registro non elenca non diventa tutto l'anno.
    assertSays(ObiettiviTool().say(context(goals = listOf(goal(8.0, "Q9")))).text, "obiettivo 8, media —")
  }

  @Test fun betweenTwoPeriodsTheCurrentOneIsTheLastStarted() = runTest {
    // Dal 30 gennaio al 7 febbraio: Voti resta aperta sul primo.
    val between = context(today = "2027-02-01")
    assertEquals(first, between.currentPeriod())
    // La risposta dice quale: «corrente» in quei giorni potrebbe sembrare quello che deve cominciare.
    val media = VotiMediaTool().say(between, "materia" to "Matematica", "periodo" to "corrente").text
    assertSays(media, "periodo: 1° QUADRIMESTRE\n", "media (come nell'app): 6.33\n")
    assertEquals(second, context(today = "2027-02-08").currentPeriod())
    assertEquals(second, context(today = "2027-07-01").currentPeriod())
    assertEquals(null, context(periods = emptyList()).currentPeriod())
  }

  @Test fun thePeriodIsTheAskedOneHoweverItIsSaid() = runTest {
    // Il registro puo' scrivere il numero a parole.
    val ctx = context(periods = listOf(
      second.copy(label = "SECONDO QUADRIMESTRE", description = second.label), first.copy(label = "PRIMO QUADRIMESTRE", description = first.label),
    ))
    for (asked in listOf("primo", "1", "1° quadrimestre", "I quadrimestre", "quadrimestre 1", "Q1")) assertEquals(asked, "Q1", ctx.matchPeriod(asked)?.code)
    for (asked in listOf("secondo", "2", "2° quadrimestre", "II quadrimestre", "quadrimestre 2", "Q2")) assertEquals(asked, "Q2", ctx.matchPeriod(asked)?.code)
    // Uno che non c'e' non diventa il primo.
    for (asked in listOf("terzo", "3° quadrimestre", "4° quadrimestre")) assertEquals(asked, null, ctx.matchPeriod(asked))
    assertSays(VotiMediaTool().say(ctx, "materia" to "Matematica", "periodo" to "2° quadrimestre").text, "periodo: SECONDO QUADRIMESTRE\n", "media (come nell'app): 7.5\n")
  }

  @Test fun theGoalNextToAnAverageIsTheOneOfItsPeriod() = runTest {
    suspend fun say(goals: List<SubjectGoal>, period: String?) =
      VotiMediaTool().say(context(goals = goals), *listOfNotNull("materia" to "Matematica", period?.let { "periodo" to it }).toTypedArray()).text
    suspend fun sayAll(goals: List<SubjectGoal>) = VotiMediaTool().say(context(goals = goals)).text

    val every = listOf(goal(9.0, "Q1"), goal(7.0, "Q2"), goal(8.0, null))
    assertSays(say(every, null), "obiettivo salvato: 8\n")
    assertSays(say(every, "primo"), "obiettivo salvato: 9\n")
    assertSays(say(every, "secondo"), "obiettivo salvato: 7\n")

    // Senza quello dell'anno vale quello del periodo in corso, detto col suo nome; e il contrario.
    val periods = listOf(goal(9.0, "Q1"), goal(7.0, "Q2"))
    assertSays(say(periods, null), "obiettivo salvato: 7 (2° QUADRIMESTRE)\n")
    assertSays(sayAll(periods), "· obiettivo 7 (2° QUADRIMESTRE)\n")
    assertSays(say(listOf(goal(8.0, null)), "primo"), "obiettivo salvato: 8 (tutto l'anno)\n")

    // Quello di un periodo finito non riguarda ne' l'anno ne' il secondo periodo.
    val old = listOf(goal(9.0, "Q1"))
    listOf(say(old, null), say(old, "secondo"), sayAll(old)).forEach { assertFalse(it, it.contains("obiettivo")) }
  }

  @Test fun onlyTheGoalOfTheAskedPeriodIsRemovedAndTheQuestionNamesIt() = runTest {
    val ctx = context(goals = listOf(goal(9.0, "Q1"), goal(7.0, "Q2"), goal(8.0, null)))
    for ((asked, detail, code) in listOf(
      Triple("primo", "Matematica, 1° QUADRIMESTRE: media 9", "Q1"),
      Triple(null, "Matematica, 2° QUADRIMESTRE: media 7", "Q2"),
      Triple("tutto l'anno", "Matematica: media 8", null),
    )) {
      val args = JsonObject(listOfNotNull("materia" to "matematica", asked?.let { "periodo" to it }).associate { it.first to JsonPrimitive(it.second) })
      assertEquals(detail, ObiettivoRimuoviTool().describe(args, ctx)!!.detail)
      ObiettivoRimuoviTool().run(args, ctx)
      val removed = performed.last() as AssistantAction.RemoveGoal
      assertEquals(code, removed.periodCode)
      assertEquals(listOf(first, second).firstOrNull { it.code == code }?.label, removed.periodLabel)
    }
    val old = context(goals = listOf(goal(9.0, "Q1"), goal(5.0, "Q9")))
    assertSays(ObiettivoRimuoviTool().say(old, "materia" to "Matematica", "periodo" to "secondo").text, "nel periodo «secondo»")
    assertEquals(3, performed.size)
    // Uno di un periodo che il registro non elenca piu' si toglie col codice che `obiettivi` mostra.
    ObiettivoRimuoviTool().say(old, "materia" to "Matematica", "periodo" to "Q9")
    assertEquals(AssistantAction.RemoveGoal("Matematica", "Q9", "Q9"), performed.last())
    // Senza periodo e senza quello in corso: quello dell'anno, poi quello che c'e', sempre col suo nome.
    for ((goals, detail) in listOf(
      listOf(goal(9.0, "Q1"), goal(8.0, null)) to "Matematica: media 8",
      listOf(goal(9.0, "Q1")) to "Matematica, 1° QUADRIMESTRE: media 9",
    )) assertEquals(detail, ObiettivoRimuoviTool().describe(JsonObject(mapOf("materia" to JsonPrimitive("Matematica"))), context(goals = goals))!!.detail)
  }

  /** Il registro puo' chiamare tutti i periodi «Quadrimestre»: con due obiettivi uguali nel nome si toglierebbe quello sbagliato. */
  @Test fun periodsWithTheSameNameAreToldApart() = runTest {
    val periods = listOf(second.copy(label = "Quadrimestre"), first.copy(label = "Quadrimestre"))
    val ctx = context(goals = listOf(goal(6.0, "Q1"), goal(9.0, "Q2")), periods = periods)
    val list = ObiettiviTool().say(ctx).text
    assertSays(list, "Matematica (1° Quadrimestre): obiettivo 6", "Matematica (2° Quadrimestre): obiettivo 9")
    for ((name, target) in listOf("1° Quadrimestre" to "6", "2° Quadrimestre" to "9")) {
      val args = JsonObject(mapOf("materia" to JsonPrimitive("Matematica"), "periodo" to JsonPrimitive(name)))
      assertEquals("Matematica, $name: media $target", ObiettivoRimuoviTool().describe(args, ctx)!!.detail)
    }
    assertSays(VotiMediaTool().say(ctx, "periodo" to "secondo").text, "2° Quadrimestre")
    // I voti restano divisi col nome che il registro scrive su ognuno: il numero e' solo per chi legge.
    val named = context(goals = listOf(goal(6.0, "Q1")), periods = listOf(second, first))
    assertSays(ObiettiviTool().say(named).text, "Matematica (1° QUADRIMESTRE): obiettivo 6")
  }

  @Test fun aGoalForAPeriodIsNeverSavedForTheWholeYear() = runTest {
    suspend fun save(period: String): Pair<String, String> {
      val args = mapOf("materia" to "Matematica", "obiettivo" to "8", "periodo" to period)
      val question = ObiettivoSalvaTool().describe(JsonObject(args.mapValues { JsonPrimitive(it.value) }), context())!!.detail!!
      return question to ObiettivoSalvaTool().say(context(), *args.toList().toTypedArray()).text
    }
    assertEquals("Matematica, 1° QUADRIMESTRE: media 8", save("primo").first)
    save("quarto").let { (question, answer) ->
      assertEquals("Matematica, quarto: media 8", question)
      assertSays(answer, "periodo \"quarto\" non trovato")
    }
    // «tutto l'anno» detto a parole non e' un periodo che manca.
    assertEquals("Matematica: media 8", save("tutto l'anno").first)
    assertEquals(
      listOf<AssistantAction>(AssistantAction.SaveGoal("Matematica", "Q1", first.label, 8.0), AssistantAction.SaveGoal("Matematica", null, null, 8.0)),
      performed,
    )
  }
}
