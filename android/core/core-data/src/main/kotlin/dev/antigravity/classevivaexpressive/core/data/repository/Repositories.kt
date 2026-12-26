package dev.antigravity.classevivaexpressive.core.data.repository

import dev.antigravity.classevivaexpressive.core.data.sync.toNoticeboardReply
import dev.antigravity.classevivaexpressive.core.domain.model.hasOpenRequest
import dev.antigravity.classevivaexpressive.core.domain.change.fieldChangesTo
import dev.antigravity.classevivaexpressive.core.domain.change.meaningfulVersionChain
import dev.antigravity.classevivaexpressive.core.domain.math.formatAverage

import android.app.DownloadManager
import android.content.Context
import androidx.room.withTransaction
import dev.antigravity.classevivaexpressive.core.database.database.SchoolDatabase
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheEntity
import dev.antigravity.classevivaexpressive.core.domain.wear.WearHomeworkChange
import dev.antigravity.classevivaexpressive.core.domain.wear.WearScope
import android.os.Environment
import androidx.core.net.toUri
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.antigravity.classevivaexpressive.core.data.external.ExternalDashboardInvalidator
import dev.antigravity.classevivaexpressive.core.data.sync.SchoolSyncCoordinator
import dev.antigravity.classevivaexpressive.core.data.sync.UserLocalSyncController
import dev.antigravity.classevivaexpressive.core.data.sync.NotificationPreferenceSyncField
import dev.antigravity.classevivaexpressive.core.data.sync.UserLocalSyncRecorder
import dev.antigravity.classevivaexpressive.core.data.sync.DashboardSync
import dev.antigravity.classevivaexpressive.core.data.sync.observePersistedSyncStatus
import dev.antigravity.classevivaexpressive.core.data.sync.runSyncCatching
import dev.antigravity.classevivaexpressive.core.data.sync.withPersistedLastSuccess
import dev.antigravity.classevivaexpressive.core.data.preview.PrivateSessionDataCleaner
import dev.antigravity.classevivaexpressive.core.data.preview.privateAccountPathPart
import dev.antigravity.classevivaexpressive.core.data.notifications.AbsencesChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.AgendaChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.AppNotificationChannels
import dev.antigravity.classevivaexpressive.core.data.notifications.CommunicationsChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.GradesChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.HomeworkChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.NotesChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.TestChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.LiveTimetableChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.withSchoolNotificationDeliveryLock
import dev.antigravity.classevivaexpressive.core.data.notifications.cancelAllSchoolNotifications
import dev.antigravity.classevivaexpressive.core.data.notifications.cancelSchoolChannelNotifications
import dev.antigravity.classevivaexpressive.core.data.notifications.dismissGradeNotifications
import dev.antigravity.classevivaexpressive.core.data.notifications.refreshSchoolRemindersFromCache
import dev.antigravity.classevivaexpressive.core.data.notifications.refreshLiveTimetableNotification
import dev.antigravity.classevivaexpressive.core.data.notifications.readNotificationRuntimeState
import dev.antigravity.classevivaexpressive.core.data.notifications.sendTestNotification
import dev.antigravity.classevivaexpressive.core.data.notifications.sendTestNotificationForChannel
import dev.antigravity.classevivaexpressive.core.database.database.AgendaDao
import dev.antigravity.classevivaexpressive.core.database.database.AgendaCategoryOverrideDao
import dev.antigravity.classevivaexpressive.core.database.database.AgendaCategoryOverrideEntity
import dev.antigravity.classevivaexpressive.core.database.database.AgendaItemEntity
import dev.antigravity.classevivaexpressive.core.database.database.GradeDao
import dev.antigravity.classevivaexpressive.core.database.database.GradeEntity
import dev.antigravity.classevivaexpressive.core.database.database.HomeworkCompletionDao
import dev.antigravity.classevivaexpressive.core.database.database.HomeworkCompletionEntity
import dev.antigravity.classevivaexpressive.core.database.database.AbsenceDao
import dev.antigravity.classevivaexpressive.core.database.database.AbsenceEntity
import dev.antigravity.classevivaexpressive.core.database.database.AttachmentCacheDao
import dev.antigravity.classevivaexpressive.core.database.database.AttachmentCacheEntity
import dev.antigravity.classevivaexpressive.core.database.database.ChangeHistoryDao
import dev.antigravity.classevivaexpressive.core.database.database.ChangeHistoryEntity
import dev.antigravity.classevivaexpressive.core.database.database.CommunicationDao
import dev.antigravity.classevivaexpressive.core.database.database.CommunicationEntity
import dev.antigravity.classevivaexpressive.core.database.database.MaterialDao
import dev.antigravity.classevivaexpressive.core.database.database.DocumentDao
import dev.antigravity.classevivaexpressive.core.database.database.CustomEventDao
import dev.antigravity.classevivaexpressive.core.database.database.CustomEventEntity
import dev.antigravity.classevivaexpressive.core.database.database.DownloadRecordDao
import dev.antigravity.classevivaexpressive.core.database.database.DownloadRecordEntity
import dev.antigravity.classevivaexpressive.core.database.database.SeenGradeDao
import dev.antigravity.classevivaexpressive.core.database.database.SeenGradeEntity
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheDao
import dev.antigravity.classevivaexpressive.core.database.database.SyncMetadataDao
import dev.antigravity.classevivaexpressive.core.database.database.SubjectGoalDao
import dev.antigravity.classevivaexpressive.core.database.database.SubjectGoalEntity
import dev.antigravity.classevivaexpressive.core.database.database.StudentScoreDao
import dev.antigravity.classevivaexpressive.core.database.database.StudentScoreSnapshotEntity
import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore
import dev.antigravity.classevivaexpressive.core.datastore.SettingsStore
import dev.antigravity.classevivaexpressive.core.datastore.TimetableTemplateStore
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceJustificationRequest
import dev.antigravity.classevivaexpressive.core.domain.model.AbsencesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.AccentMode
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategoryEdit
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItemVersion
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaRepository
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.AppearancePatch
import dev.antigravity.classevivaexpressive.core.domain.model.AuthRepository
import dev.antigravity.classevivaexpressive.core.domain.model.averageValue
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityResolver
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.CustomEvent
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardStat
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentAsset
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentKind
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.GradeDistribution
import dev.antigravity.classevivaexpressive.core.domain.model.GradeVersion
import dev.antigravity.classevivaexpressive.core.domain.model.overallGradeAverage
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkDetail
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkRepository
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSubmission
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSubmissionReceipt
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialAsset
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.NoteDetail
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationPreferences
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationRuntimeState
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import dev.antigravity.classevivaexpressive.core.domain.model.RepositoryRefreshMetadata
import dev.antigravity.classevivaexpressive.core.domain.model.RegistroFeature
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolbookCourse
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearFallbackEvent
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolCalendar
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDay
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearSelectionPolicy
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SeenGradeState
import dev.antigravity.classevivaexpressive.core.domain.model.SettingsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StatsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StatsSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreComparison
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreComponent
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.studentScoreQuality
import dev.antigravity.classevivaexpressive.core.domain.model.Subject
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectGoal
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectSummary
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.ThemeMode
import dev.antigravity.classevivaexpressive.core.domain.model.TimelinePoint
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.classevivaexpressive.core.domain.model.readableGradeLabel
import dev.antigravity.classevivaexpressive.core.domain.model.toJustifyCount
import dev.antigravity.classevivaexpressive.core.domain.model.ofSchoolYear
import dev.antigravity.classevivaexpressive.core.domain.usecase.PredictiveTimetableUseCase
import dev.antigravity.classevivaexpressive.core.network.client.ApiSessionManager
import dev.antigravity.classevivaexpressive.core.data.sync.AccountWork
import dev.antigravity.classevivaexpressive.core.data.sync.captureAccountWork
import dev.antigravity.classevivaexpressive.core.data.sync.commitAccountWork
import dev.antigravity.classevivaexpressive.core.data.sync.withAccountWork

import dev.antigravity.classevivaexpressive.core.network.client.normalizeNoticeboardAttachmentUrl
import dev.antigravity.classevivaexpressive.core.network.client.noticeboardAttachmentDownloadCandidates
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Singleton
class SchoolAuthRepository @Inject constructor(
  private val sessionStore: SessionStore,
  private val syncCoordinator: SchoolSyncCoordinator,
  private val apiSessionManager: ApiSessionManager,
  private val privateSessionDataCleaner: PrivateSessionDataCleaner,
  private val externalDashboardInvalidators: Set<@JvmSuppressWildcards ExternalDashboardInvalidator> = emptySet(),
) : AuthRepository {
  override val session: StateFlow<UserSession?> = sessionStore.session
  override val authenticationState = sessionStore.authenticationState
  override fun authenticationEpoch(): Long = sessionStore.captureAuthSnapshot().authenticationEpoch
  override fun dataEpoch(): Long = sessionStore.accountGuard.capture().epoch
  override fun observeDataEpoch(): Flow<Long> = sessionStore.dataEpoch

  override suspend fun restore(): UserSession? {
    if (sessionStore.captureAuthSnapshot().storageUnavailable) {
      val recovered = withContext(Dispatchers.IO) { sessionStore.retryLoad() }
      if (!recovered) return null
    }
    apiSessionManager.restoreValidSession()
    val captured = sessionStore.captureAuthSnapshot()
    if (captured.storageUnavailable) return null
    return sessionStore.accountGuard.withCurrentAccount(captured.lease, requireReady = false) {
      // L'app potrebbe essersi fermata fra la scrittura dell'accesso (o dell'uscita) e la pulizia.
      if (captured.snapshot?.session == null ||
        captured.snapshot?.authenticationState?.rest == dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState.READY
      ) withContext(Dispatchers.IO) { privateSessionDataCleaner.clearAccessNotice() }
      sessionStore.readCurrentSession().also(syncCoordinator::attachSession)
    }
  }

  override suspend fun login(username: String, password: String): Result<UserSession> = authResult {
    syncCoordinator.login(username, password).also { session ->
      runCatching { privateSessionDataCleaner.markNotificationSessionActive(session.studentId) }
    }
  }

  override suspend fun loginWithCie(pa: String, portalCookieHeader: String, expectedEpoch: Long?): Result<UserSession> = authResult {
    syncCoordinator.loginWithCie(pa, portalCookieHeader, expectedEpoch).also { session ->
      runCatching { privateSessionDataCleaner.markNotificationSessionActive(session.studentId) }
    }
  }

  private suspend fun <T> authResult(block: suspend () -> T): Result<T> = try {
    val result = block()
    externalDashboardInvalidators.notifySafely()
    Result.success(result)
  } catch (cancelled: kotlinx.coroutines.CancellationException) {
    throw cancelled
  } catch (error: Exception) {
    Result.failure(error)
  }

  private suspend fun clearDashboards() {
    externalDashboardInvalidators.forEach { runCatching { it.clearDashboard() } }
  }

  override fun canStartOver(): Boolean = sessionStore.canStartOver()

  override suspend fun startOver(): Boolean = withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
    val discarded = sessionStore.startOver {
      clearDashboards()
      syncCoordinator.clearPortalSession()
      var failure: Exception? = null
      suspend fun attempt(block: suspend () -> Unit) {
        try { block() } catch (error: Exception) { if (failure == null) failure = error else failure?.addSuppressed(error) }
      }
      attempt { syncCoordinator.clearAccountDerivedState() }
      // L'accesso non dice di chi era, i dati del registro si': gli stessi file, notifiche e promemoria di un'uscita. Mai
      // senza un nome, che varrebbe anche per chi entra dopo.
      attempt { syncCoordinator.knownStudentIds().forEach { student -> attempt { privateSessionDataCleaner.clear(student) } } }
      failure?.let { throw it }
    }
    syncCoordinator.attachSession(sessionStore.readCurrentSession())
    discarded
  }

  override suspend fun logout() {
    val requestedEpoch = sessionStore.captureAuthSnapshot().authenticationEpoch
    withContext(Dispatchers.IO + kotlinx.coroutines.NonCancellable) {
      sessionStore.clearAndRunWithPrevious(expectedAuthenticationEpoch = requestedEpoch) { previous ->
        // Remove already-published private data as soon as the durable account is gone, even
        // when cleanup is slow or fails. This also wakes dormant external surfaces locally.
        clearDashboards()
        syncCoordinator.attachSession(null)
        syncCoordinator.clearPortalSession()
        var failure: Exception? = null
        try { syncCoordinator.clearAccountDerivedState() } catch (error: Exception) { failure = error }
        try { privateSessionDataCleaner.clear(previous?.session?.studentId) }
        catch (error: Exception) { if (failure == null) failure = error else failure?.addSuppressed(error) }
        failure?.let { throw it }
      }
    }
  }
}

internal fun AppSettings.withAccentMode(mode: AccentMode): AppSettings = copy(
  accentMode = mode,
  // The colour sources are mutually exclusive. Keeping the legacy boolean aligned prevents an
  // apparently selected Dynamic swatch from silently resolving to a preset.
  dynamicColorEnabled = mode == AccentMode.DYNAMIC,
)

internal fun AppSettings.withDynamicColorEnabled(enabled: Boolean): AppSettings = copy(
  dynamicColorEnabled = enabled,
  accentMode = when {
    enabled -> AccentMode.DYNAMIC
    accentMode == AccentMode.DYNAMIC -> AccentMode.BRAND
    else -> accentMode
  },
)

internal fun AppSettings.withCustomAccent(name: String): AppSettings = copy(
  accentMode = AccentMode.CUSTOM_PRESET,
  customAccentName = name,
  dynamicColorEnabled = false,
)

