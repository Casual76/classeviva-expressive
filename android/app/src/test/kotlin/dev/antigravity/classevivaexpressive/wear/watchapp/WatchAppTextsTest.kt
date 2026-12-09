package dev.antigravity.classevivaexpressive.wear.watchapp

import dev.antigravity.classevivaexpressive.wear.delivery.WatchHello
import dev.antigravity.classevivaexpressive.wear.delivery.WatchRelease
import dev.antigravity.classevivaexpressive.wear.delivery.adb.WatchAdbFailure
import dev.antigravity.classevivaexpressive.wear.delivery.adb.WatchAdbStep
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchDeliveryFailure
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchDeliveryState
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchLink
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchUpdatePhase
import dev.antigravity.fluidengine.ui.theme.FluidTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchAppTextsTest {

  private val release = WatchRelease(
    versionName = "8.0.1",
    versionCode = 2026121051L,
    sizeBytes = 1_000L,
    sha256 = "d".repeat(64),
    downloadUrl = "https://example.org/w.apk",
  )
  private val connected = WatchLink.Connected("n1", "Galaxy Watch6", WatchHello("8.0.0", 2026120851L), seenAtMillis = 1L)

  private fun ui(link: WatchLink, phase: WatchUpdatePhase) = WatchAppTexts.status(WatchDeliveryState(link = link, phase = phase))

  @Test
  fun `il collegamento dice chi c'e' e con che versione`() {
    val ui = ui(connected, WatchUpdatePhase.Idle)
    assertEquals("Collegato · Galaxy Watch6", ui.connection)
    assertEquals(FluidTone.Success, ui.connectionTone)
    assertEquals("8.0.0", ui.installedVersion)
    assertEquals(WatchAppAction.Check, ui.action)

    val waiting = ui(connected.copy(hello = null), WatchUpdatePhase.Idle)
    assertEquals("In attesa dell'orologio…", waiting.installedVersion)

    assertEquals("Nessun orologio collegato", ui(WatchLink.NoWatch, WatchUpdatePhase.Idle).connection)
    assertEquals(FluidTone.Warning, ui(WatchLink.Unavailable, WatchUpdatePhase.Idle).connectionTone)
    val missing = ui(WatchLink.AppMissing("n2", "Pixel Watch"), WatchUpdatePhase.Idle)
    assertEquals("Pixel Watch · app non installata", missing.connection)
    assertEquals("Non installata", missing.installedVersion)
  }

  @Test
  fun `il manifest assente non e' un errore`() {
    val ui = ui(connected, WatchUpdatePhase.NotPublished)
    assertEquals("Nessuna versione per l'orologio pubblicata", ui.title)
    assertEquals("Nessuna pubblicata", ui.availableVersion)
    assertNull(ui.failure)
    assertEquals(WatchAppAction.Check, ui.action)
  }

  @Test
  fun `una build disponibile si aggiorna, o si installa la prima volta`() {
    val update = ui(connected, WatchUpdatePhase.Available(release))
    assertEquals(WatchAppAction.Update, update.action)
    assertEquals("Aggiorna l'orologio", update.actionLabel)
    assertEquals("8.0.1", update.availableVersion)

    val first = ui(WatchLink.AppMissing("n2", ""), WatchUpdatePhase.Available(release))
    assertEquals(WatchAppAction.FirstInstall, first.action)
    assertEquals("Installa sull'orologio", first.actionLabel)

    val nobody = ui(WatchLink.NoWatch, WatchUpdatePhase.Available(release))
    assertEquals(WatchAppAction.Check, nobody.action)
  }

  @Test
  fun `l'avanzamento si vede, e senza numero e' indeterminato`() {
    val downloading = ui(connected, WatchUpdatePhase.Downloading(release, 0.25f))
    assertTrue(downloading.showProgress)
    assertEquals(0.25f, downloading.progress)
    assertEquals(WatchAppAction.None, downloading.action)

    val wifi = ui(connected, WatchUpdatePhase.Downloading(release, null, waitingForWifi = true))
    assertEquals(WatchAppAction.Update, wifi.action)
    assertEquals("Scarica ora", wifi.actionLabel)

    val sending = ui(connected, WatchUpdatePhase.Sending(release, 0.5f))
    assertEquals("Invio all'orologio", sending.title)
    assertEquals(0.5f, sending.progress)

    val installing = ui(connected, WatchUpdatePhase.Installing(release))
    assertTrue(installing.showProgress)
    assertNull(installing.progress)

    val confirm = ui(connected, WatchUpdatePhase.AwaitingConfirmation(release))
    assertEquals("Conferma sull'orologio", confirm.title)
    assertFalse(confirm.showProgress)
  }

  @Test
  fun `un errore ha il suo motivo e si riprova`() {
    val failed = ui(connected, WatchUpdatePhase.Failed(WatchDeliveryFailure.Transfer, release, "transfer-interrupted"))
    assertEquals("Aggiornamento non riuscito", failed.title)
    assertEquals("Il trasferimento all'orologio si è interrotto.", failed.failure)
    assertEquals(WatchAppAction.Retry, failed.action)
    assertEquals(FluidTone.Danger, failed.tone)

    val manifest = ui(connected, WatchUpdatePhase.Failed(WatchDeliveryFailure.ManifestUnreachable, detail = "x"))
    assertEquals("Controllo non riuscito", manifest.title)
    assertEquals(WatchAppAction.Check, manifest.action)

    // Senza il permesso di installare, o con un'altra firma, la strada e' la prima installazione dal telefono.
    val permission = ui(connected, WatchUpdatePhase.Failed(WatchDeliveryFailure.InstallPermission, release))
    assertEquals(WatchAppAction.FirstInstall, permission.action)
    val conflict = ui(connected, WatchUpdatePhase.Failed(WatchDeliveryFailure.InstallConflict, release))
    assertEquals(WatchAppAction.FirstInstall, conflict.action)
  }

  @Test
  fun `ogni motivo ha una frase sua`() {
    val phrases = WatchDeliveryFailure.entries.map(WatchAppTexts::reason)
    assertEquals(phrases.size, phrases.toSet().size)
    assertTrue(phrases.all { it.endsWith(".") })
    val adb = WatchAdbFailure.entries.map(WatchAppTexts::adbReason)
    assertEquals(adb.size, adb.toSet().size)
  }

  @Test
  fun `i passi della prima installazione, prima l'APK poi l'orologio`() {
    assertNull(WatchAppTexts.adbStep(WatchAdbStep.Idle))
    assertEquals(1, WatchAppTexts.adbStep(WatchAdbStep.Downloading(0.5f))!!.step)
    assertEquals(2, WatchAppTexts.adbStep(WatchAdbStep.Pairing)!!.step)
    assertEquals(3, WatchAppTexts.adbStep(WatchAdbStep.Connecting)!!.step)
    // L'installazione non dipende dalla pagina: il testo non deve chiedere di tenerla aperta.
    val installing = WatchAppTexts.adbStep(WatchAdbStep.Installing)!!
    assertFalse(installing.detail.orEmpty().contains("Non chiudere la pagina"))
    assertEquals("App installata sull'orologio", WatchAppTexts.adbStep(WatchAdbStep.Done(replaced = false))!!.title)
    assertEquals("App aggiornata sull'orologio", WatchAppTexts.adbStep(WatchAdbStep.Done(replaced = true))!!.title)
    assertTrue(WatchAppTexts.adbStep(WatchAdbStep.Done(replaced = false))!!.detail!!.contains("Revoca autorizzazioni debug"))
    val wrong = WatchAppTexts.adbStep(WatchAdbStep.Failed(WatchAdbFailure.WrongCode))!!
    assertTrue(wrong.failed)
    assertTrue(wrong.detail!!.contains("codice", ignoreCase = true))
    assertFalse(WatchAppTexts.adbReason(WatchAdbFailure.PairingFailed).contains("codice", ignoreCase = true))
  }

  @Test
  fun `download, offerta e invio si possono annullare`() {
    assertTrue(ui(connected, WatchUpdatePhase.Downloading(release, 0.2f)).cancellable)
    assertTrue(ui(connected, WatchUpdatePhase.Offered(release)).cancellable)
    assertTrue(ui(connected, WatchUpdatePhase.Sending(release, 0.4f)).cancellable)
    assertFalse(ui(connected, WatchUpdatePhase.Installing(release)).cancellable)
    assertFalse(ui(connected, WatchUpdatePhase.Available(release)).cancellable)
    // Un'offerta scaduta si riprova.
    assertEquals(WatchAppAction.Retry, ui(connected, WatchUpdatePhase.Failed(WatchDeliveryFailure.OfferNotDelivered, release)).action)
  }

  @Test
  fun `le notifiche del telefono solo per cio' che chiede attenzione`() {
    assertNull(WatchAppTexts.notification(WatchUpdatePhase.Sending(release, 0.3f)))
    assertNull(WatchAppTexts.notification(WatchUpdatePhase.Failed(WatchDeliveryFailure.ManifestUnreachable)))
    assertNull(WatchAppTexts.notification(WatchUpdatePhase.NotPublished))
    val confirm = WatchAppTexts.notification(WatchUpdatePhase.AwaitingConfirmation(release))!!
    assertFalse(confirm.retry)
    val failed = WatchAppTexts.notification(WatchUpdatePhase.Failed(WatchDeliveryFailure.Transfer, release))!!
    assertTrue(failed.retry)
    assertEquals("Il trasferimento all'orologio si è interrotto.", failed.text)
    assertEquals("Orologio aggiornato", WatchAppTexts.notification(WatchUpdatePhase.Installed("8.0.1", 1L))!!.title)
  }
}
