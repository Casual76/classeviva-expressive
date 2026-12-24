package dev.antigravity.classevivaexpressive.core.datastore

import android.content.Context
import android.provider.Settings
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dev.antigravity.fluidengine.vault.FluidVault
import dev.antigravity.fluidengine.vault.VaultAccess
import dev.antigravity.fluidengine.vault.VaultException
import dev.antigravity.fluidengine.vault.VaultLabels
import dev.antigravity.fluidengine.vault.VaultSection
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val VaultSessionSectionName = "session"
private const val VaultSessionEnvelopeKey = "session_vault_v1"
private const val LegacyEncryptedPrefsName = "classeviva_secure_session"

@Serializable
internal data class VaultSessionEnvelope(
  val version: Int = 1,
  val snapshot: String? = null,
)

/**
 * Ponte in sola lettura + pulizia post-migrazione verso le vecchie `EncryptedSharedPreferences`
 * (`security-crypto` alpha). Non viene mai aperto su installazioni nuove ne' dopo che la cassaforte
 * `:engine-vault` contiene il proprio envelope [VaultSessionEnvelope].
 */
internal interface LegacySessionBridge {
  fun exists(): Boolean
  fun readSnapshot(): String?
  fun readLegacySession(): String?
  fun readLegacyCredentials(): StoredCredentials?
  fun recoverBeforeRead(): Boolean
  fun clearAndDeleteBestEffort()
}

internal class AndroidLegacyEncryptedPrefsBridge(
  private val context: Context,
) : LegacySessionBridge {
  private val appContext = context.applicationContext ?: context
  private val prefsFile: File
    get() = File(appContext.applicationInfo.dataDir, "shared_prefs/$LegacyEncryptedPrefsName.xml")
  private val backupPrefsFile: File
    get() = File("${prefsFile.path}.bak")

  private val preferences by lazy {
    EncryptedSharedPreferences.create(
      appContext,
      LegacyEncryptedPrefsName,
      MasterKey.Builder(appContext).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
      EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
      EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )
  }

  private val durable by lazy {
    RollbackSessionPersistence(
      access = object : SessionPreferenceAccess {
        override fun readValues(): Map<String, String?> =
          SessionPreferenceKeys.associateWith { preferences.getString(it, null) }

        override fun commitValues(values: Map<String, String?>): Boolean = preferences.edit().apply {
          SessionPreferenceKeys.forEach { key ->
            values[key]?.let { putString(key, it) } ?: remove(key)
          }
        }.commit()
      },
      monitor = AndroidSessionPersistenceMonitors.forFile(prefsFile.path),
    )
  }

  override fun exists(): Boolean = prefsFile.exists() || backupPrefsFile.exists()
  override fun readSnapshot(): String? = durable.readSnapshot()
  override fun readLegacySession(): String? = durable.readLegacySession()
  override fun readLegacyCredentials(): StoredCredentials? = durable.readLegacyCredentials()
  override fun recoverBeforeRead(): Boolean = if (!exists()) true else durable.recoverBeforeRead()

  override fun clearAndDeleteBestEffort() {
    runCatching { durable.commit(null) }
    runCatching { appContext.deleteSharedPreferences(LegacyEncryptedPrefsName) }
    runCatching { prefsFile.delete() }
    runCatching { backupPrefsFile.delete() }
  }
}

/**
 * Se il telefono e' stato riavviato da quando l'accesso non si apre. Un guasto passeggero del Keystore spesso finisce con un
 * riavvio: finche' non lo si e' provato, l'archivio non si puo' dare per perso.
 */
internal interface RestartWitness {
  /** L'archivio non si e' aperto. Conta la prima volta. */
  fun failed()
  /** Si e' aperto: si ricomincia a contare. */
  fun recovered()
  fun restartedSinceFirstFailure(): Boolean

  object Never : RestartWitness {
    override fun failed() = Unit
    override fun recovered() = Unit
    override fun restartedSinceFirstFailure() = false
  }
}

/** Il conto dei riavvii alla prima apertura fallita sta nel nome di un file vuoto: si lascia scrivere anche a telefono pieno. */
internal class FileRestartWitness(private val dir: () -> File, private val restarts: () -> Int?) : RestartWitness {
  private fun firstFailure(): File? = dir().listFiles { file -> file.name.startsWith(FirstFailurePrefix) }?.firstOrNull()

  override fun failed() {
    if (firstFailure() == null) runCatching { File(dir(), "$FirstFailurePrefix${restarts() ?: "unknown"}").createNewFile() }
  }

  override fun recovered() {
    firstFailure()?.delete()
  }

