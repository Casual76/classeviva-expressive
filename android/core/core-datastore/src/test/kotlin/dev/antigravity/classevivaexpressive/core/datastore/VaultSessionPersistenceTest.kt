package dev.antigravity.classevivaexpressive.core.datastore

import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.fluidengine.vault.FluidVault
import dev.antigravity.fluidengine.vault.MemoryVaultKeystore
import dev.antigravity.fluidengine.vault.VaultAccess
import dev.antigravity.fluidengine.vault.VaultCipherOp
import dev.antigravity.fluidengine.vault.VaultException
import dev.antigravity.fluidengine.vault.VaultKeystore
import dev.antigravity.fluidengine.vault.VaultLabels
import dev.antigravity.fluidengine.vault.VaultUnavailability
import java.io.File
import java.nio.file.Files
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultSessionPersistenceTest {

  private val json = Json { encodeDefaults = true }
  private val sampleSnapshot = StoredAuthSnapshot(
    session = UserSession("cv-sample-tok-987", "S1001", "mario.rossi", StudentProfile(id = "S1001", name = "Mario", surname = "Rossi")),
    credentials = StoredCredentials("mario.rossi", "demo-cred-value-42"),
  )

  private fun newVault(dir: File, keystore: VaultKeystore = MemoryVaultKeystore()): FluidVault =
    FluidVault.create(dir = dir, keystore = keystore, labels = VaultLabels(), clock = System::currentTimeMillis)

  @Test fun freshInstallSignsOutWithoutOpeningLegacyAndPersistsEncryptedInVault() {
    val tempDir = Files.createTempDirectory("cv-vault-fresh").toFile()
    try {
      val keystore = MemoryVaultKeystore()
      val legacy = FakeLegacyBridge(present = false)
      val store = SessionStore(VaultSessionPersistence(newVault(tempDir, keystore).section("session", VaultAccess.Device()), legacy))

      assertNull(store.readCurrentSession())
      assertEquals(0, legacy.readCalls)

      store.writeAuthSnapshot(sampleSnapshot)
      assertEquals(sampleSnapshot, store.readAuthSnapshot())

      // I byte su disco dentro values.fv sono cifrati: nessun token o password in chiaro.
      val valuesFile = File(tempDir, "session/values.fv")
      assertTrue(valuesFile.isFile)
      val diskBytes = valuesFile.readBytes().toString(Charsets.ISO_8859_1)
      assertFalse(diskBytes.contains("cv-sample-tok-987"))
      assertFalse(diskBytes.contains("demo-cred-value-42"))

      // Riapertura su una nuova istanza FluidVault sullo stesso disco.
      val reopened = SessionStore(VaultSessionPersistence(newVault(tempDir, keystore).section("session", VaultAccess.Device()), legacy))
      assertEquals(sampleSnapshot, reopened.readAuthSnapshot())
      assertEquals(0, legacy.readCalls)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test fun migratesLegacyV1SnapshotTransparentlyAndPreventsZombieResurrectionAfterLogout() {
    val tempDir = Files.createTempDirectory("cv-vault-mig-v1").toFile()
    try {
      val keystore = MemoryVaultKeystore()
      // Simula un vecchio file EncryptedSharedPreferences che non riesce a essere cancellato dal disco.
      val stickyLegacy = FakeLegacyBridge(
        present = true,
        snapshot = json.encodeToString(sampleSnapshot),
        deleteSucceeds = false,
      )

      val migrated = SessionStore(VaultSessionPersistence(newVault(tempDir, keystore).section("session", VaultAccess.Device()), stickyLegacy))
      assertEquals(sampleSnapshot, migrated.readAuthSnapshot())
      assertEquals(1, stickyLegacy.clearAttempts)

      // Il riavvio successivo legge direttamente dalla cassaforte senza piu' aprire il legacy.
      val readCallsAfterMigration = stickyLegacy.readCalls
      val reopened = SessionStore(VaultSessionPersistence(newVault(tempDir, keystore).section("session", VaultAccess.Device()), stickyLegacy))
      assertEquals(sampleSnapshot, reopened.readAuthSnapshot())
      assertEquals(readCallsAfterMigration, stickyLegacy.readCalls)

      // Logout: scrive la tombstone `snapshot = null` nel vault; anche se il file legacy e' rimasto
      // bloccato su disco, la sessione NON deve mai resuscitare al riavvio successivo.
      reopened.clear()
      val afterLogout = SessionStore(VaultSessionPersistence(newVault(tempDir, keystore).section("session", VaultAccess.Device()), stickyLegacy))
      assertNull(afterLogout.readAuthSnapshot())
      assertNull(afterLogout.readCurrentSession())
      assertEquals(RestAuthenticationState.SIGNED_OUT, afterLogout.authenticationState.value.rest)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test fun migratesAncientV0LegacySessionAndCredentialsIntoVault() {
    val tempDir = Files.createTempDirectory("cv-vault-mig-v0").toFile()
    try {
      val keystore = MemoryVaultKeystore()
      val legacy = FakeLegacyBridge(
        present = true,
        snapshot = null,
        legacySession = json.encodeToString(sampleSnapshot.session!!),
        legacyCredentials = sampleSnapshot.credentials,
      )
      val store = SessionStore(VaultSessionPersistence(newVault(tempDir, keystore).section("session", VaultAccess.Device()), legacy))
      assertEquals(sampleSnapshot, store.readAuthSnapshot())
      assertFalse(legacy.present)

      val reopened = SessionStore(VaultSessionPersistence(newVault(tempDir, keystore).section("session", VaultAccess.Device()), legacy))
      assertEquals(sampleSnapshot, reopened.readAuthSnapshot())
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test fun keystoreFailureEntersStorageUnavailableFailClosedAndRecoversOnRetryLoad() {
    val tempDir = Files.createTempDirectory("cv-vault-failclosed").toFile()
    try {
      val backing = MemoryVaultKeystore()
      val flaky = FlakyKeystore(backing)
      val initial = SessionStore(VaultSessionPersistence(newVault(tempDir, flaky).section("session", VaultAccess.Device())))
      initial.writeAuthSnapshot(sampleSnapshot)

      // Guasto temporaneo del Keystore all'avvio: SessionStore resta fail-closed (STORAGE_UNAVAILABLE),
      // rifiuta scritture e clear(), e non distrugge mai il file su disco.
      flaky.failReads = true
      val lockedOut = SessionStore(VaultSessionPersistence(newVault(tempDir, flaky).section("session", VaultAccess.Device())))
      assertEquals(RestAuthenticationState.STORAGE_UNAVAILABLE, lockedOut.authenticationState.value.rest)
      assertNull(lockedOut.readCurrentSession())
      assertTrue(runCatching { lockedOut.clear() }.exceptionOrNull() is SecureSessionStorageException)
      assertTrue(runCatching { lockedOut.writeAuthSnapshot(sampleSnapshot) }.exceptionOrNull() is SecureSessionStorageException)

      // Il Keystore torna disponibile: `retryLoad()` ripristina la sessione intatta.
      flaky.failReads = false
      assertTrue(lockedOut.retryLoad())
      assertEquals(sampleSnapshot, lockedOut.readAuthSnapshot())
      assertEquals(RestAuthenticationState.READY, lockedOut.authenticationState.value.rest)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test fun legacyReadFailureEntersStorageUnavailableWithoutDeletingLegacyFile() {
    val tempDir = Files.createTempDirectory("cv-vault-legacy-err").toFile()
    try {
      val keystore = MemoryVaultKeystore()
      val legacy = FakeLegacyBridge(
        present = true,
        snapshot = json.encodeToString(sampleSnapshot),
        throwOnRead = true,
      )
      val store = SessionStore(VaultSessionPersistence(newVault(tempDir, keystore).section("session", VaultAccess.Device()), legacy))
      assertEquals(RestAuthenticationState.STORAGE_UNAVAILABLE, store.authenticationState.value.rest)
      assertTrue(legacy.present)
      assertEquals(0, legacy.clearAttempts)

      legacy.throwOnRead = false
      assertTrue(store.retryLoad())
      assertEquals(sampleSnapshot, store.readAuthSnapshot())
      assertFalse(legacy.present)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  /** Il telefono e' pieno proprio al primo avvio dopo l'aggiornamento: si entra lo stesso, e il vecchio archivio resta. */
  @Test fun whenTheVaultCannotBeWrittenThePersonStillEntersAndTheOldArchiveStays() {
    val tempDir = Files.createTempDirectory("cv-vault-full").toFile()
    try {
      val keystore = MemoryVaultKeystore()
      val legacy = FakeLegacyBridge(present = true, snapshot = json.encodeToString(sampleSnapshot))
      // Un file al posto della cartella della sezione: la chiave o i valori non si possono scrivere.
      val section = File(tempDir, "session").apply { writeText("x") }
      fun store() = SessionStore(VaultSessionPersistence(newVault(tempDir, keystore).section("session", VaultAccess.Device()), legacy))

      val full = store()
      assertEquals(RestAuthenticationState.READY, full.authenticationState.value.rest)
      assertEquals(sampleSnapshot, full.readAuthSnapshot())
      assertTrue("il vecchio archivio e' l'unica copia", legacy.present)
      assertEquals(0, legacy.clearAttempts)
      // Quello che non si salva non si finge salvato.
      assertTrue(runCatching { full.writeAuthSnapshot(sampleSnapshot) }.exceptionOrNull() is SecureSessionStorageException)
      assertTrue(legacy.present)

      // Fatto spazio, alla prossima apertura l'accesso passa nella cassaforte.
      assertTrue(section.delete())
      assertEquals(sampleSnapshot, store().readAuthSnapshot())
      assertFalse(legacy.present)
      assertEquals(sampleSnapshot, store().readAuthSnapshot())
    } finally {
      tempDir.deleteRecursively()
    }
  }

  /** La chiave del telefono e' persa per sempre: «Ricomincia» butta l'archivio, e poi si puo' rifare l'accesso. */
  @Test fun startingOverLeavesAnEmptyArchiveThatWorksAgain() = runTest {
    val tempDir = Files.createTempDirectory("cv-vault-startover").toFile()
    try {
      val keystore = MemoryVaultKeystore()
      fun store() = SessionStore(VaultSessionPersistence(newVault(tempDir, keystore).section("session", VaultAccess.Device())))
      store().writeAuthSnapshot(sampleSnapshot)
      keystore.wipe()

      val broken = store()
      assertEquals(RestAuthenticationState.STORAGE_UNAVAILABLE, broken.authenticationState.value.rest)
      var cleaned = 0
      assertTrue(broken.startOver { cleaned++ })

      assertEquals(1, cleaned)
      assertEquals(RestAuthenticationState.SIGNED_OUT, broken.authenticationState.value.rest)
      val other = sampleSnapshot.copy(session = sampleSnapshot.session!!.copy(studentId = "S2002", token = "new-token"))
      broken.writeAuthSnapshot(other)
      assertEquals(other, store().readAuthSnapshot())
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test fun startingOverDropsAnOldArchiveThatNoLongerOpens() = runTest {
    val tempDir = Files.createTempDirectory("cv-vault-startover-old").toFile()
    try {
      val legacy = FakeLegacyBridge(present = true, snapshot = json.encodeToString(sampleSnapshot), throwOnRead = true)
      val store = SessionStore(VaultSessionPersistence(newVault(tempDir).section("session", VaultAccess.Device()), legacy))
      assertTrue(store.startOver {})
      assertFalse(legacy.present)
      assertEquals(RestAuthenticationState.SIGNED_OUT, store.authenticationState.value.rest)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  /** Se proprio in quell'istante l'archivio si riapre, l'accesso torna e non si cancella niente. */
  @Test fun startingOverDeletesNothingWhenTheArchiveOpensAgain() = runTest {
    val tempDir = Files.createTempDirectory("cv-vault-startover-back").toFile()
    try {
      val flaky = FlakyKeystore(MemoryVaultKeystore())
      fun store() = SessionStore(VaultSessionPersistence(newVault(tempDir, flaky).section("session", VaultAccess.Device())))
      store().writeAuthSnapshot(sampleSnapshot)
      flaky.failReads = true
      val locked = store()
      flaky.failReads = false

      assertFalse(locked.startOver { throw AssertionError("non doveva pulire niente") })
      assertEquals(sampleSnapshot, locked.readAuthSnapshot())
      assertEquals(sampleSnapshot, store().readAuthSnapshot())
      // E con un accesso che funziona non fa niente.
      assertFalse(locked.startOver { throw AssertionError("non doveva pulire niente") })
      assertEquals(sampleSnapshot, locked.readAuthSnapshot())
    } finally {
      tempDir.deleteRecursively()
    }
  }

  /** Buttarlo non riesce: resta tutto com'era, dati scritti a mano compresi. */
  @Test fun whenTheArchiveCannotBeDroppedNothingElseIsDeleted() = runTest {
    val tempDir = Files.createTempDirectory("cv-vault-startover-stuck").toFile()
    try {
      val legacy = FakeLegacyBridge(present = true, snapshot = json.encodeToString(sampleSnapshot), throwOnRead = true, deleteSucceeds = false)
      val store = SessionStore(VaultSessionPersistence(newVault(tempDir).section("session", VaultAccess.Device()), legacy))
      val failure = runCatching { store.startOver { throw AssertionError("non doveva pulire niente") } }.exceptionOrNull()
      assertTrue(failure is SecureSessionStorageException)
      assertEquals(RestAuthenticationState.STORAGE_UNAVAILABLE, store.authenticationState.value.rest)
      legacy.throwOnRead = false
      assertTrue(store.retryLoad())
      assertEquals(sampleSnapshot, store.readAuthSnapshot())
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test fun androidLegacyBridgeDetectsBakOnlyInterruptedWriteFile() {
    val tempDir = Files.createTempDirectory("cv-legacy-bak").toFile()
    try {
      val sharedPrefsDir = java.io.File(tempDir, "shared_prefs").apply { mkdirs() }
      val bakFile = java.io.File(sharedPrefsDir, "classeviva_secure_session.xml.bak")
      bakFile.writeText("<map/>")
      val appInfo = android.content.pm.ApplicationInfo().apply { dataDir = tempDir.absolutePath }
      val ctx = object : android.content.ContextWrapper(null) {
        override fun getApplicationContext(): android.content.Context = this
        override fun getApplicationInfo(): android.content.pm.ApplicationInfo = appInfo
      }

      val bridge = AndroidLegacyEncryptedPrefsBridge(ctx)
      assertTrue("Interrupted .xml.bak must still be detected for migration", bridge.exists())
      bakFile.delete()
      assertFalse(bridge.exists())
    } finally {
      tempDir.deleteRecursively()
    }
  }

  private class FakeLegacyBridge(
    var present: Boolean,
    var snapshot: String? = null,
    var legacySession: String? = null,
    var legacyCredentials: StoredCredentials? = null,
    var throwOnRead: Boolean = false,
    var deleteSucceeds: Boolean = true,
  ) : LegacySessionBridge {
    var readCalls = 0
    var clearAttempts = 0

    override fun exists(): Boolean = present
    override fun readSnapshot(): String? {
      readCalls++
      if (throwOnRead) throw SecureSessionStorageException()
      return snapshot
    }

    override fun readLegacySession(): String? {
      readCalls++
      if (throwOnRead) throw SecureSessionStorageException()
      return legacySession
    }

    override fun readLegacyCredentials(): StoredCredentials? {
      if (throwOnRead) throw SecureSessionStorageException()
      return legacyCredentials
    }

    override fun recoverBeforeRead(): Boolean = true

    override fun clearAndDeleteBestEffort() {
      clearAttempts++
      if (deleteSucceeds) {
        snapshot = null
        legacySession = null
        legacyCredentials = null
        present = false
      }
    }
  }

  private class FlakyKeystore(private val delegate: VaultKeystore) : VaultKeystore by delegate {
    var failReads = false
    override fun aesDecrypt(alias: String, iv: ByteArray): VaultCipherOp {
      if (failReads) throw VaultException.Unavailable(VaultUnavailability.KeystoreError, RuntimeException("transient keystore error"))
      return delegate.aesDecrypt(alias, iv)
    }
  }
}
