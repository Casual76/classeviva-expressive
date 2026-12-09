package dev.antigravity.classevivaexpressive.wear.delivery.watch

import dev.antigravity.classevivaexpressive.wear.delivery.Sha256
import dev.antigravity.classevivaexpressive.wear.delivery.WatchDeliveryLimits
import dev.antigravity.classevivaexpressive.wear.delivery.WatchApkOffer
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallPhase
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallStatus

/** Che cosa fa l'orologio con un'offerta. */
public sealed interface OfferDecision {
  /** La vuole: il telefono apra il canale. */
  public data object Accept : OfferDecision

  /** Ha gia' verificato lo stesso APK (una ricezione finita prima che il processo morisse): installa, senza ricevere. */
  public data object InstallReady : OfferDecision

  /** La stessa versione e' gia' in corso: si ripete al telefono dove si e' arrivati. */
  public data class Resume(val status: WatchInstallStatus) : OfferDecision

  /** No, col motivo che il telefono trasforma in frase. */
  public data class Decline(val reason: String) : OfferDecision
}

/** L'esito di una sessione di PackageInstaller come fase della consegna. */
public data class InstallOutcome(val phase: String, val reason: String?)

/**
 * Le regole dell'orologio, senza Android: decidere un'offerta, rileggere lo stato dopo un riavvio del processo,
 * tradurre l'esito di PackageInstaller, decidere l'aggiornamento da solo. La macchina che le usa e' [WatchSelfInstaller].
 */
public object WatchInstallRules {
  /** Le fasi in cui l'orologio e' occupato con una versione: un'offerta di un'altra versione aspetta. */
  private val Busy = setOf(WatchInstallPhase.Receiving, WatchInstallPhase.Installing, WatchInstallPhase.AwaitingConfirmation)

  private const val WeekMillis: Long = 7L * 24 * 60 * 60 * 1000

  private val TransientSelfUpdateFailures = setOf("download", "manifest-unreachable", "install-storage")

  public fun decideOffer(
    offer: WatchApkOffer,
    installedVersionCode: Long,
    autoUpdate: Boolean,
    current: WatchInstallStatus?,
    readyVersionCode: Long?,
  ): OfferDecision = when {
    !Sha256.isHex(offer.sha256) -> OfferDecision.Decline("missing-checksum")
    offer.sizeBytes !in 1..WatchDeliveryLimits.MaxApkBytes -> OfferDecision.Decline("invalid-size")
    // Android non scende di versione: una build piu' vecchia non si chiede nemmeno.
    offer.versionCode < installedVersionCode -> OfferDecision.Decline("older")
    offer.versionCode == installedVersionCode -> OfferDecision.Decline("already-current")
    // Spenti sull'orologio: si rifiuta solo cio' che nessuno ha chiesto. Quello chiesto dal telefono passa.
    !offer.requestedByUser && !autoUpdate -> OfferDecision.Decline("auto-update-off")
    current != null && current.phase in Busy ->
      if (current.versionCode == offer.versionCode) OfferDecision.Resume(current) else OfferDecision.Decline("busy")
    readyVersionCode == offer.versionCode -> OfferDecision.InstallReady
    else -> OfferDecision.Accept
  }

