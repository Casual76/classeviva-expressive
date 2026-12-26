package dev.antigravity.classevivaexpressive.feature.communications

import dev.antigravity.classevivaexpressive.core.designsystem.theme.PickedAttachment
import kotlinx.coroutines.flow.emptyFlow
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardReply
import app.cash.turbine.test
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaRepository
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.NoteDetail
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardAction
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardActionType
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import dev.antigravity.fluidengine.ui.theme.FluidTone

@OptIn(ExperimentalCoroutinesApi::class)
class CommunicationsViewModelTest {

  private val testDispatcher = UnconfinedTestDispatcher(TestCoroutineScheduler())
  private val communicationsRepository = mockk<CommunicationsRepository>(relaxed = true)
  private val dashboardRepository = mockk<DashboardRepository>(relaxed = true)
  private val agendaRepository = mockk<AgendaRepository>(relaxed = true)

  @Before fun setUp() {
    Dispatchers.setMain(testDispatcher)
    every { dashboardRepository.observeSyncStatus() } returns flowOf(SyncStatus())
    every { dashboardRepository.latestDashboard() } returns null
  }
  @After fun tearDown() { Dispatchers.resetMain() }

  private fun buildViewModel() = boardViewModel(communicationsRepository, dashboardRepository, agendaRepository)

  @Test
  fun aPageThatOpensStartsFromTheLastKnownSync() {
    stubBase()
    val last = SyncStatus(state = SyncState.PARTIAL, lastSuccessfulSyncEpochMillis = 1_797_500_000_000)
    every { dashboardRepository.latestDashboard() } returns DashboardSnapshot(syncStatus = last)
    every { dashboardRepository.observeSyncStatus() } returns emptyFlow()

    assertEquals(last, buildViewModel().state.value.syncStatus)
  }

  /** La pagina mostra solo il segno nella barra: per quello la Home non si calcola. */
  @Test
  fun theSyncStatusArrivesWithoutComputingTheHome() = runTest {
    stubBase()
    val running = SyncStatus(state = SyncState.SYNCING, message = "Sincronizzazione in corso")
    every { dashboardRepository.observeSyncStatus() } returns flowOf(running)

    buildViewModel().state.test {
      assertEquals(running, awaitItem().syncStatus)
      cancelAndIgnoreRemainingEvents()
    }
    verify(exactly = 0) { dashboardRepository.observeDashboard() }
  }

  private fun stubBase() {
    every { communicationsRepository.observeCommunications() } returns flowOf(emptyList())
    every { communicationsRepository.observeNotes() } returns flowOf(emptyList())
  }

  private fun buildCommunication(id: String = "c1") = Communication(
    id = id, pubId = id, evtCode = "CIR", title = "Circolare $id",
    contentPreview = "Preview", sender = "Scuola", date = "2026-03-20", read = false,
    capabilityState = CapabilityState(),
  )

  private fun buildDetail(comm: Communication = buildCommunication()) = CommunicationDetail(
    communication = comm, content = "Contenuto della comunicazione",
  )

  // ─── Caricamento comunicazioni ────────────────────────────────────────────

