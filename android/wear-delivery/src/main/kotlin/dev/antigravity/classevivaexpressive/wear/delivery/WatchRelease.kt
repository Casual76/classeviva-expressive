package dev.antigravity.classevivaexpressive.wear.delivery

/**
 * La linea di rilascio che segue l'orologio: la stessa del telefono (una sola impostazione per tutti e due).
 *
 * Viaggia come parola e non come numero d'ordine: un canale nuovo, un giorno, lo legge come [Stable] un orologio che non
 * lo conosce, invece di rifiutare l'offerta intera.
 */
public enum class WatchChannel(public val word: String) {
  Stable("stable"),
  Beta("beta"),
  ;

  public companion object {
    /** [word] come canale; tutto cio' che non e' «beta» (anche vuoto o sconosciuto) e' [Stable]. */
    public fun parse(word: String?): WatchChannel = if (word?.trim().equals(Beta.word, ignoreCase = true)) Beta else Stable
  }
}

/**
 * Una build per l'orologio come la pubblica `manifest-wear.json`, gia' risolta in qualcosa che si scarica.
 *
 * [versionCode] e' la verita': «piu' nuova» vuol dire versionCode piu' alto, mai il confronto dei nomi. Il nome della
 * versione e' per le persone, e due build dello stesso giorno possono averlo uguale.
 */
public data class WatchRelease(
  val versionName: String,
  val versionCode: Long,
  val sizeBytes: Long,
  /** SHA-256 esadecimale minuscolo dell'APK. Obbligatorio: senza, la build non e' una build per l'orologio. */
  val sha256: String,
  /** Solo https. */
  val downloadUrl: String,
  val changelog: String = "",
  val releaseDate: String = "",
  /** Da quale voce del manifest viene (il canale beta puo' ricadere sulla stabile). */
  val channel: WatchChannel = WatchChannel.Stable,
)

/**
 * Cosa ha detto il manifest. «Nessuna build pubblicata» ([NotPublished]) non e' un errore: e' la risposta di un manifest
 * che non c'e' ancora (404) o non ha voci, e la pagina la dice cosi', senza «Riprova».
 */
public sealed interface WatchManifestResult {
  public data class Found(val release: WatchRelease) : WatchManifestResult
  public data object NotPublished : WatchManifestResult

  /** C'e' ma non si puo' usare: JSON rotto, un altro pacchetto, una voce senza versionCode, SHA-256 o dimensione. */
  public data class Malformed(val reason: String) : WatchManifestResult

  /** Non si e' potuto leggere (rete, server). Si riprova. */
  public data class Unreachable(val reason: String) : WatchManifestResult
}

/** Una build rispetto a quella sull'orologio. */
public enum class WatchReleaseVerdict { UpdateAvailable, UpToDate, WatchAhead }

public object WatchVersions {
  /**
   * [release] rispetto al versionCode installato sull'orologio ([installedVersionCode], `null` se l'app non c'e').
   * [WatchReleaseVerdict.WatchAhead]: l'orologio ha una build piu' nuova di quella pubblicata (una prova a mano, una
   * beta): non si propone niente, e soprattutto non si scende di versione.
   */
  public fun verdict(installedVersionCode: Long?, release: WatchRelease): WatchReleaseVerdict = when {
    installedVersionCode == null -> WatchReleaseVerdict.UpdateAvailable
    release.versionCode > installedVersionCode -> WatchReleaseVerdict.UpdateAvailable
    release.versionCode == installedVersionCode -> WatchReleaseVerdict.UpToDate
    else -> WatchReleaseVerdict.WatchAhead
  }
}
