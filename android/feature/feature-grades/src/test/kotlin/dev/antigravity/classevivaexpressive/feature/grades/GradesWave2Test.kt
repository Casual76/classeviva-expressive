package dev.antigravity.classevivaexpressive.feature.grades

import dev.antigravity.classevivaexpressive.core.designsystem.theme.GradeBand
import dev.antigravity.classevivaexpressive.core.domain.math.GradeMath
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectGoal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Wave 2-B: righe delle materie, obiettivi, simulatore, dettaglio voto e grafici. */
class GradesWave2Test {

  private fun grade(
    id: String,
    value: Double?,
    date: String = "2026-03-10",
    type: String = "Scritto",
    subject: String = "Matematica",
    weight: Double? = null,
    description: String? = null,
  ) = Grade(
    id = id,
    subject = subject,
    valueLabel = value?.let(::formatGradeValue) ?: "NC",
    numericValue = value,
    date = date,
    type = type,
    weight = weight,
    description = description,
  )

  // ─── Formattazione ─────────────────────────────────────────────────────────

  /** «Corrente» su un anno passato, senza periodi, non voleva dire niente. */
  @Test
  fun withoutPeriodsTheHeadingSaysTheWholeYear() {
    assertEquals("Tutto l'anno", effectivePeriodLabel(emptyList(), null))
    val first = Period("Q1", 1, "Primo quadrimestre", "I quadrimestre", false, "2025-09-11", "2026-01-31")
    assertEquals("I quadrimestre", effectivePeriodLabel(listOf(first), "Q1"))
  }

  @Test
  fun formatGradeValue_usesItalianCommaAndDropsTrailingZeros() {
    assertEquals("7", formatGradeValue(7.0))
    assertEquals("7,5", formatGradeValue(7.5))
    assertEquals("7,25", formatGradeValue(7.25))
    assertEquals("10", formatGradeValue(10.0))
  }

  @Test
  fun formatSignedDelta_alwaysShowsTheSign() {
    assertEquals("+0,18", formatSignedDelta(0.18))
    assertEquals("-0,12", formatSignedDelta(-0.12))
    assertEquals("±0,00", formatSignedDelta(0.001))
    assertEquals("±0,00", formatSignedDelta(-0.004))
  }

  @Test
  fun summaryLine_isOneShortLineWithoutFillers() {
    assertEquals("Anno 7,60 · 24 voti", gradesSummaryLine(7.6, 24))
    assertEquals("1 voto", gradesSummaryLine(null, 1))
    val line = gradesSummaryLine(6.5, 3)
    assertFalse(line.contains("tutto l'anno"))
    assertFalse(line.contains("nel periodo"))
  }

  // ─── Righe «Per materia»: niente obiettivo duplicato ───────────────────────

  @Test
  fun subjectRows_doNotRepeatTheTargetAndUseNoSlashChains() {
    val grades = listOf(
      grade("1", 7.0, date = "2026-02-10"),
      grade("2", 8.0, date = "2026-03-10"),
    )
    val goals = listOf(SubjectGoal(studentId = "s1", subject = "Matematica", periodCode = null, targetAverage = 8.0))

    val row = buildSubjectRows(grades, goals, periodCode = "P2").single()

    assertEquals("2 voti · ultimo 8", row.detail)
    assertFalse(row.detail.contains("target", ignoreCase = true))
    assertFalse(row.detail.contains("Obiettivo"))
    assertFalse(row.detail.contains(" / "))
    val goal = assertNotNullAndGet(row.goal)
    assertEquals(8.0, goal.target, 0.0)
    assertEquals("Anno · → serve 9,0", goal.label)
    assertFalse(goal.label.contains(" / "))
    assertEquals(7.5f / 8f, goal.progress, 0.0001f)
  }

