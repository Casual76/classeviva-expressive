package dev.antigravity.classevivaexpressive.core.datastore

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.classevivaexpressive.core.domain.model.AuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.AuthMethod
import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import java.util.WeakHashMap
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive

data class AuthSnapshotLease(
  val snapshot: StoredAuthSnapshot?,
  val lease: AccountSessionLease,
  val authenticationEpoch: Long,
  val storageUnavailable: Boolean = false,
)

interface SessionStorage {
  fun readCurrentSession(): UserSession?
  fun writeSession(session: UserSession)
  fun readStoredCredentials(): StoredCredentials?
  fun writeCredentials(username: String, password: String)
  fun clear()

  /** Compatibility for existing test doubles; the production store overrides all snapshot operations. */
  val accountGuard: AccountSessionGuard get() = LegacySessionGuards.forStorage(this)
  fun readAuthSnapshot(): StoredAuthSnapshot? = readCurrentSession()?.let {
    StoredAuthSnapshot(session = it, credentials = readStoredCredentials())
  }
  /** Legacy test-double default; production overrides this with a non-blocking atomic publication. */
  fun captureAuthSnapshot(): AuthSnapshotLease = accountGuard.mutateBlocking {
    AuthSnapshotLease(readAuthSnapshot(), accountGuard.capture(), accountGuard.authenticationEpoch())
  }
  fun writeAuthSnapshot(snapshot: StoredAuthSnapshot) {
    require(snapshot.cie == null && snapshot.portal == null) { "Snapshot CIE non supportato da questo archivio." }
    if (snapshot.session == null) clear() else {
      snapshot.credentials?.let { writeCredentials(it.username, it.password) }
      writeSession(snapshot.session)
    }
  }
  fun compareAndSetAuthSnapshot(
    expected: StoredAuthSnapshot?,
    updated: StoredAuthSnapshot,
    lease: AccountSessionLease? = null,
  ): Boolean = synchronized(this) {
    if (readAuthSnapshot() != expected || (lease != null && !accountGuard.isCurrent(lease, requireReady = false))) false else {
      writeAuthSnapshot(updated)
      true
    }
  }
}

private object LegacySessionGuards {
  private val guards = WeakHashMap<SessionStorage, AccountSessionGuard>()
  @Synchronized fun forStorage(storage: SessionStorage): AccountSessionGuard = guards.getOrPut(storage) {
    AccountSessionGuard().also { guard -> guard.accept(storage.readAuthSnapshot()) }
  }
}

/**
 * Injectable persistence boundary, including Android-free tests of network/session integration.
 * Production bindings must use encrypted persistence; the Context constructor is the production path.
 */
interface SecureSessionPersistence {
  fun readSnapshot(): String?
  fun readLegacySession(): String?
  fun readLegacyCredentials(): StoredCredentials?
  /** Attempt to restore any pending durable rollback image before retrying a read. */
  fun recoverBeforeRead(): Boolean = true
  /** Commit one snapshot and removal of old keys in the same durable storage transaction. */
  fun commit(snapshot: String?): Boolean
  /** Com'e' andata un'apertura intera, contenuto compreso: lo dice chi lo ha controllato, cioe' [SessionStore]. */
  fun onOpening(opened: Boolean) = Unit
  /**
   * Se un archivio che non si apre si puo' dare per perso. No finche' resta qualcosa da provare che non costa niente, come
   * riavviare il telefono.
   */
  fun lostForGood(): Boolean = false
  /**
   * Butta un archivio che non si apre piu', con le sue chiavi, per ripartire da uno vuoto. Vero solo se dell'accesso di
   * prima non resta niente che possa tornare a valere. Lo chiama solo [SessionStore.startOver].
   */
  fun discard(): Boolean = false
}

/** Generic on purpose: raw serialization/crypto errors can contain pieces of a secret payload. */
class SecureSessionStorageException : IllegalStateException("Impossibile leggere o salvare l'accesso protetto. Riprova.")

