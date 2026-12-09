package dev.antigravity.classevivaexpressive.wear.delivery.phone

import dev.antigravity.classevivaexpressive.wear.delivery.WatchApkRejection
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallPhase
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallStatus
import dev.antigravity.classevivaexpressive.wear.delivery.WatchManifestResult
import dev.antigravity.classevivaexpressive.wear.delivery.WatchRelease
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneDeliveryRulesTest {

  private val installed = 2026120851L
  private val release = WatchRelease(
    versionName = "8.0.1",
    versionCode = 2026121051L,
    sizeBytes = 1_000L,
    sha256 = "d".repeat(64),
    downloadUrl = "https://example.org/w.apk",
  )

  private fun status(phase: String, code: Long = release.versionCode, progress: Float = 0f, reason: String? = null) =
    WatchInstallStatus(phase = phase, versionCode = code, versionName = "8.0.1", progress = progress, reason = reason)

  // --- dopo il controllo del manifest -------------------------------------------------------------------------------

  @Test
  fun `una build piu' nuova e' disponibile`() {
    assertEquals(WatchUpdatePhase.Available(release), PhoneDeliveryRules.afterCheck(installed, "8.0.0", WatchManifestResult.Found(release)))
  }

  @Test
  fun `la stessa build e' aggiornato, una piu' vecchia lascia l'orologio avanti`() {
    assertEquals(
      WatchUpdatePhase.UpToDate("8.0.1", release.versionCode),
      PhoneDeliveryRules.afterCheck(release.versionCode, "8.0.1", WatchManifestResult.Found(release)),
    )
    assertEquals(
      WatchUpdatePhase.WatchAhead("8.0.2", 2026121151L, release),
      PhoneDeliveryRules.afterCheck(2026121151L, "8.0.2", WatchManifestResult.Found(release)),
    )
  }

  @Test
  fun `manifest assente, rotto o irraggiungibile`() {
    assertEquals(WatchUpdatePhase.NotPublished, PhoneDeliveryRules.afterCheck(installed, "8.0.0", WatchManifestResult.NotPublished))
    assertEquals(
      WatchDeliveryFailure.ManifestMalformed,
      (PhoneDeliveryRules.afterCheck(installed, "8.0.0", WatchManifestResult.Malformed("json")) as WatchUpdatePhase.Failed).failure,
    )
    assertEquals(
      WatchDeliveryFailure.ManifestUnreachable,
      (PhoneDeliveryRules.afterCheck(installed, "8.0.0", WatchManifestResult.Unreachable("timeout")) as WatchUpdatePhase.Failed).failure,
    )
  }

  // --- gli stati che manda l'orologio -------------------------------------------------------------------------------

  @Test
  fun `il percorso felice dall'offerta all'installazione`() {
    var phase: WatchUpdatePhase = WatchUpdatePhase.Offered(release)
    phase = PhoneDeliveryRules.onStatus(phase, release, status(WatchInstallPhase.Accept))
    assertEquals(WatchUpdatePhase.Sending(release, null), phase)
    phase = PhoneDeliveryRules.onStatus(phase, release, status(WatchInstallPhase.Receiving, progress = 0.4f))
    assertEquals(WatchUpdatePhase.Sending(release, 0.4f), phase)
    phase = PhoneDeliveryRules.onStatus(phase, release, status(WatchInstallPhase.Installing))
    assertEquals(WatchUpdatePhase.Installing(release), phase)
    phase = PhoneDeliveryRules.onStatus(phase, release, status(WatchInstallPhase.AwaitingConfirmation))
    assertEquals(WatchUpdatePhase.AwaitingConfirmation(release), phase)
    phase = PhoneDeliveryRules.onStatus(phase, release, status(WatchInstallPhase.Installed))
    assertEquals(WatchUpdatePhase.Installed("8.0.1", release.versionCode), phase)
  }

  @Test
  fun `l'avanzamento non torna indietro e un ricevo in ritardo non cancella l'installazione`() {
    val sending = WatchUpdatePhase.Sending(release, 0.6f)
    assertEquals(sending, PhoneDeliveryRules.onStatus(sending, release, status(WatchInstallPhase.Receiving, progress = 0.5f)))
    val installing = WatchUpdatePhase.Installing(release)
    assertEquals(installing, PhoneDeliveryRules.onStatus(installing, release, status(WatchInstallPhase.Receiving, progress = 0.9f)))
  }

  @Test
  fun `uno stato di un'altra versione si ignora`() {
    val offered = WatchUpdatePhase.Offered(release)
    assertEquals(offered, PhoneDeliveryRules.onStatus(offered, release, status(WatchInstallPhase.Installed, code = 2026121151L)))
    assertEquals(offered, PhoneDeliveryRules.onStatus(offered, null, status(WatchInstallPhase.Installed)))
  }

  @Test
  fun `i rifiuti dell'orologio hanno il loro stato`() {
    val offered = WatchUpdatePhase.Offered(release)
    assertEquals(
      WatchUpdatePhase.UpToDate("8.0.1", release.versionCode),
      PhoneDeliveryRules.onStatus(offered, release, status(WatchInstallPhase.Decline, reason = "already-current")),
    )
    assertEquals(WatchUpdatePhase.AutoUpdateOff, PhoneDeliveryRules.onStatus(offered, release, status(WatchInstallPhase.Decline, reason = "auto-update-off")))
    val busy = PhoneDeliveryRules.onStatus(offered, release, status(WatchInstallPhase.Decline, reason = "busy"))
    assertEquals(WatchDeliveryFailure.Busy, (busy as WatchUpdatePhase.Failed).failure)
    val failed = PhoneDeliveryRules.onStatus(offered, release, status(WatchInstallPhase.Failed, reason = "install-conflict"))
    assertEquals(WatchUpdatePhase.Failed(WatchDeliveryFailure.InstallConflict, release, "install-conflict"), failed)
  }

  // --- il saluto dell'orologio chiude cio' che era in sospeso ---------------------------------------------------------

  @Test
  fun `un saluto con la versione offerta vuol dire installata`() {
    assertEquals(
      WatchUpdatePhase.Installed("8.0.1", release.versionCode),
      PhoneDeliveryRules.settle(WatchUpdatePhase.Installing(release), release.versionCode, "8.0.1"),
    )
    assertEquals(
      WatchUpdatePhase.UpToDate("8.0.2", 2026121151L),
      PhoneDeliveryRules.settle(WatchUpdatePhase.Offered(release), 2026121151L, "8.0.2"),
    )
    // Una build solo disponibile e gia' sull'orologio e' semplicemente aggiornata.
    assertEquals(
      WatchUpdatePhase.UpToDate("8.0.1", release.versionCode),
      PhoneDeliveryRules.settle(WatchUpdatePhase.Available(release), release.versionCode, "8.0.1"),
    )
  }

  @Test
  fun `un saluto con una versione vecchia non cambia niente`() {
    assertNull(PhoneDeliveryRules.settle(WatchUpdatePhase.Sending(release, 0.2f), installed, "8.0.0"))
    assertNull(PhoneDeliveryRules.settle(WatchUpdatePhase.Idle, release.versionCode, "8.0.1"))
  }

  @Test
  fun `gli stati in corso`() {
    assertTrue(PhoneDeliveryRules.isInFlight(WatchUpdatePhase.Downloading(release, null)))
    assertTrue(PhoneDeliveryRules.isInFlight(WatchUpdatePhase.Sending(release, null)))
    assertTrue(PhoneDeliveryRules.isInFlight(WatchUpdatePhase.AwaitingConfirmation(release)))
    assertTrue(!PhoneDeliveryRules.isInFlight(WatchUpdatePhase.Failed(WatchDeliveryFailure.Transfer, release)))
    assertTrue(!PhoneDeliveryRules.isInFlight(WatchUpdatePhase.Available(release)))
    assertEquals(release, WatchUpdatePhase.Sending(release, null).release)
    assertNull(WatchUpdatePhase.Idle.release)
  }

  // --- i motivi ------------------------------------------------------------------------------------------------------

  @Test
  fun `le parole dell'orologio diventano motivi, l'ignoto resta generico`() {
    assertEquals(WatchDeliveryFailure.Transfer, PhoneDeliveryRules.failureOf("transfer-interrupted"))
    assertEquals(WatchDeliveryFailure.Transfer, PhoneDeliveryRules.failureOf("receive: canale chiuso"))
    assertEquals(WatchDeliveryFailure.Corrupt, PhoneDeliveryRules.failureOf("checksum"))
    assertEquals(WatchDeliveryFailure.Signature, PhoneDeliveryRules.failureOf("wrong-signature"))
    assertEquals(WatchDeliveryFailure.InstallPermission, PhoneDeliveryRules.failureOf("install-permission"))
    assertEquals(WatchDeliveryFailure.InstallConflict, PhoneDeliveryRules.failureOf("install-conflict"))
    assertEquals(WatchDeliveryFailure.InstallFailed, PhoneDeliveryRules.failureOf("install-aborted"))
    assertEquals(WatchDeliveryFailure.Expired, PhoneDeliveryRules.failureOf("offer-expired"))
    assertEquals(WatchDeliveryFailure.Interrupted, PhoneDeliveryRules.failureOf("install-interrupted"))
    assertEquals(WatchDeliveryFailure.WatchNewer, PhoneDeliveryRules.failureOf("older"))
    assertEquals(WatchDeliveryFailure.Unknown, PhoneDeliveryRules.failureOf("Una frase di un'eccezione"))
    assertEquals(WatchDeliveryFailure.Unknown, PhoneDeliveryRules.failureOf(null))
  }

  @Test
  fun `i rifiuti della verifica e i guasti del download diventano motivi`() {
    assertEquals(WatchDeliveryFailure.Corrupt, PhoneDeliveryRules.failureOf(WatchApkRejection.Checksum))
    assertEquals(WatchDeliveryFailure.Corrupt, PhoneDeliveryRules.failureOf(WatchApkRejection.Size))
    assertEquals(WatchDeliveryFailure.Invalid, PhoneDeliveryRules.failureOf(WatchApkRejection.NotAWatchBuild))
    assertEquals(WatchDeliveryFailure.Invalid, PhoneDeliveryRules.failureOf(WatchApkRejection.WrongPackage))
    assertEquals(WatchDeliveryFailure.Signature, PhoneDeliveryRules.failureOf(WatchApkRejection.WrongSignature))
    assertEquals(WatchDeliveryFailure.WatchNewer, PhoneDeliveryRules.failureOf(WatchApkRejection.NotNewer))
    assertEquals(WatchDeliveryFailure.Network, PhoneDeliveryRules.downloadFailure("network"))
    assertEquals(WatchDeliveryFailure.Corrupt, PhoneDeliveryRules.downloadFailure("integrity"))
    assertEquals(WatchDeliveryFailure.Storage, PhoneDeliveryRules.downloadFailure("storage"))
    assertEquals(WatchDeliveryFailure.DownloadMissing, PhoneDeliveryRules.downloadFailure("not-found"))
    assertEquals(WatchDeliveryFailure.Network, PhoneDeliveryRules.downloadFailure("server"))
  }

  @Test
  fun `il controllo automatico ogni sei ore`() {
    val six = 6L * 60 * 60 * 1000
    assertEquals(true, PhoneDeliveryRules.checkDue(lastCheckedAtMillis = 0L, nowMillis = six, intervalMillis = six))
    assertEquals(false, PhoneDeliveryRules.checkDue(lastCheckedAtMillis = 1L, nowMillis = six, intervalMillis = six))
    // Un orologio di sistema tornato indietro non blocca i controlli per sempre.
    assertEquals(true, PhoneDeliveryRules.checkDue(lastCheckedAtMillis = 10 * six, nowMillis = six, intervalMillis = six))
  }

  @Test
  fun `che cosa scegliere quando lo stesso lavoro viene chiesto di nuovo`() {
    assertEquals(EnqueueChoice.Keep, PhoneDeliveryRules.enqueueChoice(previousKey = "a", previousByUser = true, key = "a", byUser = false))
    assertEquals(EnqueueChoice.Replace, PhoneDeliveryRules.enqueueChoice(previousKey = "a", previousByUser = false, key = "b", byUser = false))
    // Chiesto a mano mentre aspettava il Wi-Fi: si rifa' senza vincoli.
    assertEquals(EnqueueChoice.Replace, PhoneDeliveryRules.enqueueChoice(previousKey = "a", previousByUser = false, key = "a", byUser = true))
    assertEquals(EnqueueChoice.Keep, PhoneDeliveryRules.enqueueChoice(previousKey = null, previousByUser = false, key = "a", byUser = false))
  }

  @Test
  fun `un'offerta scaduta e' un'offerta non arrivata`() {
    assertEquals(WatchDeliveryFailure.OfferNotDelivered, PhoneDeliveryRules.failureOf("offer-timeout"))
  }
}
