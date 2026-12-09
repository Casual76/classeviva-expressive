package dev.antigravity.classevivaexpressive.wear.delivery.phone

import dev.antigravity.classevivaexpressive.wear.delivery.WatchApkRejection
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallPhase
import dev.antigravity.classevivaexpressive.wear.delivery.WatchInstallStatus
import dev.antigravity.classevivaexpressive.wear.delivery.WatchManifestResult
import dev.antigravity.classevivaexpressive.wear.delivery.WatchRelease
import dev.antigravity.classevivaexpressive.wear.delivery.WatchReleaseVerdict
import dev.antigravity.classevivaexpressive.wear.delivery.WatchVersions

/**
 * Perche' un aggiornamento dell'orologio non e' andato, in categorie che l'app trasforma in una frase. Il dettaglio
 * tecnico (la parola dell'orologio, il genere del guasto del download) resta in [WatchUpdatePhase.Failed.detail], per i
 * registri: non si mostra.
 */
public enum class WatchDeliveryFailure {
  /** Nessun orologio collegato con l'app. */
  NoWatch,

  /** L'orologio e' collegato ma non risponde (lontano, spento, Bluetooth giu'). */
  WatchNotNearby,
  ManifestUnreachable,
  ManifestMalformed,

  /** Il download si e' fermato per la rete o per il server. */
  Network,

  /** Il file indicato dal manifest non c'e' (404) o non si puo' leggere. */
  DownloadMissing,

  /** I byte arrivati non sono quelli annunciati (SHA-256 o dimensione). */
  Corrupt,

  /** Non e' l'APK dell'orologio di questa app (pacchetto, segno, versione). */
  Invalid,

  /** Firmato con un'altra chiave: Android non lo installerebbe come aggiornamento. */
  Signature,

  /** Spazio finito, sul telefono o sull'orologio. */
  Storage,

  /** L'offerta non e' arrivata all'orologio. */
  OfferNotDelivered,

  /** Il trasferimento Bluetooth si e' interrotto. */
  Transfer,

  /** L'app sull'orologio non ha il permesso di installare (serve la prima installazione dal telefono o dal PC). */
  InstallPermission,

  /** C'e' gia' un'installazione con un'altra firma: va tolta a mano. */
  InstallConflict,

  /** Android ha rifiutato o annullato l'installazione. */
  InstallFailed,

  /** L'orologio sta gia' installando un'altra versione. */
  Busy,

  /** L'orologio ha gia' una versione piu' nuova. */
  WatchNewer,

  /** L'orologio ha aspettato l'APK troppo a lungo. */
  Expired,

  /** L'app sull'orologio e' stata chiusa a meta' installazione. */
  Interrupted,
  Unknown,
}

/**
 * Dove e' l'aggiornamento dell'orologio, visto dal telefono. Non dice niente su come mostrarlo: lo decide l'app.
 *
 * [release] e' la build di cui si parla, quando ce n'e' una.
 */
public sealed interface WatchUpdatePhase {
  public val release: WatchRelease? get() = null

  /** Non si e' ancora guardato (un processo nuovo, prima del controllo). */
  public data object Idle : WatchUpdatePhase
  public data object Checking : WatchUpdatePhase

  /** Il manifest non c'e' o non ha voci: nessuna build per l'orologio pubblicata. Non e' un errore. */
  public data object NotPublished : WatchUpdatePhase
  public data class UpToDate(val versionName: String, val versionCode: Long) : WatchUpdatePhase

  /** L'orologio ha una build piu' nuova di quella pubblicata: non si propone niente. */
  public data class WatchAhead(val versionName: String, val versionCode: Long, override val release: WatchRelease) : WatchUpdatePhase
  public data class Available(override val release: WatchRelease) : WatchUpdatePhase

  /** Il telefono scarica la build. [waitingForWifi]: l'aggiornamento automatico aspetta una rete che non costa. */
  public data class Downloading(override val release: WatchRelease, val progress: Float?, val waitingForWifi: Boolean = false) : WatchUpdatePhase

  /** Scaricata e verificata, offerta all'orologio: si aspetta la sua risposta. */
  public data class Offered(override val release: WatchRelease) : WatchUpdatePhase
  public data class Sending(override val release: WatchRelease, val progress: Float?) : WatchUpdatePhase
  public data class Installing(override val release: WatchRelease) : WatchUpdatePhase

  /** Android chiede una conferma sull'orologio. */
  public data class AwaitingConfirmation(override val release: WatchRelease) : WatchUpdatePhase
  public data class Installed(val versionName: String, val versionCode: Long) : WatchUpdatePhase

