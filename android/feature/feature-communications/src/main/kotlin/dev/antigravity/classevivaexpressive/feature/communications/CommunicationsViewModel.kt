package dev.antigravity.classevivaexpressive.feature.communications

import dev.antigravity.classevivaexpressive.core.designsystem.theme.PickedAttachment
import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaRepository
import dev.antigravity.classevivaexpressive.core.domain.model.AuthRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.BoardAttempt
import dev.antigravity.classevivaexpressive.core.domain.model.SentFile
import dev.antigravity.classevivaexpressive.core.domain.model.UnknownFile
import dev.antigravity.classevivaexpressive.core.domain.model.SubmissionUncertain
import dev.antigravity.classevivaexpressive.core.domain.model.CompleteOnSite
import dev.antigravity.classevivaexpressive.core.domain.model.MissingSubmission
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardActionType
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardReply
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.NoteDetail
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.latestSyncStatus
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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

/**
 * Dove si trova un allegato, detto sulla sua tessera ([dev.antigravity.fluidengine.ui.fluid.FluidFileTile]).
 * Assente dalla mappa: e' ancora remoto. Il vecchio dialogo bloccante («Controllo la memoria locale...»)
 * non c'e' piu': il progresso e l'errore stanno sull'allegato stesso.
 */
enum class AttachmentTransfer {
  Downloading,
  Ready,
  Failed,
}

/** Lo stato del tasto «Aggiungi all'agenda» di una circolare. */
sealed interface AgendaShortcutState {
  data object Saving : AgendaShortcutState
  data class Added(val date: LocalDate) : AgendaShortcutState
}

data class PendingAnswer(
  val communicationId: String,
  val type: NoticeboardActionType,
  val accept: Boolean? = null,
  val previousReply: NoticeboardReply? = null,
)

private data class Submission(val answer: PendingAnswer? = null)

private fun CommunicationDetail.duringSubmission(answer: PendingAnswer?): CommunicationDetail {
  if (answer == null || answer.communicationId != communication.id) return this
  val shown = when (answer.type) {
    NoticeboardActionType.ACKNOWLEDGE -> communication.copy(signReply = answer.previousReply)
    NoticeboardActionType.JOIN -> communication.copy(joinReply = answer.previousReply)
    else -> return this
  }
  return if (shown == communication) this else copy(communication = shown)
}

data class CommunicationsUiState(
  val communications: List<Communication> = emptyList(),
  val notes: List<Note> = emptyList(),
  val selectedCommunication: CommunicationDetail? = null,
  val selectedNote: NoteDetail? = null,
  val lastMessage: CommunicationsMessage? = null,
  val isSubmittingAction: Boolean = false,
  val pendingAnswer: PendingAnswer? = null,
  val isRefreshing: Boolean = false,
  val pendingOpenAttachment: PendingOpenAttachment? = null,
  /** Per chiave d'allegato ([transferKey]). */
  val attachmentTransfers: Map<String, AttachmentTransfer> = emptyMap(),
  /**
   * Le bozze di risposta, per id di circolare. Stanno qui e non in un `remember` del dettaglio: il
   * dettaglio passa dal pop-up del telefono al pannello del tablet (rotazione, finestra ridimensionata)
   * e con lui se ne andava quello che si stava scrivendo.
   */
  val replyDrafts: Map<String, String> = emptyMap(),
  val repliesToVerify: Set<String> = emptySet(),
  /** Per id di circolare. */
  val agendaShortcuts: Map<String, AgendaShortcutState> = emptyMap(),
  val syncStatus: SyncStatus = SyncStatus(),
  /**
   * Il dettaglio aperto e' ancora la copia dell'elenco e la lettura vera non e' arrivata: le risposte
   * a firma e adesione aspettano, perche' quella salvata su ClasseViva si sa solo dalla lettura.
   */
  val isLoadingDetail: Boolean = false,
) {
  fun pendingAnswerFor(communicationId: String): PendingAnswer? =
    pendingAnswer?.takeIf { it.communicationId == communicationId }
}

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
  // opened, so it is counted separately from the unread ones rather than folded into them. A sign or
  // join request stops counting once it has an answer, the same rule as the row badge.
  val pending = communications.count { it.asksSomething() }
  if (pending > 0) add(if (pending == 1) "1 da confermare" else "$pending da confermare")
  val unreadNotes = notes.count { !it.read }
  if (unreadNotes > 0) add(if (unreadNotes == 1) "1 nota nuova" else "$unreadNotes note nuove")
}

