package dev.antigravity.classevivaexpressive.core.assistant.runtime

import dev.antigravity.classevivaexpressive.core.assistant.actions.ActionOutcome
import dev.antigravity.classevivaexpressive.core.assistant.actions.ActionResult
import dev.antigravity.classevivaexpressive.core.assistant.actions.AssistantAction
import dev.antigravity.classevivaexpressive.core.assistant.actions.AssistantActionSink
import dev.antigravity.classevivaexpressive.core.assistant.actions.NavigationRequest
import dev.antigravity.classevivaexpressive.core.assistant.actions.RefreshSection
import dev.antigravity.classevivaexpressive.core.domain.model.AbsencesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.AccentMode
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaRepository
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkRepository
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SettingsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.joinPending
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

/**
 * Esecutore delle azioni chieste dai tool federati (`RegistroToolHostProvider`).
 *
 * Tutte le azioni con conferma arrivano qui pre-confermate da PampAI/Aria tramite
 * [performPreConfirmed]: il cancello di conferma vive in PampAI. Chiamate dirette a [perform] per
 * azioni che richiedono conferma falliscono chiuse ([ActionOutcome.UNAVAILABLE]).
 */
@Singleton
class AssistantActionExecutor @Inject constructor(
  private val settings: SettingsRepository,
  private val communications: CommunicationsRepository,
  private val agenda: AgendaRepository,
  private val grades: GradesRepository,
  private val homework: HomeworkRepository,
  private val lessons: LessonsRepository,
  private val absences: AbsencesRepository,
  private val materials: MaterialsRepository,
  private val documents: DocumentsRepository,
  private val dashboard: DashboardRepository,
  private val schoolYear: SchoolYearRepository,
) : AssistantActionSink {

  private val navigationFlow = MutableStateFlow<NavigationRequest?>(null)

  /** L'ultima pagina chiesta e non ancora aperta: `MainApp` la consuma con [consumeNavigation]. */
  val navigation: StateFlow<NavigationRequest?> = navigationFlow

  fun consumeNavigation(): NavigationRequest? {
    val request = navigationFlow.value
    navigationFlow.value = null
    return request
  }

  /**
   * Esegue senza chiedere: la conferma l'ha gia' raccolta PampAI/Aria prima della chiamata sul bridge.
   */
  suspend fun performPreConfirmed(action: AssistantAction): ActionResult = try {
    execute(action)
  } catch (e: CancellationException) {
    throw e
  } catch (e: Throwable) {
    ActionResult(ActionOutcome.FAILED, e.message)
  }

  override suspend fun perform(action: AssistantAction): ActionResult {
    if (action.needsConfirmation) {
      return ActionResult(ActionOutcome.UNAVAILABLE)
    }
    return performPreConfirmed(action)
  }

  private suspend fun execute(action: AssistantAction): ActionResult = when (action) {
    is AssistantAction.Open -> {
      navigationFlow.value = NavigationRequest(action.page, action.itemId)
      ActionResult(ActionOutcome.DONE, "aperta la pagina ${action.page.label}${action.itemId?.let { " sul dettaglio $it" } ?: ""}")
    }
    is AssistantAction.SetTheme -> {
      settings.updateThemeMode(action.mode)
      done(action)
    }
    is AssistantAction.SetAccent -> {
      settings.updateAccentMode(action.mode)
      if (action.mode == AccentMode.CUSTOM_PRESET && action.presetName != null) settings.updateCustomAccent(action.presetName)
      done(action)
    }
    is AssistantAction.SetDynamicColor -> {
      settings.setDynamicColorEnabled(action.enabled)
      done(action)
    }
    is AssistantAction.SetAmoled -> {
      settings.setAmoledEnabled(action.enabled)
      done(action)
    }
    is AssistantAction.SetNotifications -> {
      settings.setNotificationsEnabled(action.enabled)
      done(action)
    }
    is AssistantAction.SetNotificationCategory -> {
      settings.setNotificationCategoryEnabled(action.channelId, action.enabled)
      done(action)
    }
    is AssistantAction.SetPeriodicSync -> {
      settings.setPeriodicSyncEnabled(action.enabled)
      done(action)
    }
    AssistantAction.MarkAllRead -> communications.markAllAsRead().fold({ ActionResult(ActionOutcome.DONE) }, { ActionResult(ActionOutcome.FAILED, it.message) })
    is AssistantAction.MarkRead -> communications.markCommunicationRead(action.communicationId).fold({ ActionResult(ActionOutcome.DONE) }, { ActionResult(ActionOutcome.FAILED, it.message) })
    is AssistantAction.Acknowledge -> {
      val detail = communications.getCommunicationDetail(action.pubId, action.evtCode).getOrElse { return ActionResult(ActionOutcome.FAILED, it.message) }
      if (!detail.canSignFromList) {
        ActionResult(ActionOutcome.FAILED, "Non risulta una firma in attesa. Controlla la circolare in Bacheca.")
      } else {
        communications.acknowledgeCommunication(detail).fold({ ActionResult(ActionOutcome.DONE) }, { ActionResult(ActionOutcome.FAILED, it.message) })
      }
    }
    is AssistantAction.AddCustomEvent -> {
      if (action.expectedAuthenticationEpoch != null) agenda.addScopedCustomEvent(action.event, action.expectedAuthenticationEpoch, action.expectedDataEpoch)
      else agenda.addCustomEvent(action.event)
      ActionResult(ActionOutcome.DONE)
    }
    is AssistantAction.SaveGoal -> {
      grades.saveSubjectGoal(action.subject, action.periodCode, action.target)
      ActionResult(ActionOutcome.DONE)
    }
    is AssistantAction.Join -> {
      val detail = communications.getCommunicationDetail(action.pubId, action.evtCode).getOrElse { return ActionResult(ActionOutcome.FAILED, it.message) }
      if (!detail.communication.joinPending()) {
        ActionResult(ActionOutcome.FAILED, "Non risulta un'adesione in attesa. Controlla la circolare in Bacheca.")
      } else {
        communications.joinCommunication(detail).fold({ ActionResult(ActionOutcome.DONE) }, { ActionResult(ActionOutcome.FAILED, it.message) })
      }
    }
    is AssistantAction.MarkGradeSeen -> {
      grades.markGradeSeen(action.gradeId)
      ActionResult(ActionOutcome.DONE)
    }
    is AssistantAction.RemoveCustomEvent -> {
      agenda.removeCustomEvent(action.eventId)
      ActionResult(ActionOutcome.DONE)
    }
    is AssistantAction.RemoveGoal -> {
      grades.removeSubjectGoal(action.subject, action.periodCode)
      ActionResult(ActionOutcome.DONE)
    }
    is AssistantAction.SaveSlotOverride -> {
      lessons.saveSlotOverride(action.fingerprint, action.slot)
      ActionResult(ActionOutcome.DONE)
    }
    is AssistantAction.SelectSchoolYear -> {
      schoolYear.selectSchoolYear(action.year)
      ActionResult(ActionOutcome.DONE)
    }
    is AssistantAction.Refresh -> refresh(action.section)
  }

  private fun done(action: AssistantAction) = ActionResult(ActionOutcome.DONE, "fatto: ${action.title}")

  private suspend fun refresh(section: RefreshSection): ActionResult {
    val failures = mutableListOf<String>()
    val notes = linkedSetOf<String>()
    suspend fun run(name: String, block: suspend () -> Result<*>) {
      block().exceptionOrNull()?.let { error ->
        failures += "$name (${error.message ?: "errore"})"
        return
      }
      // Riesce anche senza rete, coi dati salvati: se il registro ha risposto lo dice solo lo stato.
      val status = dashboard.observeSyncStatus().first()
      val message = status.message?.trim()?.trimEnd('.')
      when (status.state) {
        SyncState.SYNCING -> Unit
        SyncState.IDLE -> if (message != null) notes += message
        else -> failures += "$name (${message ?: "errore"})"
      }
    }
    when (section) {
      RefreshSection.TUTTO -> {
        run("dashboard") { dashboard.refreshDashboard(force = true) }
        run("voti") { grades.refreshGrades(force = true) }
        run("agenda") { agenda.refreshAgenda(force = true) }
        run("compiti") { homework.refreshHomeworks(force = true) }
        run("orario") { lessons.refreshLessons(force = true) }
        run("bacheca") { communications.refreshCommunications(force = true) }
        run("assenze") { absences.refreshAbsences(force = true) }
      }
      RefreshSection.VOTI -> run("voti") { grades.refreshGrades(force = true) }
      RefreshSection.AGENDA -> run("agenda") { agenda.refreshAgenda(force = true) }
      RefreshSection.COMPITI -> run("compiti") { homework.refreshHomeworks(force = true) }
      RefreshSection.ORARIO -> run("orario") { lessons.refreshLessons(force = true) }
      RefreshSection.BACHECA -> run("bacheca") { communications.refreshCommunications(force = true) }
      RefreshSection.ASSENZE -> run("assenze") { absences.refreshAbsences(force = true) }
      RefreshSection.DIDATTICA -> run("didattica") { materials.refreshMaterials(force = true) }
      RefreshSection.DOCUMENTI -> run("documenti") { documents.refreshDocuments(force = true) }
    }
    return if (failures.isEmpty()) ActionResult(ActionOutcome.DONE, (listOf("dati aggiornati (${section.id})") + notes).joinToString(". "))
    else ActionResult(ActionOutcome.FAILED, "non aggiornati: ${failures.joinToString(", ")}")
  }
}
