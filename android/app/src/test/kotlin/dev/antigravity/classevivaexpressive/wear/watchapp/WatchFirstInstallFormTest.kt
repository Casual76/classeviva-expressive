package dev.antigravity.classevivaexpressive.wear.watchapp

import dev.antigravity.classevivaexpressive.wear.delivery.adb.WatchAdbFound
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchFirstInstallFormTest {
  private val found = WatchAdbFound(pairingHost = "192.168.1.40", pairingPort = 37145, connectHost = "192.168.1.40", connectPort = 41633)

  @Test
  fun `l'orologio trovato si propone, non si scrive da solo`() {
    assertEquals("192.168.1.40:37145", WatchFirstInstallForm().suggestion(found))
    assertNull(WatchFirstInstallForm().suggestion(WatchAdbFound()))
    // Gia' scritto quello: niente da proporre.
    assertNull(WatchFirstInstallForm(address = "192.168.1.40:37145").suggestion(found))
  }

  @Test
  fun `usare l'indirizzo trovato prende anche la porta di connessione dello stesso host`() {
    val form = WatchFirstInstallForm(code = "123456").useDiscovered(found)
    assertEquals("192.168.1.40:37145", form.address)
    assertEquals("41633", form.connectPort)
    assertEquals("123456", form.code)
    val otherHost = WatchFirstInstallForm().useDiscovered(found.copy(connectHost = "10.0.0.2"))
    assertEquals("", otherHost.connectPort)
    assertEquals("[fe80::1]:5555", WatchFirstInstallForm().useDiscovered(WatchAdbFound(pairingHost = "fe80::1", pairingPort = 5555)).address)
  }

  @Test
  fun `dopo un tentativo si riparte da capo, porta compresa`() {
    // «Accoppia nuovo dispositivo» cambia porta e codice a ogni apertura: quelli vecchi non servono piu'.
    val after = WatchFirstInstallForm(address = "192.168.1.40:37145", code = "123456", connectPort = "41633").afterReset()
    assertEquals(WatchFirstInstallForm(), after)
  }
}