  /** Sull'orologio gli aggiornamenti automatici sono spenti: un'offerta automatica e' stata rifiutata. */
  public data object AutoUpdateOff : WatchUpdatePhase
  public data class Failed(val failure: WatchDeliveryFailure, override val release: WatchRelease? = null, val detail: String = "") : WatchUpdatePhase
}

/** Che fare di un download gia' in coda quando se ne chiede uno. */
public enum class EnqueueChoice { Keep, Replace }

/**
 * Le regole del telefono, senza Android: cosa dice un controllo del manifest, come uno stato dell'orologio fa avanzare
 * la fase, quando un saluto chiude cio' che era in sospeso, quali parole diventano quali motivi. La macchina che le usa
 * e' [WatchDeliveryPhone].
 */
public object PhoneDeliveryRules {

  /** La fase dopo un controllo del manifest, con l'orologio a [installedVersionCode]. */
  public fun afterCheck(installedVersionCode: Long, installedVersionName: String, result: WatchManifestResult): WatchUpdatePhase =
    when (result) {
      is WatchManifestResult.Found -> when (WatchVersions.verdict(installedVersionCode, result.release)) {
        WatchReleaseVerdict.UpdateAvailable -> WatchUpdatePhase.Available(result.release)
        WatchReleaseVerdict.UpToDate -> WatchUpdatePhase.UpToDate(installedVersionName, installedVersionCode)
        WatchReleaseVerdict.WatchAhead -> WatchUpdatePhase.WatchAhead(installedVersionName, installedVersionCode, result.release)
      }
      WatchManifestResult.NotPublished -> WatchUpdatePhase.NotPublished
      is WatchManifestResult.Malformed -> WatchUpdatePhase.Failed(WatchDeliveryFailure.ManifestMalformed, detail = result.reason)
      is WatchManifestResult.Unreachable -> WatchUpdatePhase.Failed(WatchDeliveryFailure.ManifestUnreachable, detail = result.reason)
    }

  /**
   * La fase dopo uno [status] dell'orologio sulla build [offered] (quella che il telefono ha offerto). Uno stato di
   * un'altra versione, o senza un'offerta, non cambia niente: e' di una consegna vecchia.
   */
  public fun onStatus(current: WatchUpdatePhase, offered: WatchRelease?, status: WatchInstallStatus): WatchUpdatePhase {
    if (offered == null || status.versionCode != offered.versionCode) return current
    return when (status.phase) {
      WatchInstallPhase.Accept -> if (current is WatchUpdatePhase.Sending) current else WatchUpdatePhase.Sending(offered, null)
      WatchInstallPhase.Receiving -> when (current) {
        // Un avanzamento arrivato in ritardo non riporta indietro un'installazione gia' partita.
        is WatchUpdatePhase.Installing, is WatchUpdatePhase.AwaitingConfirmation, is WatchUpdatePhase.Installed,
        is WatchUpdatePhase.Failed,
        -> current
        else -> {
          val before = (current as? WatchUpdatePhase.Sending)?.progress ?: 0f
          WatchUpdatePhase.Sending(offered, maxOf(before, status.progress.coerceIn(0f, 1f)))
        }
      }
      WatchInstallPhase.Installing -> WatchUpdatePhase.Installing(offered)
      WatchInstallPhase.AwaitingConfirmation -> WatchUpdatePhase.AwaitingConfirmation(offered)
      WatchInstallPhase.Installed -> WatchUpdatePhase.Installed(status.versionName.ifBlank { offered.versionName }, offered.versionCode)
      WatchInstallPhase.Decline -> when (status.reason) {
        "already-current" -> WatchUpdatePhase.UpToDate(offered.versionName, offered.versionCode)
        "auto-update-off" -> WatchUpdatePhase.AutoUpdateOff
        else -> WatchUpdatePhase.Failed(failureOf(status.reason), offered, status.reason.orEmpty())
      }
      WatchInstallPhase.Failed -> WatchUpdatePhase.Failed(failureOf(status.reason), offered, status.reason.orEmpty())
      else -> current
    }
  }

  /**
   * Il saluto dell'orologio (che dice la versione che ha adesso) chiude una consegna rimasta in sospeso: l'«installata»
   * perso col processo che l'aggiornamento ha sostituito, o un orologio aggiornato per un'altra strada. Null se non
   * c'e' niente da chiudere.
   */
  public fun settle(current: WatchUpdatePhase, helloVersionCode: Long, helloVersionName: String): WatchUpdatePhase? {
    val pending = when (current) {
      is WatchUpdatePhase.Available, is WatchUpdatePhase.Downloading, is WatchUpdatePhase.Offered,
      is WatchUpdatePhase.Sending, is WatchUpdatePhase.Installing, is WatchUpdatePhase.AwaitingConfirmation,
      is WatchUpdatePhase.Failed,
      -> current.release ?: return null
      else -> return null
    }
    return when {
      helloVersionCode < pending.versionCode -> null
      helloVersionCode == pending.versionCode && current !is WatchUpdatePhase.Available ->
        WatchUpdatePhase.Installed(helloVersionName, helloVersionCode)
      else -> WatchUpdatePhase.UpToDate(helloVersionName, helloVersionCode)
    }
  }

