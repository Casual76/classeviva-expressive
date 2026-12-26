package dev.antigravity.classevivaexpressive.core.data.sync

import dev.antigravity.classevivaexpressive.core.data.change.hasMeaningfulChangeComparedTo
import dev.antigravity.classevivaexpressive.core.data.repository.AbsencesSection
import dev.antigravity.classevivaexpressive.core.data.repository.AgendaSection
import dev.antigravity.classevivaexpressive.core.data.repository.CommunicationsSection
import dev.antigravity.classevivaexpressive.core.data.repository.DocumentsSection
import dev.antigravity.classevivaexpressive.core.data.repository.GradesSection
import dev.antigravity.classevivaexpressive.core.data.repository.HistoryKindAgenda
import dev.antigravity.classevivaexpressive.core.data.repository.HistoryKindGrade
import dev.antigravity.classevivaexpressive.core.data.repository.HistoryKindHomework
import dev.antigravity.classevivaexpressive.core.data.repository.HomeworkDedicatedSection
import dev.antigravity.classevivaexpressive.core.data.repository.HomeworkSection
import dev.antigravity.classevivaexpressive.core.data.repository.LessonsSection
import dev.antigravity.classevivaexpressive.core.data.repository.MaterialsSection
import dev.antigravity.classevivaexpressive.core.data.repository.NotesSection
import dev.antigravity.classevivaexpressive.core.data.repository.PeriodsSection
import dev.antigravity.classevivaexpressive.core.data.repository.ProfileSection
import dev.antigravity.classevivaexpressive.core.data.repository.SchoolbooksSection
import dev.antigravity.classevivaexpressive.core.data.repository.SubjectsSection
import dev.antigravity.classevivaexpressive.core.data.repository.studentScopedCacheKey
import dev.antigravity.classevivaexpressive.core.data.repository.toAgendaItemVersion
import dev.antigravity.classevivaexpressive.core.data.repository.buildLessonsWithFallback
import dev.antigravity.classevivaexpressive.core.data.repository.toCommunication
import dev.antigravity.classevivaexpressive.core.data.repository.toGradeVersion
import dev.antigravity.classevivaexpressive.core.data.repository.yearScopedCacheKey
import dev.antigravity.classevivaexpressive.core.data.preview.PrivateAssetStore
import dev.antigravity.classevivaexpressive.core.database.database.AbsenceDao
import dev.antigravity.classevivaexpressive.core.database.database.AbsenceEntity
import dev.antigravity.classevivaexpressive.core.database.database.BackupTransactionRunner
import dev.antigravity.classevivaexpressive.core.database.database.ChangeHistoryDao
import dev.antigravity.classevivaexpressive.core.database.database.ChangeHistoryEntity
import dev.antigravity.classevivaexpressive.core.database.database.CustomEventDao
import dev.antigravity.classevivaexpressive.core.database.database.StudentScoreDao
import dev.antigravity.classevivaexpressive.core.database.database.CommunicationDao
import dev.antigravity.classevivaexpressive.core.database.database.CommunicationEntity
import dev.antigravity.classevivaexpressive.core.database.database.MaterialDao
import dev.antigravity.classevivaexpressive.core.database.database.MaterialEntity
import dev.antigravity.classevivaexpressive.core.database.database.DocumentDao
import dev.antigravity.classevivaexpressive.core.database.database.DocumentEntity
import dev.antigravity.classevivaexpressive.core.database.database.AgendaDao
import dev.antigravity.classevivaexpressive.core.database.database.AgendaItemEntity
import dev.antigravity.classevivaexpressive.core.database.database.GradeDao
import dev.antigravity.classevivaexpressive.core.database.database.GradeEntity
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheDao
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheEntity
import dev.antigravity.classevivaexpressive.core.database.database.SyncMetadataDao
import dev.antigravity.classevivaexpressive.core.database.database.SyncMetadataEntity
import dev.antigravity.classevivaexpressive.core.datastore.SecureSessionStorageException
import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import dev.antigravity.classevivaexpressive.core.datastore.StoredAuthSnapshot
import dev.antigravity.classevivaexpressive.core.datastore.StoredCredentials
import dev.antigravity.classevivaexpressive.core.datastore.AccountSessionLease
import dev.antigravity.classevivaexpressive.core.datastore.AuthSnapshotLease
import dev.antigravity.classevivaexpressive.core.datastore.CieCredentials
import dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore
import dev.antigravity.classevivaexpressive.core.datastore.SettingsStore
import dev.antigravity.classevivaexpressive.core.datastore.TimetableTemplateStore
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceJustificationRequest
import dev.antigravity.classevivaexpressive.core.domain.model.AuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.AuthMethod
import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.data.repository.toAbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceCheck
import dev.antigravity.classevivaexpressive.core.domain.model.SubmissionUncertain
import dev.antigravity.classevivaexpressive.core.domain.model.BoardAttempt
import dev.antigravity.classevivaexpressive.core.domain.model.WaitingReply
import dev.antigravity.classevivaexpressive.core.domain.model.SentFile
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItemVersion
import dev.antigravity.classevivaexpressive.core.domain.model.AttachmentPayload
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.UnknownReply
import dev.antigravity.classevivaexpressive.core.domain.model.UnknownFile
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentAsset
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentKind
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSource
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSubmission
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSubmissionReceipt
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialAsset
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.NoteDetail
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardAction
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardActionType
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardReply
import dev.antigravity.classevivaexpressive.core.network.client.NoticeboardServerReplies
import dev.antigravity.classevivaexpressive.core.domain.model.mergeServerSign
import dev.antigravity.classevivaexpressive.core.domain.model.mergeServerJoin
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolbookCourse
import dev.antigravity.classevivaexpressive.core.domain.model.Subject
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.classevivaexpressive.core.domain.usecase.PredictiveTimetableUseCase
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaTooManyRequestsException
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaNetworkException
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaRateLimitedException
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaRestClient
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaUnrecognizedPayloadException
import dev.antigravity.classevivaexpressive.core.network.client.LoginResult
import dev.antigravity.classevivaexpressive.core.network.client.PortalClient
import dev.antigravity.classevivaexpressive.core.network.client.SchoolForm
import dev.antigravity.classevivaexpressive.core.network.client.PortalSubmissionUnconfirmedException
import dev.antigravity.classevivaexpressive.core.network.client.isSameReply
import dev.antigravity.classevivaexpressive.core.network.client.isServerRefusal
import dev.antigravity.classevivaexpressive.core.network.client.requestsStoppedBy
import dev.antigravity.classevivaexpressive.core.network.client.withExpectedAccount
import dev.antigravity.classevivaexpressive.core.network.client.withRequestBrake
import java.time.LocalDate
import java.time.ZoneId
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray

private const val InteractiveRefreshCooldownMillis = 5L * 60L * 1000L
private const val IncompleteGrades = "Elenco dei voti incompleto"
private const val InteractiveRefreshCacheMaxAgeMillis = 5L * 60L * 1000L

/** Ogni quanto la sincronizzazione in sottofondo rilegge la sezione Compiti. */
private const val DedicatedHomeworkFastIntervalMillis = 20L * 60L * 1000L

/** Quante circolari si segnano lette insieme sul registro. */
private const val MarkReadsAtOnce = 4

/** La pausa dopo un 429: quella che chiede `Retry-After`, o un quarto d'ora se manca, fra un minuto e sei ore. */
private const val RequestPauseKey = "requests_paused_until"
private const val DefaultRequestPauseMillis = 15L * 60L * 1000L
private const val MinRequestPauseMillis = 60L * 1000L
private const val MaxRequestPauseMillis = 6L * 60L * 60L * 1000L

/** Separate from content and from successful background reads of a limited date window. */
internal fun fullRefreshFreshnessCacheKey(studentId: String, section: String, schoolYear: SchoolYearRef): String =
  yearScopedCacheKey(studentId, "full_refresh::$section", schoolYear)

private class AlreadyJustified(val rows: List<AbsenceRecord>) : Exception()
internal data class AbsenceAttempt(val date: String, val type: String, val state: AbsenceCheck) {
  fun matches(row: AbsenceRecord) = row.explicit && row.date == date && row.type.name == type
}

class JustificationPausedException(message: String, cause: Throwable? = null) : Exception(message, cause)

