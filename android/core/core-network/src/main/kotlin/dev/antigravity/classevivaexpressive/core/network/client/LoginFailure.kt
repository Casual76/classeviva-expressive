package dev.antigravity.classevivaexpressive.core.network.client

import com.google.gson.stream.MalformedJsonException
import java.io.IOException

/** Perche' il login con utente e password non e' riuscito: a chi entra serve sapere quale dei quattro. */
enum class LoginFailureReason { CREDENTIALS_REJECTED, UNREACHABLE, SERVICE_UNAVAILABLE, SEVERAL_PROFILES }

/** Non porta mai il testo del server, che con piu' profili contiene i nomi degli studenti. */
class ClassevivaLoginException(val reason: LoginFailureReason, cause: Throwable? = null) :
  ClassevivaNetworkException("Login Classeviva non riuscito ($reason).", cause)

/** Il motivo di una risposta d'errore del login, o null se il codice non ne dice uno dei quattro. */
internal fun loginFailureReason(code: Int, payload: String): LoginFailureReason? = when {
  payload.contains("\"choices\"") -> LoginFailureReason.SEVERAL_PROFILES
  isPasswordRejected(code, payload) -> LoginFailureReason.CREDENTIALS_REJECTED
  code == 429 || code >= 500 -> LoginFailureReason.SERVICE_UNAVAILABLE
  else -> null
}

/** Il login che non ha dato una risposta leggibile: una pagina di cortesia al posto dei dati non e' un problema di rete. */
internal fun loginFailureReason(error: Throwable): LoginFailureReason =
  if (error is IOException && error !is MalformedJsonException) LoginFailureReason.UNREACHABLE
  else LoginFailureReason.SERVICE_UNAVAILABLE
