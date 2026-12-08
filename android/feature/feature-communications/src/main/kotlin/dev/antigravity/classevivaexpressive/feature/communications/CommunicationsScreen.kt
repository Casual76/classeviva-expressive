package dev.antigravity.classevivaexpressive.feature.communications

import androidx.activity.compose.BackHandler
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.AriaPublishedPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureHero
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalFluidConfirmationState
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAriaOpener
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalSchoolFileViewer
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PublishAriaPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SchoolViewerFile
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.fluidengine.ui.fluid.fluidGlassGroups
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.NoteDetail
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardActionType
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import org.jsoup.Jsoup
import org.jsoup.safety.Safelist
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidDetailContent
import dev.antigravity.fluidengine.ui.fluid.FluidDetailPlaceholder
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidIndeterminateBar
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidCheckbox
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationPreset
import dev.antigravity.fluidengine.ui.fluid.FluidFullScreenConfirmation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroup
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupItem
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupSeparator
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassGroupMaxRows
import dev.antigravity.fluidengine.ui.fluid.FluidInputErrorPill
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidWebContent
import dev.antigravity.fluidengine.ui.fluid.FluidWebResponse
import dev.antigravity.fluidengine.ui.fluid.FluidWebSizing
import dev.antigravity.fluidengine.ui.fluid.fluidSweepOrigin
import dev.antigravity.fluidengine.ui.fluid.rememberFluidConfirmationState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidWebContentState
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.FluidDropletActionButton
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.Send
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.AttachFile
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.Campaign
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Gavel
import dev.antigravity.fluidengine.ui.fluid.icons.MarkEmailRead
import dev.antigravity.fluidengine.ui.fluid.icons.MarkEmailUnread
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSectionIndex
import dev.antigravity.fluidengine.ui.fluid.FluidSectionSelectionMotion
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.fluidExpandOrigin
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.fluid.FluidGlassTabs
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidSyncNotice
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.antigravity.classevivaexpressive.core.designsystem.theme.lastSyncLabel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.noticeMessage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.toFluid

private const val TAB_BOARD = "Comunicazioni"
private const val TAB_NOTES = "Note"
private const val FILTER_ALL = "Tutte"
private const val FILTER_UNREAD = "Non lette"
/** Le circolari che chiedono qualcosa: firmare, rispondere, aderire, caricare un file. */
private const val FILTER_TODO = "Da fare"
private val italianLocale: Locale = Locale.forLanguageTag("it-IT")

enum class CommunicationsMessageKind {
  Success,
  Error,
  Info,
}

data class CommunicationsMessage(
  val text: String,
  val kind: CommunicationsMessageKind,
)

internal fun CommunicationsMessageKind.toFluidNotificationTone(): FluidNotificationTone = when (this) {
  CommunicationsMessageKind.Success -> FluidNotificationTone.Success
  CommunicationsMessageKind.Error -> FluidNotificationTone.Error
  CommunicationsMessageKind.Info -> FluidNotificationTone.Info
}

data class PendingOpenAttachment(
  val uri: Uri,
  val fileName: String,
  val mimeType: String? = null,
  val sizeBytes: Long? = null,
  val identity: String? = null,
  val revision: String? = null,
)

data class CommunicationsUiState(
  val communications: List<Communication> = emptyList(),
  val notes: List<Note> = emptyList(),
  val selectedCommunication: CommunicationDetail? = null,
  val selectedNote: NoteDetail? = null,
  val lastMessage: CommunicationsMessage? = null,
  val isSubmittingAction: Boolean = false,
  val isRefreshing: Boolean = false,
  val pendingOpenAttachment: PendingOpenAttachment? = null,
  val attachmentDialog: AttachmentDownloadDialogState? = null,
  val syncStatus: SyncStatus = SyncStatus(),
)

/**
 * What the docked bar says about this screen once the title has gone.
 *
 * Only facts that change: a count that is zero says nothing worth cycling to, so it is left out
 * rather than shown as a reassuring "0".
 */
/**
 * What the docked bar says about this screen once the title has left it.
 *
 * Only things that ask for attention. A running total — how many notices exist in the board — is
 * true, is never actionable, and pushed the one number that *is* actionable out of view for as long
 * as it held the bar. If nothing here needs attention the bar has nothing to add, and says the name
 * of the page instead.
 */
internal fun buildCommunicationsFacets(
  communications: List<Communication>,
  notes: List<Note>,
): List<String> = buildList {
  val unread = communications.count { !it.read }
  if (unread > 0) add(if (unread == 1) "1 da leggere" else "$unread da leggere")
  // A notice asking to be signed, answered or joined is outstanding whether or not it has been
  // opened, so it is counted separately from the unread ones rather than folded into them.
  val pending = communications.count { it.needsAck || it.needsReply || it.needsJoin || it.needsFile }
  if (pending > 0) add(if (pending == 1) "1 da confermare" else "$pending da confermare")
  val unreadNotes = notes.count { !it.read }
  if (unreadNotes > 0) add(if (unreadNotes == 1) "1 nota nuova" else "$unreadNotes note nuove")
}

data class AttachmentDownloadDialogState(
  val fileName: String,
  val title: String,
  val message: String,
  val isWorking: Boolean,
  val isError: Boolean = false,
)

private data class CommunicationsRuntimeState(
  val isRefreshing: Boolean,
  val pendingOpenAttachment: PendingOpenAttachment?,
  val attachmentDialog: AttachmentDownloadDialogState?,
  val syncStatus: SyncStatus,
)