@Singleton
class SchoolSyncCoordinator @Inject constructor(
  private val json: Json,
  private val restClient: ClassevivaRestClient,
  private val portalClient: PortalClient,
  private val sessionStore: SessionStore,
  private val schoolYearStore: SchoolYearStore,
  private val timetableTemplateStore: TimetableTemplateStore,
  private val snapshotCacheDao: SnapshotCacheDao,
  private val syncMetadataDao: SyncMetadataDao,
  private val gradeDao: GradeDao,
  private val agendaDao: AgendaDao,
  private val changeHistoryDao: ChangeHistoryDao,
  private val absenceDao: AbsenceDao,
  private val communicationDao: CommunicationDao,
  private val materialDao: MaterialDao,
  private val documentDao: DocumentDao,
  private val privateAssetStore: PrivateAssetStore,
  private val predictiveTimetableUseCase: PredictiveTimetableUseCase,
  private val customEventDao: CustomEventDao,
  private val studentScoreDao: StudentScoreDao,
  private val settingsStore: SettingsStore,
  private val userLocalSync: UserLocalSyncRecorder = UserLocalSyncRecorder.NoOp,
) {
  @Inject internal lateinit var snapshotTransactions: BackupTransactionRunner
  @Volatile private var activeSession: UserSession? = null
  val syncStatus = MutableStateFlow(SyncStatus())
  private val syncMutex = Mutex()
  private val authenticationMutex = Mutex()
  private val lastInteractiveRefreshAttempts = java.util.concurrent.ConcurrentHashMap<String, Long>()
  private val lastDedicatedHomeworkFetch = java.util.concurrent.ConcurrentHashMap<String, Long>()
  private val tryHomeworkRestNext = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
  /** L'orologio della pausa dopo un 429, sostituibile nelle prove. */
  internal var requestPauseClock: () -> Long = System::currentTimeMillis

  @Synchronized
  fun attachSession(session: UserSession?) {
    if (activeSession?.studentId != session?.studentId) syncStatus.value = SyncStatus()
    activeSession = session
    restClient.setSession(session)
  }

  private data class SessionOperation(
    val session: UserSession,
    val lease: AccountSessionLease,
    val requireReady: Boolean,
  )

  private fun captureSessionOperation(allowOffline: Boolean = false): SessionOperation {
    val captured = sessionStore.captureAuthSnapshot()
    val session = captured.snapshot?.session ?: throw ClassevivaNetworkException("Sessione assente.")
    val operation = SessionOperation(session, captured.lease, requireReady = !allowOffline)
    ensureSessionUnchanged(operation)
    return operation
  }

  private fun ensureSessionUnchanged(operation: SessionOperation) {
    if (!sessionStore.accountGuard.isCurrent(operation.lease, requireReady = operation.requireReady)) {
      throw ClassevivaNetworkException("La sessione è cambiata; il risultato precedente è stato scartato.")
    }
  }

  /** Admission and the suspended write/effect share the same gate as logout and account changes. */
  private suspend fun <T> commitOperation(operation: SessionOperation, block: suspend () -> T): T = withExpectedAccount(operation.lease) {
    var admitted = false
    val result = sessionStore.accountGuard.withCurrentAccount(operation.lease, operation.requireReady) {
      currentCoroutineContext().ensureActive()
      admitted = true
      block()
    }
    if (!admitted) throw ClassevivaNetworkException("La sessione è cambiata; il risultato precedente è stato scartato.")
    @Suppress("UNCHECKED_CAST")
    result as T
  }

  private suspend fun <T> authenticate(block: suspend () -> T): T = withContext(Dispatchers.IO) {
    if (!authenticationMutex.tryLock()) throw ClassevivaNetworkException("Un accesso è già in corso.")
    try { block() } finally { authenticationMutex.unlock() }
  }

  private suspend fun <T> sessionResult(
    allowOffline: Boolean = false,
    block: suspend (SessionOperation) -> T,
  ): Result<T> = try {
    val operation = captureSessionOperation(allowOffline)
    Result.success(withContext(Dispatchers.IO) { withExpectedAccount(operation.lease) {
      block(operation).also { ensureSessionUnchanged(operation) }
    } })
  } catch (cancelled: CancellationException) {
    throw cancelled
  } catch (error: Exception) {
    Result.failure(error)
  }

  suspend fun login(username: String, password: String): UserSession = authenticate {
    val started = sessionStore.captureAuthSnapshot()
    if (started.storageUnavailable) throw SecureSessionStorageException()
    val result = restClient.login(username, password)
    currentCoroutineContext().ensureActive()
    val provisional = UserSession(
      token = result.token,
      studentId = result.studentId,
      username = username.trim(),
      profile = result.profileHint,
      authMethod = AuthMethod.PASSWORD,
      ident = result.ident,
    )
    finishAuthentication(started, StoredAuthSnapshot(
      session = provisional,
      credentials = StoredCredentials(username.trim(), password),
      authenticationState = AuthenticationState(rest = RestAuthenticationState.READY),
    ))
  }

  suspend fun loginWithCie(pa: String, portalCookieHeader: String, expectedEpoch: Long?): UserSession = authenticate {
    val started = sessionStore.captureAuthSnapshot()
    if (started.storageUnavailable) throw SecureSessionStorageException()
    if (expectedEpoch != null && started.authenticationEpoch != expectedEpoch) {
      throw ClassevivaNetworkException("L'accesso è cambiato. Ripeti l'operazione.")
    }
    currentCoroutineContext().ensureActive()
    val result = restClient.loginWithCie(pa)
    currentCoroutineContext().ensureActive()
    val provisional = UserSession(
      token = result.token,
      studentId = result.studentId,
      username = result.ident,
      profile = result.profileHint,
      authMethod = AuthMethod.CIE,
      ident = result.ident,
    )
    val existingPortal = started.snapshot?.portal?.takeIf {
      it.ident == result.ident && it.studentId == result.studentId
    }
    finishAuthentication(started, StoredAuthSnapshot(
      session = provisional,
      cie = CieCredentials(result.pa, result.refreshToken, result.ident, result.expiresAtEpochMillis),
      portal = existingPortal,
      authenticationState = AuthenticationState(
        rest = RestAuthenticationState.READY,
        portal = if (existingPortal == null) dev.antigravity.classevivaexpressive.core.domain.model.PortalAuthenticationState.UNAVAILABLE
          else dev.antigravity.classevivaexpressive.core.domain.model.PortalAuthenticationState.READY,
      ),
    ), portalCookieHeader)
  }

  private suspend fun finishAuthentication(
    started: AuthSnapshotLease,
    candidate: StoredAuthSnapshot,
    portalCookieHeader: String = "",
  ): UserSession {
    val provisional = checkNotNull(candidate.session)
    if (started.snapshot?.session?.studentId?.let { it != provisional.studentId } == true) {
      throw ClassevivaNetworkException("Per cambiare studente, esci prima dall'account corrente.")
    }
    currentCoroutineContext().ensureActive()
    // A background refresh can change readiness while CieID is open or while the exchange is
    // in flight. Retry against the latest durable snapshot only while the identity epoch agrees.
    // Logout/re-entry (including the same student) always changes that epoch.
    var admitted: AuthSnapshotLease? = null
    repeat(3) {
      if (admitted != null) return@repeat
      currentCoroutineContext().ensureActive()
      val latest = sessionStore.captureAuthSnapshot()
      if (latest.storageUnavailable) {
        throw SecureSessionStorageException()
      }
      if (latest.authenticationEpoch != started.authenticationEpoch) {
        throw ClassevivaNetworkException("L'accesso è cambiato. Ripeti l'operazione.")
      }
      if (latest.snapshot?.session?.studentId?.let { it != provisional.studentId } == true) {
        throw ClassevivaNetworkException("Per cambiare studente, esci prima dall'account corrente.")
      }
      val verifiedPortal = latest.snapshot?.portal?.takeIf {
        it.studentId == provisional.studentId && (provisional.ident == null || it.ident == provisional.ident)
      }
      val readyCandidate = candidate.copy(
        session = provisional.copy(loginId = latest.snapshot?.session?.loginId ?: java.util.UUID.randomUUID().toString()),
        portal = verifiedPortal,
        authenticationState = candidate.authenticationState.copy(
          portal = if (verifiedPortal == null) dev.antigravity.classevivaexpressive.core.domain.model.PortalAuthenticationState.UNAVAILABLE
            else checkNotNull(latest.snapshot).authenticationState.portal,
        ),
      )
      admitted = if (latest.snapshot?.session == null) {
        // Older versions could leave unowned global templates after logout. Active legacy
        // sessions retain their own templates, including when they need reauthentication.
        // Check storage availability, clean genuinely unowned globals, and commit under the same
        // mutation gate so STORAGE_UNAVAILABLE never wipes offline data and a crash cannot leave
        // a newly committed session alongside stale unowned globals.
        sessionStore.compareAndSetAuthSnapshotAndCapture(latest.snapshot, readyCandidate, latest.lease) {
          clearAccountDerivedState()
        }
      } else {
        sessionStore.compareAndSetAuthSnapshotAndCapture(latest.snapshot, readyCandidate, latest.lease)
      }
    }
    val committed = admitted ?: throw ClassevivaNetworkException("L'accesso è cambiato. Ripeti l'operazione.")
    sessionStore.accountGuard.withCurrentAccount(committed.lease) { attachSession(sessionStore.readCurrentSession()) }
      ?: throw ClassevivaNetworkException("L'accesso è cambiato. Ripeti l'operazione.")
    return withExpectedAccount(committed.lease) {
    // L'accesso è già valido. Anche la verifica facoltativa del portale può chiedere una pausa.
    val (profile, limit) = withRequestBrake {
      if (provisional.authMethod == AuthMethod.CIE && portalCookieHeader.isNotBlank()) {
        val portal = runSyncCatching { portalClient.importCieCookies(portalCookieHeader, checkNotNull(provisional.ident)) }
        val stopped = requestsStoppedBy() ?: (portal.exceptionOrNull() as? ClassevivaRateLimitedException)
        if (stopped != null) return@withRequestBrake null to stopped
      }
      val card = runSyncCatching { restClient.getProfile() }
      card.getOrNull() to (requestsStoppedBy() ?: (card.exceptionOrNull() as? ClassevivaRateLimitedException))
    }
    if (profile != null && (profile.id.isBlank() || profile.id == provisional.studentId)) {
      val current = sessionStore.readAuthSnapshot()
      val currentSession = current?.session
      if (current != null && currentSession != null && currentSession.studentId == provisional.studentId) {
        runSyncCatching {
          sessionStore.compareAndSetAuthSnapshot(
            current,
            current.copy(session = currentSession.copy(profile = profile)),
            committed.lease,
          )
        }
      }
    }
    sessionStore.accountGuard.withCurrentAccount(committed.lease) { attachSession(sessionStore.readCurrentSession()) }
      ?: throw ClassevivaNetworkException("L'accesso è cambiato. Ripeti l'operazione.")
    if (limit != null) {
      val operation = SessionOperation(provisional, committed.lease, requireReady = true)
      publishWait(operation, limit)
      runSyncCatching { recordRequestPause(operation, limit) }
    } else {
      runSyncCatching { refreshAll(force = true) }
    }
    sessionStore.accountGuard.withCurrentAccount(committed.lease, requireReady = false) {
      sessionStore.readCurrentSession()
    } ?: throw ClassevivaNetworkException("L'accesso è cambiato. Ripeti l'operazione.")
    }
  }

  fun authToken(): String? = restClient.currentToken()

  fun clearPortalSession() = portalClient.clearSession()

  /** Called inside the logout gate; global derived templates must not become another user's data. */
  /** Gli studenti di cui il telefono ha dati, quando l'accesso non si apre e non dice di chi era. */
  suspend fun knownStudentIds(): List<String> = syncMetadataDao.getKnownStudentIds().filter(String::isNotBlank)

  suspend fun clearAccountDerivedState() {
    var failure: Exception? = null
    suspend fun attempt(block: suspend () -> Unit) {
      try { block() } catch (error: Exception) {
        if (failure == null) failure = error else failure?.addSuppressed(error)
      }
    }
    attempt { timetableTemplateStore.writeAllTemplates(emptyMap()) }
    attempt { customEventDao.clearAll() }
    attempt { studentScoreDao.clearAll() }
    // I colori delle materie stanno nelle impostazioni comuni: restando, chi entra dopo li manderebbe al suo Account Pampa.
    // Si tolgono solo di qui: passare dal repository li registrerebbe come cancellati anche nell'account di chi esce.
    attempt {
      if (settingsStore.readSettings().subjectColors.isNotEmpty()) {
        settingsStore.update { it.copy(subjectColors = emptyMap()) }
      }
    }
    attempt { userLocalSync.onClassevivaAccountCleared() }
    lastInteractiveRefreshAttempts.clear()
    lastDedicatedHomeworkFetch.clear()
    tryHomeworkRestNext.clear()
    syncStatus.value = SyncStatus()
    failure?.let { throw it }
  }

  suspend fun refreshAll(force: Boolean = false): SyncStatus {
    if (!force && syncMutex.isLocked) return syncStatus.value
    val operation = captureSessionOperation()
    return withExpectedAccount(operation.lease) {
    val selectedYear = schoolYearStore.observeSelectedSchoolYear().first()
    refreshSelectedSections(selectedYear = selectedYear, force = force, refreshProfile = true)
    }
  }

  suspend fun refreshSections(
    force: Boolean = false,
    sections: Set<String>,
    refreshProfile: Boolean = false,
  ): SyncStatus {
    if (sections.isEmpty() && !refreshProfile) return syncStatus.value
    if (!force && syncMutex.isLocked) return syncStatus.value
    val operation = captureSessionOperation()
    return withExpectedAccount(operation.lease) {
    val selectedYear = schoolYearStore.observeSelectedSchoolYear().first()
    val selectedSections = if (refreshProfile) sections + ProfileSection else sections
    refreshSelectedSections(
      selectedYear = selectedYear,
      force = force,
      refreshProfile = refreshProfile,
      sections = selectedSections,
    )
    }
  }

  suspend fun refreshCurrentSchoolYearForNotifications(
    force: Boolean = false,
    sections: Set<String>? = null,
    mode: BackgroundSyncMode = BackgroundSyncMode.FULL,
  ): SyncStatus {
    if (!force && syncMutex.isLocked) return syncStatus.value
    return refreshSelectedSections(
      selectedYear = schoolYearStore.currentSchoolYearRef(),
      force = force,
      refreshProfile = false,
      sections = sections,
      mode = mode,
      allowAutomaticFallback = false,
    )
  }

  suspend fun refreshCurrentSchoolYearMaintenance(force: Boolean = false): SyncStatus {
    return refreshSelectedSections(
      selectedYear = schoolYearStore.currentSchoolYearRef(),
      force = force,
      refreshProfile = true,
      sections = BackgroundSyncPolicy.maintenanceSections(),
      mode = BackgroundSyncMode.MAINTENANCE,
      allowAutomaticFallback = false,
    )
  }

  suspend fun refreshAbsences(force: Boolean = false): Result<List<AbsenceRecord>> = sessionResult { operation ->
    val selectedYear = schoolYearStore.observeSelectedSchoolYear().first()
    val status = refreshSelectedSections(
      selectedYear = selectedYear,
      force = force,
      refreshProfile = false,
      sections = setOf(AbsencesSection),
    )
    // Solo se sono le assenze a non essere arrivate: quando non serve chiedere, questo e' lo stato di tutta l'app.
    if (status.state == SyncState.PARTIAL && AbsencesSection in status.failedSections) {
      // Il motivo vero, quando il livello di rete l'ha scritto: "verificare la connessione" detto a
      // chi e' connesso e vede aggiornarsi tutto il resto non aiuta nessuno a capire cosa non va.
      throw ClassevivaNetworkException(
        status.message?.takeIf(String::isNotBlank)
          ?: "Impossibile aggiornare le assenze. Verificare la connessione.",
      )
    }
    val effectiveYear = schoolYearStore.observeSelectedSchoolYear().first()
    readYearScopedValue(operation, AbsencesSection, effectiveYear, emptyList<AbsenceRecord>())
  }

  suspend fun refreshHomeworks(force: Boolean = false): List<Homework> {
    val operation = captureSessionOperation()
    return withExpectedAccount(operation.lease) {
    val selectedYear = schoolYearStore.observeSelectedSchoolYear().first()
    refreshSelectedSections(
      selectedYear = selectedYear,
      force = force,
      refreshProfile = false,
      sections = setOf(HomeworkSection),
    )
    val effectiveYear = schoolYearStore.observeSelectedSchoolYear().first()
    readYearScopedValue(operation, HomeworkSection, effectiveYear, emptyList())
    }
  }

  suspend fun submitHomework(submission: HomeworkSubmission): Result<HomeworkSubmissionReceipt> = sessionResult { operation ->
    val selectedYear = schoolYearStore.observeSelectedSchoolYear().first()
    val submitUrl = submission.submitUrl
      ?: throw ClassevivaNetworkException("Questo compito non si consegna dall'app: fallo sul sito di ClasseViva.")
    portalClient.submitHomework(
      submitUrl = submitUrl,
      text = submission.text,
      attachment = submission.attachments.firstOrNull(),
    )
    refreshSchoolYear(
      selectedYear = selectedYear,
      force = true,
      refreshProfile = false,
      sections = setOf(HomeworkSection),
    )
    HomeworkSubmissionReceipt(
      homeworkId = submission.homeworkId,
      state = "SUCCESS",
      submittedAt = java.time.LocalDateTime.now().toString().take(16),
      message = "Compito inviato tramite portale on-device.",
    )
  }

  suspend fun getCommunicationDetail(pubId: String, evtCode: String) = sessionResult(allowOffline = true) { operation ->
    val studentId = operation.session.studentId
    val year = schoolYearStore.observeSelectedSchoolYear().first()
    val key = listOf(studentId, year.id, pubId, evtCode)
    val pending = boardPosts[key]
    val entity = communicationDao.getByPubIdAndEvtCode(studentId, year.id, pubId, evtCode)
    val base = entity?.toCommunication(json)
    val restDetail = if (base == null) watchLimit(operation) { restClient.getCommunicationDetail(pubId, evtCode) }
    else runSyncCatching { watchLimit(operation) { restClient.getCommunicationDetail(base) } }.getOrElse {
      // L'anteprima locale non contiene una risposta verificata.
      CommunicationDetail(base, base.contentPreview.ifBlank { base.title }, actions = base.actions)
    }
    if (restDetail.communication.pubId != pubId || restDetail.communication.evtCode != evtCode) throw ClassevivaUnrecognizedPayloadException()
    val detail = enrichCommunicationDetailFromPortalIfNeeded(restDetail, operation)
    if (!filterByDate(detail.communication.date, schoolYearStart(year), schoolYearEnd(year))) {
      throw ClassevivaNetworkException("La circolare non appartiene all'anno selezionato.")
    }
    syncMutex.withLock {
      if (pending !== boardPosts[key]) throw SubmissionUncertain(UnknownReply)
      val saved = commitOperation(operation) { communicationDao.saveRead(detail.communication.toEntity(studentId, year.id), entity) }
      if (detail.replyText != null) boardPosts[key] = BoardAttempt(UnknownReply)
      else if (detail.replyChecked) boardPosts.remove(key)
      detail.withSavedReplies(saved).copy(replyCheck = boardPosts[key], fileCheck = boardPosts[key + "file"])
    }
  }

  suspend fun downloadAttachmentBytes(url: String): ByteArray = restClient.downloadAttachmentBytes(url)

  suspend fun downloadAttachmentToFile(
    url: String,
    destination: java.io.File,
    maxBytes: Long = ClassevivaRestClient.MAX_ATTACHMENT_DOWNLOAD_BYTES,
  ) = restClient.downloadAttachmentToFile(url, destination, maxBytes)

  /**
   * Segna lette le circolari scelte. Senza rete, o con l'accesso da rinnovare, lo diventano solo sul telefono; se
   * invece ClasseViva risponde di no restano da leggere, e il risultato lo dice.
   */
  internal suspend fun markCommunicationsReadRemotely(chosen: List<CommunicationEntity>): Result<Unit> =
    sessionResult(allowOffline = true) { operation -> markReadRemotely(operation, chosen) }

  /**
   * La lettura dell'avviso porta le risposte salvate su ClasseViva: segnando letta una circolare che
   * chiede una firma o un'adesione la riga le tiene, cosi' sa se la richiesta e' ancora aperta.
   * Senza risposte dal server ci pensa [CommunicationDao.markRead], che la lascia aperta.
   */
  private suspend fun saveServerReplies(entity: CommunicationEntity, server: NoticeboardServerReplies?) {
    if (server == null) {
      communicationDao.markRead(entity.studentId, entity.schoolYearId, entity.id)
      return
    }
    val join = if (entity.needsJoin && server.hasJoin) {
      entity.joinReply.toNoticeboardReply().mergeServerJoin(server.joined).name
    } else entity.joinReply
    val sign = if (entity.needsAck && server.hasSign) {
      entity.signReply.toNoticeboardReply().mergeServerSign(server.signed).name
    } else entity.signReply
    communicationDao.saveRead(entity.copy(joinReply = join, signReply = sign), entity)
  }

  suspend fun markAllCommunicationsReadRemotely(): Result<Unit> = sessionResult { operation ->
    val selectedYear = schoolYearStore.observeSelectedSchoolYear().first()
    markReadRemotely(operation, communicationDao.getUnread(operation.session.studentId, selectedYear.id))
  }

  private suspend fun markReadRemotely(operation: SessionOperation, unread: List<CommunicationEntity>) {
    require(unread.all { it.studentId == operation.session.studentId })
    // Poche alla volta, con la riga gia' salvata. Al primo «troppe richieste» non ne parte un'altra: insistere farebbe
    // rifiutare anche voti e agenda.
    // La selezione era seriale. Un accesso respinto non deve trovare altre tre richieste già partite.
    val slots = Semaphore(if (operation.requireReady) MarkReadsAtOnce else 1)
    val refused = AtomicBoolean(false)
    val failures = coroutineScope {
      unread.map { entity ->
        async {
          if (entity.pubId.isBlank() || entity.evtCode.isBlank()) {
            commitOperation(operation) { saveServerReplies(entity, server = null) }
            null
          } else {
            slots.withPermit {
              if (refused.get()) return@withPermit entity.id
              runSyncCatching {
                val server = try {
                  restClient.markNoticeboardRead(entity.toCommunication(json))
                } catch (error: ClassevivaNetworkException) {
                  // «Segna tutte lette» vuole il registro; per quelle scelte basta il telefono, se non ha detto di no.
                  if (operation.requireReady || error.isServerRefusal()) throw error
                  null
                }
                commitOperation(operation) { saveServerReplies(entity, server) }
              }.exceptionOrNull()?.let { error ->
                if (error is ClassevivaTooManyRequestsException) refused.set(true)
                // Vale anche per il sottofondo, che altrimenti riparte fra due minuti.
                if (error is ClassevivaRateLimitedException) runSyncCatching { recordRequestPause(operation, error) }
                entity.id
              }
            }
          }
        }
      }.map { it.await() }.filterNotNull()
    }

    if (refused.get()) {
      val left = if (failures.size == 1) "resta una comunicazione" else "restano ${failures.size} comunicazioni"
      throw ClassevivaTooManyRequestsException("Troppe richieste a Classeviva: $left da segnare. Riprova tra qualche minuto.")
    }
    if (failures.isNotEmpty()) {
      val message = when (failures.size) {
        1 -> "Una comunicazione non è stata segnata come letta sul registro."
        else -> "${failures.size} comunicazioni non sono state segnate come lette sul registro."
      }
      throw ClassevivaNetworkException(message)
    }
  }

  private fun noticeForm(detail: CommunicationDetail, operation: SessionOperation) = SchoolForm(operation.session.studentId, checkNotNull(detail.sourceSchoolYearId), notice = detail.communication) {
    ensureSessionUnchanged(operation)
    ensureCommunicationScope(detail, operation.session.studentId, schoolYearStore.observeSelectedSchoolYear().first())
  }

  private fun ensureCommunicationScope(detail: CommunicationDetail, studentId: String, year: SchoolYearRef) {
    if (detail.sourceStudentId != studentId || detail.sourceSchoolYearId != year.id ||
      !filterByDate(detail.communication.date, schoolYearStart(year), schoolYearEnd(year))
    ) {
      throw ClassevivaNetworkException("Riapri la circolare per verificare lo studente e l'anno prima di rispondere.")
    }
  }

  /** Firma la circolare ([accept] vero) o rifiuta la firma ([accept] falso). */
  suspend fun acknowledgeCommunication(
    detail: CommunicationDetail,
    accept: Boolean = true,
  ): Result<CommunicationDetail> = answerCommunication(detail, join = null, sign = accept)

  /** Aderisce alla circolare ([accept] vero) o dice di non aderire ([accept] falso). */
  suspend fun joinCommunication(
    detail: CommunicationDetail,
    accept: Boolean = true,
  ): Result<CommunicationDetail> = answerCommunication(detail, join = accept, sign = null)

  /**
   * La risposta a una richiesta che si accetta o si rifiuta: l'adesione ([join]) o la firma ([sign]).
   *
   * Va su ClasseViva con la lettura dell'avviso ([ClassevivaRestClient.respondNoticeboard]), che dice
   * se l'ha registrata. Niente ripiego sul portale: il modulo si trovava a parole chiave e poteva
   * mandare una firma al posto di un'adesione, e un successo del portale non prova la risposta. La
   * risposta si salva sulla riga, cosi' la circolare smette di chiedere, e resta alle sincronizzazioni.
   */
  private suspend fun answerCommunication(
    detail: CommunicationDetail,
    join: Boolean?,
    sign: Boolean?,
  ): Result<CommunicationDetail> = sessionResult { operation ->
    val selectedYear = schoolYearStore.observeSelectedSchoolYear().first()
    val communication = detail.communication
    if (communication.pubId.isBlank() || communication.evtCode.isBlank()) {
      throw ClassevivaNetworkException("Questa circolare non ha gli identificativi di ClasseViva: rispondi dal registro.")
    }
    val studentId = operation.session.studentId
    ensureCommunicationScope(detail, studentId, selectedYear)
    val answered = restClient.respondNoticeboard(communication, join = join, sign = sign)
    val action = if (join != null) NoticeboardActionType.JOIN else NoticeboardActionType.ACKNOWLEDGE
    val saved = commitOperation(operation) {
      runSyncCatching {
        communicationDao.saveRead(
          answered.communication.toEntity(studentId, selectedYear.id),
          communication.toEntity(studentId, selectedYear.id),
          action,
        )
      }.getOrElse { cause ->
        throw ClassevivaNetworkException("Risposta inviata ma non salvata sul dispositivo. Controlla sul registro prima di riprovare.", cause)
      }
    }
    runSyncCatching { refreshCommunicationsSnapshot(selectedYear, operation) }
    answered.withSavedReplies(saved).keepingPortalDetailsOf(detail)
  }

  private val boardPosts = java.util.concurrent.ConcurrentHashMap<List<String>, BoardAttempt>()

  suspend fun replyToCommunication(detail: CommunicationDetail, text: String) = sendToBoard(detail, text, null)

  suspend fun uploadCommunicationFile(detail: CommunicationDetail, fileName: String, mimeType: String?, bytes: ByteArray) =
    sendToBoard(detail, null, AttachmentPayload(fileName, mimeType, Base64.getEncoder().encodeToString(bytes)))

  private suspend fun sendToBoard(
    detail: CommunicationDetail, text: String?, file: AttachmentPayload?,
  ): Result<CommunicationDetail> = sessionResult { operation ->
    withSchoolPost(operation) {
      val year = schoolYearStore.observeSelectedSchoolYear().first()
      val student = operation.session.studentId
      ensureCommunicationScope(detail, student, year)
      val notice = detail.communication
      val url = (if (file == null) detail.replyUrl else detail.fileUploadUrl) ?: detail.portalDetailUrl
      if (url.isNullOrBlank()) throw ClassevivaNetworkException("Non riesco a compilare questo modulo dall'app. Prova sul sito di ClasseViva.")
      val publication = listOf(student, year.id, notice.pubId, notice.evtCode)
      val key = if (file == null) publication else publication + "file"
      val previous = boardPosts[key]
      fun current() = detail.copy(replyCheck = boardPosts[publication], fileCheck = boardPosts[publication + "file"], fileConfirmed = false)
      if (previous != null && (file == null || !detail.fileConfirmed || detail.fileCheck !== previous)) {
        throw SubmissionUncertain(previous.message, registered = current())
      }
      val unknown = if (file == null) UnknownReply else UnknownFile
      try {
        val form = noticeForm(detail, operation)
        if (file != null) {
          portalClient.uploadNoticeboard(url, file, form)
          boardPosts[key] = BoardAttempt(SentFile)
          return@withSchoolPost current()
        }
        if (detail.replyText != null) throw ClassevivaNetworkException("Sul registro risulta già una risposta.")
        val written = checkNotNull(text)
        portalClient.replyNoticeboard(url, written, form)
        val read = runSyncCatching { restClient.getCommunicationDetail(notice) }
        boardPosts[key] = BoardAttempt(UnknownReply)
        val remote = read.getOrElse { throw SubmissionUncertain(unknown, it) }
        if (remote.communication.pubId != notice.pubId || remote.communication.evtCode != notice.evtCode) throw SubmissionUncertain(unknown)
        if (!remote.replyChecked || remote.replyText == null) {
          val message = if (remote.replyChecked) WaitingReply else unknown
          boardPosts[key] = BoardAttempt(message)
          throw SubmissionUncertain(message, registered = current())
        }
        val updated = remote.copy(sourceStudentId = student, sourceSchoolYearId = year.id, fileCheck = boardPosts[publication + "file"])
          .keepingPortalDetailsOf(detail)
        if (!isSameReply(remote, written)) throw SubmissionUncertain("Sul registro risulta una risposta diversa.", registered = updated)
        runSyncCatching { commitOperation(operation) { communicationDao.markRead(student, year.id, notice.id) } }
        updated
      } catch (error: PortalSubmissionUnconfirmedException) {
        boardPosts[key] = BoardAttempt(unknown)
        throw SubmissionUncertain(unknown, error, current())
      } catch (cancelled: CancellationException) {
        boardPosts[key] = BoardAttempt(unknown)
        throw cancelled
      }
    }
  }

  suspend fun getNoteDetail(id: String, categoryCode: String): Result<NoteDetail> = sessionResult(allowOffline = true) { operation ->
    val selectedYear = schoolYearStore.observeSelectedSchoolYear().first()
    runSyncCatching {
      restClient.getNoteDetail(id, categoryCode)
    }.getOrElse { error ->
      val cached = readYearScopedValue(operation, NotesSection, selectedYear, emptyList<Note>())
        .firstOrNull { note -> note.id == id && note.categoryCode == categoryCode }
        ?: throw error
      NoteDetail(
        note = cached,
        content = cached.contentPreview
          .takeIf(String::isNotBlank)
          ?: cached.title.ifBlank { cached.categoryLabel },
      )
    }.also {
      runSyncCatching { refreshNotesSnapshot(selectedYear, operation) }
    }
  }

  suspend fun openMaterial(item: MaterialItem): Result<MaterialAsset> = sessionResult(allowOffline = true) { operation ->
    val session = operation.session
    restClient.resolveMaterialExternalUrl(item)?.takeIf(String::isNotBlank)?.let { externalUrl ->
      ensureSessionUnchanged(operation)
      val attachment = item.attachments.firstOrNull { it.url == externalUrl }
      return@sessionResult MaterialAsset(
        id = item.id,
        title = item.title,
        objectType = item.objectType,
        fileName = attachment?.name,
        mimeType = attachment?.mimeType,
        externalUrl = externalUrl,
        capabilityState = item.capabilityState,
      )
    }
    val schoolYear = schoolYearStore.observeSelectedSchoolYear().first()
    ensureSessionUnchanged(operation)
    val cacheId = "${item.id}:${item.objectId}:${item.sharedAt}"
    privateAssetStore.find(session.studentId, schoolYear.id, cacheId)?.let { cached ->
      ensureSessionUnchanged(operation)
      return@sessionResult MaterialAsset(
        id = item.id,
        title = item.title,
        objectType = item.objectType,
        fileName = cached.fileName,
        mimeType = guessMimeType(item.title, cached.fileName, null),
        contentUri = cached.contentUri,
        capabilityState = item.capabilityState,
      )
    }
    restClient.openMaterialStream(item).use { stream ->
      val fileName = stream.fileName ?: item.title
      val mimeType = guessMimeType(item.title, fileName, stream.mimeType)
      try {
        val contentUri = privateAssetStore.store(
          studentId = session.studentId,
          schoolYearId = schoolYear.id,
          assetId = cacheId,
          displayName = fileName,
          mimeType = mimeType,
          input = stream.byteStream(),
          validateBeforeCommit = { ensureSessionUnchanged(operation) },
          admitCommit = { effect -> commitOperation(operation) { effect() } },
        )
        ensureSessionUnchanged(operation)
        MaterialAsset(
          id = item.id,
          title = item.title,
          objectType = item.objectType,
          fileName = fileName,
          mimeType = mimeType,
          contentUri = contentUri,
          capabilityState = item.capabilityState,
        )
      } catch (error: Throwable) {
        sessionStore.accountGuard.withCurrentAccount(operation.lease, operation.requireReady) {
          privateAssetStore.delete(session.studentId, schoolYear.id, cacheId)
        }
        throw error
      }
    }
  }

  suspend fun openDocument(item: DocumentItem): Result<DocumentAsset> = sessionResult(allowOffline = true) { operation ->
    val session = operation.session
    val schoolYear = schoolYearStore.observeSelectedSchoolYear().first()
    ensureSessionUnchanged(operation)
    val cacheId = documentCacheId(item)
    privateAssetStore.find(session.studentId, schoolYear.id, cacheId)?.let { cached ->
      ensureSessionUnchanged(operation)
      return@sessionResult DocumentAsset(
        id = item.id,
        title = item.title,
        fileName = cached.fileName,
        mimeType = guessMimeType(item.title, cached.fileName, null),
        contentUri = cached.contentUri,
        capabilityState = item.capabilityState,
      )
    }
    val remote = when (item.kind) {
      DocumentKind.DOCUMENT -> restClient.openDocumentStream(item)
      DocumentKind.SCHOOL_REPORT -> portalClient.openSchoolReport(
        viewUrl = item.portalViewUrl ?: item.viewUrl,
        confirmUrl = item.portalConfirmUrl ?: item.confirmUrl,
      )
    }
    remote.use { stream ->
      val fileName = stream.fileName ?: item.title
      val mimeType = guessMimeType(item.title, fileName, stream.mimeType)
      try {
        val contentUri = privateAssetStore.store(
          studentId = session.studentId,
          schoolYearId = schoolYear.id,
          assetId = cacheId,
          displayName = fileName,
          mimeType = mimeType,
          input = stream.byteStream(),
          validateBeforeCommit = { ensureSessionUnchanged(operation) },
          admitCommit = { effect -> commitOperation(operation) { effect() } },
        )
        ensureSessionUnchanged(operation)
        DocumentAsset(
          id = item.id,
          title = item.title,
          fileName = fileName,
          mimeType = mimeType,
          contentUri = contentUri,
          capabilityState = item.capabilityState,
        )
      } catch (error: Throwable) {
        sessionStore.accountGuard.withCurrentAccount(operation.lease, operation.requireReady) {
          privateAssetStore.delete(session.studentId, schoolYear.id, cacheId)
        }
        throw error
      }
    }
  }

  // Una sola istanza nel processo. Il motivo e il certificato non entrano nella mappa.
  internal val attempts = MutableStateFlow<Map<Triple<String, String, String>, AbsenceAttempt>>(emptyMap())

  suspend fun justifyAbsence(
    record: AbsenceRecord,
    reason: String? = null,
    request: AbsenceJustificationRequest = AbsenceJustificationRequest(record.id, reason),
  ): Result<List<AbsenceRecord>> = sessionResult { operation ->
    val year = schoolYearStore.observeSelectedSchoolYear().first()
    val student = operation.session.studentId
    val key = Triple(student, year.id, record.id)
    val sending = AbsenceAttempt(record.date, record.type.name, AbsenceCheck.SENDING)
    fun checkAttempt() {
      val state = attempts.value[key]?.state ?: return
      if (state == AbsenceCheck.STALE) throw JustificationPausedException(state.message)
      if (state != AbsenceCheck.NOT_FOUND) throw SubmissionUncertain(state.message)
    }
    suspend fun current(): List<AbsenceRecord> {
      val rows = absenceDao.observeByYear(student, year.id).first().map { it.toAbsenceRecord() }
      val row = rows.singleOrNull { it.id == record.id }
      ensureSessionUnchanged(operation)
      if (record.source != (student to year.id) || schoolYearStore.observeSelectedSchoolYear().first() != year ||
        row == null || row.date != record.date || row.type != record.type || request.absenceId != record.id || !row.justified &&
          (record.justified || !record.canJustify || !row.canJustify || row.justifyUrl != record.justifyUrl || row.detailUrl != record.detailUrl)
      ) throw JustificationPausedException("Le assenze sono cambiate. Riapri il foglio.")
      if (row.justified) throw AlreadyJustified(rows)
      return rows
    }
    checkAttempt()
    withSchoolPost(operation) {
      checkAttempt()
      attempts.value += key to sending
      var next: AbsenceCheck? = null
      var started = false
      var reading = false
      try {
        var local = current()
        portalClient.justifyAbsence(record.justifyUrl, record.detailUrl, request.reasonText ?: reason, request.attachment,
          SchoolForm(student, year.id, absenceId = record.id) {
            local = current()
            started = true
          })
        reading = true
        val rows = restClient.getAbsences(schoolYearStart(year).toString(), schoolYearEnd(year).toString(), requireResponse = true)
        val byId = rows.groupBy { it.id }
        // La verifica può aggiornare altre righe, ma non cancellare quelle che mancano.
        fun stale(old: AbsenceRecord) {
          val other = Triple(student, year.id, old.id)
          if (!old.justified && old.canJustify && attempts.value[other]?.state.let { it == null || it == AbsenceCheck.NOT_FOUND }) {
            attempts.value += other to AbsenceAttempt(old.date, old.type.name, AbsenceCheck.STALE)
          }
        }
        val updated = local.map { old ->
          val found = byId[old.id]?.singleOrNull()?.takeIf { it.type == old.type && it.date == old.date }
          val fresh = found?.takeIf { it.explicit }
          // Una scuola puo' non scrivere mai lo stato: se la riga e' uguale, il primo invio vale come nella 8.0.1.
          if (fresh == null && (found == null || found.justified || !found.canJustify ||
              found.justifyUrl != old.justifyUrl || found.detailUrl != old.detailUrl)) stale(old)
          if (old.justified && fresh?.justified == false) {
            attempts.value += Triple(student, year.id, old.id) to AbsenceAttempt(old.date, old.type.name, AbsenceCheck.UNKNOWN)
          }
          fresh ?: old
        }
        if (updated != local) try {
          saveAbsences(operation, year, updated)
        } catch (error: Exception) {
          local.forEachIndexed { index, old -> if (updated[index] != old) stale(old) }
          throw error
        }
        reconcileAttempts(student, year, rows, null)
        val checked = byId[record.id]?.singleOrNull()?.takeIf(sending::matches)
        if (checked?.justified != true) {
          next = if (checked == null) AbsenceCheck.UNKNOWN else AbsenceCheck.WAITING
          throw SubmissionUncertain(next.message, absences = rows)
        }
        rows
      } catch (done: AlreadyJustified) {
        done.rows
      } catch (error: Exception) {
        if (next == null && (reading || error is PortalSubmissionUnconfirmedException || started && error is CancellationException)) {
          next = AbsenceCheck.UNKNOWN
        }
        if (error is CancellationException) throw error
        if (next != null && error !is SubmissionUncertain) throw SubmissionUncertain(next.message, error)
        throw error
      } finally {
        attempts.value = if (next == null) attempts.value - key else attempts.value + (key to sending.copy(state = next))
      }
    }
  }

  private suspend fun publishWait(operation: SessionOperation, limit: ClassevivaRateLimitedException) =
    commitOperation(operation) {
      syncStatus.value = syncStatus.value.copy(
        state = SyncState.ERROR, tooManyRequests = true, message = "I dati aggiornati non sono ancora arrivati. ${limit.message}",
      )
    }

  private suspend fun refreshSelectedSections(
    selectedYear: SchoolYearRef,
    force: Boolean,
    refreshProfile: Boolean,
    sections: Set<String>? = null,
    mode: BackgroundSyncMode = BackgroundSyncMode.FULL,
    allowAutomaticFallback: Boolean = true,
  ): SyncStatus {
    if (!force && (syncMutex.isLocked || authenticationMutex.isLocked)) return syncStatus.value
    val operation = captureSessionOperation()
    return withExpectedAccount(operation.lease) { syncMutex.withLock {
      ensureSessionUnchanged(operation)
      val previousVisibleStatus = syncStatus.value
      try {
        val status = refreshSchoolYear(
          selectedYear = selectedYear,
          force = force,
          refreshProfile = refreshProfile,
          sections = sections,
          mode = mode,
        )
        if (!allowAutomaticFallback || status.tooManyRequests || !status.schoolYearNotStarted) return@withLock status
        val fallbackEvent = commitOperation(operation) { schoolYearStore.selectAutomaticFallback(selectedYear) }
          ?: return@withLock status
        val fallbackYear = fallbackEvent.selected

        // Classeviva will keep refusing this year until the school opens it, so remember the choice:
        // otherwise every screen would pay for the same rejected round trip on every refresh.
        val retried = refreshSchoolYear(
          selectedYear = fallbackYear,
          force = true,
          refreshProfile = refreshProfile,
          sections = sections,
          mode = mode,
        )
        val notice = "L'anno ${selectedYear.label} non è ancora aperto dalla scuola: " +
          "mostro ${fallbackYear.label}."
        retried.copy(message = retried.message ?: notice).also { status -> commitOperation(operation) { syncStatus.value = status } }
      } catch (error: Throwable) {
        // Cancellation is not a completed sync. Clear its spinner and throttle only while the
        // same account still owns them, so the next visible refresh can actually try again.
        withContext(NonCancellable) {
          sessionStore.accountGuard.withCurrentAccount(operation.lease, operation.requireReady) {
            if (mode == BackgroundSyncMode.FULL) {
              lastInteractiveRefreshAttempts.remove(interactiveRefreshKey(operation, selectedYear, sections ?: allSections()))
            }
            if (syncStatus.value.state == SyncState.SYNCING) syncStatus.value = previousVisibleStatus
          }
        }
        throw error
      }
    } }
  }

  private suspend fun refreshSchoolYear(
    selectedYear: SchoolYearRef,
    force: Boolean,
    refreshProfile: Boolean,
    sections: Set<String>? = null,
    mode: BackgroundSyncMode = BackgroundSyncMode.FULL,
  ): SyncStatus {
    val operation = runSyncCatching { captureSessionOperation() }.getOrElse {
        return SyncStatus(
            state = SyncState.ERROR,
            message = "Sessione assente (Coordinator).",
        )
    }
    return withExpectedAccount(operation.lease) {
      withRequestBrake { performSchoolYearRefresh(operation, selectedYear, force, refreshProfile, sections, mode) }
    }
  }

  private suspend fun performSchoolYearRefresh(
    operation: SessionOperation,
    selectedYear: SchoolYearRef,
    force: Boolean,
    refreshProfile: Boolean,
    sections: Set<String>?,
    mode: BackgroundSyncMode,
  ): SyncStatus {
    val session = operation.session
    val currentYear = schoolYearStore.currentSchoolYearRef()
    val yearStart = schoolYearStart(selectedYear)
    val yearEnd = schoolYearEnd(selectedYear)
    val isCurrentYear = selectedYear.id == currentYear.id
    // A *future* year still has to be asked for: the registro's refusal is precisely how the app
    // discovers the school has not opened it yet, and that refusal drives the automatic fallback.
    // Only a past year is knowably unanswerable, because the endpoint has no year to ask about.
    val isPastYear = selectedYear.startYear < currentYear.startYear
    val selectedSections = sections ?: allSections()
    val dateWindow = syncDateWindow(selectedYear, mode, LocalDate.now())
    val now = System.currentTimeMillis()

    var agendaForWindow: List<AgendaItem>? = null
    var agendaNotRecognized: ClassevivaUnrecognizedPayloadException? = null
    // La leggono Agenda e Compiti: una richiesta sola, anche quando la risposta non si capisce.
    suspend fun loadAgendaForWindow(): List<AgendaItem> {
      agendaForWindow?.let { return it }
      agendaNotRecognized?.let { throw it }
      return try {
        restClient.getAgenda(dateWindow.start.toString(), dateWindow.end.toString()).also { agendaForWindow = it }
      } catch (error: ClassevivaUnrecognizedPayloadException) {
        agendaNotRecognized = error
        throw error
      }
    }

    // «Aggiorna» lo chiede una persona e passa sempre. Il sottofondo e le schermate che si aprono aspettano.
    val askedByPerson = mode == BackgroundSyncMode.FULL && force
    val initialPause = activeRequestPause(operation)
    if (!askedByPerson && initialPause != null) {
      if (mode == BackgroundSyncMode.FULL) {
        if (syncStatus.value == SyncStatus()) {
          publishWait(operation, ClassevivaRateLimitedException(initialPause.payload.toLong() - requestPauseClock()))
        }
        return syncStatus.value.copy(tooManyRequests = true)
      }
      return SyncStatus(
        state = SyncState.ERROR,
        lastSuccessfulSyncEpochMillis = syncStatus.value.lastSuccessfulSyncEpochMillis,
        failedSections = selectedSections.toList(),
        tooManyRequests = true,
      )
    }

    if (mode == BackgroundSyncMode.FULL) {
      if (!force && shouldSkipInteractiveRefresh(operation, selectedYear, selectedSections, now)) {
        return syncStatus.value
      }
      recordInteractiveRefreshAttempt(operation, selectedYear, selectedSections, now)
    }
    recordSyncAttempts(operation, selectedYear, selectedSections, now)

    val previousStatus = syncStatus.value
    val publishForegroundStatus = mode == BackgroundSyncMode.FULL && force
    if (publishForegroundStatus) {
      commitOperation(operation) { syncStatus.value = SyncStatusFactory.syncing(previousStatus) }
    }

    val errors = SyncErrors()
    val unavailableForYear = mutableListOf<String>()

    if (refreshProfile && selectedSections.contains(ProfileSection)) {
      syncGlobal(operation, ProfileSection, errors) { restClient.getProfile() }
    }

    if (selectedSections.contains(GradesSection)) {
      if (!isPastYear) {
        syncGrades(selectedYear, errors, operation) {
          restClient.getGrades()
        }
      } else {
        // The REST endpoint takes no year: it always answers for the year the session was opened
        // in. Filtering that answer into a past year can therefore only ever yield an empty list,
        // and writing that emptiness into the database is what made switching year look like it
        // had silently lost the grades. Leave whatever is cached alone and say why.
        unavailableForYear += GradesSection
      }
    }
    if (selectedSections.contains(PeriodsSection)) {
      // Come per i voti, il registro risponde solo per l'anno della sessione.
      if (isPastYear) {
        unavailableForYear += PeriodsSection
      } else {
        syncYearScoped(operation, PeriodsSection, selectedYear, errors) { restClient.getPeriods() }
      }
    }
    if (selectedSections.contains(SubjectsSection)) {
      syncYearScoped(operation, SubjectsSection, selectedYear, errors) { restClient.getSubjects() }
    }
    if (selectedSections.contains(LessonsSection)) {
      syncYearScoped(operation, LessonsSection, selectedYear, errors) {
        val lessons = restClient.getLessons(dateWindow.start.toString(), dateWindow.end.toString())
        if (mode == BackgroundSyncMode.FAST) {
          mergeDatedWindow(
            existing = readYearScopedValue(operation, LessonsSection, selectedYear, emptyList<Lesson>()),
            incoming = lessons,
            start = dateWindow.start,
            end = dateWindow.end,
            dateSelector = { it.date },
            keySelector = ::lessonKey,
          )
        } else {
          lessons
        }
      }
    }
    if (selectedSections.contains(HomeworkSection)) {
      syncHomeworks(
        operation = operation,
        schoolYear = selectedYear,
        errors = errors,
        mode = mode,
        isPastYear = isPastYear,
        dateWindow = dateWindow,
        loadAgenda = { loadAgendaForWindow() },
      )
    }
    if (selectedSections.contains(AgendaSection)) {
      syncAgenda(selectedYear, errors, operation) {
        val agenda = loadAgendaForWindow()
        if (mode == BackgroundSyncMode.FAST) {
          mergeDatedWindow(
            existing = readYearScopedValue(operation, AgendaSection, selectedYear, emptyList<AgendaItem>()),
            incoming = agenda,
            start = dateWindow.start,
            end = dateWindow.end,
            dateSelector = { it.date },
            keySelector = { item -> item.id.takeIf(String::isNotBlank) ?: item.agendaCoreFingerprint() },
          )
        } else {
          agenda
        }
      }
    }
    if (selectedSections.contains(AbsencesSection)) {
      syncAbsences(selectedYear, errors, operation, dateWindow, mode == BackgroundSyncMode.FAST)
    }
    if (selectedSections.contains(CommunicationsSection)) {
      syncCommunications(selectedYear, errors, operation) {
        restClient.getCommunications().filter { comm ->
          filterByDate(comm.date, yearStart, yearEnd)
        }
      }
    }
    if (selectedSections.contains(NotesSection)) {
      syncYearScoped(operation, NotesSection, selectedYear, errors) {
        restClient.getNotes().filter { note -> filterByDate(note.date, yearStart, yearEnd) }
      }
    }
    if (selectedSections.contains(MaterialsSection)) {
      syncMaterials(selectedYear, errors, operation) {
        restClient.getMaterials().filter { mat -> filterByDate(mat.sharedAt, yearStart, yearEnd) }
      }
    }
    if (selectedSections.contains(DocumentsSection)) {
      syncDocuments(selectedYear, errors, operation) { restClient.getDocuments() }
    }
    if (selectedSections.contains(SchoolbooksSection)) {
      if (isCurrentYear) {
        syncYearScoped(operation, SchoolbooksSection, selectedYear, errors) { restClient.getSchoolbooks() }
      } else if (isPastYear) {
        // Come per i voti: l'endpoint non conosce l'anno e risponde sempre per quello in corso.
        // Scrivere una lista vuota nella riga dell'anno passato cancellava per sempre i libri
        // salvati quando quell'anno era il corrente, e non c'e' modo di riscaricarli.
        unavailableForYear += SchoolbooksSection
      } else {
        clearYearScoped(operation, SchoolbooksSection, selectedYear, emptyList<SchoolbookCourse>())
      }
    }

    if (mode != BackgroundSyncMode.FAST &&
      (selectedSections.contains(LessonsSection) || selectedSections.contains(AgendaSection))
    ) {
      runSyncCatching { persistTimetableTemplate(selectedYear, operation) }.onFailure { cause ->
        errors.record(LessonsSection, cause)
      }
    }

    val completedAt = System.currentTimeMillis()
    if (runSyncCatching { ensureSessionUnchanged(operation) }.isFailure) {
      val aborted = SyncStatus(
        state = SyncState.ERROR,
        message = "Sessione cambiata durante l'aggiornamento; risultati scartati.",
        failedSections = selectedSections.toList(),
      )
      // Chi guarda le schermate legge questo flusso, non il valore di ritorno: uscendo di qui
      // senza scriverci dentro, "Sincronizzazione in corso" restava appeso fino al giro dopo.
      // The old account no longer owns the visible status; its readers derive auth availability.
      return aborted
    }
    // Quelle lette davvero: una sezione che il registro non pubblica per quell'anno non e' riuscita e non e' un errore.
    val readSections = selectedSections.filter {
      it !in errors && it !in errors.unknown && it !in unavailableForYear &&
        (it != SchoolbooksSection || isCurrentYear) && (it != ProfileSection || refreshProfile)
    }
    val stoppedBy = requestsStoppedBy()
    if (stoppedBy != null) recordRequestPause(operation, stoppedBy)
    recordSyncResults(operation, selectedYear, selectedSections, readSections, errors, completedAt)
    // Una lettura manuale riuscita riapre il sottofondo. Gli invii aspettano tutta la pausa.
    if (stoppedBy == null && initialPause != null && readSections.isNotEmpty()) {
      // Un 429 della Bacheca arrivato durante questo giro resta valido.
      commitOperation(operation) {
        if (snapshotCacheDao.getByKey(initialPause.cacheKey) == initialPause) {
          snapshotCacheDao.upsert(initialPause.copy(payload = "invii:${initialPause.payload}"))
        }
      }
    }
    if (mode != BackgroundSyncMode.FAST) {
      // Mantieni i cinque minuti di attesa anche fra pagine diverse e dopo il riavvio.
      (readSections + errors.unknown).forEach { section ->
        commitOperation(operation) {
          snapshotCacheDao.upsert(SnapshotCacheEntity(
            cacheKey = fullRefreshFreshnessCacheKey(session.studentId, section, selectedYear),
            payload = if (section in errors.unknown) "unknown" else completedAt.toString(),
            updatedAtEpochMillis = completedAt,
          ))
        }
      }
    }
    val hasSuccessfulSection = readSections.isNotEmpty()
    val completed = SyncStatusFactory.completed(
      failures = errors.reasons,
      previous = previousStatus,
      completedAtEpochMillis = completedAt,
      unavailableSections = unavailableForYear,
      anySectionSucceeded = hasSuccessfulSection,
    ).copy(schoolYearNotStarted = errors.schoolYearNotStarted, tooManyRequests = stoppedBy != null)
    val next = if (publishForegroundStatus && errors.unknown.isNotEmpty()) {
      val note = "Dati non verificati per " + errors.unknown.joinToString { it.syncSectionLabel() } + "."
      completed.copy(message = listOfNotNull(completed.message, note).joinToString(" "))
    } else completed
    val visibleStatus = completed.visibleStatusFor(
      publishForegroundStatus = publishForegroundStatus,
      hasSuccessfulSection = hasSuccessfulSection,
      previous = previousStatus,
      completedAtEpochMillis = completedAt,
    )
    commitOperation(operation) { syncStatus.value = visibleStatus }
    if (hasSuccessfulSection) {
      ensureSessionUnchanged(operation)
      runSyncCatching { commitOperation(operation) { snapshotCacheDao.recordSuccessfulSync(session.studentId, completedAt) } }
    }
    return next
  }

  // Se il disco è pieno la pausa vale almeno per il processo.
  private val localPauses = java.util.concurrent.ConcurrentHashMap<String, SnapshotCacheEntity>()

  private suspend fun <T> withSchoolPost(operation: SessionOperation, post: suspend () -> T): T = syncMutex.withLock {
    activeRequestPause(operation, sending = true)?.let {
      val wait = ClassevivaRateLimitedException(it.payload.toLong() - requestPauseClock())
      throw JustificationPausedException(checkNotNull(wait.message))
    }
    watchLimit(operation, post)
  }

  private suspend fun <T> watchLimit(operation: SessionOperation, request: suspend () -> T): T =
    try {
      request()
    } catch (error: Exception) {
      val limit = generateSequence<Throwable>(error) { it.cause }.take(8).filterIsInstance<ClassevivaRateLimitedException>().firstOrNull()
      if (limit != null) {
        withContext(NonCancellable) { runSyncCatching { recordRequestPause(operation, limit) } }
        if (error !is SubmissionUncertain && error !is CancellationException) throw JustificationPausedException(checkNotNull(limit.message), limit)
      }
      throw error
    }

  private suspend fun activeRequestPause(operation: SessionOperation, sending: Boolean = false): SnapshotCacheEntity? =
    commitOperation(operation) {
      val key = studentScopedCacheKey(operation.session.studentId, RequestPauseKey)
      val row = localPauses[key] ?: snapshotCacheDao.getByKey(key) ?: return@commitOperation null
      val until = row.payload.removePrefix("invii:").toLongOrNull() ?: return@commitOperation null
      val now = requestPauseClock()
      if (until <= 0) return@commitOperation null
      if (now < row.updatedAtEpochMillis || until - now !in 1L..MaxRequestPauseMillis) {
        localPauses.remove(key)
        snapshotCacheDao.upsert(row.copy(payload = "0"))
        null
      } else if (sending) row.copy(payload = until.toString()) else row.takeUnless { it.payload.startsWith("invii:") }
    }

  private suspend fun recordRequestPause(operation: SessionOperation, stoppedBy: ClassevivaRateLimitedException) {
    val key = studentScopedCacheKey(operation.session.studentId, RequestPauseKey)
    commitOperation(operation) {
      val now = requestPauseClock()
      val until = now + (stoppedBy.retryAfterMillis ?: DefaultRequestPauseMillis).coerceIn(MinRequestPauseMillis, MaxRequestPauseMillis)
      val old = (localPauses[key] ?: snapshotCacheDao.getByKey(key))?.payload?.removePrefix("invii:")?.toLongOrNull()
      val deadline = old?.takeIf { it > until && it - now <= MaxRequestPauseMillis } ?: until
      val row = SnapshotCacheEntity(key, deadline.toString(), now)
      localPauses[key] = row
      snapshotCacheDao.upsert(row)
      localPauses.remove(key)
    }
  }

  private suspend fun shouldSkipInteractiveRefresh(
    operation: SessionOperation,
    schoolYear: SchoolYearRef,
    sections: Set<String>,
    now: Long,
  ): Boolean {
    ensureSessionUnchanged(operation)
    val key = interactiveRefreshKey(operation, schoolYear, sections)
    val lastAttempt = lastInteractiveRefreshAttempts[key]
    if (lastAttempt != null && now - lastAttempt in 0 until InteractiveRefreshCooldownMillis) {
      return true
    }
    return sections.all { section -> isSectionCacheFresh(operation, section, schoolYear, now) }
  }

  private suspend fun recordInteractiveRefreshAttempt(
    operation: SessionOperation,
    schoolYear: SchoolYearRef,
    sections: Set<String>,
    now: Long,
  ) {
    commitOperation(operation) {
      lastInteractiveRefreshAttempts[interactiveRefreshKey(operation, schoolYear, sections)] = now
    }
  }

  private suspend fun isSectionCacheFresh(
    operation: SessionOperation,
    section: String,
    schoolYear: SchoolYearRef,
    now: Long,
  ): Boolean {
    ensureSessionUnchanged(operation)
    val cacheKey = if (section == ProfileSection) {
      studentScopedCacheKey(operation.session.studentId, ProfileSection)
    } else {
      yearScopedCacheKey(operation.session.studentId, section, schoolYear)
    }
    val saved = snapshotCacheDao.getByKey(cacheKey)
    val metadata = syncMetadataDao.get(operation.session.studentId, schoolYear.id, section)
    // Anche dopo il riavvio conta l'ultimo tentativo parziale, prima dei vecchi segni di aggiornamento.
    if (section == GradesSection && metadata?.lastError == IncompleteGrades) {
      ensureSessionUnchanged(operation)
      return now - metadata.lastAttemptAtEpochMillis in 0 until InteractiveRefreshCooldownMillis
    }
    val fullRefresh = snapshotCacheDao.getByKey(fullRefreshFreshnessCacheKey(operation.session.studentId, section, schoolYear))
    ensureSessionUnchanged(operation)
    if (fullRefresh?.payload == "unknown") {
      // Un guasto venuto dopo la risposta non capita vale di piu': si richiede.
      val failedSince = metadata?.lastError != null && (metadata.lastAttemptAtEpochMillis ?: 0L) >= fullRefresh.updatedAtEpochMillis
      return !failedSince && now - fullRefresh.updatedAtEpochMillis in 0..InteractiveRefreshCooldownMillis
    }
    if (saved == null || metadata?.lastError != null) return false
    // FAST only validates today-14..today+60 for dated sections. Neither its successful metadata
    // nor a changed payload can certify the annual cache. Legacy caches revalidate once too.
    val updatedAt = fullRefresh?.payload?.toLongOrNull() ?: return false
    return now - updatedAt in 0..InteractiveRefreshCacheMaxAgeMillis
  }

  private fun interactiveRefreshKey(
    operation: SessionOperation,
    schoolYear: SchoolYearRef,
    sections: Set<String>,
  ): String = "${operation.session.studentId}:${schoolYear.id}:${sections.sorted().joinToString("|")}"

  private fun SyncStatus.visibleStatusFor(
    publishForegroundStatus: Boolean,
    hasSuccessfulSection: Boolean,
    previous: SyncStatus,
    completedAtEpochMillis: Long,
  ): SyncStatus {
    if (publishForegroundStatus) return this
    if (state == SyncState.IDLE) return copy(message = null, failedSections = emptyList())

    if (state == SyncState.PARTIAL && hasSuccessfulSection) {
      return SyncStatus(
        state = SyncState.IDLE,
        lastSuccessfulSyncEpochMillis = completedAtEpochMillis,
      )
    }

    return if (previous.lastSuccessfulSyncEpochMillis != null) {
      SyncStatus(
        state = SyncState.IDLE,
        lastSuccessfulSyncEpochMillis = previous.lastSuccessfulSyncEpochMillis,
      )
    } else {
      // Un fallimento gia' detto tiene le sue parole: cambiarle lo annuncerebbe una seconda volta.
      copy(message = previous.message?.takeIf { previous.state == SyncState.PARTIAL } ?: "Aggiornamento in background non riuscito.")
    }
  }

  private data class SyncDateWindow(
    val start: LocalDate,
    val end: LocalDate,
  )

  private fun syncDateWindow(
    schoolYear: SchoolYearRef,
    mode: BackgroundSyncMode,
    today: LocalDate,
  ): SyncDateWindow {
    val yearStart = schoolYearStart(schoolYear)
    val yearEnd = schoolYearEnd(schoolYear)
    if (mode != BackgroundSyncMode.FAST) return SyncDateWindow(yearStart, yearEnd)

    val start = maxOf(yearStart, today.minusDays(14))
    val end = minOf(yearEnd, today.plusDays(60))
    return if (start.isAfter(end)) SyncDateWindow(yearStart, yearEnd) else SyncDateWindow(start, end)
  }

  private fun <T> mergeDatedWindow(
    existing: List<T>,
    incoming: List<T>,
    start: LocalDate,
    end: LocalDate,
    dateSelector: (T) -> String?,
    keySelector: (T) -> String,
  ): List<T> {
    val incomingKeys = incoming.map(keySelector).toSet()
    val retained = existing.filter { item ->
      val key = keySelector(item)
      key !in incomingKeys && !dateInWindow(dateSelector(item), start, end)
    }
    return (retained + incoming).distinctBy(keySelector)
  }

  private fun dateInWindow(value: String?, start: LocalDate, end: LocalDate): Boolean {
    val date = value?.let { runSyncCatching { LocalDate.parse(it) }.getOrNull() } ?: return false
    return !date.isBefore(start) && !date.isAfter(end)
  }

  private fun lessonKey(lesson: Lesson): String {
    return lesson.id.takeIf(String::isNotBlank)
      ?: listOf(lesson.date, lesson.time, lesson.subject, lesson.teacher.orEmpty()).joinToString("|")
  }

  private suspend fun syncGrades(
    schoolYear: SchoolYearRef,
    errors: SyncErrors,
    operation: SessionOperation,
    fetch: suspend () -> List<Grade>,
  ) {
    runSyncCatching {
      val session = operation.session
      val received = recognizedOrUnused(
        // Un aggiornamento da una versione molto vecchia svuota la cache e lascia i voti nella tabella.
        hasSavedRows = {
          hasSavedRows(operation, GradesSection, schoolYear) ||
            gradeDao.getByYearOnce(session.studentId, schoolYear.id).isNotEmpty()
        },
        fetch = fetch,
      ) ?: return@runSyncCatching errors.skip(GradesSection)
      val year = schoolYearStart(schoolYear)..schoolYearEnd(schoolYear)
      val undated = mutableSetOf<String>()
      val grades = received.filter { grade ->
        val date = runSyncCatching { LocalDate.parse(grade.date) }.getOrNull()
        if (date == null) undated += grade.id
        else if (grade.subject.isBlank() || grade.valueLabel.isBlank() || grade.numericValue?.isFinite() == false) {
          throw ClassevivaNetworkException(IncompleteGrades)
        }
        date != null && date in year
      }
      if (received.isNotEmpty() && grades.isEmpty()) throw ClassevivaNetworkException(IncompleteGrades)
      val existingGrades = gradeDao.getByYearOnce(session.studentId, schoolYear.id)
      val existingById = existingGrades.associateBy { it.id }
      // Un id già presente nella risposta spetta a quel voto, anche se la data cambia o manca.
      val reservedIds = grades.mapTo(undated.toMutableSet()) { it.id }
      val candidates = existingGrades.filterNot { it.id in reservedIds }
      val existingByIdentity = uniqueByIdentityKeys(candidates) { it.gradeIdentityKeys() }
      val incomingIdentityCounts = identityKeyCounts(grades) { it.gradeIdentityKeys() }
      val existingByCoreFingerprint = uniqueByCoreFingerprint(candidates) { it.gradeCoreFingerprint() }
      val incomingCoreFingerprintCounts = coreFingerprintCounts(grades) { it.gradeCoreFingerprint() }
      val now = System.currentTimeMillis()
      val resolvedGrades = grades.map { grade ->
        val existing = resolveStableMatch(
          incomingId = grade.id,
          incomingKeys = grade.gradeIdentityKeys(),
          incomingIdentityCounts = incomingIdentityCounts,
          existingById = existingById,
          existingByIdentity = existingByIdentity,
        )
          ?: resolveCoreFingerprintMatch(
            incomingFingerprint = grade.gradeCoreFingerprint(),
            incomingFingerprintCounts = incomingCoreFingerprintCounts,
            existingByFingerprint = existingByCoreFingerprint,
          )
        ResolvedGrade(
          grade = grade,
          existing = existing,
          localId = existing?.id ?: grade.fallbackLocalId(incomingIdentityCounts),
        )
      }
      if (resolvedGrades.distinctBy { it.localId }.size != resolvedGrades.size) {
        throw ClassevivaNetworkException(IncompleteGrades)
      }
      val historyEntries = if (undated.isNotEmpty()) emptyList() else resolvedGrades.mapNotNull { resolved ->
        val existing = resolved.existing ?: return@mapNotNull null
        if (!existing.hasMeaningfulChangeComparedTo(resolved.grade, includeOneSidedText = existing.firstSeenAtMs != null)) {
          null
        } else {
          val version = existing.toGradeVersion(now)
          val payload = json.encodeToString(version)
          ChangeHistoryEntity(
            id = historyEntryId(HistoryKindGrade, session.studentId, schoolYear.id, resolved.localId, now, payload),
            studentId = session.studentId,
            schoolYearId = schoolYear.id,
            itemKind = HistoryKindGrade,
            itemId = resolved.localId,
            recordedAtEpochMillis = now,
            payload = payload,
          )
        }
      }
      val entities = resolvedGrades.map { resolved ->
        val grade = resolved.grade
        GradeEntity(
          id = resolved.localId,
          studentId = session.studentId,
          schoolYearId = schoolYear.id,
          subject = grade.subject,
          valueLabel = grade.valueLabel,
          numericValue = grade.numericValue,
          description = grade.description,
          date = grade.date,
          type = grade.type,
          weight = grade.weight,
          notes = grade.notes,
          period = grade.period,
          periodCode = grade.periodCode,
          teacher = grade.teacher,
          color = grade.color,
          firstSeenAtMs = resolved.existing?.firstSeenAtMs ?: now,
        )
      }
      if (undated.isNotEmpty()) {
        // La risposta parziale può solo aggiungere. La copia per gli avvisi aspetta una lettura completa.
        errors.record(GradesSection, ClassevivaNetworkException(IncompleteGrades))
        val additions = entities.filterNot { it.id in existingById }
        if (additions.isNotEmpty()) commitOperation(operation) { gradeDao.insertMissing(additions) }
        return@runSyncCatching
      }
      val payload = json.encodeToString(resolvedGrades.map { it.grade.copy(id = it.localId) })
      // Un ripristino non può inserirsi fra la tabella e la copia per gli avvisi.
      commitOperation(operation) {
        snapshotTransactions.inTransaction {
          if (historyEntries.isNotEmpty()) changeHistoryDao.upsertAll(historyEntries)
          gradeDao.replaceByYear(session.studentId, schoolYear.id, entities)
          writeSnapshotIfChanged(yearScopedCacheKey(session.studentId, GradesSection, schoolYear), payload)
        }
      }
    }.onFailure { cause ->
      errors.record(GradesSection, cause)
    }
  }

  /**
   * I compiti, da due fonti che non devono potersi rompere a vicenda.
   *
   * La sezione Compiti del registro e i compiti riconosciuti in agenda si leggono separatamente:
   * prima bastava che la vecchia chiamata ai compiti fallisse per buttare via anche quelli
   * dell'agenda. Ogni fonte che non risponde lascia il posto a quello che si era letto l'ultima
   * volta, e l'unione ([mergeHomeworkSources]) si fa comunque.
   */
  private suspend fun syncHomeworks(
    operation: SessionOperation,
    schoolYear: SchoolYearRef,
    errors: SyncErrors,
    mode: BackgroundSyncMode,
    isPastYear: Boolean,
    dateWindow: SyncDateWindow,
    loadAgenda: suspend () -> List<AgendaItem>,
  ) {
    runSyncCatching {
      val previousMerged = readYearScopedValue(operation, HomeworkSection, schoolYear, emptyList<Homework>())
      // Null, e non vuota, quando la sezione non si e' mai letta: e' la differenza fra "nessun
      // compito" e "non lo sappiamo ancora", che decide se registrare lo storico.
      val previousDedicated = readYearScopedValue<List<Homework>?>(
        operation,
        HomeworkDedicatedSection,
        schoolYear,
        null,
      )
      val throttleKey = "${operation.session.studentId}::${schoolYear.id}"
      val now = System.currentTimeMillis()
      val recentlyFetched = lastDedicatedHomeworkFetch[throttleKey]
        ?.let { now - it < DedicatedHomeworkFastIntervalMillis } == true

      // Una scuola che i Compiti non li usa: la sezione risponde qualcosa che non si capisce e non ha mai avuto niente.
      fun neverUsed(cause: Throwable) = cause is ClassevivaUnrecognizedPayloadException && previousDedicated.isNullOrEmpty()

      val tryRest = throttleKey in tryHomeworkRestNext
      var dedicatedFetchFailed = false
      var dedicatedRefreshed = false
      val dedicated: List<Homework> = when {
        // La sezione risponde solo per l'anno della sessione, come i voti: un anno passato si legge
        // da quello che c'e'.
        isPastYear -> previousDedicated.orEmpty()
        // In sottofondo non a ogni giro: la strada del portale puo' voler dire un accesso nuovo.
        mode == BackgroundSyncMode.FAST && recentlyFetched -> previousDedicated.orEmpty()
        else -> fetchDedicatedHomeworks(operation, throttleKey, previousDedicated.isNullOrEmpty(), tryRest).fold(
          onSuccess = { fetched ->
            val inYear = filterHomeworksForYear(fetched, schoolYear)
            // La pausa riguarda la richiesta riuscita anche se l'Agenda o Room si interrompono.
            commitOperation(operation) { lastDedicatedHomeworkFetch[throttleKey] = now }
            dedicatedRefreshed = true
            inYear
          },
          onFailure = { cause ->
            if (neverUsed(cause) || (tryRest && previousDedicated.isNullOrEmpty() && requestsStoppedBy() == null)) {
              // Niente da salvare, e nemmeno da richiedere a ogni giro.
              commitOperation(operation) { lastDedicatedHomeworkFetch[throttleKey] = now }
              // Una risposta mai capita non si dice; un guasto vero si', o la sezione risulterebbe letta.
              if (!neverUsed(cause) && previousDedicated != null) errors.record(HomeworkSection, cause)
              return@fold emptyList()
            }
            dedicatedFetchFailed = true
            // Un guasto si dice solo a chi la sezione l'ha gia' vista funzionare: una scuola che i
            // Compiti non li usa avrebbe altrimenti un avviso di sincronizzazione parziale fisso.
            if (previousDedicated != null) {
              errors.record(HomeworkSection, cause)
            }
            previousDedicated.orEmpty()
          },
        )
      }

      // La vecchia chiamata v1 resta come ripiego, e solo quando la sezione non ha risposto.
      val legacyResult = if (dedicatedFetchFailed) {
        runSyncCatching { filterHomeworksForYear(restClient.getHomeworks(), schoolYear) }
      } else {
        null
      }
      val legacy = legacyResult?.getOrDefault(emptyList()).orEmpty()

      val agendaResult = runSyncCatching {
        loadAgenda().filter { it.category == AgendaCategory.HOMEWORK }.map(::agendaItemToHomework)
      }
      agendaResult.exceptionOrNull()?.let { cause ->
        val unused = cause is ClassevivaUnrecognizedPayloadException &&
          previousMerged.none { it.source == HomeworkSource.AGENDA || it.linkedAgendaIds.isNotEmpty() } &&
          !hasSavedRows(operation, AgendaSection, schoolYear)
        if (!unused) errors.record(HomeworkSection, cause)
      }
      if (!dedicatedRefreshed && agendaResult.isFailure && legacyResult?.isSuccess != true) {
        // None of the sources answered. Preserve the complete last snapshot, including links
        // between its sources, and never turn an unknown first load into a saved empty list.
        // Un guasto vero e' gia' scritto: non e' anche una risposta che non si capisce.
        if (HomeworkSection !in errors) errors.skip(HomeworkSection)
        return@runSyncCatching
      }
      val previousAgendaSide = previousMerged.filter { it.source == HomeworkSource.AGENDA }
      val agendaSide = agendaResult.fold(
        onSuccess = { agendaHomeworks ->
          val incoming = mergeHomeworks(agendaHomeworks + legacy)
          if (mode == BackgroundSyncMode.FAST) {
            mergeDatedWindow(
              existing = previousAgendaSide,
              incoming = incoming,
              start = dateWindow.start,
              end = dateWindow.end,
              dateSelector = { it.dueDate },
              keySelector = { homework -> homeworkKey(homework.dueDate, homework.subject, homework.description) },
            )
          } else {
            incoming
          }
        },
        onFailure = { mergeHomeworks(previousAgendaSide + legacy) },
      )

      val merged = mergeHomeworkSources(dedicated, agendaSide).let { homeworks ->
        if (agendaResult.isSuccess) return@let homeworks
        // Senza agenda questa volta, i gemelli trovati l'ultima volta restano legati: altrimenti la
        // riga d'agenda tornerebbe a comparire accanto al compito finche' l'agenda non risponde.
        val previousLinks = previousMerged.associate { it.id to it.linkedAgendaIds }
        homeworks.map { homework ->
          val links = previousLinks[homework.id].orEmpty()
          if (links.isEmpty()) homework else homework.copy(linkedAgendaIds = (homework.linkedAgendaIds + links).distinct())
        }
      }
      val student = operation.session.studentId
      val history = if (dedicatedRefreshed && previousDedicated != null) {
        dedicatedHomeworkHistory(student, schoolYear, previousDedicated, dedicated, now)
      } else emptyList()
      val dedicatedPayload = if (dedicatedRefreshed) json.encodeToString(dedicated) else null
      val previousById = previousMerged.groupBy { it.id }
      val changedSubjects = merged.groupBy { it.id }.mapNotNull { (id, rows) ->
        val before = previousById[id]?.singleOrNull()?.subject ?: return@mapNotNull null
        val after = rows.singleOrNull()?.subject ?: return@mapNotNull null
        val old = knownSubject(before) ?: return@mapNotNull null
        val current = knownSubject(after) ?: return@mapNotNull null
        id.takeIf { it.isNotBlank() && old != current }
      }
      val mergedPayload = json.encodeToString(merged)
      commitOperation(operation) {
        snapshotTransactions.inTransaction {
          if (history.isNotEmpty()) changeHistoryDao.upsertAll(history)
          for (id in changedSubjects) agendaDao.deleteCategoryOverride(student, schoolYear.id, "homework-$id")
          if (dedicatedPayload != null) {
            writeSnapshotIfChanged(yearScopedCacheKey(student, HomeworkDedicatedSection, schoolYear), dedicatedPayload)
          }
          writeSnapshotIfChanged(yearScopedCacheKey(student, HomeworkSection, schoolYear), mergedPayload)
        }
      }
    }.onFailure { cause ->
      errors.record(HomeworkSection, cause)
    }
  }

  /**
   * La sezione Compiti: col token REST su `v1`, poi con la sessione del portale, poi `w1` col token.
   *
   * Dal 21 nov 2026 (prova su un account CIE) `v1/students/{id}/homeworks` risponde col token con
   * la stessa forma della sezione `w1`, come la legge l'app ufficiale: non dipende dalla sessione
   * del portale, che con la CIE scade senza una password per rientrare. Il portale resta il primo
   * ripiego (30 set 2026: `w1` col token 401, coi cookie 200); `w1` col token chiude la fila.
   */
  private suspend fun fetchDedicatedHomeworks(
    operation: SessionOperation,
    key: String,
    noRows: Boolean,
    tryRest: Boolean,
  ): Result<List<Homework>> {
    // Vale una volta sola, qualunque cosa risponda: una lista vuota da `w1` non deve escludere il portale per sempre.
    if (tryRest) commitOperation(operation) { tryHomeworkRestNext.remove(key) }
    val viaToken = runSyncCatching { restClient.getHomeworksSection() }
    if (viaToken.isSuccess || requestsStoppedBy() != null) return viaToken
    // Se il portale non ha dato una prima risposta leggibile, al giro successivo sostituiscilo
    // con il token w1. Nessuna chiamata in più e nessun nuovo lavoro programmato.
    if (tryRest && noRows) return runSyncCatching { restClient.getHomeworksIndex() }
    val viaPortal = runSyncCatching { portalClient.getHomeworksIndex(restClient.currentStudentId()) }
    if (viaPortal.isSuccess || requestsStoppedBy() != null) return viaPortal
    if (noRows && viaPortal.exceptionOrNull() is ClassevivaUnrecognizedPayloadException) {
      commitOperation(operation) { tryHomeworkRestNext.add(key) }
      return viaPortal
    }
    val viaRest = runSyncCatching { restClient.getHomeworksIndex() }
    if (viaRest.isSuccess || (noRows && viaRest.exceptionOrNull() is ClassevivaUnrecognizedPayloadException)) return viaRest
    return Result.failure(
      viaPortal.exceptionOrNull()
        ?: viaToken.exceptionOrNull()
        ?: viaRest.exceptionOrNull()
        ?: ClassevivaNetworkException("La sezione Compiti non è raggiungibile."),
    )
  }

  private fun dedicatedHomeworkHistory(
    studentId: String,
    schoolYear: SchoolYearRef,
    previous: List<Homework>,
    incoming: List<Homework>,
    recordedAtEpochMillis: Long,
  ): List<ChangeHistoryEntity> {
    return dedicatedHomeworkRevisions(previous, incoming, recordedAtEpochMillis).map { (itemId, version) ->
      val payload = json.encodeToString(version)
      ChangeHistoryEntity(
        id = historyEntryId(HistoryKindHomework, studentId, schoolYear.id, itemId, recordedAtEpochMillis, payload),
        studentId = studentId,
        schoolYearId = schoolYear.id,
        itemKind = HistoryKindHomework,
        itemId = itemId,
        recordedAtEpochMillis = recordedAtEpochMillis,
        payload = payload,
      )
    }
  }

  private suspend fun syncAgenda(
    schoolYear: SchoolYearRef,
    errors: SyncErrors,
    operation: SessionOperation,
    fetch: suspend () -> List<AgendaItem>,
  ) {
    runSyncCatching {
      val session = operation.session
      val agenda = recognizedOrUnused(
        hasSavedRows = {
          hasSavedRows(operation, AgendaSection, schoolYear) ||
            agendaDao.getByYearOnce(session.studentId, schoolYear.id).isNotEmpty()
        },
        fetch = fetch,
      ) ?: return@runSyncCatching errors.skip(AgendaSection)
      val existingAgenda = agendaDao.getByYearOnce(session.studentId, schoolYear.id)
      val existingById = existingAgenda.associateBy { it.id }
      val existingByIdentity = uniqueByIdentityKeys(existingAgenda) { it.agendaIdentityKeys() }
      val incomingIdentityCounts = identityKeyCounts(agenda) { it.agendaIdentityKeys() }
      val incomingIds = agenda.mapTo(mutableSetOf(), AgendaItem::id)
      val now = System.currentTimeMillis()
      val matches = agenda.map { item ->
        val existing = resolveStableMatch(
          incomingId = item.id,
          incomingKeys = item.agendaIdentityKeys(),
          incomingIdentityCounts = incomingIdentityCounts,
          existingById = existingById,
          existingByIdentity = existingByIdentity,
        )?.takeUnless { it.id != item.id && it.id in incomingIds }
        ResolvedAgendaItem(
          item = item,
          existing = existing,
          localId = existing?.id ?: item.fallbackLocalId(),
        )
      }
      // Due ripieghi diversi (materia e ora) possono indicare la stessa vecchia riga.
      val contested = matches.groupBy { it.localId }.filterValues { it.size > 1 }
      val resolvedAgenda = matches.map { row ->
        val others = contested[row.localId] ?: return@map row
        val old = row.existing ?: return@map row
        if (row.item.id == old.id) return@map row
        val subject = knownSubject(old.subject)
        val same = others.singleOrNull { subject != null && knownSubject(it.item.subject) == subject }
        if (row === same) row else row.copy(existing = null, localId = row.item.fallbackLocalId())
      }
      val historyEntries = resolvedAgenda.mapNotNull { resolved ->
        val existing = resolved.existing ?: return@mapNotNull null
        if (!existing.hasMeaningfulChangeComparedTo(resolved.item, includeOneSidedText = existing.firstSeenAtMs != null)) {
          null
        } else {
          val version = existing.toAgendaItemVersion(now)
          val payload = json.encodeToString(version)
          ChangeHistoryEntity(
            id = historyEntryId(HistoryKindAgenda, session.studentId, schoolYear.id, resolved.localId, now, payload),
            studentId = session.studentId,
            schoolYearId = schoolYear.id,
            itemKind = HistoryKindAgenda,
            itemId = resolved.localId,
            recordedAtEpochMillis = now,
            payload = payload,
          )
        }
      }
      val entities = resolvedAgenda.map { resolved ->
        val item = resolved.item
        val existing = resolved.existing
        AgendaItemEntity(
          id = resolved.localId,
          studentId = session.studentId,
          schoolYearId = schoolYear.id,
          title = item.title,
          subtitle = item.subtitle,
          date = item.date,
          time = item.time,
          detail = item.detail,
          subject = item.subject,
          teacher = item.teacher,
          category = item.category.name,
          sharePayload = item.sharePayload,
          createdAt = item.createdAt ?: existing?.createdAt,
          firstSeenAtMs = existing?.firstSeenAtMs ?: now,
        )
      }
      val payload = json.encodeToString(resolvedAgenda.map { (item, existing, localId) ->
        item.copy(
          id = localId,
          createdAt = item.createdAt ?: existing?.createdAt ?: existing?.firstSeenAtMs?.let(::epochMillisToCreatedAt),
        )
      })
      commitOperation(operation) {
        snapshotTransactions.inTransaction {
          if (historyEntries.isNotEmpty()) changeHistoryDao.upsertAll(historyEntries)
          for ((item, existing, localId) in resolvedAgenda) {
            val previous = knownSubject(existing?.subject) ?: continue
            val current = knownSubject(item.subject) ?: continue
            if (previous != current) agendaDao.deleteCategoryOverride(session.studentId, schoolYear.id, localId)
          }
          agendaDao.replaceByYear(session.studentId, schoolYear.id, entities)
          writeSnapshotIfChanged(yearScopedCacheKey(session.studentId, AgendaSection, schoolYear), payload)
        }
      }
    }.onFailure { cause ->
      errors.record(AgendaSection, cause)
    }
  }

  private suspend fun syncAbsences(
    year: SchoolYearRef, errors: SyncErrors, operation: SessionOperation, window: SyncDateWindow, fast: Boolean,
  ) {
    runSyncCatching {
      val student = operation.session.studentId
      val checking = attempts.value.filter { (key, attempt) ->
        key.first == student && key.second == year.id && dateInWindow(attempt.date, window.start, window.end)
      }
      val rows = recognizedOrUnused({ hasSavedRows(operation, AbsencesSection, year) }) {
        restClient.getAbsences(window.start.toString(), window.end.toString(), requireResponse = checking.isNotEmpty())
      } ?: return@runSyncCatching errors.skip(AbsencesSection)
      // STALE e' di voci mai mandate: basta una lettura nuova.
      val uncertain = checking.filterValues { it.state != AbsenceCheck.NOT_FOUND && it.state != AbsenceCheck.STALE }
      val unsafe = uncertain.filter { (key, attempt) ->
        val same = rows.filter { it.id == key.third }
        if (same.isEmpty()) rows.any { !it.explicit }
        else same.singleOrNull()?.let(attempt::matches) != true
      }.keys.mapTo(mutableSetOf()) { it.third }
      val safe = if (unsafe.isEmpty()) rows else rows.filterNot { it.id in unsafe } +
        absenceDao.observeByYear(student, year.id).first().filter { it.id in unsafe }.map { it.toAbsenceRecord() }
      val all = if (!fast) safe else mergeDatedWindow(
        readYearScopedValue(operation, AbsencesSection, year, emptyList<AbsenceRecord>()), safe,
        window.start, window.end, { it.date }, { it.id },
      )
      saveAbsences(operation, year, all)
      reconcileAttempts(student, year, rows, window, unsafe)
    }.onFailure { errors.record(AbsencesSection, it) }
  }

  private fun reconcileAttempts(student: String, year: SchoolYearRef, rows: List<AbsenceRecord>, window: SyncDateWindow?, unsafe: Set<String> = emptySet()) {
    val byId = rows.groupBy { it.id }
    attempts.value = attempts.value.mapNotNull { (key, attempt) ->
      val same = byId[key.third]
      val row = same?.singleOrNull()?.takeIf(attempt::matches)
      when {
        key.first != student || key.second != year.id || key.third in unsafe || attempt.state == AbsenceCheck.SENDING -> key to attempt
        row?.justified == true -> null
        window == null || !dateInWindow(attempt.date, window.start, window.end) -> key to attempt
        row != null && attempt.state != AbsenceCheck.STALE -> key to attempt.copy(state = AbsenceCheck.NOT_FOUND)
        else -> null
      }
    }.toMap()
  }

  private suspend fun saveAbsences(operation: SessionOperation, year: SchoolYearRef, rows: List<AbsenceRecord>) {
    val student = operation.session.studentId
    val entities = rows.map {
      AbsenceEntity(it.id, student, year.id, it.date, it.type.name, it.hours, it.justified, it.canJustify,
        it.justificationDate, it.justificationReason, it.justifyUrl, it.detailUrl)
    }
    commitOperation(operation) { absenceDao.replaceByYear(student, year.id, entities) }
    storeYearScopedValue(operation, AbsencesSection, year, rows)
  }

  private fun Communication.toEntity(studentId: String, schoolYearId: String) = CommunicationEntity(
    id = id,
    studentId = studentId,
    schoolYearId = schoolYearId,
    pubId = pubId,
    evtCode = evtCode,
    title = title,
    contentPreview = contentPreview,
    sender = sender,
    date = date,
    read = read,
    attachments = json.encodeToString(attachments),
    category = category,
    needsAck = needsAck,
    needsReply = needsReply,
    needsJoin = needsJoin,
    needsFile = needsFile,
    actions = json.encodeToString(actions),
    noticeboardAttachments = json.encodeToString(noticeboardAttachments),
    capabilityState = json.encodeToString(capabilityState),
    joinReply = joinReply?.name,
    signReply = signReply?.name,
  )

  private fun CommunicationDetail.withSavedReplies(saved: CommunicationEntity) = copy(
    sourceStudentId = saved.studentId,
    sourceSchoolYearId = saved.schoolYearId,
    communication = communication.copy(
      read = saved.read,
      joinReply = saved.joinReply.toNoticeboardReply(),
      signReply = saved.signReply.toNoticeboardReply(),
    ),
  )

  private suspend fun syncCommunications(
    schoolYear: SchoolYearRef,
    errors: SyncErrors,
    operation: SessionOperation,
    fetch: suspend () -> List<Communication>,
  ) {
    runSyncCatching {
      val studentId = operation.session.studentId
      val communications = recognizedOrUnused({ hasSavedRows(operation, CommunicationsSection, schoolYear) }, fetch)
        ?: return@runSyncCatching errors.skip(CommunicationsSection)
      val entities = communications.map { it.toEntity(studentId, schoolYear.id) }
      commitOperation(operation) {
        val saved = communicationDao.replaceByYearKeepingReplies(studentId, schoolYear.id, entities)
        writeSnapshotIfChanged(
          yearScopedCacheKey(studentId, CommunicationsSection, schoolYear),
          json.encodeToString(saved.map { it.toCommunication(json) }),
        )
      }
    }.onFailure { cause ->
      errors.record(CommunicationsSection, cause)
    }
  }

  private suspend fun syncMaterials(
    schoolYear: SchoolYearRef,
    errors: SyncErrors,
    operation: SessionOperation,
    fetch: suspend () -> List<MaterialItem>,
  ) {
    runSyncCatching {
      val session = operation.session
      val materials = recognizedOrUnused({ hasSavedRows(operation, MaterialsSection, schoolYear) }, fetch)
        ?: return@runSyncCatching errors.skip(MaterialsSection)
      val entities = materials.map { mat ->
        MaterialEntity(
          id = mat.id,
          studentId = session.studentId,
          schoolYearId = schoolYear.id,
          teacherId = mat.teacherId,
          teacherName = mat.teacherName,
          folderId = mat.folderId,
          folderName = mat.folderName,
          title = mat.title,
          objectId = mat.objectId,
          objectType = mat.objectType,
          sharedAt = mat.sharedAt,
          capabilityState = json.encodeToString(mat.capabilityState),
          attachments = json.encodeToString(mat.attachments),
        )
      }
      ensureSessionUnchanged(operation)
      commitOperation(operation) { materialDao.replaceByYear(session.studentId, schoolYear.id, entities) }
      storeYearScopedValue(operation, MaterialsSection, schoolYear, materials)
    }.onFailure { cause ->
      errors.record(MaterialsSection, cause)
    }
  }

  private suspend fun syncDocuments(
    schoolYear: SchoolYearRef,
    errors: SyncErrors,
    operation: SessionOperation,
    fetch: suspend () -> List<DocumentItem>,
  ) {
    runSyncCatching {
      val session = operation.session
      val documents = recognizedOrUnused({ hasSavedRows(operation, DocumentsSection, schoolYear) }, fetch)
        ?: return@runSyncCatching errors.skip(DocumentsSection)
      val entities = documents.map { doc ->
        DocumentEntity(
          id = persistedDocumentId(doc),
          studentId = session.studentId,
          schoolYearId = schoolYear.id,
          title = doc.title,
          detail = doc.detail,
          kind = doc.kind.name,
          remoteHash = doc.remoteHash,
          restReadUrl = doc.restReadUrl,
          portalViewUrl = doc.portalViewUrl,
          portalConfirmUrl = doc.portalConfirmUrl,
          viewUrl = doc.viewUrl,
          confirmUrl = doc.confirmUrl,
          capabilityState = json.encodeToString(doc.capabilityState),
        )
      }
      ensureSessionUnchanged(operation)
      commitOperation(operation) { documentDao.replaceByYear(session.studentId, schoolYear.id, entities) }
      storeYearScopedValue(operation, DocumentsSection, schoolYear, documents)
    }.onFailure { cause ->
      errors.record(DocumentsSection, cause)
    }
  }

  private suspend inline fun <reified T> syncGlobal(
    operation: SessionOperation,
    key: String,
    errors: SyncErrors,
    crossinline fetch: suspend () -> T,
  ) {
    runSyncCatching {
      val value = fetch()
      upsertSnapshotIfChanged(
        operation,
        studentScopedCacheKey(operation.session.studentId, key),
        json.encodeToString(value),
      )
    }.onFailure { cause ->
      errors.record(key, cause)
    }
  }

  /**
   * Quello che la sezione ha risposto, se si capisce.
   *
   * Un «200» senza la chiave attesa letto come lista vuota cancellava i voti salvati e, quando
   * tornavano, li annunciava tutti come nuovi. Con righe salvate e' quindi un errore, e restano. Senza,
   * `null`: non si scrive niente e non si dice niente. Una scuola che la sezione non la usa avrebbe altrimenti
   * un errore a ogni giro, e una lista vuota salvata farebbe sembrare nuovi tutti i voti della prima risposta buona.
   */
  private suspend fun <T> recognizedOrUnused(
    hasSavedRows: suspend () -> Boolean,
    fetch: suspend () -> List<T>,
  ): List<T>? = try {
    fetch()
  } catch (error: ClassevivaUnrecognizedPayloadException) {
    if (hasSavedRows()) throw error
    null
  }

  private suspend fun hasSavedRows(
    operation: SessionOperation,
    section: String,
    schoolYear: SchoolYearRef,
  ): Boolean {
    ensureSessionUnchanged(operation)
    val payload = snapshotCacheDao.getByKey(
      yearScopedCacheKey(operation.session.studentId, section, schoolYear),
    )?.payload
    ensureSessionUnchanged(operation)
    val rows = payload?.let { runSyncCatching { json.parseToJsonElement(it) as? JsonArray }.getOrNull() }
    return !rows.isNullOrEmpty()
  }

  private suspend inline fun <reified T> syncYearScoped(
    operation: SessionOperation,
    section: String,
    schoolYear: SchoolYearRef,
    errors: SyncErrors,
    crossinline fetch: suspend () -> List<T>,
  ) {
    runSyncCatching {
      val value = recognizedOrUnused({ hasSavedRows(operation, section, schoolYear) }) { fetch() } ?: return@runSyncCatching errors.skip(section)
      storeYearScopedValue(operation, section, schoolYear, value)
    }.onFailure { cause ->
      errors.record(section, cause)
    }
  }

  private suspend inline fun <reified T> storeYearScopedValue(
    operation: SessionOperation,
    section: String,
    schoolYear: SchoolYearRef,
    value: T,
  ) {
    upsertSnapshotIfChanged(
      operation = operation,
      cacheKey = yearScopedCacheKey(operation.session.studentId, section, schoolYear),
      payload = json.encodeToString(value),
    )
  }

  private suspend fun upsertSnapshotIfChanged(
    operation: SessionOperation,
    cacheKey: String,
    payload: String,
  ) = commitOperation(operation) {
    writeSnapshotIfChanged(cacheKey, payload)
  }

  private suspend fun writeSnapshotIfChanged(cacheKey: String, payload: String) {
    val existing = snapshotCacheDao.getByKey(cacheKey)
    if (existing?.payload != payload) {
      snapshotCacheDao.upsert(SnapshotCacheEntity(
        cacheKey = cacheKey,
        payload = payload,
        updatedAtEpochMillis = System.currentTimeMillis(),
      ))
    }
  }

  private suspend inline fun <reified T> clearYearScoped(
    operation: SessionOperation,
    section: String,
    schoolYear: SchoolYearRef,
    emptyValue: T,
  ) {
    storeYearScopedValue(operation, section, schoolYear, emptyValue)
  }

  private suspend inline fun <reified T> readYearScopedValue(
    operation: SessionOperation,
    section: String,
    schoolYear: SchoolYearRef,
    default: T,
  ): T {
    ensureSessionUnchanged(operation)
    val entity = snapshotCacheDao.getByKey(
      yearScopedCacheKey(operation.session.studentId, section, schoolYear),
    )
    ensureSessionUnchanged(operation)
    if (entity == null) return default
    return runSyncCatching { json.decodeFromString<T>(entity.payload) }.getOrDefault(default)
  }

  private suspend fun recordSyncAttempts(
    operation: SessionOperation,
    schoolYear: SchoolYearRef,
    sections: Set<String>,
    attemptedAt: Long,
  ) {
    val studentId = operation.session.studentId
    sections.forEach { section ->
      commitOperation(operation) {
      ensureSessionUnchanged(operation)
      val previous = syncMetadataDao.get(studentId, schoolYear.id, section)
      ensureSessionUnchanged(operation)
      syncMetadataDao.upsert(
        SyncMetadataEntity(
          studentId = studentId,
          schoolYearId = schoolYear.id,
          section = section,
          lastAttemptAtEpochMillis = attemptedAt,
          lastSuccessAtEpochMillis = previous?.lastSuccessAtEpochMillis,
          // Una pagina aperta durante il giro, anche dopo un arresto, deve ritrovare l'ultimo esito.
          lastError = previous?.lastError?.takeIf {
            section in dev.antigravity.classevivaexpressive.core.data.repository.ComparedSections &&
              previous.lastSuccessAtEpochMillis?.let { attemptedAt - it >= 86_400_000L } == true
          },
        ),
      )
      }
    }
  }

  private suspend fun recordSyncResults(
    operation: SessionOperation,
    schoolYear: SchoolYearRef,
    sections: Set<String>,
    readSections: List<String>,
    errors: SyncErrors,
    completedAt: Long,
  ) {
    val studentId = operation.session.studentId
    sections.forEach { section ->
      commitOperation(operation) {
      ensureSessionUnchanged(operation)
      val previous = syncMetadataDao.get(studentId, schoolYear.id, section)
      ensureSessionUnchanged(operation)
      syncMetadataDao.upsert(
        SyncMetadataEntity(
          studentId = studentId,
          schoolYearId = schoolYear.id,
          section = section,
          lastAttemptAtEpochMillis = previous?.lastAttemptAtEpochMillis ?: completedAt,
          lastSuccessAtEpochMillis = if (section in readSections) completedAt else previous?.lastSuccessAtEpochMillis,
          lastError = when (section) {
            in errors -> errors.reasonFor(section) ?: GenericSyncFailure
            in errors.unknown -> previous?.lastError
            else -> null
          },
        ),
      )
      }
    }
  }

  private suspend fun refreshCommunicationsSnapshot(
    schoolYear: SchoolYearRef,
    operation: SessionOperation,
  ) {
    if (schoolYear.id != schoolYearStore.currentSchoolYearRef().id) return
    ensureSessionUnchanged(operation)
    // Come il giro completo: solo le circolari dell'anno, perche' le righe di un anno passato (con le
    // loro risposte) non finiscano sotto quello corrente.
    val yearStart = schoolYearStart(schoolYear)
    val yearEnd = schoolYearEnd(schoolYear)
    syncCommunications(schoolYear, SyncErrors(), operation) {
      restClient.getCommunications().filter { comm -> filterByDate(comm.date, yearStart, yearEnd) }
    }
  }

  private suspend fun enrichCommunicationDetailFromPortalIfNeeded(
    detail: CommunicationDetail, operation: SessionOperation,
  ): CommunicationDetail {
    val portalUrl = detail.portalDetailUrl?.takeIf(String::isNotBlank) ?: return detail
    val hasUsefulContent = detail.content.isNotBlank() &&
      detail.content != detail.communication.contentPreview &&
      detail.content != detail.communication.title
    val needsPortalActionDiscovery =
      (detail.communication.needsAck && detail.acknowledgeUrl.isNullOrBlank()) ||
        (detail.communication.needsReply && detail.replyUrl.isNullOrBlank()) ||
        (detail.communication.needsJoin && detail.joinUrl.isNullOrBlank()) ||
        (detail.communication.needsFile && detail.fileUploadUrl.isNullOrBlank())
    if (hasUsefulContent && !needsPortalActionDiscovery) return detail
    val portal = runSyncCatching { watchLimit(operation) { portalClient.getNoticeboardDetail(portalUrl, detail.downloadUrls) } }.getOrNull() ?: return detail
    val content = portal.content?.takeIf(String::isNotBlank) ?: detail.content
    val actions = (
      detail.actions +
        listOfNotNull(
          portal.acknowledgeUrl?.let {
            NoticeboardAction(NoticeboardActionType.ACKNOWLEDGE, "Conferma", it)
          },
          portal.replyUrl?.let {
            NoticeboardAction(NoticeboardActionType.REPLY, "Rispondi", it)
          },
          portal.joinUrl?.let {
            NoticeboardAction(NoticeboardActionType.JOIN, "Aderisci", it)
          },
          portal.fileUploadUrl?.let {
            NoticeboardAction(NoticeboardActionType.UPLOAD, "Carica file", it)
          },
        )
      ).distinctBy { "${it.type}:${it.url.orEmpty()}" }
    return detail.copy(
      communication = detail.communication.copy(
        contentPreview = content.take(150),
        actions = actions,
        needsReply = detail.communication.needsReply || portal.replyUrl != null,
        needsFile = detail.communication.needsFile || portal.fileUploadUrl != null,
      ),
      content = content,
      acknowledgeUrl = detail.acknowledgeUrl ?: portal.acknowledgeUrl,
      replyUrl = detail.replyUrl ?: portal.replyUrl,
      joinUrl = detail.joinUrl ?: portal.joinUrl,
      fileUploadUrl = detail.fileUploadUrl ?: portal.fileUploadUrl,
      actions = actions,
    )
  }

  private suspend fun refreshNotesSnapshot(
    schoolYear: SchoolYearRef,
    operation: SessionOperation,
  ) {
    if (schoolYear.id != schoolYearStore.currentSchoolYearRef().id) return
    storeYearScopedValue(
      operation,
      NotesSection,
      schoolYear,
      restClient.getNotes(),
    )
  }

  private suspend fun persistTimetableTemplate(
    schoolYear: SchoolYearRef,
    operation: SessionOperation,
  ) {
    val session = operation.session
    ensureSessionUnchanged(operation)
    val lessons = readYearScopedValue(operation, LessonsSection, schoolYear, emptyList<Lesson>())
    val agenda = agendaDao.getByYearOnce(session.studentId, schoolYear.id).map { entity ->
      AgendaItem(
        id = entity.id,
        title = entity.title,
        subtitle = entity.subtitle,
        date = entity.date,
        time = entity.time,
        detail = entity.detail,
        subject = entity.subject,
        teacher = entity.teacher,
        category = AgendaCategory.valueOf(entity.category),
        sharePayload = entity.sharePayload,
        createdAt = entity.createdAt ?: entity.firstSeenAtMs?.let(::epochMillisToCreatedAt),
      )
    }
    val preparedLessons = buildLessonsWithFallback(lessons, agenda)
    
    val newTemplate = predictiveTimetableUseCase.generateTimetableTemplate(preparedLessons)

    ensureSessionUnchanged(operation)
    commitOperation(operation) {
      timetableTemplateStore.writeTemplate(schoolYear.id, newTemplate)
    }
  }

  private fun schoolYearStart(schoolYear: SchoolYearRef): LocalDate {
    return LocalDate.of(schoolYear.startYear, 9, 1)
  }

  private fun schoolYearEnd(schoolYear: SchoolYearRef): LocalDate {
    return LocalDate.of(schoolYear.endYear, 8, 31)
  }

  private fun filterHomeworksForYear(homeworks: List<Homework>, schoolYear: SchoolYearRef): List<Homework> {
    val start = schoolYearStart(schoolYear)
    val end = schoolYearEnd(schoolYear)
    return homeworks.filter { homework ->
      runSyncCatching { LocalDate.parse(homework.dueDate) }.getOrNull()?.let { dueDate ->
        !dueDate.isBefore(start) && !dueDate.isAfter(end)
      } ?: false
    }
  }

  private fun agendaItemToHomework(item: AgendaItem): Homework {
    val id = item.id.takeIf(String::isNotBlank)?.let { "agenda-$it" }
      ?: "agenda-${homeworkKey(item.date, item.subject, item.title)}"
    return Homework(
      id = id,
      subject = item.subject ?: item.subtitle,
      description = item.title,
      dueDate = item.date,
      createdAt = item.createdAt,
      history = item.history,
      notes = item.detail,
      attachments = emptyList(),
    )
  }

  private fun mergeHomeworks(homeworks: List<Homework>): List<Homework> {
    return homeworks
      .filter { it.description.isNotBlank() && it.dueDate.isNotBlank() }
      .groupBy { homeworkKey(it.dueDate, it.subject, it.description) }
      .values
      .map { duplicates ->
        duplicates.reduce { accumulated, candidate ->
          accumulated.copy(
            createdAt = accumulated.createdAt ?: candidate.createdAt,
            history = mergeHomeworkHistory(accumulated.history, candidate.history),
            notes = accumulated.notes ?: candidate.notes,
            attachments = accumulated.attachments.ifEmpty { candidate.attachments },
          )
        }
      }
      .sortedWith(compareBy<Homework> { it.dueDate }.thenBy { it.subject }.thenBy { it.description })
  }

  private fun mergeHomeworkHistory(
    first: List<AgendaItemVersion>,
    second: List<AgendaItemVersion>,
  ): List<AgendaItemVersion> {
    return (first + second)
      .distinctBy { version ->
        listOf(
          version.recordedAtEpochMillis.toString(),
          version.title,
          version.subtitle,
          version.date,
          version.time.orEmpty(),
          version.detail.orEmpty(),
        ).joinToString("|")
      }
      .sortedByDescending { it.recordedAtEpochMillis }
  }

  private fun homeworkKey(date: String, subject: String?, text: String): String {
    return listOf(date, subject.orEmpty(), text)
      .joinToString("|")
      .lowercase()
      .replace(Regex("\\s+"), " ")
      .trim()
  }

  private data class ResolvedGrade(
    val grade: Grade,
    val existing: GradeEntity?,
    val localId: String,
  )

  private data class ResolvedAgendaItem(
    val item: AgendaItem,
    val existing: AgendaItemEntity?,
    val localId: String,
  )

  private fun GradeEntity.gradeIdentityKeys(): List<String> {
    return gradeIdentityKeys(
      date = date,
      subject = subject,
      type = type,
      periodCode = periodCode,
      period = period,
    )
  }

  private fun Grade.gradeIdentityKeys(): List<String> {
    return gradeIdentityKeys(
      date = date,
      subject = subject,
      type = type,
      periodCode = periodCode,
      period = period,
    )
  }

  private fun gradeIdentityKeys(
    date: String,
    subject: String?,
    type: String?,
    periodCode: String?,
    period: String?,
  ): List<String> {
    val periodLabel = periodCode?.takeIf(String::isNotBlank) ?: period
    return listOfNotNull(
      identityKey("grade:v2", required = listOf(date, subject), optional = listOf(type, periodLabel)),
      identityKey("grade:v1", required = listOf(date, subject), optional = listOf(type)),
      identityKey("grade:v0", required = listOf(date, subject)),
    ).distinct()
  }

  private fun AgendaItemEntity.agendaIdentityKeys(): List<String> {
    return agendaIdentityKeys(
      date = date,
      time = time,
      category = category,
      subject = agendaSubjectLabel(),
      createdAt = createdAt,
    )
  }

  private fun AgendaItem.agendaIdentityKeys(): List<String> {
    return agendaIdentityKeys(
      date = date,
      time = time,
      category = category.name,
      subject = subject ?: subtitle,
      createdAt = createdAt,
    )
  }

  private fun agendaIdentityKeys(
    date: String,
    time: String?,
    category: String,
    subject: String?,
    createdAt: String?,
  ): List<String> {
    return listOfNotNull(
      identityKey("agenda:v2", required = listOf(date, category, subject), optional = listOf(time, createdAt)),
      identityKey("agenda:v1", required = listOf(date, category, subject), optional = listOf(time)),
      identityKey("agenda:v0", required = listOf(date, category, subject)),
      identityKey("agenda:time", required = listOf(date, category, time)),
      identityKey("agenda:created", required = listOf(date, category, createdAt)),
      identityKey("agenda:day", required = listOf(date, category)),
    ).distinct()
  }

  private fun AgendaItemEntity.agendaSubjectLabel(): String {
    return subject?.takeIf(String::isNotBlank) ?: subtitle
  }

  private fun Grade.fallbackLocalId(incomingIdentityCounts: Map<String, Int>): String {
    id.takeIf(String::isNotBlank)?.let { return it }
    val stableIdentityKey = gradeIdentityKeys().firstOrNull { incomingIdentityCounts[it] == 1 }
    return generatedLocalId("grade", stableIdentityKey ?: gradeCoreFingerprint())
  }

  private fun AgendaItem.fallbackLocalId(): String {
    return id.takeIf(String::isNotBlank)
      ?: generatedLocalId("agenda", agendaIdentityKeys().firstOrNull() ?: agendaCoreFingerprint())
  }

  private fun Grade.gradeCoreFingerprint(): String {
    return listOf(
      "grade:core",
      identityPart(date),
      identityPart(subject),
      coreValueLabel(numericValue, valueLabel),
      numericValue?.toString().orEmpty(),
      identityPart(description),
      identityPart(type),
      weight?.toString().orEmpty(),
      identityPart(notes),
      identityPart(period),
      identityPart(periodCode),
    ).joinToString("|")
  }

  private fun GradeEntity.gradeCoreFingerprint(): String {
    return listOf(
      "grade:core",
      identityPart(date),
      identityPart(subject),
      coreValueLabel(numericValue, valueLabel),
      numericValue?.toString().orEmpty(),
      identityPart(description),
      identityPart(type),
      weight?.toString().orEmpty(),
      identityPart(notes),
      identityPart(period),
      identityPart(periodCode),
    ).joinToString("|")
  }

  /**
   * Con un numero nell'impronta va il decimale, com'era l'etichetta salvata fino alla 8.0.0-beta.1:
   * «7.75» e «8-» sono lo stesso voto, e l'id di un voto che il registro manda senza non cambia.
   */
  private fun coreValueLabel(numericValue: Double?, valueLabel: String): String = when {
    numericValue == null -> identityPart(valueLabel)
    numericValue % 1.0 == 0.0 -> numericValue.toInt().toString()
    else -> numericValue.toString()
  }

  private fun AgendaItem.agendaCoreFingerprint(): String {
    return listOf(
      "agenda:core",
      identityPart(date),
      identityPart(time),
      identityPart(category.name),
      identityPart(subject ?: subtitle),
      identityPart(title),
      identityPart(detail),
    ).joinToString("|")
  }

  private fun <Existing> resolveStableMatch(
    incomingId: String,
    incomingKeys: List<String>,
    incomingIdentityCounts: Map<String, Int>,
    existingById: Map<String, Existing>,
    existingByIdentity: Map<String, Existing>,
  ): Existing? {
    incomingId.takeIf(String::isNotBlank)?.let { id ->
      existingById[id]?.let { return it }
    }
    return incomingKeys.firstNotNullOfOrNull { key ->
      if (incomingIdentityCounts[key] == 1) existingByIdentity[key] else null
    }
  }

  private fun <Existing> resolveCoreFingerprintMatch(
    incomingFingerprint: String,
    incomingFingerprintCounts: Map<String, Int>,
    existingByFingerprint: Map<String, Existing>,
  ): Existing? {
    return if (incomingFingerprintCounts[incomingFingerprint] == 1) {
      existingByFingerprint[incomingFingerprint]
    } else {
      null
    }
  }

  private fun <T> identityKeyCounts(
    items: List<T>,
    keySelector: (T) -> List<String>,
  ): Map<String, Int> {
    return items
      .flatMap { keySelector(it).distinct() }
      .groupingBy { it }
      .eachCount()
  }

  private fun <T> uniqueByIdentityKeys(
    items: List<T>,
    keySelector: (T) -> List<String>,
  ): Map<String, T> {
    return items
      .flatMap { item -> keySelector(item).distinct().map { key -> key to item } }
      .groupBy(keySelector = { it.first }, valueTransform = { it.second })
      .mapNotNull { (key, matchedItems) ->
        matchedItems.distinct().singleOrNull()?.let { key to it }
      }
      .toMap()
  }

  private fun <T> coreFingerprintCounts(
    items: List<T>,
    keySelector: (T) -> String,
  ): Map<String, Int> {
    return items
      .map(keySelector)
      .groupingBy { it }
      .eachCount()
  }

  private fun <T> uniqueByCoreFingerprint(
    items: List<T>,
    keySelector: (T) -> String,
  ): Map<String, T> {
    return items
      .groupBy(keySelector)
      .mapNotNull { (key, matchedItems) -> matchedItems.singleOrNull()?.let { key to it } }
      .toMap()
  }

  private fun identityKey(
    prefix: String,
    required: List<String?>,
    optional: List<String?> = emptyList(),
  ): String? {
    val requiredParts = required.map(::identityPart)
    if (requiredParts.any(String::isBlank)) return null
    val optionalParts = optional.map { identityPart(it).ifBlank { "-" } }
    return (listOf(prefix) + requiredParts + optionalParts).joinToString("|")
  }

  private fun knownSubject(value: String?) =
    identityPart(value).takeUnless { it.isBlank() || it == "materia non specificata" }

  private fun identityPart(value: String?): String {
    return value.orEmpty()
      .trim()
      .lowercase()
      .replace(Regex("\\s+"), " ")
  }

  private fun generatedLocalId(prefix: String, seed: String): String {
    return "$prefix-${Integer.toUnsignedString(seed.hashCode(), 36)}"
  }

  private fun historyEntryId(
    kind: String,
    studentId: String,
    schoolYearId: String,
    itemId: String,
    recordedAtEpochMillis: Long,
    payload: String,
  ): String {
    return "$kind::$studentId::$schoolYearId::$itemId::$recordedAtEpochMillis::${payload.hashCode()}"
  }

  private fun filterByDate(date: String?, start: LocalDate, end: LocalDate): Boolean {
    if (date.isNullOrBlank()) return true
    return runSyncCatching { LocalDate.parse(date) }.getOrNull()?.let { d ->
      !d.isBefore(start) && !d.isAfter(end)
    } ?: true
  }

  private fun allSections(): Set<String> {
    return setOf(
      ProfileSection,
      GradesSection,
      PeriodsSection,
      SubjectsSection,
      LessonsSection,
      HomeworkSection,
      AgendaSection,
      CommunicationsSection,
      NotesSection,
      MaterialsSection,
      DocumentsSection,
      SchoolbooksSection,
    )
  }

  private fun guessMimeType(
    title: String,
    fileName: String?,
    declaredMimeType: String?,
  ): String? {
    return declaredMimeType
      ?: java.net.URLConnection.guessContentTypeFromName(fileName ?: title)
  }

  private fun documentCacheId(item: DocumentItem): String {
    val revision = item.remoteHash
      ?: item.restReadUrl
      ?: item.portalViewUrl
      ?: item.portalConfirmUrl
      ?: item.viewUrl
      ?: item.confirmUrl
      ?: "unversioned"
    return "${item.kind}:${item.id}:$revision"
  }

  private fun persistedDocumentId(item: DocumentItem): String {
    val prefix = "${item.kind.name}::"
    return if (item.id.startsWith(prefix)) item.id else "$prefix${item.id}"
  }

  private fun epochMillisToCreatedAt(value: Long): String {
    return java.time.Instant.ofEpochMilli(value)
      .atZone(ZoneId.systemDefault())
      .toLocalDateTime()
      .toString()
      .take(16)
  }

}