  @Test
  fun annualGoalUsesBothPeriodsEvenWhenOnlyTheSecondIsVisible() {
    val second = listOf(grade("b", 6.0))
    val goals = listOf(SubjectGoal(studentId = "s", subject = "Matematica", periodCode = null, targetAverage = 7.0))
    val row = buildSubjectRows(second, goals, "Q2", second + grade("a", 9.0)).single()
    assertEquals(6.0, row.average!!, 0.001)
    assertTrue(row.goal!!.reached)
    assertTrue(row.goal!!.label.startsWith("Anno"))
  }

  @Test
  fun subjectRows_withoutGoalHaveNoProgress() {
    val row = buildSubjectRows(listOf(grade("1", 5.5)), emptyList(), null).single()
    assertNull(row.goal)
    assertTrue(row.atRisk)
    assertEquals("1 voto · ultimo 5,5", row.detail)
  }

  @Test
  fun sameDayWithoutAnOrderDoesNotPickAnArbitraryLastMark() {
    val grades = listOf(grade("a", 7.0), grade("b", null).copy(valueLabel = "i"))
    for (input in listOf(grades, grades.reversed())) {
      assertEquals("2 voti", buildSubjectRows(input, emptyList(), null).single().detail)
      assertNull(GradeMath.summary(input).last)
      val newer = grade("c", 8.0, date = "2026-03-11")
      assertEquals("3 voti · ultimo 8", buildSubjectRows(input + newer, emptyList(), null).single().detail)
    }
  }

  @Test
  fun lastAssessmentMayBeAJudgmentWithoutANumber() {
    val grades = listOf(grade("a", 7.0, date = "2026-03-08"), grade("b", null).copy(valueLabel = "i"))
    for (input in listOf(grades, grades.reversed())) {
      val row = buildSubjectRows(input, emptyList(), null).single()
      assertEquals("2 voti · ultimo i", row.detail)
      assertEquals(7.0, row.average!!, 0.001)
      assertNull(GradeMath.summary(input).last)
    }
  }

  @Test
  fun subjectRows_showTheLastGradeAsTheTeacherWroteIt() {
    val grades = listOf(grade("1", 5.0, date = "2026-02-10"), grade("2", 7.75, date = "2026-03-10").copy(valueLabel = "8-"))
    assertEquals("2 voti · ultimo 8-", buildSubjectRows(grades, emptyList(), null).single().detail)
  }

  @Test
  fun subjectRows_periodGoalWinsOverTheGeneralOne() {
    val goals = listOf(
      SubjectGoal(studentId = "s1", subject = "Matematica", periodCode = null, targetAverage = 6.0),
      SubjectGoal(studentId = "s1", subject = "Matematica", periodCode = "P2", targetAverage = 9.0),
    )
    val row = buildSubjectRows(listOf(grade("1", 8.0)), goals, "P2").single()
    assertEquals(9.0, row.goal!!.target, 0.0)
  }

  @Test
  fun recommendedMinimumReallyReachesTheGoal() {
    val grades = listOf(grade("a", 6.75, weight = 50.0))
    val label = subjectGoalHint(grades, 7.0).label
    val offered = label.substringAfterLast(' ').replace(',', '.').toDouble()
    assertEquals(true, simulateSubject(grades, listOf(HypotheticalGrade(offered)), 7.0).targetReached)
    assertEquals(false, simulateSubject(grades, listOf(HypotheticalGrade(7.1)), 7.0).targetReached)
    assertEquals("→ serve 7,2", label)
    assertEquals("Serve un 7,2", goalNeededLabel(grades, 7.0))
    assertEquals("Serve almeno 7,2", calculateRequiredGradeMessage(grades, 7.0))
    assertEquals("→ serve 7,1", subjectGoalHint(listOf(grade("b", 6.9)), 7.0).label)
    assertEquals("→ serve 7,3", subjectGoalHint(emptyList(), 7.25).label)
  }

  @Test
  fun simulationKeepsTheSavedQuarter() {
    val grades = listOf(grade("a", 7.0))
    val saved = SubjectGoal(studentId = "s", subject = "Matematica", targetAverage = 7.25)
    val target = buildSubjectRows(grades, listOf(saved), null).single().goal!!.target
    assertEquals("Obiettivo 7,25 raggiunto ✓", simulateSubject(grades, listOf(HypotheticalGrade(7.5)), target).targetLabel)
    assertEquals("Mancano 0,25 all'obiettivo 7,25", simulateSubject(grades, emptyList(), target).targetLabel)
  }

