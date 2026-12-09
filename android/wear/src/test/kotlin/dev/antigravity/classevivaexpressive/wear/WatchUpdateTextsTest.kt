package dev.antigravity.classevivaexpressive.wear

import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallPhase
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchUpdateTextsTest {

  private fun status(phase: String, progress: Float = 0f, reason: String? = null) =
    WatchInstallStatus(phase = phase, versionCode = 2026121051L, versionName = "8.0.1", progress = progress, reason = reason)

  @Test
  fun `niente da dire senza una consegna o a consegna finita`() {
    assertNull(WatchUpdateTexts.line(null, canRetry = false))
    assertNull(WatchUpdateTexts.line(status(WatchInstallPhase.Installed), canRetry = false))
    assertNull(WatchUpdateTexts.line(status(WatchInstallPhase.Decline, reason = "busy"), canRetry = false))
  }

  @Test
  fun `la ricezione dice la versione e la percentuale`() {
    val line = WatchUpdateTexts.line(status(WatchInstallPhase.Receiving, progress = 0.42f), canRetry = false)!!
    assertEquals("Ricevo l'aggiornamento", line.title)
    assertEquals("8.0.1 · 42%", line.subtitle)
    assertFalse(line.actionable)
  }

  @Test
  fun `la conferma in attesa si tocca`() {
    val line = WatchUpdateTexts.line(status(WatchInstallPhase.AwaitingConfirmation), canRetry = false)!!
    assertTrue(line.actionable)
    assertTrue(line.subtitle.contains("8.0.1"))
  }

  @Test
  fun `un errore si riprova solo col file verificato ancora li'`() {
    val retry = WatchUpdateTexts.line(status(WatchInstallPhase.Failed, reason = "install-aborted"), canRetry = true)!!
    assertTrue(retry.actionable)
    assertTrue(retry.subtitle.endsWith("Tocca per riprovare."))
    val stuck = WatchUpdateTexts.line(status(WatchInstallPhase.Failed, reason = "checksum"), canRetry = false)!!
    assertFalse(stuck.actionable)
    assertEquals("Il file arrivato è danneggiato.", stuck.subtitle)
  }

  @Test
  fun `una parola sconosciuta e' un errore imprevisto`() {
    assertEquals("Errore imprevisto.", WatchUpdateTexts.reason("qualcosa di nuovo"))
    assertEquals("Errore imprevisto.", WatchUpdateTexts.reason(null))
  }

  @Test
  fun `conosce tutti i motivi dell'installazione, come il telefono`() {
    assertEquals("Il file non è un'app valida per l'orologio.", WatchUpdateTexts.reason("install-invalid"))
    assertEquals("Installazione non riuscita.", WatchUpdateTexts.reason("install"))
  }
}
