package dev.antigravity.classevivaexpressive.core.assistant.tools

import dev.antigravity.classevivaexpressive.core.assistant.math.GradeMath
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDataAccess
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDataPage
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDataPaging
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectGoal
import dev.antigravity.classevivaexpressive.core.domain.model.overallGradeAverage
import dev.antigravity.classevivaexpressive.core.domain.model.subjectGradeAverage
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** La media che dice l'assistente e' quella di Home e Voti, anche con numeri di voti e pesi diversi fra le materie. */
class AppAverageToolsTest {

  // Matematica 6,4 (semplice 6), Storia 9, Inglese 6,33 (semplice 6): generale 7,24, semplice 6,5.
  private val grades = listOf(
    grade("m1", "Matematica", 8.0, 100.0), grade("m2", "Matematica", 6.0, 100.0), grade("m3", "Matematica", 4.0, 50.0),
    grade("s1", "Storia", 9.0, null),
    grade("i1", "Inglese", 7.0, 1.0), grade("i2", "Inglese", 5.0, 0.5),
  )
  private val maths = grades.filter { it.subject == "Matematica" }

  private fun grade(id: String, subject: String, value: Double, weight: Double?) = Grade(
    id = id, subject = subject, valueLabel = GradeMath.format(value), numericValue = value,
    date = "2026-11-${10 + id.last().digitToInt()}", type = "Orale", weight = weight,
  )

  private val ctx = mockk<AssistantToolContext>(relaxed = true).also { ctx ->
    every { ctx.grades.observeGrades() } returns flowOf(grades)
    every { ctx.grades.observeSubjects() } returns flowOf(emptyList())
    every { ctx.grades.observePeriods() } returns flowOf(emptyList())
    every { ctx.grades.observeSubjectGoals() } returns flowOf(listOf(SubjectGoal(studentId = "s1", subject = "Matematica", periodCode = null, targetAverage = 6.3)))
    coEvery { ctx.matchPeriod(any()) } returns null
  }

  private fun assertSays(out: ToolOutput, vararg parts: String) =
    parts.forEach { assertTrue("manca «$it» in:\n${out.text}", out.text.contains(it)) }

  private fun cardAverage(out: ToolOutput) = out.result!!.card!!.fields["average"]!!.jsonPrimitive.double

  @Test fun theLatestJudgmentIsAlsoLastInTheSubjectSummary() = runTest {
    val seven = grade("m1", "Matematica", 7.0, null)
    val judgment = grade("m2", "Matematica", 7.0, null).copy(numericValue = null, valueLabel = "i")
    val subject = buildJsonObject { put("materia", "Matematica") }
    every { ctx.grades.observeGrades() } returns flowOf(listOf(seven, judgment))
    assertSays(VotiMediaTool().run(JsonObject(emptyMap()), ctx), "Matematica: 7 · 2 · ultimo i")
    assertSays(VotiMediaTool().run(subject, ctx), "ultimo voto: i", "1 che fanno media su 2")

    every { ctx.grades.observeGrades() } returns flowOf(listOf(judgment.copy(date = seven.date), seven))
    assertSays(VotiMediaTool().run(JsonObject(emptyMap()), ctx), "Matematica: 7 · 2 · ultimo —")
    assertSays(VotiMediaTool().run(subject, ctx), "ultimo voto: —", "1 che fanno media su 2")
  }

  @Test fun theOverallAverageIsTheOneOfTheApp() = runTest {
    val out = VotiMediaTool().run(JsonObject(emptyMap()), ctx)
    assertSays(
      out,
      "periodo: tutto l'anno",
      "media generale (come nell'app: la media delle materie): ${GradeMath.format(overallGradeAverage(grades))}\nmedia semplice dei voti, senza pesi: 6.5",
      "Matematica: 6.4 · 3", "Inglese: 6.33 · 2", "Storia: 9 · 1",
    )
    assertEquals(7.2444, overallGradeAverage(grades)!!, 1e-4)
    assertEquals(overallGradeAverage(grades)!!, cardAverage(out), 1e-9)
  }

