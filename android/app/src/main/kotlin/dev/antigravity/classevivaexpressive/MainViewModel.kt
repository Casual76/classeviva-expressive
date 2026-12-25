package dev.antigravity.classevivaexpressive

import dev.antigravity.classevivaexpressive.core.designsystem.theme.identity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.studentIdentity
import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.fluidengine.account.PampaAccount
import dev.antigravity.fluidengine.foundation.AppUpdater
import dev.antigravity.fluidengine.storage.EngineAppearanceLayer
import dev.antigravity.fluidengine.storage.EngineSharedAppearance
import dev.antigravity.classevivaexpressive.core.data.sync.AccountSyncScheduler
import dev.antigravity.classevivaexpressive.core.data.sync.UserLocalSyncController
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.AuthRepository
import dev.antigravity.classevivaexpressive.core.domain.model.AuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import dev.antigravity.classevivaexpressive.cie.CieLoginOutcome
import dev.antigravity.classevivaexpressive.cie.CieLoginResult
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearSelectionPolicy
import dev.antigravity.classevivaexpressive.core.domain.model.SettingsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.channels.Channel
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreSnapshot
import kotlinx.coroutines.CoroutineStart

private const val LiveTimetableRefreshMinIntervalMillis = 60_000L

/** Marks the notices that a repository is holding on to until the user has actually seen them. */
private const val DurableNotificationPrefix = "durable:"

/** Distinguishes one failure from the next one that reads the same. Never persisted, never parsed. */
private val syncNoticeSequence = AtomicLong()

private fun SyncStatus.toFailureNotification(): FluidNotification? {
  val tone = when {
    // A year the school has not opened yet is not a fault: nothing is broken and nobody can fix it.
    // In the weeks either side of September it is the ordinary state of the registro, and dressing
    // it as a failure is how a colour stops meaning anything.
    schoolYearNotStarted -> FluidNotificationTone.Info
    state == SyncState.OFFLINE || state == SyncState.ERROR -> FluidNotificationTone.Error
    state == SyncState.PARTIAL -> FluidNotificationTone.Warning
    else -> return null
  }
  val detail = message?.takeIf(String::isNotBlank) ?: return null
  val title = when {
    schoolYearNotStarted -> "Anno scolastico non ancora aperto"
    state == SyncState.OFFLINE -> "Nessuna connessione"
    else -> "Aggiornamento non riuscito"
  }
  return FluidNotification(
    // Unique per occurrence: the same failure happening again is news again, and an id that
    // repeated would be swallowed as a duplicate of the banner the user already dismissed.
    id = "sync:${state.name}:${syncNoticeSequence.incrementAndGet()}",
    title = title,
    message = detail,
    tone = tone,
    durationMillis = 7_000L,
  )
}

data class MainTabBadges(
  val unseenGrades: Int = 0,
  val unreadCommunications: Int = 0,
  val unjustifiedAbsences: Int = 0,
)

data class MainUiState(
  val isLoading: Boolean = true,
  val isAuthenticating: Boolean = false,
  val session: UserSession? = null,
  val settings: AppSettings = AppSettings(),
  val authError: String? = null,
  val authentication: AuthenticationState = AuthenticationState(),
  val authenticationSuccessVersion: Long = 0,
)

private data class BackgroundSyncState(
  val studentId: String?,
  val identityEpoch: Long,
  val restReady: Boolean,
  val storageUnavailable: Boolean,
  val periodicSyncEnabled: Boolean,
)

private data class LiveTimetableConfig(
  val hasSession: Boolean,
  val notificationsEnabled: Boolean,
  val liveTimetableEnabled: Boolean,
  val agendaEnabled: Boolean,
  val homeworkEnabled: Boolean,
) {
  val hasForegroundNotificationFeature: Boolean
    get() = liveTimetableEnabled || agendaEnabled || homeworkEnabled
}

/**
 * Una sezione dell'hub «Altro». Parte subito dal suo ultimo valore, se l'ha dato per lo stesso [scope] (studente e anno),
 * altrimenti da [empty]; se la sorgente si rompe torna a [empty] invece di propagare l'errore, perche' qui una sezione
 * mancante e' un badge in meno, non una pagina rotta.
 *
 * Ricorda un solo scope, l'ultimo: tornando ad Anna dopo Bruno la sezione riparte da [empty] e risale quando la
 * sorgente risponde. Mai i numeri di Bruno sotto Anna, ma nemmeno quelli vecchi di Anna.
 */
