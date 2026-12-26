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
import dev.antigravity.classevivaexpressive.core.domain.model.Subject
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectGoal
import dev.antigravity.classevivaexpressive.core.domain.model.filterGradesByPeriod
import dev.antigravity.classevivaexpressive.core.domain.model.overallGradeAverage
import dev.antigravity.fluidengine.ai.tools.AiTool
import io.mockk.coEvery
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

  private fun context(today: String = "2027-03-01", goals: List<SubjectGoal> = emptyList(), periods: List<Period> = listOf(second, first), actions: AssistantActionSink = mockk()): AssistantToolContext {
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
      schoolData = SavedGrades(grades), capabilities = mockk(), attachments = mockk(), actions = actions, deepCapabilities = mockk(),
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
    fun goal(target: Double, code: String?) = SubjectGoal(studentId = "me", subject = "MATEMATICA", periodCode = code, targetAverage = target)
    val goals = listOf(goal(6.0, "Q1"), goal(8.0, "Q2"), goal(6.5, null))
    assertSays(
      ObiettiviTool().say(context(goals = goals)).text,
      "obiettivo 6, media 6.33, raggiunto", "obiettivo 8, media 7.5, mancano 0.5", "obiettivo 6.5, media 6.8, raggiunto",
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

  @Test fun theYearDoesNotUseTheFirstPeriodGoal() = runTest {
    val old = SubjectGoal(studentId = "me", subject = "Matematica", periodCode = "Q1", targetAverage = 9.0)
    val answer = VotiMediaTool().say(context(goals = listOf(old)), "materia" to "Matematica")
    assertTrue(answer.text, !answer.text.contains("obiettivo salvato"))
  }

  /** Con piu' obiettivi per la materia si toglie quello detto, o si chiede quale: mai il primo trovato. */
  @Test fun theGoalThatIsRemovedIsTheOneThatWasAsked() = runTest {
    fun goal(code: String?, target: Double) = SubjectGoal(studentId = "me", subject = "Matematica", periodCode = code, targetAverage = target)
    val removed = mutableListOf<AssistantAction>()
    val sink = mockk<AssistantActionSink> { coEvery { perform(capture(removed)) } returns ActionResult(ActionOutcome.DONE) }
    suspend fun remove(goals: List<SubjectGoal>, vararg args: Pair<String, String>) =
      ObiettivoRimuoviTool().say(context(goals = goals, actions = sink), "materia" to "Matematica", *args)

    val both = listOf(goal(null, 8.0), goal("Q2", 7.0))
    assertSays(remove(both).text, "anno (tutto l'anno): 8", "Q2 (2° QUADRIMESTRE): 7", "Indica il codice")
    // Fra la conferma e l'esecuzione «corrente» e «ultimo» possono diventare un altro periodo: vale solo il codice.
    for (vague in listOf("Q1", "corrente", "ultimo", "secondo")) assertSays(remove(both, "periodo" to vague).text, "Indica il codice")
    assertEquals(emptyList<AssistantAction>(), removed)

    // Due codici che differiscono solo per le maiuscole: vale quello scritto uguale, e nel dubbio nessuno.
    val twins = listOf(goal("Q2", 7.0), goal("q2", 8.0))
    remove(twins, "periodo" to "q2")
    assertEquals("q2", (removed.single() as AssistantAction.RemoveGoal).periodCode)
    assertSays(remove(listOf(goal("Q-A", 7.0), goal("q-A", 8.0)), "periodo" to "Q-a").text, "Indica il codice")
    assertSays(remove(listOf(goal(null, 7.0), goal("Anno", 8.0)), "periodo" to "ANNO").text, "Indica il codice")
    assertSays(remove(listOf(goal(null, 7.0), goal("anno", 8.0)), "periodo" to "anno").text, "Indica il codice")
    assertEquals(1, removed.size)
    removed.clear()

    remove(both, "periodo" to "q2")
    remove(both, "periodo" to "tutto l'anno")
    remove(listOf(goal("Q1", 6.0)))
    assertEquals(listOf("Q2", null, "Q1"), removed.map { (it as AssistantAction.RemoveGoal).periodCode })
  }

  @Test fun ambiguousGoalSubjectsRequireAChoiceAndFullNamesWin() = runTest {
    val actions = mutableListOf<AssistantAction>()
    val sink = mockk<AssistantActionSink> { coEvery { perform(capture(actions)) } returns ActionResult(ActionOutcome.DONE) }
    val names = listOf("Materie letterarie", "Matematica applicata", "Matematica")
    val ctx = context(goals = names.map { SubjectGoal("me", it, null, 8.0) }, actions = sink)
    val repo = ctx.grades
    every { repo.observeSubjects() } returns flowOf(names.mapIndexed { i, name -> Subject(i.toString(), name, i) })
    val registry = AllTools.registry()
    for (name in listOf("obiettivo_rimuovi", "obiettivo_salva")) {
      val tool = registry.find(name)!!
      fun args(subject: String) = JsonObject(buildMap {
        put("materia", JsonPrimitive(subject))
        if (name == "obiettivo_salva") put("obiettivo", JsonPrimitive("7"))
      })
      assertEquals(null, tool.describe(args("mat"), ctx))
      assertSays(tool.run(args("mat"), ctx).text, "Quale materia")
      assertTrue(actions.isEmpty())
      val partial = context(goals = listOf(SubjectGoal("me", "Materie letterarie", null, 8.0)), actions = sink)
      assertSays(tool.run(args("mat"), partial).text, "Quale materia")
      assertTrue(actions.isEmpty())
      assertSays(tool.describe(args("Matematica"), ctx)!!.detail.orEmpty(), "Matematica,")
      tool.run(args("Matematica"), ctx)
      val expected = if (name == "obiettivo_salva") AssistantAction.SaveGoal("Matematica", null, null, 7.0)
        else AssistantAction.RemoveGoal("Matematica", null, null)
      assertEquals(expected, actions.single())
      actions.clear()
    }
  }

  /** Il registro puo' scrivere la stessa materia in due modi fra elenco e voti: non e' un dubbio, e nemmeno «mate» lo e'. */
  @Test fun theSameSubjectWrittenTwiceIsNotAmbiguous() = runTest {
    val actions = mutableListOf<AssistantAction>()
    val sink = mockk<AssistantActionSink> { coEvery { perform(capture(actions)) } returns ActionResult(ActionOutcome.DONE) }
    val ctx = context(goals = listOf(SubjectGoal("me", "Matematica", null, 8.0)), actions = sink)
    val repo = ctx.grades
    every { repo.observeSubjects() } returns flowOf(listOf("MATEMATICA", "MATERIE LETTERARIE").mapIndexed { i, name -> Subject(i.toString(), name, i) })
    for (asked in listOf("matematica", "mate")) {
      AllTools.registry().find("obiettivo_rimuovi")!!.run(JsonObject(mapOf("materia" to JsonPrimitive(asked))), ctx)
      assertEquals(AssistantAction.RemoveGoal("Matematica", null, null), actions.single())
      actions.clear()
    }
  }

  @Test fun savingNamesTheResolvedPeriodAndOnlyTheGoalItReplaces() = runTest {
    val tool = AllTools.registry().find("obiettivo_salva")!!
    val ctx = context(goals = listOf(
      SubjectGoal("me", "Matematica", "", 5.0),
      SubjectGoal("me", "Matematica", "Q1", 6.5),
      SubjectGoal("me", "Matematica", null, 8.0),
      SubjectGoal("me", "Storia", "Q2", 9.0),
    ))
    suspend fun detail(period: String? = null): String? {
      val args = mutableMapOf("materia" to JsonPrimitive("mate"), "obiettivo" to JsonPrimitive("7"))
      if (period != null) args["periodo"] = JsonPrimitive(period)
      return tool.describe(JsonObject(args), ctx)?.detail
    }
    assertEquals("Matematica, tutto l'anno · media 7. Sostituisce l'obiettivo di media 8.", detail())
    assertEquals(detail(), detail("annuale"))
    assertEquals("Matematica, 1° QUADRIMESTRE · media 7. Sostituisce l'obiettivo di media 6.5.", detail("primo"))
    assertEquals("Matematica, 2° QUADRIMESTRE · media 7.", detail("corrente"))
    assertEquals(null, detail("quadrimestre"))
  }

  @Test fun anAmbiguousOrUnusablePeriodDoesNotSelectTheFirstOrTheYear() = runTest {
    val ctx = context()
    assertEquals(null, ctx.matchPeriod("quadrimestre"))
    val out = ObiettivoSalvaTool().say(ctx, "materia" to "Matematica", "obiettivo" to "7", "periodo" to "quadrimestre")
    assertSays(out.text, "Periodo assente o ambiguo")
    assertEquals(null, context(periods = listOf(first.copy(code = ""), second)).matchPeriod("primo"))
    assertEquals(null, context(periods = listOf(first, second.copy(code = first.code))).matchPeriod("secondo"))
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
}