@HiltViewModel
class CommunicationsViewModel @Inject constructor(
  private val communicationsRepository: CommunicationsRepository,
  private val dashboardRepository: DashboardRepository,
) : ViewModel() {
  private val selectedCommunication = MutableStateFlow<CommunicationDetail?>(null)
  private val selectedNote = MutableStateFlow<NoteDetail?>(null)
  private val lastMessage = MutableStateFlow<CommunicationsMessage?>(null)
  private val isSubmittingAction = MutableStateFlow(false)
  private val isRefreshing = MutableStateFlow(false)
  private val pendingOpenAttachment = MutableStateFlow<PendingOpenAttachment?>(null)
  private val attachmentDialog = MutableStateFlow<AttachmentDownloadDialogState?>(null)
  private var detailRequest: Job? = null
  private var detailRequestVersion = 0L

  private val contentState = combine(
    communicationsRepository.observeCommunications(),
    communicationsRepository.observeNotes(),
    selectedCommunication,
  ) { communications, notes, communication ->
    // Il dettaglio e' una copia presa quando si apre, e aprirlo la segna letta: l'elenco lo
    // sapeva subito ("LETTA", zero da leggere), il dettaglio no, e continuava a offrire "Segna
    // come letta" accanto a una circolare gia' letta. Lo stato di lettura si prende dall'elenco.
    val reconciled = communication?.let { detail ->
      val listed = communications.firstOrNull { it.id == detail.communication.id }
      if (listed != null && listed.read && !detail.communication.read) {
        detail.copy(communication = detail.communication.copy(read = true))
      } else {
        detail
      }
    }
    Triple(communications, notes, reconciled)
  }

  val state = combine(
    contentState,
    selectedNote,
    lastMessage,
    isSubmittingAction,
    combine(
      isRefreshing,
      pendingOpenAttachment,
      attachmentDialog,
      dashboardRepository.observeDashboard(),
    ) { refreshing, openAttachment, dialog, dashboard ->
      CommunicationsRuntimeState(refreshing, openAttachment, dialog, dashboard.syncStatus)
    },
  ) { content, note, message, submitting, runtime ->
    val (communications, notes, communication) = content
    CommunicationsUiState(
      communications = communications,
      notes = notes,
      selectedCommunication = communication,
      selectedNote = note,
      lastMessage = message,
      isSubmittingAction = submitting,
      isRefreshing = runtime.isRefreshing,
      pendingOpenAttachment = runtime.pendingOpenAttachment,
      attachmentDialog = runtime.attachmentDialog,
      syncStatus = runtime.syncStatus,
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CommunicationsUiState())

  init {
    requestRefresh(force = false, showIndicator = false)
  }

  fun refresh() {
    requestRefresh(force = true, showIndicator = true)
  }

  fun openCommunication(pubId: String, evtCode: String) {
    val requestVersion = beginDetailRequest()
    selectedNote.value = null
    selectedCommunication.value = null
    detailRequest = viewModelScope.launch {
      val cached = state.value.communications.firstOrNull { it.pubId == pubId && it.evtCode == evtCode }
      if (cached != null) {
        selectedNote.value = null
        selectedCommunication.value = CommunicationDetail(
          communication = cached,
          content = cached.contentPreview.ifBlank { "Caricamento contenuto..." },
          actions = cached.actions,
        )
      }
      val result = communicationsRepository.getCommunicationDetail(pubId, evtCode).rethrowCancellation()
      currentCoroutineContext().ensureActive()
      if (requestVersion != detailRequestVersion) return@launch
      result
        .onSuccess {
          selectedNote.value = null
          selectedCommunication.value = it
        }
        .onFailure { error ->
          if (cached != null && cached.contentPreview.isBlank()) {
            selectedCommunication.value = selectedCommunication.value?.copy(
              content = "Contenuto completo non disponibile. Riprova ad aprire la comunicazione.",
            )
          }
          lastMessage.value = CommunicationsMessage(
            text = error.message ?: "Impossibile caricare il contenuto completo della comunicazione.",
            kind = CommunicationsMessageKind.Error,
          )
        }
    }
  }

  fun openNote(id: String, categoryCode: String) {
    val requestVersion = beginDetailRequest()
    selectedCommunication.value = null
    selectedNote.value = null
    detailRequest = viewModelScope.launch {
      val result = communicationsRepository.getNoteDetail(id, categoryCode).rethrowCancellation()
      currentCoroutineContext().ensureActive()
      if (requestVersion != detailRequestVersion) return@launch
      result
        .onSuccess {
          selectedCommunication.value = null
          selectedNote.value = it
        }
        .onFailure {
          lastMessage.value = CommunicationsMessage(
            text = it.message ?: "Impossibile aprire la nota.",
            kind = CommunicationsMessageKind.Error,
          )
        }
    }
  }

  fun downloadAttachment(attachment: RemoteAttachment) {
    viewModelScope.launch {
      communicationsRepository.queueDownload(attachment)
        .onSuccess {
          lastMessage.value = CommunicationsMessage(
            text = "Download avviato per ${attachment.name}",
            kind = CommunicationsMessageKind.Info,
          )
        }
        .onFailure {
          lastMessage.value = CommunicationsMessage(
            text = it.message ?: "Download fallito.",
            kind = CommunicationsMessageKind.Error,
          )
        }
    }
  }

  fun openAttachment(attachment: RemoteAttachment, context: Context) {
    if (isSubmittingAction.value) return
    isSubmittingAction.value = true
    viewModelScope.launch {
      val fileName = attachment.name.ifBlank { "allegato" }
      attachmentDialog.value = AttachmentDownloadDialogState(
        fileName = fileName,
        title = "Preparazione allegato",
        message = "Controllo la memoria locale. Se il file non è già salvato, lo scarico e lo conservo per 30 giorni.",
        isWorking = true,
      )
      try {
        communicationsRepository.resolveAttachmentLocalPath(attachment).rethrowCancellation()
          .onSuccess { path ->
            val localFile = java.io.File(path)
            runCatching {
              FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", localFile)
            }.onSuccess { uri ->
              attachmentDialog.value = AttachmentDownloadDialogState(
                fileName = fileName,
                title = "Allegato pronto",
                message = "Il file è disponibile in memoria locale. Lo apro ora.",
                isWorking = false,
              )
              val resolvedMime = attachment.mimeType?.takeIf(String::isNotBlank)
                ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
              pendingOpenAttachment.value = PendingOpenAttachment(
                uri = uri,
                fileName = fileName,
                mimeType = resolvedMime,
                sizeBytes = localFile.length().takeIf { it > 0L },
                identity = "comm:${attachment.id}",
                revision = "${localFile.length()}:${localFile.lastModified()}",
              )
            }.onFailure(::reportAttachmentOpenFailure)
          }
          .onFailure {
            val message = it.message ?: "Impossibile aprire l'allegato."
            attachmentDialog.value = AttachmentDownloadDialogState(
              fileName = fileName,
              title = "Download non riuscito",
              message = message,
              isWorking = false,
              isError = true,
            )
            lastMessage.value = CommunicationsMessage(message, CommunicationsMessageKind.Error)
          }
      } catch (cancelled: CancellationException) {
        attachmentDialog.value = null
        throw cancelled
      } finally {
        isSubmittingAction.value = false
      }
    }
  }

  fun clearPendingUri() {
    pendingOpenAttachment.value = null
    if (attachmentDialog.value?.isError != true) {
      attachmentDialog.value = null
    }
  }

  fun reportAttachmentOpenFailure(error: Throwable) {
    val current = attachmentDialog.value
    val message = error.message ?: "Nessuna app disponibile per aprire questo allegato."
    pendingOpenAttachment.value = null
    attachmentDialog.value = AttachmentDownloadDialogState(
      fileName = current?.fileName ?: "allegato",
      title = "Apertura non riuscita",
      message = message,
      isWorking = false,
      isError = true,
    )
    lastMessage.value = CommunicationsMessage(
      text = message,
      kind = CommunicationsMessageKind.Error,
    )
  }

  fun dismissAttachmentDialog() {
    if (attachmentDialog.value?.isWorking != true) {
      attachmentDialog.value = null
    }
  }

  fun acknowledge(detail: CommunicationDetail) = acknowledge(detail, onSent = {})

  internal fun acknowledge(detail: CommunicationDetail, onSent: (String) -> Unit) {
    runCommunicationAction(
      onSent = onSent,
      successMessage = "Conferma inviata.",
      errorMessage = "Non sono riuscito a confermare la comunicazione.",
    ) {
      communicationsRepository.acknowledgeCommunication(detail)
    }
  }

  fun reply(detail: CommunicationDetail, text: String) = reply(detail, text, onSent = {})

  internal fun reply(detail: CommunicationDetail, text: String, onSent: (String) -> Unit) {
    runCommunicationAction(
      onSent = onSent,
      successMessage = "Risposta inviata.",
      errorMessage = "Non sono riuscito a inviare la risposta.",
    ) {
      communicationsRepository.replyToCommunication(detail, text)
    }
  }

  fun join(detail: CommunicationDetail) = join(detail, onSent = {})

  internal fun join(detail: CommunicationDetail, onSent: (String) -> Unit) {
    runCommunicationAction(
      onSent = onSent,
      successMessage = "Adesione registrata.",
      errorMessage = "Non sono riuscito a completare l'adesione.",
    ) {
      communicationsRepository.joinCommunication(detail)
    }
  }

  fun upload(detail: CommunicationDetail, fileName: String, mimeType: String?, bytes: ByteArray) {
    runCommunicationAction(
      successMessage = "File inviato alla comunicazione.",
      errorMessage = "Non sono riuscito a caricare il file richiesto.",
    ) {
      communicationsRepository.uploadCommunicationFile(detail, fileName, mimeType, bytes)
    }
  }

  fun dismissDetail() {
    beginDetailRequest()
    selectedCommunication.value = null
    selectedNote.value = null
  }

  /** A later tap or dismissal owns the detail even if the earlier network call finishes late. */
  private fun beginDetailRequest(): Long {
    detailRequestVersion += 1L
    detailRequest?.cancel()
    detailRequest = null
    return detailRequestVersion
  }

  /**
   * Firma dal menu contestuale, senza aprire il dettaglio.
   *
   * La conferma vuole il [CommunicationDetail] (porta con se' l'URL di acknowledge), che la riga
   * di lista non ha: lo si recupera e si firma in un gesto solo. Il dettaglio NON viene mostrato —
   * chi voleva leggere avrebbe toccato la riga.
   */
  fun acknowledgeFromList(pubId: String, evtCode: String) =
    acknowledgeFromList(pubId, evtCode, onSent = {})

  internal fun acknowledgeFromList(pubId: String, evtCode: String, onSent: (String) -> Unit) {
    if (isSubmittingAction.value) return
    isSubmittingAction.value = true
    viewModelScope.launch {
      try {
        communicationsRepository.getCommunicationDetail(pubId, evtCode).rethrowCancellation()
        .onSuccess { detail ->
          communicationsRepository.acknowledgeCommunication(detail).rethrowCancellation()
            .onSuccess {
              onSent("Conferma inviata.")
              lastMessage.value = CommunicationsMessage(
                text = "Conferma inviata.",
                kind = CommunicationsMessageKind.Success,
              )
            }
            .onFailure {
              lastMessage.value = CommunicationsMessage(
                text = it.message ?: "Non sono riuscito a confermare la comunicazione.",
                kind = CommunicationsMessageKind.Error,
              )
            }
        }
        .onFailure {
          lastMessage.value = CommunicationsMessage(
            text = it.message ?: "Non sono riuscito a confermare la comunicazione.",
            kind = CommunicationsMessageKind.Error,
          )
        }
      } finally {
        isSubmittingAction.value = false
      }
    }
  }

  fun markAllAsRead() {
    if (isSubmittingAction.value) return
    isSubmittingAction.value = true
    viewModelScope.launch {
      try {
        communicationsRepository.markAllAsRead().rethrowCancellation()
          .onSuccess {
            lastMessage.value = CommunicationsMessage(
              text = "Tutte le comunicazioni segnate come lette.",
              kind = CommunicationsMessageKind.Success,
            )
          }
          .onFailure {
            lastMessage.value = CommunicationsMessage(
              text = it.message ?: "Errore durante l'operazione.",
              kind = CommunicationsMessageKind.Error,
            )
          }
      } finally {
        isSubmittingAction.value = false
      }
    }
  }

  fun markCommunicationRead(id: String) {
    if (isSubmittingAction.value) return
    isSubmittingAction.value = true
    viewModelScope.launch {
      try {
        markRead(id).onFailure { error ->
          lastMessage.value = CommunicationsMessage(
            error.message ?: "Errore durante l'operazione.",
            CommunicationsMessageKind.Error,
          )
        }
      } finally {
        isSubmittingAction.value = false
      }
    }
  }

  internal fun markSelectedAsRead(ids: Set<String>) {
    if (isSubmittingAction.value) return
    val unread = state.value.communications.filter { !it.read && it.id in ids }.distinctBy { it.id }
    if (unread.isEmpty()) return
    isSubmittingAction.value = true
    viewModelScope.launch {
      try {
        var failed = 0
        unread.forEach { communication ->
          currentCoroutineContext().ensureActive()
          markRead(communication.id).onFailure { failed++ }
        }
        lastMessage.value = if (failed == 0) {
          CommunicationsMessage("Comunicazioni selezionate segnate come lette.", CommunicationsMessageKind.Success)
        } else {
          CommunicationsMessage(
            if (failed == 1) "Impossibile segnare una comunicazione come letta."
            else "Impossibile segnare $failed comunicazioni come lette.",
            CommunicationsMessageKind.Error,
          )
        }
      } finally {
        isSubmittingAction.value = false
      }
    }
  }

  private suspend fun markRead(id: String): Result<Unit> =
    communicationsRepository.markCommunicationRead(id).rethrowCancellation()
      .onSuccess {
        val current = selectedCommunication.value
        if (current?.communication?.id == id) {
          selectedCommunication.value = current.copy(communication = current.communication.copy(read = true))
        }
      }

  fun clearMessage() {
    lastMessage.value = null
  }

  private fun runCommunicationAction(
    successMessage: String,
    errorMessage: String,
    onSent: (String) -> Unit = {},
    block: suspend () -> Result<CommunicationDetail>,
  ) {
    if (isSubmittingAction.value) return
    val requestVersion = beginDetailRequest()
    val selectedId = selectedCommunication.value?.communication?.id
    isSubmittingAction.value = true
    viewModelScope.launch {
      try {
        val result = block().rethrowCancellation()
        currentCoroutineContext().ensureActive()
        result
          .onSuccess {
            // The server action still completes when the user leaves. Its response must not reopen
            // the old notice or replace the notice selected while the action was in flight.
            if (requestVersion == detailRequestVersion && selectedId != null &&
              selectedCommunication.value?.communication?.id == selectedId
            ) {
              selectedCommunication.value = it
            }
            onSent(successMessage)
            lastMessage.value = CommunicationsMessage(
              text = successMessage,
              kind = CommunicationsMessageKind.Success,
            )
          }
          .onFailure {
            lastMessage.value = CommunicationsMessage(
              text = it.message ?: errorMessage,
              kind = CommunicationsMessageKind.Error,
            )
          }
      } finally {
        isSubmittingAction.value = false
      }
    }
  }

  private fun requestRefresh(force: Boolean, showIndicator: Boolean) {
    viewModelScope.launch {
      if (showIndicator) {
        isRefreshing.value = true
      }
      communicationsRepository.refreshCommunications(force = force)
        .onFailure {
          lastMessage.value = CommunicationsMessage(
            text = it.message ?: "Impossibile aggiornare la bacheca.",
            kind = CommunicationsMessageKind.Error,
          )
        }
      isRefreshing.value = false
    }
  }
}

private fun <T> Result<T>.rethrowCancellation(): Result<T> = also {
  val failure = exceptionOrNull()
  if (failure is CancellationException) throw failure
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommunicationsRoute(
  initialTab: String = "board",
  initialCommunicationPubId: String? = null,
  initialCommunicationEvtCode: String? = null,
  initialNoteId: String? = null,
  initialNoteCategoryCode: String? = null,
  modifier: Modifier = Modifier,
  onBack: (() -> Unit)? = null,
  viewModel: CommunicationsViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val context = androidx.compose.ui.platform.LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  var selectedTab by rememberSaveable { mutableStateOf(tabFromRoute(initialTab)) }
  var selectedFilter by rememberSaveable { mutableStateOf(FILTER_ALL) }
  var boardQuery by rememberSaveable { mutableStateOf("") }
  var noteQuery by rememberSaveable { mutableStateOf("") }
  var onlyUnreadNotes by rememberSaveable { mutableStateOf(false) }
  var selecting by rememberSaveable { mutableStateOf(false) }
  var selectedIdList by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
  val selectedIds = selectedIdList.toSet()
  val rootConfirmation = LocalFluidConfirmationState.current
  val localConfirmation = rememberFluidConfirmationState()
  val confirmation = rootConfirmation ?: localConfirmation
  val onSent: (String) -> Unit = { message ->
    confirmation.show(title = message, preset = FluidConfirmationPreset.Sent)
  }
  fun stopSelecting() {
    selecting = false
    selectedIdList = emptyList()
  }
  var pendingUploadDetail by remember { mutableStateOf<CommunicationDetail?>(null) }
  // Il rettangolo della riga toccata, in coordinate radice: e' da li' che il pop-up si espande.
  // Un deep link non passa da nessuna riga e lo lascia null, e il modale apre dal centro.
  var detailOrigin by remember { mutableStateOf<Rect?>(null) }
  val notificationHostState = LocalFluidNotificationHostState.current
  val launchRequest = remember(
    initialTab,
    initialCommunicationPubId,
    initialCommunicationEvtCode,
    initialNoteId,
    initialNoteCategoryCode,
  ) {
    communicationsLaunchRequest(
      initialTab = initialTab,
      communicationPubId = initialCommunicationPubId,
      communicationEvtCode = initialCommunicationEvtCode,
      noteId = initialNoteId,
      noteCategoryCode = initialNoteCategoryCode,
    )
  }
  var launchRequestConsumed by rememberSaveable(launchRequest.stableKey) { mutableStateOf(false) }

  // Route and deep-link arguments are launch intents, not durable UI state. Persisting the consumed
  // bit prevents an already-dismissed detail from reopening after configuration/process restore.
  LaunchedEffect(launchRequest.stableKey, launchRequestConsumed) {
    if (launchRequestConsumed) return@LaunchedEffect
    selectedTab = launchRequest.tab
    stopSelecting()
    when (launchRequest) {
      is CommunicationsLaunchRequest.Communication -> {
        viewModel.openCommunication(launchRequest.pubId, launchRequest.evtCode)
      }
      is CommunicationsLaunchRequest.Note -> {
        viewModel.openNote(launchRequest.id, launchRequest.categoryCode)
      }
      is CommunicationsLaunchRequest.Tab -> Unit
    }
    launchRequestConsumed = true
  }

  LaunchedEffect(state.lastMessage) {
    val feedback = state.lastMessage
    if (feedback != null) {
      if (feedback.text.isNotBlank() && !(confirmation.visible && feedback.text == confirmation.title)) {
        notificationHostState?.show(
          FluidNotification(
            id = "communications:${feedback.kind}:${feedback.text.hashCode()}",
            title = when (feedback.kind) {
              CommunicationsMessageKind.Error -> "Problema con la bacheca"
              CommunicationsMessageKind.Success -> "Bacheca aggiornata"
              CommunicationsMessageKind.Info -> "Bacheca"
            },
            message = feedback.text,
            tone = feedback.kind.toFluidNotificationTone(),
            durationMillis = if (feedback.kind == CommunicationsMessageKind.Error) 7_000L else 4_500L,
          ),
        )
      }
      viewModel.clearMessage()
    }
  }

  val schoolFileViewer = LocalSchoolFileViewer.current
  LaunchedEffect(state.pendingOpenAttachment, schoolFileViewer) {
    val pending = state.pendingOpenAttachment ?: return@LaunchedEffect
    if (schoolFileViewer != null) {
      schoolFileViewer.open(
        SchoolViewerFile(
          uri = pending.uri,
          name = pending.fileName,
          mimeType = pending.mimeType,
          sizeBytes = pending.sizeBytes,
          identity = pending.identity,
          revision = pending.revision,
        ),
      )
      viewModel.clearPendingUri()
      return@LaunchedEffect
    }
    val uri = pending.uri
    val resolvedType = pending.mimeType
      ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
      ?: "*/*"
    val intent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, resolvedType)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    allowLeaving()
    runCatching {
      context.startActivity(intent)
    }.recoverCatching {
      context.startActivity(Intent.createChooser(intent, "Apri allegato"))
    }.onSuccess {
      viewModel.clearPendingUri()
    }.onFailure { error ->
      viewModel.reportAttachmentOpenFailure(error)
    }
  }

  val uploadLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    val detail = pendingUploadDetail ?: return@rememberLauncherForActivityResult
    pendingUploadDetail = null
    val picked = uri?.let { readPickedDocument(context, it) }
    if (picked != null) {
      viewModel.upload(
        detail = detail,
        fileName = picked.fileName,
        mimeType = picked.mimeType,
        bytes = picked.bytes,
      )
    }
  }

  PublishAriaPage(
    remember(state.selectedCommunication, state.selectedNote) {
      val comm = state.selectedCommunication
      val note = state.selectedNote
      when {
        comm != null -> AriaPublishedPage(
          title = comm.communication.title,
          kind = "communication_detail",
          address = "classevivaexpressive://open/communications?tab=board&pubId=${Uri.encode(comm.communication.pubId)}&evtCode=${Uri.encode(comm.communication.evtCode)}",
          lines = listOfNotNull(
            comm.communication.date.takeIf(String::isNotBlank)?.let { "Data: $it" },
            comm.communication.sender.takeIf(String::isNotBlank)?.let { "Mittente: $it" },
            comm.content.takeIf(String::isNotBlank)?.take(1200)
              ?: comm.communication.contentPreview.takeIf(String::isNotBlank)?.take(1200),
          ),
          untrusted = true,
        )
        note != null -> AriaPublishedPage(
          title = note.note.title.ifBlank { note.note.categoryLabel },
          kind = "note_detail",
          address = "classevivaexpressive://open/notes?noteId=${Uri.encode(note.note.id)}&categoryCode=${Uri.encode(note.note.categoryCode)}",
          lines = listOfNotNull(
            note.note.date.takeIf(String::isNotBlank)?.let { "Data: $it" },
            note.note.author.takeIf(String::isNotBlank)?.let { "Docente: $it" },
            note.content.takeIf(String::isNotBlank)?.take(1200)
              ?: note.note.contentPreview.takeIf(String::isNotBlank)?.take(1200),
          ),
          untrusted = true,
        )
        else -> null
      }
    },
  )

  val filteredCommunications = remember(state.communications, selectedFilter, boardQuery) {
    state.communications.filter { communication ->
      matchesBoardFilter(communication, selectedFilter) && matchesArchiveSearch(
        boardQuery, communication.title, communication.contentPreview, communication.sender, communication.category,
      )
    }
  }
  val filteredNotes = remember(state.notes, onlyUnreadNotes, noteQuery) {
    state.notes.filter { note ->
      (!onlyUnreadNotes || !note.read) && matchesArchiveSearch(
        noteQuery, note.title, note.contentPreview, note.author, note.categoryLabel,
      )
    }
  }
  val unreadIds = remember(state.communications) {
    state.communications.filterNot(Communication::read).mapTo(mutableSetOf(), Communication::id)
  }
  val visibleUnreadIds = remember(filteredCommunications) {
    filteredCommunications.filterNot(Communication::read).mapTo(mutableSetOf(), Communication::id)
  }
  val eligibleSelection = selectedIds.intersect(visibleUnreadIds)
  LaunchedEffect(visibleUnreadIds, selectedIds) {
    if (selectedIds.isNotEmpty() && eligibleSelection.isEmpty()) stopSelecting()
    else if (selectedIds != eligibleSelection) selectedIdList = eligibleSelection.toList()
  }
  val totalUnreadCount = unreadIds.size
  val boardSections = remember(filteredCommunications) {
    archiveMonthSections(filteredCommunications, Communication::date)
  }
  val noteSections = remember(filteredNotes) {
    archiveMonthSections(filteredNotes, Note::date)
  }
  val includeMarkAll = !selecting && filteredCommunications.any { !it.read }
  val includeSyncNotice = state.syncStatus.noticeMessage() != null
  val listState = rememberLazyListState()
  val listScope = rememberCoroutineScope()
  val railSettleOffsetPx = with(LocalDensity.current) { 10.dp.roundToPx() }
  val sectionAnchors = remember(selectedTab, boardSections, noteSections, includeMarkAll, includeSyncNotice, selectedFilter) {
    if (selectedTab == TAB_BOARD) {
      communicationSectionAnchors(
        sections = boardSections,
        includeMarkAllReadAction = includeMarkAll,
        includeUnreadAnchor = selectedFilter == FILTER_ALL,
        groupSize = FluidGlassGroupMaxRows,
        includeSyncNotice = includeSyncNotice,
      )
    } else {
      noteSectionAnchors(
        sections = noteSections,
        groupSize = FluidGlassGroupMaxRows,
        includeSyncNotice = includeSyncNotice,
        includeUnreadFilter = true,
      )
    }
  }
  val activeSectionKey by remember(listState, sectionAnchors) {
    derivedStateOf {
      sectionAnchors.lastOrNull { it.itemIndex <= listState.firstVisibleItemIndex }?.key
        ?: sectionAnchors.firstOrNull()?.key
    }
  }

  val titleFacets = remember(state.communications, state.notes) {
    buildCommunicationsFacets(state.communications, state.notes)
  }

  // Su uno schermo largo la circolare si legge accanto all'elenco invece che in un pop-up sopra:
  // lo decide lo scaffold misurando, e lo sa anche il resto della pagina — le righe mostrano quale
  // e' aperta, e i pop-up restano spenti finche' c'e' un pannello a fare il loro lavoro.
  // Salvato, non solo ricordato: tornando alla pagina il primo fotogramma sa gia' se c'e' il pannello,
  // e una cosa gia' scelta non passa per il pop-up del telefono prima di finire accanto.
  var twoPane by rememberSaveable { mutableStateOf(false) }
  val onUpload: (CommunicationDetail) -> Unit = { current ->
    pendingUploadDetail = current
    allowLeaving()
    uploadLauncher.launch(arrayOf("*/*"))
  }
  // Su due pannelli indietro chiude prima la circolare aperta accanto, come sul telefono chiude il
  // pop-up: solo dall'elenco si esce dalla bacheca.
  BackHandler(
    enabled = twoPane && (state.selectedCommunication != null || state.selectedNote != null),
    onBack = viewModel::dismissDetail,
  )
  BackHandler(enabled = selecting, onBack = ::stopSelecting)
  Box(modifier = modifier.fillMaxSize()) {
    FluidListDetailScaffold(
      ambient = FeatureIdentity.Communications.ambient(),
      modifier = Modifier.fillMaxSize(),
      list = { isTwoPane ->
        if (twoPane != isTwoPane) twoPane = isTwoPane
        FluidScreen(
          modifier = Modifier.fillMaxWidth(),
          title = "Bacheca",
          ambient = FeatureIdentity.Communications.ambient(),
          subtitle = state.syncStatus.lastSyncLabel(),
          titleFacets = titleFacets,
          onBack = onBack.takeUnless { selecting },
          toolbar = {
            if (selecting) {
              text("stop-selecting", "Fine", ::stopSelecting)
              text(
                id = "mark-selection-read",
                text = if (eligibleSelection.isEmpty()) "Segna lette" else "Segna lette (${eligibleSelection.size})",
                onClick = { viewModel.markSelectedAsRead(eligibleSelection) },
                enabled = eligibleSelection.isNotEmpty() && !state.isSubmittingAction,
              )
            } else {
              sync(status = state.syncStatus.toFluid(), onRetry = viewModel::refresh)
              button("refresh", FluidIcons.Refresh, "Aggiorna", viewModel::refresh)
              if (selectedTab == TAB_BOARD && totalUnreadCount > 0) {
                text("select", "Seleziona", onClick = {
                  viewModel.dismissDetail()
                  selecting = true
                }, enabled = !state.isSubmittingAction)
              }
            }
          },
              search = FluidSearchSpec(
                query = if (selectedTab == TAB_BOARD) boardQuery else noteQuery,
                onQueryChange = { if (selectedTab == TAB_BOARD) boardQuery = it else noteQuery = it },
                placement = FluidSearchPlacement.TopBar,
                prompt = if (selectedTab == TAB_BOARD) "Cerca comunicazioni" else "Cerca note",
              ),
              isRefreshing = state.isRefreshing,
              onRefresh = viewModel::refresh,
              itemSpacing = 18.dp,
              listState = listState,
              overlay = { backdrop ->
                FluidSectionIndex(
                  sections = sectionAnchors,
                  activeSectionKey = activeSectionKey,
                  visible = sectionAnchors.size >= 3 &&
                    (listState.canScrollBackward || listState.canScrollForward),
                  backdrop = backdrop,
                  modifier = Modifier.align(Alignment.CenterEnd),
                  onSelectSection = { anchor, motion ->
                    listScope.launch {
                      listState.stopScroll()
                      val currentIndex = listState.firstVisibleItemIndex
                      val nearby = kotlin.math.abs(anchor.itemIndex - currentIndex) <= 8
                      if (motion == FluidSectionSelectionMotion.Animated && nearby) {
                        listState.animateScrollToItem(anchor.itemIndex)
                      } else {
                        listState.scrollToItem(anchor.itemIndex, railSettleOffsetPx)
                        if (motion == FluidSectionSelectionMotion.Animated) {
                          listState.animateScrollToItem(anchor.itemIndex)
                        }
                      }
                    }
                  },
                )
              },
            ) {
              // Whatever the sync could not deliver, said where the missing data would have been. Reserved
              // only when there is something to say, so an ordinary page keeps its first item at the top.
              if (includeSyncNotice) {
                item {
                  FluidSyncNotice(status = state.syncStatus.toFluid(), onRetry = viewModel::refresh)
                }
              }
              item {
                FeatureHero(
                  identity = FeatureIdentity.Communications,
                  eyebrow = "Centro messaggi",
                  value = totalUnreadCount.toString(),
                  label = "da leggere",
                  icon = if (totalUnreadCount > 0) FluidIcons.MarkEmailUnread else FluidIcons.Forum,
                )
              }
              item {
                FluidGlassTabs(
                  label = { it },
                  options = listOf(TAB_BOARD, TAB_NOTES),
                  selected = selectedTab,
                  onSelect = {
                    if (selectedTab != it) {
                      stopSelecting()
                      // La circolare aperta accanto non resta sotto la scheda Note (ne' la nota sotto
                      // Comunicazioni): il pannello, e quello che Aria legge, seguono la scheda.
                      viewModel.dismissDetail()
                    }
                    selectedTab = it
                  },
                )
              }
              if (selectedTab == TAB_BOARD) {
                item {
                  FluidGlassTabs(
                    label = { it },
                    options = listOf(FILTER_ALL, FILTER_UNREAD, FILTER_TODO),
                    selected = selectedFilter,
                    onSelect = { selectedFilter = it },
                  )
                }
                if (includeMarkAll) {
                  item {
                    FluidChip(
                      label = "Segna tutte come lette",
                      selected = false,
                      onClick = viewModel::markAllAsRead,
                    )
                  }
                }
                if (filteredCommunications.isEmpty()) {
                  item {
                    FluidEmptyState(
                      title = "Nessuna comunicazione visibile",
                      detail = when {
                        boardQuery.isNotBlank() -> "Prova con un altro titolo, mittente o categoria."
                        selectedFilter == FILTER_UNREAD -> "Non ci sono comunicazioni da leggere."
                        selectedFilter == FILTER_TODO -> "Nessuna circolare chiede una firma, una risposta o un'adesione."
                        else -> "Nuove circolari e messaggi compariranno qui con stato di lettura, allegati e azioni richieste."
                      },
                    )
                  }
                } else {
                  boardSections.forEach { section ->
                    item(
                      key = "communication-month:${section.key}",
                      contentType = "archive-month-header",
                    ) {
                      FluidSectionHeader(section.label)
                    }
                    // Un mese e' un pannello, non venti pannelli.
                    //
                    // Le righe erano `items()` separate e senza sfondo: testo appoggiato sulla pagina, che
                    // sopra un fondale colorato non e' piu' una lista ma un elenco che galleggia. Il vetro
                    // pero' va sul contenitore — venti superfici di vetro alte 80 dp costano venti
                    // registrazioni di layer per un effetto che nessuno distingue da una — quindi il gruppo
                    // e' un item solo e il mese intero ci sta dentro.
                    //
                    // Il prezzo e' `animateItem()`, che funziona solo su un item diretto della lista: le
                    // righe non si riordinano piu' con un'animazione propria. Nessuna di queste liste
                    // riordina niente mentre la guardi; arrivano gia' ordinate dal database.
                    fluidGlassGroups(
                      items = section.items,
                      key = "communication-month-group:${section.key}",
                    ) { communication ->
                      var rowBounds by remember { mutableStateOf<Rect?>(null) }
                      val toggleSelection = { checked: Boolean ->
                        selectedIdList = if (checked) {
                          (selectedIds + communication.id).toList()
                        } else {
                          selectedIdList - communication.id
                        }
                      }
                      FluidListRow(
                        // La riga smette di disegnarsi mentre il suo dettaglio e' aperto: il pannello che ne
                        // esce e' vetro, e la riga si vedeva attraverso — due bordi uno dentro l'altro e il
                        // titolo leggibile due volte.
                        modifier = Modifier.fluidExpandOrigin { rowBounds = it },
                        title = communication.title,
                        subtitle = communication.sender.ifBlank { "Bacheca scuola" },
                        eyebrow = communication.date.toReadableDate(),
                        meta = communication.contentPreview.takeIf { it.isNotBlank() },
                        tone = communicationTone(communication),
                        leading = {
                          if (selecting && !communication.read) {
                            FluidCheckbox(
                              checked = communication.id in eligibleSelection,
                              onCheckedChange = toggleSelection,
                              enabled = !state.isSubmittingAction,
                              contentDescription = "Seleziona ${communication.title}",
                            )
                          } else {
                            FluidIcon(FluidIcons.Campaign, contentDescription = null)
                          }
                        },
                        labels = {
                          FluidStatusBadge(
                            label = communicationBadgeLabel(communication),
                            tone = communicationTone(communication),
                          )
                        },
                        onClick = if (selecting) {
                          if (communication.read || state.isSubmittingAction) null
                          else ({ toggleSelection(communication.id !in eligibleSelection) })
                        } else {
                          {
                            detailOrigin = rowBounds
                            viewModel.openCommunication(communication.pubId, communication.evtCode)
                          }
                        },
                        selected = if (selecting) communication.id in eligibleSelection else
                          twoPane && state.selectedCommunication?.communication?.id == communication.id,
                        disclosure = !twoPane && !selecting,
                        leadingTile = !selecting || communication.read,
                        // La pressione lunga dice cosa sa fare: aprire, firmare senza aprire (quando il
                        // registro chiede la conferma), andare dritti agli allegati, segnare come letta,
                        // condividere. Le voci condizionali compaiono solo quando l'azione esiste davvero:
                        // un menu che promette cose finte e' peggio di un menu corto.
                        contextActions = if (selecting) null else ({
                          buildList {
                            add(
                              FluidContextAction(
                                label = "Apri",
                                icon = FluidIcons.Campaign,
                                onClick = {
                                  detailOrigin = rowBounds
                                  viewModel.openCommunication(communication.pubId, communication.evtCode)
                                },
                              ),
                            )
                            if (communication.needsAck) {
                              add(
                                FluidContextAction(
                                  label = "Firma per confermare",
                                  icon = FluidIcons.Edit,
                                  onClick = {
                                    viewModel.acknowledgeFromList(communication.pubId, communication.evtCode, onSent)
                                  },
                                ),
                              )
                            }
                            // Direttamente l'allegato, non il dettaglio che lo contiene: una voce "Apri
                            // allegato" che apriva il pop-up completo era una promessa non mantenuta. Con
                            // piu' allegati, una voce ciascuno — col nome, cosi' si sceglie dal menu stesso.
                            val openableAttachments = communication.noticeboardAttachments
                              .filter { !it.url.isNullOrBlank() }
                            openableAttachments.take(4).forEach { attachment ->
                              add(
                                FluidContextAction(
                                  label = if (openableAttachments.size == 1) {
                                    "Apri allegato"
                                  } else {
                                    "Apri ${attachment.name.ifBlank { "allegato" }}"
                                  },
                                  icon = FluidIcons.AttachFile,
                                  onClick = {
                                    viewModel.openAttachment(
                                      RemoteAttachment(
                                        id = attachment.id,
                                        name = attachment.name,
                                        url = attachment.url,
                                        mimeType = attachment.mimeType,
                                        portalOnly = attachment.portalOnly,
                                      ),
                                      context,
                                    )
                                  },
                                ),
                              )
                            }
                            if (!communication.read) {
                              add(
                                FluidContextAction(
                                  label = "Segna come letta",
                                  icon = FluidIcons.MarkEmailRead,
                                  onClick = { viewModel.markCommunicationRead(communication.id) },
                                ),
                              )
                            }
                            add(
                              FluidContextAction(
                                label = "Condividi",
                                icon = FluidIcons.Share,
                                onClick = { allowLeaving(); shareCommunication(context, communication) },
                              ),
                            )
                          }
                        }),
                        animatePress = true,
                      )
                    }

                  }
                }
              } else {
                item(key = "notes:unread-filter") {
                  FluidChip(
                    label = FILTER_UNREAD,
                    selected = onlyUnreadNotes,
                    onClick = { onlyUnreadNotes = !onlyUnreadNotes },
                  )
                }
                if (filteredNotes.isEmpty()) {
                  item {
                    FluidEmptyState(
                      title = "Nessuna nota disponibile",
                      detail = when {
                        noteQuery.isNotBlank() -> "Prova con un altro titolo, autore o categoria."
                        onlyUnreadNotes -> "Non ci sono note da leggere."
                        else -> "Note disciplinari, annotazioni e richiami compariranno qui in forma sintetica e chiara."
                      },
                    )
                  }
                } else {
                  noteSections.forEach { section ->
                    item(
                      key = "note-month:${section.key}",
                      contentType = "archive-month-header",
                    ) {
                      FluidSectionHeader(section.label)
                    }
                    fluidGlassGroups(
                      items = section.items,
                      key = "note-month-group:${section.key}",
                    ) { note ->
                      var rowBounds by remember { mutableStateOf<Rect?>(null) }
                      FluidListRow(
                        modifier = Modifier.fluidExpandOrigin { rowBounds = it },
                        title = note.title.ifBlank { note.author.uppercase(italianLocale) },
                        subtitle = note.categoryLabel,
                        eyebrow = note.date.toReadableDate(),
                        meta = note.contentPreview.takeIf { it.isNotBlank() },
                        tone = noteTone(note),
                        leading = { FluidIcon(FluidIcons.Gavel, contentDescription = null) },
                        labels = {
                          FluidStatusBadge(
                            label = if (note.read) "LETTA" else "NOTA",
                            tone = noteTone(note),
                          )
                        },
                        onClick = {
                          detailOrigin = rowBounds
                          viewModel.openNote(note.id, note.categoryCode)
                        },
                        selected = twoPane && state.selectedNote?.note?.id == note.id,
                        disclosure = !twoPane,
                        contextActions = {
                          listOf(
                            FluidContextAction(
                              label = "Apri",
                              icon = FluidIcons.Gavel,
                              onClick = {
                                detailOrigin = rowBounds
                                viewModel.openNote(note.id, note.categoryCode)
                              },
                            ),
                            FluidContextAction(
                              label = "Condividi",
                              icon = FluidIcons.Share,
                              onClick = { allowLeaving(); shareNote(context, note) },
                            ),
                          )
                        },
                        animatePress = true,
                      )
                    }

                  }
                }
              }
            }
          },
          detail = {
            CommunicationsDetailPane(
              state = state,
              order = { item ->
                when (item) {
                  is CommunicationsPaneItem.Board ->
                    filteredCommunications.indexOfFirst { it.id == item.detail.communication.id }
                  is CommunicationsPaneItem.NoteItem ->
                    filteredNotes.indexOfFirst { it.id == item.detail.note.id }
                  null -> null
                }?.takeIf { it >= 0 }
              },
              viewModel = viewModel,
              context = context,
              onUpload = onUpload,
              onSent = onSent,
            )
          },
        )

      // Il portale conserva il dettaglio durante l'animazione di uscita e si disegna sull'host radice sopra la tab bar.
      FluidGlassModalPortal(
        item = state.selectedCommunication.takeIf { !twoPane },
        onDismissRequest = viewModel::dismissDetail,
        origin = { detailOrigin },
        paneTitle = "Dettaglio comunicazione",
        footer = {
          val openAria = LocalAriaOpener.current
          if (openAria != null) {
            FluidButton(
              text = "Chiedi ad Aria",
              onClick = openAria,
              style = FluidButtonStyle.Tinted,
              fillWidth = true,
              leading = { FluidIcon(FluidIcons.AutoAwesome, contentDescription = null) },
              modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
          }
        },
      ) { detail ->
        CommunicationDetailContent(
          detail = detail,
          isSubmittingAction = state.isSubmittingAction,
          viewModel = viewModel,
          context = context,
          onUpload = onUpload,
          onSent = onSent,
        )
      }

      FluidGlassModalPortal(
        item = state.selectedNote.takeIf { !twoPane },
        onDismissRequest = viewModel::dismissDetail,
        origin = { detailOrigin },
        paneTitle = "Dettaglio nota",
        footer = {
          val openAria = LocalAriaOpener.current
          if (openAria != null) {
            FluidButton(
              text = "Chiedi ad Aria",
              onClick = openAria,
              style = FluidButtonStyle.Tinted,
              fillWidth = true,
              leading = { FluidIcon(FluidIcons.AutoAwesome, contentDescription = null) },
              modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
          }
        },
      ) { noteDetail ->
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          NoteDetailHeader(note = noteDetail.note, inPane = false)
          Text(noteDetail.content)
        }
      }

      state.attachmentDialog?.let { dialog ->
        AttachmentDownloadDialog(
          state = dialog,
          onDismiss = viewModel::dismissAttachmentDialog,
        )
      }
      if (rootConfirmation == null) {
        FluidFullScreenConfirmation(state = localConfirmation)
      }
    }
}

/**
 * Il corpo del dettaglio di una circolare: contenuto, allegati e azioni, in un posto solo.
 *
 * Prima esisteva tre volte — una rotta, uno sheet inline e un terzo sheet annidato per le azioni —
 * e le tre copie divergevano gia'. Le euristiche ([shouldShowAcknowledgeAction] e sorelle) restano
 * identiche: decidevano cosa mostrare in uno sheet, ora decidono cosa mostrare nel modale.
 */
@Composable
private fun CommunicationDetailContent(
  detail: CommunicationDetail,
  isSubmittingAction: Boolean,
  viewModel: CommunicationsViewModel,
  context: Context,
  onUpload: (CommunicationDetail) -> Unit,
  onSent: (String) -> Unit,
  // Dentro il pannello di dettaglio scorre la pagina che lo contiene, con i suoi margini: il corpo
  // non deve scorrere per conto suo ne' aggiungerne altri.
  inPane: Boolean = false,
) {
  var replyDraft by rememberSaveable(detail.communication.id, detail.replyText) {
    mutableStateOf(detail.replyText.orEmpty())
  }
  var replyError by remember(detail.communication.id) { mutableStateOf<String?>(null) }
  var pendingAction by remember(detail.communication.id) { mutableStateOf<NoticeboardActionType?>(null) }
  LaunchedEffect(isSubmittingAction) {
    if (!isSubmittingAction) pendingAction = null
  }
  Column(
    modifier = if (inPane) {
      Modifier.fillMaxWidth()
    } else {
      Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 24.dp, vertical = 20.dp)
    },
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Text(
      text = detail.communication.title,
      style = MaterialTheme.typography.headlineSmall,
    )
    val formattedDate = remember(detail.communication.date) {
      runCatching {
        LocalDate.parse(detail.communication.date)
          .format(DateTimeFormatter.ofPattern("d MMMM yyyy", italianLocale))
      }.getOrDefault(detail.communication.date)
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
      // Nel pannello mittente e categoria sono gia' la testata della pagina: ripeterli qui sotto
      // faceva leggere «Scuola» due volte in quattro righe.
      if (!inPane) {
        Text(
          text = detail.communication.sender,
          style = MaterialTheme.typography.labelLarge,
        )
      }
      Text(
        text = formattedDate,
        style = MaterialTheme.typography.bodySmall,
      )
      if (!inPane && !detail.communication.category.isNullOrBlank()) {
        FluidStatusBadge(label = detail.communication.category!!, tone = FluidTone.Info)
      }
    }
    val allowLeaving = LocalAllowAppLeaving.current
    val quickAttachment = detail.communication.noticeboardAttachments
      .filter { !it.url.isNullOrBlank() }.singleOrNull()
    FluidGlassButtonGroup(
      label = "Azioni comunicazione",
      style = if (inPane) FluidGlassButtonStyle.Glass else
        FluidGlassButtonStyle.Filled(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
      FluidGlassButtonGroupItem(
        icon = FluidIcons.Share,
        contentDescription = "Condividi",
        onClick = { allowLeaving(); shareCommunication(context, detail.communication) },
      )
      if (quickAttachment != null) {
        FluidGlassButtonGroupSeparator()
        FluidGlassButtonGroupItem(
          icon = FluidIcons.AttachFile,
          contentDescription = "Apri allegato",
          onClick = {
            viewModel.openAttachment(
              RemoteAttachment(
                id = quickAttachment.id,
                name = quickAttachment.name,
                url = quickAttachment.url,
                mimeType = quickAttachment.mimeType,
                portalOnly = quickAttachment.portalOnly,
              ),
              context,
            )
          },
          enabled = !isSubmittingAction,
        )
      }
      if (!detail.communication.read) {
        FluidGlassButtonGroupSeparator()
        FluidGlassButtonGroupItem(
          icon = FluidIcons.MarkEmailRead,
          contentDescription = "Segna come letta",
          onClick = { viewModel.markCommunicationRead(detail.communication.id) },
          enabled = !isSubmittingAction,
        )
      }
    }
    CommunicationBody(detail, context)
    val canReply = shouldShowReplyComposer(detail)
    if (canReply) {
      FluidSectionHeader("Risposta")
      FluidTextField(
        value = replyDraft,
        onValueChange = {
          replyDraft = it
          replyError = null
        },
        modifier = Modifier.fillMaxWidth(),
        label = if (detail.replyText != null) "Risposta inviata" else "Scrivi una risposta",
        readOnly = detail.replyText != null,
        enabled = !isSubmittingAction,
        singleLine = false,
        minLines = 3,
        clearDroplet = true,
        glass = inPane,
        isError = replyError != null,
        supportingText = if (inPane) null else replyError,
      )
      if (inPane) {
        FluidInputErrorPill(message = replyError)
      }
    }
    if (detail.communication.noticeboardAttachments.isNotEmpty()) {
      FluidSectionHeader("Allegati")
      // Da v5.6.0: sempre il path auth-aware (RestClient con refresh automatico del token). Il
      // vecchio downloadAttachment usava DownloadManager, che spesso falliva perche' non riceveva
      // l'header Z-Auth-Token aggiornato.
      // Dentro un contenitore, come ogni altra lista dell'app.
      //
      // Erano righe sciolte appoggiate al pannello: nessuno spessore, nessun bordo, nessuna
      // superficie — cioe' niente che dicesse che erano oggetti, tantomeno oggetti da toccare. E la
      // graffetta stava a destra insieme alla freccia e al badge, che e' il posto dove si mettono
      // gli *stati*, non l'identita' di una cosa: davanti, come tessera, dice cos'e' la riga.
      FluidListGroup(glass = inPane) {
        detail.communication.noticeboardAttachments.forEachIndexed { index, attachment ->
        if (index > 0) FluidListDivider()
        val hasUrl = !attachment.url.isNullOrBlank()
        FluidListRow(
          title = attachment.name,
          // Una riga sola: dentro un pop-up ogni riga di spiegazione spinge il contenuto vero
          // fuori dallo schermo, e "come funziona la cache" non e' una cosa da leggere ogni volta.
          subtitle = if (hasUrl) "Tocca per aprire" else "Non scaricabile dall'app",
          tone = if (hasUrl) FluidTone.Info else FluidTone.Neutral,
          leading = {
            FluidIcon(FluidIcons.AttachFile, contentDescription = null)
          },
          onClick = if (hasUrl && !isSubmittingAction) {
            {
              viewModel.openAttachment(
                RemoteAttachment(
                  id = attachment.id,
                  name = attachment.name,
                  url = attachment.url,
                  mimeType = attachment.mimeType,
                  portalOnly = attachment.portalOnly,
                ),
                context,
              )
            }
          } else {
            null
          },
          animatePress = true,
        )
        }
      }
    }
    CommunicationActions(
      detail = detail,
      canReply = canReply,
      isSubmitting = isSubmittingAction,
      pendingAction = pendingAction,
      onAcknowledge = {
        pendingAction = NoticeboardActionType.ACKNOWLEDGE
        viewModel.acknowledge(detail, onSent)
      },
      onReply = {
        if (replyDraft.isBlank()) {
          replyError = "Scrivi una risposta prima di inviarla."
        } else {
          pendingAction = NoticeboardActionType.REPLY
          viewModel.reply(detail, replyDraft, onSent)
        }
      },
      onJoin = {
        pendingAction = NoticeboardActionType.JOIN
        viewModel.join(detail, onSent)
      },
      onUpload = { onUpload(detail) },
    )
    // Niente pulsante "Chiudi": un pop-up che tiene la pagina visibile dietro di se' si chiude
    // come ci si aspetta — toccando la pagina, o con back. Un pulsantone pieno in fondo diceva
    // "questa e' una schermata", che e' esattamente cio' che il modale non e'.
  }
}

/** Quello che il pannello di dettaglio sta mostrando: una circolare o una nota. */
private sealed interface CommunicationsPaneItem {
  val key: String

  data class Board(val detail: CommunicationDetail) : CommunicationsPaneItem {
    override val key: String get() = "board:${detail.communication.id}"
  }

  data class NoteItem(val detail: NoteDetail) : CommunicationsPaneItem {
    override val key: String get() = "note:${detail.note.id}"
  }
}

/**
 * Il pannello destro della bacheca su uno schermo largo: la circolare o la nota scelta, in una
 * pagina vera con la sua barra, oppure l'invito a sceglierne una.
 *
 * Il titolo grande e' il *genere* della cosa, non il suo oggetto: l'oggetto di una circolare e' una
 * frase di due righe, e a 34 punti diventerebbe un titolo troncato. Sta subito sotto, intero, dove
 * si legge.
 */
@Composable
private fun CommunicationsDetailPane(
  state: CommunicationsUiState,
  order: (CommunicationsPaneItem?) -> Int?,
  viewModel: CommunicationsViewModel,
  context: Context,
  onUpload: (CommunicationDetail) -> Unit,
  onSent: (String) -> Unit,
) {
  val item: CommunicationsPaneItem? = state.selectedCommunication?.let(CommunicationsPaneItem::Board)
    ?: state.selectedNote?.let(CommunicationsPaneItem::NoteItem)
  FluidDetailContent(
    item = item,
    key = { it?.key },
    order = order,
  ) { shown ->
    val allowLeaving = LocalAllowAppLeaving.current
    when (shown) {
      null -> FluidDetailPlaceholder(
        title = "Nessuna comunicazione aperta",
        message = "Scegli una circolare o una nota dall'elenco per leggerla qui.",
        icon = FluidIcons.Forum,
      )
      is CommunicationsPaneItem.Board -> FluidScreen(
        title = shown.detail.communication.category?.takeIf { it.isNotBlank() } ?: "Circolare",
        subtitle = shown.detail.communication.sender.ifBlank { "Bacheca scuola" },
        ambient = FeatureIdentity.Communications.ambient(),
        toolbar = { close(onClick = viewModel::dismissDetail, label = "Chiudi") },
      ) {
        item(key = shown.key) {
          CommunicationDetailContent(
            detail = shown.detail,
            isSubmittingAction = state.isSubmittingAction,
            viewModel = viewModel,
            context = context,
            onUpload = onUpload,
            onSent = onSent,
            inPane = true,
          )
        }
      }
      is CommunicationsPaneItem.NoteItem -> FluidScreen(
        title = shown.detail.note.categoryLabel.ifBlank { "Nota" },
        subtitle = shown.detail.note.date.toReadableDate(),
        ambient = FeatureIdentity.Communications.ambient(),
        toolbar = {
          button("share-note", FluidIcons.Share, "Condividi", onClick = { allowLeaving(); shareNote(context, shown.detail.note) })
          close(onClick = viewModel::dismissDetail, label = "Chiudi")
        },
      ) {
        item(key = shown.key) {
          Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            NoteDetailHeader(note = shown.detail.note, inPane = true)
            Text(shown.detail.content)
          }
        }
      }
    }
  }
}

