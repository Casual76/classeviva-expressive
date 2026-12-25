package dev.antigravity.classevivaexpressive.core.domain.math

import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GradeMathTest {

  private fun grade(value: Double?, weight: Double? = null, id: String = "$value-$weight", date: String = "2026-03-01") =
    Grade(id = id, subject = "MATEMATICA", valueLabel = value?.toString() ?: "N.C.", numericValue = value, date = date, type = "Scritto", weight = weight)

  @Test
  fun `simulateAverage aggiunge i voti ipotetici con il loro peso`() {
    val grades = listOf(grade(6.0, 1.0), grade(8.0, 1.0))
    // (6 + 8 + 10*2) / 4 = 8.5
    assertEquals(8.5, GradeMath.simulateAverage(grades, listOf(10.0 to 2.0))!!, 1e-9)
    // senza ipotetici e' la ponderata reale
    assertEquals(7.0, GradeMath.simulateAverage(grades, emptyList())!!, 1e-9)
  }

  @Test
  fun `simulateAverage ignora ipotetici non validi e senza voti risponde null`() {
    val grades = listOf(grade(6.0, 1.0))
    assertEquals(6.0, GradeMath.simulateAverage(grades, listOf(10.0 to 0.0, Double.NaN to 1.0, 9.0 to -1.0))!!, 1e-9)
    assertNull(GradeMath.simulateAverage(emptyList(), emptyList()))
    val malformed = grades + grade(Double.POSITIVE_INFINITY)
    assertEquals(6.0, GradeMath.weightedAverage(malformed)!!, 1e-9)
    assertEquals(7.0, GradeMath.simulateAverage(malformed, listOf(8.0 to 1.0))!!, 1e-9)
    assertEquals(9.0, GradeMath.simulateAverage(emptyList(), listOf(9.0 to 1.0))!!, 1e-9)
    // le percentuali del registro diventano frazioni anche nella base: (4*0.5 + 8*1) / 1.5
    assertEquals(10.0 / 1.5, GradeMath.simulateAverage(listOf(grade(4.0, 50.0)), listOf(8.0 to 1.0))!!, 1e-9)
  }

  @Test
  fun `gradeImpact misura di quanto un voto gia' presente sposta la media`() {
    val low = grade(4.0, 1.0, id = "low")
    val grades = listOf(grade(8.0, 1.0, id = "a"), grade(8.0, 1.0, id = "b"), low)
    // senza: 8, con: 20/3 -> impatto -4/3
    assertEquals(20.0 / 3.0 - 8.0, GradeMath.gradeImpact(grades, low)!!, 1e-9)
  }

  @Test
  fun `gradeImpact su un voto nuovo lo aggiunge, e senza confronto risponde null`() {
    val grades = listOf(grade(6.0, 1.0, id = "a"))
    // con un 9 di peso 2: (6 + 18) / 3 = 8 -> +2
    assertEquals(2.0, GradeMath.gradeImpact(grades, grade(9.0, 2.0, id = "new"))!!, 1e-9)
    // unico voto: senza di lui non c'e' media
    assertNull(GradeMath.gradeImpact(grades, grades.single()))
    // voto senza valore o di peso zero
    assertNull(GradeMath.gradeImpact(grades, grade(null, id = "nc")))
    assertNull(GradeMath.gradeImpact(grades, grade(9.0, 0.0, id = "zero")))
  }

  @Test
  fun `countNeeded conta i voti uguali che servono per l'obiettivo`() {
    val grades = listOf(grade(5.0), grade(6.0))
    assertEquals(2, GradeMath.countNeeded(grades, 7.0, 9.0))
    assertEquals(1, GradeMath.countNeeded(grades, 6.0, 7.0))
    // voto sotto l'obiettivo: non ci si arriva mai
    assertNull(GradeMath.countNeeded(grades, 9.0, 8.0))
    assertNull(GradeMath.countNeeded(listOf(grade(null)), 6.0, 8.0))
    // serve piu' di 20 voti
    assertNull(GradeMath.countNeeded(List(30) { grade(2.0, id = "g$it") }, 9.9, 10.0))
  }

  @Test
  fun `neededForWeighted tiene conto del peso del prossimo voto`() {
    // (7*3 - 6) / 2 = 7.5
    assertEquals(7.5, GradeMath.neededForWeighted(listOf(grade(6.0, 1.0)), 7.0, 2.0)!!, 1e-9)
    // peso di default 1: (7*2 - 6) / 1 = 8
    assertEquals(8.0, GradeMath.neededForWeighted(listOf(grade(6.0, 1.0)), 7.0)!!, 1e-9)
    assertNull(GradeMath.neededForWeighted(listOf(grade(6.0, 1.0)), 7.0, 0.0))
    assertNull(GradeMath.neededForWeighted(listOf(grade(6.0, 0.0)), 7.0))
    assertNull(GradeMath.neededForWeighted(emptyList(), 7.0))
  }

  @Test
  fun `l'andamento e il formato restano quelli di Aria`() {
    val grades = listOf(
      grade(5.0, date = "2025-10-01", id = "1"), grade(5.0, date = "2025-11-01", id = "2"),
      grade(7.0, date = "2026-03-01", id = "3"), grade(9.0, date = "2026-04-01", id = "4"),
    )
    assertEquals(3.0, GradeMath.trend(grades)!!.delta, 1e-9)
    assertNull(GradeMath.trend(grades.take(3)))
    assertEquals("7.5", GradeMath.format(7.5))
    assertEquals("7", GradeMath.format(7.0))
    assertEquals("—", GradeMath.format(null))
  }

  @Test
  fun `un voto che non fa media resta fuori da ogni conto`() {
    val blue = grade(2.0, 100.0, id = "blu", date = "2026-05-01").copy(color = "blue")
    val grades = listOf(
      grade(5.0, 1.0, id = "1", date = "2026-01-01"), grade(7.0, 1.0, id = "2", date = "2026-02-01"),
      grade(3.0, 0.0, id = "peso zero", date = "2026-02-02"),
      grade(3.0, 1.0, id = "annullato", date = "2026-02-03").copy(color = "red+canceled"),
      grade(8.0, 1.0, id = "3", date = "2026-03-01"), grade(8.0, 1.0, id = "4", date = "2026-04-01"), blue,
    )
    val summary = GradeMath.summary(grades)
    assertEquals(7, summary.count)
    assertEquals(4, summary.counted)
    assertEquals(7.0, summary.simple!!, 1e-9)
    assertEquals(7.0, GradeMath.simpleAverage(grades)!!, 1e-9)
    assertEquals(7.0, summary.weighted!!, 1e-9)
    assertEquals(5.0, summary.min!!, 1e-9)
    assertEquals(1, summary.insufficient)
    // l'ultimo preso resta quello, anche se non fa media
    assertEquals(2.0, summary.last!!, 1e-9)

    val trend = GradeMath.trend(grades)!!
    assertEquals(4, trend.counted)
    assertEquals(2.0, trend.delta, 1e-9)
    // (8 * 5) - 28 = 12
    assertEquals(12.0, GradeMath.neededForSimple(grades, 8.0)!!, 1e-9)
    assertEquals(12.0, GradeMath.neededForWeighted(grades, 8.0)!!, 1e-9)
    assertEquals(2, GradeMath.countNeeded(grades, 8.0, 10.0))
    assertEquals(7.0, GradeMath.simulateAverage(grades, listOf(7.0 to 1.0))!!, 1e-9)
    assertNull(GradeMath.gradeImpact(grades, blue))
    assertNull(GradeMath.simpleAverage(listOf(blue)))
  }
}