/** Il nome salvato sulla riga, tollerante: un valore sconosciuto vale «mai letta». */
internal fun String?.toNoticeboardReply(): NoticeboardReply? =
  this?.let { name -> NoticeboardReply.entries.firstOrNull { it.name == name } }

/**
 * La risposta di ClasseViva dopo un'adesione o una firma e' una lettura dell'avviso: non porta gli
 * indirizzi del portale ne' il testo arricchito che il dettaglio aperto aveva gia'. Li si tiene.
 */
internal fun CommunicationDetail.keepingPortalDetailsOf(original: CommunicationDetail): CommunicationDetail = copy(
  content = content.takeIf { it.isNotBlank() && it != communication.contentPreview } ?: original.content,
  replyText = replyText ?: original.replyText,
  fileCheck = fileCheck ?: original.fileCheck,
  portalDetailUrl = portalDetailUrl ?: original.portalDetailUrl,
  acknowledgeUrl = acknowledgeUrl ?: original.acknowledgeUrl,
  replyUrl = replyUrl ?: original.replyUrl,
  joinUrl = joinUrl ?: original.joinUrl,
  fileUploadUrl = fileUploadUrl ?: original.fileUploadUrl,
  actions = (actions + original.actions).distinctBy { "${it.type}:${it.url.orEmpty()}" },
)