  @Test
  fun goalHint_saysWhenTheGoalIsReachedOrOutOfReach() {
    val reached = subjectGoalHint(listOf(grade("1", 7.0), grade("2", 8.0)), 7.5)
    assertTrue(reached.reached)
    assertEquals("Obiettivo raggiunto ✓", reached.label)
    assertEquals(1f, reached.progress, 0f)

    val far = subjectGoalHint(listOf(grade("1", 4.0)), 9.0)
    assertFalse(far.reached)
    assertEquals("Serve più di un voto", far.label)
  }

  // ─── Dettaglio materia ─────────────────────────────────────────────────────

  @Test
  fun categoryAverages_skipCategoriesWithoutGrades() {
    val grades = listOf(
      grade("1", 6.0, type = "Scritto"),
      grade("2", 8.0, type = "Scritto"),
      grade("3", 7.0, type = "Orale"),
      grade("4", null, type = "Pratico"),
    )

    val categories = subjectCategoryAverages(grades)

    assertEquals(listOf("Scritto", "Orale"), categories.map { it.label })
    assertEquals(7.0, categories[0].average, 0.0001)
    assertEquals(2, categories[0].count)
    assertTrue(categories.none { it.label == "Pratico" })
  }

  @Test
  fun categoryAverages_areEmptyWhenNoTypeMatches() {
    assertTrue(subjectCategoryAverages(listOf(grade("1", 7.0, type = "Valutazione"))).isEmpty())
  }

  @Test
  fun gradeTitleWithinSubject_neverRepeatsTheSubject() {
    val title = gradeTitleWithinSubject(grade("1", 7.0, type = "Scritto", description = "Equazioni di secondo grado"))
    assertEquals("Scritto · Equazioni di secondo grado", title)
    assertFalse(title.contains("Matematica"))
    assertEquals("Valutazione", gradeTitleWithinSubject(grade("2", 7.0, type = "")))
  }

  @Test
  fun shortSubjectName_isReadableAndDropsTheParenthesis() {
    assertEquals(
      "Scienze naturali",
      shortSubjectName("SCIENZE NATURALI (BIOLOGIA, CHIMICA E SCIENZE DELLA TERRA)"),
    )
    assertEquals("Matematica", shortSubjectName("MATEMATICA"))
    val long = shortSubjectName("LINGUA E LETTERATURA ITALIANA E LATINA")
    assertEquals("Lingua e letteratura…", long)
    assertTrue(long.length <= 22)
  }

  // ─── Simulatore ────────────────────────────────────────────────────────────

  @Test
  fun simulator_recomputesAverageDeltaAndGoal() {
    val grades = listOf(grade("1", 6.0), grade("2", 8.0))

    val up = simulateSubject(grades, listOf(HypotheticalGrade(10.0)), target = 7.5)
    assertEquals(7.0, up.current!!, 0.0001)
    assertEquals(8.0, up.simulated!!, 0.0001)
    assertEquals(1.0, up.delta!!, 0.0001)
    assertEquals(true, up.targetReached)
    assertEquals("Obiettivo 7,5 raggiunto ✓", up.targetLabel)

    val down = simulateSubject(grades, listOf(HypotheticalGrade(4.0)), target = 7.5)
    assertEquals(6.0, down.simulated!!, 0.0001)
    assertEquals("-1,00", formatSignedDelta(down.delta!!))
    assertEquals("Mancano 1,50 all'obiettivo 7,5", down.targetLabel)
  }

