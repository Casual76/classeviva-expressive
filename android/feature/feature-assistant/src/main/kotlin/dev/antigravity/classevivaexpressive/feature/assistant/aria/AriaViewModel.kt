package dev.antigravity.classevivaexpressive.feature.assistant.aria

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.assistant.actions.NavigationRequest
import dev.antigravity.classevivaexpressive.core.assistant.pampai.AriaBridgeGateway
import dev.antigravity.classevivaexpressive.core.assistant.runtime.AssistantActionExecutor
import dev.antigravity.classevivaexpressive.core.domain.model.AuthRepository
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChat
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentAnswer
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFile
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileChats
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileForm
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileInfo
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileNames
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileSource
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileTypes
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPage
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPageRange
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistProgress
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistReceipt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistStart
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistStatus
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTask
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTexts
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTicket
import dev.antigravity.fluidengine.aiui.aria.FluidAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaNote
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaNoteKind
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaRequest
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaTurn
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaUnavailable
import dev.antigravity.fluidengine.aiui.aria.fluidAskAriaState
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Istantanea immutabile di un allegato prodotta in una singola lettura dello stream sorgente:
 * l'impronta [revision] e i byte letti da [openSource] coincidono esattamente (zero TOCTOU).
 * Il chiamante deve sempre invocare [release] al termine dell'invio.
 */
data class AriaFileSnapshot(
  val revision: String,
  val sizeBytes: Long?,
  val openSource: () -> AiAssistFileSource?,
  val release: () -> Unit = {},
  val exceedsStageLimit: Boolean = false,
  val stageLimitBytes: Long? = null,
  val stagedFile: File? = null,
  val sniffedPhotoMime: String? = null,
)

/**
 * Esito tipizzato dell'estrazione testo UTF-8 per Aria (es. da `FluidViewerText` su PDF/Office/Data
 * in Fase 3), cosi' `AriaViewModel` mappa fedelmente `FileNoText`, `FileUnreadable`, `FileUnsupported`
 * e `FileTooLarge` senza dipendere da `:engine-viewer`.
 */
sealed interface AriaTextExtractionResult {
  data class Ready(val source: AiAssistFileSource) : AriaTextExtractionResult
  data object NoText : AriaTextExtractionResult
  data object Damaged : AriaTextExtractionResult
  data object Unsupported : AriaTextExtractionResult
  data class TooLarge(val maxBytes: Long) : AriaTextExtractionResult
}

/**
 * File selezionato dall'utente per una domanda con `ScopeFile` (F9.13 / Fase 2.2 / Fase 3).
 *
 * [openSource] apre la sorgente originale al momento dell'invio; [openTextSource] o [extractText]
 * (es. `FluidViewerText` per PDF/Office/Data nel visore in-app) forniscono il testo UTF-8 estratto
 * quando il modello accetta solo la forma [AiAssistFileForm.Text]; [prepareSnapshot] (opzionale)
 * legge lo stream una sola volta producendo insieme impronta SHA-256 e copia privata immutabile
 * usata per l'invio (zero TOCTOU).
 */
data class AriaAttachedFile(
  val name: String,
  val mimeType: String,
  val sizeBytes: Long?,
  val identity: String,
  val revision: String,
  val openSource: () -> AiAssistFileSource?,
  val openTextSource: (suspend () -> AiAssistFileSource?)? = null,
  val prepareSnapshot: (suspend () -> AriaFileSnapshot?)? = null,
  val pageCount: Int? = null,
  val forceTextOnly: Boolean = false,
  val extractText: (suspend (
    openRawSource: () -> AiAssistFileSource?,
    stagedFile: File?,
    maxChars: Int,
    maxUtf8Bytes: Long,
    pages: AiAssistPageRange?,
  ) -> AriaTextExtractionResult)? = null,
)

/** Avviso contestuale sulla selezione file (conserva eventuale azione «Aggiorna PampAI» / «Apri PampAI»). */
data class AriaAttachmentNotice(
  val message: String,
  val action: String? = null,
  val actionLabel: String? = null,
)

/** Richiesta di consenso in attesa di essere lanciata dalla UI (sopravvive alle ricomposizioni). */
data class PendingConsentLaunch(
  val generation: Long,
  val requestId: String,
  val intent: Intent,
)

/** Richiesta di sblocco di `FluidAskAriaState.pending` (sopravvive alle ricomposizioni). */
data class PendingAriaRelease(
  val requestId: String,
  val restoreDraft: Boolean,
)

/** Eventi one-shot buffered che [AriaViewModel] affida alla UI (Activity / Compose). */
sealed interface AriaUiEffect {
  /** Apre PampAI o Pampa Store (es. «Installa PampAI», «Aggiorna PampAI», «Apri PampAI»). */
  data class OpenExternalIntent(val intent: Intent) : AriaUiEffect

  /** Apre una chat specifica in PampAI tramite `StartActivityForResult` (`AiAssistChatLink`). */
  data class OpenChatForResult(val intent: Intent) : AriaUiEffect

  /** Pampa Store non e' installato: mostra la guida `AiAssistTexts.installHint()`. */
  data class ShowInstallHint(val message: String) : AriaUiEffect
}

private data class SessionStamp(
  val studentId: String?,
  val authEpoch: Long,
)

private data class PendingAriaQuestion(
  val generation: Long,
  val request: FluidAskAriaRequest,
  val pageContext: AriaPageContext?,
  val sendPage: Boolean,
  val attachedFile: AriaAttachedFile?,
  val session: SessionStamp,
  val requireAttachment: Boolean = false,
)

/**
 * ViewModel di «Chiedi ad Aria» (Solo Aria via PampAI, Fluid Engine 4.0 R35).
 *
 * Invarianti garantite:
 * - Ogni domanda e ogni consenso sono vincolati a `generation`, `request.id` e `SessionStamp`
 *   (`studentId` + `authenticationEpoch()`): risultati tardivi dopo Ferma, nuovo invio, logout o
 *   cambio studente vengono scartati.
 * - La ripresa automatica dopo `ConsentRequired` avviene **solo** per rifiuti precedenti
 *   all'accettazione (zero ricevute, zero passi, zero testo e `progress.retryable == true`): una
 *   revoca a meta' domanda mostra le ricevute e non ripete mai scritture.
 * - Le transizioni critiche (`pendingConsentLaunch`, `pendingRelease`, `activeRequestId`) vivono in
 *   `StateFlow`, cosi' nessuna ricomposizione o morte del processo puo' lasciare `FluidAskAriaState`
 *   bloccato.
 * - Supporta sia domande di testo/pagina (`ask`) sia allegati file `ScopeFile` (`start` / `observe` /
 *   `cancel` + `AiAssistFileChats` + `openChatIntent`).
 */