private data class CommunicationsInteractionState(
  val attachmentTransfers: Map<String, AttachmentTransfer>,
  val replyDrafts: Map<String, ReplyDraft>,
  val agendaShortcuts: Map<String, AgendaShortcutState>,
)

private data class CommunicationsRuntimeState(
  val isRefreshing: Boolean,
  val pendingOpenAttachment: PendingOpenAttachment?,
  val interaction: CommunicationsInteractionState,
  val syncStatus: SyncStatus,
  val isLoadingDetail: Boolean,
)

@HiltViewModel
class CommunicationsViewModel @Inject constructor(
  private val communicationsRepository: CommunicationsRepository,
  private val dashboardRepository: DashboardRepository,
  private val agendaRepository: AgendaRepository,
  savedStateHandle: SavedStateHandle,
  authRepository: AuthRepository,
  schoolYearRepository: SchoolYearRepository,
) : ViewModel() {
  private val selectedCommunication = MutableStateFlow<CommunicationDetail?>(null)
  private val selectedNote = MutableStateFlow<NoteDetail?>(null)
  private val lastMessage = MutableStateFlow<CommunicationsMessage?>(null)
  private val submission = MutableStateFlow<Submission?>(null)
  private val isLoadingDetail = MutableStateFlow(false)
  private val isRefreshing = MutableStateFlow(false)
  private val pendingOpenAttachment = MutableStateFlow<PendingOpenAttachment?>(null)
  private val attachmentTransfers = MutableStateFlow<Map<String, AttachmentTransfer>>(emptyMap())
  private val replyDrafts = ReplyDrafts(savedStateHandle)
  private val agendaShortcuts = MutableStateFlow<Map<String, AgendaShortcutState>>(emptyMap())
  internal val uploadChoice = androidx.compose.runtime.mutableStateOf<Pair<String, CommunicationDetail>?>(null)
  private var actionJob: Job? = null
  private var detailRequest: Job? = null
  private var detailRequestVersion = 0L
  private var listDetailVersion: Long? = null

  private val contentState = combine(
    communicationsRepository.observeCommunications(),
    communicationsRepository.observeNotes(),
    selectedCommunication,
  ) { communications, notes, communication ->
    // Il dettaglio e' una copia presa quando si apre, e aprirlo la segna letta: l'elenco lo
    // sapeva subito, il dettaglio no, e continuava a offrire "Segna come letta" accanto a una
    // circolare gia' letta. Lo stato di lettura si prende dall'elenco, e cosi' una risposta a firma
    // o adesione data altrove (lo scorrimento sulla riga, Aria) mentre il dettaglio e' aperto.
    val reconciled = communication?.let { detail ->
      val listed = communications.firstOrNull { it.id == detail.communication.id } ?: return@let detail
      val current = detail.communication
      val answeredJoin = listed.joinReply?.takeIf { it != NoticeboardReply.PENDING }
      val answeredSign = listed.signReply?.takeIf { it != NoticeboardReply.PENDING }
      val merged = current.copy(
        read = current.read || listed.read,
        joinReply = answeredJoin ?: current.joinReply,
        signReply = answeredSign ?: current.signReply,
      )
      if (merged == current) detail else detail.copy(communication = merged)
    }
    Triple(communications, notes, reconciled)
  }

  private val interactionState = combine(
    attachmentTransfers,
    replyDrafts.current,
    agendaShortcuts,
  ) { transfers, drafts, agenda ->
    CommunicationsInteractionState(transfers, drafts, agenda)
  }

  val state = combine(
    contentState,
    selectedNote,
    lastMessage,
    submission,
    combine(
      isRefreshing,
      pendingOpenAttachment,
      interactionState,
      dashboardRepository.observeSyncStatus(),
      isLoadingDetail,
    ) { refreshing, openAttachment, interaction, syncStatus, loadingDetail ->
      CommunicationsRuntimeState(refreshing, openAttachment, interaction, syncStatus, loadingDetail)
    },
  ) { content, note, message, submitting, runtime ->
    val (communications, notes, communication) = content
    val replyingTo = submitting?.answer?.takeIf { it.type == NoticeboardActionType.REPLY }?.communicationId
    CommunicationsUiState(
      communications = communications,
      notes = notes,
      selectedCommunication = communication?.duringSubmission(submitting?.answer)?.let {
        if (runtime.interaction.replyDrafts[it.communication.id]?.filePending == true &&
          submitting?.answer?.type != NoticeboardActionType.UPLOAD) it.copy(fileCheck = it.fileCheck ?: BoardAttempt(UnknownFile)) else it
      },
      selectedNote = note,
      lastMessage = message,
      isSubmittingAction = submitting != null,
      pendingAnswer = submitting?.answer,
      isRefreshing = runtime.isRefreshing,
      pendingOpenAttachment = runtime.pendingOpenAttachment,
      attachmentTransfers = runtime.interaction.attachmentTransfers,
      replyDrafts = runtime.interaction.replyDrafts.filterValues { it.text.isNotEmpty() }.mapValues { it.value.text },
      repliesToVerify = runtime.interaction.replyDrafts.filter { (id, draft) -> draft.started && id != replyingTo }.keys,
      agendaShortcuts = runtime.interaction.agendaShortcuts,
      syncStatus = runtime.syncStatus,
      isLoadingDetail = runtime.isLoadingDetail,
    )
  }.stateIn(
    viewModelScope,
    SharingStarted.WhileSubscribed(5_000, replayExpirationMillis = 0),
    CommunicationsUiState(syncStatus = dashboardRepository.latestSyncStatus()),
  )

  internal val stuckSince = communicationsRepository.observeCommunicationsStuckSince()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

  init {
    // Anche a Bacheca chiusa, l'uscita deve eliminare le bozze prima di un nuovo accesso.
    viewModelScope.launch {
      combine(
        authRepository.session,
        authRepository.observeDataEpoch(),
        schoolYearRepository.observeSelectedSchoolYear(),
      ) { session, _, year ->
        session?.let { ReplyOwner(it.studentId, year.id, it.loginId, authRepository.authenticationEpoch()) }
      }.distinctUntilChanged().collect { owner ->
        if (replyDrafts.owner != null && owner != replyDrafts.owner) {
          dismissDetail()
          val type = submission.value?.answer?.type
          if (type == NoticeboardActionType.REPLY || type == NoticeboardActionType.UPLOAD) {
            actionJob?.cancel()
            submission.value = null
          }
          lastMessage.value = null
        }
        replyDrafts.select(owner)
        selectedCommunication.value?.let(::acceptRegisteredReply)
      }
    }
    requestRefresh(force = false, showIndicator = false)
  }

  fun refresh() {
    requestRefresh(force = true, showIndicator = true)
  }

  fun openCommunication(pubId: String, evtCode: String) {
    val requestVersion = beginDetailRequest()
    selectedNote.value = null
    selectedCommunication.value = null
    isLoadingDetail.value = true
    detailRequest = viewModelScope.launch {
      try {
        loadCommunication(pubId, evtCode, requestVersion)
      } finally {
        if (requestVersion == detailRequestVersion) isLoadingDetail.value = false
      }
    }
  }

  private suspend fun loadCommunication(pubId: String, evtCode: String, requestVersion: Long) {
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
    if (requestVersion != detailRequestVersion) return
    result
      .onSuccess {
        acceptRegisteredReply(it)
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

  /**
   * Scarica (se serve) e apre un allegato, senza fermare il resto della pagina.
   *
   * Il progresso e l'eventuale errore stanno sulla tessera dell'allegato ([attachmentTransfers]); le
   * azioni della circolare restano disponibili mentre il file arriva. Lo stesso allegato non parte due
   * volte, due allegati diversi si.
   */
  fun openAttachment(attachment: RemoteAttachment, context: Context) {
    val key = attachment.transferKey()
    if (attachmentTransfers.value[key] == AttachmentTransfer.Downloading) return
    val fileName = attachment.name.ifBlank { "allegato" }
    if (!attachment.isOpenable()) {
      lastMessage.value = CommunicationsMessage(
        text = "$fileName si apre solo dal portale ClasseViva.",
        kind = CommunicationsMessageKind.Info,
      )
      return
    }
    setTransfer(key, AttachmentTransfer.Downloading)
    viewModelScope.launch {
      try {
        communicationsRepository.resolveAttachmentLocalPath(attachment).rethrowCancellation()
          .onSuccess { path ->
            val localFile = java.io.File(path)
            runCatching {
              FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", localFile)
            }.onSuccess { uri ->
              setTransfer(key, AttachmentTransfer.Ready)
              val resolvedMime = attachmentMimeType(attachment)
                ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
              pendingOpenAttachment.value = PendingOpenAttachment(
                uri = uri,
                fileName = fileName,
                mimeType = resolvedMime,
                sizeBytes = localFile.length().takeIf { it > 0L },
                identity = attachmentIdentity(key),
                revision = "${localFile.length()}:${localFile.lastModified()}",
              )
            }.onFailure { failAttachment(key, it) }
          }
          .onFailure { failAttachment(key, it) }
      } catch (cancelled: CancellationException) {
        attachmentTransfers.update { it - key }
        throw cancelled
      }
    }
  }

  fun clearPendingUri() {
    pendingOpenAttachment.value = null
  }

  fun reportAttachmentOpenFailure(error: Throwable) {
    val identity = pendingOpenAttachment.value?.identity
    pendingOpenAttachment.value = null
    val key = identity?.removePrefix(ATTACHMENT_IDENTITY_PREFIX)
    if (key != null) setTransfer(key, AttachmentTransfer.Failed)
    lastMessage.value = CommunicationsMessage(
      text = error.message ?: "Nessuna app disponibile per aprire questo allegato.",
      kind = CommunicationsMessageKind.Error,
    )
  }

  private fun failAttachment(key: String, error: Throwable) {
    setTransfer(key, AttachmentTransfer.Failed)
    lastMessage.value = CommunicationsMessage(
      text = error.message ?: "Impossibile aprire l'allegato.",
      kind = CommunicationsMessageKind.Error,
    )
  }

  private fun setTransfer(key: String, transfer: AttachmentTransfer) {
    attachmentTransfers.update { it + (key to transfer) }
  }

  // ─── Bozze di risposta ────────────────────────────────────────────────────

  internal fun updateReplyDraft(detail: CommunicationDetail, text: String) {
    if (detail.matchesOwner() && selectedCommunication.value?.communication?.id == detail.communication.id) {
      updateReplyDraft(detail.communication.id, text)
    }
  }

  internal fun updateReplyDraft(communicationId: String, text: String) {
    if (hasRegisteredReply(communicationId)) return
    val current = replyDrafts.current.value[communicationId]
    if (current?.started != true) replyDrafts.put(communicationId, ReplyDraft(text))
  }

  private fun hasRegisteredReply(id: String): Boolean {
    val selected = selectedCommunication.value ?: return false
    return selected.communication.id == id && selected.replyText != null
  }

  private fun CommunicationDetail.matchesOwner(): Boolean {
    val owner = replyDrafts.owner ?: return false
    return (sourceStudentId == null || sourceStudentId == owner.student) &&
      (sourceSchoolYearId == null || sourceSchoolYearId == owner.year)
  }

  private fun acceptRegisteredReply(detail: CommunicationDetail) {
    if (!detail.matchesOwner()) return
    val id = detail.communication.id
    val draft = replyDrafts.current.value[id]
    if (detail.replyText != null) replyDrafts.put(id, null)
    else if (draft?.started == true && detail.replyChecked && !detail.verifyReply && submission.value?.answer?.communicationId != id) {
      replyDrafts.put(id, draft.copy(started = false))
      lastMessage.value = CommunicationsMessage(MissingSubmission, CommunicationsMessageKind.Info)
    }
  }

  // ─── Aggiungi all'agenda ──────────────────────────────────────────────────

  fun addToAgenda(detail: CommunicationDetail) = addToAgenda(detail, LocalDate.now())

  /**
   * Mette la circolare in agenda come evento personale, alla prima data futura che nomina (domani se
   * non ne nomina). Il tasto mostra subito il risultato; la notifica dice che data si e' scelta.
   */
  internal fun addToAgenda(detail: CommunicationDetail, today: LocalDate) {
    val id = detail.communication.id
    if (agendaShortcuts.value[id] == AgendaShortcutState.Saving) return
    val body = renderCommunicationContent(detail.content, detail.communication.title)
    val suggestion = suggestAgendaDate(detail.communication.title, body, today)
    agendaShortcuts.update { it + (id to AgendaShortcutState.Saving) }
    viewModelScope.launch {
      try {
        val existing = agendaRepository.addCustomEvent(buildAgendaEvent(detail, suggestion))
        val date = existing?.let { LocalDate.parse(it.date) } ?: suggestion.date
        agendaShortcuts.update { it + (id to AgendaShortcutState.Added(date)) }
        if (existing != null) {
          val day = date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", italianLocale))
          lastMessage.value = CommunicationsMessage("Già in agenda per il $day.", CommunicationsMessageKind.Info)
          return@launch
        }
        val day = date.format(DateTimeFormatter.ofPattern("d MMMM", italianLocale))
        lastMessage.value = CommunicationsMessage(
          text = if (suggestion.foundInText) {
            "Aggiunta all'agenda per il $day."
          } else {
            "Nessuna data nel testo: aggiunta all'agenda per domani."
          },
          kind = CommunicationsMessageKind.Success,
        )
      } catch (cancelled: CancellationException) {
        agendaShortcuts.update { it - id }
        throw cancelled
      } catch (error: Exception) {
        agendaShortcuts.update { it - id }
        lastMessage.value = CommunicationsMessage(
          text = error.message ?: "Non sono riuscito ad aggiungere la circolare all'agenda.",
          kind = CommunicationsMessageKind.Error,
        )
      }
    }
  }

  // ─── Azioni sulla circolare ───────────────────────────────────────────────

  /** Firma la circolare ([accept] vero) o rifiuta la firma. */
  fun acknowledge(detail: CommunicationDetail, accept: Boolean = true) = acknowledge(detail, accept, onSent = {})

  internal fun acknowledge(detail: CommunicationDetail, accept: Boolean, onSent: (String) -> Unit) {
    runCommunicationAction(
      answer = PendingAnswer(
        detail.communication.id, NoticeboardActionType.ACKNOWLEDGE, accept, detail.communication.signReply,
      ),
      onSent = onSent,
      successMessage = if (accept) "Firma inviata." else "Rifiuto della firma inviato.",
      errorMessage = if (accept) "Non sono riuscito a firmare la circolare." else "Non sono riuscito a rifiutare la firma.",
    ) {
      communicationsRepository.acknowledgeCommunication(detail, accept)
    }
  }

  fun reply(detail: CommunicationDetail, text: String) = reply(detail, text, onSent = {})

  internal fun reply(detail: CommunicationDetail, text: String, onSent: (String) -> Unit) {
    val id = detail.communication.id
    if (NoticeboardActionType.REPLY in detail.siteActions || detail.verifyReply || replyDrafts.current.value[id]?.started == true) return
    if (detail.replyText != null || hasRegisteredReply(id) || !detail.matchesOwner() || text.isBlank()) return
    runCommunicationAction(
      answer = PendingAnswer(id, NoticeboardActionType.REPLY),
      onSent = { message ->
        // Inviata: la bozza ha finito il suo lavoro, da qui parla la risposta del registro.
        replyDrafts.put(id, null)
        onSent(message)
      },
      successMessage = "Risposta inviata.",
      errorMessage = "Non sono riuscito a inviare la risposta.",
    ) {
      replyDrafts.put(id, ReplyDraft(text, started = true))
      communicationsRepository.replyToCommunication(detail, text)
    }
  }

  /** Aderisce alla circolare ([accept] vero) o dice di non aderire. */
  fun join(detail: CommunicationDetail, accept: Boolean = true) = join(detail, accept, onSent = {})

  internal fun join(detail: CommunicationDetail, accept: Boolean, onSent: (String) -> Unit) {
    runCommunicationAction(
      answer = PendingAnswer(detail.communication.id, NoticeboardActionType.JOIN, accept, detail.communication.joinReply),
      onSent = onSent,
      successMessage = if (accept) "Adesione inviata." else "Hai indicato che non aderisci.",
      errorMessage = if (accept) "Non sono riuscito a inviare l'adesione." else "Non sono riuscito a inviare la risposta.",
    ) {
      communicationsRepository.joinCommunication(detail, accept)
    }
  }

  internal fun beginUpload(detail: CommunicationDetail): Boolean {
    if (uploadChoice.value != null || submission.value != null || !detail.matchesOwner() || NoticeboardActionType.UPLOAD in detail.siteActions) return false
    if (!detail.fileConfirmed && (detail.verifyFile || replyDrafts.current.value[detail.communication.id]?.filePending == true)) return false
    uploadChoice.value = java.util.UUID.randomUUID().toString() to detail
    return true
  }

  internal fun upload(id: String, read: (suspend () -> PickedAttachment?)?) {
    val detail = uploadChoice.value?.takeIf { it.first == id }?.second ?: return
    uploadChoice.value = null
    if (read == null || !detail.matchesOwner() || submission.value != null) return
    val owner = replyDrafts.owner
    runCommunicationAction(
      answer = PendingAnswer(detail.communication.id, NoticeboardActionType.UPLOAD),
      successMessage = SentFile,
      errorMessage = "Non sono riuscito a caricare il file richiesto.",
    ) {
      val file = try {
        read()
      } catch (error: java.io.IOException) {
        return@runCommunicationAction Result.failure(error)
      } catch (_: Exception) {
        currentCoroutineContext().ensureActive()
        null
      }
      if (owner != replyDrafts.owner) throw CancellationException()
      if (file == null) {
        Result.failure(IllegalStateException("Non riesco a leggere il file scelto."))
      } else {
        val notice = detail.communication.id
        replyDrafts.markFile(notice, true)
        val result = communicationsRepository.uploadCommunicationFile(detail, file.fileName, file.mimeType, file.bytes)
        currentCoroutineContext().ensureActive()
        if (owner == replyDrafts.owner && result.isFailure && !detail.verifyFile && result.exceptionOrNull() !is SubmissionUncertain) {
          replyDrafts.markFile(notice, false)
        }
        result
      }
    }
  }

  fun dismissDetail() {
    uploadChoice.value = null
    beginDetailRequest()
    selectedCommunication.value = null
    selectedNote.value = null
  }

  /** A later tap or dismissal owns the detail even if the earlier network call finishes late. */
  private fun beginDetailRequest(): Long {
    detailRequestVersion += 1L
    detailRequest?.cancel()
    detailRequest = null
    isLoadingDetail.value = false
    return detailRequestVersion
  }

  internal fun cancelPendingListDetail() {
    listDetailVersion = null
  }

  fun acknowledgeFromList(pubId: String, evtCode: String) =
    acknowledgeFromList(pubId, evtCode, onSent = {})

  internal fun acknowledgeFromList(pubId: String, evtCode: String, onSent: (String) -> Unit) {
    if (!submission.compareAndSet(null, Submission())) return
    listDetailVersion = detailRequestVersion
    val owner = replyDrafts.owner
    viewModelScope.launch {
      try {
        communicationsRepository.getCommunicationDetail(pubId, evtCode).rethrowCancellation()
          .onSuccess { detail ->
            currentCoroutineContext().ensureActive()
            if (owner != null && owner != replyDrafts.owner) return@launch
            acceptRegisteredReply(detail)
            val communication = detail.communication
            if (!detail.canSignFromList) {
              if (listDetailVersion == detailRequestVersion) {
                beginDetailRequest()
                selectedNote.value = null
                selectedCommunication.value = detail
              }
              return@launch
            }
            submission.value = Submission(
              PendingAnswer(communication.id, NoticeboardActionType.ACKNOWLEDGE, true, communication.signReply),
            )
            communicationsRepository.acknowledgeCommunication(detail).rethrowCancellation()
              .onSuccess {
                currentCoroutineContext().ensureActive()
                if (owner != replyDrafts.owner) return@launch
                acceptRegisteredReply(it)
                onSent("Firma inviata.")
                lastMessage.value = CommunicationsMessage(
                  text = "Firma inviata.",
                  kind = CommunicationsMessageKind.Success,
                )
              }
              .onFailure {
                lastMessage.value = CommunicationsMessage(
                  text = it.message ?: "Non sono riuscito a firmare la circolare.",
                  kind = CommunicationsMessageKind.Error,
                )
              }
          }
          .onFailure {
            lastMessage.value = CommunicationsMessage(
              text = it.message ?: "Non sono riuscito a firmare la circolare.",
              kind = CommunicationsMessageKind.Error,
            )
          }
      } finally {
        listDetailVersion = null
        submission.value = null
      }
    }
  }

  fun markAllAsRead() {
    if (!submission.compareAndSet(null, Submission())) return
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
        submission.value = null
      }
    }
  }

  fun markCommunicationRead(id: String) {
    if (!submission.compareAndSet(null, Submission())) return
    viewModelScope.launch {
      try {
        markRead(id).onFailure { error ->
          lastMessage.value = CommunicationsMessage(
            error.message ?: "Errore durante l'operazione.",
            CommunicationsMessageKind.Error,
          )
        }
      } finally {
        submission.value = null
      }
    }
  }

  internal fun markSelectedAsRead(ids: Set<String>) {
    val unread = state.value.communications.filter { !it.read && it.id in ids }.mapTo(mutableSetOf()) { it.id }
    if (unread.isEmpty() || !submission.compareAndSet(null, Submission())) return
    viewModelScope.launch {
      try {
        // Il testo del guasto dice gia' quante restano: quelle accettate dal registro sono lette.
        lastMessage.value = communicationsRepository.markCommunicationsRead(unread).rethrowCancellation().fold(
          onSuccess = {
            CommunicationsMessage("Comunicazioni selezionate segnate come lette sul telefono.", CommunicationsMessageKind.Success)
          },
          onFailure = { error ->
            CommunicationsMessage(error.message ?: "Errore durante l'operazione.", CommunicationsMessageKind.Error)
          },
        )
      } finally {
        submission.value = null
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

  internal fun reportPortalOpenFailure() {
    lastMessage.value = CommunicationsMessage("Impossibile aprire il registro.", CommunicationsMessageKind.Error)
  }

  private fun runCommunicationAction(
    answer: PendingAnswer,
    successMessage: String,
    errorMessage: String,
    onSent: (String) -> Unit = {},
    block: suspend () -> Result<CommunicationDetail>,
  ) {
    val active = Submission(answer)
    if (!submission.compareAndSet(null, active)) return
    val owner = replyDrafts.owner
    val requestVersion = if (selectedCommunication.value?.communication?.id == answer.communicationId) {
      beginDetailRequest()
    } else null
    actionJob = viewModelScope.launch {
      try {
        val result = block().rethrowCancellation()
        currentCoroutineContext().ensureActive()
        if (owner != null && owner != replyDrafts.owner) return@launch
        val error = result.exceptionOrNull()
        val id = answer.communicationId
        val updated = result.getOrNull() ?: (error as? SubmissionUncertain)?.registered
        updated?.let(::acceptRegisteredReply)
        if (requestVersion == detailRequestVersion && selectedCommunication.value?.communication?.id == id) {
          selectedCommunication.value = selectedCommunication.value?.let {
            when {
              updated != null -> updated.copy(siteActions = it.siteActions)
              error is CompleteOnSite -> it.copy(siteActions = it.siteActions + (answer.type to error.url))
              error is SubmissionUncertain && answer.type == NoticeboardActionType.UPLOAD -> it.copy(fileCheck = it.fileCheck ?: BoardAttempt(UnknownFile))
              else -> it
            }
          }
        }
        if (error == null) onSent(successMessage)
        else if (answer.type == NoticeboardActionType.REPLY && error !is SubmissionUncertain) {
          replyDrafts.current.value[id]?.let { replyDrafts.put(id, it.copy(started = false)) }
        }
        val kind = when (error) {
          null -> if (answer.type == NoticeboardActionType.UPLOAD) CommunicationsMessageKind.Info else CommunicationsMessageKind.Success
          is CompleteOnSite, is SubmissionUncertain -> CommunicationsMessageKind.Info
          else -> CommunicationsMessageKind.Error
        }
        lastMessage.value = CommunicationsMessage(if (error == null) successMessage else error.message ?: errorMessage, kind)
      } finally {
        if (submission.value === active) submission.value = null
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

private const val ATTACHMENT_IDENTITY_PREFIX = "comm:"

internal fun attachmentIdentity(key: String): String = "$ATTACHMENT_IDENTITY_PREFIX$key"

private fun <T> Result<T>.rethrowCancellation(): Result<T> = also {
  val failure = exceptionOrNull()
  if (failure is CancellationException) throw failure
}