private class HeldSection<T>(private val empty: T) {
  private var last: Pair<MoreHubScope, T>? = null

  fun of(source: Flow<T>, scope: MoreHubScope): Flow<T> = source
    .onEach { value -> last = scope to value }
    .onStart { emit(last?.takeIf { (owner, _) -> owner == scope }?.second ?: empty) }
    .catch { emit(empty) }
}

/** Di chi sono i numeri di «Altro»: lo studente collegato e l'anno scelto. */
private data class MoreHubScope(val studentId: String, val schoolYearId: String?)

/** Lo stato di un cambio d'anno chiesto da un collegamento: vedi [MainViewModel.switchSchoolYearForLink]. */
sealed interface LinkYearSwitchState {
  data object Idle : LinkYearSwitchState
  data class Switching(val schoolYearId: String) : LinkYearSwitchState
  data class Switched(val schoolYearId: String) : LinkYearSwitchState
  data class Failed(val schoolYearId: String, val message: String) : LinkYearSwitchState
}

/** `"2024-2025"` → l'anno 2024/25; null per tutto cio' che non e' un anno scolastico (due anni consecutivi). */
internal fun parseSchoolYearId(id: String): SchoolYearRef? {
  val parts = id.trim().split('-')
  if (parts.size != 2) return null
  val start = parts[0].toIntOrNull() ?: return null
  val end = parts[1].toIntOrNull() ?: return null
  if (start !in 1900..9998 || end != start + 1) return null
  return SchoolYearRef(start, end)
}