@Singleton
class SessionStore(private val persistence: SecureSessionPersistence) : SessionStorage {
  constructor(@ApplicationContext context: Context) : this(createAndroidVaultSessionPersistence(context))

  private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
  override val accountGuard = AccountSessionGuard()
  // Readers, including UI entry points, never wait for the commit gate. The complete durable
  // publication is one volatile value; separate reads of snapshot and guard could mix accounts.
  @Volatile private var publication = AuthSnapshotLease(null, accountGuard.capture(), accountGuard.authenticationEpoch())
  private val snapshot: StoredAuthSnapshot? get() = publication.snapshot
  private val sessionFlow = MutableStateFlow<UserSession?>(null)
  private val authenticationFlow = MutableStateFlow(AuthenticationState())
  private val dataEpochFlow = MutableStateFlow(publication.lease.epoch)
  val session: StateFlow<UserSession?> = sessionFlow
  val authenticationState: StateFlow<AuthenticationState> = authenticationFlow
  val dataEpoch: StateFlow<Long> = dataEpochFlow

  init {
    accountGuard.mutateBlocking {
      loadInitialSnapshot()
    }
  }

  /**
   * Re-attempts opening/migrating the encrypted archive after an initial [RestAuthenticationState.STORAGE_UNAVAILABLE]
   * without deleting or overwriting disk data.
   */
  fun retryLoad(): Boolean = accountGuard.mutateBlocking {
    if (!publication.storageUnavailable) return@mutateBlocking true
    if (!persistence.recoverBeforeRead()) return@mutateBlocking false
    loadInitialSnapshot()
  }

  /**
   * L'uscita dal vicolo cieco: l'archivio dell'accesso non si apre piu' e la persona ha scelto di ricominciare.
   *
   * Prima lo riprova un'ultima volta, nello stesso istante in cui lo butterebbe: se si apre, l'accesso torna e non si
   * cancella niente ([Boolean] falso). Altrimenti lo butta, esce e fa [cleanup], perche' i dati scritti a mano non dicono
   * di chi sono e il prossimo accesso potrebbe essere di un altro studente. Se non si riesce a buttarlo, o se non e' ancora
   * certo che sia perso ([canStartOver]), resta tutto com'era.
   */
  suspend fun startOver(cleanup: suspend () -> Unit): Boolean = accountGuard.mutate {
    if (!publication.storageUnavailable) return@mutate false
    if (persistence.recoverBeforeRead() && loadInitialSnapshot()) return@mutate false
    if (!canStartOver() || !persistence.discard()) throw SecureSessionStorageException()
    // Un guasto dopo questo momento e' un guasto nuovo, e prima di cancellare di nuovo servira' un altro riavvio.
    persistence.onOpening(true)
    publish(null, forceInvalidation = true)
    cleanup()
    true
  }

  /** Se ha senso proporre [startOver]: l'archivio non si apre, e non si aprirebbe nemmeno riavviando il telefono. */
  fun canStartOver(): Boolean = publication.storageUnavailable && persistence.lostForGood()

  private fun loadInitialSnapshot(): Boolean = try {
    val stored = persistence.readSnapshot()
    val loaded = if (stored != null) {
      json.decodeFromString<StoredAuthSnapshot>(stored).also { it.validate() }
    } else {
      migrateLegacySnapshot()
    }
    publish(loaded)
    persistence.onOpening(true)
    true
  } catch (_: Exception) {
    // Never delete an archive on an opening/decryption/parsing failure.
    persistence.onOpening(false)
    publication = AuthSnapshotLease(
      snapshot = null,
      lease = accountGuard.capture(),
      authenticationEpoch = accountGuard.authenticationEpoch(),
      storageUnavailable = true,
    )
    authenticationFlow.value = AuthenticationState(rest = RestAuthenticationState.STORAGE_UNAVAILABLE)
    false
  }

