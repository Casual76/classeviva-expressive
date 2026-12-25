package dev.antigravity.classevivaexpressive.core.assistant.math

import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GradeMathTest {

  private fun grade(value: Double?, weight: Double? = null, date: String = "2026-03-01", label: String = value?.toString() ?: "N.C.") =
    Grade(id = "$value-$weight-$date", subject = "MATEMATICA", valueLabel = label, numericValue = value, date = date, type = "Scritto", weight = weight)

  @Test
  fun `la media semplice e' quella dell'app e ignora i voti senza valore`() {
    val grades = listOf(grade(6.0), grade(8.0), grade(null), grade(7.0))
    assertEquals(7.0, GradeMath.simpleAverage(grades)!!, 1e-9)
    assertNull(GradeMath.simpleAverage(listOf(grade(null))))
  }

  @Test
  fun `la ponderata usa il peso, peso zero non conta, percentuali diventano frazioni`() {
    val grades = listOf(grade(6.0, 1.0), grade(8.0, 0.5), grade(10.0, 0.0), grade(4.0, 50.0))
    // (6*1 + 8*0.5 + 4*0.5) / 2 = 12 / 2 = 6
    assertEquals(6.0, GradeMath.weightedAverage(grades)!!, 1e-9)
    val summary = GradeMath.summary(grades)
    assertEquals(4, summary.count)
    // il 10 di peso zero non fa media nemmeno in quella semplice: (6 + 8 + 4) / 3
    assertEquals(3, summary.counted)
    assertEquals(6.0, summary.simple!!, 1e-9)
    assertEquals(1, summary.insufficient)
    // (6*1 + 9*0.5) / 1.5 = 7 contro (6 + 9) / 2 = 7.5
    assertTrue(GradeMath.summary(listOf(grade(6.0, 1.0), grade(9.0, 0.5))).weightedDiffers)
  }

  @Test
  fun `il voto che serve per arrivare a una media si calcola, e si dice quando non basta uno`() {
    val grades = listOf(grade(5.0), grade(6.0))
    // media 5.5; per arrivare a 6 con un terzo voto: 6*3 - 11 = 7
    assertEquals(7.0, GradeMath.neededForSimple(grades, 6.0)!!, 1e-9)
    // per arrivare a 8: 8*3 - 11 = 13 -> non basta un voto
    assertEquals(13.0, GradeMath.neededForSimple(grades, 8.0)!!, 1e-9)
    assertEquals(2, GradeMath.countNeeded(grades, 7.0, 9.0))
    assertNull(GradeMath.countNeeded(grades, 9.0, 8.0))
    assertNull(GradeMath.neededForSimple(listOf(grade(null)), 6.0))
    // ponderata: voti (6, peso 1), obiettivo 7 con prossimo di peso 2: (7*3 - 6)/2 = 7.5
    assertEquals(7.5, GradeMath.neededForWeighted(listOf(grade(6.0, 1.0)), 7.0, 2.0)!!, 1e-9)
  }

  @Test
  fun `l'andamento confronta la prima meta' dell'anno con la seconda`() {
    val grades = listOf(
      grade(5.0, date = "2025-10-01"), grade(5.0, date = "2025-11-01"),
      grade(7.0, date = "2026-03-01"), grade(9.0, date = "2026-04-01"),
    )
    val trend = GradeMath.trend(grades)!!
    assertEquals(4, trend.counted)
    assertEquals(5.0, trend.first, 1e-9)
    assertEquals(8.0, trend.second, 1e-9)
    assertEquals(3.0, trend.delta, 1e-9)
    // con un numero dispari il voto di mezzo sta nella seconda meta'
    val odd = GradeMath.trend(grades + grade(9.0, date = "2026-05-01"), minimum = 4)!!
    assertEquals(2, odd.firstCount)
    assertEquals(3, odd.secondCount)
    // pochi voti: non si dice niente, invece di dire una cosa a caso
    assertNull(GradeMath.trend(listOf(grade(4.0), grade(9.0))))
    assertNull(GradeMath.trend(listOf(grade(null), grade(null), grade(6.0), grade(7.0), grade(8.0))))
  }

  @Test
  fun `i numeri si scrivono senza zeri inutili`() {
    assertEquals("7", GradeMath.format(7.0))
    assertEquals("7.5", GradeMath.format(7.5))
    assertEquals("6.33", GradeMath.format(6.3333))
    assertEquals("—", GradeMath.format(null))
  }

  @Test
  fun `le simulazioni passano alla matematica di core-domain`() {
    val grades = listOf(grade(6.0, 1.0, date = "2026-01-01"), grade(8.0, 1.0, date = "2026-02-01"))
    assertEquals(8.5, GradeMath.simulateAverage(grades, listOf(10.0 to 2.0))!!, 1e-9)
    // il 6 abbassa la media di 1: senza e' 8, con e' 7
    assertEquals(-1.0, GradeMath.gradeImpact(grades, grades.first())!!, 1e-9)
  }
}