  @Test
  fun simulator_honoursHalfWeightAndSeveralHypotheticalGrades() {
    val grades = listOf(grade("1", 6.0), grade("2", 8.0))

    val half = simulateSubject(grades, listOf(HypotheticalGrade(10.0, weight = 0.5)), target = null)
    // (6 + 8 + 10 × 0,5) / 2,5 = 7,6
    assertEquals(7.6, half.simulated!!, 0.0001)
    assertNull(half.targetLabel)

    val many = simulateSubject(grades, listOf(HypotheticalGrade(9.0), HypotheticalGrade(9.0)), target = 8.0)
    // (6 + 8 + 9 + 9) / 4 = 8
    assertEquals(8.0, many.simulated!!, 0.0001)
    assertEquals(true, many.targetReached)
  }

  @Test
  fun simulator_matchesGradeMath() {
    val grades = listOf(grade("1", 5.0, weight = 100.0), grade("2", 7.0, weight = 50.0))
    val outcome = simulateSubject(grades, listOf(HypotheticalGrade(8.0, 1.0)), target = null)
    assertEquals(GradeMath.simulateAverage(grades, listOf(8.0 to 1.0))!!, outcome.simulated!!, 0.0)
  }

  @Test
  fun hypotheticalGrade_labelShowsWeightOnlyWhenPartial() {
    assertEquals("7,5", HypotheticalGrade(7.5).label)
    assertEquals("7,5 · 50%", HypotheticalGrade(7.5, 0.5).label)
  }

  @Test
  fun goalNeededLabel_drivesTheGoalDial() {
    val grades = listOf(grade("1", 7.0), grade("2", 8.0))
    assertEquals("Serve un 9,0", goalNeededLabel(grades, 8.0))
    assertEquals("Ci sei già: media 7,50", goalNeededLabel(grades, 7.0))
    assertEquals("Un voto solo non basta: ne serve più di uno", goalNeededLabel(grades, 9.5))
    assertNull(goalNeededLabel(emptyList(), 7.0))
  }

  // ─── Dettaglio voto ────────────────────────────────────────────────────────

  @Test
  fun gradeImpactLabel_saysWhichWayTheAverageMoved() {
    assertEquals("Ha alzato la media di +0,12", gradeImpactLabel(0.12))
    assertEquals("Ha abbassato la media di -0,08", gradeImpactLabel(-0.08))
    assertEquals("Non ha spostato la media", gradeImpactLabel(0.001))
    assertNull(gradeImpactLabel(null))

    val six = grade("1", 6.0)
    val eight = grade("2", 8.0)
    assertEquals("Ha alzato la media di +1,00", gradeImpactLabel(GradeMath.gradeImpact(listOf(six, eight), eight)))
  }

  @Test
  fun gradeWeightLabel_readsTheRegisterWeight() {
    assertNull(gradeWeightLabel(grade("1", 7.0, weight = null)))
    assertEquals("Peso 100%", gradeWeightLabel(grade("1", 7.0, weight = 100.0)))
    assertEquals("Peso 50%", gradeWeightLabel(grade("1", 7.0, weight = 50.0)))
    assertEquals("Peso 50%", gradeWeightLabel(grade("1", 7.0, weight = 0.5)))
    assertEquals("Non fa media", gradeWeightLabel(grade("1", 7.0, weight = 0.0)))
    assertEquals("Non fa media", gradeWeightLabel(grade("1", 7.0, weight = 100.0).copy(color = "blue")))
    assertEquals("Non fa media", gradeWeightLabel(grade("1", 7.0, weight = null).copy(color = "red+canceled")))
  }

  // ─── Grafici ───────────────────────────────────────────────────────────────

  @Test
  fun trendPoints_collapseSameDayGradesIntoOnePoint() {
    val points = gradeTrendPoints(
      listOf(
        grade("1", 6.0, date = "2026-10-12"),
        grade("2", 8.0, date = "2026-10-12"),
        grade("3", 7.0, date = "2026-10-20"),
        grade("4", null, date = "2026-10-21"),
        grade("5", 7.0, date = "not-a-date"),
      ),
    )
    assertEquals(2, points.size)
    assertEquals(7.0, points[0].value, 0.0001)
    assertEquals(2, points[0].count)
    assertEquals(LocalDate.of(2026, 10, 20), points[1].date)
  }

