package dev.antigravity.classevivaexpressive.core.domain.model

/**
 * Il giudizio a parole del punteggio, uno solo per tutta l'app. I calcoli già salvati portano con sé
 * le parole di una volta («Elite», «Solido»): si mostra questo, ricavato dal numero.
 */
fun studentScoreQuality(score: Double): String = when {
  score >= 85.0 -> "Eccellente"
  score >= 70.0 -> "Molto buono"
  score >= 55.0 -> "Buono"
  score >= 40.0 -> "Discreto"
  else -> "Da migliorare"
}
