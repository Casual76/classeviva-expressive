package dev.antigravity.classevivaexpressive.core.assistant.pampai

import android.content.Context
import java.io.File
import java.security.KeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pulizia idempotente degli artefatti locali del vecchio assistente BYOK ritirato in Fase 2
 * (chiavi cifrate in `datastore/ai_keys.preferences_pb`, impostazioni `datastore/ai.preferences_pb`,
 * cache cataloghi `files/ai/models` e chiave Keystore `fluidengine.ai`).
 *
 * **Non tocca mai** il database Room (`assistant_conversations` / `assistant_messages`), cosi'
 * l'utente puo' trasferire tutte le conversazioni precedenti in PampAI tramite `assist_import`.
 */
object LegacyByokCleaner {

  internal const val LEGACY_KEYSTORE_ALIAS = "fluidengine.ai"
  private const val LEGACY_KEYS_FILE = "ai_keys.preferences_pb"
  private const val LEGACY_SETTINGS_FILE = "ai.preferences_pb"

  suspend fun clean(context: Context) = withContext(Dispatchers.IO) {
    cleanupFiles(
      filesDir = context.applicationContext.filesDir,
      deleteKeystoreAlias = ::deleteLegacyKeystoreEntry,
    )
  }

  internal fun cleanupFiles(
    filesDir: File,
    deleteKeystoreAlias: () -> Unit,
  ) {
    val dataStoreDir = File(filesDir, "datastore")
    deleteIfExists(File(dataStoreDir, LEGACY_KEYS_FILE))
    deleteIfExists(File(dataStoreDir, "$LEGACY_KEYS_FILE.tmp"))
    deleteIfExists(File(dataStoreDir, LEGACY_SETTINGS_FILE))
    deleteIfExists(File(dataStoreDir, "$LEGACY_SETTINGS_FILE.tmp"))

    val aiDir = File(filesDir, "ai")
    val modelsDir = File(aiDir, "models")
    if (modelsDir.exists()) {
      runCatching { modelsDir.deleteRecursively() }
    }
    if (aiDir.isDirectory && aiDir.listFiles().isNullOrEmpty()) {
      runCatching { aiDir.delete() }
    }

    runCatching { deleteKeystoreAlias() }
  }

  private fun deleteIfExists(file: File) {
    if (file.exists()) {
      runCatching { file.delete() }
    }
  }

  private fun deleteLegacyKeystoreEntry() {
    val ks = KeyStore.getInstance("AndroidKeyStore")
    ks.load(null)
    if (ks.containsAlias(LEGACY_KEYSTORE_ALIAS)) {
      ks.deleteEntry(LEGACY_KEYSTORE_ALIAS)
    }
  }
}
