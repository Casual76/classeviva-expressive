package dev.antigravity.classevivaexpressive.feature.settings

import dev.antigravity.classevivaexpressive.core.designsystem.theme.countLabel
import dev.antigravity.classevivaexpressive.core.domain.model.RegistroFeature
import dev.antigravity.fluidengine.ui.fluid.fluidGlassGroups
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.antigravity.classevivaexpressive.core.data.notifications.AbsencesChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.AgendaChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.CommunicationsChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.GradesChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.HomeworkChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.LiveTimetableChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.NotesChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.TestChannelId
import dev.antigravity.classevivaexpressive.core.data.sync.UserLocalSyncController
import dev.antigravity.classevivaexpressive.core.data.sync.UserLocalSyncUiState
import dev.antigravity.classevivaexpressive.core.data.sync.UserSyncConflictItem
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalFluidConfirmationState
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalSharedAppearanceLayer
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.designsystem.theme.appearancePatchForEngineChange
import dev.antigravity.classevivaexpressive.core.designsystem.theme.applyingEngineAppearance
import dev.antigravity.classevivaexpressive.core.designsystem.theme.expressiveAccentPresets
import dev.antigravity.classevivaexpressive.core.designsystem.theme.remainingLocalOverridesAfterFollowShared
import dev.antigravity.classevivaexpressive.core.designsystem.theme.sharedAppearanceOrigin
import dev.antigravity.classevivaexpressive.core.designsystem.theme.shownEngineSettings
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SubjectBlock
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SubjectSwatchDot
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SubjectSwatches
import dev.antigravity.classevivaexpressive.core.designsystem.theme.asReadableSubject
import dev.antigravity.classevivaexpressive.core.designsystem.theme.subjectPalette
import dev.antigravity.classevivaexpressive.core.designsystem.theme.toEngine
import dev.antigravity.fluidengine.account.PampaAccount
import dev.antigravity.fluidengine.account.ui.PampaAccountLabels
import dev.antigravity.fluidengine.account.ui.PampaAccountRow
import dev.antigravity.fluidengine.account.ui.openPampaAccountAction
import dev.antigravity.fluidengine.feedback.FluidFeedbackLabels
import dev.antigravity.fluidengine.feedback.FluidFeedbackRow
import dev.antigravity.fluidengine.feedback.LocalFluidFeedback
import dev.antigravity.fluidengine.revisions.FluidVersion
import dev.antigravity.fluidengine.revisions.FluidVersionChoice
import dev.antigravity.fluidengine.revisions.FluidVersionChoiceSheet
import dev.antigravity.fluidengine.revisions.FluidVersionDecision
import dev.antigravity.fluidengine.revisions.FluidVersionLabels
import dev.antigravity.fluidengine.security.FluidAppLockSettingsGroup
import dev.antigravity.fluidengine.security.FluidSecurityLabels
import dev.antigravity.fluidengine.security.LocalFluidAppLock
import dev.antigravity.fluidengine.storage.EngineAppearanceLayer
import dev.antigravity.fluidengine.sync.SyncResolution
import dev.antigravity.fluidengine.ui.theme.FluidSyncAction
import dev.antigravity.fluidengine.ui.theme.FluidSyncNotice
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Subject
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectKeys
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.fluidExpandOrigin
import androidx.compose.runtime.key
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.flow.StateFlow
import dev.antigravity.classevivaexpressive.core.domain.model.AccentMode
import dev.antigravity.classevivaexpressive.core.domain.model.AppBackupImportSummary
import dev.antigravity.classevivaexpressive.core.domain.model.AppBackupRepository
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.AppearancePatch
import dev.antigravity.classevivaexpressive.core.domain.model.AuthRepository
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityResolver
import dev.antigravity.classevivaexpressive.core.domain.model.FeatureCapability
import dev.antigravity.classevivaexpressive.core.domain.model.FeatureCapabilityMode
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationChannelStatus
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationRuntimeState
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SettingsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.ThemeMode
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.classevivaexpressive.core.domain.model.AuthenticationState
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.notify.FluidNotifyCenter
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.classevivaexpressive.core.designsystem.theme.BrandAccent
import dev.antigravity.fluidengine.ui.fluid.FluidColorDot
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationPreset
import dev.antigravity.fluidengine.ui.fluid.FluidFullScreenConfirmation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassPreference
import dev.antigravity.fluidengine.ui.fluid.FluidGlassTabs
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationHealthPage
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationSettingsPage
import dev.antigravity.fluidengine.ui.fluid.FluidNotifyPageLabels
import dev.antigravity.fluidengine.ui.fluid.FluidSelect
import dev.antigravity.fluidengine.ui.fluid.FluidSelectOption
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.FluidUpcomingRemindersPage
import dev.antigravity.fluidengine.ui.fluid.FluidUpdateController
import dev.antigravity.fluidengine.ui.fluid.fluidAppearanceSection
import dev.antigravity.fluidengine.ui.fluid.fluidSweepOrigin
import dev.antigravity.fluidengine.ui.fluid.fluidUpdateSection
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidDetailContent
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailScaffold
import dev.antigravity.fluidengine.ui.page.FluidPageHost
import dev.antigravity.fluidengine.ui.fluid.FluidEngineLicenses
import dev.antigravity.fluidengine.ui.fluid.FluidLicense
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.fluidLicensesSection
import dev.antigravity.fluidengine.ui.fluid.FluidSwitch
import dev.antigravity.fluidengine.ui.fluid.icons.CloudUpload
import dev.antigravity.fluidengine.ui.fluid.icons.Download
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.NotificationsActive
import dev.antigravity.fluidengine.ui.fluid.icons.Palette
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.Sync
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ClassevivaHeroCard
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidLoading
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.antigravity.classevivaexpressive.feature.assistant.settings.AriaSettingsSideEffects
import dev.antigravity.classevivaexpressive.feature.assistant.settings.AssistantSettingsViewModel
import dev.antigravity.classevivaexpressive.feature.assistant.settings.assistantSettingsItems

private enum class SettingsSection(val title: String, val subtitle: String) {
  Account("Account", "Profilo, anno scolastico e sessione"),
  Appearance("Aspetto", "Tema, contrasto e colore accento"),
  Notifications("Notifiche e sincronizzazione", "Preferenze, riepilogo programmato e promemoria"),
  Data("Dati e backup", "Esporta o ripristina i dati locali"),
  Assistant("Aria", "Assistente tramite PampAI e chat precedenti"),
  About("Informazioni e aggiornamenti", "Versione, aggiornamenti e funzionalità"),
  NotifyCenter("Canali e riepilogo", "Consegna immediata, riepilogo programmato e Live Update"),
  UpcomingReminders("Cosa succederà", "Promemoria verifiche e compiti in programma e arrivati"),
  NotifyHealth("Le notifiche non arrivano?", "Controlla permessi, batteria, canali e allarmi"),
  Diagnostics("Diagnostica avanzata", "Interruttori per categoria, canali e notifica di test"),
  SubjectColors("Colori delle materie", "Il colore di ogni materia in orario, agenda e home"),
}

/**
 * La sezione da cui si arriva a questa. Le figlie non hanno una riga nell'indice: si aprono da una
 * riga dentro la madre, e mentre sono aperte la riga accesa nell'indice resta quella della madre.
 */
private val SettingsSection.parent: SettingsSection?
  get() = when (this) {
    SettingsSection.NotifyCenter,
    SettingsSection.Diagnostics,
    -> SettingsSection.Notifications
    SettingsSection.UpcomingReminders,
    SettingsSection.NotifyHealth,
    -> SettingsSection.NotifyCenter
    SettingsSection.SubjectColors -> SettingsSection.Appearance
    else -> null
  }

private fun SettingsSection.rootSection(): SettingsSection {
  var current = this
  while (current.parent != null) current = current.parent!!
  return current
}

/** Una famiglia di materie nella sezione dei colori: la chiave salvata e il nome da mostrare. */
data class SubjectColorRow(val key: String, val label: String)

