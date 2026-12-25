package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.designsystem.theme.GradeBand
import dev.antigravity.classevivaexpressive.core.designsystem.theme.gradeBand
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreComponent
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectKeys
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectSummary
import dev.antigravity.classevivaexpressive.core.domain.model.averageValue
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// ─────────────────────────────────────────────────────────────────────────────
// ANDAMENTO E MEDIA STUDENTE — logica pura (Wave 4-B)
// ─────────────────────────────────────────────────────────────────────────────

/** Il nome di una fascia come lo dice la legenda della ciambella. */
internal fun GradeBand.legendLabel(): String = when (this) {
  GradeBand.Insufficiente -> "Sotto il 5"
  GradeBand.Recuperabile -> "Da 5 a 6"
  GradeBand.Sufficiente -> "Da 6 a 7½"
  GradeBand.Eccellente -> "Da 7½ a 9½"
  GradeBand.Lode -> "Da 9½"
}

/**
 * Quanti voti cadono in ogni fascia, in ordine di fascia, fasce vuote escluse. Solo i voti che
 * fanno media: un «giudizio» non sta su una scala.
 */
internal fun gradeBandCounts(grades: List<Grade>): List<Pair<GradeBand, Int>> {
  val counts = grades.mapNotNull { grade -> grade.averageValue()?.let(::gradeBand) }
    .groupingBy { it }
    .eachCount()
  return GradeBand.entries.mapNotNull { band -> counts[band]?.takeIf { it > 0 }?.let { band to it } }
}

/** Le materie migliori e quelle da recuperare, per la classifica della pagina. */
internal data class SubjectRanking(
  val best: List<SubjectSummary>,
  val toRecover: List<SubjectSummary>,
)

/**
 * Le migliori sono le prime [limit] sufficienti, dalla media piu' alta; da recuperare sono tutte
 * quelle sotto il sei, dalla piu' bassa. Una materia non compare mai in tutte e due.
 */
internal fun subjectRanking(summaries: List<SubjectSummary>, limit: Int = 3): SubjectRanking {
  val withAverage = summaries.filter { it.average?.isFinite() == true }
  val toRecover = withAverage.filter { it.average!! < 6.0 }.sortedBy { it.average }
  val best = withAverage.filter { it.average!! >= 6.0 }.sortedByDescending { it.average }.take(limit)
  return SubjectRanking(best = best, toRecover = toRecover)
}

/** La chiave da passare alla Scheda Materia: la famiglia se c'e', il nome altrimenti. */
internal fun SubjectSummary.hubKey(): String = SubjectKeys.keyOf(subject) ?: subject

/** Il carico per tipo, dal piu' pesante; le voci a zero non dicono niente. */
internal fun workloadEntries(workload: Map<String, Int>): List<Pair<String, Int>> =
  workload.entries.filter { it.value > 0 && it.key.isNotBlank() }
    .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
    .map { it.key.trim().replaceFirstChar { c -> c.uppercase() } to it.value }

/** Il giudizio a parole del punteggio studente, per l'etichetta sotto l'arco. */
internal fun studentScoreQuality(score: Double): String = when {
  score >= 85.0 -> "Eccellente"
  score >= 70.0 -> "Molto buono"
  score >= 55.0 -> "Buono"
  score >= 40.0 -> "Discreto"
  else -> "Da migliorare"
}

/** Un componente del punteggio, riportato su 0–100 per gli anelli. */
internal fun StudentScoreComponent.percent(): Float {
  if (!value.isFinite() || !maxValue.isFinite() || maxValue <= 0.0) return 0f
  return (value / maxValue * 100.0).coerceIn(0.0, 100.0).toFloat()
}

private val historyLabelFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ITALIAN)

/** Lo storico in ordine di tempo, uno per giorno (l'ultimo calcolo del giorno vince). */
internal fun scoreHistory(snapshots: List<StudentScoreSnapshot>, zone: ZoneId = ZoneId.systemDefault()): List<Pair<String, Float>> =
  snapshots.sortedBy { it.computedAtEpochMillis }
    .groupBy { Instant.ofEpochMilli(it.computedAtEpochMillis).atZone(zone).toLocalDate() }
    .map { (day, list) -> day.format(historyLabelFormatter) to list.last().score.toFloat() }