@HiltViewModel
class AriaViewModel internal constructor(
  private val gateway: AriaBridgeGateway,
  private val actionExecutor: AssistantActionExecutor,
  private val authRepository: AuthRepository,
  private val fileChats: AiAssistFileChats,
  private val ioDispatcher: CoroutineDispatcher,
) : ViewModel() {

  @Inject
  constructor(
    gateway: AriaBridgeGateway,
    actionExecutor: AssistantActionExecutor,
    authRepository: AuthRepository,
    fileChats: AiAssistFileChats,
  ) : this(gateway, actionExecutor, authRepository, fileChats, Dispatchers.IO)

  private val _status = MutableStateFlow<AiAssistStatus?>(null)
  val status: StateFlow<AiAssistStatus?> = _status.asStateFlow()

  private val _turn = MutableStateFlow<FluidAskAriaTurn?>(null)
  val turn: StateFlow<FluidAskAriaTurn?> = _turn.asStateFlow()

  private val _includePage = MutableStateFlow(true)
  val includePage: StateFlow<Boolean> = _includePage.asStateFlow()

  private val _attachedFile = MutableStateFlow<AriaAttachedFile?>(null)
  val attachedFile: StateFlow<AriaAttachedFile?> = _attachedFile.asStateFlow()

  private val _isPreparingAttachment = MutableStateFlow(false)
  val isPreparingAttachment: StateFlow<Boolean> = _isPreparingAttachment.asStateFlow()

  private val _attachmentNotice = MutableStateFlow<AriaAttachmentNotice?>(null)
  val attachmentNotice: StateFlow<AriaAttachmentNotice?> = _attachmentNotice.asStateFlow()

  private val _canContinueInPampai = MutableStateFlow(false)
  val canContinueInPampai: StateFlow<Boolean> = _canContinueInPampai.asStateFlow()

  private val _activeChatId = MutableStateFlow<String?>(null)
  val activeChatId: StateFlow<String?> = _activeChatId.asStateFlow()

  private val _needsUpdateActionForError = MutableStateFlow(false)
  val needsUpdateActionForError: StateFlow<Boolean> = _needsUpdateActionForError.asStateFlow()

  private val _pendingConsentLaunch = MutableStateFlow<PendingConsentLaunch?>(null)
  val pendingConsentLaunch: StateFlow<PendingConsentLaunch?> = _pendingConsentLaunch.asStateFlow()

  private val _pendingRelease = MutableStateFlow<PendingAriaRelease?>(null)
  val pendingRelease: StateFlow<PendingAriaRelease?> = _pendingRelease.asStateFlow()

  private val _activeRequestId = MutableStateFlow<String?>(null)
  val activeRequestId: StateFlow<String?> = _activeRequestId.asStateFlow()

  private val _sessionResetCounter = MutableStateFlow(0L)
  val sessionResetCounter: StateFlow<Long> = _sessionResetCounter.asStateFlow()

  private val _effects = Channel<AriaUiEffect>(Channel.BUFFERED)
  val effects: Flow<AriaUiEffect> = _effects.receiveAsFlow()

  /** Richieste di navigazione originate dal tool federato `cv_apri` eseguito da PampAI. */
  val navigation: StateFlow<NavigationRequest?> = actionExecutor.navigation

  private var askGeneration: Long = 0L
  private var askJob: Job? = null
  private var attachmentGeneration: Long = 0L
  private var attachmentJob: Job? = null
  private var activeTicket: AiAssistTicket? = null
  private var lastQuestion: PendingAriaQuestion? = null
  private var pendingConsent: PendingAriaQuestion? = null
  private var lastChatId: String? = null
  private val chatsNeedingFileResend = mutableSetOf<String>()
  private val chatsNeedingTextResend = mutableSetOf<String>()
  private var observedSession: SessionStamp = currentSessionStamp()
  // Scope leggero indipendente da `viewModelScope`: garantisce che l'eventuale `gateway.cancel(ticket)`
  // su una generazione in volo (o su uno `Started` tardivo) parta anche dopo `onCleared()`.
  private val cleanupScope = CoroutineScope(SupervisorJob() + ioDispatcher)

  init {
    refreshStatus()
    viewModelScope.launch {
      authRepository.session.collect { session ->
        val next = SessionStamp(session?.studentId, authRepository.authenticationEpoch())
        if (next != observedSession) {
          observedSession = next
          resetForSessionChange()
        }
      }
    }
  }

  private fun currentSessionStamp(): SessionStamp =
    SessionStamp(authRepository.session.value?.studentId, authRepository.authenticationEpoch())

  private fun sessionMatches(expected: SessionStamp): Boolean = currentSessionStamp() == expected

  private fun canRetryPending(pending: PendingAriaQuestion): Boolean =
    lastQuestion != null &&
      sessionMatches(pending.session) &&
      !(pending.requireAttachment && _attachedFile.value == null)

  fun refreshStatus() {
    viewModelScope.launch {
      refreshStatusNow()
    }
  }

  fun setIncludePage(enabled: Boolean) {
    if (_status.value?.pageConsent == AiAssistConsentState.Denied) {
      _includePage.value = false
      return
    }
    _includePage.value = enabled
  }

  /**
   * Carica e valida un allegato su [ioDispatcher]. Se l'utente invia una domanda prima che il
   * caricamento termini, [ask] attende questa preparazione e non invia mai la pagina al posto del file.
   */
  fun prepareAttachment(loader: suspend () -> AriaAttachedFile?) {
    val gen = ++attachmentGeneration
    val session = currentSessionStamp()
    attachmentJob?.cancel()
    _attachedFile.value = null
    _attachmentNotice.value = null
    _isPreparingAttachment.value = true
    attachmentJob = viewModelScope.launch {
      try {
        val loaded = withContext(ioDispatcher) {
          try {
            loader()
          } catch (ce: CancellationException) {
            throw ce
          } catch (_: Throwable) {
            null
          }
        }
        if (gen != attachmentGeneration || !sessionMatches(session)) return@launch
        if (loaded != null) {
          attachFile(loaded)
        } else {
          _attachedFile.value = null
          _attachmentNotice.value = AriaAttachmentNotice(
            message = AiAssistError(AiAssistError.FileUnreadable).message(ITALIAN_TAG),
          )
        }
      } finally {
        if (gen == attachmentGeneration) {
          _isPreparingAttachment.value = false
        }
      }
    }
  }

  fun attachFile(file: AriaAttachedFile) {
    val cleanName = AiAssistFileNames.clean(file.name)
    val sanitized = file.copy(name = cleanName)
    val currentStatus = _status.value
    if (currentStatus != null) {
      val info = AiAssistFileInfo(
        name = sanitized.name,
        type = sanitized.mimeType,
        size = sanitized.sizeBytes,
        pageCount = sanitized.pageCount,
      )
      val effectiveCaps = currentStatus.files?.let { caps ->
        if (sanitized.forceTextOnly) {
          caps.copy(
            original = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileCapabilities.Original(
              types = emptyList(),
            ),
          )
        } else {
          caps
        }
      }
      val plan = effectiveCaps?.plan(info)
      val entry = AiAssistFileEntry.of(currentStatus, plan, ITALIAN_TAG)
      if (!entry.enabled) {
        _attachedFile.value = null
        _attachmentNotice.value = AriaAttachmentNotice(
          message = entry.note ?: "Questo file non può essere letto da Aria.",
          action = entry.action,
          actionLabel = entry.actionLabel,
        )
        return
      }
    }
    _attachmentNotice.value = null
    _attachedFile.value = sanitized
  }

  fun clearAttachedFile() {
    ++attachmentGeneration
    attachmentJob?.cancel()
    attachmentJob = null
    _isPreparingAttachment.value = false
    _attachedFile.value = null
    _attachmentNotice.value = null
    lastQuestion = null
    chatsNeedingFileResend.clear()
    chatsNeedingTextResend.clear()
  }

  /**
   * Scollega il file corrente (es. PDF protetto che si richiude dopo una ricreazione Activity)
   * impedendo nuovi invii senza cancellare la risposta gia' ricevuta/in streaming ne' il consenso
   * pendente dell'utente.
   */
  fun detachFilePreservingSession(notice: AriaAttachmentNotice) {
    ++attachmentGeneration
    attachmentJob?.cancel()
    attachmentJob = null
    _isPreparingAttachment.value = false
    _attachedFile.value = null
    _attachmentNotice.value = notice
    // Azzera `lastQuestion` e spegne `retryable` sul turno visibile: cosi' «Riprova» dopo una
    // rotazione non puo' mai riusare l'allegato del documento PDF chiuso prima della rotazione.
    lastQuestion = null
    _turn.value?.let { current ->
      if (current.retryable) {
        _turn.value = current.copy(retryable = false)
      }
    }
  }

  /**
   * Segna il file fisso corrente (es. PDF protetto da password o documento non leggibile nel visore)
   * come non disponibile per Aria, annullando subito eventuali richieste/consensi/ticket in corso e
   * azzerando `lastQuestion` per non trattenere callback del visore ne' far partire invii indebiti.
   */
  fun rejectAttachedFile(notice: AriaAttachmentNotice) {
    ++askGeneration
    ++attachmentGeneration
    attachmentJob?.cancel()
    attachmentJob = null
    cancelActiveWork()
    val waitingId = pendingConsent?.request?.id ?: _activeRequestId.value
    pendingConsent = null
    _pendingConsentLaunch.value = null
    _activeRequestId.value = null
    _needsUpdateActionForError.value = false
    lastQuestion = null
    _isPreparingAttachment.value = false
    _attachedFile.value = null
    _attachmentNotice.value = notice
    chatsNeedingFileResend.clear()
    chatsNeedingTextResend.clear()
    if (waitingId != null) {
      _pendingRelease.value = PendingAriaRelease(waitingId, restoreDraft = false)
    }
    _turn.value = null
  }

  fun clearAttachmentNotice() {
    _attachmentNotice.value = null
  }

  fun consumeNavigation() {
    actionExecutor.consumeNavigation()
  }

  fun consumeConsentLaunch(requestId: String) {
    if (_pendingConsentLaunch.value?.requestId == requestId) {
      _pendingConsentLaunch.value = null
    }
  }

  fun consumeReleaseRequest(requestId: String) {
    if (_pendingRelease.value?.requestId == requestId) {
      _pendingRelease.value = null
    }
  }

  fun ask(
    request: FluidAskAriaRequest,
    pageContext: AriaPageContext?,
    requireAttachment: Boolean = false,
  ) {
    val generation = ++askGeneration
    val shouldSendPage = !requireAttachment &&
      _includePage.value &&
      pageContext != null &&
      _status.value?.pageConsent != AiAssistConsentState.Denied
    val question = PendingAriaQuestion(
      generation = generation,
      request = request,
      pageContext = pageContext,
      sendPage = shouldSendPage,
      attachedFile = _attachedFile.value,
      session = currentSessionStamp(),
      requireAttachment = requireAttachment,
    )
    executeAsk(question)
  }

  /**
   * Riprova l'ultima domanda riusando lo **stesso snapshot** (stessa pagina, stesso allegato e
   * stessa scelta pagina, rispettando eventuali revoche sopravvenute). Ignora doppi tap mentre
   * un tentativo o un consenso sono gia' in corso.
   */
  fun retry() {
    if (askJob?.isActive == true || pendingConsent != null) return
    val currentTurn = _turn.value
    if (currentTurn != null && (currentTurn.state != FluidAriaState.Error || !currentTurn.retryable)) return
    val previous = lastQuestion ?: return
    if (!sessionMatches(previous.session)) return
    if (previous.requireAttachment && _attachedFile.value == null) return
    val refreshedAttachment = previous.attachedFile?.let { orig ->
      _attachedFile.value?.takeIf { it.identity == orig.identity } ?: orig
    }
    val generation = ++askGeneration
    val retryRequest = FluidAskAriaRequest(id = UUID.randomUUID().toString(), text = previous.request.text)
    val shouldSendPage = previous.sendPage &&
      previous.pageContext != null &&
      _status.value?.pageConsent != AiAssistConsentState.Denied
    executeAsk(
      previous.copy(
        generation = generation,
        request = retryRequest,
        sendPage = shouldSendPage,
        attachedFile = refreshedAttachment,
      ),
    )
  }

  private fun cancelActiveWork() {
    val runningTicket = activeTicket
    activeTicket = null
    askJob?.cancel()
    askJob = null
    if (runningTicket != null) {
      val gw = gateway
      cleanupScope.launch {
        runCatching { gw.cancel(runningTicket) }
      }
    }
  }

  override fun onCleared() {
    val runningTicket = activeTicket
    activeTicket = null
    if (runningTicket != null) {
      val gw = gateway
      cleanupScope.launch {
        runCatching { gw.cancel(runningTicket) }
      }
    }
    super.onCleared()
  }

  fun stop() {
    ++askGeneration
    cancelActiveWork()
    val waitingId = pendingConsent?.request?.id ?: _activeRequestId.value
    pendingConsent = null
    _pendingConsentLaunch.value = null
    _activeRequestId.value = null
    _needsUpdateActionForError.value = false
    if (waitingId != null) {
      _pendingRelease.value = PendingAriaRelease(waitingId, restoreDraft = false)
    }
    _turn.value = null
  }

  fun closeOrNewChat(preserveAttachmentNotice: Boolean = false) {
    ++askGeneration
    cancelActiveWork()
    val waitingId = pendingConsent?.request?.id ?: _activeRequestId.value
    pendingConsent = null
    _pendingConsentLaunch.value = null
    _activeRequestId.value = null
    _needsUpdateActionForError.value = false
    lastQuestion = null
    lastChatId = null
    _activeChatId.value = null
    if (!preserveAttachmentNotice) {
      _attachmentNotice.value = null
    }
    chatsNeedingFileResend.clear()
    chatsNeedingTextResend.clear()
    if (waitingId != null) {
      _pendingRelease.value = PendingAriaRelease(waitingId, restoreDraft = false)
    }
    _turn.value = null
  }

  private fun resetForSessionChange() {
    ++askGeneration
    ++attachmentGeneration
    attachmentJob?.cancel()
    attachmentJob = null
    _isPreparingAttachment.value = false
    cancelActiveWork()
    pendingConsent = null
    lastQuestion = null
    lastChatId = null
    _activeChatId.value = null
    _attachmentNotice.value = null
    chatsNeedingFileResend.clear()
    chatsNeedingTextResend.clear()
    _attachedFile.value = null
    _attachmentNotice.value = null
    _pendingConsentLaunch.value = null
    _pendingRelease.value = null
    _activeRequestId.value = null
    _needsUpdateActionForError.value = false
    _includePage.value = _status.value?.pageConsent != AiAssistConsentState.Denied
    _turn.value = null
    _sessionResetCounter.value = _sessionResetCounter.value + 1L
  }

  fun onConsentResult(requestId: String, answer: AiAssistConsentAnswer?) {
    val waiting = pendingConsent ?: return
    if (waiting.request.id != requestId || waiting.generation != askGeneration) return
    pendingConsent = null
    _pendingConsentLaunch.value = null

    val expectedGeneration = waiting.generation
    viewModelScope.launch {
      val refreshed = refreshStatusNow()
      if (askGeneration != expectedGeneration || !sessionMatches(waiting.session)) {
        return@launch
      }
      when {
        answer == null || answer.app != AiAssistConsentState.Allowed -> {
          _activeRequestId.value = null
          _turn.value = null
          _pendingRelease.value = PendingAriaRelease(waiting.request.id, restoreDraft = true)
        }
        waiting.attachedFile != null && answer.file == AiAssistConsentState.Denied -> {
          _activeRequestId.value = null
          _turn.value = FluidAskAriaTurn(
            id = waiting.request.id,
            question = waiting.request.text,
            state = FluidAriaState.Error,
            error = AiAssistTexts.fileDenied(ITALIAN_TAG),
            retryable = false,
          )
        }
        waiting.attachedFile != null && waiting.attachedFile.forceTextOnly && _attachedFile.value == null -> {
          // PDF protetto richiudosi per ricreazione Activity durante il foglio di consenso:
          // non tentare di leggere il documento chiuso prima della rotazione e NON emettere un
          // turno con lo stesso `waiting.request.id` (altrimenti `FluidAskAriaState.sync` consumerebbe
          // `pending` prima del ripristino bozza): lascia `_turn = null`, conserva `_attachmentNotice`
          // e rilascia `pending` con `restoreDraft = true` cosi' l'utente ritrova la propria domanda.
          _activeRequestId.value = null
          _turn.value = null
          _pendingRelease.value = PendingAriaRelease(waiting.request.id, restoreDraft = true)
        }
        else -> {
          val refreshedFile = waiting.attachedFile?.let { orig ->
            _attachedFile.value?.takeIf { it.identity == orig.identity } ?: orig
          }
          val resumed = waiting.copy(attachedFile = refreshedFile)
          if (answer.page == AiAssistConsentState.Denied || refreshed.pageConsent == AiAssistConsentState.Denied) {
            _includePage.value = false
            executeAsk(resumed.copy(sendPage = false))
          } else {
            executeAsk(resumed)
          }
        }
      }
    }
  }

  fun triggerUnavailableAction(action: String?) {
    when (action) {
      AiAssistEntry.ActionInstall, AiAssistEntry.ActionUpdate -> {
        val intent = gateway.installIntent()
        if (intent != null) {
          _effects.trySend(AriaUiEffect.OpenExternalIntent(intent))
        } else {
          _effects.trySend(AriaUiEffect.ShowInstallHint(AiAssistTexts.installHint(ITALIAN_TAG)))
        }
      }
      AiAssistEntry.ActionOpen -> {
        val intent = gateway.openIntent()
        if (intent != null) {
          _effects.trySend(AriaUiEffect.OpenExternalIntent(intent))
        } else {
          _effects.trySend(AriaUiEffect.ShowInstallHint(AiAssistTexts.installHint(ITALIAN_TAG)))
        }
      }
    }
  }

  fun continueInPampai() {
    val cleanId = lastChatId?.trim()?.takeIf(String::isNotEmpty)
    if (cleanId != null) {
      val chatIntent = gateway.openChatIntent(cleanId)
      if (chatIntent != null) {
        _effects.trySend(AriaUiEffect.OpenChatForResult(chatIntent))
        return
      }
    }
    openPampaiApp()
  }

  /** Apre PampAI (es. da deep link storici `/assistant?conversationId=...` con ID Room locale). */
  fun openPampaiApp() {
    val openIntent = gateway.openIntent()
    if (openIntent != null) {
      _effects.trySend(AriaUiEffect.OpenExternalIntent(openIntent))
    } else {
      _effects.trySend(AriaUiEffect.ShowInstallHint(AiAssistTexts.installHint(ITALIAN_TAG)))
    }
  }

  fun unavailableFor(currentStatus: AiAssistStatus?): FluidAskAriaUnavailable? {
    if (currentStatus == null) {
      // Prima del primo check() la Perla resta esplicitamente in stato di verifica.
      return FluidAskAriaUnavailable(note = "Controllo collegamento con PampAI…")
    }
    val entry = AiAssistEntry.of(currentStatus, ITALIAN_TAG)
    if (entry.enabled) return null
    val note = entry.note ?: return null
    val action = entry.action
    return FluidAskAriaUnavailable(
      note = note,
      actionLabel = entry.actionLabel,
      onAction = action?.let { { triggerUnavailableAction(it) } },
    )
  }

  private fun executeAsk(pending: PendingAriaQuestion) {
    cancelActiveWork()
    pendingConsent = null
    _pendingConsentLaunch.value = null
    _pendingRelease.value = null
    _needsUpdateActionForError.value = false
    lastQuestion = pending
    _activeRequestId.value = pending.request.id

    val waitingAttachmentJob = if (pending.attachedFile == null) {
      attachmentJob?.takeIf { it.isActive }
    } else {
      null
    }

    askJob = viewModelScope.launch {
      try {
        var effectivePending = pending
        if (waitingAttachmentJob != null) {
          waitingAttachmentJob.join()
          if (pending.generation != askGeneration || !sessionMatches(pending.session)) return@launch
          val prepared = _attachedFile.value
          if (prepared == null) {
            val notice = _attachmentNotice.value
            _activeRequestId.value = null
            _needsUpdateActionForError.value = notice?.action == AiAssistEntry.ActionUpdate
            _turn.value = FluidAskAriaTurn(
              id = pending.request.id,
              question = pending.request.text,
              state = FluidAriaState.Error,
              error = notice?.message ?: AiAssistError(AiAssistError.FileUnreadable).message(ITALIAN_TAG),
              retryable = false,
            )
            return@launch
          }
          effectivePending = pending.copy(attachedFile = prepared)
          lastQuestion = effectivePending
        } else if (effectivePending.attachedFile == null) {
          // Se una selezione allegato precedente e' fallita e l'utente non ha ancora ignorato l'avviso,
          // oppure siamo in modalita' allegato fisso (visore file), NON inviare mai la pagina del registro.
          val failedNotice = _attachmentNotice.value
          if (failedNotice != null || effectivePending.requireAttachment) {
            _activeRequestId.value = null
            _needsUpdateActionForError.value = failedNotice?.action == AiAssistEntry.ActionUpdate
            _turn.value = FluidAskAriaTurn(
              id = pending.request.id,
              question = pending.request.text,
              state = FluidAriaState.Error,
              error = failedNotice?.message ?: AiAssistError(AiAssistError.FileUnreadable).message(ITALIAN_TAG),
              retryable = false,
            )
            return@launch
          }
        }

        val attached = effectivePending.attachedFile
        // Protocollo 4 (`ScopeFile`): l'host R35 rifiuta con `Failed` qualsiasi richiesta con `page`
        // insieme a file/chat (`AiAssistHost.chatRefusal`), anche alla ripresa di una chat esistente.
        val sentPage = if (attached == null && effectivePending.sendPage) effectivePending.pageContext?.page else null

        if (attached != null) {
          executeFileAsk(effectivePending, attached)
        } else {
          executeTextAsk(effectivePending, sentPage)
        }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Throwable) {
        if (pending.generation == askGeneration && sessionMatches(pending.session)) {
          _activeRequestId.value = null
          _turn.value = FluidAskAriaTurn(
            id = pending.request.id,
            question = pending.request.text,
            state = FluidAriaState.Error,
            error = AiAssistError(AiAssistError.Failed).message(ITALIAN_TAG),
            retryable = canRetryPending(pending),
          )
        }
      }
    }
  }

  private suspend fun executeTextAsk(
    pending: PendingAriaQuestion,
    sentPage: AiAssistPage?,
  ) {
    lastChatId = null
    _activeChatId.value = null
    val untrusted = sentPage != null && pending.pageContext?.untrusted == true
    val bridgeRequest = AiAssistRequest(
      task = AiAssistTask.answer(pending.request.text),
      page = sentPage,
      tools = AiAssistRequest.ToolsCaller,
      language = ITALIAN_TAG,
      untrusted = untrusted,
    )
    collectProgress(
      pending = pending,
      sentPage = sentPage,
      flow = gateway.ask(bridgeRequest),
      attachedFile = null,
      attachedRevision = null,
      sentFile = false,
      startedChatId = null,
      alreadyAccepted = false,
    )
  }

  private suspend fun executeFileAsk(
    pending: PendingAriaQuestion,
    attached: AriaAttachedFile,
  ) {
    val currentStatus = _status.value ?: refreshStatusNow()
    if (pending.generation != askGeneration || !sessionMatches(pending.session)) return

    val statusFiles = currentStatus.files
    if (statusFiles == null) {
      val fileEntry = AiAssistFileEntry.of(currentStatus, plan = null, language = ITALIAN_TAG)
      _activeRequestId.value = null
      _needsUpdateActionForError.value = fileEntry.action == AiAssistEntry.ActionUpdate
      _turn.value = FluidAskAriaTurn(
        id = pending.request.id,
        question = pending.request.text,
        state = FluidAriaState.Error,
        error = fileEntry.note ?: AiAssistError(AiAssistError.FileUnsupported).message(ITALIAN_TAG),
        retryable = false,
      )
      return
    }

    val acquiredSnapshot = AtomicReference<AriaFileSnapshot?>(null)
    try {
      val snapshot: AriaFileSnapshot? = if (!attached.forceTextOnly && attached.prepareSnapshot != null) {
        val created = withContext(ioDispatcher) {
          try {
            attached.prepareSnapshot.invoke()?.also { acquiredSnapshot.set(it) }
          } catch (ce: CancellationException) {
            throw ce
          } catch (_: Throwable) {
            null
          }
        }
        if (pending.generation != askGeneration || !sessionMatches(pending.session)) return
        if (created == null) {
          handlePreAcceptanceError(pending, sentPage = null, error = AiAssistError(AiAssistError.FileUnreadable))
          return
        }
        created
      } else {
        null
      }
      val effectiveSizeBytes = snapshot?.sizeBytes ?: attached.sizeBytes
      var effectiveRevision = snapshot?.revision?.takeIf(String::isNotBlank) ?: attached.revision
      val resolvedPhotoMime = snapshot?.sniffedPhotoMime?.takeIf {
        AiAssistFileTypes.isPhoto(attached.mimeType) || attached.mimeType.startsWith("image/", ignoreCase = true)
      }
      var effectiveAttached = if (snapshot != null) {
        attached.copy(
          mimeType = resolvedPhotoMime ?: attached.mimeType,
          sizeBytes = effectiveSizeBytes,
          revision = effectiveRevision,
          openSource = snapshot.openSource,
        )
      } else {
        attached
      }

      val textOnlyCaps = statusFiles.copy(
        original = dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileCapabilities.Original(
          types = emptyList(),
        ),
      )
      val effectiveCaps = if (effectiveAttached.forceTextOnly) textOnlyCaps else statusFiles
      val info = AiAssistFileInfo(
        name = effectiveAttached.name,
        type = effectiveAttached.mimeType,
        size = effectiveSizeBytes,
        pageCount = effectiveAttached.pageCount,
      )
      val plan = effectiveCaps.plan(info)
      val textPlan = if (effectiveAttached.forceTextOnly) plan else textOnlyCaps.plan(info)
      val fileEntry = AiAssistFileEntry.of(currentStatus, plan, ITALIAN_TAG)
      if (!fileEntry.enabled) {
        val needsUpdate = fileEntry.action == AiAssistEntry.ActionUpdate
        _activeRequestId.value = null
        _needsUpdateActionForError.value = needsUpdate
        _turn.value = FluidAskAriaTurn(
          id = pending.request.id,
          question = pending.request.text,
          state = FluidAriaState.Error,
          error = fileEntry.note ?: AiAssistError(AiAssistError.FileUnsupported).message(ITALIAN_TAG),
          retryable = false,
        )
        return
      }

      val maxTextBytes = statusFiles.text.maxBytes.coerceAtLeast(1L)
      if (snapshot?.exceedsStageLimit == true) {
        val maxLimit = if (plan.form == AiAssistFileForm.Text) {
          snapshot.stageLimitBytes ?: maxTextBytes
        } else {
          statusFiles.original.maxBytes
        }
        handlePreAcceptanceError(
          pending = pending,
          sentPage = null,
          error = AiAssistError(AiAssistError.FileTooLarge, maxBytes = maxLimit),
        )
        return
      }

      // Per PDF protetti da password sbloccati nel visore (`forceTextOnly`), estrae il testo una
      // sola volta dal documento aperto e calcola `effectiveRevision` dagli stessi identici byte UTF-8
      // (zero copia del PDF cifrato su disco e zero TOCTOU tra testo e revisione della chat).
      if (effectiveAttached.forceTextOnly) {
        when (val extracted = resolveTextFileSource(effectiveAttached, plan, maxTextBytes, stagedFile = null)) {
          is TextSourceResolution.Refused -> {
            if (pending.generation != askGeneration || !sessionMatches(pending.session)) return
            handlePreAcceptanceError(pending, sentPage = null, error = extracted.error)
            return
          }
          is TextSourceResolution.Ready -> {
            val extractedBytes = try {
              withContext(ioDispatcher) {
                extracted.source.open().use { it.readBytes() }
              }
            } finally {
              runCatching { extracted.source.close() }
            }
            if (pending.generation != askGeneration || !sessionMatches(pending.session)) return
            val hex = MessageDigest.getInstance("SHA-256")
              .digest(extractedBytes)
              .joinToString("") { "%02x".format(it) }
            val rangeTag = plan.pages?.let { "${it.from}-${it.to}" } ?: "all"
            effectiveRevision = "unlocked-text:$hex:${extractedBytes.size}:$rangeTag:${effectiveAttached.name}"
            effectiveAttached = effectiveAttached.copy(
              revision = effectiveRevision,
              openTextSource = { AiAssistFileSource.bytes(extractedBytes) },
              extractText = null,
            )
          }
        }
      }

      val stagedFile = snapshot?.stagedFile
      val scopedIdentity = scopedFileIdentity(pending.session, effectiveAttached)
      var existingChatId = scopedIdentity?.let { fileChats.chatFor(it, effectiveRevision) }
      val resendOnExisting = existingChatId != null && existingChatId in chatsNeedingFileResend
      val textResendOnExisting = existingChatId != null && existingChatId in chatsNeedingTextResend
      var forceTextForm = effectiveAttached.forceTextOnly || textResendOnExisting

      var sentFile = existingChatId == null || resendOnExisting || textResendOnExisting
      var started = startWithFileCancellable(
        pending = pending,
        attached = effectiveAttached,
        plan = if (forceTextForm) textPlan else plan,
        maxTextBytes = maxTextBytes,
        stagedFile = stagedFile,
        existingChatId = existingChatId,
        includeFile = sentFile,
        formOverride = if (forceTextForm) AiAssistFileForm.Text else null,
      )

      // 1. Copia scaduta su chat ripresa senza file -> prima prova il rimando nella stessa chat (R35 § 8.4).
      if (started is AiAssistStart.Refused &&
        started.error.code == AiAssistError.FileExpired &&
        existingChatId != null &&
        !sentFile
      ) {
        val expiredId = existingChatId
        chatsNeedingFileResend.add(expiredId)
        if (pending.generation != askGeneration || !sessionMatches(pending.session)) return
        sentFile = true
        started = startWithFileCancellable(
          pending = pending,
          attached = effectiveAttached,
          plan = if (forceTextForm) textPlan else plan,
          maxTextBytes = maxTextBytes,
          stagedFile = stagedFile,
          existingChatId = expiredId,
          includeFile = true,
          formOverride = if (forceTextForm) AiAssistFileForm.Text else null,
        )
      }

      // 2. Modello passato a solo-testo su chat esistente -> rimando in forma `Text` nella stessa chat (R35 § 8.4),
      //    ricalcolando l'intervallo pagine con `textPlan` cosi' rispetta il tetto della forma testo (`FilePages`).
      if (started is AiAssistStart.Refused &&
        started.error.code == AiAssistError.FileNeedsText &&
        existingChatId != null &&
        !forceTextForm
      ) {
        val needsTextId = existingChatId
        chatsNeedingTextResend.add(needsTextId)
        if (pending.generation != askGeneration || !sessionMatches(pending.session)) return
        sentFile = true
        forceTextForm = true
        started = startWithFileCancellable(
          pending = pending,
          attached = effectiveAttached,
          plan = textPlan,
          maxTextBytes = maxTextBytes,
          stagedFile = stagedFile,
          existingChatId = needsTextId,
          includeFile = true,
          formOverride = AiAssistFileForm.Text,
        )
      }

      // 3. Fallback a `AiAssistChat.New` con il file quando la chat salvata non esiste piu' (`ChatNotFound`)
      //    oppure quando un rimando sulla chat esistente (sia immediato sia da «Riprova» dopo `FileExpired`
      //    o `FileNeedsText` in `observe()`) viene rifiutato con `FileExpired` o `Failed`.
      if (started is AiAssistStart.Refused &&
        existingChatId != null &&
        (
          started.error.code == AiAssistError.ChatNotFound ||
            (sentFile && started.error.code in setOf(AiAssistError.FileExpired, AiAssistError.Failed))
          )
      ) {
        val deadId = existingChatId
        chatsNeedingFileResend.remove(deadId)
        chatsNeedingTextResend.remove(deadId)
        fileChats.forgetChat(deadId)
        existingChatId = null
        if (pending.generation != askGeneration || !sessionMatches(pending.session)) return
        sentFile = true
        started = startWithFileCancellable(
          pending = pending,
          attached = effectiveAttached,
          plan = if (forceTextForm) textPlan else plan,
          maxTextBytes = maxTextBytes,
          stagedFile = stagedFile,
          existingChatId = null,
          includeFile = true,
          formOverride = if (forceTextForm) AiAssistFileForm.Text else null,
        )
      }

      when (val result = started) {
        is AiAssistStart.Refused -> handlePreAcceptanceError(pending, sentPage = null, error = result.error)
        is AiAssistStart.Started -> {
          activeTicket = result.ticket
          val chatId = result.ticket.chatId
          if (chatId != null) {
            chatsNeedingFileResend.remove(chatId)
            chatsNeedingTextResend.remove(chatId)
            if (scopedIdentity != null) {
              fileChats.remember(scopedIdentity, effectiveRevision, chatId)
            }
            lastChatId = chatId
            _activeChatId.value = chatId
          }
          try {
            collectProgress(
              pending = pending,
              sentPage = null,
              flow = gateway.observe(result.ticket),
              attachedFile = effectiveAttached,
              attachedRevision = effectiveRevision,
              sentFile = sentFile,
              startedChatId = chatId,
              alreadyAccepted = true,
            )
          } catch (ce: CancellationException) {
            // `ViewModelStore.clear()` chiude `viewModelScope` prima di chiamare `onCleared()`:
            // su `Main.immediate` il blocco `catch`/`finally` corre subito. Se il ticket e' ancora
            // attivo (non gia' preso da `cancelActiveWork()`/`onCleared()`), annullalo su `cleanupScope`.
            if (activeTicket?.sendId == result.ticket.sendId) {
              activeTicket = null
              val gw = gateway
              val ticket = result.ticket
              cleanupScope.launch { runCatching { gw.cancel(ticket) } }
            }
            throw ce
          } finally {
            if (activeTicket?.sendId == result.ticket.sendId) {
              activeTicket = null
            }
          }
        }
      }
    } finally {
      acquiredSnapshot.getAndSet(null)?.let { snap -> runCatching { snap.release() } }
    }
  }

  private sealed interface TextSourceResolution {
    data class Ready(val source: AiAssistFileSource) : TextSourceResolution
    data class Refused(val error: AiAssistError) : TextSourceResolution
  }

  private suspend fun startWithFileCancellable(
    pending: PendingAriaQuestion,
    attached: AriaAttachedFile,
    plan: dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFilePlan?,
    maxTextBytes: Long,
    stagedFile: File? = null,
    existingChatId: String?,
    includeFile: Boolean,
    formOverride: String? = null,
  ): AiAssistStart {
    val chat = if (existingChatId != null) AiAssistChat.Existing(existingChatId) else AiAssistChat.New
    val form = formOverride ?: plan?.form ?: AiAssistFileForm.Original
    val acquiredSource = AtomicReference<AiAssistFileSource?>(null)
    val aiFile = try {
      if (includeFile) {
        val source = when (form) {
          AiAssistFileForm.Text -> when (val resolved = resolveTextFileSource(attached, plan, maxTextBytes, stagedFile)) {
            is TextSourceResolution.Ready -> resolved.source.also { acquiredSource.set(it) }
            is TextSourceResolution.Refused -> {
              if (pending.generation != askGeneration || !sessionMatches(pending.session)) {
                throw CancellationException("Sessione o generazione cambiata durante apertura allegato")
              }
              return AiAssistStart.Refused(resolved.error)
            }
          }
          else -> withContext(ioDispatcher) {
            attached.openSource()?.also { acquiredSource.set(it) }
          } ?: run {
            if (pending.generation != askGeneration || !sessionMatches(pending.session)) {
              throw CancellationException("Sessione o generazione cambiata durante apertura allegato")
            }
            return AiAssistStart.Refused(AiAssistError(AiAssistError.FileUnreadable))
          }
        }
        AiAssistFile(
          name = attached.name,
          type = attached.mimeType,
          form = form,
          source = source,
          pages = plan?.pages,
        )
      } else {
        null
      }
    } catch (t: Throwable) {
      acquiredSource.getAndSet(null)?.let { runCatching { it.close() } }
      throw t
    }
    if (pending.generation != askGeneration || !sessionMatches(pending.session)) {
      acquiredSource.getAndSet(null)?.let { runCatching { it.close() } }
      throw CancellationException("Domanda annullata prima dell'avvio su PampAI")
    }
    val request = AiAssistRequest(
      task = AiAssistTask.answer(pending.request.text),
      // Protocollo 4 (`ScopeFile`): mai inviare `page` con file/chat (`AiAssistHost.chatRefusal`).
      page = null,
      tools = AiAssistRequest.ToolsNone,
      language = ITALIAN_TAG,
      chat = chat,
      file = aiFile,
      // F8.123: qualsiasi file allegato da fuori porta contenuto non fidato -> sempre untrusted = true.
      untrusted = true,
    )
    // Esegue `gateway.start` su `cleanupScope` (indipendente da `askJob` e da `viewModelScope`):
    // - se la domanda viene annullata prima che il corpo di `async` entri in `gateway.start`, la sorgente
    //   viene chiusa subito senza chiamare PampAI;
    // - se `gateway.start` e' gia' in volo e l'utente ferma, cambia studente o il ViewModel viene
    //   distrutto (`onCleared`), l'eventuale `Started(ticket)` tardivo viene comunque annullato su PampAI.
    val gw = gateway
    val startBodyEntered = AtomicBoolean(false)
    val startDeferred = cleanupScope.async {
      if (!startBodyEntered.compareAndSet(false, true)) {
        throw CancellationException("Domanda annullata prima dell'avvio su PampAI")
      }
      val handed = acquiredSource.getAndSet(null)
      try {
        gw.start(request)
      } catch (t: Throwable) {
        runCatching { handed?.close() }
        throw t
      }
    }
    startDeferred.invokeOnCompletion {
      acquiredSource.getAndSet(null)?.let { runCatching { it.close() } }
    }
    val result = try {
      startDeferred.await()
    } catch (ce: CancellationException) {
      if (startBodyEntered.compareAndSet(false, true)) {
        startDeferred.cancel(ce)
        acquiredSource.getAndSet(null)?.let { runCatching { it.close() } }
      } else {
        cleanupScope.launch {
          val late = runCatching { startDeferred.await() }.getOrNull()
          if (late is AiAssistStart.Started) {
            runCatching { gw.cancel(late.ticket) }
          }
        }
      }
      throw ce
    }
    if (pending.generation != askGeneration || !sessionMatches(pending.session)) {
      if (result is AiAssistStart.Started) {
        cleanupScope.launch { runCatching { gw.cancel(result.ticket) } }
      }
      throw CancellationException("Sessione o generazione cambiata dopo l'avvio su PampAI")
    }
    return result
  }

  private suspend fun resolveTextFileSource(
    attached: AriaAttachedFile,
    plan: dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFilePlan?,
    maxTextBytes: Long,
    stagedFile: File? = null,
  ): TextSourceResolution {
    val acquiredCustomText = AtomicReference<AiAssistFileSource?>(null)
    return try {
      withContext(ioDispatcher) {
        attached.extractText?.let { extractor ->
          val maxChars = (plan?.textChars
            ?: dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileCapabilities.DefaultTextChars)
            .coerceAtLeast(1)
          when (val extracted = extractor(attached.openSource, stagedFile, maxChars, maxTextBytes, plan?.pages)) {
            is AriaTextExtractionResult.Ready -> {
              acquiredCustomText.set(extracted.source)
              val declared = extracted.source.size
              if (declared != null && declared > maxTextBytes) {
                acquiredCustomText.getAndSet(null)?.let { runCatching { it.close() } }
                return@withContext TextSourceResolution.Refused(
                  AiAssistError(AiAssistError.FileTooLarge, maxBytes = maxTextBytes),
                )
              }
              return@withContext TextSourceResolution.Ready(extracted.source)
            }
            AriaTextExtractionResult.NoText ->
              return@withContext TextSourceResolution.Refused(AiAssistError(AiAssistError.FileNoText))
            AriaTextExtractionResult.Damaged ->
              return@withContext TextSourceResolution.Refused(AiAssistError(AiAssistError.FileUnreadable))
            AriaTextExtractionResult.Unsupported ->
              return@withContext TextSourceResolution.Refused(AiAssistError(AiAssistError.FileUnsupported))
            is AriaTextExtractionResult.TooLarge ->
              return@withContext TextSourceResolution.Refused(
                AiAssistError(AiAssistError.FileTooLarge, maxBytes = extracted.maxBytes),
              )
          }
        }
        attached.openTextSource?.invoke()?.let { source ->
          acquiredCustomText.set(source)
          val declared = source.size
          if (declared != null && declared > maxTextBytes) {
            acquiredCustomText.getAndSet(null)?.let { runCatching { it.close() } }
            return@withContext TextSourceResolution.Refused(
              AiAssistError(AiAssistError.FileTooLarge, maxBytes = maxTextBytes),
            )
          }
          return@withContext TextSourceResolution.Ready(source)
        }
        if (!AiAssistFileTypes.isTextFamily(attached.mimeType)) {
          // Mai inviare byte binari (PDF/DOCX/RTF) spacciati per forma `Text`: R35 richiede UTF-8 estratto.
          return@withContext TextSourceResolution.Refused(AiAssistError(AiAssistError.FileUnsupported))
        }
        val rawSource = attached.openSource()
          ?: return@withContext TextSourceResolution.Refused(AiAssistError(AiAssistError.FileUnreadable))
        try {
          val bytes = rawSource.open().use { input ->
            val out = java.io.ByteArrayOutputStream()
            // Legge prima un'intestazione fino a 8 byte anche su stream a piccoli chunk, cosi' BOM UTF-32/UTF-16
            // e prefisso `<?xml` determinano in modo esatto il tetto grezzo prima di leggere il resto.
            val header = ByteArray(8)
            var headerLen = 0
            while (headerLen < header.size) {
              currentCoroutineContext().ensureActive()
              val read = input.read(header, headerLen, header.size - headerLen)
              if (read < 0) break
              headerLen += read
            }
            if (headerLen == 0) return@use ByteArray(0)
            val rawCap = rawByteCapForTextSample(header, headerLen, attached.mimeType, maxTextBytes)
            var total = headerLen.toLong()
            if (total > rawCap) {
              return@withContext TextSourceResolution.Refused(
                AiAssistError(AiAssistError.FileTooLarge, maxBytes = maxTextBytes),
              )
            }
            out.write(header, 0, headerLen)
            val buf = ByteArray(16 * 1024)
            while (true) {
              currentCoroutineContext().ensureActive()
              val limit = minOf(buf.size.toLong(), (rawCap + 1L - total).coerceAtLeast(1L)).toInt()
              val read = input.read(buf, 0, limit)
              if (read < 0) break
              total += read
              if (total > rawCap) {
                return@withContext TextSourceResolution.Refused(
                  AiAssistError(AiAssistError.FileTooLarge, maxBytes = maxTextBytes),
                )
              }
              out.write(buf, 0, read)
            }
            out.toByteArray()
          }
          currentCoroutineContext().ensureActive()
          if (bytes.isEmpty()) {
            return@withContext TextSourceResolution.Refused(AiAssistError(AiAssistError.FileNoText))
          }
          val text = decodeTextFamilyBytesRaw(bytes, attached.mimeType)
            ?: return@withContext TextSourceResolution.Refused(AiAssistError(AiAssistError.FileUnsupported))
          val utf8 = text.toByteArray(Charsets.UTF_8)
          if (utf8.size.toLong() > maxTextBytes) {
            return@withContext TextSourceResolution.Refused(
              AiAssistError(AiAssistError.FileTooLarge, maxBytes = maxTextBytes),
            )
          }
          if (text.isBlank()) {
            return@withContext TextSourceResolution.Refused(AiAssistError(AiAssistError.FileNoText))
          }
          TextSourceResolution.Ready(AiAssistFileSource.bytes(utf8))
        } catch (ce: CancellationException) {
          throw ce
        } catch (_: Throwable) {
          TextSourceResolution.Refused(AiAssistError(AiAssistError.FileUnreadable))
        } finally {
          runCatching { rawSource.close() }
        }
      }
    } catch (t: Throwable) {
      acquiredCustomText.getAndSet(null)?.let { runCatching { it.close() } }
      throw t
    }
  }

  private fun scopedFileIdentity(session: SessionStamp, attached: AriaAttachedFile): String? =
    session.studentId?.takeIf(String::isNotBlank)?.let { "$it|${attached.identity}" }

  private suspend fun collectProgress(
    pending: PendingAriaQuestion,
    sentPage: AiAssistPage?,
    flow: Flow<AiAssistProgress>,
    attachedFile: AriaAttachedFile?,
    attachedRevision: String?,
    sentFile: Boolean,
    startedChatId: String?,
    alreadyAccepted: Boolean,
  ) {
    var accepted = alreadyAccepted
    flow.collect { progress ->
      if (pending.generation != askGeneration || !sessionMatches(pending.session)) return@collect

      progress.chatId?.let { id ->
        lastChatId = id
        _activeChatId.value = id
        if (attachedFile != null && attachedRevision != null) {
          scopedFileIdentity(pending.session, attachedFile)?.let { scopedId ->
            fileChats.remember(scopedId, attachedRevision, id)
          }
        }
      }

      val error = progress.error
      // R35 emette uno stato iniziale vuoto senza errore appena accetta la domanda (e start() restituisce
      // Started solo dopo l'accettazione): dopo quel momento nessuna revoca puo' mai riavviare l'invio.
      val preAcceptance = !accepted &&
        progress.receipts.isEmpty() &&
        progress.text.isEmpty() &&
        progress.steps.isEmpty()

      if (error != null) {
        if (error.code == AiAssistError.ConsentRequired && preAcceptance && progress.retryable) {
          val intent = gateway.consentIntent(
            page = AiAssistError.NeedsPage in error.needs,
            file = AiAssistError.NeedsFile in error.needs || attachedFile != null,
          )
          if (intent != null) {
            pendingConsent = pending
            _pendingConsentLaunch.value = PendingConsentLaunch(
              generation = pending.generation,
              requestId = pending.request.id,
              intent = intent,
            )
            return@collect
          }
        }
        if (preAcceptance && error.code in UnavailableErrorCodes) {
          handlePreAcceptanceError(pending, sentPage, error)
          return@collect
        }
      } else {
        accepted = true
      }

      if (progress.finished) {
        _activeRequestId.value = null
      }

      var recoverableFileRetry = false
      val targetChatId = progress.chatId ?: startedChatId
      if (error != null && attachedFile != null && targetChatId != null) {
        val noCommittedWrite = progress.receipts.none { it.outcome != AiAssistReceipt.OutcomeFailed }
        when (error.code) {
          AiAssistError.FileExpired -> {
            if (!sentFile) {
              chatsNeedingFileResend.add(targetChatId)
            } else {
              chatsNeedingFileResend.remove(targetChatId)
              chatsNeedingTextResend.remove(targetChatId)
              fileChats.forgetChat(targetChatId)
            }
            recoverableFileRetry = noCommittedWrite
          }
          AiAssistError.ChatNotFound -> {
            chatsNeedingFileResend.remove(targetChatId)
            chatsNeedingTextResend.remove(targetChatId)
            fileChats.forgetChat(targetChatId)
            recoverableFileRetry = noCommittedWrite
          }
          AiAssistError.FileNeedsText -> if (!sentFile) {
            chatsNeedingTextResend.add(targetChatId)
            recoverableFileRetry = noCommittedWrite
          }
        }
      }

      _needsUpdateActionForError.value = error?.code == AiAssistError.NeedsUpdate
      val mapped = mapProgressToTurn(
        request = pending.request,
        progress = progress,
        sentPage = sentPage,
        pageExplicitlyExcluded = attachedFile == null && !pending.sendPage && pending.pageContext != null,
      )
      // Qualsiasi `ConsentRequired` arrivato qui (revoca post-accettazione oppure rifiuto
      // pre-accettazione senza `consentIntent` lanciabile) NON e' mai ritentabile tramite «Riprova».
      // Anche un errore tardivo arrivato dopo `detachFilePreservingSession` (es. rotazione su PDF
      // protetto che ha azzerato `lastQuestion`) non deve mai esporre un «Riprova» senza effetto.
      val canRetry = canRetryPending(pending)
      val baseTurn = when {
        error?.code == AiAssistError.ConsentRequired -> mapped.copy(retryable = false)
        recoverableFileRetry -> mapped.copy(retryable = true)
        else -> mapped
      }
      _turn.value = if (!canRetry && baseTurn.retryable) baseTurn.copy(retryable = false) else baseTurn
    }
  }

  private suspend fun handlePreAcceptanceError(
    pending: PendingAriaQuestion,
    sentPage: AiAssistPage?,
    error: AiAssistError,
  ) {
    if (pending.generation != askGeneration || !sessionMatches(pending.session)) return
    if (error.code == AiAssistError.ConsentRequired) {
      val intent = gateway.consentIntent(
        page = AiAssistError.NeedsPage in error.needs,
        file = AiAssistError.NeedsFile in error.needs || pending.attachedFile != null,
      )
      if (intent != null) {
        pendingConsent = pending
        _pendingConsentLaunch.value = PendingConsentLaunch(
          generation = pending.generation,
          requestId = pending.request.id,
          intent = intent,
        )
        return
      }
    }

    if (error.code in UnavailableErrorCodes) {
      val refreshed = refreshStatusNow()
      if (pending.generation != askGeneration || !sessionMatches(pending.session)) return
      val refreshedEntry = AiAssistEntry.of(refreshed, ITALIAN_TAG)
      if (!refreshedEntry.enabled) {
        // PampAI e' davvero non disponibile nel suo stato generale: sblocca la bozza e mostra la Perla spenta.
        _activeRequestId.value = null
        _turn.value = null
        _pendingRelease.value = PendingAriaRelease(pending.request.id, restoreDraft = true)
        return
      }
    }

    // Errore specifico di capacita' (es. NeedsUpdate per `untrusted` o `file` con domande ordinarie abilitate):
    // NON sparire! Mostra l'errore esatto sul turno con eventuale azione «Aggiorna PampAI».
    _activeRequestId.value = null
    _needsUpdateActionForError.value = error.code == AiAssistError.NeedsUpdate
    val errorProgress = AiAssistProgress(error = error)
    _turn.value = mapProgressToTurn(
      request = pending.request,
      progress = errorProgress,
      sentPage = sentPage,
      pageExplicitlyExcluded = pending.attachedFile == null && !pending.sendPage && pending.pageContext != null,
    ).copy(
      retryable = canRetryPending(pending) &&
        errorProgress.retryable &&
        error.code !in UnavailableErrorCodes &&
        error.code != AiAssistError.ConsentRequired,
    )
  }

  private suspend fun refreshStatusNow(): AiAssistStatus {
    val checked = runCatching { gateway.check() }.getOrElse {
      AiAssistStatus(ready = false, error = AiAssistError(AiAssistError.NotInstalled))
    }
    _status.value = checked
    _canContinueInPampai.value = checked.hostPackage != null && gateway.openIntent() != null
    if (checked.pageConsent == AiAssistConsentState.Denied) {
      _includePage.value = false
    }
    return checked
  }

  companion object {
    internal const val ITALIAN_TAG = "it"
    private val MimeCharsetRegex = Regex("(?i);\\s*charset\\s*=\\s*\"?([^\";\\s]+)\"?")
    private val SingleByteOrUtf8CharsetNames = setOf(
      "utf-8", "utf8", "us-ascii", "ascii", "iso-8859-1", "latin1", "windows-1252", "cp1252",
    )
    private val UnavailableErrorCodes = setOf(
      AiAssistError.NotInstalled,
      AiAssistError.NeedsUpdate,
      AiAssistError.NotAuthorized,
      AiAssistError.NotReady,
    )

    private fun rawByteCapForTextSample(
      sample: ByteArray,
      sampleLength: Int,
      mimeType: String,
      maxTextBytes: Long,
    ): Long {
      val safeBase = maxTextBytes.coerceAtMost(Int.MAX_VALUE.toLong() / 8L)
      val hasUtf32Bom = sampleLength >= 4 && (
        (sample[0] == 0x00.toByte() && sample[1] == 0x00.toByte() &&
          sample[2] == 0xFE.toByte() && sample[3] == 0xFF.toByte()) ||
          (sample[0] == 0xFF.toByte() && sample[1] == 0xFE.toByte() &&
            sample[2] == 0x00.toByte() && sample[3] == 0x00.toByte())
        )
      if (hasUtf32Bom) return safeBase * 4L + 4L
      val hasUtf16BomOrPattern = (sampleLength >= 2 && (
        (sample[0] == 0xFE.toByte() && sample[1] == 0xFF.toByte()) ||
          (sample[0] == 0xFF.toByte() && sample[1] == 0xFE.toByte())
        )) || (sampleLength >= 4 && (
        (sample[0] == 0.toByte() && sample[1] != 0.toByte() && sample[2] == 0.toByte() && sample[3] != 0.toByte()) ||
          (sample[0] != 0.toByte() && sample[1] == 0.toByte() && sample[2] != 0.toByte() && sample[3] == 0.toByte())
        ))
      if (hasUtf16BomOrPattern) return safeBase * 2L + 2L
      val hasUtf8Bom = sampleLength >= 3 &&
        sample[0] == 0xEF.toByte() && sample[1] == 0xBB.toByte() && sample[2] == 0xBF.toByte()
      val mimeCharset = MimeCharsetRegex.find(mimeType)?.groupValues?.getOrNull(1)?.lowercase()
      if (mimeCharset != null) {
        return when {
          mimeCharset.startsWith("utf-32") || mimeCharset.startsWith("utf32") -> safeBase * 4L + 4L
          mimeCharset.startsWith("utf-16") || mimeCharset.startsWith("utf16") -> safeBase * 2L + 2L
          mimeCharset in SingleByteOrUtf8CharsetNames -> if (hasUtf8Bom) safeBase + 3L else safeBase
          else -> safeBase * 4L + 4L
        }
      }
      if (mimeType.contains("xml", ignoreCase = true) && sampleLength >= 5 &&
        sample[0] == '<'.code.toByte() && sample[1] == '?'.code.toByte() &&
        sample[2] == 'x'.code.toByte() && sample[3] == 'm'.code.toByte() && sample[4] == 'l'.code.toByte()
      ) {
        return safeBase * 4L + 4L
      }
      return if (hasUtf8Bom) safeBase + 3L else safeBase
    }

    /**
     * Analizza la dichiarazione XML 1.0 § 2.8 (`<?xml version="1.0" encoding="..."?>`) direttamente sui byte
     * a partire dall'offset 0, senza alcun limite fisso di lunghezza sugli spazi `S` e senza mai leggere
     * dichiarazioni finte dentro commenti o corpo del documento.
     */
    internal fun parseXmlDeclaredEncoding(bytes: ByteArray): String? {
      var i = 0
      fun isXmlSpace(b: Byte): Boolean =
        b == 0x20.toByte() || b == 0x09.toByte() || b == 0x0D.toByte() || b == 0x0A.toByte()

      fun skipSpace(): Int {
        val start = i
        while (i < bytes.size && isXmlSpace(bytes[i])) i++
        return i - start
      }

      fun matchAscii(literal: String): Boolean {
        if (i + literal.length > bytes.size) return false
        for (k in literal.indices) {
          if (bytes[i + k] != literal[k].code.toByte()) return false
        }
        i += literal.length
        return true
      }

      fun readQuoted(allowed: (Int) -> Boolean): String? {
        if (i >= bytes.size) return null
        val quote = bytes[i]
        if (quote != '\''.code.toByte() && quote != '"'.code.toByte()) return null
        i++
        val start = i
        while (i < bytes.size && bytes[i] != quote) {
          val unsigned = bytes[i].toInt() and 0xFF
          if (!allowed(unsigned)) return null
          i++
        }
        if (i == start || i >= bytes.size) return null
        val value = String(bytes, start, i - start, Charsets.US_ASCII)
        i++ // chiude il delimitatore
        return value
      }

      if (!matchAscii("<?xml")) return null
      if (skipSpace() == 0) return null
      if (!matchAscii("version")) return null
      skipSpace()
      if (!matchAscii("=")) return null
      skipSpace()
      readQuoted { c ->
        c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code ||
          c == '_'.code || c == '.'.code || c == ':'.code || c == '-'.code
      } ?: return null

      var ws = skipSpace()
      if (matchAscii("?>")) return null
      if (ws == 0) return null

      var encoding: String? = null
      if (matchAscii("encoding")) {
        skipSpace()
        if (!matchAscii("=")) return null
        skipSpace()
        val enc = readQuoted { c ->
          c in 'a'.code..'z'.code || c in 'A'.code..'Z'.code || c in '0'.code..'9'.code ||
            c == '.'.code || c == '_'.code || c == '-'.code
        } ?: return null
        val first = enc[0]
        if (first !in 'A'..'Z' && first !in 'a'..'z') return null
        encoding = enc
        ws = skipSpace()
        if (matchAscii("?>")) return encoding
        if (ws == 0) return null
      }

      if (matchAscii("standalone")) {
        skipSpace()
        if (!matchAscii("=")) return null
        skipSpace()
        val sd = readQuoted { c -> c in 'a'.code..'z'.code } ?: return null
        if (sd != "yes" && sd != "no") return null
        skipSpace()
      }
      if (!matchAscii("?>")) return null
      return encoding
    }

    private fun decodeStrict(
      bytes: ByteArray,
      offset: Int,
      length: Int,
      charset: java.nio.charset.Charset,
    ): String? = runCatching {
      charset.newDecoder()
        .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
        .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
        .decode(java.nio.ByteBuffer.wrap(bytes, offset, length))
        .toString()
    }.getOrNull()

    /**
     * Decodifica rigorosamente i byte di un file della famiglia testo **senza** scartare contenuti
     * vuoti/spazi e rimuovendo al piu' un solo BOM (tramite l'offset dei byte BOM): cosi' un `U+FEFF`
     * letterale subito dopo il BOM UTF-8 resta intatto e il controllo del tetto UTF-8 precede `isBlank()`.
     */
    internal fun decodeTextFamilyBytesRaw(bytes: ByteArray, mimeType: String): String? {
      if (bytes.isEmpty()) return null
      val bom = when {
        bytes.size >= 4 &&
          bytes[0] == 0x00.toByte() && bytes[1] == 0x00.toByte() &&
          bytes[2] == 0xFE.toByte() && bytes[3] == 0xFF.toByte() ->
          runCatching { java.nio.charset.Charset.forName("UTF-32BE") to 4 }.getOrNull()
        bytes.size >= 4 &&
          bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() &&
          bytes[2] == 0x00.toByte() && bytes[3] == 0x00.toByte() ->
          runCatching { java.nio.charset.Charset.forName("UTF-32LE") to 4 }.getOrNull()
        bytes.size >= 3 &&
          bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
          Charsets.UTF_8 to 3
        bytes.size >= 2 &&
          bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() ->
          Charsets.UTF_16BE to 2
        bytes.size >= 2 &&
          bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() ->
          Charsets.UTF_16LE to 2
        else -> null
      }
      val decoded = if (bom != null) {
        val (charset, offset) = bom
        decodeStrict(bytes, offset, bytes.size - offset, charset) ?: return null
      } else {
        val declaredMimeCharsetName = MimeCharsetRegex.find(mimeType)?.groupValues?.getOrNull(1)
        val declaredMimeCharset = if (declaredMimeCharsetName != null) {
          runCatching { java.nio.charset.Charset.forName(declaredMimeCharsetName) }.getOrNull()
            ?: return null
        } else {
          null
        }
        val guessedUtf16 = when {
          bytes.size >= 4 && bytes.size % 2 == 0 &&
            bytes[0] == 0.toByte() && bytes[1] != 0.toByte() && bytes[2] == 0.toByte() && bytes[3] != 0.toByte() ->
            Charsets.UTF_16BE
          bytes.size >= 4 && bytes.size % 2 == 0 &&
            bytes[0] != 0.toByte() && bytes[1] == 0.toByte() && bytes[2] != 0.toByte() && bytes[3] == 0.toByte() ->
            Charsets.UTF_16LE
          else -> null
        }
        val declaredXmlCharset = if (declaredMimeCharset == null && guessedUtf16 == null &&
          mimeType.contains("xml", ignoreCase = true)
        ) {
          val xmlEnc = parseXmlDeclaredEncoding(bytes)
          if (xmlEnc != null) {
            runCatching { java.nio.charset.Charset.forName(xmlEnc) }.getOrNull() ?: return null
          } else {
            null
          }
        } else {
          null
        }
        val explicitCharset = declaredMimeCharset ?: guessedUtf16 ?: declaredXmlCharset
        if (explicitCharset != null) {
          decodeStrict(bytes, 0, bytes.size, explicitCharset) ?: return null
        } else {
          decodeStrict(bytes, 0, bytes.size, Charsets.UTF_8)
            ?: String(bytes, Charsets.ISO_8859_1)
        }
      }
      if (decoded.contains('\u0000')) return null
      return decoded
    }

    /**
     * Decodifica i byte di un file della famiglia testo (UTF-8, UTF-16LE/BE con o senza BOM,
     * UTF-32 con BOM, `charset=` sul MIME, `encoding=` XML 1.0 § 2.8 senza limite di 256 byte,
     * fallback ISO-8859-1) con decoder rigoroso che rifiuta sequenze malformate (es. surrogati
     * spaiati), caratteri NUL (`\u0000`) e testo vuoto.
     */
    internal fun decodeTextFamilyBytes(bytes: ByteArray, mimeType: String): String? =
      decodeTextFamilyBytesRaw(bytes, mimeType)?.takeUnless(String::isBlank)

    /** Trasforma uno stato del ponte `AiAssistProgress` nello stato immutabile `FluidAskAriaTurn`. */
    internal fun mapProgressToTurn(
      request: FluidAskAriaRequest,
      progress: AiAssistProgress,
      sentPage: AiAssistPage?,
      pageExplicitlyExcluded: Boolean,
    ): FluidAskAriaTurn {
      val failed = progress.error != null
      val thinking = !progress.awaitingConfirmation && progress.status?.thinking != false
      val ariaState = fluidAskAriaState(
        finished = progress.finished,
        failed = failed,
        hasText = progress.text.isNotBlank(),
        thinking = thinking,
      )
      val statusLine = when {
        progress.finished -> null
        progress.awaitingConfirmation -> "Aspetto la tua conferma…"
        else -> progress.status?.line
      }
      val notes = buildList {
        progress.receipts.forEach { receipt ->
          val kind = when (receipt.outcome) {
            AiAssistReceipt.OutcomeDone -> FluidAskAriaNoteKind.Done
            AiAssistReceipt.OutcomeUncertain -> FluidAskAriaNoteKind.Uncertain
            AiAssistReceipt.OutcomeFailed -> FluidAskAriaNoteKind.Failed
            else -> FluidAskAriaNoteKind.Info
          }
          add(FluidAskAriaNote(receipt.line, kind))
        }
        progress.fileUse?.let { use ->
          add(FluidAskAriaNote(AiAssistTexts.fileUsed(use, language = ITALIAN_TAG), FluidAskAriaNoteKind.Info))
        }
        if (progress.done) {
          when {
            sentPage != null -> add(
              FluidAskAriaNote("Aria ha letto la pagina «${sentPage.title}»", FluidAskAriaNoteKind.Info),
            )
            pageExplicitlyExcluded -> add(
              FluidAskAriaNote("Aria non ha visto la pagina", FluidAskAriaNoteKind.Info),
            )
          }
        }
      }
      // Se una domanda fallisce dopo una o piu' ricevute senza aver ancora scritto testo, R35
      // lascerebbe la superficie nella pillola d'errore dove le ricevute non si vedono: valorizziamo
      // una riga fattuale cosi' il pannello si apre e mostra chiaramente tutte le ricevute.
      val answerText = if (failed && progress.text.isBlank() && progress.receipts.isNotEmpty()) {
        "Risposta interrotta dopo un'azione eseguita: verifica le ricevute qui sotto."
      } else {
        progress.text
      }
      return FluidAskAriaTurn(
        id = request.id,
        question = request.text,
        state = ariaState,
        status = statusLine,
        answer = answerText,
        steps = progress.steps,
        workMillis = progress.workMillis,
        notes = notes,
        error = progress.error?.message(ITALIAN_TAG),
        retryable = progress.retryable,
      )
    }
  }
}