@Singleton
class SchoolSettingsRepository @Inject constructor(
  private val settingsStore: SettingsStore,
  private val sessionStore: SessionStore,
  @param:ApplicationContext private val context: Context,
  private val snapshotCacheDao: SnapshotCacheDao,
  private val schoolYearStore: SchoolYearStore,
  private val json: Json,
  private val userLocalSync: UserLocalSyncRecorder = UserLocalSyncRecorder.NoOp,
  private val reminderRefresher: SchoolReminderRefresher,
) : SettingsRepository {
  private val notificationRuntimeState = MutableStateFlow(readNotificationRuntimeState(context))

  init {
    AppNotificationChannels.create(context)
  }

  override fun observeSettings(): Flow<AppSettings> = settingsStore.settings
  override fun observeNotificationRuntimeState(): Flow<NotificationRuntimeState> = notificationRuntimeState
  override suspend fun updateThemeMode(mode: ThemeMode) = settingsStore.update { it.copy(themeMode = mode) }
  override suspend fun updateAccentMode(mode: AccentMode) = settingsStore.update { it.withAccentMode(mode) }
  override suspend fun updateCustomAccent(name: String) = settingsStore.update { it.withCustomAccent(name) }
  override suspend fun setDynamicColorEnabled(enabled: Boolean) = settingsStore.update {
    it.withDynamicColorEnabled(enabled)
  }
  override suspend fun setAmoledEnabled(enabled: Boolean) = settingsStore.update { it.copy(amoledEnabled = enabled) }
  override suspend fun setHapticsEnabled(enabled: Boolean) = settingsStore.update { it.copy(hapticsEnabled = enabled) }
  override suspend fun setGlassPreference(preference: Float?) = settingsStore.update {
    it.copy(glassPreference = preference?.coerceIn(0f, 0.5f))
  }
  override suspend fun updateAppearance(patch: AppearancePatch) = settingsStore.update { current ->
    val nextAccentMode = patch.accentMode ?: current.accentMode
    val patchDynamic = patch.dynamicColorEnabled
    val nextDynamic = when {
      patch.accentMode != null -> nextAccentMode == AccentMode.DYNAMIC
      patchDynamic != null -> patchDynamic
      else -> current.dynamicColorEnabled
    }
    current.copy(
      themeMode = patch.themeMode ?: current.themeMode,
      accentMode = nextAccentMode,
      customAccentName = patch.customAccentName ?: current.customAccentName,
      dynamicColorEnabled = nextDynamic,
      amoledEnabled = patch.amoledEnabled ?: current.amoledEnabled,
      hapticsEnabled = patch.hapticsEnabled ?: current.hapticsEnabled,
      glassPreference = if (patch.updateGlassPreference) patch.glassPreference?.coerceIn(0f, 1f) else current.glassPreference,
      localAppearanceOverrides = patch.localAppearanceOverrides ?: current.localAppearanceOverrides,
    )
  }
  override suspend fun setLocalAppearanceOverrides(overrides: Set<String>) = settingsStore.update {
    it.copy(localAppearanceOverrides = overrides)
  }
  override suspend fun setNotificationsEnabled(enabled: Boolean) {
    updateNotificationSettings(setOf(NotificationPreferenceSyncField.ENABLED)) {
      it.copy(notificationPreferences = it.notificationPreferences.copy(enabled = enabled))
    }
    if (!enabled) {
      syncDisabledNotificationsWithSettings()
    } else {
      dev.antigravity.classevivaexpressive.core.data.notifications.markSchoolNotificationsEnabled()
    }
  }
  override suspend fun setPeriodicSyncEnabled(enabled: Boolean) {
    updateNotificationSettings(setOf(NotificationPreferenceSyncField.PERIODIC_SYNC)) {
      it.copy(periodicSyncEnabled = enabled)
    }
  }

  override suspend fun updateNotificationPreferences(preferences: NotificationPreferences) {
    updateNotificationSettings(NotificationPreferenceSyncField.PREFERENCES) {
      it.copy(notificationPreferences = preferences)
    }
    syncDisabledNotificationsWithSettings()
  }

  override suspend fun setNotificationCategoryEnabled(channelId: String, enabled: Boolean) {
    val changedFields = setOfNotNull(NotificationPreferenceSyncField.forChannelId(channelId))
    updateNotificationSettings(changedFields) { current ->
      current.copy(
        notificationPreferences = when (channelId) {
          HomeworkChannelId -> current.notificationPreferences.copy(homework = enabled)
          CommunicationsChannelId -> current.notificationPreferences.copy(communications = enabled)
          AbsencesChannelId -> current.notificationPreferences.copy(absences = enabled)
          GradesChannelId -> current.notificationPreferences.copy(grades = enabled)
          AgendaChannelId -> current.notificationPreferences.copy(agenda = enabled)
          NotesChannelId -> current.notificationPreferences.copy(notes = enabled)
          TestChannelId -> current.notificationPreferences.copy(test = enabled)
          LiveTimetableChannelId -> current.notificationPreferences.copy(liveTimetable = enabled)
          else -> current.notificationPreferences
        },
      )
    }
    if (!enabled) {
      syncDisabledNotificationsWithSettings(targetChannelId = channelId)
    } else {
      dev.antigravity.classevivaexpressive.core.data.notifications.markSchoolChannelEnabled(channelId)
    }
  }

  /**
   * Scrive in locale una modifica ESPLICITA a notifiche / sync periodico e la registra sull'Account Pampa
   * (best-effort, mai bloccante) per i soli [changedFields]: anche un ritorno al default si propaga.
   * `markLocalWrite()` PRIMA di DataStore fa ritentare una materializzazione remota già in volo, e al
   * journal arriva il valore voluto ([transform] è puro e idempotente), non una rilettura che un merge
   * concorrente potrebbe aver appena toccato.
   */
  private suspend fun updateNotificationSettings(
    changedFields: Set<NotificationPreferenceSyncField>,
    transform: (AppSettings) -> AppSettings,
  ) {
    userLocalSync.markLocalWrite()
    settingsStore.update(transform)
    if (changedFields.isEmpty()) return
    val studentId = sessionStore.session.value?.studentId?.takeIf(String::isNotBlank) ?: return
    try {
      val intended = transform(settingsStore.settings.first())
      userLocalSync.onNotificationPreferencesChanged(
        studentId = studentId,
        preferences = intended.notificationPreferences,
        periodicSyncEnabled = intended.periodicSyncEnabled,
        changedFields = changedFields,
      )
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      // La mutazione locale e' gia' committata: il sync Account Pampa non la fa mai fallire.
    }
  }

  /**
   * Serializza lo spegnimento delle notifiche contro eventuali worker o refresh in volo:
   * rilegge le preferenze correnti dentro [SchoolNotificationDeliveryMutex] cosi' un worker in
   * corso non puo' accodare nel riepilogo o riarmare promemoria dopo la pulizia, e un rapido
   * spegni->riaccendi non cancella una categoria tornata attiva.
   */
  private suspend fun syncDisabledNotificationsWithSettings(targetChannelId: String? = null) =
    reconcileSchoolNotificationChannels(context, targetChannelId) {
      settingsStore.settings.first().notificationPreferences
    }

  override suspend fun refreshNotificationRuntimeState() {
    notificationRuntimeState.value = readNotificationRuntimeState(context)
  }

  override suspend fun sendTestNotification(): Result<Unit> {
    val result = sendTestNotification(context, settingsStore.settings.first().notificationPreferences)
    refreshNotificationRuntimeState()
    return result
  }

  override suspend fun sendTestNotificationForChannel(channelId: String): Result<Unit> {
    val result = sendTestNotificationForChannel(context, channelId, settingsStore.settings.first().notificationPreferences)
    refreshNotificationRuntimeState()
    return result
  }

  override suspend fun updateGatewayBaseUrl(url: String) {
    settingsStore.update { it.copy(networkConfig = it.networkConfig.copy(gatewayBaseUrl = url)) }
  }

  override suspend fun refreshLiveTimetable() = withContext(Dispatchers.IO) {
    reminderRefresher.refreshFromCache()
    refreshLiveTimetableNotification(
      context = context,
      settingsStore = settingsStore,
      snapshotCacheDao = snapshotCacheDao,
      sessionStore = sessionStore,
      schoolYearStore = schoolYearStore,
      json = json,
    )
  }

  override suspend fun ignoreStableUpdateVersion(version: String) {
    settingsStore.update { it.copy(ignoredStableUpdateVersion = version) }
  }

  override suspend fun setSubjectColor(key: String, argb: Int?) {
    settingsStore.update {
      it.copy(subjectColors = if (argb == null) it.subjectColors - key else it.subjectColors + (key to argb))
    }
    sessionStore.session.value?.studentId?.let { studentId ->
      userLocalSync.onSubjectColorChanged(studentId, key, argb)
    }
  }

  override suspend fun resetSubjectColors() {
    var clearedKeys: Set<String> = emptySet()
    settingsStore.update { current ->
      clearedKeys = current.subjectColors.keys
      current.copy(subjectColors = emptyMap())
    }
    sessionStore.session.value?.studentId?.let { studentId ->
      userLocalSync.onSubjectColorsReset(studentId, clearedKeys)
    }
  }
}

/**
 * Riallinea i canali di notifica scolastici alle preferenze correnti, rilette con [readLatest] DENTRO
 * `withSchoolNotificationDeliveryLock`: spegne le categorie disattivate e riarma quelle attive.
 * Condiviso da [SchoolSettingsRepository] (modifiche locali) e da `UserLocalSyncController`
 * (preferenze arrivate da un altro dispositivo via Account Pampa).
 */
internal suspend fun reconcileSchoolNotificationChannels(
  context: Context,
  targetChannelId: String? = null,
  readLatest: suspend () -> NotificationPreferences,
) = withContext(Dispatchers.IO) {
  withSchoolNotificationDeliveryLock {
    val latest = readLatest()
    if (!latest.enabled) {
      cancelAllSchoolNotifications(context)
      return@withSchoolNotificationDeliveryLock
    }
    dev.antigravity.classevivaexpressive.core.data.notifications.markSchoolNotificationsEnabled()
    if (targetChannelId != null) {
      if (!isSchoolCategoryEnabled(latest, targetChannelId)) {
        cancelSchoolChannelNotifications(context, targetChannelId)
      } else {
        dev.antigravity.classevivaexpressive.core.data.notifications.markSchoolChannelEnabled(targetChannelId)
      }
      return@withSchoolNotificationDeliveryLock
    }
    for (channelId in SchoolCategoryChannelIds) {
      if (!isSchoolCategoryEnabled(latest, channelId)) {
        cancelSchoolChannelNotifications(context, channelId)
      } else {
        dev.antigravity.classevivaexpressive.core.data.notifications.markSchoolChannelEnabled(channelId)
      }
    }
  }
}

private val SchoolCategoryChannelIds = listOf(
  GradesChannelId,
  HomeworkChannelId,
  AgendaChannelId,
  CommunicationsChannelId,
  AbsencesChannelId,
  NotesChannelId,
  TestChannelId,
  LiveTimetableChannelId,
)

private fun isSchoolCategoryEnabled(preferences: NotificationPreferences, channelId: String): Boolean = when (channelId) {
  GradesChannelId -> preferences.grades
  HomeworkChannelId -> preferences.homework
  AgendaChannelId -> preferences.agenda
  CommunicationsChannelId -> preferences.communications
  AbsencesChannelId -> preferences.absences
  NotesChannelId -> preferences.notes
  TestChannelId -> preferences.test
  LiveTimetableChannelId -> preferences.liveTimetable
  else -> true
}

private val DashboardRefreshSections = setOf(
  GradesSection,
  LessonsSection,
  AgendaSection,
  HomeworkSection,
  CommunicationsSection,
  NotesSection,
)

/** Ogni riquadro e ogni riga di «Altro» ha qui la sua sezione: un numero che resta vecchio sotto «completata» e' una bugia. */
private val MoreHubRefreshSections = DashboardRefreshSections + setOf(AbsencesSection, MaterialsSection, DocumentsSection)

private val GradesRefreshSections = setOf(GradesSection, PeriodsSection, SubjectsSection)
private val StatsRefreshSections = setOf(GradesSection, AgendaSection, HomeworkSection)
private val AgendaRefreshSections = setOf(AgendaSection, HomeworkSection)
private val LessonsRefreshSections = setOf(LessonsSection, AgendaSection)
private val CommunicationsRefreshSections = setOf(CommunicationsSection, NotesSection)
private val MaterialsRefreshSections = setOf(MaterialsSection)
private val DocumentsRefreshSections = setOf(DocumentsSection, SchoolbooksSection)
private val StudentScoreRefreshSections = StatsRefreshSections
private val UserSelectableAgendaCategories = setOf(
  AgendaCategory.HOMEWORK,
  AgendaCategory.ASSESSMENT,
  AgendaCategory.EVENT,
)

interface SchoolReminderRefresher {
  suspend fun refreshFromCache()

  companion object {
    val NoOp: SchoolReminderRefresher = object : SchoolReminderRefresher {
      override suspend fun refreshFromCache() = Unit
    }
  }
}

@Singleton
class DefaultSchoolReminderRefresher @Inject constructor(
  @param:ApplicationContext private val context: Context,
  private val settingsStore: SettingsStore,
  private val snapshotCacheDao: SnapshotCacheDao,
  private val sessionStore: SessionStore,
  private val schoolYearStore: SchoolYearStore,
  private val homeworkCompletionDao: HomeworkCompletionDao,
  private val json: Json,
  private val agendaCategoryOverrideDao: AgendaCategoryOverrideDao,
) : SchoolReminderRefresher {
  override suspend fun refreshFromCache() = withContext(Dispatchers.IO) {
    refreshSchoolRemindersFromCache(
      context = context,
      settingsStore = settingsStore,
      snapshotCacheDao = snapshotCacheDao,
      sessionStore = sessionStore,
      schoolYearStore = schoolYearStore,
      homeworkCompletionDao = homeworkCompletionDao,
      agendaCategoryOverrideDao = agendaCategoryOverrideDao,
      json = json,
    )
  }
}