/**
 * Le materie che hanno senso qui: quelle del registro e quelle dell'orario, una riga per famiglia.
 *
 * Prima che il registro abbia mai sincronizzato non c'e' niente da elencare, e una pagina vuota
 * direbbe "non ci sono colori"; restano allora le famiglie con un default scelto apposta.
 */
internal fun subjectColorRows(subjects: List<Subject>, timetableSubjects: List<String>): List<SubjectColorRow> {
  val named = subjects.sortedBy { it.order }.map { it.description } + timetableSubjects
  val rows = LinkedHashMap<String, SubjectColorRow>()
  named.forEach { name ->
    val key = SubjectKeys.keyOf(name) ?: return@forEach
    rows.getOrPut(key) {
      SubjectColorRow(key, SubjectKeys.familyLabel(key) ?: name.substringBefore(" / ").trim().asReadableSubject())
    }
  }
  if (rows.isEmpty()) {
    DefaultSubjectFamilies.forEach { key -> rows[key] = SubjectColorRow(key, SubjectKeys.familyLabel(key).orEmpty()) }
  }
  return rows.values.toList()
}

private val DefaultSubjectFamilies = listOf(
  SubjectKeys.Italiano,
  SubjectKeys.Storia,
  SubjectKeys.Filosofia,
  SubjectKeys.Inglese,
  SubjectKeys.Matematica,
  SubjectKeys.Fisica,
  SubjectKeys.Scienze,
  SubjectKeys.Informatica,
  SubjectKeys.Arte,
  SubjectKeys.Motorie,
  SubjectKeys.Religione,
)

data class BackupConfirmation(
  val title: String,
  val subtitle: String? = null,
)

data class SettingsUiState(
  val settings: AppSettings = AppSettings(),
  val runtimeState: NotificationRuntimeState = NotificationRuntimeState(),
  val session: UserSession? = null,
  val selectedSchoolYear: SchoolYearRef = SchoolYearRef.current(java.time.LocalDate.now().year, java.time.LocalDate.now().monthValue),
  val availableSchoolYears: List<SchoolYearRef> = emptyList(),
  val capabilities: List<FeatureCapability> = emptyList(),
  val lastMessage: String? = null,
  val isRefreshing: Boolean = false,
  val isChangingSchoolYear: Boolean = false,
)

