package dev.antigravity.classevivaexpressive.core.datastore

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dev.antigravity.fluidengine.vault.FluidVault
import dev.antigravity.fluidengine.vault.VaultAccess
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
 * Persistenza cifrata di [SessionStore] basata su `:engine-vault` (`VaultAccess.Device()`, cifratura
 * AES-256-GCM con chiave Keystore/StrongBox e scrittura atomica `fsync` + `ATOMIC_MOVE` in
 * `noBackupFilesDir/fluid-vault/default/session/values.fv`), con migrazione trasparente e fail-closed
 * dalle vecchie `EncryptedSharedPreferences`.
 */
internal class VaultSessionPersistence(
  private val sectionProvider: () -> VaultSection,
  private val legacy: LegacySessionBridge? = null,
) : SecureSessionPersistence {

  constructor(
    section: VaultSection,
    legacy: LegacySessionBridge? = null,
  ) : this(sectionProvider = { section }, legacy = legacy)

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

  override fun readSnapshot(): String? = synchronized(lock) {
    val existing = readEnvelopeLocked()
    if (existing != null) return@synchronized existing.snapshot
    val bridge = legacy ?: return@synchronized null
    if (!bridge.exists()) return@synchronized null

    val legacySnapshot = bridge.readSnapshot() ?: return@synchronized null
    // Il telefono puo' essere pieno proprio adesso. L'accesso e' appena stato letto intero: si entra, il vecchio archivio
    // resta l'unica copia e il passaggio si riprova alla prossima apertura o al prossimo salvataggio.
    if (writeEnvelopeLocked(legacySnapshot)) bridge.clearAndDeleteBestEffort()
    legacySnapshot
  }

  override fun readLegacySession(): String? = synchronized(lock) {
    if (readEnvelopeLocked() != null) return@synchronized null
    val bridge = legacy ?: return@synchronized null
    if (!bridge.exists()) return@synchronized null
    bridge.readLegacySession()
  }

  override fun readLegacyCredentials(): StoredCredentials? = synchronized(lock) {
    if (readEnvelopeLocked() != null) return@synchronized null
    val bridge = legacy ?: return@synchronized null
    if (!bridge.exists()) return@synchronized null
    bridge.readLegacyCredentials()
  }

  override fun recoverBeforeRead(): Boolean = synchronized(lock) {
    // Assicura che una lettura fallita in precedenza non lasci cache sporca in VaultSection.
    runCatching { sectionProvider().lock() }
    val envelopeState = runCatching { readEnvelopeLocked() }
    if (envelopeState.isFailure || envelopeState.getOrNull() != null) {
      return@synchronized true
    }
    val bridge = legacy ?: return@synchronized true
    if (!bridge.exists()) return@synchronized true
    bridge.recoverBeforeRead()
  }

  override fun discard(): Boolean = synchronized(lock) {
    val section = sectionProvider()
    // Prima la cassaforte, che prima del primo sblocco rifiuta (`VaultException.UserLocked`): in quel caso l'archivio non e'
    // rotto, e' solo chiuso, e il vecchio file non si tocca.
    val emptied = runCatching { runBlocking(Dispatchers.IO) { section.reset() } }.isSuccess
    if (!emptied) return@synchronized false
    legacy?.takeIf { it.exists() }?.clearAndDeleteBestEffort()
    legacy?.exists() != true && runCatching { readEnvelopeLocked() }.let { it.isSuccess && it.getOrNull() == null }
  }

  override fun commit(snapshot: String?): Boolean = synchronized(lock) {
    val committed = writeEnvelopeLocked(snapshot)
    if (!committed) return@synchronized false
    val bridge = legacy
    if (bridge != null && bridge.exists()) {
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
  )
}