@Composable
private fun AttachmentDownloadDialog(
  state: AttachmentDownloadDialogState,
  onDismiss: () -> Unit,
) {
  FluidAlert(
    onDismissRequest = { if (!state.isWorking) onDismiss() },
    title = state.title,
    actions = listOf(
      FluidAlertAction(if (state.isError) "Chiudi" else "Ok", onDismiss, FluidAlertAction.Emphasis.Preferred, enabled = !state.isWorking),
    ),
    content = {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = state.fileName,
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
        )
        Text(state.message)
        if (state.isWorking) {
          FluidIndeterminateBar(modifier = Modifier.fillMaxWidth())
        }
      }
    },
  )
}

@Composable
private fun CommunicationActions(
  detail: CommunicationDetail,
  canReply: Boolean,
  isSubmitting: Boolean,
  pendingAction: NoticeboardActionType?,
  onAcknowledge: () -> Unit,
  onReply: () -> Unit,
  onJoin: () -> Unit,
  onUpload: () -> Unit,
) {
  val actionStyle = FluidGlassButtonStyle.Filled(
    MaterialTheme.colorScheme.secondaryContainer,
    MaterialTheme.colorScheme.onSecondaryContainer,
  )
  fun actionState(action: NoticeboardActionType): FluidActionState =
    if (isSubmitting && pendingAction == action) FluidActionState.Working() else FluidActionState.Idle

  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    if (shouldShowAcknowledgeAction(detail)) {
      FluidDropletActionButton(
        label = "Conferma lettura",
        pendingLabel = "Invio…",
        state = actionState(NoticeboardActionType.ACKNOWLEDGE),
        onClick = onAcknowledge,
        icon = FluidIcons.Edit,
        enabled = !isSubmitting || pendingAction == NoticeboardActionType.ACKNOWLEDGE,
        modifier = Modifier.fillMaxWidth().fluidSweepOrigin(),
        style = actionStyle,
      )
    }
    if (canReply) {
      FluidDropletActionButton(
        label = if (detail.replyText != null) "Risposta già inviata" else "Invia risposta",
        pendingLabel = "Invio…",
        state = actionState(NoticeboardActionType.REPLY),
        onClick = onReply,
        icon = FluidIcons.Send,
        enabled = detail.replyText == null && (!isSubmitting || pendingAction == NoticeboardActionType.REPLY),
        modifier = Modifier.fillMaxWidth().fluidSweepOrigin(),
        style = actionStyle,
      )
    }
    if (shouldShowJoinAction(detail)) {
      FluidDropletActionButton(
        label = "Aderisci",
        pendingLabel = "Invio…",
        state = actionState(NoticeboardActionType.JOIN),
        onClick = onJoin,
        icon = FluidIcons.Check,
        enabled = !isSubmitting || pendingAction == NoticeboardActionType.JOIN,
        modifier = Modifier.fillMaxWidth().fluidSweepOrigin(),
        style = actionStyle,
      )
    }
    if (shouldShowUploadAction(detail)) {
      val uploadLabel = detail.actions.firstOrNull { it.type == NoticeboardActionType.UPLOAD }?.label
        ?: "Carica file"
      FluidButton(
        text = uploadLabel,
        onClick = onUpload,
        enabled = !isSubmitting,
        style = FluidButtonStyle.Plain,
        fillWidth = true,
      )
    }
  }
}

