package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.designsystem.theme.GradeBand
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreComponent
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectSummary
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnalyticsLogicTest {

  private val zone = ZoneId.of("Europe/Rome")

  @Test
  fun bandsCountOnlyNumericGradesInBandOrder() {
    val counts = gradeBandCounts(
      listOf(grade(9.75), grade(8.0), grade(7.5), grade(6.0), grade(4.0), grade(null), grade(Double.NaN)),
    )
    assertEquals(
      listOf(GradeBand.Insufficiente to 1, GradeBand.Sufficiente to 1, GradeBand.Eccellente to 2, GradeBand.Lode to 1),
      counts,
    )
    assertTrue(gradeBandCounts(emptyList()).isEmpty())
  }

  @Test
  fun bandsLeaveOutGradesThatDoNotCount() {
    val counts = gradeBandCounts(listOf(grade(8.0), grade(4.0).copy(color = "blue"), grade(3.0).copy(weight = 0.0)))
    assertEquals(listOf(GradeBand.Eccellente to 1), counts)
  }

  @Test
  fun rankingSplitsBestAndToRecoverWithoutOverlap() {
    val summaries = listOf(
      summary("MATEMATICA", 5.2),
      summary("ITALIANO", 7.8),
      summary("INGLESE", 8.9),
      summary("STORIA", 6.1),
      summary("FISICA", 4.5),
      summary("ARTE", 9.4),
      summary("RELIGIONE", null),
    )

    val ranking = subjectRanking(summaries)

    assertEquals(listOf("ARTE", "INGLESE", "ITALIANO"), ranking.best.map { it.subject })
    assertEquals(listOf("FISICA", "MATEMATICA"), ranking.toRecover.map { it.subject })
    assertEquals("matematica", ranking.toRecover.last().hubKey())
    assertEquals("x:corso x", summary("Corso X", 7.0).hubKey())
  }

  @Test
  fun workloadDropsEmptyEntriesAndSortsHeaviestFirst() {
    assertEquals(
      listOf("Verifiche" to 5, "Compiti" to 3, "Interrogazioni" to 3),
      workloadEntries(mapOf("compiti" to 3, "verifiche" to 5, "interrogazioni" to 3, "eventi" to 0, "" to 9)),
    )
  }

  @Test
  fun studentScoreHelpers() {
    assertEquals("Eccellente", studentScoreQuality(90.0))
    assertEquals("Buono", studentScoreQuality(60.0))
    assertEquals("Da migliorare", studentScoreQuality(10.0))
    assertEquals(75f, StudentScoreComponent("Media", 7.5, 10.0, 0.5).percent(), 0.001f)
    assertEquals(100f, StudentScoreComponent("Frequenza", 12.0, 10.0, 0.3).percent(), 0.001f)
    assertEquals(0f, StudentScoreComponent("Costanza", 1.0, 0.0, 0.2).percent(), 0.001f)
  }

  @Test
  fun historyKeepsTheLastScoreOfEachDayInTimeOrder() {
    val history = scoreHistory(
      listOf(
        snapshot(70.0, LocalDateTime.of(2026, 3, 2, 18, 0)),
        snapshot(60.0, LocalDateTime.of(2026, 3, 1, 9, 0)),
        snapshot(65.0, LocalDateTime.of(2026, 3, 1, 20, 0)),
      ),
      zone,
    )
    assertEquals(listOf(65f, 70f), history.map { it.second })
    assertEquals(2, history.size)
  }

  private fun grade(value: Double?) = Grade(
    id = "g$value",
    subject = "MATEMATICA",
    valueLabel = value.toString(),
    numericValue = value,
    date = "2026-03-01",
    type = "Scritto",
  )

  private fun summary(subject: String, average: Double?) = SubjectSummary(subject = subject, average = average, count = 3)

  private fun snapshot(score: Double, at: LocalDateTime) = StudentScoreSnapshot(
    score = score,
    label = "",
    computedAtEpochMillis = at.atZone(zone).toInstant().toEpochMilli(),
    components = emptyList(),
    sharePayload = "",
  )
}
