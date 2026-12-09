package dev.antigravity.classevivaexpressive.wear.delivery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchVersionsAndWireTest {

  private fun release(code: Long) = WatchRelease(
    versionName = "1.0",
    versionCode = code,
    sizeBytes = 10,
    sha256 = "a".repeat(64),
    downloadUrl = "https://example.org/a.apk",
  )

  @Test
  fun `il confronto e' sul versionCode`() {
    assertEquals(WatchReleaseVerdict.UpdateAvailable, WatchVersions.verdict(installedVersionCode = 2026120851L, release = release(2026121051L)))
    assertEquals(WatchReleaseVerdict.UpToDate, WatchVersions.verdict(installedVersionCode = 2026121051L, release = release(2026121051L)))
    assertEquals(WatchReleaseVerdict.WatchAhead, WatchVersions.verdict(installedVersionCode = 2026121151L, release = release(2026121051L)))
    // Un orologio senza l'app: qualunque build e' da installare.
    assertEquals(WatchReleaseVerdict.UpdateAvailable, WatchVersions.verdict(installedVersionCode = null, release = release(2026121051L)))
  }

  @Test
  fun `i canali si leggono come parole, l'ignoto e' stabile`() {
    assertEquals(WatchChannel.Beta, WatchChannel.parse("BETA"))
    assertEquals(WatchChannel.Stable, WatchChannel.parse("canary"))
    assertEquals(WatchChannel.Stable, WatchChannel.parse(null))
    assertEquals("beta", WatchChannel.Beta.word)
  }

  @Test
  fun `il saluto, l'offerta e lo stato fanno andata e ritorno`() {
    val hello = WatchHello(versionName = "8.0.0", versionCode = 2026120851L, canInstallPackages = true, autoUpdate = false, sdkInt = 34)
    assertEquals(hello, WatchDeliveryCodec.decodeHello(WatchDeliveryCodec.encode(hello)))

    val offer = WatchApkOffer(versionName = "8.0.1", versionCode = 2026121051L, sizeBytes = 99, sha256 = "b".repeat(64), requestedByUser = true, changelog = "x")
    assertEquals(offer, WatchDeliveryCodec.decodeOffer(WatchDeliveryCodec.encode(offer)))

    val status = WatchInstallStatus(phase = WatchInstallPhase.Receiving, versionCode = 2026121051L, versionName = "8.0.1", progress = 0.5f)
    assertEquals(status, WatchDeliveryCodec.decodeStatus(WatchDeliveryCodec.encode(status)))
  }

  @Test
  fun `un campo nuovo non rompe la lettura, i byte rotti danno null`() {
    val raw = """{"versionName":"8.0.0","versionCode":2026120851,"nuovo":true}""".toByteArray()
    assertEquals(2026120851L, WatchDeliveryCodec.decodeHello(raw)?.versionCode)
    assertNull(WatchDeliveryCodec.decodeHello("non json".toByteArray()))
    assertNull(WatchDeliveryCodec.decodeOffer(ByteArray(0)))
  }

  @Test
  fun `una fase che non si conosce resta una parola`() {
    val raw = """{"phase":"fase-futura","versionCode":5}""".toByteArray()
    assertEquals("fase-futura", WatchDeliveryCodec.decodeStatus(raw)?.phase)
  }

  @Test
  fun `gli indirizzi stanno tutti sotto il prefisso dell'app`() {
    val paths = WatchDeliveryPaths.under("/app/watch-delivery")
    assertEquals("/app/watch-delivery/hello", paths.hello)
    assertEquals("/app/watch-delivery/apk", paths.apk)
    assertEquals(5, paths.all.toSet().size)
    paths.all.forEach { assertEquals(true, it.startsWith("/app/watch-delivery/")) }
  }

  @Test
  fun `le note per l'orologio si accorciano`() {
    assertEquals("abc", WatchDeliveryText.shorten("  abc  ", 10))
    assertEquals("abcd…", WatchDeliveryText.shorten("abcdefghij", 5))
  }
}