@HiltViewModel
class SettingsViewModel private constructor(
  private val settingsRepository: SettingsRepository,
  private val authRepository: AuthRepository,
  private val schoolYearRepository: SchoolYearRepository,
  private val capabilityResolver: CapabilityResolver,
  private val appBackupRepository: AppBackupRepository,
  private val applicationContext: Context,
  gradesRepository: GradesRepository,
  lessonsRepository: LessonsRepository,
  private val userLocalSyncController: UserLocalSyncController?,
  @Suppress("UNUSED_PARAMETER") constructorMarker: Byte,
) : ViewModel() {

  @Inject
  constructor(
    settingsRepository: SettingsRepository,
    authRepository: AuthRepository,
    schoolYearRepository: SchoolYearRepository,
    capabilityResolver: CapabilityResolver,
    appBackupRepository: AppBackupRepository,
    @ApplicationContext applicationContext: Context,
    gradesRepository: GradesRepository,
    lessonsRepository: LessonsRepository,
    userLocalSyncController: UserLocalSyncController,
  ) : this(
    settingsRepository = settingsRepository,
    authRepository = authRepository,
    schoolYearRepository = schoolYearRepository,
    capabilityResolver = capabilityResolver,
    appBackupRepository = appBackupRepository,
    applicationContext = applicationContext,
    gradesRepository = gradesRepository,
    lessonsRepository = lessonsRepository,
    userLocalSyncController = userLocalSyncController,
    constructorMarker = 0,
  )

  constructor(
    settingsRepository: SettingsRepository,
    authRepository: AuthRepository,
    schoolYearRepository: SchoolYearRepository,
    capabilityResolver: CapabilityResolver,
    appBackupRepository: AppBackupRepository,
    applicationContext: Context,
    gradesRepository: GradesRepository,
    lessonsRepository: LessonsRepository,
  ) : this(
    settingsRepository = settingsRepository,
    authRepository = authRepository,
    schoolYearRepository = schoolYearRepository,
    capabilityResolver = capabilityResolver,
    appBackupRepository = appBackupRepository,
    applicationContext = applicationContext,
    gradesRepository = gradesRepository,
    lessonsRepository = lessonsRepository,
    userLocalSyncController = null,
    constructorMarker = 0,
  )

  private val appearanceMutex = Mutex()

  private val lastMessage = MutableStateFlow<String?>(null)
  private val isRefreshing = MutableStateFlow(false)
  private val isChangingSchoolYear = MutableStateFlow(false)
  private val glassPreferenceUpdates = MutableSharedFlow<Pair<EngineAppearanceLayer?, Float>>(
    extraBufferCapacity = 1,
    onBufferOverflow = BufferOverflow.DROP_OLDEST,
  )
  private val _backupConfirmation = MutableStateFlow<BackupConfirmation?>(null)
  val backupConfirmation: StateFlow<BackupConfirmation?> = _backupConfirmation
  val userSyncState: StateFlow<UserLocalSyncUiState> =
    userLocalSyncController?.uiState ?: MutableStateFlow(UserLocalSyncUiState())

  private val contentState = combine(
    settingsRepository.observeSettings(),
    settingsRepository.observeNotificationRuntimeState(),
    authRepository.session,
    schoolYearRepository.observeSelectedSchoolYear(),
  ) { settings, runtimeState, session, selectedSchoolYear ->
    SettingsUiState(
      settings = settings,
      runtimeState = runtimeState,
      session = session,
      selectedSchoolYear = selectedSchoolYear,
    )
  }

  private val registryState = combine(
    schoolYearRepository.observeAvailableSchoolYears(),
    capabilityResolver.observeCapabilityMatrix(),
  ) { availableSchoolYears, capabilities ->
    availableSchoolYears to capabilities
  }

  val state = combine(
    contentState,
    registryState,
    lastMessage,
    isRefreshing,
    isChangingSchoolYear,
  ) { content, registry, message, refreshing, changingSchoolYear ->
    SettingsUiState(
      settings = content.settings,
      runtimeState = content.runtimeState,
      session = content.session,
      selectedSchoolYear = content.selectedSchoolYear,
      availableSchoolYears = registry.first,
      capabilities = registry.second,
      lastMessage = message,
      isRefreshing = refreshing,
      isChangingSchoolYear = changingSchoolYear,
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

  /** Raccolto solo dentro la sezione dei colori: fuori di li' l'orario non serve a nessuno. */
  val subjectRows: StateFlow<List<SubjectColorRow>> = combine(
    gradesRepository.observeSubjects(),
    lessonsRepository.observeTimetableTemplate(),
  ) { subjects, timetable ->
    subjectColorRows(subjects, timetable.slots.map { it.subject })
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

  init {
    refresh(showIndicator = false)
    viewModelScope.launch {
      glassPreferenceUpdates.collect { (shared, preference) ->
        appearanceMutex.withLock {
          if (shared == null) {
            settingsRepository.setGlassPreference(preference)
          } else {
            val before = settingsRepository.observeSettings().first()
            val shown = before.shownEngineSettings(shared)
            val patch = before.appearancePatchForEngineChange(shared, shown.copy(glassPreference = preference))
            if (patch != AppearancePatch()) {
              settingsRepository.updateAppearance(patch)
            }
          }
        }
      }
    }
  }

  fun refresh() {
    refresh(showIndicator = true)
  }

  private fun refresh(showIndicator: Boolean) {
    viewModelScope.launch {
      if (showIndicator) {
        isRefreshing.value = true
      }
      settingsRepository.refreshNotificationRuntimeState()
      isRefreshing.value = false
    }
  }

  fun setThemeMode(mode: ThemeMode) {
    viewModelScope.launch { settingsRepository.updateThemeMode(mode) }
  }

  fun setAccentMode(mode: AccentMode) {
    viewModelScope.launch { settingsRepository.updateAccentMode(mode) }
  }

  fun setAccentPreset(name: String) {
    viewModelScope.launch { settingsRepository.updateCustomAccent(name) }
  }

  fun setDynamicColor(enabled: Boolean) {
    viewModelScope.launch { settingsRepository.setDynamicColorEnabled(enabled) }
  }

  fun setAmoled(enabled: Boolean) {
    viewModelScope.launch { settingsRepository.setAmoledEnabled(enabled) }
  }

  fun setHaptics(enabled: Boolean) {
    viewModelScope.launch { settingsRepository.setHapticsEnabled(enabled) }
  }

  fun setGlassPreference(preference: Float) {
    setGlassPreference(shared = null, preference = preference)
  }

  fun setGlassPreference(shared: EngineAppearanceLayer?, preference: Float) {
    glassPreferenceUpdates.tryEmit(shared to preference)
  }

  fun applyEngineAppearance(next: EngineSettings) {
    applyEngineAppearance(shared = null, next = next)
  }

  fun applyEngineAppearance(shared: EngineAppearanceLayer?, next: EngineSettings) {
    viewModelScope.launch {
      appearanceMutex.withLock {
        val before = settingsRepository.observeSettings().first()
        val patch = if (shared != null) {
          before.appearancePatchForEngineChange(shared, next)
        } else {
          val mapped = before.applyingEngineAppearance(next)
          AppearancePatch(
            themeMode = mapped.themeMode.takeIf { it != before.themeMode },
            accentMode = mapped.accentMode.takeIf { it != before.accentMode },
            customAccentName = mapped.customAccentName.takeIf { it != before.customAccentName },
            dynamicColorEnabled = mapped.dynamicColorEnabled.takeIf { it != before.dynamicColorEnabled },
            amoledEnabled = mapped.amoledEnabled.takeIf { it != before.amoledEnabled },
            hapticsEnabled = mapped.hapticsEnabled.takeIf { it != before.hapticsEnabled },
          )
        }
        if (patch != AppearancePatch()) {
          settingsRepository.updateAppearance(patch)
        }
      }
    }
  }

  fun followSharedAppearance() {
    viewModelScope.launch {
      appearanceMutex.withLock {
        val remaining = settingsRepository.observeSettings().first().remainingLocalOverridesAfterFollowShared()
        settingsRepository.setLocalAppearanceOverrides(remaining)
      }
    }
  }

  fun syncUserDataNow() {
    val controller = userLocalSyncController ?: return
    viewModelScope.launch {
      try {
        val report = controller.syncNow()
        if (report.failure == null) {
          val pushed = report.spaces.sumOf { it.pushed }
          val pulled = report.spaces.sumOf { it.pulled }
          lastMessage.value = when {
            pushed > 0 || pulled > 0 -> "Dati locali sincronizzati ($pushed inviati, $pulled ricevuti)."
            else -> "Dati locali già aggiornati."
          }
        }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        lastMessage.value = "Sincronizzazione dei dati locali non riuscita."
      }
    }
  }

  fun resolveUserSyncConflict(
    conflict: UserSyncConflictItem,
    decision: FluidVersionDecision,
    onDone: (Boolean) -> Unit,
  ) {
    val controller = userLocalSyncController ?: run {
      onDone(true)
      return
    }
    viewModelScope.launch {
      val closeSheet = try {
        when (val result = controller.resolveConflict(conflict, decision.keep, decision.shown)) {
          is SyncResolution.Resolved -> {
            lastMessage.value = if (result.copies.isEmpty()) {
              "Conflitto risolto."
            } else {
              "Entrambe le versioni sono state conservate."
            }
            true
          }
          SyncResolution.NotFound -> true
          is SyncResolution.Stale -> false
        }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        lastMessage.value = "Non è stato possibile salvare la scelta. Riprova."
        false
      }
      onDone(closeSheet)
    }
  }

  fun dismissBackupConfirmation() {
    _backupConfirmation.value = null
  }

  fun setSubjectColor(key: String, argb: Int?) {
    viewModelScope.launch { settingsRepository.setSubjectColor(key, argb) }
  }

  fun resetSubjectColors() {
    viewModelScope.launch { settingsRepository.resetSubjectColors() }
  }

  fun setNotifications(enabled: Boolean) {
    viewModelScope.launch { settingsRepository.setNotificationsEnabled(enabled) }
  }

  fun setPeriodicSync(enabled: Boolean) {
    viewModelScope.launch { settingsRepository.setPeriodicSyncEnabled(enabled) }
  }

  fun setNotificationCategoryEnabled(channelId: String, enabled: Boolean) {
    viewModelScope.launch { settingsRepository.setNotificationCategoryEnabled(channelId, enabled) }
  }

  fun sendTestNotification() {
    viewModelScope.launch {
      settingsRepository.sendTestNotification()
        .onSuccess { lastMessage.value = "Notifica di test inviata." }
        .onFailure { lastMessage.value = it.message ?: "Invio notifica di test non riuscito." }
    }
  }

  fun sendTestNotificationForChannel(channelId: String) {
    viewModelScope.launch {
      settingsRepository.sendTestNotificationForChannel(channelId)
        .onSuccess { lastMessage.value = "Test notifica «${channelId}» inviato." }
        .onFailure { lastMessage.value = it.message ?: "Invio test non riuscito." }
    }
  }

  fun clearMessage() {
    lastMessage.value = null
  }

  fun logout() {
    viewModelScope.launch {
      try {
        authRepository.logout()
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        lastMessage.value = if (authRepository.session.value == null)
          "Sei uscito dall’account. La pulizia dei dati locali non è stata completata."
        else "Non è stato possibile salvare l’uscita dall’account. Riprova."
      }
    }
  }

  fun selectSchoolYear(year: SchoolYearRef) {
    if (isChangingSchoolYear.value) return
    isChangingSchoolYear.value = true
    lastMessage.value = null
    viewModelScope.launch {
      try {
        schoolYearRepository.selectSchoolYear(year)
        val effectiveYear = schoolYearRepository.observeSelectedSchoolYear().first()
        lastMessage.value = "Anno scolastico impostato su ${effectiveYear.label}."
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Throwable) {
        val detail = error.message?.trim()?.takeIf(String::isNotEmpty)
        lastMessage.value = if (detail == null) {
          "Non è stato possibile cambiare anno scolastico. Riprova tra poco."
        } else {
          "Non è stato possibile cambiare anno scolastico: $detail"
        }
      } finally {
        isChangingSchoolYear.value = false
      }
    }
  }

  fun backupFileName(): String {
    val timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))
    return "classeviva-expressive-backup-$timestamp.json"
  }

  fun backupAuthenticationEpoch(): Long? = authRepository.session.value?.let { authRepository.authenticationEpoch() }

  fun exportBackup(uri: Uri?, expectedAuthenticationEpoch: Long?) {
    if (uri == null || expectedAuthenticationEpoch == null) return
    viewModelScope.launch {
      try {
        appBackupRepository.exportBackupTo(expectedAuthenticationEpoch) { payload ->
          withContext(Dispatchers.IO) {
            applicationContext.contentResolver.openOutputStream(uri)?.use { stream ->
              stream.write(payload.encodeToByteArray())
            } ?: error("Impossibile aprire il file di destinazione.")
          }
        }.getOrThrow()
        lastMessage.value = "Backup esportato correttamente."
        _backupConfirmation.value = BackupConfirmation(
          title = "Backup esportato",
          subtitle = "Il file di backup è stato salvato sul dispositivo.",
        )
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        lastMessage.value = "Esportazione backup non riuscita."
      }
    }
  }

  fun importBackup(uri: Uri?, expectedAuthenticationEpoch: Long?) {
    if (uri == null || expectedAuthenticationEpoch == null) return
    viewModelScope.launch {
      try {
        val summary = appBackupRepository.importBackupFrom(expectedAuthenticationEpoch) {
          withContext(Dispatchers.IO) {
            applicationContext.contentResolver.openInputStream(uri)?.use { stream ->
              stream.readBytes().decodeToString()
            } ?: error("Impossibile aprire il file selezionato.")
          }
        }.getOrThrow()
        val description = summary.describe()
        lastMessage.value = description
        _backupConfirmation.value = BackupConfirmation(
          title = "Backup ripristinato",
          subtitle = description,
        )
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        lastMessage.value = "Importazione backup non riuscita."
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun SettingsRoute(
  modifier: Modifier = Modifier,
  onBack: (() -> Unit)? = null,
  update: FluidUpdateController? = null,
  currentVersion: String? = null,
  onSkipUpdate: (String) -> Unit = {},
  authentication: AuthenticationState = AuthenticationState(),
  authenticating: Boolean = false,
  onReauthenticate: () -> Unit = {},
  onCieLogin: () -> Unit = {},
  onLogout: (() -> Unit)? = null,
  additionalLicenses: List<FluidLicense> = emptyList(),
  notifyCenter: FluidNotifyCenter? = null,
  viewModel: SettingsViewModel = hiltViewModel(),
  assistantViewModel: AssistantSettingsViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val userSyncState by viewModel.userSyncState.collectAsStateWithLifecycle()
  val backupConfirmation by viewModel.backupConfirmation.collectAsStateWithLifecycle()
  val rootConfirmation = LocalFluidConfirmationState.current
  val allowLeaving = LocalAllowAppLeaving.current
  val sharedAppearance = LocalSharedAppearanceLayer.current
  val appLock = LocalFluidAppLock.current
  val feedbackHost = LocalFluidFeedback.current
  val assistantState by assistantViewModel.state.collectAsStateWithLifecycle()
  AriaSettingsSideEffects(viewModel = assistantViewModel)
  LaunchedEffect(backupConfirmation, rootConfirmation) {
    val confirmation = backupConfirmation ?: return@LaunchedEffect
    if (rootConfirmation != null) {
      rootConfirmation.show(
        title = confirmation.title,
        subtitle = confirmation.subtitle,
        preset = FluidConfirmationPreset.Saved,
      )
      viewModel.dismissBackupConfirmation()
    }
  }
  var sectionStack by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
  val section = sectionStack.lastOrNull()?.let { name -> SettingsSection.entries.firstOrNull { it.name == name } }
  val openRootSection: (SettingsSection) -> Unit = { target ->
    sectionStack = listOf(target.name)
  }
  val pushChildSection: (SettingsSection) -> Unit = { child ->
    val base = if (sectionStack.isEmpty()) listOf(child.rootSection().name) else sectionStack
    sectionStack = if (base.lastOrNull() == child.name) base else base + child.name
  }
  val popSection: () -> Unit = {
    sectionStack = sectionStack.dropLast(1)
  }
  // Su uno schermo largo l'indice sta a sinistra e la sezione accanto, come nelle impostazioni di
  // sistema di un tablet: una sezione e' sempre aperta, e all'inizio e' la prima.
  // Salvato, non solo ricordato: tornando alla pagina il primo fotogramma sa gia' se c'e' il pannello,
  // e una cosa gia' scelta non passa per il pop-up del telefono prima di finire accanto.
  var twoPane by rememberSaveable { mutableStateOf(false) }
  val paneSection = section ?: SettingsSection.Account
  // Le sottosezioni (notifiche, diagnostica, colori delle materie) non hanno una riga loro nell'indice:
  // mentre sono aperte la riga accesa nell'indice resta quella radice da cui si e' arrivati.
  val highlightedSection = paneSection.rootSection()
  val subjectRows by viewModel.subjectRows.collectAsStateWithLifecycle()
  var editingSubject by remember { mutableStateOf<SubjectColorRow?>(null) }
  var editingOrigin by remember { mutableStateOf<Rect?>(null) }
  var activeConflictKey by rememberSaveable { mutableStateOf<Triple<String, String, String>?>(null) }
  val context = LocalContext.current
  val pampaAccountState by remember(context) { PampaAccount.state(context) }.collectAsStateWithLifecycle()
  LaunchedEffect(context) { runCatching { PampaAccount.refresh(context) } }
  // Disconnettersi toglie la sessione e le credenziali salvate: per rientrare servono di nuovo
  // codice e password. Un tocco solo, su un tasto grande, era troppo poco.
  var confirmLogout by rememberSaveable { mutableStateOf(false) }
  if (confirmLogout) {
    FluidAlert(
      onDismissRequest = { confirmLogout = false },
      title = "Disconnettere questo dispositivo?",
      message = "I dati scaricati, gli eventi personali, l’analisi studente e l’orario personalizzato su questo dispositivo vengono cancellati. Puoi conservarli prima in un backup. Per rientrare servirà un nuovo accesso con le credenziali o la CIE.",
      actions = listOf(
        FluidAlertAction("Annulla", { confirmLogout = false }),
        FluidAlertAction(
          "Disconnetti",
          {
            confirmLogout = false
            onLogout?.invoke() ?: viewModel.logout()
          },
          FluidAlertAction.Emphasis.Destructive,
        ),
      ),
    )
  }
  val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
    viewModel.refresh()
  }
  // In-memory ownership is deliberately discarded on recreation/process death. A pending result
  // must never infer its owner from the account that happens to be active when SAF returns.
  var pendingExportEpoch by remember { mutableStateOf<Long?>(null) }
  var pendingImportEpoch by remember { mutableStateOf<Long?>(null) }
  val exportBackupLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.CreateDocument("application/json"),
  ) { uri ->
    val expectedEpoch = pendingExportEpoch
    pendingExportEpoch = null
    viewModel.exportBackup(uri, expectedEpoch)
  }
  val importBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    val expectedEpoch = pendingImportEpoch
    pendingImportEpoch = null
    viewModel.importBackup(uri, expectedEpoch)
  }
  val navigateBack: () -> Unit = {
    if (sectionStack.isNotEmpty()) {
      popSection()
    } else {
      onBack?.invoke()
      Unit
    }
  }

  val settingsPage: @Composable (SettingsSection?, Boolean) -> Unit = settingsPage@{ section, paneMode ->
    val pageBack: (() -> Unit)? = when {
      !paneMode -> if (section != null || onBack != null) navigateBack else null
      section?.parent != null -> popSection
      section == null -> onBack
      else -> null
    }
    if (notifyCenter != null) {
      when (section) {
        SettingsSection.NotifyCenter -> {
          FluidNotificationSettingsPage(
            center = notifyCenter,
            onBack = pageBack,
            onOpenUpcoming = { pushChildSection(SettingsSection.UpcomingReminders) },
            onOpenHealth = { pushChildSection(SettingsSection.NotifyHealth) },
            labels = FluidNotifyPageLabels(),
          )
          return@settingsPage
        }
        SettingsSection.UpcomingReminders -> {
          FluidUpcomingRemindersPage(
            center = notifyCenter,
            onBack = pageBack,
            labels = FluidNotifyPageLabels(),
          )
          return@settingsPage
        }
        SettingsSection.NotifyHealth -> {
          FluidNotificationHealthPage(
            center = notifyCenter,
            onBack = pageBack,
            labels = FluidNotifyPageLabels(),
          )
          return@settingsPage
        }
        else -> Unit
      }
    }
    FluidScreen(
      title = section?.title ?: "Impostazioni",
      ambient = FeatureIdentity.Settings.ambient(),
      subtitle = section?.subtitle ?: "Tutto ciò che serve, senza il muro di opzioni.",
      onBack = pageBack,
      toolbar = if (section == SettingsSection.Diagnostics) {
        {
          button(
            id = "refresh_diagnostics",
            icon = FluidIcons.Refresh,
            label = "Aggiorna diagnostica",
            onClick = viewModel::refresh,
          )
        }
      } else {
        null
      },
      isRefreshing = state.isRefreshing,
      onRefresh = viewModel::refresh,
      itemSpacing = 12.dp,
    ) {
      if (section == null) {
        item {
          ClassevivaHeroCard(
            title = state.session?.profile?.name?.ifBlank { "Studente" } ?: "Profilo locale",
            subtitle = listOfNotNull(
              state.session?.profile?.schoolClass?.takeIf(String::isNotBlank),
              state.selectedSchoolYear.label,
            ).joinToString(" · "),
          )
        }
        item {
          FluidListGroup(glass = true) {
            val destinations = SettingsSection.entries.filter { it.parent == null }
            destinations.forEachIndexed { index, destination ->
              FluidListRow(
                title = destination.title,
                subtitle = destination.subtitle,
                tone = if (destination == SettingsSection.Notifications &&
                  state.settings.notificationsEnabled &&
                  (!state.runtimeState.permissionGranted || !state.runtimeState.appNotificationsEnabled)
                ) FluidTone.Warning else FluidTone.Neutral,
                onClick = { openRootSection(destination) },
                selected = paneMode && destination == highlightedSection,
                disclosure = !paneMode,
                badge = {
                  if (destination == SettingsSection.Notifications) {
                    FluidStatusBadge(
                      if (state.settings.notificationsEnabled) "Attive" else "Spente",
                      tone = if (state.settings.notificationsEnabled) FluidTone.Success else FluidTone.Neutral,
                    )
                  }
                  if (destination == SettingsSection.Assistant) {
                    FluidStatusBadge(
                      if (assistantState.isReady) "Pronta" else "PampAI",
                      tone = if (assistantState.isReady) FluidTone.Success else FluidTone.Neutral,
                    )
                  }
                },
              )
              if (index != destinations.lastIndex) FluidListDivider()
            }
          }
        }
      }

      if (section == SettingsSection.Account) {
        item {
          ClassevivaHeroCard(
            title = state.session?.profile?.name?.ifBlank { "Studente" } ?: "Nessuna sessione",
            subtitle = listOfNotNull(
              state.session?.username,
              state.session?.profile?.school,
              state.session?.profile?.schoolClass,
            ).filter(String::isNotBlank).joinToString(" · ").ifBlank { "Accedi per sincronizzare il registro" },
          )
        }
        item {
          AccountAccessActions(
            method = state.session?.authMethod ?: dev.antigravity.classevivaexpressive.core.domain.model.AuthMethod.PASSWORD,
            authentication = authentication,
            busy = authenticating,
            onCredentials = onReauthenticate,
            onCie = onCieLogin,
          )
        }
        item { FluidSectionHeader(title = "Anno scolastico") }
        item {
          if (state.availableSchoolYears.size > 3) {
            FluidSelect(
              options = state.availableSchoolYears.map { year ->
                FluidSelectOption(value = year, label = year.label)
              },
              selected = state.selectedSchoolYear,
              onSelect = viewModel::selectSchoolYear,
              enabled = !state.isRefreshing && !state.isChangingSchoolYear,
              label = "Anno scolastico",
              placeholder = state.selectedSchoolYear.label,
              modifier = Modifier.fillMaxWidth(),
            )
          } else {
            FluidGlassTabs(
              options = state.availableSchoolYears,
              selected = state.selectedSchoolYear,
              onSelect = viewModel::selectSchoolYear,
              enabled = !state.isRefreshing && !state.isChangingSchoolYear,
              label = { it.label },
            )
          }
        }
        item {
          FluidSectionHeader(title = "Account Pampa")
        }
        item {
          FluidListGroup(glass = true) {
            PampaAccountRow(
              state = pampaAccountState,
              labels = PampaAccountLabels(),
              onAction = { action ->
                allowLeaving()
                openPampaAccountAction(context, action)
              },
            )
          }
        }
        if (appLock != null) {
          item { FluidSectionHeader(title = "Sicurezza app") }
          item {
            FluidAppLockSettingsGroup(
              lock = appLock,
              appName = "Classeviva Expressive",
              labels = FluidSecurityLabels(),
            )
          }
        }
        item {
          FluidButton(
            text = "Disconnetti questo dispositivo",
            onClick = { confirmLogout = true },
            // Rosso e non pieno: uscire non e' l'azione per cui si apre questa pagina.
            style = FluidButtonStyle.Destructive,
            fillWidth = true,
          )
        }
      }

      if (section == SettingsSection.Appearance) {
        val shownEngine = state.settings.shownEngineSettings(sharedAppearance)
        val appearanceOrigin = state.settings.sharedAppearanceOrigin(sharedAppearance)
        fluidAppearanceSection(
          settings = shownEngine,
          onSettingsChange = { next -> viewModel.applyEngineAppearance(sharedAppearance, next) },
          brand = BrandAccent,
          presets = expressiveAccentPresets,
          glass = true,
          title = null,
          glassPreference = shownEngine.glassPreference ?: FluidGlassPreference.Default,
          onGlassPreferenceChange = { pref -> viewModel.setGlassPreference(sharedAppearance, pref) },
          shared = appearanceOrigin,
          onFollowShared = viewModel::followSharedAppearance,
        )
        item { FluidSectionHeader(title = "Materie") }
        item {
          FluidListGroup(glass = true) {
            FluidListRow(
              title = SettingsSection.SubjectColors.title,
              subtitle = SettingsSection.SubjectColors.subtitle,
              leading = { FluidIcon(FluidIcons.Palette, contentDescription = null) },
              onClick = { pushChildSection(SettingsSection.SubjectColors) },
            )
          }
        }
      }

      if (section == SettingsSection.SubjectColors) {
        item {
          val palette = subjectPalette()
          FluidListGroup(glass = true) {
            subjectRows.forEachIndexed { index, row ->
              key(row.key) {
              var bounds by remember { mutableStateOf<Rect?>(null) }
              FluidListRow(
                title = row.label,
                subtitle = if (palette.isOverridden(row.key)) "Personalizzato" else "Predefinito",
                modifier = Modifier.fluidExpandOrigin { bounds = it },
                leading = { SubjectSwatchDot(palette.baseForKey(row.key), size = 18.dp) },
                onClick = {
                  editingOrigin = bounds
                  editingSubject = row
                },
              )
              }
              if (index != subjectRows.lastIndex) FluidListDivider()
            }
          }
        }
        if (state.settings.subjectColors.isNotEmpty()) {
          item {
            FluidButton(
              text = "Ripristina tutti i colori",
              onClick = viewModel::resetSubjectColors,
              style = FluidButtonStyle.Tinted,
              fillWidth = true,
            )
          }
        }
      }

      if (section == SettingsSection.Notifications) {
        item {
          FluidListGroup(glass = true) {
            FluidToggleRow(
              title = "Notifiche",
              subtitle = "Attiva gli aggiornamenti importanti del registro.",
              checked = state.settings.notificationsEnabled,
              onCheckedChange = { enabled ->
                viewModel.setNotifications(enabled)
                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !state.runtimeState.permissionGranted) {
                  allowLeaving()
                  permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
              },
              leading = { FluidIcon(FluidIcons.NotificationsActive, contentDescription = null) },
            )
            FluidListDivider()
            FluidToggleRow(
              title = "Sincronizzazione periodica",
              subtitle = "Aggiorna i dati in background con frequenza adattiva.",
              checked = state.settings.periodicSyncEnabled,
              onCheckedChange = viewModel::setPeriodicSync,
              leading = { FluidIcon(FluidIcons.Sync, contentDescription = null) },
            )
          }
        }
        if (state.settings.notificationsEnabled &&
          (!state.runtimeState.permissionGranted || !state.runtimeState.appNotificationsEnabled)
        ) {
          item {
            FluidInlineMessage(
              title = "Serve il tuo intervento",
              message = "Android sta bloccando almeno una parte delle notifiche. Tocca qui per verificare e correggere lo stato.",
              onClick = {
                pushChildSection(if (notifyCenter != null) SettingsSection.NotifyHealth else SettingsSection.Diagnostics)
              },
              tone = FluidTone.Warning,
            )
          }
        }
        if (notifyCenter != null) {
          item { FluidSectionHeader(title = "Centro notifiche") }
          item {
            FluidListGroup(glass = true) {
              FluidListRow(
                title = SettingsSection.NotifyCenter.title,
                subtitle = SettingsSection.NotifyCenter.subtitle,
                tone = FluidTone.Primary,
                onClick = { pushChildSection(SettingsSection.NotifyCenter) },
              )
              FluidListDivider()
              FluidListRow(
                title = SettingsSection.UpcomingReminders.title,
                subtitle = SettingsSection.UpcomingReminders.subtitle,
                tone = FluidTone.Info,
                onClick = { pushChildSection(SettingsSection.UpcomingReminders) },
              )
              FluidListDivider()
              FluidListRow(
                title = SettingsSection.NotifyHealth.title,
                subtitle = SettingsSection.NotifyHealth.subtitle,
                tone = FluidTone.Warning,
                onClick = { pushChildSection(SettingsSection.NotifyHealth) },
              )
            }
          }
        }
        item {
          FluidListGroup(glass = true) {
            FluidListRow(
              title = SettingsSection.Diagnostics.title,
              subtitle = SettingsSection.Diagnostics.subtitle,
              tone = FluidTone.Info,
              onClick = { pushChildSection(SettingsSection.Diagnostics) },
            )
          }
        }
      }

      if (section == SettingsSection.Data) {
        item {
          ClassevivaHeroCard(
            title = "I tuoi dati restano sotto il tuo controllo",
            subtitle = "Il backup viene creato solo quando scegli esplicitamente dove salvarlo.",
          )
        }
        item { FluidSectionHeader(title = "Sincronizzazione cifrata") }
        item {
          FluidListGroup(glass = true) {
            FluidListRow(
              title = "Dati locali tra dispositivi",
              subtitle = "Eventi personali, obiettivi, orario personalizzato, colori materie e categorie agenda. Mai le credenziali Classeviva.",
              leading = { FluidIcon(FluidIcons.Sync, contentDescription = null) },
              badge = {
                FluidSyncAction(
                  status = userSyncState.status,
                  onRetry = if (userSyncState.canSyncNow) viewModel::syncUserDataNow else null,
                )
              },
            )
            if (userSyncState.canSyncNow) {
              FluidListDivider()
              FluidListRow(
                title = if (userSyncState.isSyncing) "Sincronizzazione in corso…" else "Sincronizza ora",
                subtitle = if (userSyncState.pendingCount > 0) {
                  countLabel(userSyncState.pendingCount, "modifica in attesa", "modifiche in attesa")
                } else {
                  "Cifratura end-to-end con Account Pampa."
                },
                tone = FluidTone.Primary,
                disclosure = false,
                onClick = { if (!userSyncState.isSyncing) viewModel.syncUserDataNow() },
              )
            }
          }
        }
        item {
          FluidSyncNotice(
            status = userSyncState.status,
            onRetry = if (userSyncState.canSyncNow) viewModel::syncUserDataNow else null,
          )
        }
        if (userSyncState.conflicts.isNotEmpty()) {
          item { FluidSectionHeader(title = "Conflitti da risolvere") }
          item {
            FluidListGroup(glass = true) {
              userSyncState.conflicts.forEachIndexed { index, conflict ->
                FluidListRow(
                  title = conflict.title,
                  subtitle = "${conflict.versions.size} versioni da confrontare",
                  tone = FluidTone.Warning,
                  onClick = {
                    activeConflictKey = Triple(conflict.spaceId.value, conflict.recordId, conflict.field)
                  },
                )
                if (index != userSyncState.conflicts.lastIndex) FluidListDivider()
              }
            }
          }
        }
        item { FluidSectionHeader(title = "Backup manuale") }
        item {
          FluidButton(
            text = "Esporta backup",
            onClick = {
              if (pendingExportEpoch == null) viewModel.backupAuthenticationEpoch()?.let { epoch ->
                pendingExportEpoch = epoch
                allowLeaving()
                exportBackupLauncher.launch(viewModel.backupFileName())
              }
            },
            modifier = Modifier.fluidSweepOrigin(key = "export_backup"),
            style = FluidButtonStyle.Tinted,
            fillWidth = true,
            leading = { FluidIcon(FluidIcons.Download, contentDescription = null) },
          )
        }
        item {
          FluidButton(
            text = "Importa backup",
            onClick = {
              if (pendingImportEpoch == null) viewModel.backupAuthenticationEpoch()?.let { epoch ->
                pendingImportEpoch = epoch
                allowLeaving()
                importBackupLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
              }
            },
            modifier = Modifier.fluidSweepOrigin(key = "import_backup"),
            style = FluidButtonStyle.Filled,
            fillWidth = true,
            leading = { FluidIcon(FluidIcons.CloudUpload, contentDescription = null) },
          )
        }
      }

      if (section == SettingsSection.Assistant) {
        assistantSettingsItems(
          viewModel = assistantViewModel,
          state = assistantState,
        )
      }

      if (section == SettingsSection.About) {
        if (feedbackHost != null) {
          item { FluidSectionHeader(title = "Supporto") }
          item {
            FluidListGroup(glass = true) {
              FluidFeedbackRow(labels = FluidFeedbackLabels())
            }
          }
        }
        if (update != null) {
          fluidUpdateSection(
            state = update.state,
            onCheck = update::check,
            onInstall = update::install,
            currentVersion = currentVersion,
            lastCheckedAtMillis = update.lastCheckedAtMillis,
            onSkip = update.available?.version?.let { version -> { onSkipUpdate(version) } },
            glass = true,
          )
        }
        if (state.capabilities.isNotEmpty()) {
          item { FluidSectionHeader(title = "Funzionalità disponibili") }
          // Un gruppo, come ogni altro elenco dell'app: erano righe sciolte appoggiate sul fondale.
          fluidGlassGroups(state.capabilities, key = "settings:capabilities") { capability -> CapabilityRow(capability) }
        }
        // Le opere di terze parti che il Fluid Engine porta dentro l'APK. L'Apache-2.0 del vetro e
        // la OFL di Inter chiedono che l'avviso viaggi con la distribuzione: un file di licenza in
        // un repository non e' la distribuzione. L'elenco vive nell'engine, quindi non puo' restare
        // indietro qui mentre e' aggiornato altrove.
        item { FluidSectionHeader(title = "Ringraziamenti") }
        item { CieContributionCredit() }
        fluidLicensesSection(
          licences = (FluidEngineLicenses + additionalLicenses).distinctBy { it.name to it.licence },
        )
      }

      if (section == SettingsSection.Diagnostics) {
        val localChannelStates = listOf(
          state.settings.notificationPreferences.homework,
          state.settings.notificationPreferences.communications,
          state.settings.notificationPreferences.absences,
          state.settings.notificationPreferences.grades,
          state.settings.notificationPreferences.agenda,
          state.settings.notificationPreferences.notes,
          state.settings.notificationPreferences.test,
          state.settings.notificationPreferences.liveTimetable,
        )
        item {
          RuntimeStateCard(
            runtimeState = state.runtimeState,
            notificationsEnabled = state.settings.notificationsEnabled,
            periodicSyncEnabled = state.settings.periodicSyncEnabled,
            enabledLocalChannels = localChannelStates.count { it },
            totalLocalChannels = localChannelStates.size,
            enabledSystemChannels = state.runtimeState.channels.count { it.enabled },
            totalSystemChannels = state.runtimeState.channels.size,
            onRequestPermission = {
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                allowLeaving()
                permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
              }
            },
            onOpenNotificationSettings = {
              allowLeaving()
              context.openAppNotificationSettings()
            },
          )
        }
        items(state.runtimeState.channels, key = { it.id }) { channel ->
          SettingToggleRow(
            title = channel.label.ifBlank { channel.id },
            subtitle = channelSubtitle(channel, state.settings),
            checked = channelEnabledInSettings(channel.id, state.settings),
            onCheckedChange = { viewModel.setNotificationCategoryEnabled(channel.id, it) },
            badge = {
              FluidButton(
                text = "Android",
                onClick = {
                  allowLeaving()
                  context.openChannelNotificationSettings(channel.id)
                },
                style = FluidButtonStyle.Plain,
              )
            },
          )
        }
        item {
          FluidButton(
            text = "Invia notifica di test",
            onClick = viewModel::sendTestNotification,
            style = FluidButtonStyle.Tinted,
            fillWidth = true,
          )
        }
      }

      // Su due pannelli il messaggio sta una volta sola, nella sezione che l'ha prodotto: l'indice
      // accanto lo ripeteva identico.
      if (!paneMode || section != null) {
        state.lastMessage?.let { message ->
          item {
            FluidInlineMessage(message = message, title = "Impostazioni", onDismiss = viewModel::clearMessage)
          }
        }
      }
    }
  }

  Box(modifier = modifier.fillMaxSize()) {
    BackHandler(enabled = twoPane && sectionStack.size > 1) {
      popSection()
    }
    FluidListDetailScaffold(
      ambient = FeatureIdentity.Settings.ambient(),
      modifier = Modifier.fillMaxSize(),
      list = { isTwoPane ->
        if (twoPane != isTwoPane) twoPane = isTwoPane
        if (isTwoPane) {
          settingsPage(null, true)
        } else {
          // Una sezione e' una pagina figlia vera: stessa pila opaca delle rotte, e il back (tasto, gesto
          // dal bordo, back di sistema) sta sotto il dito. La sezione si chiude quando l'host chiama onBack.
          FluidPageHost(
            stack = listOf(SettingsRootPage) + sectionStack,
            onBack = popSection,
            modifier = Modifier.fillMaxSize(),
          ) { page ->
            settingsPage(SettingsSection.entries.firstOrNull { it.name == page }, false)
          }
        }
      },
      detail = {
        FluidDetailContent(item = paneSection, order = { it.ordinal }) { shown ->
          settingsPage(shown, true)
        }
      },
    )

    // Dichiarato sempre, visibile a comando, come ogni pop-up che nasce da una riga.
    FluidGlassModalPortal(
      item = editingSubject,
      onDismissRequest = { editingSubject = null },
      origin = { editingOrigin },
      paneTitle = "Colore della materia",
    ) { row ->
      SubjectColorPicker(
        row = row,
        onSelect = { color -> viewModel.setSubjectColor(row.key, color.toArgb()) },
        onReset = { viewModel.setSubjectColor(row.key, null) },
      )
    }

    val activeConflict = activeConflictKey?.let { (spaceIdValue, recordId, field) ->
      userSyncState.conflicts.firstOrNull {
        it.spaceId.value == spaceIdValue && it.recordId == recordId && it.field == field
      }
    }
    val activeConflictChoice = remember(activeConflict) {
      activeConflict?.takeIf { it.versions.size >= 2 }?.let { conflict ->
        FluidVersionChoice(
          title = conflict.title,
          key = Triple(conflict.spaceId.value, conflict.recordId, conflict.field),
          versions = conflict.versions.map { v ->
            FluidVersion(
              id = v.revision,
              source = v.source,
              timeMillis = v.timeMillis,
              text = v.text,
              current = v.current,
            )
          },
        )
      }
    }
    FluidVersionChoiceSheet(
      choice = activeConflictChoice,
      onDecision = { decision ->
        val current = activeConflict ?: return@FluidVersionChoiceSheet
        viewModel.resolveUserSyncConflict(current, decision) { shouldClose ->
          if (shouldClose) activeConflictKey = null
        }
      },
      onDismissRequest = { activeConflictKey = null },
      labels = FluidVersionLabels(),
    )

    if (rootConfirmation == null) {
      FluidFullScreenConfirmation(
        visible = backupConfirmation != null,
        title = backupConfirmation?.title.orEmpty(),
        subtitle = backupConfirmation?.subtitle,
        preset = FluidConfirmationPreset.Saved,
        onDismiss = viewModel::dismissBackupConfirmation,
      )
    }
  }
}

/**
 * Il colore di una materia: l'anteprima di un blocco dell'orario, perche' un colore si sceglie per
 * come verra' letto e non per come sta in un pallino, e sotto i colori possibili.
 *
 * Ogni tocco si applica subito, come l'accento: non c'e' un "Salva", c'e' solo da chiudere.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubjectColorPicker(
  row: SubjectColorRow,
  onSelect: (Color) -> Unit,
  onReset: () -> Unit,
) {
  val palette = subjectPalette()
  val current = palette.baseForKey(row.key)
  // All'anteprima basta un nome qualunque della famiglia: la palette risolve per chiave.
  val sample = SubjectKeys.familyLabel(row.key) ?: row.label
  Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
    SubjectBlock(subject = sample, modifier = Modifier.fillMaxWidth()) {
      Text(text = "8:00 – 9:00", style = MaterialTheme.typography.labelMedium)
      Text(text = row.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    }
    FlowRow(
      modifier = Modifier.selectableGroup(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      SubjectSwatches.forEach { swatch ->
        FluidColorDot(
          color = swatch.color,
          selected = swatch.color == current,
          onClick = { onSelect(swatch.color) },
          label = swatch.label,
          // Il bianco e l'avorio sul fondo chiaro: senza contorno il pallino non c'e'.
          modifier = if (palette.needsOutline(swatch.color)) {
            Modifier.drawWithContent {
              drawContent()
              drawCircle(color = palette.outline, radius = 15.dp.toPx(), style = Stroke(width = 1.dp.toPx()))
            }
          } else {
            Modifier
          },
        )
      }
    }
    FluidButton(
      text = "Ripristina predefinito",
      onClick = onReset,
      style = FluidButtonStyle.Tinted,
      enabled = palette.isOverridden(row.key),
      fillWidth = true,
    )
  }
}

/** La pagina radice della pila delle impostazioni (le altre hanno il nome della sezione). */
private const val SettingsRootPage = "root"

@Composable
private fun RuntimeStateCard(
  runtimeState: NotificationRuntimeState,
  notificationsEnabled: Boolean,
  periodicSyncEnabled: Boolean,
  enabledLocalChannels: Int,
  totalLocalChannels: Int,
  enabledSystemChannels: Int,
  totalSystemChannels: Int,
  onRequestPermission: () -> Unit,
  onOpenNotificationSettings: () -> Unit,
) {
  val isError = notificationsEnabled && (!runtimeState.permissionGranted || !runtimeState.appNotificationsEnabled)
  FluidCard(
    highlighted = isError,
    glass = true,
  ) {
    Text(
      "Diagnostica notifiche",
      style = MaterialTheme.typography.titleMedium,
      color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    )
    FlowRow(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FluidStatusBadge(
        label = if (notificationsEnabled) "APP ATTIVA" else "APP SPENTA",
        tone = if (notificationsEnabled) FluidTone.Success else FluidTone.Warning,
      )
      FluidStatusBadge(
        label = if (runtimeState.permissionGranted) "PERMESSO CONCESSO" else "PERMESSO NEGATO",
        tone = if (runtimeState.permissionGranted) FluidTone.Success else FluidTone.Warning,
      )
      FluidStatusBadge(
        label = if (runtimeState.appNotificationsEnabled) "SISTEMA ATTIVO" else "SISTEMA SPENTO",
        tone = if (runtimeState.appNotificationsEnabled) FluidTone.Success else FluidTone.Warning,
      )
      FluidStatusBadge(
        label = if (periodicSyncEnabled) "SYNC ATTIVA" else "SYNC SPENTA",
        tone = if (periodicSyncEnabled) FluidTone.Success else FluidTone.Warning,
      )
    }
    Text(
      "Permesso di sistema: ${if (runtimeState.permissionGranted) "Concesso" else "Negato"}",
      style = MaterialTheme.typography.bodyMedium
    )
    Text(
      "Notifiche di sistema: ${if (runtimeState.appNotificationsEnabled) "Abilitate" else "Disabilitate"}",
      style = MaterialTheme.typography.bodyMedium
    )
    Text(
      "Categorie app attive: $enabledLocalChannels/$totalLocalChannels",
      style = MaterialTheme.typography.bodyMedium
    )
    Text(
      "Canali Android attivi: $enabledSystemChannels/$totalSystemChannels",
      style = MaterialTheme.typography.bodyMedium
    )
    
    FlowRow(
      modifier = Modifier.padding(top = 4.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (notificationsEnabled && !runtimeState.permissionGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        FluidButton(
          text = "Richiedi permesso",
          onClick = onRequestPermission,
          style = FluidButtonStyle.Tinted,
        )
      }
      FluidButton(
        text = "Impostazioni Android",
        onClick = onOpenNotificationSettings,
        style = FluidButtonStyle.Tinted,
      )
    }
    if (notificationsEnabled && !runtimeState.appNotificationsEnabled) {
      Text(
        "Vai nelle impostazioni di Android per riabilitare le notifiche dell'app.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(top = 8.dp)
      )
    }
  }
}

@Composable
private fun SettingToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  enabled: Boolean = true,
  icon: @Composable (() -> Unit)? = null,
  badge: @Composable (() -> Unit)? = null,
) {
  FluidCard(
    modifier = Modifier
      .semantics(mergeDescendants = true) {}
      .toggleable(
        value = checked,
        enabled = enabled,
        role = Role.Switch,
        onValueChange = onCheckedChange,
      ),
    glass = true,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      icon?.invoke()
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      badge?.invoke()
      // Un interruttore vero, non decorativo (engine 3.0.4): il pomello si prende e si trascina. Un
      // tocco altrove sulla card commuta come prima.
      FluidSwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
      )
    }
  }
}

