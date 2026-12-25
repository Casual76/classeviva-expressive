package dev.antigravity.classevivaexpressive.feature.grades

import dev.antigravity.classevivaexpressive.core.domain.math.GradeMath
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AverageMethodNoteTest {
  private fun grade(id: String, subject: String, value: Double?, weight: Double? = null) = Grade(
    id = id, subject = subject, valueLabel = "$value", numericValue = value, date = "2026-11-10", type = "Orale", weight = weight,
  )

  private val maths = listOf(grade("m1", "Matematica", 6.0), grade("m2", "Matematica", 6.5), grade("m3", "Matematica", 7.0))

  @Test fun aSubjectWithFewGradesCountsAsMuchAsTheOthers() {
    val grades = maths + grade("s1", "Storia", 9.0)
    assertEquals("7,75", calculateOverallAverage(grades)!!.format2())
    assertEquals("Ogni materia conta una volta. Con tutti i voti insieme sarebbe 7,13.", averageMethodNote(grades))
  }

  @Test fun theWeightsOfTheRegisterAreSaid() {
    val grades = maths + grade("s1", "Storia", 9.0, weight = 50.0)
    assertEquals("7,75", calculateOverallAverage(grades)!!.format2())
    // Senza pesi sarebbe 7,13: chi rifa' il conto deve sapere che qui il 9 vale la meta'.
    assertEquals(
      "Ogni materia conta una volta. Con tutti i voti insieme, ognuno col suo peso, sarebbe 6,86.",
      averageMethodNote(grades),
    )
  }

  /** Un voto «Non fa media» o senza numero non e' nel conto, e non basta a dire che i pesi sono diversi. */
  @Test fun aGradeThatDoesNotCountIsNotSaidToCount() {
    val counted = maths + grade("s1", "Storia", 9.0)
    val note = "Ogni materia conta una volta. Con tutti i voti che fanno media sarebbe 7,13."
    assertEquals("voto blu", note, averageMethodNote(counted + grade("b1", "Storia", 4.0, weight = 0.0)))
    assertEquals("senza numero", note, averageMethodNote(counted + grade("n1", "Storia", null)))
    assertEquals("numero illeggibile", note, averageMethodNote(counted + grade("x1", "Storia", Double.NaN)))
    assertEquals(
      "Ogni materia conta una volta. Con tutti i voti che fanno media, ognuno col suo peso, sarebbe 6,86.",
      averageMethodNote(maths + grade("s1", "Storia", 9.0, weight = 50.0) + grade("b1", "Storia", 4.0, weight = 0.0)),
    )
  }

  /** Se senza i pesi si leggerebbe un altro numero, i pesi si dicono anche quando la differenza e' di pochi millesimi. */
  @Test fun aTinyDifferenceMadeByTheWeightsIsSaid() {
    val grades = listOf(grade("m1", "Matematica", 5.0, weight = 90.0), grade("m2", "Matematica", 5.25), grade("s1", "Storia", 5.0))
    assertEquals("5,08", GradeMath.simpleAverage(grades)!!.format2())
    assertEquals("Ogni materia conta una volta. Con tutti i voti insieme, ognuno col suo peso, sarebbe 5,09.", averageMethodNote(grades))
  }

  @Test fun thereIsNothingToExplainWhenTheTwoAveragesReadTheSame() {
    assertNull("una materia sola", averageMethodNote(maths))
    assertNull("un voto per materia", averageMethodNote(listOf(grade("m1", "Matematica", 6.0), grade("s1", "Storia", 9.0))))
    assertNull("solo giudizi", averageMethodNote(listOf(grade("r1", "Religione", null), grade("s1", "Storia", null))))
    assertNull(averageMethodNote(emptyList()))
  }
}
