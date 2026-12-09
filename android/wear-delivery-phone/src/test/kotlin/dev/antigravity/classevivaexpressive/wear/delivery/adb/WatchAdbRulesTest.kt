package dev.antigravity.classevivaexpressive.wear.delivery.adb

import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchAdbRulesTest {

  @Test
  fun `un indirizzo IP con porta si legge, anche con spazi e IPv6`() {
    assertEquals(WatchAddress("192.168.1.40", 37145), WatchAdbRules.parseAddress(" 192.168.1.40:37145 "))
    assertEquals(WatchAddress("fe80::1", 5555), WatchAdbRules.parseAddress("[fe80::1]:5555"))
    assertNull(WatchAdbRules.parseAddress("192.168.1.40"))
    assertNull(WatchAdbRules.parseAddress("192.168.1.40:abc"))
    assertNull(WatchAdbRules.parseAddress(":5555"))
    assertNull(WatchAdbRules.parseAddress("host:70000"))
    assertNull(WatchAdbRules.parseAddress(""))
  }

  @Test
  fun `il codice di abbinamento e' di sei cifre`() {
    assertEquals(true, WatchAdbRules.isPairingCode("123456"))
    assertEquals(true, WatchAdbRules.isPairingCode(" 123456 "))
    assertEquals(false, WatchAdbRules.isPairingCode("12345"))
    assertEquals(false, WatchAdbRules.isPairingCode("12345a"))
  }

  @Test
  fun `un abbinamento non riuscito per la rete non e' un codice sbagliato`() {
    assertEquals(WatchAdbFailure.Timeout, WatchAdbRules.pairingFailure(IOException("x", SocketTimeoutException())))
    assertEquals(WatchAdbFailure.Network, WatchAdbRules.pairingFailure(ConnectException()))
    assertEquals(WatchAdbFailure.Network, WatchAdbRules.pairingFailure(RuntimeException(NoRouteToHostException())))
  }

  @Test
  fun `solo il rifiuto vero del codice e' un codice sbagliato`() {
    // Le chiavi SPAKE2 non coincidono: libadb non riesce a scambiare le informazioni dei due lati.
    assertEquals(WatchAdbFailure.WrongCode, WatchAdbRules.pairingFailure(IOException("Could not exchange peer info.")))
    assertEquals(
      WatchAdbFailure.WrongCode,
      WatchAdbRules.pairingFailure(RuntimeException(IOException("Exchanging message wasn't successful."))),
    )
    // La libreria nativa che non si carica, il TLS che manca, un errore che non si conosce: non e' colpa del codice.
    assertEquals(WatchAdbFailure.PairingFailed, WatchAdbRules.pairingFailure(UnsatisfiedLinkError("libspake2.so")))
    assertEquals(WatchAdbFailure.PairingFailed, WatchAdbRules.pairingFailure(javax.net.ssl.SSLException("TLSv1.3 isn't supported")))
    assertEquals(WatchAdbFailure.PairingFailed, WatchAdbRules.pairingFailure(IllegalStateException("bad")))
  }

  @Test
  fun `la porta di connessione vale solo per l'host scelto`() {
    val found = WatchAdbFound(pairingHost = "192.168.1.40", pairingPort = 37145, connectHost = "192.168.1.40", connectPort = 41633)
    assertEquals(41633, WatchAdbRules.connectPortFor(found, "192.168.1.40"))
    assertEquals(null, WatchAdbRules.connectPortFor(found, "192.168.1.77"))
    assertEquals(null, WatchAdbRules.connectPortFor(found.copy(connectHost = "10.0.0.2"), "192.168.1.40"))
  }

  @Test
  fun `la risposta di pm install`() {
    assertEquals(null, WatchAdbRules.installFailure("Success"))
    assertEquals(WatchAdbFailure.SignatureConflict, WatchAdbRules.installFailure("Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE: Package x signatures do not match]"))
    assertEquals(WatchAdbFailure.Downgrade, WatchAdbRules.installFailure("Failure [INSTALL_FAILED_VERSION_DOWNGRADE]"))
    assertEquals(WatchAdbFailure.UnknownInstaller, WatchAdbRules.installFailure("Exception occurred: java.lang.IllegalArgumentException: Unknown installer package: x"))
    assertEquals(WatchAdbFailure.InstallFailed, WatchAdbRules.installFailure("Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]"))
    assertEquals(WatchAdbFailure.InstallFailed, WatchAdbRules.installFailure(""))
  }

  @Test
  fun `i comandi della shell non danno un codice d'uscita, si legge il testo`() {
    assertEquals(true, WatchAdbRules.shellOk(""))
    assertEquals(true, WatchAdbRules.shellOk("Starting: Intent { cmp=x/.MainActivity }"))
    assertEquals(false, WatchAdbRules.shellOk("Error: Activity class does not exist"))
    assertEquals(false, WatchAdbRules.shellOk("Security exception: permission denied"))
  }

  @Test
  fun `pm path dice se il pacchetto c'e' gia'`() {
    assertEquals(true, WatchAdbRules.isInstalled("package:/data/app/~~x/dev.example.app-1/base.apk"))
    assertEquals(false, WatchAdbRules.isInstalled(""))
    assertEquals(false, WatchAdbRules.isInstalled("Error: package not found"))
  }

  @Test
  fun `il dettaglio di un errore e' corto e senza a capo`() {
    assertEquals("a b", WatchAdbRules.detail("a\nb"))
    assertEquals(200, WatchAdbRules.detail("x".repeat(500)).length)
  }
}