@Singleton
@OptIn(ExperimentalCoroutinesApi::class)
class SchoolDataRepository @Inject constructor(
  private val json: Json,
  private val snapshotCacheDao: SnapshotCacheDao,
  private val syncMetadataDao: SyncMetadataDao,
  private val customEventDao: CustomEventDao,
  private val studentScoreDao: StudentScoreDao,
  private val downloadRecordDao: DownloadRecordDao,
  private val seenGradeDao: SeenGradeDao,
  private val subjectGoalDao: SubjectGoalDao,
  private val changeHistoryDao: ChangeHistoryDao,
  private val gradeDao: GradeDao,
  private val agendaDao: AgendaDao,
  private val agendaCategoryOverrideDao: AgendaCategoryOverrideDao,
  private val homeworkCompletionDao: HomeworkCompletionDao,
  private val absenceDao: AbsenceDao,
  private val communicationDao: CommunicationDao,
  private val attachmentCacheDao: AttachmentCacheDao,
  private val materialDao: MaterialDao,
  private val documentDao: DocumentDao,
  private val syncCoordinator: SchoolSyncCoordinator,
  private val downloadManager: DownloadManager,
  private val sessionStore: SessionStore,
  private val schoolYearStore: SchoolYearStore,
  private val timetableTemplateStore: TimetableTemplateStore,
  private val capabilityResolver: CapabilityResolver,
  private val predictiveTimetableUseCase: PredictiveTimetableUseCase,
  private val externalDashboardInvalidators: Set<@JvmSuppressWildcards ExternalDashboardInvalidator>,
  @param:ApplicationContext private val context: Context,
  private val reminderRefresher: SchoolReminderRefresher,
  private val userLocalSync: UserLocalSyncRecorder = UserLocalSyncRecorder.NoOp,
) : DashboardRepository,
  GradesRepository,
  AgendaRepository,
  LessonsRepository,
  HomeworkRepository,
  CommunicationsRepository,
  MaterialsRepository,
  DocumentsRepository,
  AbsencesRepository,
  SchoolYearRepository,
  StatsRepository,
  StudentScoreRepository {

  private suspend fun notifyExternalDashboardInvalidators() {
    externalDashboardInvalidators.notifySafely()
  }

  /** Di chi e' un quadro della home: lo studente e l'anno scolastico. */
  private data class DashboardScope(val studentId: String?, val schoolYear: SchoolYearRef)

  /** Un quadro e il giorno che racconta: lezioni di oggi e scadenze valgono solo per quello. */
  private class DatedDashboard(val day: LocalDate, val snapshot: DashboardSnapshot)

  private class HeldDashboard(val scope: DashboardScope, val dashboard: DatedDashboard)

  @Volatile private var heldDashboard: HeldDashboard? = null

  override fun latestDashboard(): DashboardSnapshot? {
    val scope = currentDashboardScope() ?: return null
    return heldDashboard?.takeIf { it.scope == scope && it.dashboard.day == LocalDate.now() }?.dashboard?.snapshot
  }

  /** Lo studente collegato e l'anno scelto in questo istante; null senza accesso o prima di aver letto l'anno. */
  private fun currentDashboardScope(): DashboardScope? {
    val studentId = sessionStore.session.value?.studentId ?: return null
    val schoolYear = schoolYearStore.lastSelectedSchoolYear ?: return null
    return DashboardScope(studentId, schoolYear)
  }

  override fun observeDashboard(): Flow<DashboardSnapshot> = observeSchoolScope()
    .flatMapLatest { scope ->
      // Cambiato studente o anno, il quadro di prima non e' piu' di nessuno.
      if (heldDashboard?.scope != scope) heldDashboard = null
      dashboardSnapshots(scope).map { dashboard ->
        // Account o anno possono cambiare mentre questo quadro si calcola: allora non si sa di chi sia.
        if (currentDashboardScope() == scope) heldDashboard = HeldDashboard(scope, dashboard)
        dashboard.snapshot
      }
    }
    .flowOn(Dispatchers.Default)

  override fun observeSyncStatus(): Flow<SyncStatus> =
    observeDashboardSync().map { it.status }.distinctUntilChanged()

  private fun observeDashboardSync(widgetJson: Json? = null): Flow<DashboardSync> =
    combine(
      sessionStore.session,
      schoolYearStore.observeSelectedSchoolYear(),
    ) { session, schoolYear -> session to schoolYear }
      .flatMapLatest { (session, schoolYear) ->
        val persistedStatus = session?.studentId?.let { studentId ->
          observePersistedSyncStatus(snapshotCacheDao, studentId, schoolYear, widgetJson)
        } ?: flowOf(DashboardSync())
        combine(
          syncCoordinator.syncStatus,
          persistedStatus,
          sessionStore.authenticationState,
        ) { runtime, persisted, auth ->
          val available = when (auth.rest) {
            dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState.REAUTHENTICATION_REQUIRED ->
              runtime.copy(state = dev.antigravity.classevivaexpressive.core.domain.model.SyncState.ERROR, message = "Accedi di nuovo per aggiornare. I dati salvati restano disponibili.")
            dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState.STORAGE_UNAVAILABLE ->
              runtime.copy(state = dev.antigravity.classevivaexpressive.core.domain.model.SyncState.ERROR, message = "L'accesso protetto non è disponibile. Riprova.")
            else -> runtime
          }
          persisted.copy(status = available.withPersistedLastSuccess(persisted.status))
        }
      }
      .distinctUntilChanged()
      .flowOn(Dispatchers.Default)

  private fun dashboardSnapshots(scope: DashboardScope): Flow<DatedDashboard> {
    val academicFlow = combine(
      observeGrades(),
      observeAgenda(),
      observeAbsences(),
      observeLessonsWithTimetable(scope),
      observeSeenGradeStates(),
    ) { grades, agenda, absences, (lessons, timetable), seenGradeStates ->
      DashboardAcademicState(
        grades = grades,
        agenda = agenda,
        absences = absences,
        lessons = lessons,
        timetable = timetable,
        seenGradeStates = seenGradeStates,
      )
    }
    val schoolFlow = combine(
      observeCommunications(),
      observeNotes(),
      observeDocuments(),
      observeSchoolCalendar(),
    ) { communications, notes, documents, calendar ->
      DashboardSchoolState(
        communications = communications,
        notes = notes,
        documents = documents,
        calendar = calendar,
      )
    }
    return combine(
      observeGlobalValue(ProfileSection, StudentProfile()),
      academicFlow,
      schoolFlow,
      observeDashboardSync(json),
      observeSchoolDate(),
    ) { profile, academic, school, syncStatus, today ->
      val average = overallGradeAverage(academic.grades)
      // Le righe datate valgono per la loro data. L'orario settimanale vale solo per l'anno di oggi.
      val timetable = if (scope.schoolYear == SchoolYearSelectionPolicy.current(today)) academic.timetable else TimetableTemplate()
      val scheduleForToday = predictiveTimetableUseCase.getScheduleForDate(today, academic.lessons, timetable)
      val todayLessonsList = scheduleForToday.map { slot ->
        dev.antigravity.classevivaexpressive.core.domain.model.Lesson(
            id = "${slot.isPredicted}_${slot.time}_${slot.subject}",
            subject = slot.subject,
            date = today.toString(),
            time = slot.time.toString(),
            durationMinutes = slot.durationMinutes,
            topic = slot.topic,
            teacher = slot.teacher,
            room = slot.room,
            endTime = slot.endTime?.formatTime(),
            isSigned = slot.isSigned,
        )
      }
      // Le ore solo previste non si annunciano a scuola chiusa, e sono da confermare quando non si sa. Quelle del registro restano.
      val predicted = scheduleForToday.zip(todayLessonsList) { slot, lesson -> lesson.id.takeIf { slot.isPredicted } }.filterNotNull().toSet()
      val schoolDay = school.calendar.on(today, today)
      val shownLessons = if (schoolDay == SchoolDay.Closed) todayLessonsList.filterNot { it.id in predicted } else todayLessonsList
      val unseenGradeIds = academic.seenGradeStates.map { it.gradeId }.toSet()
      val recentGrades = academic.grades.sortedByDescending { it.date }
      val unseenGrades = recentGrades.filterNot { unseenGradeIds.contains(it.id) }
      val unreadCommunications = school.communications.filter { !it.read }.sortedByDescending { it.date }
      // Lette ma con una firma o un'adesione ancora aperta su ClasseViva: restano nel «Da fare».
      val openRequestCommunications = school.communications
        .filter { it.read && it.hasOpenRequest() }
        .sortedByDescending { it.date }
      val upcoming = upcomingOpenAgendaItems(academic.agenda, today.toString())
      val snapshot = DashboardSnapshot(
        profile = profile,
        headline = "",
        subheadline = "Lezioni, voti da aprire e comunicazioni da leggere restano al centro.",
        averageLabel = average?.let(::formatAverage) ?: "--",
        averageNumeric = average,
        stats = listOf(
          DashboardStat("lessons", "Lezioni", shownLessons.size.toString(), "Lezioni visibili oggi"),
          DashboardStat("grades", "Voti non visti", unseenGrades.size.toString(), "Valutazioni da aprire"),
          DashboardStat("messages", "Comunicazioni", unreadCommunications.size.toString(), "Messaggi non letti"),
        ),
        todayLessons = shownLessons,
        lessonsToConfirm = if (schoolDay == SchoolDay.Uncertain) predicted else emptySet(),
        calendar = school.calendar,
        recentGrades = recentGrades.take(6),
        // Consumers apply their own display limits and category/date preferences. Truncating
        // here loses unseen-grade counts and can hide an entire widget's enabled categories.
        unseenGrades = unseenGrades,
        upcomingItems = upcoming,
        unreadCommunications = unreadCommunications,
        openRequestCommunications = openRequestCommunications,
        highlightedNotes = school.notes.filter { !it.read }.take(3),
        recentAbsences = academic.absences.sortedByDescending { it.date }.take(3),
        pendingAbsenceJustificationsCount = academic.absences.toJustifyCount(),
        schoolDocuments = school.documents.take(2),
        syncStatus = syncStatus.status,
        cachedFeatures = syncStatus.cachedFeatures,
      )
      DatedDashboard(today, snapshot)
    }
  }

  override suspend fun refreshWithStatus(feature: RegistroFeature?): SyncStatus {
    val sections = when (feature) {
      null -> DashboardRefreshSections + GradesRefreshSections + AbsencesSection
      RegistroFeature.GRADES -> GradesRefreshSections
      RegistroFeature.AGENDA -> AgendaRefreshSections
      RegistroFeature.HOMEWORKS -> setOf(HomeworkSection)
      RegistroFeature.LESSONS -> LessonsRefreshSections
      RegistroFeature.NOTICEBOARD -> CommunicationsRefreshSections
      RegistroFeature.ABSENCES -> setOf(AbsencesSection)
      RegistroFeature.MATERIALS -> MaterialsRefreshSections
      RegistroFeature.DOCUMENTS -> DocumentsRefreshSections
      else -> error("Sezione non disponibile.")
    }
    val work = sessionStore.captureAccountWork()
    return withAccountWork(work) {
      val status = syncCoordinator.refreshSections(force = true, sections = sections, refreshProfile = feature == null)
      if (HomeworkSection in sections) runCatching { reminderRefresher.refreshFromCache() }
      if (feature == null) sessionStore.commitAccountWork(work) { notifyExternalDashboardInvalidators() }
      status
    }
  }

  override suspend fun refreshDashboard(force: Boolean): Result<DashboardSnapshot> =
    refreshDashboardSections(force, DashboardRefreshSections)

  override suspend fun refreshMoreHub(force: Boolean): Result<DashboardSnapshot> =
    refreshDashboardSections(force, MoreHubRefreshSections)

  private suspend fun refreshDashboardSections(force: Boolean, sections: Set<String>): Result<DashboardSnapshot> = runCatching {
    val work = sessionStore.captureAccountWork()
    withAccountWork(work) {
    syncCoordinator.refreshSections(
      force = force,
      sections = sections,
      refreshProfile = true,
    )
      runCatching { reminderRefresher.refreshFromCache() }
      sessionStore.commitAccountWork(work) { notifyExternalDashboardInvalidators() }
      observeDashboard().firstValue()
    }
  }

  override fun observeGrades(): Flow<List<Grade>> {
    return combine(
      sessionStore.session,
      schoolYearStore.observeSelectedSchoolYear(),
    ) { session, schoolYear ->
      session to schoolYear
    }.flatMapLatest { (session, schoolYear) ->
      val studentId = session?.studentId ?: return@flatMapLatest flowOf(emptyList<Grade>())
      combine(
        gradeDao.observeByYear(studentId, schoolYear.id),
        changeHistoryDao.observeByYearAndKind(studentId, schoolYear.id, HistoryKindGrade),
      ) { entities, history ->
        val historyByGradeId = history
          .mapNotNull { entity -> entity.toGradeVersion(json)?.let { version -> entity.itemId to (entity to version) } }
          .groupBy({ it.first }, { it.second })
          .mapValues { (_, versions) -> versions.sortedByDescending { it.first.recordedAtEpochMillis } }
        entities.map { entity ->
          // Ogni versione contro quella che l'ha seguita, non contro l'attuale: con A -> B -> A la
          // A di prima e' la parte della storia che sorprende, e il confronto con oggi la nascondeva.
          val current: Pair<ChangeHistoryEntity?, GradeVersion> = null to entity.toGradeVersion(0L)
          entity.toGrade(
            history = meaningfulVersionChain(current, historyByGradeId[entity.id].orEmpty()) { older, newer ->
              older.second.fieldChangesTo(
                newer.second,
                includeOneSidedText = older.first?.wasRecordedAfterFirstSeen(entity.firstSeenAtMs) ?: true,
              ).isNotEmpty()
            }.map { (_, version) -> version },
          )
        }
      }.flowOn(Dispatchers.Default)
    }
  }
  override fun observePeriods(): Flow<List<Period>> = schoolYearStore.observeSelectedSchoolYear().flatMapLatest { year ->
    observeYearScopedValue(PeriodsSection, emptyList<Period>()).map { it.ofSchoolYear(year) }
  }
  override fun observeSubjects(): Flow<List<Subject>> = observeYearScopedValue(SubjectsSection, emptyList())
  override fun observeSeenGradeStates(): Flow<List<SeenGradeState>> {
    return sessionStore.session.flatMapLatest { session ->
      val studentId = session?.studentId
      if (studentId.isNullOrBlank()) {
        flowOf(emptyList())
      } else {
        seenGradeDao.observeByStudent(studentId).map { entities ->
          entities.map { entity ->
            SeenGradeState(
              studentId = entity.studentId,
              gradeId = entity.gradeId,
              seenAtEpochMillis = entity.seenAtEpochMillis,
            )
          }
        }
      }
    }
  }

  override fun observeSubjectGoals(): Flow<List<SubjectGoal>> {
    return sessionStore.session.flatMapLatest { session ->
      val studentId = session?.studentId
      if (studentId.isNullOrBlank()) {
        flowOf(emptyList())
      } else {
        subjectGoalDao.observeByStudent(studentId).map { entities ->
          entities.map { entity ->
            SubjectGoal(
              studentId = entity.studentId,
              subject = entity.subject,
              periodCode = entity.periodCode,
              targetAverage = entity.targetAverage,
            )
          }
        }
      }
    }
  }

  override suspend fun refreshGrades(force: Boolean): Result<List<Grade>> = runCatching {
    syncCoordinator.refreshSections(force = force, sections = GradesRefreshSections)
    observeGrades().firstValue()
  }

  override suspend fun markGradeSeen(gradeId: String) {
    val work = sessionStore.captureAccountWork(allowOffline = true)
    sessionStore.commitAccountWork(work) {
    val session = work.session
    seenGradeDao.upsert(
      SeenGradeEntity(
        id = "${session.studentId}::$gradeId",
        studentId = session.studentId,
        gradeId = gradeId,
        seenAtEpochMillis = System.currentTimeMillis(),
      ),
    )
    dismissGradeNotifications(context)
    notifyExternalDashboardInvalidators()
    }
  }

  override suspend fun saveSubjectGoal(subject: String, periodCode: String?, targetAverage: Double) {
    val work = sessionStore.captureAccountWork(allowOffline = true)
    sessionStore.commitAccountWork(work) {
    val session = work.session
    subjectGoalDao.upsert(
      SubjectGoalEntity(
        id = "${session.studentId}::$subject::${periodCode.orEmpty()}",
        studentId = session.studentId,
        subject = subject,
        periodCode = periodCode,
        targetAverage = targetAverage,
        updatedAtEpochMillis = System.currentTimeMillis(),
      ),
    )
    userLocalSync.onSubjectGoalSaved(session.studentId, subject, periodCode, targetAverage)
    }
  }

  override suspend fun removeSubjectGoal(subject: String, periodCode: String?) {
    val work = sessionStore.captureAccountWork(allowOffline = true)
    sessionStore.commitAccountWork(work) {
    val session = work.session
    subjectGoalDao.delete(session.studentId, subject, periodCode)
    userLocalSync.onSubjectGoalDeleted(session.studentId, subject, periodCode)
    }
  }

  override fun observeStats(): Flow<StatsSnapshot> {
    return combine(observeGrades(), observeAbsences(), observeAgenda()) { grades, absences, agenda ->
      buildStats(grades, absences, agenda)
    }.flowOn(Dispatchers.Default)
  }

  override suspend fun refreshStats(force: Boolean): Result<StatsSnapshot> = runCatching {
    syncCoordinator.refreshSections(force = force, sections = StatsRefreshSections)
    observeStats().firstValue()
  }

  override fun observeAgenda(): Flow<List<AgendaItem>> {
    return combine(
      observeDbAgenda(),
      observeHomeworks(),
      observeSelectedSchoolYear(),
      customEventDao.observeAll().map { entities ->
        entities.map { json.decodeFromString<CustomEvent>(it.payload) }
      },
      observeAgendaCategoryOverrides(),
    ) { agenda, homeworks, schoolYear, customEvents, categoryOverrides ->
      mergedAgenda(agenda, homeworks, schoolYear, customEvents, categoryOverrides)
    }.flowOn(Dispatchers.Default)
  }

  private fun mergedAgenda(
    agenda: List<AgendaItem>,
    homeworks: List<Homework>,
    schoolYear: SchoolYearRef,
    customEvents: List<CustomEvent>,
    categoryOverrides: List<AgendaCategoryOverrideEntity>,
  ): List<AgendaItem> {
    val merged = mergeHomeworksIntoAgenda(agenda, homeworks) + customEvents.filter { event ->
      isInSchoolYear(event.date, schoolYear)
    }.map { event ->
      AgendaItem(
        id = event.id,
        title = event.title,
        subtitle = event.subject,
        date = event.date,
        time = event.time,
        detail = event.description,
        subject = event.subject,
        category = event.category,
        sharePayload = "${event.title} - ${event.date} ${event.time.orEmpty()}",
        createdAt = event.createdAt,
      )
    }
    return applyAgendaCategoryOverrides(merged, categoryOverrides)
      .sortedBy { "${it.date}-${it.time.orEmpty()}" }

  }

  private fun observeAgendaCategoryOverrides(): Flow<List<AgendaCategoryOverrideEntity>> {
    return combine(sessionStore.session, schoolYearStore.observeSelectedSchoolYear()) { session, schoolYear ->
      session to schoolYear
    }.flatMapLatest { (session, schoolYear) ->
      val studentId = session?.studentId ?: return@flatMapLatest flowOf(emptyList())
      agendaCategoryOverrideDao.observeByYear(studentId, schoolYear.id)
    }
  }

  private fun observeDbAgenda(): Flow<List<AgendaItem>> {
    return combine(
      sessionStore.session,
      schoolYearStore.observeSelectedSchoolYear(),
    ) { session, schoolYear ->
      session to schoolYear
    }.flatMapLatest { (session, schoolYear) ->
      val studentId = session?.studentId ?: return@flatMapLatest flowOf(emptyList<AgendaItem>())
      combine(
        agendaDao.observeByYear(studentId, schoolYear.id),
        changeHistoryDao.observeByYearAndKind(studentId, schoolYear.id, HistoryKindAgenda),
      ) { entities, history ->
        val historyByItemId = history
          .mapNotNull { entity -> entity.toAgendaItemVersion(json)?.let { version -> entity.itemId to (entity to version) } }
          .groupBy({ it.first }, { it.second })
          .mapValues { (_, versions) -> versions.sortedByDescending { it.first.recordedAtEpochMillis } }
        entities.map { entity ->
          val current: Pair<ChangeHistoryEntity?, AgendaItemVersion> = null to entity.toAgendaItemVersion(0L)
          entity.toAgendaItem(
            history = meaningfulVersionChain(current, historyByItemId[entity.id].orEmpty()) { older, newer ->
              older.second.fieldChangesTo(
                newer.second,
                includeOneSidedText = older.first?.wasRecordedAfterFirstSeen(entity.firstSeenAtMs) ?: true,
              ).isNotEmpty()
            }.map { (_, version) -> version },
            fallbackCreatedAt = entity.firstSeenAtMs?.let(::epochMillisToCreatedAt),
          )
        }
      }.flowOn(Dispatchers.Default)
    }
  }

  override fun observeCustomEvents(): Flow<List<CustomEvent>> = customEventDao.observeAll().map { entities ->
    entities.map { entity ->
      val decoded = json.decodeFromString<CustomEvent>(entity.payload)
      decoded.copy(createdAt = decoded.createdAt ?: entity.createdAt)
    }
  }.flowOn(Dispatchers.Default)

  override suspend fun addCustomEvent(event: CustomEvent) = persistCustomEvent(event, null)

  override suspend fun addScopedCustomEvent(event: CustomEvent, expectedAuthenticationEpoch: Long, expectedDataEpoch: Long?) {
    persistCustomEvent(event, expectedAuthenticationEpoch, expectedDataEpoch)
  }

  private suspend fun persistCustomEvent(event: CustomEvent, expectedAuthenticationEpoch: Long?, expectedDataEpoch: Long? = null): CustomEvent? {
    val work = sessionStore.captureAccountWork(allowOffline = true, expectedAuthenticationEpoch = expectedAuthenticationEpoch)
    return sessionStore.commitAccountWork(work) {
    require(expectedDataEpoch == null || work.lease.epoch == expectedDataEpoch) { "account_changed" }
    val existing = customEventDao.getById(event.id)
    if (existing != null && event.id.startsWith("communication-agenda:")) {
      return@commitAccountWork json.decodeFromString<CustomEvent>(existing.payload)
    }
    if (existing != null && event.id.startsWith("cv-event:")) {
      val saved = json.decodeFromString<CustomEvent>(existing.payload)
      require(saved.copy(createdAt = null) == event.copy(createdAt = null)) { "operation_id_conflict" }
      return@commitAccountWork null
    }
    val createdAt = event.createdAt ?: java.time.LocalDateTime.now().toString().take(16)
    val persisted = event.copy(createdAt = createdAt)
    customEventDao.upsert(
      CustomEventEntity(
        id = persisted.id,
        payload = json.encodeToString(persisted),
        date = persisted.date,
        time = persisted.time,
        createdAt = createdAt,
      ),
    )
    notifyExternalDashboardInvalidators()
    userLocalSync.onCustomEventSaved(work.session.studentId, persisted)
    null
    }
  }

  /**
   * Sovrascrive un evento esistente. Non passa da [persistCustomEvent]: quello tratta gli id
   * `cv-event:` come operazioni idempotenti di Aria e rifiuta un contenuto diverso
   * (`operation_id_conflict`), mentre qui il contenuto diverso e' proprio la modifica voluta.
   * La data di creazione resta quella dell'evento salvato.
   */
  override suspend fun updateCustomEvent(event: CustomEvent) {
    val work = sessionStore.captureAccountWork(allowOffline = true)
    sessionStore.commitAccountWork(work) {
    val existing = customEventDao.getById(event.id)
    val savedCreatedAt = existing?.let { entity ->
      runCatching { json.decodeFromString<CustomEvent>(entity.payload).createdAt }.getOrNull() ?: entity.createdAt
    }
    val createdAt = savedCreatedAt ?: event.createdAt ?: java.time.LocalDateTime.now().toString().take(16)
    val persisted = event.copy(createdAt = createdAt)
    customEventDao.upsert(
      CustomEventEntity(
        id = persisted.id,
        payload = json.encodeToString(persisted),
        date = persisted.date,
        time = persisted.time,
        createdAt = createdAt,
      ),
    )
    userLocalSync.onCustomEventSaved(work.session.studentId, persisted)
    }
    notifyExternalDashboardInvalidators()
  }

  override suspend fun removeCustomEvent(id: String) {
    val work = sessionStore.captureAccountWork(allowOffline = true)
    sessionStore.commitAccountWork(work) {
    customEventDao.deleteById(id)
    userLocalSync.onCustomEventDeleted(work.session.studentId, id)
    }
    notifyExternalDashboardInvalidators()
  }

  override fun beginCategoryEdit(item: AgendaItem): AgendaCategoryEdit? =
    currentDashboardScope()?.let { AgendaCategoryEdit(checkNotNull(it.studentId), it.schoolYear.id, item) }

  override suspend fun setCategoryOverride(edit: AgendaCategoryEdit, category: AgendaCategory): Boolean {
    val work = runSyncCatching { sessionStore.captureAccountWork(allowOffline = true) }.getOrNull() ?: return false
    var saved = false
    try {
      sessionStore.commitAccountWork(work) {
        require(category in UserSelectableAgendaCategories) { "Unsupported agenda category override: $category" }
        val session = work.session
        val schoolYear = schoolYearStore.selectedSchoolYear()
        val itemId = edit.item.id
        if (session.studentId != edit.studentId || schoolYear.id != edit.schoolYearId ||
          observeAgenda().first().singleOrNull { it.id == itemId } != edit.item
        ) return@commitAccountWork
        agendaCategoryOverrideDao.upsert(
          AgendaCategoryOverrideEntity(session.studentId, schoolYear.id, itemId, category.name, System.currentTimeMillis()),
        )
        saved = true
        userLocalSync.onAgendaCategoryOverrideSaved(session.studentId, schoolYear.id, itemId, category)
      }
    } finally {
      // La schermata può chiudersi appena salvata la scelta. Il ricalcolo riprende il blocco da sé.
      if (saved) withContext(kotlinx.coroutines.NonCancellable) {
        runSyncCatching { reminderRefresher.refreshFromCache() }
        notifyExternalDashboardInvalidators()
      }
    }
    return saved
  }

  override suspend fun refreshAgenda(force: Boolean): Result<List<AgendaItem>> = runCatching {
    syncCoordinator.refreshSections(force = force, sections = AgendaRefreshSections)
    runCatching { reminderRefresher.refreshFromCache() }
    observeAgenda().firstValue()
  }

  private fun observeSchoolScope() = combine(
    sessionStore.session.map { it?.studentId },
    schoolYearStore.observeSelectedSchoolYear(),
    ::DashboardScope,
  ).distinctUntilChanged()

  override fun observeLessons(): Flow<List<Lesson>> = observeSchoolScope()
    .flatMapLatest { (student, year) -> observeLessons(student, year) }
    .flowOn(Dispatchers.Default)

  /** Lezioni e ripiego dall'Agenda devono essere dello stesso anno anche durante un cambio. */
  private fun observeLessons(student: String?, year: SchoolYearRef): Flow<List<Lesson>> {
    if (student == null) return flowOf(emptyList())
    val lessons = snapshotCacheDao.observeByKey(yearScopedCacheKey(student, LessonsSection, year)).map { row ->
      row?.let { runCatching { json.decodeFromString<List<Lesson>>(it.payload) }.getOrNull() }.orEmpty()
    }
    return combine(lessons, agendaDao.observeByYear(student, year.id)) { rows, agenda ->
      buildLessonsWithFallback(rows, agenda.map { it.toAgendaItem() })
    }
  }

  /**
   * Le lezioni e l'orario di Home e widget: quello ricavato dalle lezioni di adesso, con le correzioni fatte a mano. Quello
   * salvato puo' essere rimasto indietro e avere un'ora in meno; serve solo finche' non c'e' una lezione da cui ricavarlo.
   * Se non si legge, la Home si apre lo stesso, senza le correzioni. Non dice di chi e': senza accesso non vale, o dopo
   * «Disconnetti» resterebbero le ore di chi e' uscito.
   */
  private fun observeLessonsWithTimetable(scope: DashboardScope): Flow<Pair<List<Lesson>, TimetableTemplate>> =
    combine(
      observeLessons(scope.studentId, scope.schoolYear),
      if (scope.studentId == null) flowOf(TimetableTemplate())
      else timetableTemplateStore.observeTemplate(scope.schoolYear.id).catch { emit(TimetableTemplate()) },
    ) { lessons, stored ->
      val learned = predictiveTimetableUseCase.generateTimetableTemplate(lessons)
      if (stored.manualOverrides.isEmpty()) return@combine lessons to learned
      lessons to learned.copy(
        slots = learned.slots.ifEmpty { stored.slots },
        manualOverrides = stored.manualOverrides,
      ).withOverridesBesideNewLessons(lessons)
    }

  override fun observeTimetableTemplate(): Flow<TimetableTemplate> = observeSchoolScope()
    .flatMapLatest { (student, year) ->
      combine(timetableTemplateStore.observeTemplate(year.id), observeLessons(student, year)) { stored, lessons ->
        // Ricalcola solo al primo avvio, quando non c'è ancora un orario salvato.
        val base = if (stored.slots.isEmpty() && lessons.isNotEmpty()) {
          predictiveTimetableUseCase.generateTimetableTemplate(lessons)
        } else stored
        base.copy(manualOverrides = stored.manualOverrides, sourceSchoolYear = year).withOverridesApplied()
      }
    }.flowOn(Dispatchers.Default)

  /** Solo i periodi e le voci dell'agenda, senza le versioni di prima ne' i compiti: la Home lo usa insieme a tutto il resto. */
  override fun observeSchoolCalendar(): Flow<SchoolCalendar> =
    combine(sessionStore.session.map { it?.studentId }, schoolYearStore.observeSelectedSchoolYear(), ::Pair)
      .distinctUntilChanged()
      .flatMapLatest { (studentId, schoolYear) ->
        if (studentId == null) return@flatMapLatest flowOf(SchoolCalendar())
        combine(
          observePeriods(),
          agendaDao.observeByYear(studentId, schoolYear.id),
          observeCustomEvents(),
          agendaCategoryOverrideDao.observeByYear(studentId, schoolYear.id),
        ) { periods, rows, customEvents, overrides ->
          SchoolCalendar.of(periods, mergedAgenda(rows.map { it.toAgendaItem() }, emptyList(), schoolYear, customEvents, overrides))
        }
      }
      .distinctUntilChanged()
      .flowOn(Dispatchers.Default)

  override suspend fun saveSlotOverride(fingerprint: String, slot: TemplateSlot) = changeSlot(fingerprint, slot)

  override suspend fun deleteSlotOverride(fingerprint: String) = changeSlot(fingerprint, null)

  private suspend fun changeSlot(fingerprint: String, slot: TemplateSlot?) {
    val work = sessionStore.captureAccountWork(allowOffline = true)
    val yearId = fingerprint.substringBefore('/', "").ifEmpty { schoolYearStore.observeSelectedSchoolYear().first().id }
    val key = fingerprint.substringAfter('/')
    sessionStore.commitAccountWork(work) {
      checkTimetableYear(yearId)
      if (slot == null) {
        timetableTemplateStore.deleteOverride(yearId, key)
        userLocalSync.onTimetableOverrideDeleted(work.session.studentId, yearId, key)
      } else {
        timetableTemplateStore.writeOverride(yearId, key, slot)
        userLocalSync.onTimetableOverrideSaved(work.session.studentId, yearId, key, slot)
      }
    }
    notifyExternalDashboardInvalidators()
  }

  private suspend fun checkTimetableYear(yearId: String) {
    check(schoolYearStore.observeSelectedSchoolYear().first().id == yearId) {
      "L’anno scolastico è cambiato. Riapri l’orario e riprova."
    }
  }

  // La manutenzione controlla la scadenza dell'anno corrente, anche con un archivio aperto.
  override suspend fun regenerateTimetableTemplate(): Result<TimetableTemplate> =
    regenerateTimetableTemplate(schoolYearStore.currentSchoolYearRef())

  override suspend fun regenerateTimetableTemplate(year: SchoolYearRef): Result<TimetableTemplate> = runCatching {
    val work = sessionStore.captureAccountWork(allowOffline = true)
    val lessons = observeLessons(work.session.studentId, year).flowOn(Dispatchers.Default).first()
    val computed = predictiveTimetableUseCase.generateTimetableTemplate(lessons)
    val saved = sessionStore.commitAccountWork(work) {
      checkTimetableYear(year.id)
      timetableTemplateStore.writeTemplate(year.id, computed)
    }
    saved.copy(sourceSchoolYear = year).withOverridesApplied()
  }

  override suspend fun refreshLessons(force: Boolean): Result<List<Lesson>> = runCatching {
    // Pull-to-refresh: solo fetch dei dati, niente ricalcolo del template (è oneroso e va in background).
    syncCoordinator.refreshSections(force = force, sections = LessonsRefreshSections)
    observeLessons().firstValue()
  }

  /** Lettura locale a identità fissa. Il selettore degli anni passati non cambia il polso. */
  fun observeWearData(student: String, year: SchoolYearRef): Flow<WearSchoolData> {
    val agenda = agendaDao.observeByYear(student, year.id).map { rows -> rows.map { it.toAgendaItem() } }
    val tasks = combine(
      agenda,
      cachedForWear(student, year, HomeworkSection, emptyList<Homework>()),
      homeworkCompletionDao.observeForScope(student, year.id),
      observeCustomEvents(),
      agendaCategoryOverrideDao.observeByYear(student, year.id),
    ) { items, raw, completions, custom, overrides ->
      val homework = applyHomeworkCompletions(raw, completions)
      WearSchoolData(
        agenda = mergedAgenda(items, homework, year, custom, overrides),
        homeworks = homework,
        lastCompletedId = completions.filter { it.done }.maxByOrNull { it.updatedAtEpochMillis }?.homeworkId,
      )
    }
    val academic = combine(
      cachedForWear(student, year, LessonsSection, emptyList<Lesson>()),
      timetableTemplateStore.observeTemplate(year.id),
      gradeDao.observeByYear(student, year.id),
      cachedForWear(student, year, PeriodsSection, emptyList<Period>()),
    ) { lessons, template, grades, periods ->
      WearSchoolData(lessons = lessons, timetable = template, grades = grades.map { it.toGrade() }, periods = periods)
    }
    return combine(
      academic, tasks, communicationDao.observeByYear(student, year.id),
      cachedForWear(student, year, NotesSection, emptyList<Note>()),
      absenceDao.observeByYear(student, year.id),
    ) { school, work, communications, notes, absences ->
      school.copy(
        homeworks = work.homeworks, agenda = work.agenda, lastCompletedId = work.lastCompletedId,
        communications = communications.map { it.toCommunication(json) }, notes = notes,
        toJustify = absences.map { it.toAbsenceRecord() }.toJustifyCount(),
      )
    }.flowOn(Dispatchers.Default)
  }

  private inline fun <reified T> cachedForWear(student: String, year: SchoolYearRef, key: String, default: T): Flow<T> =
    snapshotCacheDao.observeByKey(yearScopedCacheKey(student, key, year)).map { row ->
      row?.let { json.decodeFromString<T>(it.payload) } ?: default
    }

  /** La verifica dell'ambito e la scrittura passano dallo stesso blocco del cambio di account. */
  internal suspend fun saveWearHomework(
    change: WearHomeworkChange, eventId: String, done: Boolean,
    transaction: suspend (suspend () -> WearWrite) -> WearWrite,
  ): Boolean {
    val work = sessionStore.captureAccountWork(allowOffline = true)
    var applied = false
    val accepted = sessionStore.commitAccountWork(work) {
      val student = work.session.studentId
      val year = schoolYearStore.currentSchoolYearRef()
      val id = change.homeworkId
      val result = transaction {
        if (change.scope != WearScope(student, year.id) || year != schoolYearStore.currentSchoolYearRef()) {
          return@transaction WearWrite.Refused
        }
        // Una riga per compito, nella stessa transazione Room della spunta. Anche un riavvio
        // fra commit e ricevuta conserva l'ordine e riconosce la riconsegna.
        val key = yearScopedCacheKey(student, "wear-event:$id", year)
        val previous = snapshotCacheDao.getByKey(key)
        val revision = change.revision.coerceAtMost(System.currentTimeMillis() + WearClockToleranceMillis)
        when {
          previous?.payload == eventId -> WearWrite.Repeated
          previous != null && previous.updatedAtEpochMillis >= revision -> WearWrite.Refused
          else -> {
            val local = homeworkCompletionDao.getOne(student, year.id, id)
            if (local != null && revision < local.updatedAtEpochMillis - WearClockToleranceMillis) {
              return@transaction WearWrite.Refused
            }
            val raw = snapshotCacheDao.getByKey(yearScopedCacheKey(student, HomeworkSection, year))
            val exists = raw != null && json.decodeFromString<List<Homework>>(raw.payload).any { it.id == id }
            if (!exists) return@transaction WearWrite.Refused
            // L'ora della riconnessione falserebbe il confronto con le altre scelte ancora in coda.
            homeworkCompletionDao.upsert(HomeworkCompletionEntity(student, year.id, id, done, revision))
            snapshotCacheDao.upsert(SnapshotCacheEntity(key, eventId, revision))
            WearWrite.Applied
          }
        }
      }
      if (result == WearWrite.Applied) {
        applied = true
        userLocalSync.onHomeworkCompletionSaved(student, year.id, id, done)
      }
      result != WearWrite.Refused
    }
    if (applied) {
      runCatching { reminderRefresher.refreshFromCache() }
      notifyExternalDashboardInvalidators()
    }
    return accepted
  }

  override fun observeHomeworks(): Flow<List<Homework>> {
    return combine(
      observeYearScopedValue(HomeworkSection, emptyList<Homework>()),
      observeDbAgenda(),
      observeHomeworkHistory(),
      observeHomeworkCompletions(),
    ) { homeworks, agenda, homeworkHistory, completions ->
      // La spunta locale «Fatto» / «Da fare» vince sul registro: da qui si propaga da sola ad
      // Agenda (mergeHomeworksIntoAgenda), Home (upcomingOpenAgendaItems), Hub «Altro» e widget.
      applyHomeworkCompletions(enrichHomeworksFromAgenda(homeworks, agenda, homeworkHistory), completions)
    }.flowOn(Dispatchers.Default)
  }

  /** Le spunte locali dei compiti dello studente e dell'anno selezionati. */
  private fun observeHomeworkCompletions(): Flow<List<HomeworkCompletionEntity>> {
    return combine(sessionStore.session, schoolYearStore.observeSelectedSchoolYear()) { session, schoolYear ->
      session to schoolYear
    }.flatMapLatest { (session, schoolYear) ->
      val studentId = session?.studentId?.takeIf(String::isNotBlank) ?: return@flatMapLatest flowOf(emptyList())
      homeworkCompletionDao.observeForScope(studentId, schoolYear.id)
    }
  }

  override suspend fun setHomeworkDone(homeworkId: String, done: Boolean) {
    require(homeworkId.isNotBlank()) { "homework_id_required" }
    val work = sessionStore.captureAccountWork(allowOffline = true)
    sessionStore.commitAccountWork(work) {
    val session = work.session
    val schoolYear = schoolYearStore.selectedSchoolYear()
    homeworkCompletionDao.upsert(
      HomeworkCompletionEntity(
        studentId = session.studentId,
        schoolYearId = schoolYear.id,
        homeworkId = homeworkId,
        done = done,
        updatedAtEpochMillis = System.currentTimeMillis(),
      ),
    )
    userLocalSync.onHomeworkCompletionSaved(session.studentId, schoolYear.id, homeworkId, done)
    }
    // Anche il promemoria della sera segue la scelta appena fatta.
    runCatching { reminderRefresher.refreshFromCache() }
    notifyExternalDashboardInvalidators()
  }

  /** Le versioni precedenti dei compiti della sezione Compiti, per id, dalla piu' recente. */
  private fun observeHomeworkHistory(): Flow<Map<String, List<AgendaItemVersion>>> {
    return combine(
      sessionStore.session,
      schoolYearStore.observeSelectedSchoolYear(),
    ) { session, schoolYear ->
      session to schoolYear
    }.flatMapLatest { (session, schoolYear) ->
      val studentId = session?.studentId ?: return@flatMapLatest flowOf(emptyMap())
      changeHistoryDao.observeByYearAndKind(studentId, schoolYear.id, HistoryKindHomework).map { entries ->
        entries
          .mapNotNull { entity -> entity.toAgendaItemVersion(json)?.let { version -> entity.itemId to version } }
          .groupBy({ it.first }, { it.second })
          .mapValues { (_, versions) -> versions.sortedByDescending(AgendaItemVersion::recordedAtEpochMillis) }
      }
    }
  }

  override suspend fun refreshHomeworks(force: Boolean): Result<List<Homework>> = runCatching {
    syncCoordinator.refreshHomeworks(force).also {
      runCatching { reminderRefresher.refreshFromCache() }
    }
  }

  override suspend fun getHomeworkDetail(id: String): Result<HomeworkDetail> = runCatching {
    val homework = observeHomeworks().firstValue().firstOrNull { it.id == id }
      ?: syncCoordinator.refreshHomeworks(force = false).firstOrNull { it.id == id }
      ?: error("Compito non trovato.")
    HomeworkDetail(
      homework = homework,
      fullText = listOfNotNull(homework.description, homework.notes).joinToString("\n\n").ifBlank { homework.description },
      assignedDate = homework.assignedDate ?: homework.createdAt,
      teacher = homework.teacher,
      capability = capabilityResolver.observeCapability(RegistroFeature.HOMEWORKS).first(),
    )
  }

  override suspend fun submitHomework(submission: HomeworkSubmission): Result<HomeworkSubmissionReceipt> =
    syncCoordinator.submitHomework(submission).also { result ->
      if (result.isSuccess) runCatching { reminderRefresher.refreshFromCache() }
    }

  override suspend fun queueAttachmentDownload(attachment: RemoteAttachment): Result<Long> = queueDownload(attachment)

  override fun observeCommunications(): Flow<List<Communication>> {
    return combine(
      sessionStore.session,
      schoolYearStore.observeSelectedSchoolYear(),
    ) { session, schoolYear ->
      session to schoolYear
    }.flatMapLatest { (session, schoolYear) ->
      val studentId = session?.studentId ?: return@flatMapLatest flowOf(emptyList<Communication>())
      communicationDao.observeByYear(studentId, schoolYear.id).map { entities ->
        entities.map { entity -> entity.toCommunication(json) }
      }.flowOn(Dispatchers.Default)
    }
  }

  override fun observeNotes(): Flow<List<Note>> = observeYearScopedValue(NotesSection, emptyList())
  override suspend fun refreshCommunications(force: Boolean): Result<List<Communication>> = runCatching {
    syncCoordinator.refreshSections(force = force, sections = CommunicationsRefreshSections)
    observeCommunications().firstValue()
  }

  override suspend fun markAllAsRead(): Result<Unit> = runCatching {
    val work = sessionStore.captureAccountWork()
    withAccountWork(work) {
      try {
        syncCoordinator.markAllCommunicationsReadRemotely().getOrThrow()
      } finally {
        withContext(kotlinx.coroutines.NonCancellable) {
          sessionStore.commitAccountWork(work) { notifyExternalDashboardInvalidators() }
        }
      }
    }
  }

  override suspend fun markCommunicationRead(id: String): Result<Unit> = markCommunicationsRead(setOf(id))

  override suspend fun markCommunicationsRead(ids: Set<String>): Result<Unit> = runCatching {
    val work = sessionStore.captureAccountWork(allowOffline = true)
    withAccountWork(work) {
      val studentId = work.session.studentId
      val yearId = schoolYearStore.observeSelectedSchoolYear().first().id
      val chosen = ids.map { id ->
        communicationDao.getById(studentId, yearId, id)
          ?: error("La bacheca è cambiata. Seleziona di nuovo le comunicazioni.")
      }.filterNot { it.read }
      try {
        syncCoordinator.markCommunicationsReadRemotely(chosen).getOrThrow()
      } finally {
        // Anche se il registro si ferma a meta' o si lascia la Bacheca, quelle gia' segnate cambiano il numero del widget.
        withContext(kotlinx.coroutines.NonCancellable) {
          sessionStore.commitAccountWork(work) { notifyExternalDashboardInvalidators() }
        }
      }
    }
  }

  override suspend fun getCommunicationDetail(pubId: String, evtCode: String): Result<CommunicationDetail> {
    return syncCoordinator.getCommunicationDetail(pubId, evtCode).onSuccess {
      notifyExternalDashboardInvalidators()
    }
  }

  override suspend fun getNoteDetail(id: String, categoryCode: String): Result<NoteDetail> {
    return syncCoordinator.getNoteDetail(id, categoryCode)
  }

  override suspend fun queueDownload(attachment: RemoteAttachment): Result<Long> = runCatching {
    require(!attachment.url.isNullOrBlank()) { "Nessun URL disponibile per l'allegato." }
    queueDownloadInternal(attachment.url!!, attachment.name, attachment.mimeType)
  }

  /**
   * Unica pipeline di download + cache privata per studente degli allegati: implementa insieme
   * `CommunicationsRepository.resolveAttachmentLocalPath` e `HomeworkRepository.resolveAttachmentLocalPath`,
   * cosi' gli allegati dei compiti riusano autenticazione, `attachment_cache` e pulizia al logout della Bacheca.
   */
  override suspend fun resolveAttachmentLocalPath(attachment: RemoteAttachment): Result<String> = runCatching {
    require(!attachment.url.isNullOrBlank()) { "Nessun URL disponibile per l'allegato." }
    val work = sessionStore.captureAccountWork(allowOffline = true)
    withContext(Dispatchers.IO) { withAccountWork(work) {
      val studentId = work.session.studentId
      val originalUrl = attachment.url!!
      val url = normalizeNoticeboardAttachmentUrl(originalUrl)
      val urlKey = "$studentId::${url.trim()}".take(250)
      val thirtyDaysMs = 30L * 24 * 60 * 60 * 1000
      val cacheDir = java.io.File(context.filesDir, "attachment_cache/${privateAccountPathPart(studentId)}")
      val cached = attachmentCacheDao.getByUrlKey(urlKey)
      if (cached != null) {
        val file = java.io.File(cached.localPath)
        val owned = file.canonicalFile.parentFile == cacheDir.canonicalFile
        if (owned && file.exists() && System.currentTimeMillis() - cached.lastAccessedMs < thirtyDaysMs) {
          return@withAccountWork sessionStore.commitAccountWork(work) {
            attachmentCacheDao.upsert(cached.copy(lastAccessedMs = System.currentTimeMillis()))
            cleanupExpiredAttachmentsAdmitted(work, cacheDir, thirtyDaysMs)
            cached.localPath
          }
        }
        sessionStore.commitAccountWork(work) {
          if (owned) file.delete()
          attachmentCacheDao.deleteByUrlKey(urlKey)
        }
      }
      var downloadedFromUrl = url
      var lastFailure: Throwable? = null
      val safeBase = sanitizeFileName(attachment.name.ifBlank { "allegato" })
      val hashSuffix = url.hashCode().let { if (it < 0) "m${-it}" else "$it" }
      val dot = safeBase.lastIndexOf('.')
      val fileName = if (dot > 0) "${safeBase.substring(0, dot)}_$hashSuffix${safeBase.substring(dot)}" else "${safeBase}_$hashSuffix"
      val stagingDir = java.io.File(context.cacheDir, "attachment_download_staging").apply { mkdirs() }
      val tempFile = java.io.File.createTempFile("att-", ".part", stagingDir)
      var downloaded = false
      try {
        for (candidateUrl in noticeboardAttachmentDownloadCandidates(originalUrl)) {
          try {
            syncCoordinator.downloadAttachmentToFile(candidateUrl, tempFile)
            downloadedFromUrl = candidateUrl
            downloaded = true
            break
          } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
          } catch (error: Exception) {
            tempFile.delete()
            lastFailure = error
          }
        }
        if (!downloaded) {
          throw lastFailure ?: IllegalStateException("Download allegato non riuscito.")
        }
        sessionStore.commitAccountWork(work) {
          cacheDir.mkdirs()
          val file = java.io.File(cacheDir, fileName)
          var publishedToTarget = false
          try {
            val movedAtomically = runCatching {
              java.nio.file.Files.move(
                tempFile.toPath(),
                file.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                java.nio.file.StandardCopyOption.ATOMIC_MOVE,
              )
              true
            }.getOrDefault(false)
            if (movedAtomically) {
              publishedToTarget = true
            } else {
              // Se staging e destinazione sono su mount diversi, copia prima in un file temporaneo
              // nella stessa directory finale e pubblica poi con rename/move atomico: mai un file
              // parziale esposto al percorso definitivo.
              val stagedInTarget = java.io.File.createTempFile(".att-", ".part", cacheDir)
              try {
                tempFile.copyTo(stagedInTarget, overwrite = true)
                try {
                  java.nio.file.Files.move(
                    stagedInTarget.toPath(),
                    file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                    java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                  )
                } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                  java.nio.file.Files.move(
                    stagedInTarget.toPath(),
                    file.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING,
                  )
                }
                publishedToTarget = true
                tempFile.delete()
              } finally {
                stagedInTarget.delete()
              }
            }
            val now = System.currentTimeMillis()
            attachmentCacheDao.upsert(AttachmentCacheEntity(
              urlKey = urlKey, sourceUrl = downloadedFromUrl, localPath = file.absolutePath,
              fileName = fileName, mimeType = attachment.mimeType, downloadedAtMs = now, lastAccessedMs = now,
            ))
            cleanupExpiredAttachmentsAdmitted(work, cacheDir, thirtyDaysMs)
            file.absolutePath
          } catch (error: Throwable) {
            // Non eliminare mai un file definitivo gia' pubblicato da una richiesta concorrente
            // o gia' indicizzato in Room; la query gira in NonCancellable e in caso di errore DB
            // conserva il file in sicurezza.
            if (publishedToTarget) {
              val lookup = withContext(kotlinx.coroutines.NonCancellable) {
                runCatching { attachmentCacheDao.getByUrlKey(urlKey) }
              }
              if (lookup.isSuccess && lookup.getOrNull()?.localPath != file.absolutePath) {
                file.delete()
              }
            }
            throw error
          }
        }
      } finally {
        tempFile.delete()
      }
    } }
  }

  /** Called only while the account admission is held; never remove a different account's rows. */
  private suspend fun cleanupExpiredAttachmentsAdmitted(work: AccountWork, cacheDir: java.io.File, thirtyDaysMs: Long) {
    val cutoff = System.currentTimeMillis() - thirtyDaysMs
    val prefix = "${work.session.studentId}::"
    for (entry in attachmentCacheDao.getExpiredBefore(cutoff).filter { it.urlKey.startsWith(prefix) }) {
      val file = java.io.File(entry.localPath)
      if (file.canonicalFile.parentFile == cacheDir.canonicalFile) file.delete()
      attachmentCacheDao.deleteByUrlKey(entry.urlKey)
    }
  }

  override suspend fun acknowledgeCommunication(detail: CommunicationDetail, accept: Boolean): Result<CommunicationDetail> {
    return syncCoordinator.acknowledgeCommunication(detail, accept)
  }

  override suspend fun replyToCommunication(detail: CommunicationDetail, text: String): Result<CommunicationDetail> {
    return syncCoordinator.replyToCommunication(detail, text)
  }

  override suspend fun joinCommunication(detail: CommunicationDetail, accept: Boolean): Result<CommunicationDetail> {
    return syncCoordinator.joinCommunication(detail, accept)
  }

  override suspend fun uploadCommunicationFile(
    detail: CommunicationDetail,
    fileName: String,
    mimeType: String?,
    bytes: ByteArray,
  ): Result<CommunicationDetail> {
    return syncCoordinator.uploadCommunicationFile(detail, fileName, mimeType, bytes)
  }

  override fun observeMaterials(): Flow<List<MaterialItem>> {
    return combine(
      sessionStore.session,
      schoolYearStore.observeSelectedSchoolYear(),
    ) { session, schoolYear ->
      session to schoolYear
    }.flatMapLatest { (session, schoolYear) ->
      val studentId = session?.studentId ?: return@flatMapLatest flowOf(emptyList<MaterialItem>())
      materialDao.observeByYear(studentId, schoolYear.id).map { entities ->
        entities.map { entity ->
          MaterialItem(
            id = entity.id,
            teacherId = entity.teacherId,
            teacherName = entity.teacherName,
            folderId = entity.folderId,
            folderName = entity.folderName,
            title = entity.title,
            objectId = entity.objectId,
            objectType = entity.objectType,
            sharedAt = entity.sharedAt,
            capabilityState = json.decodeFromString(entity.capabilityState),
            attachments = json.decodeFromString(entity.attachments),
          )
        }
      }.flowOn(Dispatchers.Default)
    }
  }

  override suspend fun refreshMaterials(force: Boolean): Result<List<MaterialItem>> = runCatching {
    syncCoordinator.refreshSections(force = force, sections = MaterialsRefreshSections)
    observeMaterials().firstValue()
  }

  override fun observeMaterialsRefreshMetadata(): Flow<RepositoryRefreshMetadata> =
    observeRefreshMetadata(MaterialsSection)

  override suspend fun openAsset(item: MaterialItem): Result<MaterialAsset> = runCatching {
    syncCoordinator.openMaterial(item).getOrThrow().also { asset ->
      require(!asset.contentUri.isNullOrBlank()) { "Il materiale non è stato salvato nella cache privata." }
    }
  }

  override suspend fun queueDownload(item: MaterialItem): Result<MaterialAsset> = openAsset(item)

  override fun observeDocuments(): Flow<List<DocumentItem>> {
    return combine(
      sessionStore.session,
      schoolYearStore.observeSelectedSchoolYear(),
    ) { session, schoolYear ->
      session to schoolYear
    }.flatMapLatest { (session, schoolYear) ->
      val studentId = session?.studentId ?: return@flatMapLatest flowOf(emptyList<DocumentItem>())
      documentDao.observeByYear(studentId, schoolYear.id).map { entities ->
        entities.map { entity ->
          DocumentItem(
            id = entity.id,
            title = entity.title,
            detail = entity.detail,
            kind = runCatching { DocumentKind.valueOf(entity.kind) }.getOrDefault(DocumentKind.DOCUMENT),
            remoteHash = entity.remoteHash,
            restReadUrl = entity.restReadUrl,
            portalViewUrl = entity.portalViewUrl,
            portalConfirmUrl = entity.portalConfirmUrl,
            viewUrl = entity.viewUrl,
            confirmUrl = entity.confirmUrl,
            capabilityState = json.decodeFromString(entity.capabilityState),
          )
        }
      }.flowOn(Dispatchers.Default)
    }
  }

  override fun observeSchoolbooks(): Flow<List<SchoolbookCourse>> = observeYearScopedValue(SchoolbooksSection, emptyList())
  override fun observeDocumentsRefreshMetadata(): Flow<RepositoryRefreshMetadata> =
    observeRefreshMetadata(DocumentsSection)
  override fun observeSchoolbooksRefreshMetadata(): Flow<RepositoryRefreshMetadata> =
    observeRefreshMetadata(SchoolbooksSection)

  override suspend fun refreshDocuments(force: Boolean): Result<List<DocumentItem>> = runCatching {
    syncCoordinator.refreshSections(force = force, sections = DocumentsRefreshSections)
    observeDocuments().firstValue()
  }

  override suspend fun openDocument(document: DocumentItem): Result<DocumentAsset> = syncCoordinator.openDocument(document)

  override suspend fun queueDownload(document: DocumentItem): Result<DocumentAsset> = openDocument(document)

  override fun observeAbsences(): Flow<List<AbsenceRecord>> {
    return combine(
      sessionStore.session,
      schoolYearStore.observeSelectedSchoolYear(),
    ) { session, schoolYear ->
      session to schoolYear
    }.flatMapLatest { (session, schoolYear) ->
      val studentId = session?.studentId ?: return@flatMapLatest flowOf(emptyList<AbsenceRecord>())
      combine(absenceDao.observeByYear(studentId, schoolYear.id), syncCoordinator.attempts) { entities, attempts ->
        entities.map {
          it.toAbsenceRecord().copy(source = studentId to schoolYear.id, check = attempts[Triple(studentId, schoolYear.id, it.id)]?.state)
        }
      }.flowOn(Dispatchers.Default)
    }
  }
  override suspend fun refreshAbsences(force: Boolean): Result<List<AbsenceRecord>> {
    return syncCoordinator.refreshAbsences(force)
  }

  override suspend fun justifyAbsence(record: AbsenceRecord, reason: String?, request: AbsenceJustificationRequest) =
    syncCoordinator.justifyAbsence(record, reason, request)

  override fun observeSelectedSchoolYear(): Flow<SchoolYearRef> = schoolYearStore.observeSelectedSchoolYear()
  override fun observeAvailableSchoolYears(): Flow<List<SchoolYearRef>> = schoolYearStore.observeAvailableSchoolYears()
  override fun observeFallbackEvents(): Flow<SchoolYearFallbackEvent> = schoolYearStore.observeFallbackEvents()
  override suspend fun selectSchoolYear(year: SchoolYearRef) {
    val work = sessionStore.captureAccountWork(allowOffline = true)
    withAccountWork(work) {
      sessionStore.commitAccountWork(work) { schoolYearStore.selectSchoolYear(year) }
      try { syncCoordinator.refreshAll(force = true) }
      catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
      catch (_: Exception) { /* Cached years remain selectable while reauthentication is needed. */ }
      sessionStore.commitAccountWork(work) { notifyExternalDashboardInvalidators() }
    }
  }
  override suspend fun selectAutomaticFallback(requested: SchoolYearRef): SchoolYearFallbackEvent? {
    val work = sessionStore.captureAccountWork(allowOffline = true)
    return sessionStore.commitAccountWork(work) { schoolYearStore.selectAutomaticFallback(requested) }
  }
  override suspend fun acknowledgeFallbackEvent(id: String) {
    val work = sessionStore.captureAccountWork(allowOffline = true)
    sessionStore.commitAccountWork(work) { schoolYearStore.acknowledgeFallbackEvent(id) }
  }

  // Si calcola sempre dai dati di adesso: l'ultimo salvato può essere di prima dei voti, o di un altro anno.
  override fun observeCurrentScore(): Flow<StudentScoreSnapshot?> {
    return combine(observeStats(), observeAbsences()) { stats, absences ->
      computeStudentScore(stats, absences)
    }.flowOn(Dispatchers.Default)
  }

  override fun observeSnapshots(): Flow<List<StudentScoreSnapshot>> = studentScoreDao.observeAll().map { entries ->
    entries.map { json.decodeFromString<StudentScoreSnapshot>(it.payload) }
  }.flowOn(Dispatchers.Default)

  override suspend fun refreshStudentScore(force: Boolean): Result<StudentScoreSnapshot?> = runCatching {
    val work = sessionStore.captureAccountWork()
    withAccountWork(work) {
    syncCoordinator.refreshSections(force = force, sections = StudentScoreRefreshSections)
    val snapshot = computeStudentScore(observeStats().firstValue(), observeAbsences().firstValue()) ?: return@withAccountWork null
    val id = "score-${snapshot.computedAtEpochMillis}"
    sessionStore.commitAccountWork(work) {
      studentScoreDao.upsert(StudentScoreSnapshotEntity(id, json.encodeToString(snapshot), snapshot.computedAtEpochMillis))
    }
    snapshot
    }
  }

  override suspend fun exportCurrentPayload(): Result<String> = runCatching {
    val current = observeCurrentScore().firstValue() ?: error(NoStudentScoreMessage)
    Base64.getUrlEncoder().withoutPadding().encodeToString(json.encodeToString(current).encodeToByteArray())
  }

  override suspend fun importPayload(payload: String): Result<StudentScoreComparison> = runCatching {
    val decoded = runCatching {
      val raw = Base64.getUrlDecoder().decode(payload).decodeToString()
      json.decodeFromString<StudentScoreSnapshot>(raw)
    }.getOrElse { json.decodeFromString<StudentScoreSnapshot>(payload) }
    val current = observeCurrentScore().firstValue() ?: error(NoStudentScoreMessage)
    StudentScoreComparison(current = current, imported = decoded, difference = current.score - decoded.score)
  }

  private suspend fun queueDownloadInternal(url: String, title: String, mimeType: String?): Long {
    val work = sessionStore.captureAccountWork(allowOffline = true)
    return withContext(Dispatchers.IO) { sessionStore.commitAccountWork(work) {
    val studentId = work.session.studentId
    val accountDirectory = privateAccountPathPart(studentId)
    val request = DownloadManager.Request(url.toUri())
      .setTitle(title)
      .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
      .setMimeType(mimeType)
      .setDestinationInExternalFilesDir(
        context,
        Environment.DIRECTORY_DOWNLOADS,
        "$accountDirectory/${sanitizeFileName(title)}",
      )
    val downloadId = downloadManager.enqueue(request)
    try { downloadRecordDao.upsert(
      DownloadRecordEntity(
        id = "$studentId::$downloadId",
        sourceUrl = url,
        displayName = title,
        mimeType = mimeType,
        status = "QUEUED",
        updatedAtEpochMillis = System.currentTimeMillis(),
      ),
    )
    } catch (error: Throwable) {
      downloadManager.remove(downloadId)
      throw error
    }
    downloadId
    } }
  }

  private inline fun <reified T> observeGlobalValue(key: String, default: T): Flow<T> {
    return sessionStore.session.flatMapLatest { session ->
      val studentId = session?.studentId ?: return@flatMapLatest flowOf(default)
      snapshotCacheDao.observeByKey(studentScopedCacheKey(studentId, key)).map { entity ->
        entity?.payload?.let { runCatching { json.decodeFromString<T>(it) }.getOrDefault(default) } ?: default
      }
    }.flowOn(Dispatchers.Default)
  }

  private inline fun <reified T> observeYearScopedValue(section: String, default: T): Flow<T> {
    return combine(sessionStore.session, schoolYearStore.observeSelectedSchoolYear()) { session, schoolYear ->
      session to schoolYear
    }.flatMapLatest { (session, schoolYear) ->
      val studentId = session?.studentId ?: return@flatMapLatest flowOf(default)
      snapshotCacheDao.observeByKey(yearScopedCacheKey(studentId, section, schoolYear)).map { entity ->
        entity?.payload?.let { runCatching { json.decodeFromString<T>(it) }.getOrDefault(default) } ?: default
      }
    }.flowOn(Dispatchers.Default)
  }

  override fun observeGradesStuckSince(): Flow<Long?> = observeStuckSince(GradesSection)
  override fun observeAgendaStuckSince(): Flow<Long?> = observeStuckSince(AgendaSection)
  override fun observeCommunicationsStuckSince(): Flow<Long?> = observeStuckSince(CommunicationsSection)
  override fun observeAbsencesStuckSince(): Flow<Long?> = observeStuckSince(AbsencesSection)

  private fun observeStuckSince(section: String): Flow<Long?> {
    // Un accesso rinnovato e' dello stesso studente: ripartire a meta' di un giro toglierebbe la riga.
    return combine(sessionStore.session, schoolYearStore.observeSelectedSchoolYear()) { session, schoolYear ->
      session?.studentId to schoolYear
    }.distinctUntilChanged().flatMapLatest { (studentId, schoolYear) ->
      if (studentId == null) return@flatMapLatest flowOf(null)
      combine(ComparedSections.map { syncMetadataDao.observe(studentId, schoolYear.id, it) }) { it.filterNotNull() }
        .stuckSince(section)
    }.flowOn(Dispatchers.Default)
  }

  private fun observeRefreshMetadata(section: String): Flow<RepositoryRefreshMetadata> {
    return combine(sessionStore.session, schoolYearStore.observeSelectedSchoolYear()) { session, schoolYear ->
      session to schoolYear
    }.flatMapLatest { (session, schoolYear) ->
      val studentId = session?.studentId
        ?: return@flatMapLatest flowOf(RepositoryRefreshMetadata())
      syncMetadataDao.observe(studentId, schoolYear.id, section).map { entity ->
        RepositoryRefreshMetadata(
          lastAttemptAtEpochMillis = entity?.lastAttemptAtEpochMillis,
          lastSuccessAtEpochMillis = entity?.lastSuccessAtEpochMillis,
          refreshError = entity?.lastError,
        )
      }
    }.flowOn(Dispatchers.Default)
  }

  private fun todayIso(): String = java.time.LocalDate.now().toString()

  private fun isInSchoolYear(date: String, schoolYear: SchoolYearRef): Boolean {
    val parsed = runCatching { java.time.LocalDate.parse(date) }.getOrNull() ?: return false
    val start = java.time.LocalDate.of(schoolYear.startYear, 9, 1)
    val end = java.time.LocalDate.of(schoolYear.endYear, 8, 31)
    return !parsed.isBefore(start) && !parsed.isAfter(end)
  }

  private fun sanitizeFileName(source: String): String {
    return source.replace(Regex("[^a-zA-Z0-9._-]+"), "_").ifBlank { "download.bin" }
  }
}

