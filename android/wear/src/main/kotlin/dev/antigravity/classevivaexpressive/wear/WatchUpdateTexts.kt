package dev.antigravity.classevivaexpressive.wear

import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallPhase
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallStatus

/** Una riga dell'aggiornamento sull'orologio: titolo, riga sotto e se il tocco fa qualcosa. */
data class WatchUpdateLine(val title: String, val subtitle: String, val actionable: Boolean)

/**
 * Le parole dell'aggiornamento dell'app orologio, per la Home e per le notifiche. Corte: lo schermo e' piccolo. Il
 * motivo di un errore e' detto per quello che la persona puo' fare.
 */
object WatchUpdateTexts {

  /** La riga per [status], o null se non c'e' niente da dire (nessuna consegna, o gia' finita). */
  fun line(status: WatchInstallStatus?, canRetry: Boolean): WatchUpdateLine? {
    status ?: return null
    val version = status.versionName.ifBlank { null }
    return when (status.phase) {
      WatchInstallPhase.Accept, WatchInstallPhase.Receiving -> WatchUpdateLine(
        title = "Ricevo l'aggiornamento",
        subtitle = listOfNotNull(version, percent(status)).joinToString(" · ").ifBlank { "Dal telefono" },
        actionable = false,
      )
      WatchInstallPhase.Installing -> WatchUpdateLine("Installo l'aggiornamento", version ?: "Un momento", actionable = false)
      WatchInstallPhase.AwaitingConfirmation -> WatchUpdateLine(
        title = "Aggiornamento pronto",
        subtitle = "Tocca per installare" + (version?.let { " la $it" } ?: ""),
        actionable = true,
      )
      WatchInstallPhase.Failed -> WatchUpdateLine(
        title = "Aggiornamento non riuscito",
        subtitle = reason(status.reason) + if (canRetry) " Tocca per riprovare." else "",
        actionable = canRetry,
      )
      else -> null
    }
  }

  /** Il motivo di un errore, in una frase breve. */
  fun reason(token: String?): String = when (token) {
    "install-permission" -> "Manca il permesso: reinstalla l'app dal telefono."
    "install-conflict" -> "C'è un'altra versione firmata diversamente: disinstallala."
    "install-storage" -> "Spazio esaurito sull'orologio."
    "install-aborted" -> "Installazione annullata."
    "install-blocked" -> "Installazione bloccata dal sistema."
    "install-incompatible" -> "Versione non compatibile con l'orologio."
    "install-interrupted" -> "Installazione interrotta."
    "install-invalid" -> "Il file non è un'app valida per l'orologio."
    "install" -> "Installazione non riuscita."
    "transfer-interrupted", "transfer-timeout", "receive" -> "Trasferimento dal telefono interrotto."
    "offer-expired" -> "Il telefono non ha mandato il file in tempo."
    "checksum", "invalid-size" -> "Il file arrivato è danneggiato."
    "wrong-signature" -> "Il file non è firmato come l'app."
    "older" -> "L'orologio ha già una versione più nuova."
    "not-a-watch-apk", "wrong-package", "wrong-version", "not-an-apk", "missing-checksum" -> "Il file non è l'app per l'orologio."
    "confirmation-unavailable" -> "Conferma non disponibile."
    else -> "Errore imprevisto."
  }

  private fun percent(status: WatchInstallStatus): String? =
    if (status.phase == WatchInstallPhase.Receiving && status.progress > 0f) "${(status.progress.coerceIn(0f, 1f) * 100).toInt()}%" else null
}
