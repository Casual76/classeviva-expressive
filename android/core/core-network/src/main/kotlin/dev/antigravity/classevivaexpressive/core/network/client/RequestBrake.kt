package dev.antigravity.classevivaexpressive.core.network.client

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asContextElement
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.Response

internal const val TooManyRequestsCode = 429

/** ClasseViva chiede di rallentare. [retryAfterMillis] e' l'attesa che chiede, null se non la dice. */
class ClassevivaRateLimitedException(
  val retryAfterMillis: Long? = null,
  cause: Throwable? = null,
) : ClassevivaTooManyRequestsException("ClasseViva riceve troppe richieste, riprova tra ${waitLabel(retryAfterMillis)}.", cause)

private class RequestBrake {
  @Volatile var stoppedBy: ClassevivaRateLimitedException? = null
}

private val currentBrake = ThreadLocal<RequestBrake>()

/**
 * Un giro di aggiornamento: dal primo 429 in poi le richieste che restano, ripieghi compresi, falliscono prima di
 * partire. Quelle fuori da un giro (una circolare che si apre, un allegato) non ne sanno niente.
 */
suspend fun <T> withRequestBrake(block: suspend () -> T): T =
  withContext(currentBrake.asContextElement(RequestBrake())) { block() }

/** Anche fuori da un giro, il primo 429 dell'accesso al portale deve fermare i ripieghi. */
internal suspend fun <T> checkingPortalLimit(block: suspend () -> T): T =
  withContext(currentBrake.asContextElement(currentBrake.get() ?: RequestBrake())) {
    try {
      block().also { ensureRequestsAllowed() }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (error: Exception) {
      throw requestsStoppedBy() ?: error
    }
  }

/** Il 429 che ha fermato il giro in corso, se c'e' stato. */
fun requestsStoppedBy(): ClassevivaRateLimitedException? = currentBrake.get()?.stoppedBy

internal fun ensureRequestsAllowed() {
  requestsStoppedBy()?.let { throw it }
}

/** Il 429 appena ricevuto, che da qui ferma anche il resto del giro. */
internal fun rateLimited(header: (String) -> String?, cause: Throwable? = null): ClassevivaRateLimitedException {
  val error = ClassevivaRateLimitedException(
    retryAfterMillis(header("Retry-After"), header("Date"), System.currentTimeMillis()),
    cause,
  )
  return rememberLimit(error)
}

internal fun rememberLimit(error: ClassevivaRateLimitedException): ClassevivaRateLimitedException {
  currentBrake.get()?.let { brake -> if (brake.stoppedBy == null) brake.stoppedBy = error }
  return error
}

/** Il rinnovo è sincrono sul filo di OkHttp. Riporta il suo 429 alla coroutine al posto del 401 iniziale. */
internal fun <T> checkingRenewalLimit(block: () -> T): T {
  val previous = currentBrake.get()
  if (previous == null) currentBrake.set(RequestBrake())
  try {
    ensureRequestsAllowed()
    val result = block()
    ensureRequestsAllowed()
    return result
  } finally {
    if (previous == null) currentBrake.remove()
  }
}

/** Lo stesso freno per il portale, che le richieste le fa sul filo di chi le chiede. */
internal object RequestBrakeInterceptor : Interceptor {
  override fun intercept(chain: Interceptor.Chain): Response {
    ensureRequestsAllowed()
    return chain.proceed(chain.request()).also { response ->
      if (response.code == TooManyRequestsCode) rateLimited({ response.header(it) })
    }
  }
}

/** `Retry-After` in secondi o come data. La data si misura sull'orologio del server, quello del telefono puo' sbagliare. */
internal fun retryAfterMillis(value: String?, serverDate: String?, nowEpochMillis: Long): Long? {
  val text = value?.trim()?.takeIf(String::isNotEmpty) ?: return null
  text.toLongOrNull()?.let { seconds ->
    return seconds.takeIf { it >= 0 }?.coerceAtMost(Long.MAX_VALUE / 1_000L)?.times(1_000L)
  }
  val until = httpDateMillis(text) ?: return null
  return (until - (httpDateMillis(serverDate) ?: nowEpochMillis)).coerceAtLeast(0L)
}

private fun httpDateMillis(value: String?): Long? = value?.let { text ->
  runCatching { ZonedDateTime.parse(text.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() }.getOrNull()
}

private fun waitLabel(millis: Long?): String {
  val minutes = ((millis ?: return "qualche minuto").coerceIn(0L, 6L * 3_600_000L) + 59_999L) / 60_000L
  return when {
    minutes <= 1L -> "un minuto"
    minutes < 60L -> "$minutes minuti"
    minutes == 60L -> "un'ora"
    else -> "${(minutes + 59L) / 60L} ore"
  }
}
