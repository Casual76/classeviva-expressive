package dev.antigravity.classevivaexpressive.feature.assistant.aria

import android.content.Intent
import app.cash.turbine.test
import dev.antigravity.classevivaexpressive.core.assistant.pampai.AriaBridgeGateway
import dev.antigravity.classevivaexpressive.core.assistant.runtime.AssistantActionExecutor
import dev.antigravity.classevivaexpressive.core.domain.model.AuthRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistChat
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentAnswer
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileChats
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileForm
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileSource
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportResult
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportThread
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistProgress
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistReceipt
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistStart
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistStatus
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistStatusLine
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTexts
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTicket
import dev.antigravity.fluidengine.ai.tools.AiStatusPhrases
import dev.antigravity.fluidengine.ai.tools.AiStatusStep
import dev.antigravity.fluidengine.aiui.aria.FluidAriaState
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaNoteKind
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaRequest
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaState
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AriaViewModelTest {

  private val dispatcher = StandardTestDispatcher()
  private lateinit var executor: AssistantActionExecutor
  private lateinit var sessionFlow: MutableStateFlow<UserSession?>
  private var authEpoch = 1L
  private lateinit var authRepository: AuthRepository

  @Before fun setUp() {
    Dispatchers.setMain(dispatcher)
    executor = mockk(relaxed = true)
    every { executor.navigation } returns MutableStateFlow(null)
    authEpoch = 1L
    sessionFlow = MutableStateFlow(
      UserSession("tok", "student-1", "user-1", StudentProfile(id = "student-1")),
    )
    authRepository = mockk()
    every { authRepository.session } returns sessionFlow
    every { authRepository.authenticationEpoch() } answers { authEpoch }
  }

  @After fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun createVm(
    gateway: AriaBridgeGateway,
    fileChats: AiAssistFileChats = AiAssistFileChats.inMemory(),
  ) = AriaViewModel(gateway, executor, authRepository, fileChats, ioDispatcher = dispatcher)

  private class FakeGateway(
    var status: AiAssistStatus = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai"),
    var consent: Intent? = mockk(relaxed = true),
    var install: Intent? = null,
    var open: Intent? = mockk(relaxed = true),
    var openChat: Intent? = mockk(relaxed = true),
    var onCheck: (suspend () -> AiAssistStatus)? = null,
    var onAsk: (AiAssistRequest) -> Flow<AiAssistProgress> = { emptyFlow() },
    var onStart: suspend (AiAssistRequest) -> AiAssistStart = { AiAssistStart.Refused(AiAssistError(AiAssistError.Failed)) },
    var onObserve: (AiAssistTicket) -> Flow<AiAssistProgress> = { emptyFlow() },
  ) : AriaBridgeGateway {
    val requests = mutableListOf<AiAssistRequest>()
    val startedRequests = mutableListOf<AiAssistRequest>()
    val cancelledTickets = mutableListOf<AiAssistTicket>()
    val openedChatIds = mutableListOf<String>()

    override suspend fun check(): AiAssistStatus = onCheck?.invoke() ?: status
    override fun ask(request: AiAssistRequest): Flow<AiAssistProgress> {
      requests += request
      return onAsk(request)
    }
    override suspend fun start(request: AiAssistRequest): AiAssistStart {
      startedRequests += request
      // Specchia `AiAssistHost.chatRefusal` (R35): nel protocollo file `page` non e' mai ammessa.
      if (request.page != null) {
        return AiAssistStart.Refused(AiAssistError(AiAssistError.Failed))
      }
      return onStart(request)
    }
    override fun observe(ticket: AiAssistTicket): Flow<AiAssistProgress> = onObserve(ticket)
    override suspend fun cancel(ticket: AiAssistTicket): Boolean {
      cancelledTickets += ticket
      return true
    }
    override suspend fun importChats(threads: List<AiAssistImportThread>): AiAssistImportResult = AiAssistImportResult(emptyList())
    override fun consentIntent(page: Boolean, file: Boolean): Intent? = consent
    override fun openChatIntent(chatId: String): Intent? {
      openedChatIds += chatId
      return openChat
    }
    override fun installIntent(): Intent? = install
    override fun openIntent(): Intent? = open
  }

  @Test fun streamingProgressMapsExactRequestIdStepsReceiptsAndPageNote() = runTest {
    val gateway = FakeGateway(
      onAsk = {
        flow {
          emit(
            AiAssistProgress(
              status = AiAssistStatusLine("Guardo nel registro…", app = "ClasseViva", kind = AiStatusPhrases.KindTool),
              steps = listOf(AiStatusStep(AiStatusPhrases.KindTool, "Guardo nel registro…", app = "ClasseViva")),
            ),
          )
          emit(
            AiAssistProgress(
              text = "La tua media è 7,5.",
              done = true,
              workMillis = 1_400L,
              receipts = listOf(
                AiAssistReceipt("Aggiunto in agenda", outcome = AiAssistReceipt.OutcomeDone),
                AiAssistReceipt("Verifica in calendario", outcome = AiAssistReceipt.OutcomeUncertain),
              ),
            ),
          )
        }
      },
    )
    val vm = createVm(gateway)
    // Prima del primo check(), unavailableFor(null) segnala verifica in corso (non falsamente pronta).
    assertNotNull(vm.unavailableFor(null))
    advanceUntilIdle()
    assertNull(vm.unavailableFor(vm.status.value))

    val gradesPage = AriaRouteContexts.forRoute("grades")
    assertFalse(gradesPage.untrusted)
    assertEquals("classevivaexpressive://open/grades", gradesPage.page.address)

    vm.ask(FluidAskAriaRequest("req-1", "Qual è la mia media?"), gradesPage)
    advanceUntilIdle()

    val sent = gateway.requests.single()
    assertEquals("Qual è la mia media?", sent.task.text)
    assertEquals(gradesPage.page, sent.page)
    assertFalse(sent.untrusted)

    val finalTurn = requireNotNull(vm.turn.value)
    assertEquals("req-1", finalTurn.id)
    assertEquals(FluidAriaState.Done, finalTurn.state)
    assertEquals("La tua media è 7,5.", finalTurn.answer)
    assertEquals(1_400L, finalTurn.workMillis)
    assertEquals(3, finalTurn.notes.size)
    assertEquals(FluidAskAriaNoteKind.Done, finalTurn.notes[0].kind)
    assertEquals(FluidAskAriaNoteKind.Uncertain, finalTurn.notes[1].kind)
    assertEquals(FluidAskAriaNoteKind.Info, finalTurn.notes[2].kind)
    assertTrue(finalTurn.notes[2].text.contains("Voti"))
  }

  @Test fun untrustedRoutesCoverAllRealDetailAndExternalTextRoutesAndUseResolvableAddresses() {
    assertTrue(AriaRouteContexts.forRoute("homework-detail/hw-1").untrusted)
    assertTrue(AriaRouteContexts.forRoute("document-detail/doc-1").untrusted)
    assertTrue(AriaRouteContexts.forRoute("material-detail/mat-1").untrusted)
    assertTrue(AriaRouteContexts.forRoute("lessons").untrusted)
    assertTrue(AriaRouteContexts.forRoute("communications", routeTab = "board").untrusted)
    assertTrue(AriaRouteContexts.forRoute("notes").untrusted)

    // Rotte senza deep link dedicato non puntano mai a `/open/home`.
    assertNull(AriaRouteContexts.forRoute("materials").page.address)
    assertNull(AriaRouteContexts.forRoute("documents").page.address)
    assertNull(AriaRouteContexts.forRoute("professors").page.address)
    assertEquals("classevivaexpressive://open/lessons", AriaRouteContexts.forRoute("lessons").page.address)
  }

  @Test fun revocationAfterInitialAcceptanceProgressNeverAutoRetriesAndExposesReceipts() = runTest {
    // Caso 1: R35 emette uno stato iniziale vuoto (domanda accettata), poi revoca prima di testo/passi/ricevute.
    val gateway1 = FakeGateway(
      onAsk = {
        flow {
          emit(AiAssistProgress()) // stato vuoto dopo accettazione (AiAssistClient.kt:292)
          emit(AiAssistProgress(error = AiAssistError(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsPage))))
        }
      },
    )
    val vm1 = createVm(gateway1)
    advanceUntilIdle()
    vm1.ask(FluidAskAriaRequest("req-after-accept", "Domanda"), AriaRouteContexts.forRoute("grades"))
    advanceUntilIdle()
    assertNull(vm1.pendingConsentLaunch.value)
    assertEquals(1, gateway1.requests.size)
    val revokedTurn = requireNotNull(vm1.turn.value)
    assertEquals(FluidAriaState.Error, revokedTurn.state)
    // Anche SENZA ricevute, una revoca dopo l'accettazione NON e' mai ritentabile:
    // «Riprova» non puo' reinviare la domanda ne' riaprire il consenso.
    assertFalse(revokedTurn.retryable)
    vm1.retry()
    advanceUntilIdle()
    assertEquals(1, gateway1.requests.size)
    assertNull(vm1.pendingConsentLaunch.value)

    // Caso 2: ricevuta di scrittura SENZA testo seguita da errore -> answer e' valorizzata cosi'
    // FluidAskAriaState apre il pannello e mostra le ricevute invece della pillola silenziosa!
    val gateway2 = FakeGateway(
      onAsk = {
        flow {
          emit(AiAssistProgress())
          emit(
            AiAssistProgress(
              text = "",
              receipts = listOf(AiAssistReceipt("Aggiunto in agenda", outcome = AiAssistReceipt.OutcomeDone)),
              error = AiAssistError(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsPage)),
            ),
          )
        }
      },
    )
    val vm2 = createVm(gateway2)
    advanceUntilIdle()
    vm2.ask(FluidAskAriaRequest("req-receipt-notext", "Aggiungi verifica"), AriaRouteContexts.forRoute("agenda"))
    advanceUntilIdle()
    assertNull(vm2.pendingConsentLaunch.value)
    assertEquals(1, gateway2.requests.size)
    val turn = requireNotNull(vm2.turn.value)
    assertEquals(FluidAriaState.Error, turn.state)
    assertFalse(turn.retryable)
    assertTrue(turn.answer.isNotBlank())
    assertTrue(turn.notes.any { it.kind == FluidAskAriaNoteKind.Done && it.text.contains("Aggiunto") })

    // Caso 3: ConsentRequired pre-accettazione quando `consentIntent` e' null -> retryable = false!
    val gateway3 = FakeGateway(
      consent = null,
      onAsk = { flowOf(AiAssistProgress(error = AiAssistError(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsApp)))) },
    )
    val vm3 = createVm(gateway3)
    advanceUntilIdle()
    vm3.ask(FluidAskAriaRequest("req-no-intent", "Domanda"), AriaRouteContexts.forRoute("home"))
    advanceUntilIdle()
    assertNull(vm3.pendingConsentLaunch.value)
    val noIntentTurn = requireNotNull(vm3.turn.value)
    assertEquals(FluidAriaState.Error, noIntentTurn.state)
    assertFalse(noIntentTurn.retryable)
    vm3.retry()
    advanceUntilIdle()
    assertEquals(1, gateway3.requests.size)
  }

  @Test fun staleConsentResultAfterStopOrNewAskCannotRestartStoppedQuestion() = runTest {
    val checkGate = CompletableDeferred<AiAssistStatus>()
    var checkCount = 0
    val gateway = FakeGateway(
      onCheck = {
        checkCount++
        if (checkCount == 1) AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai")
        else checkGate.await()
      },
      onAsk = { req ->
        if (req.task.text == "Prima domanda") {
          flowOf(AiAssistProgress(error = AiAssistError(AiAssistError.ConsentRequired, needs = setOf(AiAssistError.NeedsApp))))
        } else {
          flowOf(AiAssistProgress(text = "Risposta seconda", done = true))
        }
      },
    )
    val vm = createVm(gateway)
    advanceUntilIdle()

    vm.ask(FluidAskAriaRequest("req-1", "Prima domanda"), AriaRouteContexts.forRoute("home"))
    advanceUntilIdle()
    val launch = requireNotNull(vm.pendingConsentLaunch.value)
    assertEquals("req-1", launch.requestId)
    vm.consumeConsentLaunch("req-1")

    // Arriva il consenso, sospende su check(), ma intanto l'utente preme Ferma!
    vm.onConsentResult("req-1", AiAssistConsentAnswer(app = AiAssistConsentState.Allowed, page = AiAssistConsentState.Allowed))
    vm.stop()
    checkGate.complete(AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai"))
    advanceUntilIdle()

    // La prima domanda NON deve essere ripartita!
    assertEquals(1, gateway.requests.size)
    assertNull(vm.turn.value)
  }

  @Test fun processDeathRestoredFluidAskAriaStatePendingIsReconciledAndUnblocked() = runTest {
    val gateway = FakeGateway()
    val vm = createVm(gateway)
    advanceUntilIdle()

    // Simula il ripristino post-morte processo dal Saver reale di FluidAskAriaState.
    val restored = requireNotNull(
      FluidAskAriaState.Saver.restore(
        listOf("Working", "", "false", "orphaned-req-42", "Domanda scritta prima del crash"),
      ),
    )
    assertEquals("orphaned-req-42", restored.pending?.id)
    assertEquals("", restored.draft)
    assertNull(vm.activeRequestId.value)

    // Usa la funzione reale `reconcilePendingAriaState` condivisa con `AriaOverlayHost`.
    reconcilePendingAriaState(
      ariaState = restored,
      activeRequestId = vm.activeRequestId.value,
      pendingRelease = vm.pendingRelease.value,
      onReleaseConsumed = vm::consumeReleaseRequest,
    )

    assertNull(restored.pending)
    assertEquals("Domanda scritta prima del crash", restored.draft)
  }

  @Test fun capabilityNeedsUpdateErrorIsNotErasedWhenOrdinaryCheckIsEnabled() = runTest {
    val gateway = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai"),
      onAsk = {
        flowOf(
          AiAssistProgress(
            error = AiAssistError(AiAssistError.NeedsUpdate, needs = setOf(AiAssistError.NeedsUntrusted)),
          ),
        )
      },
    )
    val vm = createVm(gateway)
    advanceUntilIdle()

    vm.ask(FluidAskAriaRequest("req-u", "Riassumi circolare"), AriaRouteContexts.forRoute("communications"))
    advanceUntilIdle()

    // L'errore specifico `NeedsUpdate(untrusted)` DEVE restare visibile col tasto di aggiornamento!
    assertNull(vm.pendingRelease.value)
    assertTrue(vm.needsUpdateActionForError.value)
    val turn = requireNotNull(vm.turn.value)
    assertEquals(FluidAriaState.Error, turn.state)
    assertNotNull(turn.error)
  }

  @Test fun retryReusesOriginalPageSnapshotAndDeduplicatesDoubleTaps() = runTest {
    val holdSecondCall = CompletableDeferred<Unit>()
    var calls = 0
    val gateway = FakeGateway(
      onAsk = {
        calls++
        if (calls == 1) {
          flowOf(AiAssistProgress(error = AiAssistError(AiAssistError.Timeout)))
        } else {
          flow {
            holdSecondCall.await()
            emit(AiAssistProgress(text = "Riuscita", done = true))
          }
        }
      },
    )
    val vm = createVm(gateway)
    advanceUntilIdle()

    val gradesPage = AriaRouteContexts.forRoute("grades")
    vm.setIncludePage(false)
    vm.ask(FluidAskAriaRequest("req-orig", "Media?"), gradesPage)
    advanceUntilIdle()

    // Cambia preferenza pagina dopo l'errore: Riprova deve comunque riusare lo snapshot originale (sendPage = false)!
    vm.setIncludePage(true)
    vm.retry()
    // Secondo tap immediato mentre il retry e' in volo: ignorato!
    vm.retry()
    holdSecondCall.complete(Unit)
    advanceUntilIdle()

    assertEquals(2, gateway.requests.size)
    assertNull(gateway.requests[1].page)
    assertEquals(FluidAriaState.Done, vm.turn.value?.state)
  }

  @Test fun studentSwitchResetsAriaStateAndCancelsInFlightWork() = runTest {
    val hold = CompletableDeferred<Unit>()
    val gateway = FakeGateway(
      onAsk = {
        flow {
          hold.await()
          emit(AiAssistProgress(text = "Dati dello studente A", done = true))
        }
      },
    )
    val vm = createVm(gateway)
    advanceUntilIdle()
    val resetBefore = vm.sessionResetCounter.value

    vm.ask(FluidAskAriaRequest("req-a", "I miei voti"), AriaRouteContexts.forRoute("grades"))
    assertEquals("req-a", vm.activeRequestId.value)

    // Cambio studente / logout.
    authEpoch = 2L
    sessionFlow.value = UserSession("tok2", "student-2", "user-2", StudentProfile(id = "student-2"))
    advanceUntilIdle()

    assertEquals(resetBefore + 1L, vm.sessionResetCounter.value)
    assertNull(vm.turn.value)
    assertNull(vm.activeRequestId.value)
    hold.complete(Unit)
    advanceUntilIdle()
    assertNull(vm.turn.value)
  }

  @Test fun scopeFileFlowUsesStartObserveFileChatsAndOpenChatIntent() = runTest {
    val fileCaps = AiAssistFileCapabilities(
      consent = AiAssistConsentState.Allowed,
      open = true,
      original = AiAssistFileCapabilities.Original(
        types = listOf(AiAssistFileCapabilities.OriginalType("application/pdf", pages = 40)),
      ),
    )
    val fileChats = AiAssistFileChats.inMemory()
    val ticket = AiAssistTicket("send-1", "req-host-1", "secret-chat-7")
    val gateway = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      onStart = { AiAssistStart.Started(ticket) },
      onObserve = {
        flowOf(AiAssistProgress(text = "Ecco il riassunto del PDF.", done = true, chatId = "secret-chat-7"))
      },
    )
    val vm = createVm(gateway, fileChats)
    advanceUntilIdle()

    val attached = AriaAttachedFile(
      name = "circolare.pdf",
      mimeType = "application/pdf",
      sizeBytes = 12_000L,
      identity = "doc-1",
      revision = "v1",
      openSource = { AiAssistFileSource.bytes(byteArrayOf(1, 2, 3)) },
    )
    vm.attachFile(attached)
    assertEquals("circolare.pdf", vm.attachedFile.value?.name)

    vm.ask(FluidAskAriaRequest("req-f1", "Riassumi il PDF"), AriaRouteContexts.forRoute("documents"))
    advanceUntilIdle()

    assertEquals(1, gateway.startedRequests.size)
    assertEquals(AiAssistChat.New, gateway.startedRequests[0].chat)
    assertNull(gateway.startedRequests[0].page)
    assertEquals(AiAssistRequest.ToolsNone, gateway.startedRequests[0].tools)
    assertTrue(gateway.startedRequests[0].untrusted)
    // Cache isolata per studentId (`student-1|doc-1`), mai condivisa con altri studenti!
    assertEquals("secret-chat-7", fileChats.chatFor("student-1|doc-1", "v1"))
    assertNull(fileChats.chatFor("student-2|doc-1", "v1"))
    assertEquals(FluidAriaState.Done, vm.turn.value?.state)

    // «Continua in PampAI» usa `openChatIntent("secret-chat-7")` tramite StartActivityForResult!
    vm.effects.test {
      vm.continueInPampai()
      advanceUntilIdle()
      val effect = awaitItem()
      assertTrue(effect is AriaUiEffect.OpenChatForResult)
      assertEquals(listOf("secret-chat-7"), gateway.openedChatIds)
      cancelAndIgnoreRemainingEvents()
    }

    // Seconda domanda sullo stesso file riusa AiAssistChat.Existing("secret-chat-7") senza re-inviare il file
    // e SENZA `page`, anche con `_includePage = true` predefinito!
    assertTrue(vm.includePage.value)
    vm.ask(FluidAskAriaRequest("req-f2", "Qual è la scadenza?"), AriaRouteContexts.forRoute("documents"))
    advanceUntilIdle()
    assertEquals(2, gateway.startedRequests.size)
    assertEquals(AiAssistChat.Existing("secret-chat-7"), gateway.startedRequests[1].chat)
    assertNull(gateway.startedRequests[1].page)
    assertNull(gateway.startedRequests[1].file)
  }

  @Test fun studentSwitchDuringFileStartCancelsLateTicketAndTextPlanRefusesRawBinary() = runTest {
    val fileCaps = AiAssistFileCapabilities(
      consent = AiAssistConsentState.Allowed,
      open = true,
      original = AiAssistFileCapabilities.Original(
        types = listOf(AiAssistFileCapabilities.OriginalType("application/pdf", pages = 40)),
      ),
    )
    val startGate = CompletableDeferred<AiAssistStart>()
    val lateTicket = AiAssistTicket("send-late", "req-late", "chat-late")
    val gateway = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      onStart = { startGate.await() },
    )
    val vm = createVm(gateway)
    advanceUntilIdle()

    vm.attachFile(
      AriaAttachedFile(
        name = "doc.pdf", mimeType = "application/pdf", sizeBytes = 1000L,
        identity = "doc-x", revision = "r1",
        openSource = { AiAssistFileSource.bytes(byteArrayOf(1, 2, 3)) },
      ),
    )
    vm.ask(FluidAskAriaRequest("req-late", "Leggi"), AriaRouteContexts.forRoute("documents"))
    advanceUntilIdle()

    // Cambio studente MENTRE `start()` e' sospeso!
    authEpoch = 2L
    sessionFlow.value = UserSession("tok2", "student-2", "user-2", StudentProfile(id = "student-2"))
    startGate.complete(AiAssistStart.Started(lateTicket))
    advanceUntilIdle()

    // Il biglietto arrivato in ritardo DEVE essere annullato subito con gateway.cancel!
    assertEquals(listOf(lateTicket), gateway.cancelledTickets)
    assertNull(vm.turn.value)

    // Picker file quando PampAI non ha `files`: conserva azione «Aggiorna PampAI».
    val noFilesGateway = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = null),
    )
    val vmNoFiles = createVm(noFilesGateway)
    advanceUntilIdle()
    vmNoFiles.attachFile(
      AriaAttachedFile("a.pdf", "application/pdf", 500L, "id1", "r1", { AiAssistFileSource.bytes(byteArrayOf(1)) }),
    )
    val notice = requireNotNull(vmNoFiles.attachmentNotice.value)
    assertEquals(AiAssistEntry.ActionUpdate, notice.action)
    // W5-B: la frase nomina gia' PampAI, quindi il tasto e' solo il verbo (mai «PampAI» due volte).
    assertEquals("Per leggere i file con Aria, PampAI va aggiornata", notice.message)
    assertEquals("Aggiorna", notice.actionLabel)

    // Piano solo-testo su PDF binario senza estrattore testo -> NON invia byte grezzi del PDF!
    val textOnlyCaps = AiAssistFileCapabilities.textOnly().copy(consent = AiAssistConsentState.Allowed)
    val textOnlyGateway = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = textOnlyCaps),
    )
    val vmTextOnly = createVm(textOnlyGateway)
    advanceUntilIdle()
    vmTextOnly.attachFile(
      AriaAttachedFile("scan.pdf", "application/pdf", 500L, "id2", "r1", { AiAssistFileSource.bytes(byteArrayOf(0x25, 0x50, 0x44, 0x46)) }),
    )
    vmTextOnly.ask(FluidAskAriaRequest("req-bin", "Riassumi"), AriaRouteContexts.forRoute("documents"))
    advanceUntilIdle()
    assertTrue(textOnlyGateway.startedRequests.isEmpty())
    assertEquals(FluidAriaState.Error, vmTextOnly.turn.value?.state)

    // Piano solo-testo su `application/json` (famiglia testo R35): accettato, letto su IO e inviato come UTF-8!
    val jsonTicket = AiAssistTicket("send-json", "req-json", "chat-json")
    val jsonGateway = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = textOnlyCaps),
      onStart = { AiAssistStart.Started(jsonTicket) },
      onObserve = { flowOf(AiAssistProgress(text = "JSON letto.", done = true, chatId = "chat-json")) },
    )
    val vmJson = createVm(jsonGateway)
    advanceUntilIdle()
    vmJson.attachFile(
      AriaAttachedFile(
        name = "orario.json",
        mimeType = "application/json",
        sizeBytes = 32L,
        identity = "id-json",
        revision = "r1",
        openSource = { AiAssistFileSource.bytes("""{"materia":"Storia"}""".toByteArray(Charsets.UTF_8)) },
      ),
    )
    vmJson.ask(FluidAskAriaRequest("req-json", "Che materia c'e'?"), AriaRouteContexts.forRoute("documents"))
    advanceUntilIdle()
    assertEquals(1, jsonGateway.startedRequests.size)
    assertEquals(FluidAriaState.Done, vmJson.turn.value?.state)

    // XML UTF-16LE e UTF-16BE con BOM: decodificati puliti senza caratteri NUL (`\u0000`)!
    val xmlText = "<?xml version=\"1.0\" encoding=\"UTF-16\"?><registro><materia>Fisica</materia></registro>"
    val utf16LeWithBom = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + xmlText.toByteArray(Charsets.UTF_16LE)
    val utf16BeWithBom = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + xmlText.toByteArray(Charsets.UTF_16BE)
    assertEquals(xmlText, AriaViewModel.decodeTextFamilyBytes(utf16LeWithBom, "application/xml"))
    assertEquals(xmlText, AriaViewModel.decodeTextFamilyBytes(utf16BeWithBom, "application/xml"))
    // Dichiarazione `encoding=` dentro un commento XML non deve sovrascrivere UTF-8!
    val commentedXml = "<!-- <?xml version=\"1.0\" encoding=\"ISO-8859-1\"?> --><n>caffè</n>"
    assertEquals(commentedXml, AriaViewModel.decodeTextFamilyBytes(commentedXml.toByteArray(Charsets.UTF_8), "application/xml"))
    // Dichiarazione XML 1.0 valida con `encoding="ISO-8859-1"` OLTRE i 256 byte: i byte `C3 A8` devono
    // restare letteralmente `Ã¨` (ISO-8859-1) e MAI diventare `è` per fallback UTF-8!
    val paddedXml = "<?xml version=\"1.0\"" + " ".repeat(320) + "encoding=\"ISO-8859-1\"?><x>Ã¨</x>"
    assertEquals(
      paddedXml,
      AriaViewModel.decodeTextFamilyBytes(paddedXml.toByteArray(Charsets.ISO_8859_1), "application/xml"),
    )
    // Sequenze UTF-16 malformate (surrogato spaiato `00 D8`) e byte binari con NUL vengono rifiutati.
    assertNull(AriaViewModel.decodeTextFamilyBytes(byteArrayOf(0x41, 0x00, 0x42, 0x00, 0x00, 0xD8.toByte()), "text/plain"))
    assertNull(AriaViewModel.decodeTextFamilyBytes(byteArrayOf(0x01, 0x02, 0x00, 0x03, 0x00), "text/plain"))
  }

  @Test fun oversizedTextAttachmentIsRefusedAsFileTooLargeNeverTruncatedOrSplit() = runTest {
    val maxBytes = 64L
    val textCaps = AiAssistFileCapabilities.textOnly().copy(
      consent = AiAssistConsentState.Allowed,
      text = AiAssistFileCapabilities.Text(maxBytes = maxBytes),
    )
    val gateway = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = textCaps),
      onStart = { AiAssistStart.Started(AiAssistTicket("s-ok", "r-ok", "c-ok")) },
      onObserve = { flowOf(AiAssistProgress(text = "Letto intero.", done = true, chatId = "c-ok")) },
    )
    val vm = createVm(gateway)
    advanceUntilIdle()

    // Caso 1: file UTF-8 di 66 byte con carattere 3-byte `€` (`E2 82 AC`) a cavallo del byte 64.
    // Non va MAI troncato ne' rifiutato come `FileUnsupported`: deve fallire come `FileTooLarge`.
    val boundaryText = "a".repeat(63) + "€"
    val boundaryBytes = boundaryText.toByteArray(Charsets.UTF_8)
    assertEquals(66, boundaryBytes.size)
    vm.attachFile(
      AriaAttachedFile(
        name = "lungo.txt",
        mimeType = "text/plain",
        sizeBytes = boundaryBytes.size.toLong(),
        identity = "id-over-1",
        revision = "r1",
        openSource = { AiAssistFileSource.bytes(boundaryBytes) },
      ),
    )
    vm.ask(FluidAskAriaRequest("req-over-1", "Leggi tutto"), AriaRouteContexts.forRoute("documents"))
    advanceUntilIdle()
    assertTrue(gateway.startedRequests.isEmpty())
    val overTurn = requireNotNull(vm.turn.value)
    assertEquals(FluidAriaState.Error, overTurn.state)
    assertFalse(overTurn.retryable)
    assertEquals(
      AiAssistError(AiAssistError.FileTooLarge, maxBytes = maxBytes).message("it"),
      overTurn.error,
    )

    // Caso 2: file ISO-8859-1 di 40 byte (`è` = 0xE8) che in UTF-8 espande a 80 byte (> 64):
    // anch'esso va rifiutato come `FileTooLarge` senza troncare!
    val latinBytes = ByteArray(40) { 0xE8.toByte() }
    vm.attachFile(
      AriaAttachedFile(
        name = "latin.txt",
        mimeType = "text/plain; charset=ISO-8859-1",
        sizeBytes = latinBytes.size.toLong(),
        identity = "id-over-2",
        revision = "r1",
        openSource = { AiAssistFileSource.bytes(latinBytes) },
      ),
    )
    vm.ask(FluidAskAriaRequest("req-over-2", "Leggi"), AriaRouteContexts.forRoute("documents"))
    advanceUntilIdle()
    assertTrue(gateway.startedRequests.isEmpty())
    assertEquals(
      AiAssistError(AiAssistError.FileTooLarge, maxBytes = maxBytes).message("it"),
      vm.turn.value?.error,
    )

    // Caso 3: file UTF-8 CON BOM (3 byte) + carattere letterale `U+FEFF` (3 byte) + 61 ASCII (67 byte grezzi totali):
    // il testo UTF-8 utile e' esattamente 64 byte e il primo `U+FEFF` di contenuto NON viene perso!
    var sentUtf8Bytes: ByteArray? = null
    val bomGateway = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = textCaps),
      onStart = { req ->
        sentUtf8Bytes = req.file?.source?.let { src ->
          try {
            src.open().use { it.readBytes() }
          } finally {
            src.close()
          }
        }
        AiAssistStart.Started(AiAssistTicket("s-bom", "r-bom", "c-bom"))
      },
      onObserve = { flowOf(AiAssistProgress(text = "Letto intero.", done = true, chatId = "c-bom")) },
    )
    val vmBom = createVm(bomGateway)
    advanceUntilIdle()
    val bomPlusZwnbsp = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
      byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
      "b".repeat(61).toByteArray(Charsets.UTF_8)
    assertEquals(67, bomPlusZwnbsp.size)
    vmBom.attachFile(
      AriaAttachedFile(
        name = "esatto.txt",
        mimeType = "text/plain",
        sizeBytes = bomPlusZwnbsp.size.toLong(),
        identity = "id-exact",
        revision = "r1",
        openSource = { AiAssistFileSource.bytes(bomPlusZwnbsp) },
      ),
    )
    vmBom.ask(FluidAskAriaRequest("req-exact", "Leggi"), AriaRouteContexts.forRoute("documents"))
    advanceUntilIdle()
    assertEquals(1, bomGateway.startedRequests.size)
    assertEquals(FluidAriaState.Done, vmBom.turn.value?.state)
    val transmitted = requireNotNull(sentUtf8Bytes)
    assertEquals(64, transmitted.size)
    assertEquals("\uFEFF" + "b".repeat(61), transmitted.toString(Charsets.UTF_8))

    // Caso 4: 65 spazi con tetto 64 byte (sia ASCII sia UTF-16LE senza BOM) -> `FileTooLarge`, MAI `FileNoText`!
    val spaces65 = " ".repeat(65).toByteArray(Charsets.UTF_8)
    vm.attachFile(
      AriaAttachedFile(
        name = "spazi65.txt",
        mimeType = "text/plain",
        sizeBytes = spaces65.size.toLong(),
        identity = "id-spaces-65",
        revision = "r1",
        openSource = { AiAssistFileSource.bytes(spaces65) },
      ),
    )
    vm.ask(FluidAskAriaRequest("req-spaces-65", "Leggi"), AriaRouteContexts.forRoute("documents"))
    advanceUntilIdle()
    assertEquals(
      AiAssistError(AiAssistError.FileTooLarge, maxBytes = maxBytes).message("it"),
      vm.turn.value?.error,
    )

    val spaces65Utf16Le = " ".repeat(65).toByteArray(Charsets.UTF_16LE)
    vm.attachFile(
      AriaAttachedFile(
        name = "spazi65-u16.txt",
        mimeType = "text/plain",
        sizeBytes = spaces65Utf16Le.size.toLong(),
        identity = "id-spaces-u16",
        revision = "r1",
        openSource = { AiAssistFileSource.bytes(spaces65Utf16Le) },
      ),
    )
    vm.ask(FluidAskAriaRequest("req-spaces-u16", "Leggi"), AriaRouteContexts.forRoute("documents"))
    advanceUntilIdle()
    assertEquals(
      AiAssistError(AiAssistError.FileTooLarge, maxBytes = maxBytes).message("it"),
      vm.turn.value?.error,
    )

    // Caso 5: 64 spazi entro il tetto -> `FileNoText`!
    val spaces64 = " ".repeat(64).toByteArray(Charsets.UTF_8)
    vm.attachFile(
      AriaAttachedFile(
        name = "spazi64.txt",
        mimeType = "text/plain",
        sizeBytes = spaces64.size.toLong(),
        identity = "id-spaces-64",
        revision = "r1",
        openSource = { AiAssistFileSource.bytes(spaces64) },
      ),
    )
    vm.ask(FluidAskAriaRequest("req-spaces-64", "Leggi"), AriaRouteContexts.forRoute("documents"))
    advanceUntilIdle()
    assertEquals(
      AiAssistError(AiAssistError.FileNoText).message("it"),
      vm.turn.value?.error,
    )
  }

  @Test fun fileExpiredResendsFileOnRetryAndFallsBackToNewChatWhenStuck() = runTest {
    val fileCaps = AiAssistFileCapabilities(
      consent = AiAssistConsentState.Allowed,
      open = true,
      original = AiAssistFileCapabilities.Original(
        types = listOf(AiAssistFileCapabilities.OriginalType("application/pdf", pages = 40)),
      ),
    )
    val fileChats = AiAssistFileChats.inMemory()
    fileChats.remember("student-1|doc-exp", "rev-1", "chat-exp")

    // Scenario A: `observe` segnala `FileExpired` su una chat ripresa senza file -> «Riprova» rimanda
    // il file nella stessa chat e ottiene risposta.
    var attemptA = 0
    val gatewayA = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      onStart = { req ->
        attemptA++
        AiAssistStart.Started(AiAssistTicket("s-$attemptA", "r-$attemptA", "chat-exp"))
      },
      onObserve = { ticket ->
        if (ticket.sendId == "s-1") {
          flowOf(AiAssistProgress(error = AiAssistError(AiAssistError.FileExpired), chatId = "chat-exp"))
        } else {
          flowOf(AiAssistProgress(text = "Riletto dopo rimando.", done = true, chatId = "chat-exp"))
        }
      },
    )
    val vmA = createVm(gatewayA, fileChats)
    advanceUntilIdle()
    val attachedA = AriaAttachedFile(
      name = "avviso.pdf", mimeType = "application/pdf", sizeBytes = 100L,
      identity = "doc-exp", revision = "rev-1",
      openSource = { AiAssistFileSource.bytes(byteArrayOf(1, 2, 3)) },
    )
    vmA.attachFile(attachedA)
    vmA.ask(FluidAskAriaRequest("req-exp-1", "Riassumi"), AriaRouteContexts.forRoute("documents"))
    advanceUntilIdle()
    assertEquals(1, gatewayA.startedRequests.size)
    assertEquals(AiAssistChat.Existing("chat-exp"), gatewayA.startedRequests[0].chat)
    assertNull(gatewayA.startedRequests[0].file)
    val expiredTurn = requireNotNull(vmA.turn.value)
    assertEquals(FluidAriaState.Error, expiredTurn.state)
    assertTrue(expiredTurn.retryable)

    vmA.retry()
    advanceUntilIdle()
    assertEquals(2, gatewayA.startedRequests.size)
    assertEquals(AiAssistChat.Existing("chat-exp"), gatewayA.startedRequests[1].chat)
    assertNotNull(gatewayA.startedRequests[1].file)
    assertNull(gatewayA.startedRequests[1].page)
    assertEquals(FluidAriaState.Done, vmA.turn.value?.state)

    // Scenario B: `start()` rifiuta `Existing("chat-stuck")` con `FileExpired` sia senza sia col file
    // (es. rimozione pendente su PampAI): dimentica la chat scaduta e apre `AiAssistChat.New` col file!
    fileChats.remember("student-1|doc-stuck", "rev-1", "chat-stuck")
    val gatewayB = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      onStart = { req ->
        if (req.chat is AiAssistChat.Existing) {
          AiAssistStart.Refused(AiAssistError(AiAssistError.FileExpired))
        } else {
          AiAssistStart.Started(AiAssistTicket("s-new", "r-new", "chat-fresh"))
        }
      },
      onObserve = { flowOf(AiAssistProgress(text = "Nuova chat riuscita.", done = true, chatId = "chat-fresh")) },
    )
    val vmB = createVm(gatewayB, fileChats)
    advanceUntilIdle()
    vmB.attachFile(
      AriaAttachedFile(
        name = "circolare.pdf", mimeType = "application/pdf", sizeBytes = 100L,
        identity = "doc-stuck", revision = "rev-1",
        openSource = { AiAssistFileSource.bytes(byteArrayOf(4, 5, 6)) },
      ),
    )
    vmB.ask(FluidAskAriaRequest("req-stuck", "Leggi"), AriaRouteContexts.forRoute("documents"))
    advanceUntilIdle()
    assertEquals(3, gatewayB.startedRequests.size)
    assertEquals(AiAssistChat.Existing("chat-stuck"), gatewayB.startedRequests[0].chat)
    assertNull(gatewayB.startedRequests[0].file)
    assertEquals(AiAssistChat.Existing("chat-stuck"), gatewayB.startedRequests[1].chat)
    assertNotNull(gatewayB.startedRequests[1].file)
    assertEquals(AiAssistChat.New, gatewayB.startedRequests[2].chat)
    assertNotNull(gatewayB.startedRequests[2].file)
    assertEquals("chat-fresh", fileChats.chatFor("student-1|doc-stuck", "rev-1"))
    assertEquals(FluidAriaState.Done, vmB.turn.value?.state)

    // Scenario C: dopo `FileExpired` in `observe()`, «Riprova» rimanda il file sulla chat esistente;
    // se `start()` risponde `Failed`, DEVE dimenticare la chat e ripiegare subito su `AiAssistChat.New`!
    fileChats.remember("student-1|doc-fail-resend", "rev-1", "chat-dead")
    val gatewayC = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      onStart = { req ->
        when {
          req.chat is AiAssistChat.Existing && req.file == null ->
            AiAssistStart.Started(AiAssistTicket("sc-1", "rc-1", "chat-dead"))
          req.chat is AiAssistChat.Existing && req.file != null ->
            AiAssistStart.Refused(AiAssistError(AiAssistError.Failed))
          else ->
            AiAssistStart.Started(AiAssistTicket("sc-new", "rc-new", "chat-reborn"))
        }
      },
      onObserve = { ticket ->
        if (ticket.sendId == "sc-1") {
          flowOf(AiAssistProgress(error = AiAssistError(AiAssistError.FileExpired), chatId = "chat-dead"))
        } else {
          flowOf(AiAssistProgress(text = "Ripresa in nuova chat.", done = true, chatId = "chat-reborn"))
        }
      },
    )
    val vmC = createVm(gatewayC, fileChats)
    advanceUntilIdle()
    vmC.attachFile(
      AriaAttachedFile(
        name = "avviso2.pdf", mimeType = "application/pdf", sizeBytes = 100L,
        identity = "doc-fail-resend", revision = "rev-1",
        openSource = { AiAssistFileSource.bytes(byteArrayOf(7, 8, 9)) },
      ),
    )
    vmC.ask(FluidAskAriaRequest("req-c", "Riassumi"), AriaRouteContexts.forRoute("documents"))
    advanceUntilIdle()
    assertTrue(vmC.turn.value?.retryable == true)

    vmC.retry()
    advanceUntilIdle()
    assertEquals(3, gatewayC.startedRequests.size)
    assertEquals(AiAssistChat.Existing("chat-dead"), gatewayC.startedRequests[0].chat)
    assertEquals(AiAssistChat.Existing("chat-dead"), gatewayC.startedRequests[1].chat)
    assertNotNull(gatewayC.startedRequests[1].file)
    assertEquals(AiAssistChat.New, gatewayC.startedRequests[2].chat)
    assertNotNull(gatewayC.startedRequests[2].file)
    assertEquals("chat-reborn", fileChats.chatFor("student-1|doc-fail-resend", "rev-1"))
    assertEquals(FluidAriaState.Done, vmC.turn.value?.state)
  }

  @Test fun singlePassStagedSnapshotPreventsToctouAndCleansUpTempFile() = runTest {
    val stageDir = java.nio.file.Files.createTempDirectory("aria-stage-test").toFile()
    try {
      // Simula un provider che muta il contenuto tra letture successive mantenendo la stessa lunghezza (10 byte)!
      val versions = ArrayDeque(
        listOf(
          "1234567890".toByteArray(Charsets.UTF_8),
          "1234567890".toByteArray(Charsets.UTF_8),
          "123456789X".toByteArray(Charsets.UTF_8),
        ),
      )
      var uriReads = 0
      fun openProviderStream(): java.io.InputStream {
        uriReads++
        val data = if (versions.size > 1) versions.removeFirst() else versions.first()
        return data.inputStream()
      }

      val textCaps = AiAssistFileCapabilities.textOnly().copy(consent = AiAssistConsentState.Allowed)
      val fileChats = AiAssistFileChats.inMemory()
      var nextChat = 0
      val sentPayloads = mutableListOf<String>()
      val gateway = FakeGateway(
        status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = textCaps),
        onStart = { req ->
          req.file?.source?.let { src ->
            try {
              sentPayloads += src.open().use { it.readBytes().toString(Charsets.UTF_8) }
            } finally {
              src.close()
            }
          }
          val chatId = (req.chat as? AiAssistChat.Existing)?.chatId ?: "chat-${++nextChat}"
          AiAssistStart.Started(AiAssistTicket("s-$nextChat", "r-$nextChat", chatId))
        },
        onObserve = { ticket -> flowOf(AiAssistProgress(text = "Ok", done = true, chatId = ticket.chatId)) },
      )
      val vm = createVm(gateway, fileChats)
      advanceUntilIdle()

      vm.attachFile(
        AriaAttachedFile(
          name = "appunti.txt",
          mimeType = "text/plain",
          sizeBytes = 10L,
          identity = "uri:content://docs/42",
          revision = "pending",
          openSource = { AiAssistFileSource.stream(openProviderStream(), 10L) },
          prepareSnapshot = {
            stageStreamSnapshot(
              openStream = { openProviderStream() },
              stageDir = stageDir,
              name = "appunti.txt",
              mime = "text/plain",
            )
          },
        ),
      )

      // Domanda 1: legge il provider UNA SOLA VOLTA (zero TOCTOU), invia versione A e ricorda hash(A) -> chat-1.
      vm.ask(FluidAskAriaRequest("req-c1", "Domanda 1"), AriaRouteContexts.forRoute("documents"))
      advanceUntilIdle()
      assertEquals(1, uriReads)
      assertEquals(AiAssistChat.New, gateway.startedRequests[0].chat)
      assertEquals(listOf("1234567890"), sentPayloads)
      assertTrue(stageDir.listFiles().orEmpty().isEmpty())

      // Domanda 2: contenuto identico -> 1 lettura, stessa impronta SHA-256 -> riusa chat-1 senza reinviare!
      vm.ask(FluidAskAriaRequest("req-c2", "Domanda 2"), AriaRouteContexts.forRoute("documents"))
      advanceUntilIdle()
      assertEquals(2, uriReads)
      assertEquals(AiAssistChat.Existing("chat-1"), gateway.startedRequests[1].chat)
      assertNull(gateway.startedRequests[1].file)
      assertTrue(stageDir.listFiles().orEmpty().isEmpty())

      // Domanda 3: il provider restituisce versione B (stessi 10 byte, contenuto diverso) -> nuova chat con versione B!
      vm.ask(FluidAskAriaRequest("req-c3", "Domanda 3"), AriaRouteContexts.forRoute("documents"))
      advanceUntilIdle()
      assertEquals(3, uriReads)
      assertEquals(AiAssistChat.New, gateway.startedRequests[2].chat)
      assertEquals(listOf("1234567890", "123456789X"), sentPayloads)
      assertTrue(stageDir.listFiles().orEmpty().isEmpty())
    } finally {
      stageDir.deleteRecursively()
    }
  }

  @Test fun askWhilePreparingAttachmentAwaitsFileAndNeverLeaksPage() = runTest {
    val fileCaps = AiAssistFileCapabilities(
      consent = AiAssistConsentState.Allowed,
      open = true,
      original = AiAssistFileCapabilities.Original(
        types = listOf(AiAssistFileCapabilities.OriginalType("application/pdf", pages = 40)),
      ),
    )
    val loadGate = CompletableDeferred<AriaAttachedFile?>()
    val gateway = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      onStart = { AiAssistStart.Started(AiAssistTicket("s-prep", "r-prep", "c-prep")) },
      onObserve = { flowOf(AiAssistProgress(text = "Allegato letto.", done = true, chatId = "c-prep")) },
    )
    val vm = createVm(gateway)
    advanceUntilIdle()

    // Caso 1: `prepareAttachment` e' ancora in corso mentre l'utente invia la domanda.
    vm.prepareAttachment { loadGate.await() }
    assertTrue(vm.isPreparingAttachment.value)

    vm.ask(FluidAskAriaRequest("req-race", "Riassumi"), AriaRouteContexts.forRoute("grades"))
    assertEquals("req-race", vm.activeRequestId.value)
    advanceUntilIdle()
    // Non deve aver inviato la pagina al posto del file!
    assertTrue(gateway.requests.isEmpty())
    assertTrue(gateway.startedRequests.isEmpty())

    loadGate.complete(
      AriaAttachedFile(
        name = "pagella.pdf", mimeType = "application/pdf", sizeBytes = 100L,
        identity = "doc-race", revision = "r1",
        openSource = { AiAssistFileSource.bytes(byteArrayOf(1, 2, 3)) },
      ),
    )
    advanceUntilIdle()
    assertFalse(vm.isPreparingAttachment.value)
    assertTrue(gateway.requests.isEmpty())
    assertEquals(1, gateway.startedRequests.size)
    assertNull(gateway.startedRequests[0].page)
    assertEquals(FluidAriaState.Done, vm.turn.value?.state)

    // Caso 2: `prepareAttachment` fallisce (file illeggibile) mentre l'utente ha gia' inviato ->
    // mostra errore e NON invia mai la pagina del registro al posto del file!
    val failGate = CompletableDeferred<AriaAttachedFile?>()
    vm.prepareAttachment { failGate.await() }
    vm.ask(FluidAskAriaRequest("req-race-fail", "Leggi"), AriaRouteContexts.forRoute("grades"))
    failGate.complete(null)
    advanceUntilIdle()
    assertTrue(gateway.requests.isEmpty())
    assertEquals(1, gateway.startedRequests.size)
    assertEquals(FluidAriaState.Error, vm.turn.value?.state)
    assertFalse(vm.turn.value?.retryable == true)

    // Caso 3: `prepareAttachment` e' gia' fallita prima che l'utente invii la domanda ->
    // finche' l'avviso non viene ignorato esplicitamente, `ask()` NON manda la pagina al posto del file!
    val gatewayAfterFail = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      onAsk = { flowOf(AiAssistProgress(text = "Pagina letta.", done = true)) },
    )
    val vmAfterFail = createVm(gatewayAfterFail)
    advanceUntilIdle()
    vmAfterFail.prepareAttachment { null }
    advanceUntilIdle()
    assertFalse(vmAfterFail.isPreparingAttachment.value)
    assertNotNull(vmAfterFail.attachmentNotice.value)
    assertTrue(vmAfterFail.includePage.value)

    vmAfterFail.ask(FluidAskAriaRequest("req-after-fail", "Riassumi"), AriaRouteContexts.forRoute("grades"))
    advanceUntilIdle()
    assertTrue(gatewayAfterFail.requests.isEmpty())
    assertTrue(gatewayAfterFail.startedRequests.isEmpty())
    assertEquals(FluidAriaState.Error, vmAfterFail.turn.value?.state)
    assertFalse(vmAfterFail.turn.value?.retryable == true)

    // Solo dopo aver ignorato esplicitamente l'avviso, la domanda sulla pagina parte normalmente.
    vmAfterFail.clearAttachmentNotice()
    vmAfterFail.ask(FluidAskAriaRequest("req-page-ok", "Media?"), AriaRouteContexts.forRoute("grades"))
    advanceUntilIdle()
    assertEquals(1, gatewayAfterFail.requests.size)
    assertNotNull(gatewayAfterFail.requests[0].page)
    assertEquals(FluidAriaState.Done, vmAfterFail.turn.value?.state)
  }

  @Test fun cancellingDuringSnapshotOrSourceIoDispatchReleasesStagedTempFile() = runTest {
    val stageDir = java.nio.file.Files.createTempDirectory("aria-stage-cancel-test").toFile()
    try {
      val fileCaps = AiAssistFileCapabilities(
        consent = AiAssistConsentState.Allowed,
        open = true,
        original = AiAssistFileCapabilities.Original(
          types = listOf(AiAssistFileCapabilities.OriginalType("application/pdf", pages = 40)),
        ),
      )
      val payload = "%PDF-1.4\nbody".toByteArray(Charsets.UTF_8)

      // Scenario A: «Ferma» annulla `askJob` subito dopo la creazione dello snapshot su `ioDispatcher`,
      // prima che `withContext` consegni il risultato al chiamante -> temp file rimosso senza leak!
      val gatewayA = FakeGateway(
        status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      )
      val vmA = createVm(gatewayA)
      advanceUntilIdle()
      vmA.attachFile(
        AriaAttachedFile(
          name = "a.pdf",
          mimeType = "application/pdf",
          sizeBytes = payload.size.toLong(),
          identity = "uri:cancel-snap",
          revision = "pending",
          openSource = { AiAssistFileSource.bytes(payload) },
          prepareSnapshot = {
            val snap = requireNotNull(
              stageStreamSnapshot({ payload.inputStream() }, stageDir, "a.pdf", "application/pdf"),
            )
            assertEquals(1, stageDir.listFiles().orEmpty().size)
            vmA.stop()
            snap
          },
        ),
      )
      vmA.ask(FluidAskAriaRequest("req-cancel-snap", "Leggi"), AriaRouteContexts.forRoute("documents"))
      advanceUntilIdle()
      assertTrue(gatewayA.startedRequests.isEmpty())
      assertTrue(stageDir.listFiles().orEmpty().isEmpty())

      // Scenario B: cambio studente annulla `askJob` subito dopo che `openSource()` ha acquisito il
      // secondo riferimento sullo snapshot su `ioDispatcher`, prima del rientro da `withContext` ->
      // entrambi i riferimenti vengono rilasciati e il temp file viene rimosso!
      val gatewayB = FakeGateway(
        status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      )
      val vmB = createVm(gatewayB)
      advanceUntilIdle()
      vmB.attachFile(
        AriaAttachedFile(
          name = "b.pdf",
          mimeType = "application/pdf",
          sizeBytes = payload.size.toLong(),
          identity = "uri:cancel-src",
          revision = "pending",
          openSource = { AiAssistFileSource.bytes(payload) },
          prepareSnapshot = {
            val base = requireNotNull(
              stageStreamSnapshot({ payload.inputStream() }, stageDir, "b.pdf", "application/pdf"),
            )
            assertEquals(1, stageDir.listFiles().orEmpty().size)
            base.copy(
              openSource = {
                val src = requireNotNull(base.openSource())
                authEpoch = 2L
                sessionFlow.value = UserSession("tok2", "student-2", "user-2", StudentProfile(id = "student-2"))
                src
              },
            )
          },
        ),
      )
      vmB.ask(FluidAskAriaRequest("req-cancel-src", "Leggi"), AriaRouteContexts.forRoute("documents"))
      advanceUntilIdle()
      assertTrue(gatewayB.startedRequests.isEmpty())
      assertTrue(stageDir.listFiles().orEmpty().isEmpty())

      // Scenario C: distruzione del ViewModel (`ViewModelStore.clear()`) DOPO che `withContext` ha gia'
      // restituito `aiFile` e `startDeferred` e' stato accodato, MA PRIMA che il suo corpo esegua
      // `gateway.start`: il blocco `catch` + `invokeOnCompletion` chiudono la sorgente e rimuovono il temp file!
      var pauseNextIoDispatch = false
      val pausedIoTasks = ArrayDeque<Runnable>()
      val controlledIo = object : kotlinx.coroutines.CoroutineDispatcher() {
        override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) {
          if (pauseNextIoDispatch) {
            pausedIoTasks.addLast(block)
          } else {
            dispatcher.dispatch(context, block)
          }
        }
      }
      val gatewayC = FakeGateway(
        status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      )
      val vmC = AriaViewModel(gatewayC, executor, authRepository, AiAssistFileChats.inMemory(), ioDispatcher = controlledIo)
      val storeC = androidx.lifecycle.ViewModelStore()
      val putMethod = androidx.lifecycle.ViewModelStore::class.java
        .getDeclaredMethod("put", String::class.java, androidx.lifecycle.ViewModel::class.java)
        .apply { isAccessible = true }
      putMethod.invoke(storeC, "aria-test-c", vmC)
      advanceUntilIdle()
      vmC.attachFile(
        AriaAttachedFile(
          name = "c.pdf",
          mimeType = "application/pdf",
          sizeBytes = payload.size.toLong(),
          identity = "uri:cancel-before-start-body",
          revision = "pending",
          openSource = { AiAssistFileSource.bytes(payload) },
          prepareSnapshot = {
            val base = requireNotNull(
              stageStreamSnapshot({ payload.inputStream() }, stageDir, "c.pdf", "application/pdf"),
            )
            base.copy(
              openSource = {
                val src = requireNotNull(base.openSource())
                // Il prossimo dispatch su `controlledIo` sara' il corpo di `startDeferred`: mettiamolo in pausa!
                pauseNextIoDispatch = true
                src
              },
            )
          },
        ),
      )
      vmC.ask(FluidAskAriaRequest("req-cancel-clear", "Leggi"), AriaRouteContexts.forRoute("documents"))
      advanceUntilIdle()
      // `withContext(openSource)` e' gia' rientrato, `startDeferred` e' in coda (1 task in pausa) e il temp file e' vivo!
      assertEquals(1, pausedIoTasks.size)
      assertTrue(gatewayC.startedRequests.isEmpty())
      assertEquals(1, stageDir.listFiles().orEmpty().size)

      // Distrugge il ViewModel PRIMA che `startDeferred` esegua il proprio corpo -> temp file pulito, 0 chiamate al gateway!
      storeC.clear()
      pauseNextIoDispatch = false
      while (pausedIoTasks.isNotEmpty()) {
        dispatcher.dispatch(kotlin.coroutines.EmptyCoroutineContext, pausedIoTasks.removeFirst())
      }
      advanceUntilIdle()
      assertTrue(gatewayC.startedRequests.isEmpty())
      assertTrue(stageDir.listFiles().orEmpty().isEmpty())

      // Scenario D: `ViewModelStore.clear()` distrugge `viewModelScope` MENTRE PampAI sta accettando
      // `gateway.start(request)` -> il recupero su `cleanupScope` chiama comunque `gateway.cancel(lateTicket)`
      // e chiude/rimuove il file temporaneo senza leak!
      val lateTicket = AiAssistTicket("send-late-clear", "req-late-clear", "chat-late-clear")
      val startGate = CompletableDeferred<AiAssistStart>()
      var capturedSource: AiAssistFileSource? = null
      val gatewayD = object : AriaBridgeGateway by FakeGateway(
        status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      ) {
        val started = mutableListOf<AiAssistRequest>()
        val cancelled = mutableListOf<AiAssistTicket>()
        override suspend fun start(request: AiAssistRequest): AiAssistStart {
          started += request
          capturedSource = request.file?.source
          return startGate.await()
        }
        override suspend fun cancel(ticket: AiAssistTicket): Boolean {
          cancelled += ticket
          capturedSource?.close()
          return true
        }
      }
      val vmD = createVm(gatewayD)
      val storeD = androidx.lifecycle.ViewModelStore()
      putMethod.invoke(storeD, "aria-test-d", vmD)
      advanceUntilIdle()
      vmD.attachFile(
        AriaAttachedFile(
          name = "d.pdf",
          mimeType = "application/pdf",
          sizeBytes = payload.size.toLong(),
          identity = "uri:cancel-inflight-start",
          revision = "pending",
          openSource = { AiAssistFileSource.bytes(payload) },
          prepareSnapshot = {
            stageStreamSnapshot({ payload.inputStream() }, stageDir, "d.pdf", "application/pdf")
          },
        ),
      )
      vmD.ask(FluidAskAriaRequest("req-cancel-inflight", "Leggi"), AriaRouteContexts.forRoute("documents"))
      advanceUntilIdle()
      assertEquals(1, gatewayD.started.size)
      assertEquals(1, stageDir.listFiles().orEmpty().size)

      // Distrugge il ViewModel prima che PampAI restituisca `Started(lateTicket)`!
      storeD.clear()
      advanceUntilIdle()
      startGate.complete(AiAssistStart.Started(lateTicket))
      advanceUntilIdle()
      assertEquals(listOf(lateTicket), gatewayD.cancelled)
      assertTrue(stageDir.listFiles().orEmpty().isEmpty())

      // Scenario E: durante `observe()`, `ViewModelStore.clear()` su dispatcher immediato (come `Main.immediate`)
      // chiude `viewModelScope` prima di `onCleared()`: il `catch` in `executeFileAsk` cancella comunque il ticket
      // esattamente una volta su `cleanupScope` senza lasciarlo orfano in PampAI!
      val immediateDispatcher = kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)
      Dispatchers.setMain(immediateDispatcher)
      try {
        val observeTicket = AiAssistTicket("send-obs-clear", "req-obs-clear", "chat-obs-clear")
        val holdObserve = CompletableDeferred<Unit>()
        val gatewayE = FakeGateway(
          status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
          onStart = { AiAssistStart.Started(observeTicket) },
          onObserve = {
            flow {
              emit(AiAssistProgress(text = "Streaming…", done = false, chatId = "chat-obs-clear"))
              holdObserve.await()
            }
          },
        )
        val vmE = AriaViewModel(
          gatewayE,
          executor,
          authRepository,
          AiAssistFileChats.inMemory(),
          ioDispatcher = immediateDispatcher,
        )
        val storeE = androidx.lifecycle.ViewModelStore()
        putMethod.invoke(storeE, "aria-test-e", vmE)
        vmE.attachFile(
          AriaAttachedFile(
            name = "e.pdf",
            mimeType = "application/pdf",
            sizeBytes = payload.size.toLong(),
            identity = "uri:cancel-during-observe",
            revision = "r1",
            openSource = { AiAssistFileSource.bytes(payload) },
          ),
        )
        vmE.ask(FluidAskAriaRequest("req-obs-clear", "Leggi"), AriaRouteContexts.forRoute("documents"))
        assertEquals(FluidAriaState.Answering, vmE.turn.value?.state)

        storeE.clear()
        assertEquals(listOf(observeTicket), gatewayE.cancelledTickets)
      } finally {
        Dispatchers.setMain(dispatcher)
      }

      // Scenario F: il logout cambia `authenticationEpoch` prima che il collector della sessione giri
      // su Main mentre `gateway.start` restituisce un ticket tardivo -> `gateway.cancel` viene chiamato
      // esattamente UNA volta (mai doppio cancel)!
      val logoutTicket = AiAssistTicket("send-logout-once", "req-logout-once", "chat-logout-once")
      val gatewayF = FakeGateway(
        status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
        onStart = {
          authEpoch = 99L
          AiAssistStart.Started(logoutTicket)
        },
      )
      val vmF = createVm(gatewayF)
      advanceUntilIdle()
      vmF.attachFile(
        AriaAttachedFile(
          name = "f.pdf",
          mimeType = "application/pdf",
          sizeBytes = payload.size.toLong(),
          identity = "uri:logout-once",
          revision = "r1",
          openSource = { AiAssistFileSource.bytes(payload) },
        ),
      )
      vmF.ask(FluidAskAriaRequest("req-logout-once", "Leggi"), AriaRouteContexts.forRoute("documents"))
      advanceUntilIdle()
      assertEquals(listOf(logoutTicket), gatewayF.cancelledTickets)

      // Scenario G: `authEpoch` cambia mentre l'allegato viene aperto e fallisce localmente ->
      // nessun turno d'errore della sessione precedente deve comparire in UI!
      authEpoch = 100L
      val gatewayG = FakeGateway(
        status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      )
      val vmG = createVm(gatewayG)
      advanceUntilIdle()
      vmG.attachFile(
        AriaAttachedFile(
          name = "g.pdf",
          mimeType = "application/pdf",
          sizeBytes = payload.size.toLong(),
          identity = "uri:logout-local-refusal",
          revision = "r1",
          openSource = {
            authEpoch = 101L
            null
          },
        ),
      )
      vmG.ask(FluidAskAriaRequest("req-logout-local", "Leggi"), AriaRouteContexts.forRoute("documents"))
      advanceUntilIdle()
      assertNull(vmG.turn.value)
    } finally {
      stageDir.deleteRecursively()
    }
  }

  @Test fun newAskWhileStreamingFileTicketCancelsPreviousTicketImmediately() = runTest {
    val fileCaps = AiAssistFileCapabilities(
      consent = AiAssistConsentState.Allowed,
      open = true,
      original = AiAssistFileCapabilities.Original(
        types = listOf(AiAssistFileCapabilities.OriginalType("application/pdf", pages = 40)),
      ),
    )
    val ticket1 = AiAssistTicket("send-1", "req-1", "chat-1")
    val ticket2 = AiAssistTicket("send-2", "req-2", "chat-1")
    val holdFirst = CompletableDeferred<Unit>()
    var starts = 0
    val gateway = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      onStart = {
        starts++
        AiAssistStart.Started(if (starts == 1) ticket1 else ticket2)
      },
      onObserve = { ticket ->
        if (ticket.sendId == ticket1.sendId) {
          flow {
            emit(AiAssistProgress(text = "Prima risposta in corso…", done = false))
            holdFirst.await()
          }
        } else {
          flowOf(AiAssistProgress(text = "Seconda risposta completa.", done = true, chatId = "chat-1"))
        }
      },
    )
    val vm = createVm(gateway)
    advanceUntilIdle()
    vm.attachFile(
      AriaAttachedFile(
        name = "circolare.pdf", mimeType = "application/pdf", sizeBytes = 1000L,
        identity = "doc-cancel", revision = "r1",
        openSource = { AiAssistFileSource.bytes(byteArrayOf(1, 2, 3)) },
      ),
    )

    vm.ask(FluidAskAriaRequest("req-1", "Prima domanda"), AriaRouteContexts.forRoute("documents"))
    advanceUntilIdle()
    assertEquals(FluidAriaState.Answering, vm.turn.value?.state)

    // L'utente invia subito una nuova domanda mentre ticket1 e' ancora in streaming!
    vm.ask(FluidAskAriaRequest("req-2", "Seconda domanda"), AriaRouteContexts.forRoute("documents"))
    advanceUntilIdle()

    // ticket1 DEVE essere stato annullato su PampAI con gateway.cancel(ticket1)!
    assertEquals(listOf(ticket1), gateway.cancelledTickets)
    assertEquals("req-2", vm.turn.value?.id)
    assertEquals(FluidAriaState.Done, vm.turn.value?.state)
  }

  @Test fun unavailableStatesFollowF911NamingAndInstallHintFallback() = runTest {
    val gateway = FakeGateway(
      status = AiAssistStatus(ready = false, error = AiAssistError(AiAssistError.NotInstalled)),
      install = null,
      open = null,
    )
    val vm = createVm(gateway)
    advanceUntilIdle()

    val missing = requireNotNull(vm.unavailableFor(vm.status.value))
    // W5-B (05_aria.png): frase concisa + verbo breve, «PampAI» una volta sola.
    assertEquals("Per usare Aria, installa PampAI", missing.note)
    assertEquals("Installa", missing.actionLabel)

    val outdated = requireNotNull(
      vm.unavailableFor(AiAssistStatus(ready = false, error = AiAssistError(AiAssistError.NeedsUpdate))),
    )
    assertEquals("Per usare Aria, aggiorna PampAI", outdated.note)
    assertEquals("Aggiorna", outdated.actionLabel)

    vm.effects.test {
      vm.triggerUnavailableAction(AiAssistEntry.ActionInstall)
      advanceUntilIdle()
      val hint = awaitItem() as AriaUiEffect.ShowInstallHint
      assertEquals(AiAssistTexts.installHint("it"), hint.message)
      cancelAndIgnoreRemainingEvents()
    }

    val denied = requireNotNull(
      vm.unavailableFor(AiAssistStatus(ready = false, error = AiAssistError(AiAssistError.NotAuthorized))),
    )
    assertEquals("Aria non è autorizzata per quest'app", denied.note)
    assertNull(denied.actionLabel)
    assertNull(denied.onAction)
  }

  @Test fun viewerCustomTextExtractorPassesPageCountAndExtractsUtf8ForTextPlan() = runTest {
    val fileCaps = AiAssistFileCapabilities(
      consent = AiAssistConsentState.Allowed,
      open = true,
      text = AiAssistFileCapabilities.Text(maxBytes = 20_000L, chars = 5_000),
    )
    var receivedForm: String? = null
    var receivedText: String? = null
    val gateway = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      onStart = { req ->
        receivedForm = req.file?.form
        receivedText = req.file?.source?.open()?.use { it.readBytes().decodeToString() }
        AiAssistStart.Started(AiAssistTicket("send-docx", "req-docx", "chat-docx"))
      },
      onObserve = {
        flowOf(AiAssistProgress(text = "Riassunto pronto.", done = true, chatId = "chat-docx"))
      },
    )
    val vm = createVm(gateway)
    advanceUntilIdle()

    var extractorMaxChars = 0
    vm.attachFile(
      AriaAttachedFile(
        name = "relazione.docx",
        mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        sizeBytes = 12_345L,
        identity = "viewer:docx-1",
        revision = "r1",
        pageCount = 4,
        openSource = { AiAssistFileSource.bytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04)) },
        extractText = { _, _, maxChars, _, _ ->
          extractorMaxChars = maxChars
          AriaTextExtractionResult.Ready(
            AiAssistFileSource.bytes("Testo estratto da relazione.docx".toByteArray(Charsets.UTF_8)),
          )
        },
      ),
    )

    vm.ask(
      request = FluidAskAriaRequest("req-docx", "Riassumi"),
      pageContext = null,
      requireAttachment = true,
    )
    advanceUntilIdle()

    assertEquals(AiAssistFileForm.Text, receivedForm)
    assertEquals("Testo estratto da relazione.docx", receivedText)
    assertEquals(5_000, extractorMaxChars)
    assertEquals(FluidAriaState.Done, vm.turn.value?.state)
  }

  @Test fun fixedAttachmentModeNeverFallsBackToPageEvenAfterCloseOrNewChat() = runTest {
    val gateway = FakeGateway(
      status = AiAssistStatus(
        ready = true,
        hostPackage = "dev.pampa.pampai",
        files = AiAssistFileCapabilities(
          consent = AiAssistConsentState.Allowed,
          open = true,
          text = AiAssistFileCapabilities.Text(maxBytes = 20_000L, chars = 5_000),
        ),
      ),
    )
    val vm = createVm(gateway)
    advanceUntilIdle()

    vm.rejectAttachedFile(
      AriaAttachmentNotice(message = "Sblocca prima il PDF con la password per chiedere ad Aria."),
    )
    vm.closeOrNewChat(preserveAttachmentNotice = true)
    assertEquals(
      "Sblocca prima il PDF con la password per chiedere ad Aria.",
      vm.attachmentNotice.value?.message,
    )

    vm.ask(
      request = FluidAskAriaRequest("req-locked", "Riassumi"),
      pageContext = AriaRouteContexts.forRoute("documents"),
      requireAttachment = true,
    )
    advanceUntilIdle()

    assertTrue("Non deve mai inviare richieste testo/pagina", gateway.requests.isEmpty())
    assertTrue("Non deve mai avviare ScopeFile", gateway.startedRequests.isEmpty())
    assertEquals(FluidAriaState.Error, vm.turn.value?.state)
    assertEquals(
      "Sblocca prima il PDF con la password per chiedere ad Aria.",
      vm.turn.value?.error,
    )
  }

  @Test fun forceTextOnlyUnlockedPdfHashesExtractedTextSkipsRawCopyAndReusesChat() = runTest {
    val fileCaps = AiAssistFileCapabilities(
      consent = AiAssistConsentState.Allowed,
      open = true,
      original = AiAssistFileCapabilities.Original(
        types = listOf(AiAssistFileCapabilities.OriginalType("application/pdf", pages = 40)),
      ),
      text = AiAssistFileCapabilities.Text(maxBytes = 20_000L, chars = 5_000),
    )
    var snapshotCalls = 0
    var currentExtracted = "Pagella primo quadrimestre: media 8,5"
    var nextChatIndex = 0
    val gateway = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      onStart = { req ->
        val chatId = (req.chat as? AiAssistChat.Existing)?.chatId ?: "chat-unlocked-${++nextChatIndex}"
        AiAssistStart.Started(AiAssistTicket("send-$nextChatIndex-${req.file != null}", "req", chatId))
      },
      onObserve = { ticket ->
        flowOf(AiAssistProgress(text = "Risposta su ${ticket.chatId}", done = true, chatId = ticket.chatId))
      },
    )
    val vm = createVm(gateway)
    advanceUntilIdle()

    vm.attachFile(
      AriaAttachedFile(
        name = "pagella.pdf",
        mimeType = "application/pdf",
        sizeBytes = 500_000L,
        identity = "viewer:pagella",
        revision = "pending",
        pageCount = 2,
        forceTextOnly = true,
        openSource = { AiAssistFileSource.bytes(byteArrayOf(0x25, 0x50, 0x44, 0x46)) },
        prepareSnapshot = {
          snapshotCalls++
          null
        },
        extractText = { _, _, _, _, _ ->
          AriaTextExtractionResult.Ready(
            AiAssistFileSource.bytes(currentExtracted.toByteArray(Charsets.UTF_8)),
          )
        },
      ),
    )

    // Turno 1: deve forzare Text (mai Original cifrato), saltare prepareSnapshot e creare chat 1.
    vm.ask(FluidAskAriaRequest("req-u1", "Qual è la media?"), pageContext = null, requireAttachment = true)
    advanceUntilIdle()
    assertEquals(0, snapshotCalls)
    assertEquals(1, gateway.startedRequests.size)
    assertEquals(AiAssistFileForm.Text, gateway.startedRequests[0].file?.form)
    assertEquals(AiAssistChat.New, gateway.startedRequests[0].chat)

    // Turno 2 sullo stesso contenuto estratto: riprende chat-unlocked-1 senza ri-inviare il file.
    vm.ask(FluidAskAriaRequest("req-u2", "E in fisica?"), pageContext = null, requireAttachment = true)
    advanceUntilIdle()
    assertEquals(2, gateway.startedRequests.size)
    assertEquals(AiAssistChat.Existing("chat-unlocked-1"), gateway.startedRequests[1].chat)
    assertNull(gateway.startedRequests[1].file)

    // Contenuto diverso allo stesso percorso: l'hash UTF-8 cambia -> apre una nuova chat col testo aggiornato!
    currentExtracted = "Pagella secondo quadrimestre: media 9,0"
    vm.ask(FluidAskAriaRequest("req-u3", "Media aggiornata?"), pageContext = null, requireAttachment = true)
    advanceUntilIdle()
    assertEquals(3, gateway.startedRequests.size)
    assertEquals(AiAssistChat.New, gateway.startedRequests[2].chat)
    assertEquals(AiAssistFileForm.Text, gateway.startedRequests[2].file?.form)
  }

  @Test fun viewerLifecycleHandlesLockMidAskFileSwitchLogoutAndRecreationDuringConsent() = runTest {
    val fileCaps = AiAssistFileCapabilities(
      consent = AiAssistConsentState.Allowed,
      open = true,
      original = AiAssistFileCapabilities.Original(
        types = listOf(AiAssistFileCapabilities.OriginalType("application/pdf", pages = 40)),
      ),
      text = AiAssistFileCapabilities.Text(maxBytes = 20_000L, chars = 5_000),
    )

    // 1. PDF bloccato / rifiutato mentre una domanda e' in volo: annulla il ticket, azzera turn e lastQuestion.
    val holdLock = CompletableDeferred<Unit>()
    val lockTicket = AiAssistTicket("send-lock", "req-lock", "chat-lock")
    val gatewayLock = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      onStart = { AiAssistStart.Started(lockTicket) },
      onObserve = {
        flow {
          emit(AiAssistProgress(text = "Leggo…", done = false, chatId = "chat-lock"))
          holdLock.await()
        }
      },
    )
    val vmLock = createVm(gatewayLock)
    advanceUntilIdle()
    vmLock.attachFile(
      AriaAttachedFile(
        name = "doc.pdf", mimeType = "application/pdf", sizeBytes = 100L,
        identity = "viewer:doc", revision = "r1",
        openSource = { AiAssistFileSource.bytes(byteArrayOf(1, 2, 3)) },
      ),
    )
    vmLock.ask(FluidAskAriaRequest("req-lock", "Riassumi"), pageContext = null, requireAttachment = true)
    advanceUntilIdle()
    assertEquals(FluidAriaState.Answering, vmLock.turn.value?.state)

    vmLock.rejectAttachedFile(AriaAttachmentNotice(message = "Sblocca prima il PDF con la password per chiedere ad Aria."))
    advanceUntilIdle()
    assertEquals(listOf(lockTicket), gatewayLock.cancelledTickets)
    assertNull(vmLock.turn.value)
    // `retry()` non deve poter riattivare un `lastQuestion` precedente rimasto in memoria.
    vmLock.retry()
    advanceUntilIdle()
    assertEquals(1, gatewayLock.startedRequests.size)

    // 2. Cambio file mentre una richiesta e' in corso: annulla ticket del file A e invia su file B.
    val holdSwitch = CompletableDeferred<Unit>()
    val ticketA = AiAssistTicket("send-a", "req-a", "chat-a")
    val ticketB = AiAssistTicket("send-b", "req-b", "chat-b")
    val gatewaySwitch = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      onStart = { req ->
        if (req.file?.name == "a.pdf") AiAssistStart.Started(ticketA) else AiAssistStart.Started(ticketB)
      },
      onObserve = { ticket ->
        if (ticket == ticketA) {
          flow {
            emit(AiAssistProgress(text = "Su A…", done = false, chatId = "chat-a"))
            holdSwitch.await()
          }
        } else {
          flowOf(AiAssistProgress(text = "Risposta su B", done = true, chatId = "chat-b"))
        }
      },
    )
    val vmSwitch = createVm(gatewaySwitch)
    advanceUntilIdle()
    vmSwitch.attachFile(
      AriaAttachedFile(
        name = "a.pdf", mimeType = "application/pdf", sizeBytes = 100L,
        identity = "viewer:a", revision = "ra",
        openSource = { AiAssistFileSource.bytes(byteArrayOf(1)) },
      ),
    )
    vmSwitch.ask(FluidAskAriaRequest("req-a", "Domanda A"), pageContext = null, requireAttachment = true)
    advanceUntilIdle()
    // Cambio pagina nel visore verso file B
    vmSwitch.closeOrNewChat()
    vmSwitch.clearAttachedFile()
    vmSwitch.attachFile(
      AriaAttachedFile(
        name = "b.pdf", mimeType = "application/pdf", sizeBytes = 100L,
        identity = "viewer:b", revision = "rb",
        openSource = { AiAssistFileSource.bytes(byteArrayOf(2)) },
      ),
    )
    vmSwitch.ask(FluidAskAriaRequest("req-b", "Domanda B"), pageContext = null, requireAttachment = true)
    advanceUntilIdle()
    assertEquals(listOf(ticketA), gatewaySwitch.cancelledTickets)
    assertEquals("Risposta su B", vmSwitch.turn.value?.answer)

    // 3. Logout durante una domanda nel visore: annulla il ticket, pulisce stato e allegato.
    val holdLogout = CompletableDeferred<Unit>()
    val ticketLogout = AiAssistTicket("send-logout-v", "req-logout-v", "chat-logout-v")
    val gatewayLogout = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      onStart = { AiAssistStart.Started(ticketLogout) },
      onObserve = {
        flow {
          emit(AiAssistProgress(text = "In corso…", done = false))
          holdLogout.await()
        }
      },
    )
    val vmLogout = createVm(gatewayLogout)
    advanceUntilIdle()
    vmLogout.attachFile(
      AriaAttachedFile(
        name = "privato.pdf", mimeType = "application/pdf", sizeBytes = 100L,
        identity = "viewer:privato", revision = "rp",
        openSource = { AiAssistFileSource.bytes(byteArrayOf(9)) },
      ),
    )
    vmLogout.ask(FluidAskAriaRequest("req-logout-v", "Leggi"), pageContext = null, requireAttachment = true)
    advanceUntilIdle()
    sessionFlow.value = null
    advanceUntilIdle()
    assertEquals(listOf(ticketLogout), gatewayLogout.cancelledTickets)
    assertNull(vmLogout.attachedFile.value)
    assertNull(vmLogout.turn.value)

    // Ripristina sessione per scenario 4.
    sessionFlow.value = UserSession("tok2", "student-2", "user-2", StudentProfile(id = "student-2"))
    authEpoch = 2L

    // 4. Ricreazione Activity durante il consenso: attachFile sullo stesso file NON interrompe il consenso
    //    pendente e `onConsentResult(Allowed)` completa regolarmente la domanda.
    var consentGiven = false
    val gatewayConsent = FakeGateway(
      status = AiAssistStatus(
        ready = true,
        hostPackage = "dev.pampa.pampai",
        files = fileCaps.copy(consent = AiAssistConsentState.NotAsked),
      ),
      onCheck = {
        AiAssistStatus(
          ready = true,
          hostPackage = "dev.pampa.pampai",
          files = fileCaps.copy(consent = if (consentGiven) AiAssistConsentState.Allowed else AiAssistConsentState.NotAsked),
        )
      },
      onStart = {
        if (!consentGiven) {
          AiAssistStart.Refused(AiAssistError(AiAssistError.ConsentRequired))
        } else {
          AiAssistStart.Started(AiAssistTicket("send-cons", "req-cons", "chat-cons"))
        }
      },
      onObserve = { flowOf(AiAssistProgress(text = "Ok dopo rotazione", done = true, chatId = "chat-cons")) },
    )
    val vmConsent = createVm(gatewayConsent)
    advanceUntilIdle()
    val fileConsent = AriaAttachedFile(
      name = "consenso.pdf", mimeType = "application/pdf", sizeBytes = 100L,
      identity = "viewer:consenso", revision = "rc",
      openSource = { AiAssistFileSource.bytes(byteArrayOf(7)) },
    )
    vmConsent.attachFile(fileConsent)
    vmConsent.ask(FluidAskAriaRequest("req-cons", "Leggi"), pageContext = null, requireAttachment = true)
    advanceUntilIdle()
    val pendingLaunch = requireNotNull(vmConsent.pendingConsentLaunch.value)
    assertEquals("req-cons", pendingLaunch.requestId)
    vmConsent.consumeConsentLaunch(pendingLaunch.requestId)

    // Simula ricreazione Activity: il visore ri-aggancia lo stesso file senza chiamare closeOrNewChat().
    vmConsent.attachFile(fileConsent)
    consentGiven = true
    vmConsent.onConsentResult(
      requestId = "req-cons",
      answer = AiAssistConsentAnswer(
        app = AiAssistConsentState.Allowed,
        page = AiAssistConsentState.Allowed,
        file = AiAssistConsentState.Allowed,
      ),
    )
    advanceUntilIdle()
    assertEquals(FluidAriaState.Done, vmConsent.turn.value?.state)
    assertEquals("Ok dopo rotazione", vmConsent.turn.value?.answer)
  }

  @Test fun stageLimitExceededUnderTextPlanReportsStageLimitInsteadOfTextLimit() = runTest {
    val fileCaps = AiAssistFileCapabilities(
      consent = AiAssistConsentState.Allowed,
      open = true,
      text = AiAssistFileCapabilities.Text(maxBytes = 2L * 1024 * 1024, chars = 5_000),
    )
    val gateway = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
    )
    val vm = createVm(gateway)
    advanceUntilIdle()

    val stageLimit = 64L * 1024 * 1024
    vm.attachFile(
      AriaAttachedFile(
        name = "enorme.docx",
        mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        sizeBytes = null,
        identity = "viewer:huge",
        revision = "pending",
        openSource = { null },
        prepareSnapshot = {
          AriaFileSnapshot(
            revision = "oversize",
            sizeBytes = stageLimit + 1L,
            openSource = { null },
            exceedsStageLimit = true,
            stageLimitBytes = stageLimit,
          )
        },
      ),
    )
    vm.ask(FluidAskAriaRequest("req-huge", "Riassumi"), pageContext = null, requireAttachment = true)
    advanceUntilIdle()

    assertEquals(FluidAriaState.Error, vm.turn.value?.state)
    assertTrue(
      "Deve riportare 64 MB invece di 2 MB, trovato: ${vm.turn.value?.error}",
      vm.turn.value?.error?.contains("64") == true,
    )
  }

  @Test fun recreationReLockingUnlockedPdfPreservesTurnAndRestoresDraftOnConsent() = runTest {
    val fileCaps = AiAssistFileCapabilities(
      consent = AiAssistConsentState.Allowed,
      open = true,
      text = AiAssistFileCapabilities.Text(maxBytes = 20_000L, chars = 5_000),
    )

    // Caso A: risposta gia' ottenuta su PDF sbloccato -> dopo rotazione il PDF si richiude, ma
    // `detachFilePreservingSession` mantiene visibile la risposta pur bloccando nuovi invii.
    val gatewayDone = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      onStart = { AiAssistStart.Started(AiAssistTicket("send-p1", "req-p1", "chat-p1")) },
      onObserve = { flowOf(AiAssistProgress(text = "Risposta sul PDF protetto.", done = true, chatId = "chat-p1")) },
    )
    val vmDone = createVm(gatewayDone)
    advanceUntilIdle()
    vmDone.attachFile(
      AriaAttachedFile(
        name = "segreto.pdf", mimeType = "application/pdf", sizeBytes = 500L,
        identity = "viewer:segreto", revision = "r1", pageCount = 3, forceTextOnly = true,
        openSource = { null },
        extractText = { _, _, _, _, _ ->
          AriaTextExtractionResult.Ready(AiAssistFileSource.bytes("Contenuto sbloccato".toByteArray()))
        },
      ),
    )
    vmDone.ask(FluidAskAriaRequest("req-p1", "Riassumi"), pageContext = null, requireAttachment = true)
    advanceUntilIdle()
    assertEquals("Risposta sul PDF protetto.", vmDone.turn.value?.answer)

    vmDone.detachFilePreservingSession(
      AriaAttachmentNotice("Sblocca prima il PDF con la password per chiedere ad Aria."),
    )
    assertEquals("Risposta sul PDF protetto.", vmDone.turn.value?.answer)
    assertNull(vmDone.attachedFile.value)

    // Caso A2: errore riprovabile su PDF sbloccato -> dopo rotazione il PDF si richiude;
    // `detachFilePreservingSession` disabilita `retryable` e azzera `lastQuestion` cosi' «Riprova»
    // non puo' mai aggirare il blocco leggendo la cache del vecchio documento PDFium.
    var retryExtractCalls = 0
    val gatewayRetry = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      onStart = { AiAssistStart.Refused(AiAssistError(AiAssistError.Failed)) },
    )
    val vmRetry = createVm(gatewayRetry)
    advanceUntilIdle()
    vmRetry.attachFile(
      AriaAttachedFile(
        name = "segreto-retry.pdf", mimeType = "application/pdf", sizeBytes = 500L,
        identity = "viewer:segreto-retry", revision = "r1", pageCount = 2, forceTextOnly = true,
        openSource = { null },
        extractText = { _, _, _, _, _ ->
          retryExtractCalls++
          AriaTextExtractionResult.Ready(AiAssistFileSource.bytes("Testo in cache PDFium".toByteArray()))
        },
      ),
    )
    vmRetry.ask(FluidAskAriaRequest("req-r1", "Riassumi"), pageContext = null, requireAttachment = true)
    advanceUntilIdle()
    assertEquals(FluidAriaState.Error, vmRetry.turn.value?.state)
    assertEquals(1, retryExtractCalls)

    vmRetry.detachFilePreservingSession(
      AriaAttachmentNotice("Sblocca prima il PDF con la password per chiedere ad Aria."),
    )
    assertEquals(false, vmRetry.turn.value?.retryable)
    vmRetry.retry()
    advanceUntilIdle()
    assertEquals(1, retryExtractCalls)
    assertEquals(1, gatewayRetry.startedRequests.size)

    // Caso B: consenso pendente su PDF sbloccato -> durante il foglio consenso avviene rotazione e
    // il PDF si richiude (`detachFilePreservingSession`). Al ritorno `Allowed` non legge il vecchio
    // documento chiuso, ripristina la bozza e mostra l'avviso di sblocco.
    var extractCalls = 0
    val gatewayConsent = FakeGateway(
      status = AiAssistStatus(
        ready = true,
        hostPackage = "dev.pampa.pampai",
        files = fileCaps.copy(consent = AiAssistConsentState.NotAsked),
      ),
      onCheck = {
        AiAssistStatus(
          ready = true,
          hostPackage = "dev.pampa.pampai",
          files = fileCaps.copy(consent = AiAssistConsentState.Allowed),
        )
      },
      onStart = { AiAssistStart.Refused(AiAssistError(AiAssistError.ConsentRequired)) },
    )
    val vmConsent = createVm(gatewayConsent)
    advanceUntilIdle()
    vmConsent.attachFile(
      AriaAttachedFile(
        name = "segreto.pdf", mimeType = "application/pdf", sizeBytes = 500L,
        identity = "viewer:segreto", revision = "r1", pageCount = 3, forceTextOnly = true,
        openSource = { null },
        extractText = { _, _, _, _, _ ->
          extractCalls++
          AriaTextExtractionResult.Ready(AiAssistFileSource.bytes("Contenuto sbloccato".toByteArray()))
        },
      ),
    )
    vmConsent.ask(FluidAskAriaRequest("req-p2", "Spiega"), pageContext = null, requireAttachment = true)
    advanceUntilIdle()
    assertNotNull(vmConsent.pendingConsentLaunch.value)
    vmConsent.consumeConsentLaunch("req-p2")

    // Rotazione mentre il foglio di consenso e' aperto -> il PDF si richiude.
    vmConsent.detachFilePreservingSession(
      AriaAttachmentNotice("Sblocca prima il PDF con la password per chiedere ad Aria."),
    )
    val callsBeforeConsent = extractCalls
    vmConsent.onConsentResult(
      requestId = "req-p2",
      answer = AiAssistConsentAnswer(
        app = AiAssistConsentState.Allowed,
        page = AiAssistConsentState.Allowed,
        file = AiAssistConsentState.Allowed,
      ),
    )
    advanceUntilIdle()
    assertEquals(callsBeforeConsent, extractCalls)
    assertNull(vmConsent.turn.value)
    assertEquals(PendingAriaRelease("req-p2", restoreDraft = true), vmConsent.pendingRelease.value)
    assertEquals(
      "Sblocca prima il PDF con la password per chiedere ad Aria.",
      vmConsent.attachmentNotice.value?.message,
    )
  }

  @Test fun fileNeedsTextFallbackRecomputesPageRangeUsingTextCap() = runTest {
    val fileCaps = AiAssistFileCapabilities(
      consent = AiAssistConsentState.Allowed,
      open = true,
      original = AiAssistFileCapabilities.Original(
        types = listOf(AiAssistFileCapabilities.OriginalType("application/pdf", pages = 200)),
      ),
      text = AiAssistFileCapabilities.Text(maxBytes = 100_000L, chars = 50_000, pages = 40),
    )
    val fileChats = AiAssistFileChats.inMemory()
    fileChats.remember("student-1|viewer:lungo", "rev-lungo", "chat-esistente")
    var extractedPages: dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPageRange? = null
    val gateway = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      onStart = { req ->
        if (req.file == null) {
          AiAssistStart.Refused(AiAssistError(AiAssistError.FileNeedsText))
        } else {
          AiAssistStart.Started(AiAssistTicket("send-text-fallback", "req-tf", "chat-esistente"))
        }
      },
      onObserve = {
        flowOf(AiAssistProgress(text = "Estratto entro il tetto testo.", done = true, chatId = "chat-esistente"))
      },
    )
    val vm = createVm(gateway, fileChats)
    advanceUntilIdle()
    vm.attachFile(
      AriaAttachedFile(
        name = "manuale.pdf",
        mimeType = "application/pdf",
        sizeBytes = 500_000L,
        identity = "viewer:lungo",
        revision = "rev-lungo",
        pageCount = 150,
        openSource = { AiAssistFileSource.bytes(byteArrayOf(1, 2, 3)) },
        extractText = { _, _, _, _, pages ->
          extractedPages = pages
          AriaTextExtractionResult.Ready(AiAssistFileSource.bytes("Testo pagine 1-40".toByteArray()))
        },
      ),
    )

    vm.ask(FluidAskAriaRequest("req-tf", "Riassumi"), pageContext = null, requireAttachment = true)
    advanceUntilIdle()

    assertEquals(2, gateway.startedRequests.size)
    val resendFile = requireNotNull(gateway.startedRequests[1].file)
    assertEquals(AiAssistFileForm.Text, resendFile.form)
    assertEquals(
      dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPageRange(1, 40, of = 150),
      resendFile.pages,
    )
    assertEquals(
      dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPageRange(1, 40, of = 150),
      extractedPages,
    )
    assertEquals(FluidAriaState.Done, vm.turn.value?.state)
  }

  @Test fun lateTimeoutAfterDetachFilePreservingSessionNeverShowsDeadRetryButton() = runTest {
    val fileCaps = AiAssistFileCapabilities(
      consent = AiAssistConsentState.Allowed,
      open = true,
      original = AiAssistFileCapabilities.Original(
        types = listOf(AiAssistFileCapabilities.OriginalType("application/pdf", pages = 20)),
      ),
      text = AiAssistFileCapabilities.Text(maxBytes = 100_000L, chars = 50_000, pages = 20),
    )
    val failLate = CompletableDeferred<Unit>()
    val gateway = FakeGateway(
      status = AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai", files = fileCaps),
      onStart = { AiAssistStart.Started(AiAssistTicket("send-rot-timeout", "req-rt", "chat-rt")) },
      onObserve = {
        flow {
          emit(AiAssistProgress(text = "Analizzo il PDF…", done = false, chatId = "chat-rt"))
          failLate.await()
          emit(
            AiAssistProgress(
              error = AiAssistError(AiAssistError.Timeout),
              chatId = "chat-rt",
            ),
          )
        }
      },
    )
    val vm = createVm(gateway)
    advanceUntilIdle()
    vm.attachFile(
      AriaAttachedFile(
        name = "protetto.pdf",
        mimeType = "application/pdf",
        sizeBytes = 500L,
        identity = "viewer:protetto",
        revision = "r1",
        pageCount = 2,
        forceTextOnly = true,
        openSource = { null },
        extractText = { _, _, _, _, _ ->
          AriaTextExtractionResult.Ready(AiAssistFileSource.bytes("Testo sbloccato".toByteArray()))
        },
      ),
    )

    vm.ask(FluidAskAriaRequest("req-rt", "Riassumi"), pageContext = null, requireAttachment = true)
    advanceUntilIdle()
    assertEquals(FluidAriaState.Answering, vm.turn.value?.state)

    // Rotazione mentre lo streaming e' in corso: il PDF protetto si richiude e azzera `lastQuestion`.
    vm.detachFilePreservingSession(
      AriaAttachmentNotice("Sblocca prima il PDF con la password per chiedere ad Aria."),
    )
    assertNull(vm.attachedFile.value)

    // Arriva un errore tardivo normalmente ritentabile (`Timeout`): non deve riaccendere «Riprova».
    failLate.complete(Unit)
    advanceUntilIdle()

    assertEquals(FluidAriaState.Error, vm.turn.value?.state)
    assertEquals(false, vm.turn.value?.retryable)

    // Anche invocando `retry()` non deve ripartire nessuna richiesta.
    vm.retry()
    advanceUntilIdle()
    assertEquals(1, gateway.startedRequests.size)
  }
}
