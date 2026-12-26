package dev.antigravity.classevivaexpressive.core.domain.model

/** Nel colore di un voto, le parole che lo tengono fuori dalla media: il blu di ClasseViva e quelle di [markedGradeColor]. */
private val ExcludedMarks = setOf("blue", "canceled", "noaverage")

/**
 * Il colore com'è arrivato, con in coda «canceled» e «noAverage» quando il registro li manda. Una colonna loro non
 * c'è, e il colore non entra né nell'impronta di un voto né nel confronto fra due letture.
 */
fun markedGradeColor(color: String?, canceled: Boolean, noAverage: Boolean): String? =
  listOfNotNull(color, "canceled".takeIf { canceled }, "noAverage".takeIf { noAverage }).joinToString("+").ifEmpty { null }

/**
 * Effective register weight shared by grade summaries and assistant calculations. Classeviva
 * sources use both factors (1, 0.5) and percentages (100, 50). Missing weights count as one;
 * explicitly excluded or unusable weights do not contribute to an average.
 */
fun Grade.effectiveWeight(): Double = effectiveGradeWeight(weight, color)

/**
 * L'esclusione si decide qui, su quello che è salvato. Il peso resta quello arrivato, perché distingue due voti senza
 * codice; e la regola vale anche per gli anni passati, che il registro non rimanda.
 */
fun effectiveGradeWeight(weight: Double?, color: String?): Double {
  if (color.orEmpty().lowercase().split('+').any { it in ExcludedMarks }) return 0.0
  val value = weight ?: return 1.0
  return when {
    !value.isFinite() || value <= 0.0 -> 0.0
    value > 5.0 -> value / 100.0
    else -> value
  }
}

/** Il valore di un voto che fa media: null per un giudizio senza numero e per un voto escluso. */
fun Grade.averageValue(): Double? = numericValue?.takeIf { it.isFinite() && effectiveWeight() > 0.0 }

/** Weighted average within a subject; excluded, nonnumeric and invalid marks do not contribute. */
fun subjectGradeAverage(grades: List<Grade>): Double? {
  val numeric = grades.mapNotNull { grade ->
    val value = grade.numericValue?.takeIf(Double::isFinite) ?: return@mapNotNull null
    val weight = grade.effectiveWeight().takeIf { it > 0.0 } ?: return@mapNotNull null
    value to weight
  }
  val totalWeight = numeric.sumOf { it.second }
  if (totalWeight <= 0.0 || !totalWeight.isFinite()) return null
  return (numeric.sumOf { it.first * it.second } / totalWeight).takeIf(Double::isFinite)
}

fun String.sameSubjectAs(other: String): Boolean = SubjectKeys.exactKey(this) == SubjectKeys.exactKey(other)

/** Un gruppo per nome intero, conservando la grafia del registro per la riga. */
fun List<Grade>.bySubject(): Map<String, List<Grade>> =
  groupBy { SubjectKeys.exactKey(it.subject) }.mapKeys { it.value.first().subject }

/** Each subject contributes once, so subjects with more published marks do not dominate the total. */
fun overallGradeAverage(grades: List<Grade>): Double? {
  val subjectAverages = grades.groupBy(Grade::subject).values.mapNotNull(::subjectGradeAverage)
  return subjectAverages.takeIf { it.isNotEmpty() }?.average()?.takeIf(Double::isFinite)
}
