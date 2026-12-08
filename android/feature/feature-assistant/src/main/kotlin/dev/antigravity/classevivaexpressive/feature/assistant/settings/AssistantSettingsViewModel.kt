package dev.antigravity.classevivaexpressive.feature.assistant.settings

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.assistant.pampai.AriaBridgeGateway
import dev.antigravity.classevivaexpressive.core.assistant.pampai.LegacyAssistantChatMigrator
import dev.antigravity.classevivaexpressive.core.assistant.pampai.LegacyChatMigrationSummary
import dev.antigravity.classevivaexpressive.core.domain.model.AuthRepository
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistStatus
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTexts
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Stato della sezione Impostazioni -> Aria (Solo Aria via PampAI + migrazione chat F8.148). */
data class AssistantSettingsUiState(
  val status: AiAssistStatus? = null,
  val checking: Boolean = false,
  val legacyConversationsCount: Int = 0,
  val migrationActionState: FluidActionState = FluidActionState.Idle,
  val lastMigration: LegacyChatMigrationSummary? = null,
  val migrationFeedback: String? = null,
  val migrationFeedbackIsError: Boolean = false,
  val installHint: String? = null,
) {
  val entry: AiAssistEntry get() = AiAssistEntry.of(status, ITALIAN_TAG)
  val isReady: Boolean get() = status?.ready == true
  val canOpenPampai: Boolean get() = status?.hostPackage != null

  companion object {
    const val ITALIAN_TAG = "it"
  }
}

sealed interface AssistantSettingsEffect {
  data class OpenExternalIntent(val intent: Intent) : AssistantSettingsEffect
  data class MigrationConfirmed(val title: String, val subtitle: String) : AssistantSettingsEffect
}

