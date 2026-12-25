package dev.antigravity.classevivaexpressive

import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaLoginException
import dev.antigravity.classevivaexpressive.core.network.client.LoginFailureReason

/** Le due cose che chi non riesce a entrare non puo' sapere da solo, nella pagina d'accesso e in «Aggiorna l'accesso». */
internal const val LoginMethodsNote =
  "Molte scuole hanno disattivato username e password: se non funzionano più, gli studenti possono entrare con la CIE. L’accesso con SPID non è ancora supportato."

/** Che cosa dire quando l'accesso con username e password non riesce. */
internal fun loginErrorMessage(error: Throwable): String = when ((error as? ClassevivaLoginException)?.reason) {
  LoginFailureReason.CREDENTIALS_REJECTED ->
    "Classeviva non ha accettato username e password. Controllali. Se la scuola li ha disattivati, gli studenti possono entrare con la CIE."
  LoginFailureReason.UNREACHABLE -> "Non riesco a raggiungere Classeviva. Controlla la connessione e riprova."
  LoginFailureReason.SERVICE_UNAVAILABLE ->
    "Classeviva non è disponibile in questo momento: non dipende dalle tue credenziali. Riprova tra qualche minuto."
  LoginFailureReason.SEVERAL_PROFILES ->
    "A queste credenziali sono collegati più profili. Entra con il codice personale, quello che inizia per S (studente) o per G (genitore)."
  null -> when (val message = error.message) {
    "Per cambiare studente, esci prima dall'account corrente.",
    "Impossibile leggere o salvare l'accesso protetto. Riprova." -> message
    else -> "Accesso non riuscito. Riprova tra qualche minuto."
  }
}