  override fun readCurrentSession(): UserSession? = snapshot?.session
  override fun readStoredCredentials(): StoredCredentials? = snapshot?.credentials
  override fun readAuthSnapshot(): StoredAuthSnapshot? = snapshot
  override fun captureAuthSnapshot(): AuthSnapshotLease = publication

  override fun writeAuthSnapshot(snapshot: StoredAuthSnapshot) = accountGuard.mutateBlocking {
    persist(snapshot)
  }

  override fun compareAndSetAuthSnapshot(expected: StoredAuthSnapshot?, updated: StoredAuthSnapshot, lease: AccountSessionLease?): Boolean =
    compareAndSetAuthSnapshotAndCapture(expected, updated, lease) != null

  /** Publish an authenticated candidate and return its admitted epoch without a second capture race. */
  fun compareAndSetAuthSnapshotAndCapture(
    expected: StoredAuthSnapshot?,
    updated: StoredAuthSnapshot,
    lease: AccountSessionLease? = null,
  ): AuthSnapshotLease? =
    accountGuard.mutateBlocking {
      if (publication.storageUnavailable) throw SecureSessionStorageException()
      if (snapshot != expected || (lease != null && !accountGuard.isCurrent(lease, requireReady = false))) null else {
        try {
          persist(updated)
        } catch (failure: SecureSessionStorageException) {
          // A disco pieno possiamo solo togliere il permesso di riprovare per questo processo.
          // Partiamo dalla copia già pubblicata. Mai pubblicare token o credenziali non salvati.
          val before = snapshot ?: throw failure
          val blocked = before.copy(authenticationState = before.authenticationState.copy(
            rest = RestAuthenticationState.REAUTHENTICATION_REQUIRED,
          ))
          if (before.authenticationState.rest != RestAuthenticationState.READY || updated != blocked) throw failure
          publish(blocked)
        }
        publication
      }
    }

  /**
   * Atomically verifies [expected]/[lease], runs [beforeCommit] inside the gate (e.g. cleaning
   * legacy unowned globals when genuinely signed out), and then durably commits and publishes [updated].
   * Refuses while [AuthSnapshotLease.storageUnavailable] is true so an unreadable archive or offline
   * derived data are never touched; if [beforeCommit] throws, nothing is committed to disk.
   */
  suspend fun compareAndSetAuthSnapshotAndCapture(
    expected: StoredAuthSnapshot?,
    updated: StoredAuthSnapshot,
    lease: AccountSessionLease? = null,
    beforeCommit: suspend () -> Unit,
  ): AuthSnapshotLease? = accountGuard.mutate {
    if (publication.storageUnavailable) throw SecureSessionStorageException()
    if (snapshot != expected || (lease != null && !accountGuard.isCurrent(lease, requireReady = false))) {
      return@mutate null
    }
    beforeCommit()
    persist(updated)
    publication
  }

  override fun writeSession(session: UserSession) = accountGuard.mutateBlocking {
    persist(updatedSessionSnapshot(session))
  }

  /** Kept for the existing bootstrap, while all secret fields still commit atomically. */
  fun writeSessionSilently(session: UserSession) = accountGuard.mutateBlocking {
    persist(updatedSessionSnapshot(session), publishSession = false)
  }

  override fun writeCredentials(username: String, password: String) = accountGuard.mutateBlocking {
    val previous = snapshot ?: StoredAuthSnapshot()
    require(previous.session?.authMethod != AuthMethod.CIE) { "Usa lo snapshot completo per cambiare metodo di accesso." }
    persist(previous.copy(credentials = StoredCredentials(username.trim(), password), cie = null))
  }

  override fun clear() = accountGuard.mutateBlocking {
    if (publication.storageUnavailable) throw SecureSessionStorageException()
    persist(null, forceInvalidation = true)
  }

  /** Logout invalidates the account and excludes all old commits until private-data cleanup finishes. */
  suspend fun clearAndRun(cleanup: suspend () -> Unit) = clearAndRunWithPrevious { cleanup() }