internal fun effectiveAccentMode(
  settings: AppSettings,
  dynamicColorSupported: Boolean,
): AccentMode = when {
  settings.accentMode == AccentMode.DYNAMIC &&
    (!dynamicColorSupported || !settings.dynamicColorEnabled) -> AccentMode.BRAND
  else -> settings.accentMode
}

private fun ThemeMode.label(): String {
  return when (this) {
    ThemeMode.SYSTEM -> "Sistema"
    ThemeMode.LIGHT -> "Chiaro"
    ThemeMode.DARK -> "Scuro"
    ThemeMode.AMOLED -> "AMOLED"
  }
}

private fun channelEnabledInSettings(
  channelId: String,
  settings: AppSettings,
): Boolean {
  return when (channelId) {
    HomeworkChannelId -> settings.notificationPreferences.homework
    CommunicationsChannelId -> settings.notificationPreferences.communications
    AbsencesChannelId -> settings.notificationPreferences.absences
    GradesChannelId -> settings.notificationPreferences.grades
    AgendaChannelId -> settings.notificationPreferences.agenda
    NotesChannelId -> settings.notificationPreferences.notes
    TestChannelId -> settings.notificationPreferences.test
    LiveTimetableChannelId -> settings.notificationPreferences.liveTimetable
    else -> false
  }
}

