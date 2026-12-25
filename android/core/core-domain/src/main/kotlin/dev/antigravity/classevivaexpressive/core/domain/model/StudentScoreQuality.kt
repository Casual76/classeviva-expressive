package dev.antigravity.classevivaexpressive.core.domain.model

/**
 * Il giudizio a parole del punteggio, uno solo per tutta l'app. I calcoli già salvati portano con sé
 * le parole di una volta («Elite», «Solido»): si mostra questo, ricavato dal numero **che si legge**, cioè
 * arrotondato: 69,9 e 70 si scrivono tutti e due 70 e non possono avere due giudizi.
 */
fun studentScoreQuality(score: Double): String = when (Math.round(score)) {
  in 85L..Long.MAX_VALUE -> "Eccellente"
  in 70L..84L -> "Molto buono"
  in 55L..69L -> "Buono"
  in 40L..54L -> "Discreto"
  else -> "Da migliorare"
}