/** Come si legge l'anno di un collegamento: `"2024/25"`, o l'id cosi' com'e' se non e' un anno. */
internal fun schoolYearLabelOf(id: String): String = parseSchoolYearId(id)?.label ?: id

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel private constructor(
  private val authRepository: AuthRepository,
  private val settingsRepository: SettingsRepository,
  /** L'aggiornamento dall'app (engine-update): il controllore dell'interfaccia lo prende da qui. */
  val updater: AppUpdater,
  private val schoolYearRepository: SchoolYearRepository,
  private val dashboardRepository: DashboardRepository,
  private val accountSyncScheduler: AccountSyncScheduler,
  private val userLocalSyncController: UserLocalSyncController?,
  private val appContext: Context?,
  moreHubSources: MoreHubSources,
  @Suppress("UNUSED_PARAMETER") constructorMarker: Byte,
) : ViewModel() {

  @Inject
  constructor(
    authRepository: AuthRepository,
    settingsRepository: SettingsRepository,
    updater: AppUpdater,
    schoolYearRepository: SchoolYearRepository,
    dashboardRepository: DashboardRepository,
    accountSyncScheduler: AccountSyncScheduler,
    userLocalSyncController: UserLocalSyncController,
    @ApplicationContext appContext: Context,
    moreHubSources: MoreHubSources,
  ) : this(
    authRepository = authRepository,
    settingsRepository = settingsRepository,
    updater = updater,
    schoolYearRepository = schoolYearRepository,
    dashboardRepository = dashboardRepository,
    accountSyncScheduler = accountSyncScheduler,
    userLocalSyncController = userLocalSyncController,
    appContext = appContext,
    moreHubSources = moreHubSources,
    constructorMarker = 0,
  )

  constructor(
    authRepository: AuthRepository,
    settingsRepository: SettingsRepository,
    updater: AppUpdater,
    schoolYearRepository: SchoolYearRepository,
    dashboardRepository: DashboardRepository,
    accountSyncScheduler: AccountSyncScheduler,
    moreHubSources: MoreHubSources = MoreHubSources.Empty,
  ) : this(
    authRepository = authRepository,
    settingsRepository = settingsRepository,
    updater = updater,
    schoolYearRepository = schoolYearRepository,
    dashboardRepository = dashboardRepository,
    accountSyncScheduler = accountSyncScheduler,
    userLocalSyncController = null,
    appContext = null,
    moreHubSources = moreHubSources,
    constructorMarker = 0,
  )

  /** F8.78 · Strato dell'aspetto condiviso di Pampa Store (risolto fuori dal thread principale). */
  val sharedAppearance: StateFlow<EngineAppearanceLayer?> = flow {
    val ctx = appContext ?: run {
      emit(null)
      return@flow
    }
    val source = withContext(Dispatchers.IO) { runCatching { EngineSharedAppearance.current() }.getOrNull() }
    emit(source?.let { ctx to it })
  }.flatMapLatest { pair ->
    pair?.let { (ctx, source) -> source.layer(ctx) } ?: flowOf(null)
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
  private val isRestoring = MutableStateFlow(true)
  private val isAuthenticating = MutableStateFlow(false)
  private val isLoggingOut = MutableStateFlow(false)
  private val authenticationBusy = combine(isAuthenticating, isLoggingOut) { login, logout -> login || logout }
  private val accountNotifications = Channel<FluidNotification>(Channel.BUFFERED)
  private val authError = MutableStateFlow<String?>(null)
  private val authenticationSuccessVersion = MutableStateFlow(0L)
  private val _pendingAuthConfirmation = MutableStateFlow<String?>(null)
  val pendingAuthConfirmation = _pendingAuthConfirmation.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
  private var activeCieEpoch: Long? = null
  private var storageRetryFailures = 0
  private val _canStartOver = MutableStateFlow(false)

  /** «Ricomincia» c'e' solo dopo un «Riprova» fallito, e solo se nemmeno riavviare il telefono e' bastato. */
  val canStartOver: StateFlow<Boolean> = _canStartOver.asStateFlow()
  private val authentication = authRepository.authenticationState
    .stateIn(viewModelScope, SharingStarted.Eagerly, AuthenticationState())
  private val canUseRest = combine(authRepository.session, authentication) { session, state ->
    session != null && state.rest == RestAuthenticationState.READY
  }.distinctUntilChanged()
  private var liveTimetableRefreshJob: Job? = null
  private var lastLiveTimetableRefreshAtMillis = 0L

  val selectedSchoolYear = schoolYearRepository.observeSelectedSchoolYear()
    .stateIn(viewModelScope, SharingStarted.Eagerly, null)

  private val sharedDashboard = dashboardRepository.observeDashboard()
    .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

  val tabBadges = sharedDashboard
    .map { snapshot ->
      MainTabBadges(
        unseenGrades = snapshot.unseenGrades.size,
        unreadCommunications = snapshot.unreadCommunications.size,
        unjustifiedAbsences = snapshot.pendingAbsenceJustificationsCount,
      )
    }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainTabBadges())

  /**
   * Lo stato della sincronizzazione per la barra di «Altro». La shell lo tiene sempre raccolto, come [tabBadges]: letto
   * solo dalla pagina, il primo fotogramma direbbe «mai completata» ogni volta che la si apre.
   */
  val syncStatus: StateFlow<SyncStatus> = sharedDashboard
    .map { it.syncStatus }
    .distinctUntilChanged()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SyncStatus())

  /**
   * I numeri dell'hub «Altro» (Wave 3-C): assenze, compiti, prossima lezione, note, archivio.
   *
   * Pigro per costruzione: `WhileSubscribed`, e lo raccoglie solo la pagina «Altro», quindi l'avvio
   * non apre un flusso in piu'. Una sezione lenta non tiene ferma la pagina, una che fallisce resta senza
   * badge e non spegne le altre.
   *
   * I numeri sono di uno studente in un anno. Cambiato l'uno o l'altro, anche a pagina aperta, tutte le sezioni
   * ripartono insieme per il nuovo, ognuna dal suo ultimo valore se l'ultimo studente e anno che ha visto erano
   * proprio questi, altrimenti da vuota ([HeldSection] ne ricorda uno solo): tornando sulla pagina i numeri non
   * passano da zero, e quelli di un altro studente o di un altro
   * anno non finiscono mai sotto il suo nome. Il riepilogo conservato fra un'apertura e l'altra porta
   * [MoreHubSummary.studentId] e [MoreHubSummary.schoolYearId], e la pagina lo scarta se non e' piu' il suo
   * ([MoreHubSummary.heldFor]).
   */
  val moreHubSummary: StateFlow<MoreHubSummary> = run {
    val absences = HeldSection(emptyList<AbsenceRecord>())
    val homeworks = HeldSection(emptyList<Homework>())
    val lessons = HeldSection(emptyList<Lesson>())
    val timetable = HeldSection(TimetableTemplate())
    val notes = HeldSection(emptyList<Note>())
    val materials = HeldSection(emptyList<MaterialItem>())
    val documents = HeldSection(emptyList<DocumentItem>())
    val score = HeldSection<StudentScoreSnapshot?>(null)
    // Il quadro di Home sa gia' di chi e': quello di un altro studente, di un altro anno o di ieri non c'e'.
    fun currentDashboard() = dashboardRepository.latestDashboard() ?: DashboardSnapshot()
    // L'ora riparte dall'ultima letta, come le sezioni: l'orologio vero risponde subito con quella di adesso.
    var lastNow: LocalDateTime? = null
    combine(authRepository.session, selectedSchoolYear) { session, year -> MoreHubScope(session?.studentId.orEmpty(), year?.id) }
      .distinctUntilChanged()
      .flatMapLatest { scope ->
        val shell = combine(
          authRepository.session,
          selectedSchoolYear,
          sharedDashboard.map { currentDashboard() }.onStart { emit(currentDashboard()) }.catch { emit(DashboardSnapshot()) },
          moreHubSources.clock
            .onEach { lastNow = it }
            .onStart { emit(lastNow ?: LocalDateTime.now()) }
            .catch { emit(LocalDateTime.now()) },
        ) { session, year, dashboard, now ->
          val profile = session?.profile
          MoreHubInputs(
            studentId = scope.studentId,
            schoolYearId = scope.schoolYearId,
            now = now,
            student = profile?.identity() ?: studentIdentity(""),
            schoolClass = profile?.schoolClass?.trim().orEmpty(),
            schoolYearLabel = year?.label,
            syncStatus = dashboard.syncStatus,
            // Le ore da confermare le rimette l'orario tipo, che sa dire «forse».
            todayLessons = dashboard.todayLessons.filterNot { it.id in dashboard.lessonsToConfirm },
            calendar = dashboard.calendar,
          )
        }
        val registro = combine(
          absences.of(moreHubSources.absences, scope),
          homeworks.of(moreHubSources.homeworks, scope),
          lessons.of(moreHubSources.lessons, scope),
          timetable.of(moreHubSources.timetable, scope),
          notes.of(moreHubSources.notes, scope),
        ) { absences, homeworks, lessons, timetable, notes ->
          MoreHubInputs(absences = absences, homeworks = homeworks, lessons = lessons, timetable = timetable, notes = notes)
        }
        val archive = combine(
          materials.of(moreHubSources.materials, scope),
          documents.of(moreHubSources.documents, scope),
        ) { materials, documents ->
          MoreHubInputs(materials = materials, documents = documents)
        }
        combine(shell, registro, archive, score.of(moreHubSources.studentScore, scope)) { base, school, files, score ->
          buildMoreHubSummary(
            base.copy(
              absences = school.absences,
              homeworks = school.homeworks,
              lessons = school.lessons,
              timetable = school.timetable,
              notes = school.notes,
              materials = files.materials,
              documents = files.documents,
              studentScore = score,
            ),
          )
        }
      }
      .distinctUntilChanged()
      // Un riepilogo e' un di piu': se il calcolo stesso fallisce resta l'ultimo valore buono.
      .catch { }
      .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MoreHubSummary())
  }

  private val refreshingStudent = MutableStateFlow<String?>(null)
  private var moreHubRefresh: Job? = null

  /**
   * Lo studente per cui «Altro» sta aggiornando perche' lo ha chiesto chi guardava la pagina, o null. La pagina mostra la
   * rotella solo se e' lo studente collegato: chi entra dopo un'uscita a meta' non trova quella di un altro. Uno stato
   * vero e non derivato, cosi' anche il primo fotogramma di chi torna sulla pagina dice com'e' adesso.
   */
  val moreHubRefreshingFor: StateFlow<String?> = refreshingStudent.asStateFlow()

  /**
   * «Aggiorna» su «Altro»: tutte le sezioni di cui la pagina mostra un numero, che sono piu' di quelle di Home. Uno alla
   * volta per studente; quello di uno studente che non c'e' piu' si ferma, e il nuovo non lo aspetta. Spegne la rotella
   * solo l'aggiornamento piu' recente: uno vecchio che finisce tardi non spegne quella di un altro.
   */
  fun refreshMoreHub() {
    val student = authRepository.session.value?.studentId ?: return
    if (refreshingStudent.value == student) return
    moreHubRefresh?.cancel()
    refreshingStudent.value = student
    val refresh = viewModelScope.launch(start = CoroutineStart.LAZY) {
      try {
        dashboardRepository.refreshMoreHub(force = true)
      } finally {
        if (moreHubRefresh === coroutineContext[Job]) {
          moreHubRefresh = null
          refreshingStudent.value = null
        }
      }
    }
    moreHubRefresh = refresh
    refresh.start()
  }

  private val baseState = combine(
    authRepository.session,
    settingsRepository.observeSettings(),
    isRestoring,
    authenticationBusy,
    authError,
  ) { session, settings, restoring, authenticating, error ->
    MainUiState(
      isLoading = restoring,
      isAuthenticating = authenticating,
      session = session,
      settings = settings,
      authError = error,
    )
  }

  val uiState = combine(baseState, authentication, authenticationSuccessVersion) { base, access, success ->
    base.copy(authentication = access, authenticationSuccessVersion = success)
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

  /** Durable repository events translated once into the app-wide visual notice vocabulary. */
  private val fallbackNotifications = schoolYearRepository.observeFallbackEvents().map { event ->
    FluidNotification(
      id = DurableNotificationPrefix + event.id,
      title = "Anno scolastico aggiornato",
      message = "Il ${event.requested.label} non è ancora disponibile. " +
        "Per ora mostro il ${event.selected.label}.",
      tone = FluidNotificationTone.Info,
      durationMillis = 8_000L,
    )
  }

  /**
   * A refresh that fails is an event, and events have to be delivered.
   *
   * The failure was already known — the message, and which sections it applied to — and the only
   * place it appeared was the colour of a glyph in the corner of the bar. Someone who has just
   * pulled the page down to refresh it is looking at the page, not auditing the chrome, so the
   * explanation goes to them rather than waiting to be found.
   *
   * The first status is dropped: on a cold start it describes a sync that finished before the app
   * was open, which is history rather than news. The page itself carries that one, permanently.
   */
  private val syncFailureNotifications = sharedDashboard
    .map { it.syncStatus }
    .distinctUntilChangedBy { it.state to it.message }
    .drop(1)
    .mapNotNull(SyncStatus::toFailureNotification)

  /**
   * Switching to a year the registro only half publishes.
   *
   * Showing last year's noticeboard beside an empty Voti with nothing said about it is the app
   * looking broken in the one situation where it is working exactly as the registro allows. Said
   * once, at the moment the choice is made; the pages that are actually affected say it again, in
   * place, for as long as the choice stands.
   */
  private val archivedYearNotifications = schoolYearRepository.observeSelectedSchoolYear()
    .distinctUntilChanged()
    .drop(1)
    .mapNotNull { selected ->
      val current = SchoolYearSelectionPolicy.current(LocalDate.now())
      if (selected.startYear >= current.startYear) return@mapNotNull null
      FluidNotification(
        id = "archived-year:${selected.id}",
        title = "Anno ${selected.label}",
        message = "Il registro non pubblica i voti e i libri di testo degli anni passati: " +
          "quelle sezioni restano su quanto già salvato.",
        tone = FluidNotificationTone.Warning,
        durationMillis = 9_000L,
      )
    }

  val inAppNotifications: Flow<FluidNotification> = merge(
    fallbackNotifications,
    syncFailureNotifications,
    archivedYearNotifications,
    accountNotifications.receiveAsFlow(),
  )

  init {
    viewModelScope.launch {
      runCatching { authRepository.restore() }
      isRestoring.value = false
    }
    viewModelScope.launch {
      combine(
        authRepository.session,
        authentication,
        settingsRepository.observeSettings().map { it.periodicSyncEnabled }.distinctUntilChanged(),
      ) { session, access, periodicSyncEnabled ->
        BackgroundSyncState(
          studentId = session?.studentId,
          identityEpoch = authRepository.authenticationEpoch(),
          restReady = access.rest == RestAuthenticationState.READY,
          storageUnavailable = access.rest == RestAuthenticationState.STORAGE_UNAVAILABLE,
          periodicSyncEnabled = periodicSyncEnabled,
        )
      }.distinctUntilChanged().collect { state ->
        try {
          when {
            state.storageUnavailable -> Unit
            state.studentId != null && state.restReady && state.periodicSyncEnabled && restIsReady() ->
              accountSyncScheduler.schedule(state.identityEpoch, state.studentId)
            else -> accountSyncScheduler.cancel(state.identityEpoch)
          }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
          throw cancelled
        } catch (_: Exception) {
          // A WorkManager runtime failure must not stop observing logout/reauthentication.
        }
      }
    }
    viewModelScope.launch {
      combine(
        canUseRest,
        settingsRepository.observeSettings()
          .map { prefs ->
            val n = prefs.notificationPreferences
            listOf(n.enabled, n.liveTimetable, n.agenda, n.homework)
          }
          .distinctUntilChanged(),
      ) { hasSession, prefs ->
        LiveTimetableConfig(
          hasSession = hasSession,
          notificationsEnabled = prefs[0],
          liveTimetableEnabled = prefs[1],
          agendaEnabled = prefs[2],
          homeworkEnabled = prefs[3],
        )
      }.distinctUntilChanged().collect { config ->
        if (config.hasSession && restIsReady()) refreshLiveTimetableIfNeeded(config, force = true, allowDisabled = true)
        else liveTimetableRefreshJob?.cancel()
      }
    }
  }

  fun onAppResumed() {
    val prefs = uiState.value.settings.notificationPreferences
    refreshLiveTimetableIfNeeded(
      config = LiveTimetableConfig(
        hasSession = authRepository.session.value != null && authentication.value.rest == RestAuthenticationState.READY,
        notificationsEnabled = prefs.enabled,
        liveTimetableEnabled = prefs.liveTimetable,
        agendaEnabled = prefs.agenda,
        homeworkEnabled = prefs.homework,
      ),
      force = false,
      allowDisabled = false,
    )
    appContext?.let { ctx ->
      viewModelScope.launch(Dispatchers.IO) {
        runCatching { PampaAccount.refresh(ctx) }
      }
    }
  }

  /** Called only after the root host has accepted the notice into its in-memory queue. */
  /**
   * Only the durable half of the stream has anything to acknowledge; the rest is narration of
   * state the app can recompute at any time, and handing those ids to the store would be asking it
   * to forget events it never recorded.
   */
  fun acknowledgeInAppNotification(id: String) {
    if (!id.startsWith(DurableNotificationPrefix)) return
    val eventId = id.removePrefix(DurableNotificationPrefix)
    viewModelScope.launch { schoolYearRepository.acknowledgeFallbackEvent(eventId) }
  }

  /** "Salta questa versione": il controllo successivo non la propone piu'. */
  fun ignoreUpdateVersion(version: String) {
    viewModelScope.launch { settingsRepository.ignoreStableUpdateVersion(version) }
  }

  fun login(username: String, password: String) {
    if (authentication.value.rest == RestAuthenticationState.STORAGE_UNAVAILABLE) {
      authError.value = "Impossibile leggere o salvare l’accesso protetto sul dispositivo. Riprova."
      return
    }
    if (isLoggingOut.value || !isAuthenticating.compareAndSet(expect = false, update = true)) return
    authError.value = null
    viewModelScope.launch {
      try {
        authRepository.login(username.trim(), password)
          .onSuccess { session ->
            authenticationSuccessVersion.value += 1
            _pendingAuthConfirmation.value = session.profile.confirmationName()
          }
          .onFailure {
            authError.value = when (it.message) {
              "Per cambiare studente, esci prima dall'account corrente.",
              "Impossibile leggere o salvare l'accesso protetto. Riprova." -> it.message
              else -> "Accesso non riuscito. Controlla le credenziali e la connessione, poi riprova."
            }
          }
      } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        authError.value = "Accesso non riuscito. Riprova."
      } finally { isAuthenticating.value = false }
    }
  }

  /** The only item passed to the private browser is an opaque, non-sensitive account epoch. */
  fun beginCieLogin(): Long? {
    if (authentication.value.rest == RestAuthenticationState.STORAGE_UNAVAILABLE) {
      authError.value = "Impossibile leggere o salvare l’accesso protetto sul dispositivo. Riprova."
      return null
    }
    if (isRestoring.value || isLoggingOut.value || !isAuthenticating.compareAndSet(expect = false, update = true)) return null
    return try {
      authError.value = null
      authRepository.authenticationEpoch().also { activeCieEpoch = it }
    } catch (_: Exception) {
      isAuthenticating.value = false
      authError.value = "Impossibile avviare l’accesso con la CIE. Riprova."
      null
    }
  }

  fun retryStorageRestore() {
    if (isRestoring.value || isLoggingOut.value || !isAuthenticating.compareAndSet(expect = false, update = true)) return
    authError.value = null
    viewModelScope.launch {
      try {
        authRepository.restore()
        if (authRepository.authenticationState.first().rest == RestAuthenticationState.STORAGE_UNAVAILABLE) {
          storageRetryFailures += 1
          _canStartOver.value = authRepository.canStartOver()
          authError.value = storageUnavailableRetryMessage(storageRetryFailures)
        } else {
          storageRetryFailures = 0
          _canStartOver.value = false
        }
      } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        if (authRepository.authenticationState.first().rest == RestAuthenticationState.STORAGE_UNAVAILABLE) {
          storageRetryFailures += 1
          _canStartOver.value = authRepository.canStartOver()
          authError.value = storageUnavailableRetryMessage(storageRetryFailures)
        }
      } finally {
        isAuthenticating.value = false
      }
    }
  }

  /** «Ricomincia», gia' confermato: butta l'accesso che non si apre e i dati scritti a mano, e porta alla pagina d'accesso. */
  fun startOver() {
    if (!_canStartOver.value || authentication.value.rest != RestAuthenticationState.STORAGE_UNAVAILABLE) return
    if (isRestoring.value || isLoggingOut.value || !isAuthenticating.compareAndSet(expect = false, update = true)) return
    authError.value = null
    viewModelScope.launch {
      try {
        authRepository.startOver()
      } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        // Se l'accesso vecchio c'e' ancora la pagina resta; se la pulizia si e' fermata a meta', si completa col nuovo accesso.
        if (authRepository.authenticationState.first().rest == RestAuthenticationState.STORAGE_UNAVAILABLE) {
          authError.value = "Non sono riuscito a ricominciare. Libera un po’ di spazio, riavvia il telefono e riprova."
        }
      } finally {
        if (authRepository.authenticationState.first().rest != RestAuthenticationState.STORAGE_UNAVAILABLE) {
          storageRetryFailures = 0
          _canStartOver.value = false
        }
        isAuthenticating.value = false
      }
    }
  }

  private fun storageUnavailableRetryMessage(failures: Int): String = when {
    _canStartOver.value -> "L’accesso salvato non si apre nemmeno dopo il riavvio. Puoi ricominciare da capo."
    failures >= 2 -> "L’accesso salvato non si apre ancora. Libera un po’ di spazio, riavvia il telefono e riprova: se non basta, potrai ricominciare."
    else -> "L’archivio di accesso protetto non è ancora disponibile. Riprova."
  }

  fun completeCieLogin(outcome: CieLoginOutcome) {
    if (activeCieEpoch == null) {
      if (!isAuthenticating.value && outcome == CieLoginOutcome.Interrupted) authError.value = outcome.message
      return
    }
    activeCieEpoch = null
    isAuthenticating.value = false
    authError.value = outcome.message
    if (outcome == CieLoginOutcome.Success) {
      authenticationSuccessVersion.value += 1
      _pendingAuthConfirmation.value = authRepository.session.value?.profile?.confirmationName().orEmpty()
    }
  }

  /** Il nome nella conferma d'accesso: lo stesso delle Impostazioni e dell'hub «Altro»; vuoto se il profilo non ne ha. */
  private fun StudentProfile.confirmationName(): String = identity().takeIf { it.hasName }?.displayName.orEmpty()

  fun consumeAuthConfirmation() {
    _pendingAuthConfirmation.value = null
  }

  fun completeCieLogin(result: CieLoginResult) {
    completeCieLogin(result.outcome)
    // Host-level code only: lets a refused step of the real federation be reported and fixed.
    if (result.diagnostic != null && authError.value == result.outcome.message) {
      authError.value = "${result.outcome.message} Codice: ${result.diagnostic}"
    }
    if (!result.browserCleanupComplete) viewModelScope.launch {
      accountNotifications.send(FluidNotification(
        id = "cie-cleanup:${syncNoticeSequence.incrementAndGet()}",
        title = "Pulizia del browser incompleta",
        message = "Alcuni dati del browser CIE potrebbero essere rimasti sul dispositivo. " +
          "La pulizia sarà ripetuta prima del prossimo accesso.",
        tone = FluidNotificationTone.Warning,
        durationMillis = 9_000L,
      ))
    }
  }

  fun clearAuthError() {
    authError.value = null
  }

  private val _linkYearSwitch = MutableStateFlow<LinkYearSwitchState>(LinkYearSwitchState.Idle)

  /**
   * Il cambio d'anno chiesto da un collegamento («Cambia anno e apri»): la shell lo osserva per
   * riaprire il collegamento quando l'anno e' davvero quello giusto, o per spiegare perche' no.
   */
  val linkYearSwitch: StateFlow<LinkYearSwitchState> = _linkYearSwitch

  /**
   * Passa all'anno scolastico [schoolYearId] (`"2024-2025"`) dello stesso profilo, per aprire un
   * collegamento che riguarda quell'anno. Lo scope e' quello del ViewModel: il cambio comprende un
   * aggiornamento completo e non deve fermarsi se la pagina cambia mentre lavora.
   */
  fun switchSchoolYearForLink(schoolYearId: String) {
    if (_linkYearSwitch.value is LinkYearSwitchState.Switching) return
    val requested = parseSchoolYearId(schoolYearId)
    if (requested == null) {
      _linkYearSwitch.value = LinkYearSwitchState.Failed(
        schoolYearId,
        "Il collegamento indica un anno scolastico non valido.",
      )
      return
    }
    val owner = authRepository.session.value?.studentId
    _linkYearSwitch.value = LinkYearSwitchState.Switching(schoolYearId)
    viewModelScope.launch {
      val result = try {
        schoolYearRepository.selectSchoolYear(requested)
        val effective = schoolYearRepository.observeSelectedSchoolYear().first()
        if (effective.id == requested.id) {
          LinkYearSwitchState.Switched(schoolYearId)
        } else {
          LinkYearSwitchState.Failed(
            schoolYearId,
            "L’anno ${requested.label} non è disponibile per questo profilo: è rimasto selezionato il ${effective.label}.",
          )
        }
      } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        val detail = error.message?.trim()?.takeIf(String::isNotEmpty)
        LinkYearSwitchState.Failed(
          schoolYearId,
          if (detail == null) "Non è stato possibile passare all’anno ${requested.label}. Riprova tra poco."
          else "Non è stato possibile passare all’anno ${requested.label}: $detail",
        )
      }
      // Un esito arrivato dopo un cambio d'account non riguarda piu' nessuno.
      _linkYearSwitch.value = if (authRepository.session.value?.studentId == owner) result else LinkYearSwitchState.Idle
    }
  }

  /** La shell ha letto l'esito (o ha lasciato perdere il collegamento). */
  fun consumeLinkYearSwitch() {
    if (_linkYearSwitch.value !is LinkYearSwitchState.Switching) _linkYearSwitch.value = LinkYearSwitchState.Idle
  }

  /** This owner survives the Settings destination disappearing when the session is cleared. */
  fun logout() {
    if (!isLoggingOut.compareAndSet(expect = false, update = true)) return
    viewModelScope.launch {
      try {
        authRepository.logout()
      } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        val signedOut = authRepository.session.value == null
        accountNotifications.send(FluidNotification(
          id = "logout:${syncNoticeSequence.incrementAndGet()}",
          title = if (signedOut) "Pulizia incompleta" else "Uscita non completata",
          message = if (signedOut) "Sei uscito dall’account. La pulizia dei dati locali non è stata completata."
            else "Non è stato possibile salvare l’uscita dall’account. Riprova.",
          tone = FluidNotificationTone.Warning,
          durationMillis = 9_000L,
        ))
      } finally {
        isLoggingOut.value = false
      }
    }
  }

  fun onNotificationPermissionResult(granted: Boolean) {
    viewModelScope.launch {
      settingsRepository.refreshNotificationRuntimeState()
      if (granted) {
        val prefs = uiState.value.settings.notificationPreferences
        refreshLiveTimetableIfNeeded(
          config = LiveTimetableConfig(
            hasSession = authRepository.session.value != null && authentication.value.rest == RestAuthenticationState.READY,
            notificationsEnabled = prefs.enabled,
            liveTimetableEnabled = prefs.liveTimetable,
            agendaEnabled = prefs.agenda,
            homeworkEnabled = prefs.homework,
          ),
          force = true,
          allowDisabled = false,
        )
      }
    }
  }

  private fun refreshLiveTimetableIfNeeded(
    config: LiveTimetableConfig,
    force: Boolean,
    allowDisabled: Boolean,
  ) {
    if (!config.hasSession || !restIsReady()) return
    if (!allowDisabled && (!config.notificationsEnabled || !config.hasForegroundNotificationFeature)) return
    val now = SystemClock.elapsedRealtime()
    if (!force && now - lastLiveTimetableRefreshAtMillis < LiveTimetableRefreshMinIntervalMillis) return
    if (liveTimetableRefreshJob?.isActive == true) return
    lastLiveTimetableRefreshAtMillis = now
    liveTimetableRefreshJob = viewModelScope.launch {
      if (restIsReady()) runCatching { settingsRepository.refreshLiveTimetable() }
    }
  }

  private fun restIsReady(): Boolean =
    authRepository.session.value != null && authentication.value.rest == RestAuthenticationState.READY
}