  /** The identity being removed and its cleanup target are chosen in the same mutation barrier. */
  suspend fun clearAndRunWithPrevious(
    expectedAuthenticationEpoch: Long? = null,
    cleanup: suspend (StoredAuthSnapshot?) -> Unit,
  ) = accountGuard.mutate {
    if (publication.storageUnavailable) throw SecureSessionStorageException()
    if (expectedAuthenticationEpoch != null && accountGuard.authenticationEpoch() != expectedAuthenticationEpoch) {
      throw IllegalStateException("L'account è cambiato. Ripeti l'operazione.")
    }
    val previous = snapshot
    persist(null, forceInvalidation = true)
    cleanup(previous)
  }

  private fun updatedSessionSnapshot(session: UserSession): StoredAuthSnapshot {
    val previous = snapshot
    val sameAccount = previous?.session?.studentId == session.studentId
    return StoredAuthSnapshot(
      session = session,
      credentials = previous?.credentials.takeIf { session.authMethod == AuthMethod.PASSWORD },
      cie = previous?.cie.takeIf { sameAccount && session.authMethod == AuthMethod.CIE },
      portal = previous?.portal.takeIf { sameAccount },
      authenticationState = if (sameAccount) previous!!.authenticationState else AuthenticationState(rest = RestAuthenticationState.READY),
    )
  }

  private fun commitDurable(value: StoredAuthSnapshot?): StoredAuthSnapshot? {
    if (publication.storageUnavailable) throw SecureSessionStorageException()
    val canonical: StoredAuthSnapshot?
    try {
      value?.validate()
      val encoded = value?.let { json.encodeToString(it) }
      // Do not retain mutable collections owned by the caller after accepting a durable snapshot.
      canonical = encoded?.let { json.decodeFromString<StoredAuthSnapshot>(it) }
      if (!persistence.commit(encoded)) throw SecureSessionStorageException()
    } catch (_: Exception) {
      // In particular, never publish an in-memory token whose refresh rotation was not persisted.
      throw SecureSessionStorageException()
    }
    return canonical
  }

  private fun persist(value: StoredAuthSnapshot?, publishSession: Boolean = true, forceInvalidation: Boolean = false) {
    val canonical = commitDurable(value)
    publish(canonical, publishSession, forceInvalidation)
  }

  private fun publish(value: StoredAuthSnapshot?, publishSession: Boolean = true, forceInvalidation: Boolean = false) {
    accountGuard.accept(value, forceInvalidation)
    // The gate is held and persistence has succeeded. An earlier reader may keep the coherent
    // old publication, which the guard can reject, but can never receive a lease for another value.
    publication = AuthSnapshotLease(value, accountGuard.capture(), accountGuard.authenticationEpoch())
    if (publishSession) {
      sessionFlow.value = value?.session
      authenticationFlow.value = value?.authenticationState ?: AuthenticationState()
      // Publish the generation after the complete durable snapshot and public session. Unlike
      // the session value, this changes even when logout/relogin returns identical credentials.
      dataEpochFlow.value = publication.lease.epoch
    }
  }

  private fun migrateLegacySnapshot(): StoredAuthSnapshot? {
    val raw = persistence.readLegacySession() ?: return null
    val session = json.decodeFromString<UserSession>(raw)
    val embedded = json.parseToJsonElement(raw) as? JsonObject
    val embeddedUsername = embedded?.get("username")?.jsonPrimitive?.content?.trim().orEmpty()
    val embeddedPassword = embedded?.get("password")?.jsonPrimitive?.content.orEmpty()
    val credentials = persistence.readLegacyCredentials() ?: if (embeddedUsername.isNotBlank() && embeddedPassword.isNotBlank()) {
      StoredCredentials(embeddedUsername, embeddedPassword)
    } else null
    val migrated = StoredAuthSnapshot(session = session, credentials = credentials)
    migrated.validate()
    // Se non si riesce a riscriverlo si entra lo stesso: il vecchio e' ancora li', e il passaggio si riprova.
    runCatching { persistence.commit(json.encodeToString(migrated)) }
    return migrated
  }
}
