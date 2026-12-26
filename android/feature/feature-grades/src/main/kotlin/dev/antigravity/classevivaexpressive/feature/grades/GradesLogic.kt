package dev.antigravity.classevivaexpressive.feature.grades

import dev.antigravity.classevivaexpressive.core.designsystem.theme.GradeBand
import dev.antigravity.classevivaexpressive.core.designsystem.theme.asReadableSubject
import dev.antigravity.classevivaexpressive.core.designsystem.theme.countLabel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.gradeBand
import dev.antigravity.classevivaexpressive.core.domain.math.GradeMath
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectGoal
import dev.antigravity.classevivaexpressive.core.domain.model.averageValue
import dev.antigravity.classevivaexpressive.core.domain.model.effectiveWeight
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * La logica della pagina Voti, senza Compose: quello che la pagina scrive (righe delle materie,
 * obiettivi, simulatore, grafici) si decide qui, e si verifica in un test invece che a occhio.
 */

internal val italianLocale: Locale = Locale.forLanguageTag("it-IT")

/** Una cifra decimale, con la virgola: «7,5». */
internal fun Double.format1(): String = String.format(italianLocale, "%.1f", this)

/** Due cifre decimali, con la virgola: «7,25». */
internal fun Double.format2(): String = String.format(italianLocale, "%.2f", this)

/** Come prima per 7,0 e 7,5, senza perdere i quarti. */
internal fun Double.formatTarget(): String = format2().removeSuffix("0")

/**
 * Un voto come lo scrive un docente: «7», «7,5», «7,25». Gli zeri in coda non dicono niente e sulla
 * ghiera, che va a quarti, «7,00» sembrerebbe una misura di laboratorio.
 */
internal fun formatGradeValue(value: Double): String {
  val text = String.format(italianLocale, "%.2f", value)
  return text.trimEnd('0').trimEnd(',')
}

/**
 * Lo spostamento di una media col segno sempre scritto: «+0,18», «-0,12». Sotto il mezzo centesimo
 * non e' uno spostamento, ed e' «±0,00» invece di un «-0,00» che sembrerebbe un calo.
 */
internal fun formatSignedDelta(delta: Double): String = when {
  abs(delta) < 0.005 -> "±0,00"
  delta > 0 -> "+${delta.format2()}"
  else -> "-${abs(delta).format2()}"
}

// ─── Materie ────────────────────────────────────────────────────────────────

/** Dove sta una materia rispetto al suo obiettivo: la barra ([progress]) e una riga sola che lo dice. */
internal data class SubjectGoalHint(
  val target: Double,
  val progress: Float,
  val label: String,
  val reached: Boolean,
  val annualInPeriod: Boolean = false,
)

/**
 * La micro-indicazione dell'obiettivo: «Obiettivo raggiunto ✓», «→ serve 7,8» o, quando un voto solo
 * non basta, «Serve più di un voto». Sostituisce la vecchia catena «7,0 / 8,0 / Serve almeno 7,8».
 */
internal fun subjectGoalHint(grades: List<Grade>, target: Double): SubjectGoalHint {
  val average = GradeMath.weightedAverage(grades)
  val progress = ((average ?: 0.0) / target).coerceIn(0.0, 1.0).toFloat()
  if (average != null && average >= target - 1e-9) {
    return SubjectGoalHint(target, 1f, "Obiettivo raggiunto ✓", reached = true)
  }
  val needed = GradeMath.suggestedMinimum(GradeMath.neededForWeighted(grades, target) ?: target)
  val label = if (needed > 10.0) "Serve più di un voto" else "→ serve ${needed.coerceAtLeast(1.0).format1()}"
  return SubjectGoalHint(target, progress, label, reached = false)
}

/** Una materia nella scheda «Per materia»: la sua media, quanti voti, l'ultimo, e l'obiettivo se c'e'. */
internal data class SubjectRow(
  val subject: String,
  val average: Double?,
  val gradeCount: Int,
  /** L'ultimo voto come l'ha scritto il docente. */
  val lastLabel: String?,
  val goal: SubjectGoalHint?,
) {
  /** La riga sotto il nome: «4 voti · ultimo 8-». L'obiettivo non sta qui: ha la sua barra. */
  val detail: String
    get() = listOfNotNull(
      countLabel(gradeCount, "voto", "voti"),
      lastLabel?.let { "ultimo $it" },
    ).joinToString(" · ")

  val atRisk: Boolean get() = average != null && average < 6.0
}

internal fun goalFor(subjectGoals: List<SubjectGoal>, subject: String, periodCode: String?): SubjectGoal? =
  subjectGoals.firstOrNull { it.subject == subject && it.periodCode == periodCode }
    ?: subjectGoals.firstOrNull { it.subject == subject && it.periodCode == null }

