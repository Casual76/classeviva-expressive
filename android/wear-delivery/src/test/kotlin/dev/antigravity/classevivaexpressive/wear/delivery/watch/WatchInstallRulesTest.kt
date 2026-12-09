package dev.antigravity.classevivaexpressive.wear.delivery.watch

import dev.antigravity.classevivaexpressive.wear.delivery.WatchApkOffer
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallPhase
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchInstallRulesTest {

  private val installed = 2026120851L

  private fun offer(
    code: Long = 2026121051L,
    size: Long = 1_000L,
    sha: String = "c".repeat(64),
    user: Boolean = false,
  ) = WatchApkOffer(versionName = "8.0.1", versionCode = code, sizeBytes = size, sha256 = sha, requestedByUser = user)

  private fun decide(
    offer: WatchApkOffer = offer(),
    autoUpdate: Boolean = true,
    current: WatchInstallStatus? = null,
    ready: Long? = null,
  ) = WatchInstallRules.decideOffer(offer, installedVersionCode = installed, autoUpdate = autoUpdate, current = current, readyVersionCode = ready)

  @Test
  fun `un'offerta piu' nuova si accetta`() {
    assertEquals(OfferDecision.Accept, decide())
  }

  @Test
  fun `senza impronta o dimensione si rifiuta`() {
    assertEquals(OfferDecision.Decline("missing-checksum"), decide(offer(sha = "")))
    assertEquals(OfferDecision.Decline("invalid-size"), decide(offer(size = 0)))
  }

  @Test
  fun `piu' vecchia o uguale a quella installata si rifiuta`() {
    assertEquals(OfferDecision.Decline("older"), decide(offer(code = 2026120751L, user = true)))
    assertEquals(OfferDecision.Decline("already-current"), decide(offer(code = installed)))
  }

  @Test
  fun `con gli aggiornamenti automatici spenti si rifiuta solo l'offerta automatica`() {
    assertEquals(OfferDecision.Decline("auto-update-off"), decide(autoUpdate = false))
    assertEquals(OfferDecision.Accept, decide(offer(user = true), autoUpdate = false))
  }

  @Test
  fun `un'altra versione in corso e' occupato, la stessa si riprende`() {
    val receiving = WatchInstallStatus(WatchInstallPhase.Receiving, versionCode = 2026121051L, progress = 0.3f)
    assertEquals(OfferDecision.Resume(receiving), decide(current = receiving))
    val other = receiving.copy(versionCode = 2026121151L)
    assertEquals(OfferDecision.Decline("busy"), decide(current = other))
    // Uno stato finito non tiene occupato nessuno.
    assertEquals(OfferDecision.Accept, decide(current = other.copy(phase = WatchInstallPhase.Failed)))
  }

  @Test
  fun `un APK gia' verificato della stessa versione non si rimanda`() {
    assertEquals(OfferDecision.InstallReady, decide(ready = 2026121051L))
    assertEquals(OfferDecision.Accept, decide(ready = 2026120951L))
  }

  @Test
  fun `al riavvio una ricezione a meta' e' un trasferimento interrotto`() {
    val saved = WatchInstallStatus(WatchInstallPhase.Receiving, versionCode = 2026121051L)
    val restored = WatchInstallRules.restore(saved, installedVersionCode = installed, sessionCommitted = false)
    assertEquals(WatchInstallPhase.Failed, restored?.phase)
    assertEquals("transfer-interrupted", restored?.reason)
  }

  @Test
  fun `al riavvio un'installazione mai consegnata e' interrotta, una gia' arrivata e' installata`() {
    val saved = WatchInstallStatus(WatchInstallPhase.Installing, versionCode = 2026121051L)
    assertEquals("install-interrupted", WatchInstallRules.restore(saved, installed, sessionCommitted = false)?.reason)
    assertEquals(saved, WatchInstallRules.restore(saved, installed, sessionCommitted = true))
    assertEquals(WatchInstallPhase.Installed, WatchInstallRules.restore(saved, 2026121051L, sessionCommitted = false)?.phase)
  }

  @Test
  fun `al riavvio uno stato superato dalla versione installata si dimentica`() {
    val saved = WatchInstallStatus(WatchInstallPhase.Failed, versionCode = 2026121051L, reason = "checksum")
    assertNull(WatchInstallRules.restore(saved, installedVersionCode = 2026121151L, sessionCommitted = false))
    assertEquals(saved, WatchInstallRules.restore(saved, installedVersionCode = installed, sessionCommitted = false))
    val waiting = WatchInstallStatus(WatchInstallPhase.AwaitingConfirmation, versionCode = 2026121051L)
    assertEquals(waiting, WatchInstallRules.restore(waiting, installed, sessionCommitted = true))
    assertNull(WatchInstallRules.restore(null, installed, sessionCommitted = false))
  }

  @Test
  fun `l'esito di PackageInstaller diventa una fase e un motivo`() {
    assertEquals(InstallOutcome(WatchInstallPhase.Installed, null), WatchInstallRules.installOutcome(0))
    assertEquals(InstallOutcome(WatchInstallPhase.AwaitingConfirmation, null), WatchInstallRules.installOutcome(-1))
    assertEquals(InstallOutcome(WatchInstallPhase.Failed, "install-blocked"), WatchInstallRules.installOutcome(2))
    assertEquals(InstallOutcome(WatchInstallPhase.Failed, "install-aborted"), WatchInstallRules.installOutcome(3))
    assertEquals(InstallOutcome(WatchInstallPhase.Failed, "install-invalid"), WatchInstallRules.installOutcome(4))
    assertEquals(InstallOutcome(WatchInstallPhase.Failed, "install-conflict"), WatchInstallRules.installOutcome(5))
    assertEquals(InstallOutcome(WatchInstallPhase.Failed, "install-storage"), WatchInstallRules.installOutcome(6))
    assertEquals(InstallOutcome(WatchInstallPhase.Failed, "install-incompatible"), WatchInstallRules.installOutcome(7))
    assertEquals(InstallOutcome(WatchInstallPhase.Failed, "install"), WatchInstallRules.installOutcome(1))
  }

  @Test
  fun `l'aggiornamento da solo parte solo col telefono assente da una settimana`() {
    val week = 7L * 24 * 60 * 60 * 1000
    assertEquals(false, WatchInstallRules.selfUpdateDue(phoneSeenAtMillis = 1_000L, nowMillis = 1_000L + week - 1, autoUpdate = true))
    assertEquals(true, WatchInstallRules.selfUpdateDue(phoneSeenAtMillis = 1_000L, nowMillis = 1_000L + week, autoUpdate = true))
    assertEquals(false, WatchInstallRules.selfUpdateDue(phoneSeenAtMillis = 1_000L, nowMillis = 1_000L + week, autoUpdate = false))
  }

  @Test
  fun `l'avanzamento si riporta a passi, sempre il primo e l'ultimo`() {
    val throttle = ProgressThrottle(stepPercent = 5, quietMillis = 5_000L)
    assertEquals(true, throttle.accept(0, 0L))
    assertEquals(false, throttle.accept(3, 100L))
    assertEquals(true, throttle.accept(5, 200L))
    assertEquals(true, throttle.accept(6, 6_000L))
    assertEquals(true, throttle.accept(100, 6_100L))
  }

  @Test
  fun `un'offerta oltre il tetto si rifiuta`() {
    val limit = dev.antigravity.classevivaexpressive.wear.delivery.WatchDeliveryLimits.MaxApkBytes
    assertEquals(OfferDecision.Accept, decide(offer(size = limit)))
    assertEquals(OfferDecision.Decline("invalid-size"), decide(offer(size = limit + 1)))
  }

  @Test
  fun `al riavvio una conferma senza piu' la sessione e' interrotta, e si riprova`() {
    val waiting = WatchInstallStatus(WatchInstallPhase.AwaitingConfirmation, versionCode = 2026121051L)
    val restored = WatchInstallRules.restore(waiting, installed, sessionCommitted = false, sessionExists = false)
    assertEquals(WatchInstallPhase.Failed, restored?.phase)
    assertEquals("install-interrupted", restored?.reason)
    // Con la sessione ancora li' la conferma resta recuperabile.
    assertEquals(waiting, WatchInstallRules.restore(waiting, installed, sessionCommitted = false, sessionExists = true))
  }

  @Test
  fun `l'aggiornamento da solo non riprova sui rifiuti che non passano`() {
    listOf("wrong-signature", "install-permission", "install-aborted", "install-conflict", "checksum", "not-a-watch-apk", "older")
      .forEach { assertEquals(it, false, WatchInstallRules.selfUpdateRetry(it)) }
    listOf("download", "manifest-unreachable", "install-storage").forEach { assertEquals(it, true, WatchInstallRules.selfUpdateRetry(it)) }
  }
}
