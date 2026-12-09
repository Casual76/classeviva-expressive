package dev.antigravity.classevivaexpressive.wear.watchapp

import dev.antigravity.classevivaexpressive.wear.delivery.adb.WatchAdbFound
import dev.antigravity.classevivaexpressive.wear.delivery.adb.WatchAdbRules

/** I campi della prima installazione, come li scrive la persona. */
data class WatchFirstInstallForm(val address: String = "", val code: String = "", val connectPort: String = "") {

  /**
   * L'indirizzo dell'orologio trovato sulla rete da proporre, o null. Si propone e non si scrive da solo: la persona
   * conferma che e' il suo orologio ([useDiscovered]).
   */
  fun suggestion(found: WatchAdbFound): String? {
    val discovered = pairingAddress(found) ?: return null
    return discovered.takeIf { it != address.trim() }
  }

  /** La persona ha scelto l'orologio trovato: indirizzo di abbinamento e, se e' dello stesso host, porta di connessione. */
  fun useDiscovered(found: WatchAdbFound): WatchFirstInstallForm {
    val discovered = pairingAddress(found) ?: return this
    val host = found.pairingHost ?: return this
    return copy(address = discovered, connectPort = WatchAdbRules.connectPortFor(found, host)?.toString().orEmpty())
  }

  /** Dopo un tentativo: tutto da capo. «Accoppia nuovo dispositivo» cambia porta e codice a ogni apertura. */
  fun afterReset(): WatchFirstInstallForm = WatchFirstInstallForm()

  private fun pairingAddress(found: WatchAdbFound): String? {
    val host = found.pairingHost ?: return null
    val port = found.pairingPort ?: return null
    return if (host.contains(':')) "[$host]:$port" else "$host:$port"
  }
}
