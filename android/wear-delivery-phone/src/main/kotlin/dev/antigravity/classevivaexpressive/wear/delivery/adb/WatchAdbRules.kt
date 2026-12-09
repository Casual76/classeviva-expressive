package dev.antigravity.classevivaexpressive.wear.delivery.adb

import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeoutException

/** L'indirizzo del debug wireless dell'orologio: quello che Wear OS mostra sotto «Accoppia nuovo dispositivo». */
public data class WatchAddress(val host: String, val port: Int)

/**
 * Perche' la prima installazione si e' fermata. [WrongCode] e' solo il codice rifiutato: un orologio che non si
 * raggiunge e' [Network], uno che non risponde in tempo [Timeout] (chiedere di riscrivere un codice giusto confonde).
 */
public enum class WatchAdbFailure {
  WrongCode,
  Network,
  Timeout,

  /** Dopo l'abbinamento l'orologio non ha annunciato la porta di connessione. */
  NotFound,

  /** La connessione ADB e' stata rifiutata o si e' chiusa. */
  Refused,

  /** L'APK non si e' potuto preparare (download o verifica). */
  NoApk,

  /** Nessuna build per l'orologio pubblicata. */
  NoRelease,

  /** Sull'orologio c'e' l'app con un'altra firma: va disinstallata prima. */
  SignatureConflict,

  /** Sull'orologio c'e' una versione piu' nuova. */
  Downgrade,

  /** Il sistema dell'orologio non accetta il telefono come installatore di riferimento. */
  UnknownInstaller,

  /** L'abbinamento non e' riuscito per un errore del telefono (la libreria nativa, il TLS): il codice non c'entra. */
  PairingFailed,
  InstallFailed,

  /** Installata, ma senza il permesso di aggiornarsi da sola (`appops`). */
  Permission,
}

/** Le regole della prima installazione via ADB, senza Android ne' rete: provate sulla JVM. */
public object WatchAdbRules {
  private const val MaxDetail = 200
  private const val CauseDepth = 5
  private val Pairing = Regex("^\\d{6}$")
  private val ErrorMarkers = listOf("error", "exception", "unknown operation", "permission denied")

  /** Le frasi con cui libadb dice che lo scambio col codice non e' riuscito (PairingConnectionCtx, 3.0.0). */
  private val WrongCodeMessages = listOf("Could not exchange peer info", "Exchanging message wasn't successful")

  /** `host:porta` o `[ipv6]:porta`, come lo scrive la persona; null se non lo e'. */
  public fun parseAddress(text: String?): WatchAddress? {
    val value = text?.trim().orEmpty()
    if (value.isEmpty()) return null
    val host: String
    val portText: String
    if (value.startsWith("[")) {
      val close = value.indexOf("]:")
      if (close <= 1) return null
      host = value.substring(1, close)
      portText = value.substring(close + 2)
    } else {
      val colon = value.lastIndexOf(':')
      // Senza parentesi un indirizzo con piu' «:» (IPv6) non si sa dove finisce.
      if (colon <= 0 || value.indexOf(':') != colon) return null
      host = value.substring(0, colon)
      portText = value.substring(colon + 1)
    }
    val port = portText.toIntOrNull()?.takeIf { it in 1..65_535 } ?: return null
    if (host.isBlank() || host.any(Char::isWhitespace)) return null
    return WatchAddress(host, port)
  }

  /** La porta di connessione annunciata da [found], se e' dell'host [host] che la persona ha scelto. */
  public fun connectPortFor(found: WatchAdbFound, host: String): Int? =
    found.connectPort?.takeIf { found.connectHost != null && found.connectHost == host }

  /** Il codice di abbinamento: sei cifre. */
  public fun isPairingCode(text: String): Boolean = Pairing.matches(text.trim())

  /**
   * Che guasto e' un abbinamento non riuscito, guardando dentro le eccezioni che lo avvolgono. Il codice e' sbagliato
   * solo quando libadb non riesce a scambiare le informazioni dei due lati (le chiavi SPAKE2 derivate dal codice non
   * coincidono: [WrongCodeMessages]); una libreria nativa che non si carica, il TLS che manca o un errore che non si
   * conosce sono [WatchAdbFailure.PairingFailed], perche' riscrivere il codice non servirebbe.
   */
  public fun pairingFailure(error: Throwable): WatchAdbFailure =
    generateSequence(error) { it.cause }.take(CauseDepth).firstNotNullOfOrNull { cause ->
      when {
        cause is SocketTimeoutException || cause is TimeoutException -> WatchAdbFailure.Timeout
        cause is ConnectException || cause is NoRouteToHostException || cause is UnknownHostException -> WatchAdbFailure.Network
        cause is java.io.IOException && WrongCodeMessages.any { cause.message.orEmpty().contains(it) } -> WatchAdbFailure.WrongCode
        else -> null
      }
    } ?: WatchAdbFailure.PairingFailed

  /** La risposta di `pm install`: null se e' andata. */
  public fun installFailure(output: String): WatchAdbFailure? {
    val text = output.trim()
    return when {
      text.startsWith("Success") -> null
      text.contains("INSTALL_FAILED_UPDATE_INCOMPATIBLE") || text.contains("signatures do not match", ignoreCase = true) ->
        WatchAdbFailure.SignatureConflict
      text.contains("INSTALL_FAILED_VERSION_DOWNGRADE") -> WatchAdbFailure.Downgrade
      text.contains("Unknown installer package", ignoreCase = true) -> WatchAdbFailure.UnknownInstaller
      else -> WatchAdbFailure.InstallFailed
    }
  }

  /**
   * Se un comando della shell e' andato. `exec:` non restituisce il codice d'uscita: `appops set` non stampa niente
   * quando va, `am start` una riga «Starting: …»; tutti e due stampano un errore quando non va.
   */
  public fun shellOk(output: String): Boolean = ErrorMarkers.none { output.contains(it, ignoreCase = true) }

  /** `pm path <pacchetto>` stampa `package:/data/app/…` se c'e'. */
  public fun isInstalled(pmPathOutput: String): Boolean = pmPathOutput.trim().startsWith("package:")

  /** Il dettaglio di un errore per i registri: una riga sola e corta. */
  public fun detail(text: String): String = text.replace(Regex("\\s+"), " ").trim().take(MaxDetail)
}