private fun channelSubtitle(
  channel: NotificationChannelStatus,
  settings: AppSettings,
): String {
  val system = if (channel.enabled) "abilitato" else "disabilitato"
  val app = if (channelEnabledInSettings(channel.id, settings)) "categoria app attiva" else "categoria app disattivata"
  return "Canale Android $system / $app."
}

private fun Context.openAppNotificationSettings() {
  val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
      .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
  } else {
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
      .setData(Uri.parse("package:$packageName"))
  }
  startSettingsActivity(intent)
}

private fun Context.openChannelNotificationSettings(channelId: String) {
  val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
    Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
      .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
      .putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
  } else {
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
      .setData(Uri.parse("package:$packageName"))
  }
  startSettingsActivity(intent)
}

private fun Context.startSettingsActivity(intent: Intent) {
  val safeIntent = intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  try {
    startActivity(safeIntent)
  } catch (_: ActivityNotFoundException) {
    startActivity(
      Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        .setData(Uri.parse("package:$packageName"))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
  }
}

@Composable
private fun CapabilityRow(capability: FeatureCapability) {
  val tone = when {
    !capability.enabled -> FluidTone.Warning
    capability.mode == FeatureCapabilityMode.DIRECT_PORTAL -> FluidTone.Info
    capability.mode == FeatureCapabilityMode.GATEWAY -> FluidTone.Warning
    capability.mode == FeatureCapabilityMode.TENANT_OPTIONAL -> FluidTone.Neutral
    else -> FluidTone.Success
  }
  FluidListRow(
    title = capability.feature.displayName(),
    subtitle = capability.detail ?: "Nessun dettaglio disponibile.",
    eyebrow = capability.label.ifBlank { null },
    tone = tone,
    badge = { FluidStatusBadge(capability.mode.displayName(), tone = tone) },
  )
}

/**
 * Il nome di una funzione del registro come lo dice una persona. Erano i nomi dell'enum —
 * "LOGIN SESSION", "NOTICEBOARD UPLOAD" — cioe' il codice mostrato come testo.
 */
internal fun RegistroFeature.displayName(): String = when (this) {
  RegistroFeature.LOGIN_SESSION -> "Accesso e sessione"
  RegistroFeature.PROFILE -> "Profilo"
  RegistroFeature.GRADES -> "Voti"
  RegistroFeature.PERIODS -> "Periodi"
  RegistroFeature.SUBJECTS -> "Materie"
  RegistroFeature.AGENDA -> "Agenda"
  RegistroFeature.HOMEWORKS -> "Compiti"
  RegistroFeature.LESSONS -> "Lezioni"
  RegistroFeature.ABSENCES -> "Assenze"
  RegistroFeature.ABSENCE_JUSTIFICATIONS -> "Giustificazioni"
  RegistroFeature.NOTICEBOARD -> "Bacheca"
  RegistroFeature.NOTICEBOARD_REPLY -> "Risposte in bacheca"
  RegistroFeature.NOTICEBOARD_JOIN -> "Adesioni in bacheca"
  RegistroFeature.NOTICEBOARD_UPLOAD -> "Allegati in bacheca"
  RegistroFeature.NOTES -> "Note disciplinari"
  RegistroFeature.MATERIALS -> "Didattica"
  RegistroFeature.DOCUMENTS -> "Documenti"
  RegistroFeature.SCHOOLBOOKS -> "Libri"
  RegistroFeature.MEETINGS -> "Colloqui"
  RegistroFeature.NOTIFICATIONS -> "Notifiche"
  RegistroFeature.PREVIOUS_SCHOOL_YEAR -> "Anni precedenti"
  RegistroFeature.SPORTELLO -> "Sportello"
  RegistroFeature.QUESTIONNAIRES -> "Questionari"
}

/** Da dove arriva: il registro ufficiale, il portale web, il gateway, o la scuola. */
internal fun FeatureCapabilityMode.displayName(): String = when (this) {
  FeatureCapabilityMode.DIRECT_REST -> "REGISTRO"
  FeatureCapabilityMode.DIRECT_PORTAL -> "PORTALE"
  FeatureCapabilityMode.GATEWAY -> "GATEWAY"
  FeatureCapabilityMode.TENANT_OPTIONAL -> "DIPENDE DALLA SCUOLA"
  FeatureCapabilityMode.UNSUPPORTED -> "NON DISPONIBILE"
}

/**
 * Cosa e' arrivato con il backup, in una frase.
 *
 * Elenca solo le parti che hanno un contenuto: un backup senza voti non dice "0 voti", perche' uno
 * zero in un elenco di successi si legge come un errore. Gli anni dei voti sono nominati apposta —
 * "487 voti" non dimostra niente, "487 voti (2024-2025, 2025-2026)" dimostra che l'anno scorso e'
 * arrivato, ed e' l'unico motivo per cui i voti stanno nel backup.
 *
 * E' una funzione pura e non un `buildString` dentro il ViewModel perche' e' testo che l'utente
 * legge nel momento in cui vuole sapere se ha riavuto i suoi dati: e' copy, e va provata come copy.
 */
internal fun AppBackupImportSummary.describe(): String {
  val parts = buildList {
    if (settingsImported) add("impostazioni")
    if (timetableTemplates > 0) add(countLabel(timetableTemplates, "orario", "orari"))
    if (subjectGoals > 0) add(plural(subjectGoals, "obiettivo", "obiettivi"))
    if (customEvents > 0) add(plural(customEvents, "evento", "eventi"))
    if (grades > 0) {
      val years = gradeSchoolYears.takeIf { it.isNotEmpty() }?.joinToString(", ")
      add(plural(grades, "voto", "voti") + if (years != null) " ($years)" else "")
    }
    if (seenGrades > 0) add(countLabel(seenGrades, "già visto", "già visti"))
    if (scoreSnapshots > 0) add(plural(scoreSnapshots, "punteggio", "punteggi"))
  }
  if (parts.isEmpty()) return "Backup importato, ma non conteneva dati da ripristinare."
  return buildString {
    append("Backup importato: ")
    append(parts.joinToString(", "))
    append(".")
    if (skippedForeignStudentGrades > 0) {
      append(" ")
      append(skippedForeignStudentGrades)
      append(" voti appartengono a un altro profilo e non sono visibili con questo account.")
    }
  }
}

private fun plural(count: Int, singular: String, plural: String): String =
  "$count " + if (count == 1) singular else plural