private fun buildStats(grades: List<Grade>, absences: List<AbsenceRecord>, agenda: List<AgendaItem>): StatsSnapshot {
  val numericValues = grades.mapNotNull { it.averageValue() }
  val subjectSummaries = grades.groupBy { it.subject }.map { (subject, items) ->
    val values = items.mapNotNull { it.averageValue() }
    SubjectSummary(
      subject = subject,
      average = dev.antigravity.classevivaexpressive.core.domain.model.subjectGradeAverage(items),
      teacherLabel = items.firstOrNull()?.teacher.orEmpty(),
      count = items.size,
      recentValues = values.takeLast(4),
      typeBreakdown = items.groupBy { it.type }.entries.joinToString(" - ") { "${it.value.size} ${it.key}" },
    )
  }.sortedBy { it.subject }
  val timeline = grades.sortedBy { it.date }.mapNotNull { grade ->
    grade.averageValue()?.let { TimelinePoint(label = grade.subject.take(3).uppercase(), value = it) }
  }.takeLast(8)
  return StatsSnapshot(
    overallAverage = overallGradeAverage(grades),
    subjectSummaries = subjectSummaries,
    gradeDistribution = GradeDistribution(
      insufficient = numericValues.count { it < 6.0 },
      sufficient = numericValues.count { it in 6.0..<7.0 },
      good = numericValues.count { it in 7.0..<8.0 },
      veryGood = numericValues.count { it in 8.0..<9.0 },
      excellent = numericValues.count { it >= 9.0 },
    ),
    gradeTrend = timeline,
    absenceBreakdown = mapOf(
      "Assenze" to absences.count { it.type.name == "ABSENCE" },
      "Ritardi" to absences.count { it.type.name == "LATE" },
      "Uscite" to absences.count { it.type.name == "EXIT" },
    ),
    workloadBreakdown = agenda.groupingBy { it.category.name }.eachCount(),
  )
}