  /** Vero mentre una consegna e' in corso: un altro controllo non la deve sostituire. */
  public fun isInFlight(phase: WatchUpdatePhase): Boolean = when (phase) {
    is WatchUpdatePhase.Downloading, is WatchUpdatePhase.Offered, is WatchUpdatePhase.Sending,
    is WatchUpdatePhase.Installing, is WatchUpdatePhase.AwaitingConfirmation,
    -> true
    else -> false
  }

  /** La parola dell'orologio (o del telefono stesso) come motivo. Una parola che non si conosce e' [WatchDeliveryFailure.Unknown]. */
  public fun failureOf(token: String?): WatchDeliveryFailure {
    val word = token?.trim().orEmpty()
    WatchApkRejection.fromToken(word)?.let { return failureOf(it) }
    return when {
      word == "transfer-interrupted" || word == "transfer-timeout" || word.startsWith("receive") ||
        word.startsWith("send") -> WatchDeliveryFailure.Transfer
      word == "install-permission" -> WatchDeliveryFailure.InstallPermission
      word == "install-conflict" -> WatchDeliveryFailure.InstallConflict
      word == "install-storage" -> WatchDeliveryFailure.Storage
      word == "install-interrupted" -> WatchDeliveryFailure.Interrupted
      word.startsWith("install") || word == "confirmation-unavailable" -> WatchDeliveryFailure.InstallFailed
      word == "offer-expired" -> WatchDeliveryFailure.Expired
      word == "busy" -> WatchDeliveryFailure.Busy
      word == "watch-not-nearby" -> WatchDeliveryFailure.WatchNotNearby
      word == "no-watch" -> WatchDeliveryFailure.NoWatch
      word == "offer-not-delivered" || word == "offer-timeout" -> WatchDeliveryFailure.OfferNotDelivered
      else -> WatchDeliveryFailure.Unknown
    }
  }

  public fun failureOf(rejection: WatchApkRejection): WatchDeliveryFailure = when (rejection) {
    WatchApkRejection.Checksum, WatchApkRejection.Size -> WatchDeliveryFailure.Corrupt
    WatchApkRejection.WrongSignature -> WatchDeliveryFailure.Signature
    WatchApkRejection.NotNewer -> WatchDeliveryFailure.WatchNewer
    WatchApkRejection.MissingChecksum, WatchApkRejection.NotAnApk, WatchApkRejection.WrongPackage,
    WatchApkRejection.NotAWatchBuild, WatchApkRejection.WrongVersion,
    -> WatchDeliveryFailure.Invalid
  }

  /** Il genere del guasto di un download di `engine-transfer` (`FluidTransferFailure.kind`) come motivo. */
  public fun downloadFailure(kind: String?): WatchDeliveryFailure = when (kind) {
    "network", "server" -> WatchDeliveryFailure.Network
    "integrity" -> WatchDeliveryFailure.Corrupt
    "storage" -> WatchDeliveryFailure.Storage
    "not-found", "unauthorized" -> WatchDeliveryFailure.DownloadMissing
    else -> WatchDeliveryFailure.Unknown
  }

  /** Se e' ora di un controllo automatico. Un orologio di sistema tornato indietro non blocca i controlli per sempre. */
  public fun checkDue(lastCheckedAtMillis: Long, nowMillis: Long, intervalMillis: Long): Boolean =
    nowMillis < lastCheckedAtMillis || nowMillis - lastCheckedAtMillis >= intervalMillis

  /**
   * Che fare di un download gia' chiesto ([previousKey], chiesto a mano se [previousByUser]) quando se ne chiede uno con
   * [key]. Lo stesso, chiesto di nuovo, resta. Un altro (un'altra build) prende il suo posto. Lo stesso chiesto a mano
   * mentre aspettava il Wi-Fi da automatico si rifa' senza il vincolo: chi ha toccato voleva «adesso».
   */
  public fun enqueueChoice(previousKey: String?, previousByUser: Boolean, key: String, byUser: Boolean): EnqueueChoice = when {
    previousKey != null && previousKey != key -> EnqueueChoice.Replace
    previousKey == key && byUser && !previousByUser -> EnqueueChoice.Replace
    else -> EnqueueChoice.Keep
  }
}