  /**
   * Lo stato salvato [saved] riletto in un processo nuovo, con l'app ora a [installedVersionCode].
   *
   * Uno stato di una versione gia' superata non vale piu' (null); quello della versione ora installata e' «installata»
   * (l'aggiornamento ha sostituito il processo che doveva dirlo). Una ricezione a meta' non riprende da sola: il
   * processo che riceveva non c'e' piu'. Un'installazione mai consegnata ad Android e' interrotta, e l'APK verificato
   * resta per riprovare.
   */
  public fun restore(
    saved: WatchInstallStatus?,
    installedVersionCode: Long,
    sessionCommitted: Boolean,
    sessionExists: Boolean = true,
  ): WatchInstallStatus? {
    saved ?: return null
    if (installedVersionCode > saved.versionCode) return null
    if (installedVersionCode == saved.versionCode) {
      return if (saved.phase == WatchInstallPhase.Installed) saved else saved.copy(phase = WatchInstallPhase.Installed, progress = 0f, reason = null)
    }
    return when (saved.phase) {
      WatchInstallPhase.Receiving, WatchInstallPhase.Accept ->
        saved.copy(phase = WatchInstallPhase.Failed, reason = "transfer-interrupted")
      WatchInstallPhase.Installing ->
        if (sessionCommitted) saved else saved.copy(phase = WatchInstallPhase.Failed, reason = "install-interrupted")
      // La conferma vive nella sessione: senza sessione non c'e' piu' niente da confermare, si riprova con l'APK tenuto.
      WatchInstallPhase.AwaitingConfirmation ->
        if (sessionExists) saved else saved.copy(phase = WatchInstallPhase.Failed, reason = "install-interrupted")
      else -> saved
    }
  }

  /** L'`EXTRA_STATUS` di PackageInstaller (i valori di `PackageInstaller.STATUS_*`) come fase e motivo. */
  public fun installOutcome(packageInstallerStatus: Int): InstallOutcome = when (packageInstallerStatus) {
    0 -> InstallOutcome(WatchInstallPhase.Installed, null)
    -1 -> InstallOutcome(WatchInstallPhase.AwaitingConfirmation, null)
    2 -> InstallOutcome(WatchInstallPhase.Failed, "install-blocked")
    // Android dice ABORTED sia per «Annulla» sia per Play Protect che blocca: non si distinguono.
    3 -> InstallOutcome(WatchInstallPhase.Failed, "install-aborted")
    4 -> InstallOutcome(WatchInstallPhase.Failed, "install-invalid")
    // Firma o versione in conflitto con l'app installata: un'installazione con un'altra chiave, da togliere a mano.
    5 -> InstallOutcome(WatchInstallPhase.Failed, "install-conflict")
    6 -> InstallOutcome(WatchInstallPhase.Failed, "install-storage")
    7 -> InstallOutcome(WatchInstallPhase.Failed, "install-incompatible")
    else -> InstallOutcome(WatchInstallPhase.Failed, "install")
  }

  /**
   * Se l'aggiornamento da solo, finito con [reason], va ritentato presto. Solo i guasti che passano (rete, manifest
   * irraggiungibile, spazio): una firma sbagliata, un permesso mancante o un «Annulla» non cambiano riprovando, e il
   * lavoro aspetta il giro dopo invece di consumare batteria.
   */
  public fun selfUpdateRetry(reason: String?): Boolean = reason in TransientSelfUpdateFailures

  /**
   * Se l'orologio deve aggiornarsi da solo: solo col telefono assente da una settimana. Col telefono vicino e' lui che
   * se ne accorge e manda la build: la stessa non si scarica due volte su due radio.
   */
  public fun selfUpdateDue(phoneSeenAtMillis: Long, nowMillis: Long, autoUpdate: Boolean): Boolean =
    autoUpdate && nowMillis - phoneSeenAtMillis >= WeekMillis
}

/**
 * Quali avanzamenti di una ricezione vale la pena dire: ognuno e' una scrittura su disco, una notifica e un messaggio
 * Bluetooth al telefono. Uno ogni [stepPercent] punti, sempre il primo e l'ultimo, e uno ogni [quietMillis] se va piano.
 */
public class ProgressThrottle(private val stepPercent: Int = 5, private val quietMillis: Long = 5_000L) {
  private var lastPercent = -1
  private var lastAt = 0L

  public fun accept(percent: Int, nowMillis: Long): Boolean {
    val worth = lastPercent < 0 ||
      percent >= 100 ||
      percent - lastPercent >= stepPercent ||
      (percent != lastPercent && nowMillis - lastAt >= quietMillis)
    if (!worth) return false
    lastPercent = percent
    lastAt = nowMillis
    return true
  }
}