private data class DashboardAcademicState(
  val grades: List<Grade>,
  val agenda: List<AgendaItem>,
  val absences: List<AbsenceRecord>,
  val lessons: List<Lesson>,
  val timetable: TimetableTemplate,
  val seenGradeStates: List<SeenGradeState>,
)

private data class DashboardSchoolState(
  val communications: List<Communication>,
  val notes: List<Note>,
  val documents: List<DocumentItem>,
  val calendar: SchoolCalendar,
)

internal fun buildLessonsWithFallback(
  lessons: List<Lesson>,
  agenda: List<AgendaItem>,
): List<Lesson> {
  val agendaLessons = agenda
    .filter { it.category == AgendaCategory.LESSON }
    .map { item ->
      Lesson(
        id = "agenda-${item.id}",
        subject = item.subject ?: item.subtitle.ifBlank { item.title },
        date = item.date,
        time = item.time.orEmpty(),
        durationMinutes = 60,
        topic = item.detail ?: item.title,
        teacher = item.teacher,
        endTime = item.time?.takeIf(String::isNotBlank)?.let { start ->
          runCatching { LocalTime.parse(start).plusMinutes(60).formatTime() }.getOrNull()
        },
        isSigned = false,
      )
    }

  val commonTimes = lessons
    .mapNotNull { it.time.takeIf(::isClockTime) }
    .distinct()
    .sorted()

  val lessonsByDay = lessons.groupBy { it.date }
  val agendaLessonsByDay = agendaLessons.groupBy { it.date }
  val dates = (lessonsByDay.keys + agendaLessonsByDay.keys).sorted()

  return dates.flatMap { date ->
    val source = lessonsByDay[date] ?: agendaLessonsByDay[date].orEmpty()
    if (source.none { !it.teacher.isNullOrBlank() }) {
      emptyList()
    } else {
      assignLessonSlots(source, commonTimes, date)
    }
  }.sortedBy { "${it.date}-${it.time}" }
}