internal fun buildSubjectRows(
  grades: List<Grade>,
  subjectGoals: List<SubjectGoal>,
  periodCode: String?,
  yearGrades: List<Grade> = grades,
): List<SubjectRow> = grades.groupBy { it.subject }.map { (subject, items) ->
  val numeric = items.filter { it.numericValue != null }
  val goal = goalFor(subjectGoals, subject, periodCode)
  SubjectRow(
    subject = subject,
    average = calculateSubjectAverage(numeric),
    gradeCount = items.size,
    lastLabel = GradeMath.latestAssessment(items)?.valueLabel?.takeIf(String::isNotBlank),
    goal = goal?.let {
      if (it.periodCode == null && periodCode != null) {
        val hint = subjectGoalHint(yearGrades.filter { g -> g.subject == subject }, it.targetAverage)
        hint.copy(label = "Anno · ${hint.label}", annualInPeriod = true)
      } else subjectGoalHint(numeric, it.targetAverage)
    },
  )
}.sortedBy { it.subject.lowercase(italianLocale) }

/**
 * Il nome di una materia per un'etichetta stretta (l'asse del grafico): leggibile, senza la parentesi
 * che lo specifica, e mai oltre [maxLength] caratteri. «SCIENZE NATURALI (BIOLOGIA, CHIMICA…)» diventa
 * «Scienze naturali».
 */
internal fun shortSubjectName(subject: String, maxLength: Int = 22): String {
  val readable = subject.asReadableSubject().substringBefore(" (").trim().ifEmpty { subject.trim() }
  return if (readable.length <= maxLength) readable else readable.take(maxLength - 1).trimEnd() + "…"
}

// ─── Dettaglio materia ──────────────────────────────────────────────────────

/** La media di una categoria di prove («Scritto», «Orale», «Pratico») dentro una materia. */
internal data class CategoryAverage(val label: String, val average: Double, val count: Int)

private val gradeCategories: List<Pair<String, (String) -> Boolean>> = listOf(
  "Scritto" to { type -> type.contains("scritto", true) || type.contains("grafico", true) },
  "Orale" to { type -> type.contains("orale", true) },
  "Pratico" to { type -> type.contains("pratico", true) },
)

/**
 * Le medie per categoria, **solo** per le categorie che hanno almeno un voto che fa media: la piastrella
 * «Pratico · -- · Media» di una materia senza prove pratiche era una casella vuota che occupava un
 * terzo della riga.
 */
internal fun subjectCategoryAverages(grades: List<Grade>): List<CategoryAverage> =
  gradeCategories.mapNotNull { (label, matches) ->
    val matching = grades.filter { it.averageValue() != null && matches(it.type) }
    val average = calculateSubjectAverage(matching) ?: return@mapNotNull null
    CategoryAverage(label, average, matching.size)
  }

/**
 * Il titolo di un voto dentro la sua materia: tipo e argomento, mai la materia (che e' gia' il titolo
 * della scheda). «Scritto · Equazioni di secondo grado».
 */
internal fun gradeTitleWithinSubject(grade: Grade): String {
  val type = grade.type.ifBlank { "Valutazione" }
  val topic = grade.description?.trim()?.takeIf { it.isNotEmpty() && it.length <= 60 }
  return listOfNotNull(type, topic).joinToString(" · ")
}

// ─── Simulatore «E se…» ─────────────────────────────────────────────────────

/** Un voto ipotetico: valore e peso come frazione (1.0 = 100%, 0.5 = 50%). */
internal data class HypotheticalGrade(val value: Double, val weight: Double = 1.0) {
  val label: String
    get() = if (weight >= 0.999) formatGradeValue(value) else "${formatGradeValue(value)} · ${(weight * 100).roundToInt()}%"
}

internal data class SimulationOutcome(
  val current: Double?,
  val simulated: Double?,
  val delta: Double?,
  val targetLabel: String?,
  val targetReached: Boolean?,
)

/** La media che si avrebbe aggiungendo [hypothetical] ai voti reali, e cosa vuol dire per l'obiettivo. */
internal fun simulateSubject(
  grades: List<Grade>,
  hypothetical: List<HypotheticalGrade>,
  target: Double?,
): SimulationOutcome {
  val current = GradeMath.weightedAverage(grades)
  val simulated = GradeMath.simulateAverage(grades, hypothetical.map { it.value to it.weight })
  val delta = if (current != null && simulated != null) simulated - current else null
  val reached = if (target != null && simulated != null) simulated >= target - 1e-9 else null
  val label = when {
    target == null || simulated == null -> null
    reached == true -> "Obiettivo ${target.formatTarget()} raggiunto ✓"
    else -> "Mancano ${(target - simulated).format2()} all'obiettivo ${target.formatTarget()}"
  }
  return SimulationOutcome(current, simulated, delta, label, reached)
}

/** «Serve un 8,2» per arrivare a [target] col prossimo voto pieno; null senza voti su cui contare. */
internal fun goalNeededLabel(grades: List<Grade>, target: Double): String? {
  val average = GradeMath.weightedAverage(grades) ?: return null
  if (average >= target - 1e-9) return "Ci sei già: media ${average.format2()}"
  val needed = GradeMath.neededForWeighted(grades, target)?.let(GradeMath::suggestedMinimum) ?: return null
  return if (needed > 10.0) "Un voto solo non basta: ne serve più di uno" else "Serve un ${needed.coerceAtLeast(1.0).format1()}"
}