/**
 * ViewModel di Impostazioni -> Aria.
 *
 * Nessuna chiave locale, nessun modello BYOK: verifica PampAI (`AiAssistClient.check`) e gestisce
 * il trasferimento idempotente delle vecchie chat Room tramite `assist_import` (F8.148),
 * isolando sempre l'esito e i job per `studentId` e `authenticationEpoch`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AssistantSettingsViewModel @Inject constructor(
  private val gateway: AriaBridgeGateway,
  private val migrator: LegacyAssistantChatMigrator,
  private val authRepository: AuthRepository,
) : ViewModel() {

  private val statusFlow = MutableStateFlow<AiAssistStatus?>(null)
  private val checkingFlow = MutableStateFlow(false)
  private val migrationActionFlow = MutableStateFlow<FluidActionState>(FluidActionState.Idle)
  private val lastMigrationFlow = MutableStateFlow<LegacyChatMigrationSummary?>(null)
  private val feedbackFlow = MutableStateFlow<Pair<String, Boolean>?>(null)
  private val installHintFlow = MutableStateFlow<String?>(null)

  private val _effects = MutableSharedFlow<AssistantSettingsEffect>(extraBufferCapacity = 8)
  val effects: SharedFlow<AssistantSettingsEffect> = _effects.asSharedFlow()

  private var migrationJob: Job? = null
  private var observedSessionKey: Pair<String?, Long> =
    authRepository.session.value?.studentId to authRepository.authenticationEpoch()

  private val legacyCountFlow = authRepository.session.flatMapLatest { session ->
    val studentId = session?.studentId?.takeIf(String::isNotBlank)
    if (studentId == null) flowOf(0) else migrator.observeLegacyCount(studentId)
  }

  private val statusAndCount = combine(
    statusFlow,
    checkingFlow,
    legacyCountFlow,
  ) { status, checking, legacyCount ->
    Triple(status, checking, legacyCount)
  }

  val state: StateFlow<AssistantSettingsUiState> = combine(
    statusAndCount,
    migrationActionFlow,
    lastMigrationFlow,
    feedbackFlow,
    installHintFlow,
  ) { (status, checking, legacyCount), actionState, lastMigration, feedback, installHint ->
    AssistantSettingsUiState(
      status = status,
      checking = checking,
      legacyConversationsCount = legacyCount,
      migrationActionState = actionState,
      lastMigration = lastMigration,
      migrationFeedback = feedback?.first,
      migrationFeedbackIsError = feedback?.second == true,
      installHint = installHint,
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AssistantSettingsUiState())

  init {
    refreshStatus()
    viewModelScope.launch {
      authRepository.session.collect { session ->
        val nextKey = session?.studentId to authRepository.authenticationEpoch()
        if (nextKey != observedSessionKey) {
          observedSessionKey = nextKey
          resetMigrationForSessionChange()
        }
      }
    }
  }

  private fun resetMigrationForSessionChange() {
    migrationJob?.cancel()
    migrationJob = null
    migrationActionFlow.value = FluidActionState.Idle
    lastMigrationFlow.value = null
    feedbackFlow.value = null
  }

  fun refreshStatus() {
    viewModelScope.launch {
      checkingFlow.value = true
      installHintFlow.value = null
      statusFlow.value = runCatching { gateway.check() }.getOrElse {
        AiAssistStatus(ready = false, error = AiAssistError(AiAssistError.NotInstalled))
      }
      checkingFlow.value = false
    }
  }

  fun openPrimaryPampaiAction() {
    val current = statusFlow.value
    val entry = AiAssistEntry.of(current, AssistantSettingsUiState.ITALIAN_TAG)
    when {
      entry.enabled || entry.action == AiAssistEntry.ActionOpen -> {
        val intent = gateway.openIntent()
        if (intent != null) {
          installHintFlow.value = null
          _effects.tryEmit(AssistantSettingsEffect.OpenExternalIntent(intent))
        } else {
          installHintFlow.value = AiAssistTexts.installHint(AssistantSettingsUiState.ITALIAN_TAG)
        }
      }
      entry.action == AiAssistEntry.ActionInstall || entry.action == AiAssistEntry.ActionUpdate -> {
        val intent = gateway.installIntent()
        if (intent != null) {
          installHintFlow.value = null
          _effects.tryEmit(AssistantSettingsEffect.OpenExternalIntent(intent))
        } else {
          installHintFlow.value = AiAssistTexts.installHint(AssistantSettingsUiState.ITALIAN_TAG)
        }
      }
    }
  }

  fun migrateLegacyChats() {
    val studentId = authRepository.session.value?.studentId?.takeIf(String::isNotBlank) ?: return
    val authEpoch = authRepository.authenticationEpoch()
    if (migrationJob?.isActive == true || migrationActionFlow.value is FluidActionState.Working) return
    migrationJob = viewModelScope.launch {
      migrationActionFlow.value = FluidActionState.Working()
      feedbackFlow.value = null
      val summary = try {
        migrator.migrateForStudent(studentId, expectedAuthEpoch = authEpoch)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Throwable) {
        if (sessionMatches(studentId, authEpoch)) {
          migrationActionFlow.value = FluidActionState.Failed
          feedbackFlow.value = "Impossibile completare il trasferimento adesso. Le chat locali restano al sicuro su questo dispositivo." to true
        }
        return@launch
      }

      if (!sessionMatches(studentId, authEpoch) || summary.abortedBySessionChange) {
        resetMigrationForSessionChange()
        return@launch
      }

      lastMigrationFlow.value = summary
      val topError = summary.topLevelError
      val threadError = summary.firstThreadError

      when {
        topError != null -> {
          val message = topError.message(AssistantSettingsUiState.ITALIAN_TAG)
          migrationActionFlow.value = FluidActionState.Failed
          feedbackFlow.value = "$message. Le tue chat locali non sono state eliminate." to true
        }
        summary.allTransferred && summary.confirmedCount > 0 -> {
          migrationActionFlow.value = FluidActionState.Idle
          val subtitle = if (summary.confirmedCount == 1) {
            "1 conversazione trasferita in PampAI («Dalle app»)."
          } else {
            "${summary.confirmedCount} conversazioni trasferite in PampAI («Dalle app»)."
          }
          feedbackFlow.value = subtitle to false
          _effects.tryEmit(
            AssistantSettingsEffect.MigrationConfirmed(
              title = "Chat trasferite",
              subtitle = subtitle,
            ),
          )
        }
        summary.remainingCount > 0 -> {
          migrationActionFlow.value = FluidActionState.Failed
          feedbackFlow.value = buildRemainingFeedback(summary, threadError) to true
        }
        else -> {
          migrationActionFlow.value = FluidActionState.Idle
          feedbackFlow.value = "Nessuna chat da trasferire." to false
        }
      }
    }
  }

  private fun sessionMatches(studentId: String, authEpoch: Long): Boolean =
    authRepository.session.value?.studentId == studentId &&
      authRepository.authenticationEpoch() == authEpoch

  private fun buildRemainingFeedback(
    summary: LegacyChatMigrationSummary,
    threadError: AiAssistError?,
  ): String = buildString {
    if (summary.deletedLocallyCount > 0) {
      append("Trasferite ${summary.deletedLocallyCount} chat su ${summary.transferableCount}. ")
    }
    if (summary.oversizedCount > 0) {
      val label = if (summary.oversizedCount == 1) "1 conversazione supera" else "${summary.oversizedCount} conversazioni superano"
      append("$label i limiti di importazione e resta intatta su questo dispositivo. ")
    }
    val specific = threadError?.takeUnless {
      it.code == AiAssistError.TooLarge && summary.oversizedCount == summary.remainingCount
    }
    if (specific != null) {
      append(specific.message(AssistantSettingsUiState.ITALIAN_TAG))
      append(". ")
    }
    val retryableCount = (summary.remainingCount - summary.oversizedCount).coerceAtLeast(0)
    if (retryableCount > 0) {
      append("$retryableCount restano al sicuro su questo dispositivo: puoi riprovare senza creare duplicati.")
    }
  }.trim()
}
