package dev.antigravity.classevivaexpressive.core.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class StudentScoreQualityTest {
  @Test
  fun everyScoreHasOneWord() {
    val words = mapOf(
      100.0 to "Eccellente", 85.0 to "Eccellente", 84.9 to "Molto buono", 70.0 to "Molto buono", 69.9 to "Buono",
      55.0 to "Buono", 54.9 to "Discreto", 40.0 to "Discreto", 39.9 to "Da migliorare", 0.0 to "Da migliorare",
    )
    words.forEach { (score, word) -> assertEquals("$score", word, studentScoreQuality(score)) }
  }
}
