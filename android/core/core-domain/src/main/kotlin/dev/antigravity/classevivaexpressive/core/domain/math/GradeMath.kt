package dev.antigravity.classevivaexpressive.core.domain.math

import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.averageValue
import dev.antigravity.classevivaexpressive.core.domain.model.effectiveWeight
import java.util.Locale

/**
 * La matematica dei voti, in Kotlin puro: la usano Aria (che non deve calcolare a mano: una media
 * sbagliata e' la cosa piu' grave che possa dire) e le schermate che simulano voti.
 *
 * La **media semplice** e' quella dei valori numerici; la **ponderata**, quella che l'app mostra, usa
 * il peso del registro ([effectiveWeight]): peso zero o non valido non conta, le percentuali
 * diventano frazioni. Un voto che non fa media resta fuori anche dalla semplice, dalle insufficienze
 * e dall'andamento ([averageValue]).
 */
object GradeMath {

  data class Summary(
    val count: Int,
    val counted: Int,
    val simple: Double?,
    val weighted: Double?,
    val min: Double?,
    val max: Double?,
    val last: Double?,
    val insufficient: Int,
    val lastLabel: String,
  ) {
    /** Vero se la ponderata dice qualcosa di diverso dalla semplice (oltre il centesimo). */
    val weightedDiffers: Boolean get() = simple != null && weighted != null && kotlin.math.abs(simple - weighted) >= 0.005
  }

  /**
   * Come e' andata nel tempo: la media della prima meta' dei voti contro quella della seconda,
   * in ordine di data. Con meno di `minimum` voti numerici non si risponde: "migliorato" su due
   * voti non vuol dire niente.
   */
  data class Trend(val counted: Int, val first: Double, val second: Double, val firstCount: Int, val secondCount: Int) {
    val delta: Double get() = second - first
  }

  fun trend(grades: List<Grade>, minimum: Int = 4): Trend? {
    val values = grades.sortedBy { it.date }.mapNotNull { it.averageValue() }
    if (values.size < minimum) return null
    val half = values.size / 2
    val first = values.take(half)
    val second = values.drop(half)
    if (first.isEmpty() || second.isEmpty()) return null
    return Trend(values.size, first.average(), second.average(), first.size, second.size)
  }

  fun simpleAverage(grades: List<Grade>): Double? {
    val values = grades.mapNotNull { it.averageValue() }
    return values.takeIf { it.isNotEmpty() }?.average()
  }

  fun weightedAverage(grades: List<Grade>): Double? {
    val (sum, weights) = weightedTotals(grades)
    return if (weights > 0.0) sum / weights else null
  }

  fun latestAssessment(grades: List<Grade>): Grade? {
    val date = grades.maxOfOrNull { it.date } ?: return null
    return grades.singleOrNull { it.date == date }
  }

  fun summary(grades: List<Grade>): Summary {
    val latest = latestAssessment(grades)
    val values = grades.mapNotNull { it.averageValue() }
    return Summary(
      count = grades.size,
      counted = values.size,
      simple = values.takeIf { it.isNotEmpty() }?.average(),
      weighted = weightedAverage(grades),
      min = values.minOrNull(),
      max = values.maxOrNull(),
      last = latest?.numericValue,
      lastLabel = latest?.valueLabel?.takeIf(String::isNotBlank) ?: format(latest?.numericValue),
      insufficient = values.count { it < 6.0 },
    )
  }

  /**
   * Il voto che serve al prossimo perche' la media semplice arrivi a [target]. Null senza voti
   * numerici. Puo' uscire dalla scala: sta a chi lo legge dire "non basta un voto solo".
   */
  fun neededForSimple(grades: List<Grade>, target: Double): Double? {
    val values = grades.mapNotNull { it.averageValue() }
    if (values.isEmpty()) return null
    return target * (values.size + 1) - values.sum()
  }

  /** Come [neededForSimple] ma sulla media ponderata, con il prossimo voto di peso [nextWeight]. */
  fun neededForWeighted(grades: List<Grade>, target: Double, nextWeight: Double = 1.0): Double? {
    if (nextWeight <= 0.0) return null
    val (sum, weights) = weightedTotals(grades)
    if (weights <= 0.0) return null
    return (target * (weights + nextWeight) - sum) / nextWeight
  }

  /** Il primo decimo sufficiente. La tolleranza evita uno scatto in più per il solo errore di calcolo. */
  fun suggestedMinimum(value: Double): Double = kotlin.math.ceil(value * 10.0 - 1e-9) / 10.0

  /** Quanti voti da [value] servono, uno dopo l'altro, per portare la media semplice a [target]; null se non ci si arriva in 20. */
  fun countNeeded(grades: List<Grade>, target: Double, value: Double): Int? {
    val values = grades.mapNotNull { it.averageValue() }
    if (values.isEmpty()) return null
    if (value < target) return null
    var sum = values.sum()
    var n = values.size
    for (k in 1..20) {
      sum += value
      n += 1
      if (sum / n >= target - 1e-9) return k
    }
    return null
  }

  /**
   * La media ponderata che si avrebbe aggiungendo ai voti reali quelli ipotetici, ognuno come
   * coppia (valore, peso). Ipotetici con valore o peso non validi (peso <= 0, non finiti) non
   * contano. Null se alla fine non resta nessun voto che pesi.
   */
  fun simulateAverage(grades: List<Grade>, hypothetical: List<Pair<Double, Double>>): Double? {
    var (sum, weights) = weightedTotals(grades)
    hypothetical.forEach { (value, weight) ->
      if (!value.isFinite() || !weight.isFinite() || weight <= 0.0) return@forEach
      sum += value * weight
      weights += weight
    }
    return if (weights > 0.0) sum / weights else null
  }

  /**
   * Di quanto [targetGrade] sposta la media ponderata: media con il voto meno media senza.
   * Se il voto e' gia' tra [grades] (stesso id) lo si toglie per la media "senza"; altrimenti lo si
   * aggiunge per quella "con". Null se il voto non ha valore o peso, o se senza di lui non c'e'
   * nessuna media con cui confrontarlo.
   */
  fun gradeImpact(grades: List<Grade>, targetGrade: Grade): Double? {
    val value = targetGrade.numericValue ?: return null
    if (!value.isFinite() || targetGrade.effectiveWeight() <= 0.0) return null
    val without = grades.filterNot { it.id == targetGrade.id }
    val withGrade = without + targetGrade
    val before = weightedAverage(without) ?: return null
    val after = weightedAverage(withGrade) ?: return null
    return after - before
  }

  fun format(value: Double?): String {
    if (value == null) return "—"
    val text = String.format(Locale.ROOT, "%.2f", value)
    return text.trimEnd('0').trimEnd('.')
  }

  private fun weightedTotals(grades: List<Grade>): Pair<Double, Double> {
    var sum = 0.0
    var weights = 0.0
    grades.forEach { grade ->
      val value = grade.numericValue?.takeIf(Double::isFinite) ?: return@forEach
      val w = grade.effectiveWeight()
      if (w <= 0.0) return@forEach
      sum += value * w
      weights += w
    }
    return sum to weights
  }
}