  @Test
  fun trendPoints_keepOnlyTheLatestDays() {
    val grades = (1..20).map { day -> grade("$day", 7.0, date = LocalDate.of(2026, 10, day).toString()) }
    val points = gradeTrendPoints(grades, limit = 15)
    assertEquals(15, points.size)
    assertEquals(LocalDate.of(2026, 10, 20), points.last().date)
  }

  @Test
  fun trendPoints_carryTheGradeAsTheTeacherWroteIt() {
    val points = gradeTrendPoints(
      listOf(
        grade("1", 6.0, date = "2026-10-12"),
        grade("2", 7.5, date = "2026-10-12").copy(valueLabel = "7½"),
        grade("3", 7.75, date = "2026-10-20").copy(valueLabel = "8-"),
      ),
    )
    // Due voti nello stesso giorno: resta la loro media.
    assertEquals(listOf("6,75", "8-"), points.map { it.label })
  }

  @Test
  fun trendAxisLabel_neverBreaksIntoTwoLines() {
    val label = trendAxisLabel(LocalDate.of(2026, 10, 12))
    assertFalse(label.contains(' '))
    assertTrue(label.startsWith("12"))
    assertTrue(label.contains("ott"))
  }

  @Test
  fun bandDistribution_countsEachBandInScaleOrder() {
    val distribution = gradeBandDistribution(
      listOf(grade("1", 4.0), grade("2", 5.5), grade("3", 6.5), grade("4", 8.0), grade("5", 10.0), grade("6", null), grade("7", 4.5)),
    )
    assertEquals(
      listOf(GradeBand.Insufficiente, GradeBand.Recuperabile, GradeBand.Sufficiente, GradeBand.Eccellente, GradeBand.Lode),
      distribution.map { it.band },
    )
    assertEquals(2, distribution.first().count)
    assertTrue(distribution.all { it.label.isNotBlank() })
    assertTrue(gradeBandDistribution(listOf(grade("x", null))).isEmpty())
  }

  @Test
  fun aGradeOutOfTheAverageStaysOutOfTheChartsTheCategoriesTheGoalAndTheSimulator() {
    val counted = grade("1", 8.0, date = "2026-10-12")
    val grades = listOf(
      counted,
      grade("2", 4.0, date = "2026-10-12", weight = 100.0).copy(color = "blue"),
      grade("3", 3.0, date = "2026-10-20", weight = 0.0),
    )
    assertEquals(listOf(8.0 to 1), gradeTrendPoints(grades).map { it.value to it.count })
    assertEquals(listOf(GradeBand.Eccellente to 1), gradeBandDistribution(grades).map { it.band to it.count })
    assertEquals(listOf(CategoryAverage("Scritto", 8.0, 1)), subjectCategoryAverages(grades))
    assertEquals(goalNeededLabel(listOf(counted), 9.0), goalNeededLabel(grades, 9.0))
    val next = listOf(HypotheticalGrade(6.0))
    assertEquals(simulateSubject(listOf(counted), next, 9.0), simulateSubject(grades, next, 9.0))
  }

  // ─── Anno scolastico ───────────────────────────────────────────────────────

  @Test
  fun schoolYearSwitch_appearsOnlyWithMoreThanOneYear() {
    val current = SchoolYearRef(2025, 2026)
    val previous = SchoolYearRef(2024, 2025)
    assertFalse(showsSchoolYearSwitch(emptyList()))
    assertFalse(showsSchoolYearSwitch(listOf(current)))
    assertFalse(showsSchoolYearSwitch(listOf(current, current)))
    assertTrue(showsSchoolYearSwitch(listOf(current, previous)))
  }

  @Test
  fun gradesTabs_areTheThreeExpected() {
    assertEquals(listOf("Ultimi", "Per materia", "Andamento"), GRADES_TABS)
  }

  private fun <T : Any> assertNotNullAndGet(value: T?): T {
    assertNotNull(value)
    return value!!
  }
}