internal fun shouldShowAcknowledgeAction(detail: CommunicationDetail): Boolean {
  if (detail.communication.read) return false
  val parsedTypes = detail.actions.map { it.type }.toSet()
  return NoticeboardActionType.ACKNOWLEDGE in parsedTypes ||
    detail.communication.needsAck ||
    !detail.acknowledgeUrl.isNullOrBlank()
}

internal fun shouldShowReplyComposer(detail: CommunicationDetail): Boolean {
  if (detail.replyText != null) return true
  if (!detail.replyUrl.isNullOrBlank()) return true
  return !detail.portalDetailUrl.isNullOrBlank() && (
    detail.actions.any { it.type == NoticeboardActionType.REPLY } ||
      detail.communication.needsReply ||
      detectsReplyIntent(detail)
    )
}

internal fun shouldShowJoinAction(detail: CommunicationDetail): Boolean {
  if (!detail.joinUrl.isNullOrBlank()) return true
  return detail.actions.any { it.type == NoticeboardActionType.JOIN } ||
    detail.communication.needsJoin ||
    (!detail.portalDetailUrl.isNullOrBlank() && detectsJoinIntent(detail))
}

internal fun shouldShowUploadAction(detail: CommunicationDetail): Boolean {
  if (!detail.fileUploadUrl.isNullOrBlank()) return true
  return !detail.portalDetailUrl.isNullOrBlank() && (
    detail.actions.any { it.type == NoticeboardActionType.UPLOAD } ||
      detail.communication.needsFile ||
      detectsUploadIntent(detail)
    )
}

