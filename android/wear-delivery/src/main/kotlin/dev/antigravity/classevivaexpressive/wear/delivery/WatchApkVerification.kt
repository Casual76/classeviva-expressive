package dev.antigravity.classevivaexpressive.wear.delivery

import java.io.File
import java.security.MessageDigest

/**
 * Quello che Android legge di un APK su disco ([AndroidApkInspector]): il pacchetto, la versione, le impronte SHA-256
 * dei certificati di chi l'ha firmato e il segno dell'app orologio.
 */
public data class ApkFacts(
  val packageName: String,
  val versionName: String?,
  val versionCode: Long,
  val signerDigests: Set<String>,
  /** Il meta-data booleano che l'app dice di avere nel manifest dell'orologio (telefono e orologio hanno lo stesso id). */
  val watchBuild: Boolean,
)

/**
 * Chi legge gli APK e chi e' l'app che controlla: Android ([AndroidApkInspector]) o, nelle prove, un finto. E' quello
 * che la verifica e le due macchine (telefono e orologio) chiedono ad Android.
 */
public interface WatchApkIdentity {
  /** Quello che Android legge di [file], o `null` se non e' un APK che sa leggere. */
  public fun inspect(file: File): ApkFacts?

  /** Le impronte dei certificati di questa app: la firma che ogni APK dell'orologio deve avere. */
  public fun ownSigners(): Set<String>

  /** Il versionCode di questa app com'e' installata. */
  public fun ownVersionCode(): Long

  /** Il nome della versione di questa app com'e' installata. */
  public fun ownVersionName(): String
}

/** I tetti della consegna. */
public object WatchDeliveryLimits {
  /**
   * La dimensione massima di un APK dell'orologio: l'app e' sui 5 MB, e un numero assurdo nel manifest o in un'offerta
   * non deve far scaricare (o riempire l'orologio di) centinaia di MB.
   */
  public const val MaxApkBytes: Long = 100L * 1024 * 1024
}

/**
 * Che cosa deve essere un APK per passare: il pacchetto, il versionCode annunciato (e, se c'e' un'app installata, piu'
 * alto del suo), l'impronta e la dimensione del manifest o dell'offerta, e la firma uguale a quella dell'app che
 * controlla (telefono e orologio hanno la stessa chiave: senza, il Data Layer non li fa parlare e Android rifiuta
 * l'aggiornamento).
 */
public data class WatchApkExpectation(
  val packageName: String,
  val versionCode: Long,
  val sha256: String,
  /** I byte attesi; 0 = non si controlla (non succede mai nella consegna: manifest e offerta la danno sempre). */
  val sizeBytes: Long,
  val signerDigests: Set<String>,
  /** Il versionCode gia' installato sull'orologio: l'APK deve essere piu' nuovo. `null` per la prima installazione. */
  val newerThanVersionCode: Long? = null,
)

/** Perche' un APK non passa. [token] e' la parola che viaggia fra telefono e orologio e finisce nei registri. */
public enum class WatchApkRejection(public val token: String) {
  MissingChecksum("missing-checksum"),
  Size("invalid-size"),
  Checksum("checksum"),
  NotAnApk("not-an-apk"),
  WrongPackage("wrong-package"),
  NotAWatchBuild("not-a-watch-apk"),
  WrongVersion("wrong-version"),
  NotNewer("older"),
  WrongSignature("wrong-signature"),
  ;

  public companion object {
    public fun fromToken(token: String?): WatchApkRejection? = entries.firstOrNull { it.token == token }
  }
}

/**
 * La verifica dell'APK: la seconda delle quattro parti della consegna. La stessa sul telefono (prima di offrire e prima
 * della prima installazione) e sull'orologio (prima di installare): un controllo solo, che non puo' divergere.
 *
 * L'ordine conta: prima cio' che non chiede di aprire l'APK (impronta attesa, dimensione, impronta vera), poi cio' che
 * chiede ad Android di leggerlo. Un file sbagliato si ferma al primo controllo che lo prende. [inspect] e [digest] sono
 * passati da fuori: la regola si prova sulla JVM, Android e' in [AndroidApkInspector].
 */
public class WatchApkVerifier(
  private val inspect: (File) -> ApkFacts?,
  private val digest: (File) -> String = Sha256::of,
) {
  /**
   * Il motivo per cui [file] non e' l'APK [expected], o `null` se lo e'. L'impronta si calcola sempre qui, dal file:
   * un'impronta passata da fuori farebbe saltare proprio il controllo che conta.
   */
  public fun verify(file: File, expected: WatchApkExpectation): WatchApkRejection? {
    if (!Sha256.isHex(expected.sha256)) return WatchApkRejection.MissingChecksum
    if (expected.sizeBytes > 0 && file.length() != expected.sizeBytes) return WatchApkRejection.Size
    val actual = digest(file)
    if (!actual.equals(expected.sha256, ignoreCase = true)) return WatchApkRejection.Checksum
    val facts = inspect(file) ?: return WatchApkRejection.NotAnApk
    if (facts.packageName != expected.packageName) return WatchApkRejection.WrongPackage
    if (!facts.watchBuild) return WatchApkRejection.NotAWatchBuild
    if (facts.versionCode != expected.versionCode) return WatchApkRejection.WrongVersion
    expected.newerThanVersionCode?.let { installed -> if (facts.versionCode <= installed) return WatchApkRejection.NotNewer }
    val ours = expected.signerDigests.mapTo(mutableSetOf()) { it.lowercase() }
    val theirs = facts.signerDigests.mapTo(mutableSetOf()) { it.lowercase() }
    if (ours.isEmpty() || theirs.isEmpty() || ours != theirs) return WatchApkRejection.WrongSignature
    return null
  }
}

/** SHA-256 in esadecimale minuscolo, come lo scrivono il manifest e l'offerta. */
internal object Sha256 {
  private const val BufferBytes = 64 * 1024

  fun of(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
      val buffer = ByteArray(BufferBytes)
      while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        digest.update(buffer, 0, read)
      }
    }
    return hex(digest.digest())
  }

  fun of(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

  /** Vero per 64 cifre esadecimali (maiuscole o minuscole). */
  fun isHex(value: String?): Boolean =
    value != null && value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

  private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}
