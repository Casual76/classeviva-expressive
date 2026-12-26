package dev.antigravity.classevivaexpressive.core.assistant.math

import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.overallGradeAverage
import dev.antigravity.classevivaexpressive.core.domain.model.subjectGradeAverage
import dev.antigravity.classevivaexpressive.core.domain.math.GradeMath as DomainGradeMath

/**
 * La matematica dei voti di Aria. Vive in `core-domain` ([DomainGradeMath]) perche' la usano anche
 * le schermate; questo oggetto resta solo perche' gli strumenti di Aria la chiamano da qui.
 */
object GradeMath {

  /** La media generale di Home, Voti, Andamento e orologio: uno strumento che dice «come nell'app» usa questa. */
  fun overallAverage(grades: List<Grade>): Double? = overallGradeAverage(grades)

  /** La media di una materia come la mostra l'app, coi pesi dei voti. */
  fun subjectAverage(grades: List<Grade>): Double? = subjectGradeAverage(grades)

  fun trend(grades: List<Grade>, minimum: Int = 4): DomainGradeMath.Trend? = DomainGradeMath.trend(grades, minimum)

  fun simpleAverage(grades: List<Grade>): Double? = DomainGradeMath.simpleAverage(grades)

  fun weightedAverage(grades: List<Grade>): Double? = DomainGradeMath.weightedAverage(grades)

  fun summary(grades: List<Grade>): DomainGradeMath.Summary = DomainGradeMath.summary(grades)

  fun neededForSimple(grades: List<Grade>, target: Double): Double? = DomainGradeMath.neededForSimple(grades, target)

  fun neededForWeighted(grades: List<Grade>, target: Double, nextWeight: Double = 1.0): Double? =
    DomainGradeMath.neededForWeighted(grades, target, nextWeight)

  fun countNeeded(grades: List<Grade>, target: Double, value: Double): Int? = DomainGradeMath.countNeeded(grades, target, value)

  /** Come [countNeeded], ma sulla media dell'app: coi pesi dei voti, e con quelli ipotetici di peso [weight]. */
  fun countNeededWeighted(grades: List<Grade>, target: Double, value: Double, weight: Double = 1.0): Int? {
    if (value < target || weight <= 0.0) return null
    return (1..20).firstOrNull { count ->
      simulateAverage(grades, List(count) { value to weight })?.let { it >= target - 1e-9 } == true
    }
  }

  fun simulateAverage(grades: List<Grade>, hypothetical: List<Pair<Double, Double>>): Double? =
    DomainGradeMath.simulateAverage(grades, hypothetical)

  fun gradeImpact(grades: List<Grade>, targetGrade: Grade): Double? = DomainGradeMath.gradeImpact(grades, targetGrade)

  /** Fuori scala si spiega il calcolo, senza proporre quel voto. */
  fun formatMinimum(value: Double?): String = format(value?.let {
    if (it > 10.0 + 1e-9) it else DomainGradeMath.suggestedMinimum(it)
  })

  fun format(value: Double?): String = DomainGradeMath.format(value)
}
