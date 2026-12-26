package dev.antigravity.classevivaexpressive.feature.communications

import app.cash.turbine.test
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.NoteDetail
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardActionType
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardReply
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CommunicationsDetailRaceTest {
  private val dispatcher = UnconfinedTestDispatcher(TestCoroutineScheduler())
  private val communications = mockk<CommunicationsRepository>(relaxed = true)
  private val dashboard = mockk<DashboardRepository>()
  private val agenda = mockk<AgendaRepository>(relaxed = true)

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
    every { communications.observeCommunications() } returns flowOf(emptyList())
    every { communications.observeNotes() } returns flowOf(emptyList())
    every { dashboard.observeSyncStatus() } returns flowOf(SyncStatus())
    every { dashboard.latestDashboard() } returns null
    coEvery { communications.refreshCommunications(any()) } returns Result.success(emptyList())
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun communication(id: String) = Communication(
    id = id, pubId = id, evtCode = "CIR", title = id, contentPreview = "Anteprima $id",
    sender = "Scuola", date = "2026-11-17", read = false,
  )

  private fun detail(id: String) = CommunicationDetail(communication(id), "Contenuto $id")

  private fun noteDetail() = NoteDetail(
    note = Note(
      id = "n1", categoryCode = "NTWN", categoryLabel = "Richiamo", title = "Nota",
      contentPreview = "Anteprima nota", date = "2026-11-17", author = "Docente",
      read = false, severity = "warning",
    ),
    content = "Dettaglio nota",
  )

  @Test
  fun slowerPreviousCommunicationCannotReplaceTheLastTappedCommunication() = runTest {
    val firstResponse = CompletableDeferred<Result<CommunicationDetail>>()
    coEvery { communications.getCommunicationDetail("a", "CIR") } coAnswers {
      // Some repository/cache boundaries finish their work despite cancellation.
      withContext(NonCancellable) { firstResponse.await() }
    }
    coEvery { communications.getCommunicationDetail("b", "CIR") } returns Result.success(detail("b"))
    val vm = boardViewModel(communications, dashboard, agenda)

    vm.state.test {
      awaitItem()
      vm.openCommunication("a", "CIR")
      vm.openCommunication("b", "CIR")
      assertEquals("b", vm.state.value.selectedCommunication?.communication?.id)
      firstResponse.complete(Result.success(detail("a")))
      assertEquals("b", vm.state.value.selectedCommunication?.communication?.id)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun communicationResponseCannotReplaceANoteOpenedAfterwards() = runTest {
    val firstResponse = CompletableDeferred<Result<CommunicationDetail>>()
    coEvery { communications.getCommunicationDetail("a", "CIR") } coAnswers {
      withContext(NonCancellable) { firstResponse.await() }
    }
    coEvery { communications.getNoteDetail("n1", "NTWN") } returns Result.success(noteDetail())
    val vm = boardViewModel(communications, dashboard, agenda)

    vm.state.test {
      awaitItem()
      vm.openCommunication("a", "CIR")
      vm.openNote("n1", "NTWN")
      firstResponse.complete(Result.success(detail("a")))
      assertNull(vm.state.value.selectedCommunication)
      assertEquals("n1", vm.state.value.selectedNote?.note?.id)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun noteResponseCannotReplaceACommunicationOpenedAfterwards() = runTest {
    val firstResponse = CompletableDeferred<Result<NoteDetail>>()
    coEvery { communications.getNoteDetail("n1", "NTWN") } coAnswers {
      withContext(NonCancellable) { firstResponse.await() }
    }
    coEvery { communications.getCommunicationDetail("b", "CIR") } returns Result.success(detail("b"))
    val vm = boardViewModel(communications, dashboard, agenda)

    vm.state.test {
      awaitItem()
      vm.openNote("n1", "NTWN")
      vm.openCommunication("b", "CIR")
      firstResponse.complete(Result.success(noteDetail()))
      assertNull(vm.state.value.selectedNote)
      assertEquals("b", vm.state.value.selectedCommunication?.communication?.id)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun dismissingCachedCommunicationCancelsItsPendingDetailAndDoesNotReopenIt() = runTest {
    val response = CompletableDeferred<Result<CommunicationDetail>>()
    every { communications.observeCommunications() } returns flowOf(listOf(communication("a")))
    coEvery { communications.getCommunicationDetail("a", "CIR") } coAnswers {
      withContext(NonCancellable) { response.await() }
    }
    val vm = boardViewModel(communications, dashboard, agenda)

    vm.state.test {
      awaitItem()
      vm.openCommunication("a", "CIR")
      assertEquals("a", vm.state.value.selectedCommunication?.communication?.id)
      vm.dismissDetail()
      response.complete(Result.success(detail("a")))
      assertNull(vm.state.value.selectedCommunication)
      assertNull(vm.state.value.selectedNote)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun dismissingPendingNoteDoesNotOpenItWhenTheResponseArrives() = runTest {
    val response = CompletableDeferred<Result<NoteDetail>>()
    coEvery { communications.getNoteDetail("n1", "NTWN") } coAnswers {
      withContext(NonCancellable) { response.await() }
    }
    val vm = boardViewModel(communications, dashboard, agenda)

    vm.state.test {
      awaitItem()
      vm.openNote("n1", "NTWN")
      vm.dismissDetail()
      response.complete(Result.success(noteDetail()))
      assertNull(vm.state.value.selectedNote)
      assertNull(vm.state.value.lastMessage)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun actionCompletionDoesNotReopenADismissedCommunication() = runTest {
    val response = CompletableDeferred<Result<CommunicationDetail>>()
    coEvery { communications.getCommunicationDetail("a", "CIR") } returns Result.success(detail("a"))
    coEvery { communications.acknowledgeCommunication(any()) } coAnswers { response.await() }
    val vm = boardViewModel(communications, dashboard, agenda)

    vm.state.test {
      awaitItem()
      vm.openCommunication("a", "CIR")
      vm.acknowledge(detail("a"))
      vm.dismissDetail()
      response.complete(Result.success(detail("a")))
      assertNull(vm.state.value.selectedCommunication)
      assertFalse(vm.state.value.isSubmittingAction)
      assertEquals(CommunicationsMessageKind.Success, vm.state.value.lastMessage?.kind)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun actionCompletionCannotReplaceTheNextCommunicationAndDuplicateSubmitIsIgnored() = runTest {
    val response = CompletableDeferred<Result<CommunicationDetail>>()
    coEvery { communications.getCommunicationDetail(any(), "CIR") } coAnswers {
      Result.success(detail(firstArg()))
    }
    coEvery { communications.acknowledgeCommunication(any()) } coAnswers { response.await() }
    val vm = boardViewModel(communications, dashboard, agenda)

    vm.state.test {
      awaitItem()
      vm.openCommunication("a", "CIR")
      vm.acknowledge(detail("a"))
      vm.acknowledge(detail("a"))
      vm.openCommunication("b", "CIR")
      response.complete(Result.success(detail("a")))
      assertEquals("b", vm.state.value.selectedCommunication?.communication?.id)
      coVerify(exactly = 1) { communications.acknowledgeCommunication(any()) }
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun cancellationWrappedInResultDoesNotBecomeAUserError() = runTest {
    coEvery { communications.getCommunicationDetail("a", "CIR") } returns
      Result.failure(CancellationException("Account changed"))
    val vm = boardViewModel(communications, dashboard, agenda)

    vm.state.test {
      awaitItem()
      vm.openCommunication("a", "CIR")
      assertNull(vm.state.value.selectedCommunication)
      assertNull(vm.state.value.lastMessage)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun failedFullContentLoadKeepsTheCachedPreviewAndReportsTheFailure() = runTest {
    every { communications.observeCommunications() } returns flowOf(listOf(communication("a")))
    coEvery { communications.getCommunicationDetail("a", "CIR") } returns
      Result.failure(IllegalStateException("Offline"))
    val vm = boardViewModel(communications, dashboard, agenda)

    vm.state.test {
      awaitItem()
      vm.openCommunication("a", "CIR")
      assertEquals("Anteprima a", vm.state.value.selectedCommunication?.content)
      assertEquals("Offline", vm.state.value.lastMessage?.text)
      assertEquals(CommunicationsMessageKind.Error, vm.state.value.lastMessage?.kind)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun failedFullContentLoadWithoutPreviewDoesNotLeaveALoadingMessageForever() = runTest {
    every { communications.observeCommunications() } returns
      flowOf(listOf(communication("a").copy(contentPreview = "")))
    coEvery { communications.getCommunicationDetail("a", "CIR") } returns
      Result.failure(IllegalStateException("Offline"))
    val vm = boardViewModel(communications, dashboard, agenda)

    vm.state.test {
      awaitItem()
      vm.openCommunication("a", "CIR")
      assertEquals(
        "Contenuto completo non disponibile. Riprova ad aprire la comunicazione.",
        vm.state.value.selectedCommunication?.content,
      )
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun listAcknowledgementIgnoresRepeatedTapsWhileTheFirstRequestIsPending() = runTest {
    val verified = CommunicationDetail(
      communication = communication("a").copy(needsAck = true, signReply = NoticeboardReply.PENDING),
      content = "Firma richiesta",
      signatureChecked = true,
    )
    val response = CompletableDeferred<Result<CommunicationDetail>>()
    val sending = CompletableDeferred<Result<CommunicationDetail>>()
    coEvery { communications.getCommunicationDetail("a", "CIR") } coAnswers { response.await() }
    coEvery { communications.acknowledgeCommunication(verified) } coAnswers { sending.await() }
    val vm = boardViewModel(communications, dashboard, agenda)

    vm.state.test {
      awaitItem()
      vm.updateReplyDraft("a", "Bozza")
      assertEquals("Bozza", vm.state.value.replyDrafts["a"])
      vm.acknowledgeFromList("a", "CIR")
      vm.acknowledgeFromList("a", "CIR")
      assertNull(vm.state.value.pendingAnswer)
      response.complete(Result.success(verified))
      assertEquals(
        PendingAnswer("a", NoticeboardActionType.ACKNOWLEDGE, true, NoticeboardReply.PENDING),
        vm.state.value.pendingAnswer,
      )
      vm.acknowledgeFromList("a", "CIR")
      val signed = verified.copy(
        communication = verified.communication.copy(signReply = NoticeboardReply.YES),
        replyText = "Risposta dal registro",
        replyChecked = true,
      )
      sending.complete(Result.success(signed))
      assertEquals("Bozza", vm.state.value.replyDrafts["a"])
      coVerify(exactly = 1) { communications.getCommunicationDetail("a", "CIR") }
      coVerify(exactly = 1) { communications.acknowledgeCommunication(any()) }
      assertNull(vm.state.value.selectedCommunication)
      assertNull(vm.state.value.pendingAnswer)
      assertEquals(CommunicationsMessageKind.Success, vm.state.value.lastMessage?.kind)
      assertFalse(vm.state.value.isSubmittingAction)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun listSignatureRequiresACheckedAndStillPendingRequest() = runTest {
    val pending = communication("a").copy(needsAck = true, signReply = NoticeboardReply.PENDING)
    val unverified = CommunicationDetail(pending, "Anteprima")
    val vm = boardViewModel(communications, dashboard, agenda)

    vm.state.test {
      awaitItem()
      for (detail in listOf(
        unverified,
        unverified.copy(signatureChecked = true, communication = pending.copy(signReply = null)),
        unverified.copy(signatureChecked = true, communication = pending.copy(signReply = NoticeboardReply.YES)),
        unverified.copy(signatureChecked = true, communication = pending.copy(signReply = NoticeboardReply.NO)),
        unverified.copy(signatureChecked = true, communication = pending.copy(needsAck = false)),
      )) {
        coEvery { communications.getCommunicationDetail("a", "CIR") } returns Result.success(detail)
        vm.acknowledgeFromList("a", "CIR") { error("Firma non inviata") }
        assertEquals(detail, vm.state.value.selectedCommunication)
        assertFalse(vm.state.value.isSubmittingAction)
        assertNull(vm.state.value.pendingAnswer)
        assertNull(vm.state.value.lastMessage)
        vm.dismissDetail()
      }
      coVerify(exactly = 0) { communications.acknowledgeCommunication(any(), any()) }
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun listSignatureFallbackCannotReplaceAnotherRowOrReopenAfterLeaving() = runTest {
    coEvery { communications.getCommunicationDetail("b", "CIR") } returns Result.success(detail("b"))
    val vm = boardViewModel(communications, dashboard, agenda)
    vm.state.test {
      awaitItem()
      fun startSwipe(): CompletableDeferred<Result<CommunicationDetail>> {
        val response = CompletableDeferred<Result<CommunicationDetail>>()
        coEvery { communications.getCommunicationDetail("a", "CIR") } coAnswers { response.await() }
        vm.acknowledgeFromList("a", "CIR")
        return response
      }
      val changed = startSwipe()
      vm.openCommunication("b", "CIR")
      changed.complete(Result.success(detail("a")))
      assertEquals(detail("b"), vm.state.value.selectedCommunication)
      val dismissed = startSwipe()
      vm.dismissDetail()
      dismissed.complete(Result.success(detail("a")))
      assertNull(vm.state.value.selectedCommunication)
      val left = startSwipe()
      vm.cancelPendingListDetail()
      left.complete(Result.success(detail("a")))
      assertNull(vm.state.value.selectedCommunication)
      assertFalse(vm.state.value.isSubmittingAction)
      coVerify(exactly = 0) { communications.acknowledgeCommunication(any(), any()) }
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun cancelledActionClearsBusyStateWithoutAnErrorMessageOrAReopenedDetail() = runTest {
    coEvery { communications.acknowledgeCommunication(any()) } returns
      Result.failure(CancellationException("Account changed"))
    val vm = boardViewModel(communications, dashboard, agenda)

    vm.state.test {
      awaitItem()
      vm.acknowledge(detail("a"))
      assertFalse(vm.state.value.isSubmittingAction)
      assertNull(vm.state.value.pendingAnswer)
      assertNull(vm.state.value.lastMessage)
      assertNull(vm.state.value.selectedCommunication)
      cancelAndIgnoreRemainingEvents()
    }
  }
}