private fun detailActionHaystack(detail: CommunicationDetail): String {
  return (detail.communication.title + " " + detail.content + " " +
    (detail.communication.category ?: ""))
    .lowercase(italianLocale)
}

private fun containsActionKeywords(haystack: String, keywords: List<String>): Boolean {
  return keywords.any { haystack.contains(it) }
}

private fun detectsReplyIntent(detail: CommunicationDetail): Boolean {
  val haystack = detailActionHaystack(detail)
  return listOf(
    "rispost",
    "rispond",
    "questionar",
    "feedback",
    "motivazion",
  ).any { haystack.contains(it) }
}

private fun detectsJoinIntent(detail: CommunicationDetail): Boolean {
  return containsActionKeywords(
    detailActionHaystack(detail),
    listOf(
      "adesion",
      "aderisc",
      "partecip",
      "consenso",
      "autorizzazion",
      "prenot",
    ),
  )
}

private fun detectsUploadIntent(detail: CommunicationDetail): Boolean {
  return containsActionKeywords(
    detailActionHaystack(detail),
    listOf(
      "alleg",
      "upload",
      "caric",
      "modul firm",
      "pdf",
      "file",
    ),
  )
}

/**
 * Se la circolare chiede qualcosa: firmare, rispondere, aderire, caricare un file.
 *
 * Scaricare un allegato non e' una richiesta: contarlo come azione metteva "AZIONE" in arancio su
 * ogni circolare con un PDF, cioe' su quasi tutte, e il badge che deve saltare all'occhio non diceva
 * piu' niente.
 */