  override fun restartedSinceFirstFailure(): Boolean {
    val then = firstFailure()?.name?.removePrefix(FirstFailurePrefix) ?: return false
    // Un conto che non si legge vale come un riavvio: un telefono che non li conta non deve chiudere fuori nessuno.
    return then != restarts()?.toString()
  }

  private companion object {
    const val FirstFailurePrefix = "access-closed-since-restart-"
  }
}

/**
 * Persistenza cifrata di [SessionStore] basata su `:engine-vault` (`VaultAccess.Device()`, cifratura
 * AES-256-GCM con chiave Keystore/StrongBox e scrittura atomica `fsync` + `ATOMIC_MOVE` in
 * `noBackupFilesDir/fluid-vault/default/session/values.fv`), con migrazione trasparente e fail-closed
 * dalle vecchie `EncryptedSharedPreferences`.
 */
internal class VaultSessionPersistence(
  private val sectionProvider: () -> VaultSection,
  private val legacy: LegacySessionBridge? = null,
  /** Il file dei valori della sezione: se c'e', la cassaforte ha gia' tenuto un accesso, anche se adesso non si apre. */
  private val valuesFile: () -> File,
  /** Un file vuoto: c'e' da quando la cassaforte ha preso il posto del vecchio archivio, che da allora non vale piu'. */
  private val legacyRetiredFile: () -> File,
  private val restarts: RestartWitness = RestartWitness.Never,
) : SecureSessionPersistence {

  /** Uno per processo, non per istanza: due archivi aperti insieme sugli stessi file si svuoterebbero la cassaforte a vicenda. */
  private val lock get() = ProcessLock
  private val json = Json { ignoreUnknownKeys = false; encodeDefaults = true }

  private fun readEnvelopeLocked(): VaultSessionEnvelope? {
    val raw = runBlocking(Dispatchers.IO) {
      sectionProvider().values.getString(VaultSessionEnvelopeKey)
    } ?: return null
    val decoded = runCatching { json.decodeFromString<VaultSessionEnvelope>(raw) }.getOrNull()
      ?: throw SecureSessionStorageException()
    if (decoded.version != 1) throw SecureSessionStorageException()
    return decoded
  }

  private fun writeEnvelopeLocked(snapshot: String?): Boolean {
    val encoded = json.encodeToString(VaultSessionEnvelope(version = 1, snapshot = snapshot))
    return try {
      runBlocking(Dispatchers.IO) {
        sectionProvider().values.putString(VaultSessionEnvelopeKey, encoded)
      }
      true
    } catch (_: Throwable) {
      // `VaultValues.edit` aggiorna la cache in memoria prima di `save()`: in caso di errore su
      // disco, `section.lock()` svuota subito la cache in RAM cosi' la lettura successiva rilegge
      // esclusivamente lo stato durevole su disco.
      runCatching { sectionProvider().lock() }
      false
    }
  }

  /**
   * Se il vecchio archivio vale ancora. Vale finche' un accesso scritto nella cassaforte non e' stato riletto dal disco
   * ([retireLegacyLocked]); dopo non vale piu', nemmeno se il file non si e' lasciato togliere: potrebbe essere di un altro
   * studente.
   */
  private fun legacyCounts(): Boolean = legacy != null && !legacyRetiredFile().exists() && legacy.exists()

  /**
   * Quello che la cassaforte sa dell'accesso, o null se non ne ha mai tenuto uno.
   *
   * Una cassaforte vuota puo' non aprirsi (telefono pieno, Keystore che non crea la chiave), e cosi' una rimasta a meta' del
   * passaggio: non e' un accesso perso finche' vale il vecchio archivio. Prima del primo sblocco invece non si vede niente,
   * quindi non si decide niente.
   */
  private fun vaultEnvelopeLocked(): VaultSessionEnvelope? = try {
    readEnvelopeLocked()
  } catch (failure: Exception) {
    if (failure is VaultException.UserLocked || (valuesFile().exists() && !legacyCounts())) throw failure
    null
  }

  private fun resetVaultLocked(): Boolean = runCatching { runBlocking(Dispatchers.IO) { sectionProvider().reset() } }.isSuccess

  /** Se quello che la cassaforte dice di avere si rilegge davvero dal disco. */
  private fun readsBackLocked(snapshot: String?): Boolean = runCatching {
    sectionProvider().lock()
    readEnvelopeLocked()?.takeIf { it.snapshot == snapshot } != null
  }.getOrDefault(false)

  /** Prima il segno, poi il file: se il file non si lascia togliere, comunque non torna a valere. */
  private fun retireLegacyLocked() {
    runCatching { legacyRetiredFile().createNewFile() }
    legacy?.clearAndDeleteBestEffort()
  }

  /** Scrive nella cassaforte al posto del vecchio archivio, che se ne va solo se il nuovo si rilegge. */
  private fun moveIntoVaultLocked(snapshot: String?): Boolean {
    // I resti di un passaggio interrotto, che non si aprono, impedirebbero di riprovarlo.
    if (valuesFile().exists() && runCatching { readEnvelopeLocked() }.isFailure) resetVaultLocked()
    if (!writeEnvelopeLocked(snapshot)) return false
    if (!readsBackLocked(snapshot)) {
      // Il passaggio e' fallito, e chi chiama lo dira': un accesso nuovo non deve comparire da solo alla prossima apertura.
      resetVaultLocked()
      return false
    }
    retireLegacyLocked()
    return true
  }

  override fun readSnapshot(): String? = synchronized(lock) {
    val existing = vaultEnvelopeLocked()
    if (existing != null) {
      // Chiusa fra la scrittura e la cancellazione: la cassaforte si e' appena riaperta, e il passaggio si finisce adesso.
      if (legacyCounts()) retireLegacyLocked()
      return@synchronized existing.snapshot
    }
    if (!legacyCounts()) return@synchronized null

    val legacySnapshot = legacy?.readSnapshot() ?: return@synchronized null
    // Il telefono puo' essere pieno proprio adesso. L'accesso e' appena stato letto intero: si entra, il vecchio archivio
    // resta l'unica copia e il passaggio si riprova alla prossima apertura o al prossimo salvataggio.
    moveIntoVaultLocked(legacySnapshot)
    legacySnapshot
  }

  override fun readLegacySession(): String? = synchronized(lock) {
    if (vaultEnvelopeLocked() != null || !legacyCounts()) null else legacy?.readLegacySession()
  }

  override fun readLegacyCredentials(): StoredCredentials? = synchronized(lock) {
    if (vaultEnvelopeLocked() != null || !legacyCounts()) null else legacy?.readLegacyCredentials()
  }

  override fun recoverBeforeRead(): Boolean = synchronized(lock) {
    // Assicura che una lettura fallita in precedenza non lasci cache sporca in VaultSection.
    runCatching { sectionProvider().lock() }
    val envelopeState = runCatching { vaultEnvelopeLocked() }
    if (envelopeState.isFailure || envelopeState.getOrNull() != null || !legacyCounts()) return@synchronized true
    legacy?.recoverBeforeRead() ?: true
  }

  override fun onOpening(opened: Boolean) = if (opened) restarts.recovered() else restarts.failed()

  override fun lostForGood(): Boolean = restarts.restartedSinceFirstFailure()

  override fun discard(): Boolean = synchronized(lock) {
    // Prima la cassaforte, che prima del primo sblocco rifiuta: in quel caso l'archivio non e' rotto, e' solo chiuso, e il
    // vecchio file non si tocca.
    if (!resetVaultLocked()) return@synchronized false
    retireLegacyLocked()
    !legacyCounts()
  }

  override fun commit(snapshot: String?): Boolean = synchronized(lock) {
    if (legacyCounts()) return@synchronized moveIntoVaultLocked(snapshot)
    // Qui la cassaforte tiene gia' l'accesso buono: se la scrittura non riesce resta quello, e non si svuota mai.
    writeEnvelopeLocked(snapshot).also { written -> if (written && legacy?.exists() == true) legacy.clearAndDeleteBestEffort() }
  }

  private companion object {
    val ProcessLock = Any()
  }
}

internal fun createAndroidVaultSessionPersistence(context: Context): SecureSessionPersistence {
  val appContext = context.applicationContext ?: context
  val section by lazy {
    FluidVault.get(appContext, labels = VaultLabels())
      .section(VaultSessionSectionName, VaultAccess.Device())
  }
  return VaultSessionPersistence(
    sectionProvider = { section },
    legacy = AndroidLegacyEncryptedPrefsBridge(appContext),
    // L'engine non sa ancora dire «vuota e non si apre» da «ha dati e non si apre» (E-261): fino ad allora si guarda il file,
    // solo qui. `AccessFromPublishedVersionTest` cade se cambia posto.
    valuesFile = { File(appContext.noBackupFilesDir, "fluid-vault/default/$VaultSessionSectionName/values.fv") },
    legacyRetiredFile = { File(appContext.noBackupFilesDir, "access-moved-to-vault") },
    restarts = FileRestartWitness(
      dir = { appContext.noBackupFilesDir },
      restarts = { runCatching { Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT) }.getOrNull() },
    ),
  )
}