private fun assignLessonSlots(
  lessons: List<Lesson>,
  commonTimes: List<String>,
  date: String,
): List<Lesson> {
  if (lessons.isEmpty()) return emptyList()
  val ordered = lessons.sortedWith(
    compareBy<Lesson> { lessonSortIndex(it) }
      .thenBy { if (isClockTime(it.time)) it.time else "" }
      .thenBy { it.id },
  )
  val dayTimes = ordered.map { it.time.takeIf(::isClockTime) }
  val fullDayTimes = buildFullDayTimes(dayTimes, commonTimes, ordered.size)
  var generated = LocalTime.of(8, 0)

  fun nextGeneratedTime(usedTimes: Set<String>): String {
    while (generated.formatTime() in usedTimes || generated.formatTime() in commonTimes) {
      generated = generated.plusHours(1)
    }
    return generated.formatTime().also {
      generated = generated.plusHours(1)
    }
  }

  val usedTimes = mutableSetOf<String>()
  return ordered.mapIndexed { index, lesson ->
    val resolvedTime = lesson.time.takeIf(::isClockTime)
      ?: fullDayTimes.getOrNull(index)?.takeIf { it !in usedTimes }
      ?: nextGeneratedTime(usedTimes)
    usedTimes += resolvedTime
    val resolvedDuration = lesson.durationMinutes.takeIf { it > 0 } ?: 60
    lesson.copy(
      date = lesson.date.ifBlank { date },
      time = resolvedTime,
      durationMinutes = resolvedDuration,
      endTime = lesson.endTime?.takeIf(String::isNotBlank) ?: runCatching {
        LocalTime.parse(resolvedTime).plusMinutes(resolvedDuration.toLong()).formatTime()
      }.getOrNull(),
    )
  }
}