internal fun Communication.asksSomething(): Boolean {
  // Una circolare letta ha gia' avuto la sua presa visione: e' la stessa regola del dettaglio
  // (`shouldShowAcknowledgeAction`), che dopo la lettura non offre piu' la conferma. Senza, la firma
  // richiesta teneva "AZIONE" acceso per sempre su circolari su cui non c'era piu' niente da fare.
  val pendingAck = needsAck && !read
  return pendingAck || needsReply || needsJoin || needsFile ||
    actions.any { action ->
      when (action.type) {
        NoticeboardActionType.DOWNLOAD -> false
        NoticeboardActionType.ACKNOWLEDGE -> !read
        else -> true
      }
    }
}

internal fun communicationTone(communication: Communication): FluidTone {
  return when {
    !communication.read -> FluidTone.Danger
    communication.asksSomething() -> FluidTone.Warning
    else -> FluidTone.Neutral
  }
}

internal fun communicationBadgeLabel(communication: Communication): String {
  return when {
    !communication.read -> "NUOVA"
    communication.asksSomething() -> "AZIONE"
    else -> "LETTA"
  }
}

/**
 * La testata di una nota: genere, gravita', oggetto, chi l'ha scritta e quando. Sul telefono il
 * pop-up mostrava solo l'oggetto, e chi e quando — le prime due cose che si chiedono di una nota —
 * restavano nella riga dell'elenco appena chiusa. Nel pannello del tablet genere e data stanno gia'
 * nella barra, e qui non si ripetono.
 */
