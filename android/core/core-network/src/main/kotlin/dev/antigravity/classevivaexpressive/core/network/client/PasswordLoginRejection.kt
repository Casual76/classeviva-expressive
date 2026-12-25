package dev.antigravity.classevivaexpressive.core.network.client

/** I 422 del login che parlano d'altro, scritti come li confronta [isPasswordRejected]. */
private val OtherLoginCauses = listOf("school year not started", "invalid payload", "\"choices\"")

/**
 * Se una risposta d'errore dell'indirizzo di login con utente e password vuol dire «credenziali rifiutate».
 *
 * Classeviva risponde 422 a una password che non vale. Solo al login, pero': sui dati lo stesso codice dice altro, per
 * esempio che l'anno scolastico non e' ancora aperto. Se il [payload] nomina chiaramente un'altra causa, non e' un rifiuto.
 */
internal fun isPasswordRejected(code: Int, payload: String): Boolean = when {
  code == 401 -> true
  // Una pagina web (un filtro di rete, la manutenzione) non e' il registro che risponde.
  payload.trimStart().startsWith("<") -> false
  code == 403 -> true
  code == 422 -> payload.lowercase().replace('_', ' ').replace('-', ' ').let { text -> OtherLoginCauses.none(text::contains) }
  else -> false
}