private fun buildFullDayTimes(
  dayTimes: List<String?>,
  commonTimes: List<String>,
  lessonCount: Int,
): List<String> {
  if (lessonCount <= 0) return emptyList()
  val knownPositions = dayTimes.mapIndexedNotNull { index, time -> time?.let { index to it } }
  if (knownPositions.isEmpty()) {
    return commonTimes.takeIf { it.size >= lessonCount }?.take(lessonCount)
      ?: generateSequence(LocalTime.of(8, 0)) { it.plusHours(1) }
        .map { it.formatTime() }
        .take(lessonCount)
        .toList()
  }

  val firstKnown = knownPositions.first()
  val inferredDuration = inferSlotDuration(commonTimes)
  val anchorTime = runCatching { LocalTime.parse(firstKnown.second) }.getOrNull() ?: LocalTime.of(8, 0)
  val inferredStart = anchorTime.minusMinutes((firstKnown.first * inferredDuration).toLong())
  val inferred = (0 until lessonCount).map { inferredStart.plusMinutes(it * inferredDuration.toLong()).formatTime() }
  val commonStart = commonTimes.indexOf(firstKnown.second).takeIf { it >= 0 }?.minus(firstKnown.first)
  val alignedCommon = commonStart?.let { start ->
    (0 until lessonCount).mapNotNull { offset -> commonTimes.getOrNull(start + offset) }
      .takeIf { it.size == lessonCount }
  }

  return alignedCommon ?: inferred
}

