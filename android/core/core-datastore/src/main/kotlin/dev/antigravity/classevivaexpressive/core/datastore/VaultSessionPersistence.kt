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

internal class AndroidRestartWitness(private val context: Context) : RestartWitness {
  private val preferences get() = context.getSharedPreferences("access_recovery", Context.MODE_PRIVATE)
  private fun boot(): Int = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT) }.getOrDefault(UnknownBoot)

  override fun failed() {
    if (!preferences.contains(FirstFailureBootKey)) preferences.edit().putInt(FirstFailureBootKey, boot()).commit()
  }

  override fun recovered() {
    if (preferences.contains(FirstFailureBootKey)) preferences.edit().remove(FirstFailureBootKey).commit()
  }

  override fun restartedSinceFirstFailure(): Boolean {
    val first = preferences.getInt(FirstFailureBootKey, UnknownBoot)
    if (!preferences.contains(FirstFailureBootKey)) return false
    // Un telefono che non conta i riavvii non deve chiudere fuori nessuno.
    return first == UnknownBoot || boot() != first
  }

  private companion object {
    const val FirstFailureBootKey = "first_failure_boot"
    const val UnknownBoot = -1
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
  private val restarts: RestartWitness = RestartWitness.Never,
) : SecureSessionPersistence {

  private val lock = Any()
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
   * Quello che la cassaforte sa dell'accesso, o null se non ne ha mai tenuto uno.
   *
   * Una cassaforte vuota puo' non aprirsi (telefono pieno, Keystore che non crea la chiave): non e' un accesso perso, e il
   * vecchio archivio vale ancora. Se invece i suoi valori ci sono, vale solo lei: un vecchio file rimasto potrebbe essere di
   * un altro studente. E prima del primo sblocco non si vede niente, quindi non si decide niente.
   */
  private fun vaultEnvelopeLocked(): VaultSessionEnvelope? = try {
    readEnvelopeLocked()
  } catch (failure: Exception) {
    if (failure is VaultException.UserLocked || valuesFile().exists()) throw failure
    null
  }

  override fun readSnapshot(): String? = synchronized(lock) {
    try {
      readSnapshotLocked().also { restarts.recovered() }
    } catch (failure: Exception) {
      restarts.failed()
      throw failure
    }
  }

  private fun readSnapshotLocked(): String? {
    val existing = vaultEnvelopeLocked()
    if (existing != null) return existing.snapshot
    val bridge = legacy ?: return null
    if (!bridge.exists()) return null

    val legacySnapshot = bridge.readSnapshot() ?: return null
    // Il telefono puo' essere pieno proprio adesso. L'accesso e' appena stato letto intero: si entra, il vecchio archivio
    // resta l'unica copia e il passaggio si riprova alla prossima apertura o al prossimo salvataggio.
    if (writeEnvelopeLocked(legacySnapshot) && readsBackLocked(legacySnapshot)) bridge.clearAndDeleteBestEffort()
    return legacySnapshot
  }

  /**
   * Se quello appena scritto si rilegge davvero dal disco. Il vecchio archivio si toglie solo dopo. Se non si rilegge, la
   * cassaforte si svuota: dei valori illeggibili la farebbero valere al posto del vecchio archivio, che invece si apre.
   */
  private fun readsBackLocked(snapshot: String?): Boolean {
    val same = runCatching {
      sectionProvider().lock()
      readEnvelopeLocked()?.takeIf { it.snapshot == snapshot } != null
    }.getOrDefault(false)
    if (!same) runCatching { runBlocking(Dispatchers.IO) { sectionProvider().reset() } }
    return same
  }

  override fun readLegacySession(): String? = synchronized(lock) {
    if (vaultEnvelopeLocked() != null) return@synchronized null
    val bridge = legacy ?: return@synchronized null
    if (!bridge.exists()) return@synchronized null
    bridge.readLegacySession()
  }

  override fun readLegacyCredentials(): StoredCredentials? = synchronized(lock) {
    if (vaultEnvelopeLocked() != null) return@synchronized null
    val bridge = legacy ?: return@synchronized null
    if (!bridge.exists()) return@synchronized null
    bridge.readLegacyCredentials()
  }

  override fun recoverBeforeRead(): Boolean = synchronized(lock) {
    // Assicura che una lettura fallita in precedenza non lasci cache sporca in VaultSection.
    runCatching { sectionProvider().lock() }
    val envelopeState = runCatching { vaultEnvelopeLocked() }
    if (envelopeState.isFailure || envelopeState.getOrNull() != null) {
      return@synchronized true
    }
    val bridge = legacy ?: return@synchronized true
    if (!bridge.exists()) return@synchronized true
    bridge.recoverBeforeRead()
  }

  override fun lostForGood(): Boolean = restarts.restartedSinceFirstFailure()

  override fun discard(): Boolean = synchronized(lock) {
    // Prima la cassaforte, che prima del primo sblocco rifiuta: in quel caso l'archivio non e' rotto, e' solo chiuso, e il
    // vecchio file non si tocca.
    if (runCatching { runBlocking(Dispatchers.IO) { sectionProvider().reset() } }.isFailure) return@synchronized false
    // Poi «uscito», scritto prima di toccare il vecchio file: se quello non si lascia cancellare non torna a valere.
    val signedOut = writeEnvelopeLocked(null)
    legacy?.takeIf { it.exists() }?.clearAndDeleteBestEffort()
    signedOut || legacy?.exists() != true
  }

  override fun commit(snapshot: String?): Boolean = synchronized(lock) {
    if (!writeEnvelopeLocked(snapshot)) return@synchronized false
    val bridge = legacy
    if (bridge != null && bridge.exists()) {
      if (!readsBackLocked(snapshot)) return@synchronized false
      bridge.clearAndDeleteBestEffort()
    }
    true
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
    restarts = AndroidRestartWitness(appContext),
  )
}
