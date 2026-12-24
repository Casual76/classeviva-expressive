package dev.antigravity.classevivaexpressive.core.datastore

import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.fluidengine.vault.FluidVault
import dev.antigravity.fluidengine.vault.MemoryVaultKeystore
import dev.antigravity.fluidengine.vault.VaultAccess
import dev.antigravity.fluidengine.vault.VaultCipherOp
import dev.antigravity.fluidengine.vault.VaultException
import dev.antigravity.fluidengine.vault.VaultKeyInfo
import dev.antigravity.fluidengine.vault.VaultKeySpec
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

  private fun persistence(
    dir: File,
    keystore: VaultKeystore = MemoryVaultKeystore(),
    legacy: LegacySessionBridge? = null,
    restarts: RestartWitness = RestartWitness.Never,
  ) = VaultSessionPersistence(
    sectionProvider = newVault(dir, keystore).section("session", VaultAccess.Device()).let { section -> { section } },
    legacy = legacy,
    valuesFile = { File(dir, "session/values.fv") },
    legacyRetiredFile = { File(dir, "retired") },
    restarts = restarts,
  )

  /** Il telefono e' gia' stato riavviato, e l'accesso non si apre lo stesso. */
  private object Restarted : RestartWitness {
    override fun failed() = Unit
    override fun recovered() = Unit
    override fun restartedSinceFirstFailure() = true
  }

  /** Telefono pieno davvero: la scheda della sezione finisce in `/dev/full`. */
  private fun fillTheDisk(dir: File) = Files.createSymbolicLink(File(dir, ".session.key.tmp").toPath(), File("/dev/full").toPath())

  @Test fun freshInstallSignsOutWithoutOpeningLegacyAndPersistsEncryptedInVault() {
    val tempDir = Files.createTempDirectory("cv-vault-fresh").toFile()
    try {
      val keystore = MemoryVaultKeystore()
      val legacy = FakeLegacyBridge(present = false)
      val store = SessionStore(persistence(tempDir, keystore, legacy = legacy))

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
      val reopened = SessionStore(persistence(tempDir, keystore, legacy = legacy))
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

      val migrated = SessionStore(persistence(tempDir, keystore, legacy = stickyLegacy))
      assertEquals(sampleSnapshot, migrated.readAuthSnapshot())
      assertEquals(1, stickyLegacy.clearAttempts)

      // Il riavvio successivo legge direttamente dalla cassaforte senza piu' aprire il legacy.
      val readCallsAfterMigration = stickyLegacy.readCalls
      val reopened = SessionStore(persistence(tempDir, keystore, legacy = stickyLegacy))
      assertEquals(sampleSnapshot, reopened.readAuthSnapshot())
      assertEquals(readCallsAfterMigration, stickyLegacy.readCalls)

      // Logout: scrive la tombstone `snapshot = null` nel vault; anche se il file legacy e' rimasto
      // bloccato su disco, la sessione NON deve mai resuscitare al riavvio successivo.
      reopened.clear()
      val afterLogout = SessionStore(persistence(tempDir, keystore, legacy = stickyLegacy))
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
      val store = SessionStore(persistence(tempDir, keystore, legacy = legacy))
      assertEquals(sampleSnapshot, store.readAuthSnapshot())
      assertFalse(legacy.present)

      val reopened = SessionStore(persistence(tempDir, keystore, legacy = legacy))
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
      val initial = SessionStore(persistence(tempDir, flaky))
      initial.writeAuthSnapshot(sampleSnapshot)

      // Guasto temporaneo del Keystore all'avvio: SessionStore resta fail-closed (STORAGE_UNAVAILABLE),
      // rifiuta scritture e clear(), e non distrugge mai il file su disco.
      flaky.failReads = true
      val lockedOut = SessionStore(persistence(tempDir, flaky))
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
      val store = SessionStore(persistence(tempDir, keystore, legacy = legacy))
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
      fun store() = SessionStore(persistence(tempDir, keystore, legacy = legacy))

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
      fun store() = SessionStore(persistence(tempDir, keystore, restarts = Restarted))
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
      val store = SessionStore(persistence(tempDir, legacy = legacy, restarts = Restarted))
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
      fun store() = SessionStore(persistence(tempDir, flaky, restarts = Restarted))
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

  /** Telefono pieno e un vecchio file che non si lascia togliere: non riesce, e resta tutto com'era, dati scritti a mano compresi. */
  @Test fun whenTheArchiveCannotBeDroppedNothingElseIsDeleted() = runTest {
    val tempDir = Files.createTempDirectory("cv-vault-startover-stuck").toFile()
    try {
      val legacy = FakeLegacyBridge(present = true, snapshot = json.encodeToString(sampleSnapshot), throwOnRead = true, deleteSucceeds = false)
      val section = newVault(tempDir).section("session", VaultAccess.Device())
      // Nemmeno un file vuoto si lascia creare.
      val noRoom = File(tempDir, "non-esiste/retired")
      val store = SessionStore(VaultSessionPersistence({ section }, legacy, { File(tempDir, "session/values.fv") }, { noRoom }, Restarted))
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

  /** Un guasto che un riavvio potrebbe risolvere non basta a cancellare un accesso buono. */
  @Test fun aPassingFailureNeverCostsAGoodAccess() = runTest {
    val tempDir = Files.createTempDirectory("cv-vault-passing").toFile()
    try {
      val flaky = FlakyKeystore(MemoryVaultKeystore())
      SessionStore(persistence(tempDir, flaky)).writeAuthSnapshot(sampleSnapshot)
      flaky.failReads = true
      val locked = SessionStore(persistence(tempDir, flaky))
      assertFalse(locked.canStartOver())
      val failure = runCatching { locked.startOver { throw AssertionError("non doveva pulire niente") } }.exceptionOrNull()
      assertTrue(failure is SecureSessionStorageException)
      flaky.failReads = false
      assertEquals(sampleSnapshot, SessionStore(persistence(tempDir, flaky)).readAuthSnapshot())
    } finally {
      tempDir.deleteRecursively()
    }
  }

  /** Telefono pieno al primo avvio: la cassaforte nemmeno nasce, ma il vecchio accesso si legge e si entra. */
  @Test fun onAFullPhoneTheOldAccessStillOpensAndIsNeverDropped() = runTest {
    val tempDir = Files.createTempDirectory("cv-vault-devfull").toFile()
    try {
      val full = fillTheDisk(tempDir)
      val legacy = FakeLegacyBridge(present = true, snapshot = json.encodeToString(sampleSnapshot))
      val store = SessionStore(persistence(tempDir, legacy = legacy, restarts = Restarted))
      assertEquals(RestAuthenticationState.READY, store.authenticationState.value.rest)
      assertEquals(sampleSnapshot, store.readAuthSnapshot())
      assertFalse(store.startOver { throw AssertionError("non doveva pulire niente") })
      assertTrue(legacy.present)
      Files.delete(full)
      val keystore = MemoryVaultKeystore()
      assertEquals(sampleSnapshot, SessionStore(persistence(tempDir, keystore, legacy)).readAuthSnapshot())
      assertFalse(legacy.present)
      assertEquals(sampleSnapshot, SessionStore(persistence(tempDir, keystore)).readAuthSnapshot())
    } finally {
      tempDir.deleteRecursively()
    }
  }

  /** Il nuovo si scrive ma non si rilegge: il vecchio resta, e continua a valere anche alla prossima apertura. */
  @Test fun theOldAccessGoesOnlyAfterTheNewOneIsReadBack() {
    val tempDir = Files.createTempDirectory("cv-vault-readback").toFile()
    try {
      val flaky = FlakyKeystore(MemoryVaultKeystore())
      val legacy = FakeLegacyBridge(present = true, snapshot = json.encodeToString(sampleSnapshot))
      flaky.failReads = true
      val store = SessionStore(persistence(tempDir, flaky, legacy))
      assertEquals(sampleSnapshot, store.readAuthSnapshot())
      assertTrue(legacy.present)
      assertEquals(sampleSnapshot, SessionStore(persistence(tempDir, flaky, legacy)).readAuthSnapshot())
      assertTrue(legacy.present)
      // Nemmeno un accesso nuovo toglie il vecchio se non si rilegge.
      val renewed = sampleSnapshot.copy(session = sampleSnapshot.session!!.copy(token = "new-token"))
      assertTrue(runCatching { store.writeAuthSnapshot(renewed) }.exceptionOrNull() is SecureSessionStorageException)
      assertTrue(legacy.present)

      flaky.failReads = false
      assertEquals(sampleSnapshot, SessionStore(persistence(tempDir, flaky, legacy)).readAuthSnapshot())
      assertFalse(legacy.present)
      assertEquals(sampleSnapshot, SessionStore(persistence(tempDir, flaky)).readAuthSnapshot())
    } finally {
      tempDir.deleteRecursively()
    }
  }

  /** Scheda scritta, valori no, e poi la chiave nuova si perde: la cassaforte non ha mai tenuto niente, vale il vecchio. */
  @Test fun aVaultThatNeverHeldAnythingDoesNotHideTheOldAccess() {
    val tempDir = Files.createTempDirectory("cv-vault-never").toFile()
    try {
      val keystore = MemoryVaultKeystore()
      val legacy = FakeLegacyBridge(present = true, snapshot = json.encodeToString(sampleSnapshot))
      val section = File(tempDir, "session").apply { writeText("x") }
      assertEquals(sampleSnapshot, SessionStore(persistence(tempDir, keystore, legacy)).readAuthSnapshot())
      assertTrue(section.delete())
      keystore.wipe()
      assertEquals(sampleSnapshot, SessionStore(persistence(tempDir, keystore, legacy)).readAuthSnapshot())
    } finally {
      tempDir.deleteRecursively()
    }
  }

  /** Il vecchio file non si lascia togliere, poi entra un altro studente: quel file non torna a valere, mai. */
  @Test fun theOldAccessOfAnotherStudentNeverComesBack() = runTest {
    val tempDir = Files.createTempDirectory("cv-vault-another").toFile()
    try {
      val keystore = MemoryVaultKeystore()
      val legacy = FakeLegacyBridge(present = true, snapshot = json.encodeToString(sampleSnapshot), deleteSucceeds = false)
      val other = sampleSnapshot.copy(session = sampleSnapshot.session!!.copy(studentId = "S2002"))
      SessionStore(persistence(tempDir, keystore, legacy)).run { clear(); writeAuthSnapshot(other) }
      keystore.wipe()

      val broken = SessionStore(persistence(tempDir, keystore, legacy, Restarted))
      assertEquals(RestAuthenticationState.STORAGE_UNAVAILABLE, broken.authenticationState.value.rest)
      assertNull(broken.readCurrentSession())
      assertTrue(broken.startOver {})
      assertTrue("il vecchio file c'e' ancora", legacy.present)
      assertNull(SessionStore(persistence(tempDir, keystore, legacy)).readCurrentSession())
    } finally {
      tempDir.deleteRecursively()
    }
  }

  /** Prima del primo sblocco non si vede niente: non si entra con il vecchio, non si esce, non si cancella. */
  @Test fun beforeTheFirstUnlockNothingIsDecidedAndNothingIsDropped() = runTest {
    val tempDir = Files.createTempDirectory("cv-vault-locked").toFile()
    try {
      var unlocked = false
      val legacy = FakeLegacyBridge(present = true, snapshot = json.encodeToString(sampleSnapshot))
      val section = newVault(tempDir).section("session", VaultAccess.Device())
      val store = SessionStore(
        VaultSessionPersistence(
          sectionProvider = { if (unlocked) section else throw VaultException.UserLocked() },
          legacy = legacy,
          valuesFile = { File(tempDir, "session/values.fv") },
          legacyRetiredFile = { File(tempDir, "retired") },
          restarts = Restarted,
        ),
      )
      assertEquals(RestAuthenticationState.STORAGE_UNAVAILABLE, store.authenticationState.value.rest)
      assertTrue(runCatching { store.startOver { throw AssertionError("non doveva pulire niente") } }.isFailure)
      assertTrue(legacy.present)
      unlocked = true
      assertTrue(store.retryLoad())
      assertEquals(sampleSnapshot, store.readAuthSnapshot())
    } finally {
      tempDir.deleteRecursively()
    }
  }

  /**
   * Chiusa dopo aver scritto il nuovo e prima di rileggerlo, e il nuovo non si apre: quello che si legge ancora e' il vecchio,
   * e vale lui. Il passaggio poi riparte da capo.
   */
  @Test fun aCopyThatWasNeverReadBackDoesNotHideTheOldAccess() = runTest {
    val tempDir = Files.createTempDirectory("cv-vault-unread").toFile()
    try {
      val keystore = MemoryVaultKeystore()
      SessionStore(persistence(tempDir, keystore)).writeAuthSnapshot(sampleSnapshot)
      keystore.wipe()
      assertTrue(File(tempDir, "session/values.fv").isFile)
      val legacy = FakeLegacyBridge(present = true, snapshot = json.encodeToString(sampleSnapshot))

      val store = SessionStore(persistence(tempDir, keystore, legacy, Restarted))
      assertEquals(sampleSnapshot, store.readAuthSnapshot())
      assertFalse(store.canStartOver())
      assertFalse("il passaggio e' finito", legacy.present)
      assertEquals(sampleSnapshot, SessionStore(persistence(tempDir, keystore, legacy)).readAuthSnapshot())
    } finally {
      tempDir.deleteRecursively()
    }
  }

  /** Non si rilegge, e con le stesse chiavi guaste non si riesce nemmeno a svuotare la cassaforte. */
  @Test fun whenTheUnreadCopyCannotBeRemovedTheOldAccessStillCounts() {
    val tempDir = Files.createTempDirectory("cv-vault-stuck-copy").toFile()
    try {
      val flaky = FlakyKeystore(MemoryVaultKeystore()).apply { failReads = true; failDeletes = true }
      val legacy = FakeLegacyBridge(present = true, snapshot = json.encodeToString(sampleSnapshot))
      repeat(3) {
        assertEquals(sampleSnapshot, SessionStore(persistence(tempDir, flaky, legacy)).readAuthSnapshot())
        assertTrue(legacy.present)
      }
      flaky.failReads = false
      flaky.failDeletes = false
      assertEquals(sampleSnapshot, SessionStore(persistence(tempDir, flaky, legacy)).readAuthSnapshot())
      assertFalse(legacy.present)
      assertEquals(sampleSnapshot, SessionStore(persistence(tempDir, flaky, legacy)).readAuthSnapshot())
    } finally {
      tempDir.deleteRecursively()
    }
  }

  /** Il vecchio file di un altro studente e' ancora li'. Un guasto mentre si rinnova il token non svuota la cassaforte buona. */
  @Test fun aFailureWhileRenewingNeverBringsBackAnotherStudent() {
    val tempDir = Files.createTempDirectory("cv-vault-renew").toFile()
    try {
      val flaky = FlakyKeystore(MemoryVaultKeystore())
      val legacy = FakeLegacyBridge(present = true, snapshot = json.encodeToString(sampleSnapshot), deleteSucceeds = false)
      val other = sampleSnapshot.copy(session = sampleSnapshot.session!!.copy(studentId = "S2002"))
      val store = SessionStore(persistence(tempDir, flaky, legacy)).apply { clear(); writeAuthSnapshot(other) }
      flaky.failReads = true
      runCatching { store.writeAuthSnapshot(other.copy(session = other.session!!.copy(token = "new-token"))) }
      // E se la cassaforte non si apre, quel file non prende il suo posto.
      assertEquals(RestAuthenticationState.STORAGE_UNAVAILABLE, SessionStore(persistence(tempDir, flaky, legacy)).authenticationState.value.rest)
      flaky.failReads = false
      assertEquals("S2002", SessionStore(persistence(tempDir, flaky, legacy)).readCurrentSession()?.studentId)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  /** «Ricomincia» svuota la cassaforte ma non riesce piu' a scriverci: si resta fuori, non si entra con il file di un altro. */
  @Test fun startingOverWithABrokenKeystoreNeverBringsBackAnotherStudent() = runTest {
    val tempDir = Files.createTempDirectory("cv-vault-startover-another").toFile()
    try {
      val flaky = FlakyKeystore(MemoryVaultKeystore())
      val legacy = FakeLegacyBridge(present = true, snapshot = json.encodeToString(sampleSnapshot), deleteSucceeds = false)
      val other = sampleSnapshot.copy(session = sampleSnapshot.session!!.copy(studentId = "S2002"))
      SessionStore(persistence(tempDir, flaky, legacy)).run { clear(); writeAuthSnapshot(other) }
      flaky.failReads = true
      flaky.failCreates = true
      assertTrue(SessionStore(persistence(tempDir, flaky, legacy, Restarted)).startOver {})
      assertTrue(legacy.present)
      assertNull(SessionStore(persistence(tempDir, flaky, legacy)).readCurrentSession())
    } finally {
      tempDir.deleteRecursively()
    }
  }

  /** Accesso di prima della 7.16 e telefono pieno: si entra, e passa nella cassaforte quando c'e' spazio. */
  @Test fun anAncientAccessOpensOnAFullPhoneToo() {
    val tempDir = Files.createTempDirectory("cv-vault-ancient-full").toFile()
    try {
      val full = fillTheDisk(tempDir)
      val legacy = FakeLegacyBridge(true, legacySession = json.encodeToString(sampleSnapshot.session!!), legacyCredentials = sampleSnapshot.credentials)
      val keystore = MemoryVaultKeystore()
      assertEquals(sampleSnapshot, SessionStore(persistence(tempDir, keystore, legacy)).readAuthSnapshot())
      assertTrue(legacy.present)
      Files.delete(full)
      assertEquals(sampleSnapshot, SessionStore(persistence(tempDir, keystore, legacy)).readAuthSnapshot())
      assertFalse(legacy.present)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  /** Il testo si decifra ma non e' un accesso: non conta come aperto, o il riavvio non basterebbe mai per ricominciare. */
  @Test fun anAccessThatDecryptsButMakesNoSenseStillHasAWayOut() = runTest {
    val tempDir = Files.createTempDirectory("cv-vault-nonsense").toFile()
    try {
      var restarts: Int? = 41
      val witness = FileRestartWitness({ tempDir }, { restarts })
      val keystore = MemoryVaultKeystore()
      val legacy = FakeLegacyBridge(present = true, snapshot = """{"schemaVersion":2}""")
      fun store() = SessionStore(persistence(tempDir, keystore, legacy, witness))

      assertFalse(store().run { retryLoad(); canStartOver() })
      restarts = 42
      val store = store()
      assertEquals(RestAuthenticationState.STORAGE_UNAVAILABLE, store.authenticationState.value.rest)
      assertTrue(store.canStartOver())
      assertTrue(store.startOver {})
      assertEquals(RestAuthenticationState.SIGNED_OUT, store().authenticationState.value.rest)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  /**
   * Nella 7.17.1 era uscito, e in cassaforte ci sono valori di un passaggio interrotto che non si aprono: si rientra lo stesso,
   * invece di trovare la pagina d'accesso che rifiuta sempre.
   */
  @Test fun leftoversThatDoNotOpenNeverBlockANewAccess() {
    val tempDir = Files.createTempDirectory("cv-vault-leftovers").toFile()
    try {
      val keystore = MemoryVaultKeystore()
      SessionStore(persistence(tempDir, keystore)).writeAuthSnapshot(sampleSnapshot)
      keystore.wipe()
      val legacy = FakeLegacyBridge(present = true)
      val store = SessionStore(persistence(tempDir, keystore, legacy))
      assertEquals(RestAuthenticationState.SIGNED_OUT, store.authenticationState.value.rest)
      val other = sampleSnapshot.copy(session = sampleSnapshot.session!!.copy(studentId = "S2002"))
      store.writeAuthSnapshot(other)
      assertEquals(other, SessionStore(persistence(tempDir, keystore, legacy)).readAuthSnapshot())
      assertFalse(legacy.present)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  /** Un accesso nuovo che non si e' riletto e' stato dato per fallito: alla riapertura vale quello di prima, non lui. */
  @Test fun anAccessReportedAsFailedDoesNotAppearLater() {
    val tempDir = Files.createTempDirectory("cv-vault-failed").toFile()
    try {
      val full = fillTheDisk(tempDir)
      val flaky = FlakyKeystore(MemoryVaultKeystore())
      val legacy = FakeLegacyBridge(present = true, snapshot = json.encodeToString(sampleSnapshot))
      val store = SessionStore(persistence(tempDir, flaky, legacy))
      Files.delete(full)
      flaky.failReads = true
      val other = sampleSnapshot.copy(session = sampleSnapshot.session!!.copy(studentId = "S2002"))
      assertTrue(runCatching { store.writeAuthSnapshot(other) }.exceptionOrNull() is SecureSessionStorageException)
      assertEquals(sampleSnapshot, store.readAuthSnapshot())
      flaky.failReads = false
      assertEquals(sampleSnapshot, SessionStore(persistence(tempDir, flaky, legacy)).readAuthSnapshot())
    } finally {
      tempDir.deleteRecursively()
    }
  }

  /** Il vecchio file che non si lasciava togliere se ne va al primo salvataggio che ci riesce. */
  @Test fun aStuckOldFileIsRemovedAsSoonAsItCanBe() {
    val tempDir = Files.createTempDirectory("cv-vault-stuck-file").toFile()
    try {
      val legacy = FakeLegacyBridge(present = true, snapshot = json.encodeToString(sampleSnapshot), deleteSucceeds = false)
      val store = SessionStore(persistence(tempDir, legacy = legacy))
      assertTrue(legacy.present)
      legacy.deleteSucceeds = true
      store.writeAuthSnapshot(sampleSnapshot)
      assertFalse(legacy.present)
    } finally {
      tempDir.deleteRecursively()
    }
  }

  /** Dopo un'apertura riuscita, o dopo «Ricomincia», un guasto e' nuovo: serve un altro riavvio prima di poter cancellare. */
  @Test fun everyNewFailureNeedsItsOwnRestart() = runTest {
    val tempDir = Files.createTempDirectory("cv-vault-count").toFile()
    try {
      var restarts = 41
      val flaky = FlakyKeystore(MemoryVaultKeystore())
      fun store() = SessionStore(persistence(tempDir, flaky, restarts = FileRestartWitness({ tempDir }, { restarts })))
      fun failing() = run { flaky.failReads = true; store().also { flaky.failReads = false } }
      store().writeAuthSnapshot(sampleSnapshot)

      assertFalse(failing().canStartOver())
      restarts = 42
      assertEquals(sampleSnapshot, store().readAuthSnapshot())
      assertFalse("si era riaperto", failing().canStartOver())

      restarts = 43
      flaky.failReads = true
      val lost = store()
      assertTrue(lost.canStartOver())
      assertTrue(lost.startOver {})
      flaky.failReads = false
      lost.writeAuthSnapshot(sampleSnapshot)
      assertFalse("dopo «Ricomincia» si riparte", failing().canStartOver())
      assertEquals(sampleSnapshot, store().readAuthSnapshot())
    } finally {
      tempDir.deleteRecursively()
    }
  }

  @Test fun onlyAFailureOlderThanTheLastRestartCounts() {
    val tempDir = Files.createTempDirectory("cv-restarts").toFile()
    try {
      var restarts: Int? = 41
      val witness = FileRestartWitness({ tempDir }, { restarts })
      assertFalse(witness.restartedSinceFirstFailure())
      witness.failed()
      assertFalse(witness.restartedSinceFirstFailure())
      restarts = 42
      witness.failed()
      assertTrue(witness.restartedSinceFirstFailure())
      // Si e' riaperto: un guasto nuovo ricomincia a contare da adesso.
      witness.recovered()
      assertFalse(witness.restartedSinceFirstFailure())
      witness.failed()
      assertFalse(witness.restartedSinceFirstFailure())
      witness.recovered()
      // Un telefono che non conta i riavvii non chiude fuori nessuno.
      restarts = null
      witness.failed()
      assertTrue(witness.restartedSinceFirstFailure())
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
    var failDeletes = false
    var failCreates = false
    override fun delete(alias: String) {
      if (failDeletes) throw VaultException.Unavailable(VaultUnavailability.KeystoreError, RuntimeException("transient keystore error"))
      delegate.delete(alias)
    }
    override fun createSecretKey(alias: String, spec: VaultKeySpec): VaultKeyInfo {
      if (failCreates) throw VaultException.Unavailable(VaultUnavailability.KeystoreError, RuntimeException("transient keystore error"))
      return delegate.createSecretKey(alias, spec)
    }
    override fun aesDecrypt(alias: String, iv: ByteArray): VaultCipherOp {
      if (failReads) throw VaultException.Unavailable(VaultUnavailability.KeystoreError, RuntimeException("transient keystore error"))
      return delegate.aesDecrypt(alias, iv)
    }
  }
}