  @Test fun theSubjectAverageIsTheOneOfTheApp() = runTest {
    val out = VotiMediaTool().run(buildJsonObject { put("materia", "matematica") }, ctx)
    assertSays(out, "media (come nell'app): 6.4\nmedia semplice, senza pesi: 6")
    assertEquals(subjectGradeAverage(maths)!!, cardAverage(out), 1e-9)
    assertSays(MaterieTool().run(JsonObject(emptyMap()), ctx), "Matematica: 3 voti, media 6.4", "Inglese: 2 voti, media 6.33")
    // L'obiettivo di 6,3 e' raggiunto in Voti: con la media semplice (6) l'assistente diceva di no.
    assertSays(ObiettiviTool().run(JsonObject(emptyMap()), ctx), "media 6.4, raggiunto")
  }

  @Test fun bothToolsOfferTheFirstSufficientTenth() = runTest {
    every { ctx.grades.observeGrades() } returns flowOf(listOf(grade("m1", "Matematica", 6.75, 50.0)))
    val args = buildJsonObject { put("materia", "Matematica"); put("obiettivo", "7") }
    assertSays(VotiServeTool().run(args, ctx), "voto necessario al prossimo (peso 1): 7.2")
    assertSays(MediaSimulaTool().run(args, ctx), "per arrivare a 7 con un voto solo: 7.2")
  }

  @Test fun theNeededGradeStartsFromTheAverageOfTheApp() = runTest {
    fun args(target: String, weight: String? = null) = buildJsonObject {
      put("materia", "Matematica"); put("obiettivo", target); weight?.let { put("peso", it) }
    }
    // (7 * 3,5 - 16) = 8,5; con la media semplice servirebbe 10.
    val half = VotiServeTool().run(args("7", "50"), ctx)
    assertSays(half, "voto necessario al prossimo (peso 0.5): 10")
    assertEquals(VotiServeTool().run(args("7", "0.5"), ctx).text, half.text)
    val one = VotiServeTool().run(args("7"), ctx)
    assertSays(one, "media attuale (come nell'app): 6.4", "voto necessario al prossimo (peso 1): 8.5", "con la media semplice, senza pesi: media 6, voto necessario 10", "ci si arriva con un voto solo")
    assertSays(VotiServeTool().run(args("6.3"), ctx), "la media è già all'obiettivo")
    // Con il 10 ne bastano due: (16 + 20) / 4,5 = 8.
    val more = VotiServeTool().run(args("8"), ctx)
    assertSays(more, "un voto solo non basta (servirebbe 12)", "con voti da 9: ne servono 4 di fila", "con voti da 10: ne servono 2 di fila")
    assertFalse(more.text.contains("con voti da 7"))
    // Un voto che vale doppio sposta di piu': (9 * 4,5 - 16) / 2 = 12,25, e di 10 ne servono 4 invece di 7.
    assertSays(VotiServeTool().run(args("9", "2"), ctx), "voto necessario al prossimo (peso 2): 12.25", "con voti da 10: ne servono 4 di fila")
    assertTrue(VotiServeTool().run(args("8", "0"), ctx).text.contains("il peso deve essere maggiore di zero"))
  }

  @Test fun aTargetReachedExactlyIsReached() = runTest {
    // Coi pesi questo 6 esce 5,999999999999999: per Voti l'obiettivo e' raggiunto.
    every { ctx.grades.observeGrades() } returns
      flowOf(listOf(grade("m1", "Matematica", 5.0, 1.0), grade("m2", "Matematica", 7.0, 1.0), grade("m3", "Matematica", 6.0, 0.2)))
    every { ctx.grades.observeSubjectGoals() } returns flowOf(listOf(SubjectGoal(studentId = "s1", subject = "Matematica", periodCode = null, targetAverage = 6.0)))
    assertSays(ObiettiviTool().run(JsonObject(emptyMap()), ctx), "media 6, raggiunto")
    assertSays(VotiServeTool().run(buildJsonObject { put("materia", "Matematica"); put("obiettivo", "6") }, ctx), "la media è già all'obiettivo")
  }

