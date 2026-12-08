package dev.antigravity.classevivaexpressive.core.assistant.math

import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.math.GradeMath as DomainGradeMath

/**
 * La matematica dei voti di Aria. Vive in `core-domain` ([DomainGradeMath]) perche' la usano anche
 * le schermate; questo oggetto resta solo perche' gli strumenti di Aria la chiamano da qui.
 */
object GradeMath {

  fun trend(grades: List<Grade>, minimum: Int = 4): DomainGradeMath.Trend? = DomainGradeMath.trend(grades, minimum)

  fun simpleAverage(grades: List<Grade>): Double? = DomainGradeMath.simpleAverage(grades)

  fun weightedAverage(grades: List<Grade>): Double? = DomainGradeMath.weightedAverage(grades)

  fun summary(grades: List<Grade>): DomainGradeMath.Summary = DomainGradeMath.summary(grades)

  fun neededForSimple(grades: List<Grade>, target: Double): Double? = DomainGradeMath.neededForSimple(grades, target)

  fun neededForWeighted(grades: List<Grade>, target: Double, nextWeight: Double = 1.0): Double? =
    DomainGradeMath.neededForWeighted(grades, target, nextWeight)

  fun countNeeded(grades: List<Grade>, target: Double, value: Double): Int? = DomainGradeMath.countNeeded(grades, target, value)

  fun simulateAverage(grades: List<Grade>, hypothetical: List<Pair<Double, Double>>): Double? =
    DomainGradeMath.simulateAverage(grades, hypothetical)

  fun gradeImpact(grades: List<Grade>, targetGrade: Grade): Double? = DomainGradeMath.gradeImpact(grades, targetGrade)

  fun format(value: Double?): String = DomainGradeMath.format(value)
}