  @Test
  fun communicationsFromRepository_areExposedInState() = runTest {
    val comm = buildCommunication()
    every { communicationsRepository.observeCommunications() } returns flowOf(listOf(comm))
    every { communicationsRepository.observeNotes() } returns flowOf(emptyList())

    val vm = buildViewModel()

    vm.state.test {
      val state = awaitItem()
      assertEquals(1, state.communications.size)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun notesFromRepository_areExposedInState() = runTest {
    val note = Note(id = "n1", categoryCode = "NTWN", categoryLabel = "Richiamo", title = "Richiamo", contentPreview = "Nota", date = "2026-03-20", author = "Prof", read = false, severity = "warning")
    every { communicationsRepository.observeCommunications() } returns flowOf(emptyList())
    every { communicationsRepository.observeNotes() } returns flowOf(listOf(note))

    val vm = buildViewModel()

    vm.state.test {
      val state = awaitItem()
      assertEquals(1, state.notes.size)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun openNote_setsSelectedNoteInState() = runTest {
    stubBase()
    val note = Note(
      id = "n1",
      categoryCode = "NTWN",
      categoryLabel = "Richiamo",
      title = "Richiamo",
      contentPreview = "Nota breve",
      date = "2026-03-20",
      author = "Prof",
      read = false,
      severity = "warning",
    )
    coEvery { communicationsRepository.getNoteDetail("n1", "NTWN") } returns Result.success(
      NoteDetail(note = note, content = "Dettaglio della nota"),
    )

    val vm = buildViewModel()

    vm.state.test {
      awaitItem()
      vm.openNote("n1", "NTWN")
      val updated = awaitItem()
      assertNotNull(updated.selectedNote)
      assertEquals("Dettaglio della nota", updated.selectedNote?.content)
      cancelAndIgnoreRemainingEvents()
    }
  }

  // ─── Apertura dettaglio comunicazione ─────────────────────────────────────

  @Test
  fun openCommunication_detailFollowsReadStateOfTheList() = runTest {
    // Aprirla la segna letta: l'elenco lo sa, il dettaglio preso all'apertura no.
    val listed = MutableStateFlow(listOf(buildCommunication()))
    every { communicationsRepository.observeCommunications() } returns listed
    every { communicationsRepository.observeNotes() } returns flowOf(emptyList())
    coEvery { communicationsRepository.getCommunicationDetail("c1", "CIR") } returns
      Result.success(buildDetail(buildCommunication()))

    val vm = buildViewModel()

    vm.state.test {
      awaitItem()
      vm.openCommunication("c1", "CIR")
      assertEquals(false, expectMostRecentItem().selectedCommunication?.communication?.read)
      listed.value = listOf(buildCommunication().copy(read = true))
      assertEquals(true, awaitItem().selectedCommunication?.communication?.read)
      cancelAndIgnoreRemainingEvents()
    }
  }


  @Test
  fun openCommunication_detailFollowsAnAnswerGivenElsewhere_andWaitsForTheRealRead() = runTest {
    // Una firma data dallo scorrimento sulla riga (o da Aria) mentre il dettaglio e' aperto.
    val open = buildCommunication().copy(needsAck = true, read = true, signReply = NoticeboardReply.PENDING)
    val listed = MutableStateFlow(listOf(open))
    every { communicationsRepository.observeCommunications() } returns listed
    every { communicationsRepository.observeNotes() } returns flowOf(emptyList())
    val reading = CompletableDeferred<Result<CommunicationDetail>>()
    coEvery { communicationsRepository.getCommunicationDetail("c1", "CIR") } coAnswers { reading.await() }

    val vm = buildViewModel()

    vm.state.test {
      awaitItem()
      vm.openCommunication("c1", "CIR")
      // Finche' la lettura vera non arriva, le risposte aspettano.
      assertEquals(true, expectMostRecentItem().isLoadingDetail)
      reading.complete(Result.success(buildDetail(open)))
      var state = awaitItem()
      while (state.isLoadingDetail) state = awaitItem()
      assertEquals(NoticeboardReply.PENDING, state.selectedCommunication?.communication?.signReply)

      listed.value = listOf(open.copy(signReply = NoticeboardReply.YES))
      state = awaitItem()
      while (state.selectedCommunication?.communication?.signReply != NoticeboardReply.YES) state = awaitItem()
      assertEquals(NoticeboardReply.YES, state.selectedCommunication?.communication?.signReply)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun swipeNeverOverwritesASignatureRefusedOnAnotherDevice() = runTest {
    stubBase()
    val pending = buildCommunication().copy(needsAck = true, signReply = NoticeboardReply.PENDING)
    every { communicationsRepository.observeCommunications() } returns flowOf(listOf(pending))
    val refused = buildDetail(pending.copy(signReply = NoticeboardReply.NO))
    coEvery { communicationsRepository.getCommunicationDetail("c1", "CIR") } returns Result.success(refused)
    coEvery { communicationsRepository.acknowledgeCommunication(any()) } returns Result.success(refused)
    val vm = buildViewModel()
    vm.state.test {
      awaitItem()
      vm.acknowledgeFromList("c1", "CIR")
      coVerify(exactly = 0) { communicationsRepository.acknowledgeCommunication(any()) }
      assertEquals(refused, vm.state.value.selectedCommunication)
      assertEquals(false, vm.state.value.isSubmittingAction)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun join_declineCallsTheRepositoryWithAcceptFalse() = runTest {
    stubBase()
    val detail = buildDetail(buildCommunication().copy(needsJoin = true))
    coEvery { communicationsRepository.joinCommunication(detail, false) } returns
      Result.success(detail.copy(communication = detail.communication.copy(joinReply = NoticeboardReply.NO)))

    val vm = buildViewModel()

    vm.state.test {
      awaitItem()
      vm.join(detail, accept = false)
      var updated = awaitItem()
      while (updated.isSubmittingAction || updated.lastMessage == null) updated = awaitItem()
      assertEquals("Hai indicato che non aderisci.", updated.lastMessage?.text)
      cancelAndIgnoreRemainingEvents()
    }
    coVerify(exactly = 1) { communicationsRepository.joinCommunication(detail, false) }
    coVerify(exactly = 0) { communicationsRepository.joinCommunication(detail, true) }
  }

  @Test
  fun openCommunication_setsSelectedCommunicationInState() = runTest {
    stubBase()
    val comm = buildCommunication()
    val detail = buildDetail(comm)
    coEvery { communicationsRepository.getCommunicationDetail("c1", "CIR") } returns Result.success(detail)

    val vm = buildViewModel()

    vm.state.test {
      awaitItem()
      vm.openCommunication("c1", "CIR")
      // Prima arriva lo stato «sto leggendo il dettaglio», poi il dettaglio.
      var updated = awaitItem()
      while (updated.isLoadingDetail || updated.selectedCommunication == null) updated = awaitItem()
      assertNotNull(updated.selectedCommunication)
      assertEquals("Contenuto della comunicazione", updated.selectedCommunication?.content)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun openCommunication_setsErrorMessageOnFailure() = runTest {
    stubBase()
    coEvery { communicationsRepository.getCommunicationDetail(any(), any()) } returns Result.failure(Exception("Sessione scaduta"))

    val vm = buildViewModel()

    vm.state.test {
      awaitItem()
      vm.openCommunication("c1", "CIR")
      var updated = awaitItem()
      while (updated.lastMessage == null) updated = awaitItem()
      assertEquals("Sessione scaduta", updated.lastMessage?.text)
      assertEquals(CommunicationsMessageKind.Error, updated.lastMessage?.kind)
      cancelAndIgnoreRemainingEvents()
    }
  }

  // ─── Aderire alla comunicazione ───────────────────────────────────────────

  @Test
  fun acknowledge_callsRepositoryAndSetsSuccessMessage() = runTest {
    stubBase()
    val detail = buildDetail()
    val updatedDetail = detail.copy(communication = detail.communication.copy(read = true))
    coEvery { communicationsRepository.acknowledgeCommunication(detail) } returns Result.success(updatedDetail)

    val vm = buildViewModel()

    vm.state.test {
      awaitItem()
      vm.acknowledge(detail)
      var updated = awaitItem()
      while (updated.isSubmittingAction || updated.lastMessage == null) updated = awaitItem()
      assertEquals("Firma inviata.", updated.lastMessage?.text)
      assertEquals(CommunicationsMessageKind.Success, updated.lastMessage?.kind)
      cancelAndIgnoreRemainingEvents()
    }
    coVerify { communicationsRepository.acknowledgeCommunication(detail) }
  }

  // ─── Risposta alla comunicazione ──────────────────────────────────────────

  @Test
  fun reply_callsRepositoryWithText() = runTest {
    stubBase()
    val detail = buildDetail()
    coEvery { communicationsRepository.replyToCommunication(detail, "Testo risposta") } returns Result.success(detail)

    val vm = buildViewModel()
    vm.reply(detail, "Testo risposta")

    coVerify { communicationsRepository.replyToCommunication(detail, "Testo risposta") }
  }

  // ─── Download allegato ────────────────────────────────────────────────────

  @Test
  fun downloadAttachment_callsQueueDownloadAndSetsMessage() = runTest {
    stubBase()
    val attachment = RemoteAttachment(id = "att1", name = "circolare.pdf", url = "https://web.spaggiari.eu/rest/v1/students/55/noticeboard/attach/CIR/99/101")
    coEvery { communicationsRepository.queueDownload(attachment) } returns Result.success(1L)

    val vm = buildViewModel()

    vm.state.test {
      awaitItem()
      vm.downloadAttachment(attachment)
      val updated = awaitItem()
      assertTrue(updated.lastMessage?.text?.contains("circolare.pdf") == true)
      assertEquals(CommunicationsMessageKind.Info, updated.lastMessage?.kind)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun downloadAttachment_rateLimitWithoutErrorKeyword_isTypedAsError() = runTest {
    stubBase()
    val attachment = RemoteAttachment(id = "att1", name = "circolare.pdf", url = "https://example.test/file")
    coEvery { communicationsRepository.queueDownload(attachment) } returns Result.failure(Exception("Rate limit raggiunto"))

    val vm = buildViewModel()

    vm.state.test {
      awaitItem()
      vm.downloadAttachment(attachment)
      val updated = awaitItem()
      assertEquals("Rate limit raggiunto", updated.lastMessage?.text)
      assertEquals(CommunicationsMessageKind.Error, updated.lastMessage?.kind)
      cancelAndIgnoreRemainingEvents()
    }
  }

  // ─── Caricamento file ─────────────────────────────────────────────────────

  @Test
  fun uploadFile_callsRepositoryAndSetsMessage() = runTest {
    stubBase()
    val detail = buildDetail()
    coEvery { communicationsRepository.uploadCommunicationFile(detail, "file.pdf", "application/pdf", any()) } returns Result.success(detail)

    val vm = buildViewModel()
    vm.beginUpload(detail)
    vm.upload(checkNotNull(vm.uploadChoice.value).first) { PickedAttachment("file.pdf", "application/pdf", byteArrayOf(1, 2, 3)) }

    coVerify { communicationsRepository.uploadCommunicationFile(detail, "file.pdf", "application/pdf", any()) }
  }

  @Test
  fun uploadFile_oversizeFailureWithoutErrorKeyword_isTypedAsError() = runTest {
    stubBase()
    val detail = buildDetail()
    coEvery {
      communicationsRepository.uploadCommunicationFile(detail, "file.pdf", "application/pdf", any())
    } returns Result.failure(Exception("Allegato troppo grande"))

    val vm = buildViewModel()

    vm.state.test {
      awaitItem()
      vm.beginUpload(detail)
      vm.upload(checkNotNull(vm.uploadChoice.value).first) { PickedAttachment("file.pdf", "application/pdf", byteArrayOf(1, 2, 3)) }
      var updated = awaitItem()
      while (updated.lastMessage == null) updated = awaitItem()
      assertEquals("Allegato troppo grande", updated.lastMessage?.text)
      assertEquals(CommunicationsMessageKind.Error, updated.lastMessage?.kind)
      cancelAndIgnoreRemainingEvents()
    }
  }

  // ─── Refresh ──────────────────────────────────────────────────────────────

  @Test
  fun refresh_callsRepositoryRefresh() = runTest {
    stubBase()
    coEvery { communicationsRepository.refreshCommunications(any()) } returns Result.success(emptyList())

    val vm = buildViewModel()
    vm.refresh()

    coVerify { communicationsRepository.refreshCommunications(force = true) }
  }

  @Test
  fun markSelectedAsReadSendsTheSelectedUnreadRowsOnceAndSaysWhatTheRegisterRefused() = runTest {
    val first = buildCommunication("first")
    val second = buildCommunication("second")
    val read = buildCommunication("read").copy(read = true)
    val unselected = buildCommunication("unselected")
    val listed = MutableStateFlow(listOf(first, second, read, unselected))
    val request = CompletableDeferred<Result<Unit>>()
    every { communicationsRepository.observeCommunications() } returns listed
    every { communicationsRepository.observeNotes() } returns flowOf(emptyList())
    val refusal = "Una comunicazione non è stata segnata come letta sul registro."
    coEvery { communicationsRepository.markCommunicationsRead(setOf(first.id, second.id)) } coAnswers {
      listed.value = listOf(first.copy(read = true), second, read, unselected)
      request.await()
    }
    val vm = buildViewModel()

    vm.state.test {
      var loaded = awaitItem()
      while (loaded.communications.isEmpty()) loaded = awaitItem()
      val ids = setOf(first.id, second.id, read.id, "removed")
      vm.markSelectedAsRead(ids)
      vm.markSelectedAsRead(ids)
      request.complete(Result.failure(IllegalStateException(refusal)))

      var updated = expectMostRecentItem()
      while (updated.isSubmittingAction || updated.lastMessage == null || !updated.communications.first().read) {
        updated = awaitItem()
      }
      assertEquals(CommunicationsMessage(refusal, CommunicationsMessageKind.Error), updated.lastMessage)
      assertEquals(listOf(second.id, unselected.id), updated.communications.filterNot { it.read }.map { it.id })
      // Tutte insieme e una volta sola: una alla volta, dopo un rifiuto si insisteva con le altre.
      coVerify(exactly = 1) { communicationsRepository.markCommunicationsRead(any()) }
      coVerify(exactly = 0) { communicationsRepository.markCommunicationRead(any()) }
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun unreadCommunicationWithAction_showsTheConcreteActionInAmber() {
    val communication = buildCommunication().copy(
      read = false,
      needsJoin = true,
      actions = listOf(NoticeboardAction(NoticeboardActionType.JOIN, "Aderisci")),
    )

    assertEquals("Adesione", communicationBadgeLabel(communication))
    assertEquals(FluidTone.Warning, communicationTone(communication))
    assertNull(communicationBadgeLabel(communication.copy(needsJoin = false)))
    assertEquals(FluidTone.Primary, communicationTone(communication.copy(needsJoin = false)))
  }

  @Test
  fun plainUnreadCommunication_isPrimaryWithoutBadge_andReadOneIsQuiet() {
    val unread = buildCommunication().copy(read = false)
    val read = buildCommunication().copy(read = true)

    assertNull(communicationBadgeLabel(unread))
    assertEquals(FluidTone.Primary, communicationTone(unread))
    assertNull(communicationBadgeLabel(read))
    assertEquals(FluidTone.Neutral, communicationTone(read))
  }

  @Test
  fun messageKinds_mapDirectlyToGlobalNotificationTones() {
    assertEquals(FluidNotificationTone.Success, CommunicationsMessageKind.Success.toFluidNotificationTone())
    assertEquals(FluidNotificationTone.Error, CommunicationsMessageKind.Error.toFluidNotificationTone())
    assertEquals(FluidNotificationTone.Info, CommunicationsMessageKind.Info.toFluidNotificationTone())
  }
}