// ─── Dettaglio voto ─────────────────────────────────────────────────────────

/** «Ha alzato la media di +0,12» / «Ha abbassato la media di -0,08». */
internal fun gradeImpactLabel(impact: Double?): String? = when {
  impact == null || !impact.isFinite() -> null
  abs(impact) < 0.005 -> "Non ha spostato la media"
  impact > 0 -> "Ha alzato la media di ${formatSignedDelta(impact)}"
  else -> "Ha abbassato la media di ${formatSignedDelta(impact)}"
}

/** Il peso come lo dice il registro: «Peso 100%», «Peso 50%», o «Non fa media». Null se il registro tace. */
internal fun gradeWeightLabel(grade: Grade): String? {
  val weight = grade.effectiveWeight()
  return if (weight <= 0.0) "Non fa media" else grade.weight?.let { "Peso ${(weight * 100).roundToInt()}%" }
}

// ─── Grafici ────────────────────────────────────────────────────────────────

/**
 * Un giorno nel grafico dell'andamento: la media dei voti di quel giorno. [label] e' il voto come l'ha
 * scritto il docente, o la media se quel giorno i voti sono piu' d'uno.
 */
internal data class TrendPoint(val date: LocalDate, val value: Double, val count: Int, val label: String)

/**
 * I punti dell'andamento, **un punto per giorno**: due voti lo stesso giorno erano due etichette
 * «12 ott» una accanto all'altra sull'asse, che si leggevano come un errore.
 */
internal fun gradeTrendPoints(grades: List<Grade>, limit: Int = 15): List<TrendPoint> =
  grades.mapNotNull { grade ->
    val value = grade.averageValue()?.takeIf { it in 0.0..10.0 } ?: return@mapNotNull null
    val date = runCatching { LocalDate.parse(grade.date) }.getOrNull() ?: return@mapNotNull null
    date to (value to grade.valueLabel)
  }.groupBy({ it.first }, { it.second })
    .map { (date, day) ->
      val average = day.map { it.first }.average()
      TrendPoint(date, average, day.size, day.singleOrNull()?.second ?: formatGradeValue(average))
    }
    .sortedBy { it.date }
    .takeLast(limit)

private val trendAxisFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", italianLocale)

/** «12 ott» con uno spazio che non va a capo: l'asse dirada le etichette invece di spezzarle in due righe. */
internal fun trendAxisLabel(date: LocalDate): String = date.format(trendAxisFormatter).replace(' ', ' ')

/** Quanti voti cadono in ogni fascia, nell'ordine della scala; le fasce vuote non ci sono. */
internal data class BandCount(val band: GradeBand, val label: String, val count: Int)

internal fun gradeBandDistribution(grades: List<Grade>): List<BandCount> {
  val bands = grades.mapNotNull { grade -> grade.averageValue()?.let(::gradeBand) }
  return GradeBand.entries.mapNotNull { band ->
    val count = bands.count { it == band }
    if (count == 0) null else BandCount(band, bandLabel(band), count)
  }
}

internal fun bandLabel(band: GradeBand): String = when (band) {
  GradeBand.Insufficiente -> "Sotto il 5"
  GradeBand.Recuperabile -> "Da 5 a 6"
  GradeBand.Sufficiente -> "Da 6 a 7,5"
  GradeBand.Eccellente -> "Da 7,5 a 9,5"
  GradeBand.Lode -> "Da 9,5"
}

/** La riga di contesto della fascia riepilogo: «Anno 7,60 · 24 voti». */
internal fun gradesSummaryLine(overallAverage: Double?, periodGradeCount: Int): String = listOfNotNull(
  overallAverage?.let { "Anno ${it.format2()}" },
  countLabel(periodGradeCount, "voto", "voti"),
).joinToString(" · ")

/**
 * Perche' la media della fascia non e' quella che esce mettendo insieme tutti i voti [grades]; null quando le due si
 * leggono uguali e non c'e' niente da spiegare. Dice anche se qualche voto resta fuori dal conto, e se i pesi contano:
 * chi rifa' il conto a mano senza saperlo troverebbe un terzo numero.
 */
internal fun averageMethodNote(grades: List<Grade>): String? {
  val shown = calculateOverallAverage(grades)?.format2() ?: return null
  val counted = grades.filter { it.numericValue?.isFinite() == true && it.effectiveWeight() > 0.0 }
  val together = GradeMath.weightedAverage(counted)?.format2()?.takeIf { it != shown } ?: return null
  val which = if (counted.size < grades.size) "che fanno media" else "insieme"
  val weights = if (GradeMath.simpleAverage(counted)?.format2() != together) ", ognuno col suo peso," else ""
  return "Ogni materia conta una volta. Con tutti i voti $which$weights sarebbe $together."
}