@Composable
private fun NoteDetailHeader(note: Note, inPane: Boolean) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Row(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (!inPane && note.categoryLabel.isNotBlank()) {
        Text(
          text = note.categoryLabel.uppercase(italianLocale),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.weight(1f, fill = false),
        )
      }
      FluidStatusBadge(label = noteSeverityLabel(note), tone = noteTone(note))
    }
    Text(
      text = note.title.ifBlank { note.categoryLabel },
      style = MaterialTheme.typography.headlineSmall,
    )
    val byline = listOfNotNull(
      note.author.takeIf(String::isNotBlank),
      note.date.takeIf { !inPane && it.isNotBlank() }?.toReadableDate(),
    ).joinToString(" · ")
    if (byline.isNotBlank()) {
      Text(
        text = byline,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/** Il filtro rapido della bacheca: tutte, solo le non lette, solo quelle che chiedono qualcosa. */
internal fun matchesBoardFilter(communication: Communication, filter: String): Boolean = when (filter) {
  FILTER_UNREAD -> !communication.read
  FILTER_TODO -> communication.asksSomething()
  else -> true
}

/** La gravita' della nota detta a parole, con lo stesso tono di [noteTone]. */
private fun noteSeverityLabel(note: Note): String = when (noteTone(note)) {
  FluidTone.Danger -> "GRAVE"
  FluidTone.Warning -> "ATTENZIONE"
  else -> "INFORMATIVA"
}

private fun noteTone(note: Note): FluidTone {
  val normalized = note.severity.uppercase(italianLocale)
  return when {
    normalized.contains("HIGH") || normalized.contains("GRAVE") || normalized.contains("CRIT") -> FluidTone.Danger
    normalized.contains("MED") || normalized.contains("WARN") -> FluidTone.Warning
    else -> FluidTone.Neutral
  }
}

private data class PickedDocument(
  val fileName: String,
  val mimeType: String?,
  val bytes: ByteArray,
)

private fun readPickedDocument(context: Context, uri: Uri): PickedDocument? {
  val mimeType = context.contentResolver.getType(uri)
  val fileName = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
    ?.use { cursor ->
      val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
      if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
    }
    ?: "allegato"
  val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
  return PickedDocument(fileName = fileName, mimeType = mimeType, bytes = bytes)
}

private fun String.toReadableDate(): String {
  val parsed = runCatching { LocalDate.parse(this) }.getOrNull() ?: return this
  return parsed.format(DateTimeFormatter.ofPattern("d MMM yyyy", italianLocale))
}

private fun tabFromRoute(value: String): String = if (value.equals("notes", ignoreCase = true)) TAB_NOTES else TAB_BOARD

internal sealed interface CommunicationsLaunchRequest {
  val tab: String
  val stableKey: String

  data class Tab(override val tab: String) : CommunicationsLaunchRequest {
    override val stableKey: String = "tab:$tab"
  }

  data class Communication(
    val pubId: String,
    val evtCode: String,
  ) : CommunicationsLaunchRequest {
    override val tab: String = TAB_BOARD
    override val stableKey: String = "communication:$pubId:$evtCode"
  }

  data class Note(
    val id: String,
    val categoryCode: String,
  ) : CommunicationsLaunchRequest {
    override val tab: String = TAB_NOTES
    override val stableKey: String = "note:$id:$categoryCode"
  }
}

internal fun communicationsLaunchRequest(
  initialTab: String,
  communicationPubId: String?,
  communicationEvtCode: String?,
  noteId: String?,
  noteCategoryCode: String?,
): CommunicationsLaunchRequest = when {
  !communicationPubId.isNullOrBlank() && !communicationEvtCode.isNullOrBlank() -> {
    CommunicationsLaunchRequest.Communication(communicationPubId, communicationEvtCode)
  }
  !noteId.isNullOrBlank() && !noteCategoryCode.isNullOrBlank() -> {
    CommunicationsLaunchRequest.Note(noteId, noteCategoryCode)
  }
  else -> CommunicationsLaunchRequest.Tab(tabFromRoute(initialTab))
}

private fun matchesArchiveSearch(query: String, vararg fields: String?): Boolean =
  query.isBlank() || fields.any { it?.contains(query.trim(), ignoreCase = true) == true }

private val circularTag = Regex("""</?[A-Za-z][A-Za-z0-9:-]*(?=[\s/>])[^>]*>""")

private val circularHtmlSafelist = Safelist.relaxed()
  .removeTags("img")
  .removeProtocols("a", "href", "ftp", "mailto")

internal fun sanitizedCircularHtml(content: String): String? {
  if (!circularTag.containsMatchIn(content)) return null
  val sanitized = Jsoup.clean(content, circularHtmlSafelist)
  return sanitized.takeIf { Jsoup.parseBodyFragment(it).body().childrenSize() > 0 }
}

@Composable
private fun CommunicationBody(detail: CommunicationDetail, context: Context) {
  val allowLeaving = LocalAllowAppLeaving.current
  val html = remember(detail.content) { sanitizedCircularHtml(detail.content) }
  val rendered = remember(detail.content, detail.communication.title) {
    renderCommunicationContent(detail.content, detail.communication.title)
  }
  val plainBody: @Composable () -> Unit = {
    if (rendered.isBlank()) {
      Text(
        text = "Nessun contenuto fornito dal registro per questa comunicazione.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    } else {
      Text(text = rendered, style = MaterialTheme.typography.bodyLarge)
    }
  }
  if (html != null) {
    FluidWebContent(
      html = html,
      state = rememberFluidWebContentState(),
      modifier = Modifier.fillMaxWidth(),
      sizing = FluidWebSizing.WrapContent(),
      darkening = isDarkAppearance(),
      onRequest = { FluidWebResponse.Block },
      onLinkClick = { link ->
        val uri = Uri.parse(link.url).normalizeScheme()
        if ((uri.scheme == "http" || uri.scheme == "https") && !uri.host.isNullOrBlank()) {
          allowLeaving()
          runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        }
      },
      failure = { plainBody() },
    )
  } else {
    plainBody()
  }
}

@Composable
private fun isDarkAppearance(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

internal fun renderCommunicationContent(rawContent: String?, title: String): String {
  val raw = rawContent?.trim().orEmpty()
  if (raw.isEmpty()) return ""
  // Se sembra HTML, estrai il testo via JSoup preservando i ritorni a capo dei <br> e dei <p>.
  val plain = if (circularTag.containsMatchIn(raw)) {
    runCatching {
      val doc = Jsoup.parse(raw)
      doc.outputSettings().prettyPrint(false)
      val singleBreak = "[[CVEX_BR_1]]"
      val doubleBreak = "[[CVEX_BR_2]]"
      doc.select("br").after(singleBreak)
      doc.select("p, div, li, tr").after(doubleBreak)
      doc.text()
        .replace(doubleBreak, "\n\n")
        .replace(singleBreak, "\n")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
    }.getOrDefault(raw)
  } else {
    raw
  }
  // Strip del titolo duplicato in cima al body (case-insensitive, anche se segue una nuova riga).
  val normalizedTitle = title.trim()
  val withoutDuplicateTitle = if (normalizedTitle.isNotEmpty() && plain.length >= normalizedTitle.length) {
    val head = plain.take(normalizedTitle.length)
    if (head.equals(normalizedTitle, ignoreCase = true)) {
      plain.substring(normalizedTitle.length).trimStart('\n', '\r', ' ', '\t', ':', '-', '·')
    } else {
      plain
    }
  } else {
    plain
  }
  return withoutDuplicateTitle.trim().ifBlank { plain.trim() }
}

private fun shareText(context: Context, title: String, text: String) {
  val intent = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_TEXT, text)
  }
  runCatching { context.startActivity(Intent.createChooser(intent, title)) }
}

private fun shareCommunication(context: Context, communication: Communication) {
  shareText(
    context = context,
    title = "Condividi comunicazione",
    text = buildString {
      append(communication.title)
      if (communication.sender.isNotBlank()) append("\n").append(communication.sender)
      append("\n").append(communication.date.toReadableDate())
      communication.contentPreview.takeIf { it.isNotBlank() }?.let { append("\n\n").append(it) }
    },
  )
}

private fun shareNote(context: Context, note: Note) {
  shareText(
    context = context,
    title = "Condividi nota",
    text = buildString {
      append(note.title.ifBlank { note.categoryLabel })
      append("\n").append(note.date.toReadableDate())
      note.contentPreview.takeIf { it.isNotBlank() }?.let { append("\n\n").append(it) }
    },
  )
}