private fun inferSlotDuration(commonTimes: List<String>): Int {
  val diffs = commonTimes
    .mapNotNull { runCatching { LocalTime.parse(it) }.getOrNull() }
    .zipWithNext { a, b -> java.time.Duration.between(a, b).toMinutes().toInt() }
    .filter { it > 0 }
  return diffs.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: 60
}

private val LessonIdNumber = Regex("""(\d+)""")

private fun lessonSortIndex(lesson: Lesson): Int {
  return LessonIdNumber.find(lesson.id)?.value?.toIntOrNull() ?: Int.MAX_VALUE
}

private fun Lesson.toDashboardAgendaItem(): AgendaItem {
  return AgendaItem(
    id = id,
    title = subject,
    subtitle = topic ?: "Lezione del giorno",
    date = date,
    time = time.takeIf { it.isNotBlank() },
    detail = listOfNotNull(teacher, room).joinToString(" / ").ifBlank { null },
    subject = subject,
    teacher = teacher,
    category = AgendaCategory.LESSON,
    sharePayload = listOf(subject, date, time, topic).filterNotNull().joinToString(" - "),
  )
}

private fun LocalTime.formatTime(): String = "%02d:%02d".format(hour, minute)
private fun isClockTime(value: String): Boolean = runCatching { LocalTime.parse(value) }.isSuccess

private fun epochMillisToCreatedAt(value: Long): String {
  return java.time.Instant.ofEpochMilli(value)
    .atZone(ZoneId.systemDefault())
    .toLocalDateTime()
    .toString()
    .take(16)
}

internal const val NoStudentScoreMessage = "Il tuo punteggio non c'è ancora: arriva con i primi voti."

/** Null senza una media: un punteggio fatto solo di assenze sembrerebbe un risultato. */
internal fun computeStudentScore(stats: StatsSnapshot, absences: List<AbsenceRecord>): StudentScoreSnapshot? {
  val average = stats.overallAverage ?: return null
  val averageScore = (average / 10.0) * 60.0
  val attendancePenalty = absences.size.coerceAtMost(20) * 1.5
  val attendanceScore = (25.0 - attendancePenalty).coerceAtLeast(0.0)
  val consistencyScore = ((stats.gradeDistribution.good + stats.gradeDistribution.veryGood + stats.gradeDistribution.excellent) * 2.5).coerceAtMost(15.0)
  val total = (averageScore + attendanceScore + consistencyScore).coerceIn(0.0, 100.0)
  val score = (total * 10.0).roundToInt() / 10.0
  val snapshot = StudentScoreSnapshot(
    score = score,
    label = studentScoreQuality(score),
    computedAtEpochMillis = System.currentTimeMillis(),
    components = listOf(
      StudentScoreComponent("Media", averageScore, 60.0, 0.6),
      StudentScoreComponent("Frequenza", attendanceScore, 25.0, 0.25),
      StudentScoreComponent("Costanza", consistencyScore, 15.0, 0.15),
    ),
    sharePayload = "",
  )
  val payload = Base64.getUrlEncoder().withoutPadding()
    .encodeToString(kotlinx.serialization.json.Json.encodeToString(snapshot.copy(sharePayload = "")).encodeToByteArray())
  return snapshot.copy(sharePayload = payload)
}

data class WearSchoolData(
  val timetable: TimetableTemplate = TimetableTemplate(),
  val lessons: List<Lesson> = emptyList(),
  val grades: List<Grade> = emptyList(),
  val periods: List<Period> = emptyList(),
  val homeworks: List<Homework> = emptyList(),
  val agenda: List<AgendaItem> = emptyList(),
  val communications: List<Communication> = emptyList(),
  val notes: List<Note> = emptyList(),
  val lastCompletedId: String? = null,
  val toJustify: Int = 0,
)

private const val WearClockToleranceMillis = 5_000L

internal enum class WearWrite { Applied, Repeated, Refused }

class WearHomeworkWriter @Inject constructor(
  private val database: SchoolDatabase,
  private val repository: SchoolDataRepository,
) {
  suspend fun save(change: WearHomeworkChange, eventId: String, done: Boolean): Boolean =
    repository.saveWearHomework(change, eventId, done) { write -> database.withTransaction { write() } }
}

private suspend fun <T> Flow<T>.firstValue(): T = first()

internal suspend fun Set<ExternalDashboardInvalidator>.notifySafely() {
  forEach { invalidator ->
    runCatching { invalidator.invalidateDashboard() }
  }
}

private const val TimetableMaxAgeMillis: Long = 24L * 60L * 60L * 1000L

@Module
@InstallIn(SingletonComponent::class)
object PlatformModule {
  @Provides
  fun provideDownloadManager(@ApplicationContext context: Context): DownloadManager {
    return context.getSystemService(DownloadManager::class.java)
  }

  @Provides
  fun providePredictiveTimetableUseCase(): PredictiveTimetableUseCase = PredictiveTimetableUseCase()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
  @Binds
  abstract fun bindSchoolDataAccess(impl: ScopedSchoolDataAccess): dev.antigravity.classevivaexpressive.core.domain.model.SchoolDataAccess

  @Binds abstract fun bindAuthRepository(impl: SchoolAuthRepository): AuthRepository
  @Binds abstract fun bindDashboardRepository(impl: SchoolDataRepository): DashboardRepository
  @Binds abstract fun bindGradesRepository(impl: SchoolDataRepository): GradesRepository
  @Binds abstract fun bindAgendaRepository(impl: SchoolDataRepository): AgendaRepository
  @Binds abstract fun bindLessonsRepository(impl: SchoolDataRepository): LessonsRepository
  @Binds abstract fun bindHomeworkRepository(impl: SchoolDataRepository): HomeworkRepository
  @Binds abstract fun bindCommunicationsRepository(impl: SchoolDataRepository): CommunicationsRepository
  @Binds abstract fun bindMaterialsRepository(impl: SchoolDataRepository): MaterialsRepository
  @Binds abstract fun bindDocumentsRepository(impl: SchoolDataRepository): DocumentsRepository
  @Binds abstract fun bindAbsencesRepository(impl: SchoolDataRepository): AbsencesRepository
  @Binds abstract fun bindSchoolYearRepository(impl: SchoolDataRepository): SchoolYearRepository
  @Binds abstract fun bindStatsRepository(impl: SchoolDataRepository): StatsRepository
  @Binds abstract fun bindStudentScoreRepository(impl: SchoolDataRepository): StudentScoreRepository
  @Binds abstract fun bindSettingsRepository(impl: SchoolSettingsRepository): SettingsRepository
  @Binds abstract fun bindCapabilityResolver(impl: DefaultCapabilityResolver): CapabilityResolver
  @Binds abstract fun bindSchoolReminderRefresher(impl: DefaultSchoolReminderRefresher): SchoolReminderRefresher
  @Binds abstract fun bindUserLocalSyncRecorder(impl: UserLocalSyncController): UserLocalSyncRecorder
}

internal fun CommunicationEntity.toCommunication(json: Json): Communication = Communication(
  id = id,
  pubId = pubId,
  evtCode = evtCode,
  title = title,
  contentPreview = contentPreview,
  sender = sender,
  date = date,
  read = read,
  attachments = json.decodeFromString(attachments),
  category = category,
  needsAck = needsAck,
  needsReply = needsReply,
  needsJoin = needsJoin,
  needsFile = needsFile,
  actions = json.decodeFromString(actions),
  noticeboardAttachments = json.decodeFromString(noticeboardAttachments),
  capabilityState = json.decodeFromString(capabilityState),
  joinReply = joinReply.toNoticeboardReply(),
  signReply = signReply.toNoticeboardReply(),
)

internal fun AbsenceEntity.toAbsenceRecord(): AbsenceRecord = AbsenceRecord(
  id = id,
  date = date,
  type = AbsenceType.valueOf(type),
  hours = hours,
  justified = justified,
  canJustify = canJustify,
  justificationDate = justificationDate,
  justificationReason = justificationReason,
  justifyUrl = justifyUrl,
  detailUrl = detailUrl,
)

internal fun GradeEntity.toGrade(history: List<GradeVersion> = emptyList()): Grade = Grade(
  id = id,
  subject = subject,
  valueLabel = readableGradeLabel(valueLabel),
  numericValue = numericValue,
  description = description,
  date = date,
  type = type,
  weight = weight,
  notes = notes,
  period = period,
  periodCode = periodCode,
  teacher = teacher,
  color = color,
  history = history,
)

internal fun GradeEntity.toGradeVersion(recordedAtEpochMillis: Long): GradeVersion = GradeVersion(
  recordedAtEpochMillis = recordedAtEpochMillis,
  subject = subject,
  valueLabel = readableGradeLabel(valueLabel),
  numericValue = numericValue,
  description = description,
  date = date,
  type = type,
  weight = weight,
  notes = notes,
  period = period,
  periodCode = periodCode,
  teacher = teacher,
  color = color,
)

internal fun AgendaItemEntity.toAgendaItem(
  history: List<AgendaItemVersion> = emptyList(),
  fallbackCreatedAt: String? = null,
): AgendaItem = AgendaItem(
  id = id,
  title = title,
  subtitle = subtitle,
  date = date,
  time = time,
  detail = detail,
  subject = subject,
  teacher = teacher,
  category = AgendaCategory.valueOf(category),
  sharePayload = sharePayload,
  createdAt = createdAt ?: fallbackCreatedAt,
  history = history,
)

/**
 * Applica le spunte locali «Fatto» / «Da fare»: quando esiste una riga per l'id del compito, il suo
 * `done` sostituisce quello del registro; gli altri compiti restano come sono, nello stesso ordine.
 */
internal fun applyHomeworkCompletions(
  homeworks: List<Homework>,
  completions: List<HomeworkCompletionEntity>,
): List<Homework> {
  if (completions.isEmpty()) return homeworks
  val doneById = completions.associate { it.homeworkId to it.done }
  return homeworks.map { homework ->
    val done = doneById[homework.id] ?: return@map homework
    if (done == homework.done) homework else homework.copy(done = done)
  }
}

internal fun applyAgendaCategoryOverrides(
  items: List<AgendaItem>,
  overrides: List<AgendaCategoryOverrideEntity>,
): List<AgendaItem> {
  val categoriesByItemId = overrides.mapNotNull { override ->
    runCatching { AgendaCategory.valueOf(override.category) }
      .getOrNull()
      ?.takeIf { it in UserSelectableAgendaCategories }
      ?.let { override.agendaItemId to it }
  }.toMap()
  return items.map { item ->
    categoriesByItemId[item.id]?.let { item.copy(category = it) } ?: item
  }
}

internal fun AgendaItemEntity.toAgendaItemVersion(recordedAtEpochMillis: Long): AgendaItemVersion = AgendaItemVersion(
  recordedAtEpochMillis = recordedAtEpochMillis,
  title = title,
  subtitle = subtitle,
  date = date,
  time = time,
  detail = detail,
  subject = subject,
  teacher = teacher,
  category = AgendaCategory.valueOf(category),
  sharePayload = sharePayload,
  createdAt = createdAt,
)

private fun ChangeHistoryEntity.toGradeVersion(json: Json): GradeVersion? {
  return runCatching {
    json.decodeFromString<GradeVersion>(payload)
      .let { it.copy(recordedAtEpochMillis = recordedAtEpochMillis, valueLabel = readableGradeLabel(it.valueLabel)) }
  }.getOrNull()
}

private fun ChangeHistoryEntity.toAgendaItemVersion(json: Json): AgendaItemVersion? {
  return runCatching {
    json.decodeFromString<AgendaItemVersion>(payload).copy(recordedAtEpochMillis = recordedAtEpochMillis)
  }.getOrNull()
}

private fun ChangeHistoryEntity.wasRecordedAfterFirstSeen(firstSeenAtMs: Long?): Boolean {
  return firstSeenAtMs != null && recordedAtEpochMillis > firstSeenAtMs
}