  @Test fun theSimulationIsTheAverageTheAppWouldShow() = runTest {
    val out = MediaSimulaTool().run(buildJsonObject { put("materia", "Matematica"); put("voto", "8"); put("quanti", 2); put("obiettivo", "7") }, ctx)
    val after = subjectGradeAverage(maths + grade("x1", "Matematica", 8.0, null) + grade("x2", "Matematica", 8.0, null))
    assertSays(
      out,
      "media di adesso (come nell'app): 6.4", "con 2 voti da 8: media ${GradeMath.format(after)}", "differenza: +0.71",
      "per arrivare a 7 con un voto solo: 8.5", "quanti voti da 8 servono: 2", "media semplice, senza pesi: 6 → 6.8",
    )
    assertFalse(out.text.contains("la media semplice, quella che l'app mostra"))
    // Servirebbe un 12: non e' un voto.
    assertSays(MediaSimulaTool().run(buildJsonObject { put("materia", "Matematica"); put("obiettivo", "8") }, ctx), "per arrivare a 8 con un voto solo: non basta un voto solo")
  }

  @Test fun aMarkOutOfTheScaleIsNotSimulated() = runTest {
    every { ctx.grades.observeGrades() } returns flowOf(listOf(grade("m1", "Matematica", 6.0, 1.0)))
    for (mark in listOf("14", "0", "-3")) {
      val args = buildJsonObject { put("materia", "Matematica"); put("voto", mark) }
      assertSays(MediaSimulaTool().run(args, ctx), "vanno da 1 a 10")
    }
  }

  @Test fun aSearchLimitIsNotAnImpossibleGoal() = runTest {
    every { ctx.grades.observeGrades() } returns flowOf(List(7) { grade("m$it", "Matematica", 5.0, 2.0) })
    // Dopo 21 dieci la media è esattamente 8.
    val args = buildJsonObject { put("materia", "Matematica"); put("voto", "10"); put("obiettivo", "8") }
    assertSays(MediaSimulaTool().run(args, ctx), "non bastano 20 voti")
  }

  @Test fun withoutGradesThatCountTheNextOneMakesTheAverage() = runTest {
    every { ctx.grades.observeGrades() } returns flowOf(listOf(grade("m1", "Matematica", 8.0, 0.0)))
    val out = MediaSimulaTool().run(buildJsonObject { put("materia", "Matematica"); put("voto", "7"); put("obiettivo", "6") }, ctx)
    assertSays(out, "con 1 voto da 7: media 7", "per arrivare a 6 con un voto solo: 6", "quanti voti da 7 servono: 1")
  }

  @Test fun theCardOfTheTypedDataIsTheAverageOfTheApp() = runTest {
    val rows = grades.map { Json { encodeDefaults = true }.encodeToJsonElement(it) as JsonObject }
    val access = mockk<SchoolDataAccess>()
    every { ctx.schoolData } returns access
    every { ctx.schoolYear.observeSelectedSchoolYear() } returns flowOf(SchoolYearRef(2026, 2027))
    fun page(records: List<JsonObject>) = SchoolDataPage(
      records, records.size, null, SchoolDataPaging.aggregates(records), "account", "student", "2026-2027", "grades",
      1L, 2L, false, false, true, true, null, null,
    )
    val args = buildJsonObject { put("sezione", "grades"); put("anno", "2026-2027") }
    coEvery { access.read(any()) } returns page(rows)
    assertEquals(overallGradeAverage(grades)!!, cardAverage(RegistroDatiTool().run(args, ctx)), 1e-9)
    coEvery { access.read(any()) } returns page(rows).copy(stale = true)
    val old = RegistroDatiTool().run(args, ctx)
    assertSays(old, "copia non aggiornata")
    assertTrue(old.result?.card == null)
    coEvery { access.read(any()) } returns page(rows.take(3))
    assertEquals(subjectGradeAverage(maths)!!, cardAverage(RegistroDatiTool().run(args, ctx)), 1e-9)
  }
}
