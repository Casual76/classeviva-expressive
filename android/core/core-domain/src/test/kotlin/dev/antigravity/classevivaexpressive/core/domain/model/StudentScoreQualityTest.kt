package dev.antigravity.classevivaexpressive.core.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class StudentScoreQualityTest {
  @Test
  fun everyScoreHasOneWord() {
    val words = mapOf(
      100.0 to "Eccellente", 85.0 to "Eccellente", 84.4 to "Molto buono", 70.0 to "Molto buono", 69.4 to "Buono",
      55.0 to "Buono", 54.4 to "Discreto", 40.0 to "Discreto", 39.4 to "Da migliorare", 0.0 to "Da migliorare",
    )
    words.forEach { (score, word) -> assertEquals("$score", word, studentScoreQuality(score)) }
  }

  /** La pagina scrive il numero intero: due punteggi scritti 70 non hanno due giudizi. */
  @Test
  fun theWordFollowsTheNumberThatIsShown() {
    for (threshold in listOf(85, 70, 55, 40)) {
      assertEquals(studentScoreQuality(threshold.toDouble()), studentScoreQuality(threshold - 0.5))
      assertEquals(studentScoreQuality(threshold - 1.0), studentScoreQuality(threshold - 0.6))
    }
  }
}
