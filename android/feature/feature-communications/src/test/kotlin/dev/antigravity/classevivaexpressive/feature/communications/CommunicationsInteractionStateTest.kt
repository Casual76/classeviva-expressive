package dev.antigravity.classevivaexpressive.feature.communications

import dev.antigravity.classevivaexpressive.core.designsystem.theme.PickedAttachment
import android.content.Context
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.CustomEvent
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardActionType
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardReply
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Bozze di risposta, allegati senza dialogo e «Aggiungi all'agenda» nel ViewModel della bacheca. */
@OptIn(ExperimentalCoroutinesApi::class)
class CommunicationsInteractionStateTest {
  private val dispatcher = UnconfinedTestDispatcher(TestCoroutineScheduler())
  private val communications = mockk<CommunicationsRepository>(relaxed = true)
  private val dashboard = mockk<DashboardRepository>()
  private val agenda = mockk<AgendaRepository>(relaxed = true)

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
    every { communications.observeCommunications() } returns flowOf(listOf(communication("c1"), communication("c2")))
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
    id = id, pubId = id, evtCode = "CIR", title = "Circolare $id", contentPreview = "Anteprima $id",
    sender = "Scuola", date = "2026-12-01", read = false,
  )

  private fun detail(id: String, content: String = "Contenuto $id") = CommunicationDetail(communication(id), content)

  /** Tiene vivo lo stato (WhileSubscribed) come farebbe la schermata. */
  private fun TestScope.subscribed(): CommunicationsViewModel {
    val vm = boardViewModel(communications, dashboard, agenda)
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
    return vm
  }

  // ─── Bozza persistente per circolare ───────────────────────────────────────

  @Test
  fun pendingDeclineFollowsItsNoticeAndKeepsTheSameButtonUntilSendingFinishes() = runTest(dispatcher) {
    val target = communication("c1").copy(needsJoin = true, joinReply = NoticeboardReply.PENDING)
    val original = CommunicationDetail(target, "Adesione")
    val listed = MutableStateFlow(listOf(target, communication("c2")))
    val request = CompletableDeferred<Result<CommunicationDetail>>()
    every { communications.observeCommunications() } returns listed
    coEvery { communications.getCommunicationDetail("c1", "CIR") } returns Result.success(original)
    coEvery { communications.getCommunicationDetail("c2", "CIR") } returns Result.success(detail("c2"))
    coEvery { communications.joinCommunication(original, false) } coAnswers { request.await() }
    val vm = subscribed()

    vm.openCommunication("c1", "CIR")
    vm.join(original, accept = false)
    vm.join(original, accept = true)
    val sending = PendingAnswer("c1", NoticeboardActionType.JOIN, false, NoticeboardReply.PENDING)
    assertEquals(sending, vm.state.value.pendingAnswerFor("c1"))
    vm.openCommunication("c2", "CIR")
    assertNull(vm.state.value.pendingAnswerFor("c2"))
    vm.openCommunication("c1", "CIR")
    val declined = target.copy(joinReply = NoticeboardReply.NO)
    listed.value = listOf(declined)
    assertEquals(sending, vm.state.value.pendingAnswerFor("c1"))
    assertEquals(NoticeboardReply.PENDING, vm.state.value.selectedCommunication?.communication?.joinReply)

    request.complete(Result.success(original.copy(communication = declined)))
    assertEquals(NoticeboardReply.NO, vm.state.value.selectedCommunication?.communication?.joinReply)
    assertNull(vm.state.value.pendingAnswer)
    assertFalse(vm.state.value.isSubmittingAction)
    coVerify(exactly = 1) { communications.joinCommunication(any(), any()) }
  }

  @Test
  fun failedReplyAndCancelledSignatureBothReleaseTheirOwnIndicator() = runTest(dispatcher) {
    val original = detail("c1").copy(communication = communication("c1").copy(needsAck = true, needsReply = true))
    val reply = CompletableDeferred<Result<CommunicationDetail>>()
    val signature = CompletableDeferred<Result<CommunicationDetail>>()
    coEvery { communications.replyToCommunication(original, "Testo") } coAnswers { reply.await() }
    coEvery { communications.acknowledgeCommunication(original, false) } coAnswers { signature.await() }
    val vm = subscribed()

    vm.reply(original, "Testo")
    assertEquals(PendingAnswer("c1", NoticeboardActionType.REPLY), vm.state.value.pendingAnswer)
    reply.complete(Result.failure(IllegalStateException("Offline")))
    assertNull(vm.state.value.pendingAnswer)
    assertFalse(vm.state.value.isSubmittingAction)
    assertEquals(CommunicationsMessageKind.Error, vm.state.value.lastMessage?.kind)
    vm.clearMessage()

    vm.acknowledge(original, accept = false)
    assertEquals(PendingAnswer("c1", NoticeboardActionType.ACKNOWLEDGE, false), vm.state.value.pendingAnswer)
    signature.complete(Result.failure(CancellationException("Account changed")))
    assertNull(vm.state.value.pendingAnswer)
    assertFalse(vm.state.value.isSubmittingAction)
    assertNull(vm.state.value.lastMessage)
  }

  @Test
  fun replyDraft_survivesSwitchingCircularsAndClosingTheDetail() = runTest(dispatcher) {
    coEvery { communications.getCommunicationDetail("c1", "CIR") } returns Result.success(detail("c1"))
    coEvery { communications.getCommunicationDetail("c2", "CIR") } returns Result.success(detail("c2"))
    val vm = subscribed()

    vm.openCommunication("c1", "CIR")
    vm.updateReplyDraft("c1", "Mio figlio parteciperà")
    // Il dettaglio passa dal pop-up al pannello, o si apre un'altra circolare: la bozza resta.
    vm.dismissDetail()
    vm.openCommunication("c2", "CIR")
    vm.updateReplyDraft("c2", "Altra risposta")
    vm.openCommunication("c1", "CIR")

    val drafts = vm.state.value.replyDrafts
    assertEquals("Mio figlio parteciperà", drafts["c1"])
    assertEquals("Altra risposta", drafts["c2"])
    assertEquals("c1", vm.state.value.selectedCommunication?.communication?.id)
  }

  @Test
  fun replyDraft_isClearedOnlyForTheCircularThatWasAnswered() = runTest(dispatcher) {
    val answered = detail("c1")
    coEvery { communications.replyToCommunication(answered, "Sì") } returns
      Result.success(answered.copy(replyText = "Sì"))
    val vm = subscribed()

    vm.updateReplyDraft("c1", "Sì")
    vm.updateReplyDraft("c2", "Bozza da tenere")
    vm.reply(answered, "Sì")

    assertNull(vm.state.value.replyDrafts["c1"])
    assertEquals("Bozza da tenere", vm.state.value.replyDrafts["c2"])
  }

  @Test
  fun replyDraft_staysWhenSendingFails() = runTest(dispatcher) {
    val target = detail("c1")
    coEvery { communications.replyToCommunication(target, "Sì") } returns Result.failure(Exception("Offline"))
    val vm = subscribed()

    vm.updateReplyDraft("c1", "Sì")
    vm.reply(target, "Sì")

    assertEquals("Sì", vm.state.value.replyDrafts["c1"])
    assertEquals(CommunicationsMessageKind.Error, vm.state.value.lastMessage?.kind)
  }

  @Test
  fun emptyDraft_isForgotten() = runTest(dispatcher) {
    val vm = subscribed()

    vm.updateReplyDraft("c1", "Ciao")
    vm.updateReplyDraft("c1", "")

    assertFalse("c1" in vm.state.value.replyDrafts)
  }

  // ─── Allegati senza dialogo bloccante ──────────────────────────────────────

  @Test
  fun upload_consumesItsTargetBeforeReadingAndNeverUsesTheCurrentNotice() = runTest(dispatcher) {
    val first = detail("c1")
    val file = CompletableDeferred<PickedAttachment>()
    coEvery { communications.getCommunicationDetail("c2", "CIR") } returns Result.success(detail("c2"))
    coEvery { communications.uploadCommunicationFile(any(), any(), any(), any()) } returns Result.success(first)
    val vm = subscribed()

    assertTrue(vm.beginUpload(first))
    assertFalse(vm.beginUpload(detail("c2")))
    vm.openCommunication("c2", "CIR")
    vm.upload(checkNotNull(vm.uploadChoice.value).first) { file.await() }
    assertTrue(vm.state.value.isSubmittingAction)
    file.complete(PickedAttachment("modulo.pdf", null, byteArrayOf(1)))
    vm.upload("vecchio") { error("Non deve rileggere il file") }

    coVerify(exactly = 1) { communications.uploadCommunicationFile(first, "modulo.pdf", null, any()) }
    coVerify(exactly = 1) { communications.uploadCommunicationFile(any(), any(), any(), any()) }
    assertEquals("c2", vm.state.value.selectedCommunication?.communication?.id)
    assertEquals(CommunicationsMessageKind.Success, vm.state.value.lastMessage?.kind)
  }

  @Test
  fun emptyAndOversizedFilesAreReportedBeforeUpload() = runTest(dispatcher) {
    val vm = subscribed()
    for ((size, message) in listOf(0 to "vuoto", (5 * 1024 * 1024 + 1) to "5 MB")) {
      assertTrue(vm.beginUpload(detail("c1")))
      vm.upload(checkNotNull(vm.uploadChoice.value).first) { PickedAttachment("modulo.pdf", null, ByteArray(size)) }
      assertTrue(vm.state.value.lastMessage?.text.orEmpty().contains(message))
      assertFalse(vm.state.value.isSubmittingAction)
      vm.clearMessage()
    }
    coVerify(exactly = 0) { communications.uploadCommunicationFile(any(), any(), any(), any()) }
  }

  @Test
  fun upload_reportsMissingTargetAndUnreadableFilesButNotCancellation() = runTest(dispatcher) {
    val vm = subscribed()
    vm.beginUpload(detail("c1"))
    vm.upload(checkNotNull(vm.uploadChoice.value).first, null)
    assertNull(vm.state.value.lastMessage)
    vm.upload("annullato") { error("Nessuna circolare") }
    assertNull(vm.state.value.lastMessage)
    for (providerThrows in listOf(true, false)) {
      vm.clearMessage()
      assertTrue(vm.beginUpload(detail("c1")))
      vm.upload(checkNotNull(vm.uploadChoice.value).first) { if (providerThrows) throw SecurityException() else null }
      assertEquals(CommunicationsMessageKind.Error, vm.state.value.lastMessage?.kind)
      assertFalse(vm.state.value.isSubmittingAction)
    }
    coVerify(exactly = 0) { communications.uploadCommunicationFile(any(), any(), any(), any()) }
  }

  @Test
  fun attachmentFailure_isShownOnTheAttachment_withoutBlockingActions() = runTest(dispatcher) {
    val attachment = RemoteAttachment(id = "att1", name = "modulo.pdf", url = "https://x.test/att1")
    coEvery { communications.resolveAttachmentLocalPath(attachment) } returns Result.failure(Exception("Rete assente"))
    val vm = subscribed()

    vm.openAttachment(attachment, mockk<Context>(relaxed = true))

    val state = vm.state.value
    assertEquals(AttachmentTransfer.Failed, state.attachmentTransfers["att1"])
    assertFalse(state.isSubmittingAction)
    assertEquals("Rete assente", state.lastMessage?.text)
    assertNull(state.pendingOpenAttachment)
  }

  @Test
  fun portalOnlyAttachment_doesNotStartADownload() = runTest(dispatcher) {
    val attachment = RemoteAttachment(id = "att2", name = "firma.pdf", url = null, portalOnly = true)
    val vm = subscribed()

    vm.openAttachment(attachment, mockk<Context>(relaxed = true))

    assertNull(vm.state.value.attachmentTransfers["att2"])
    assertEquals(CommunicationsMessageKind.Info, vm.state.value.lastMessage?.kind)
    coVerify(exactly = 0) { communications.resolveAttachmentLocalPath(any()) }
  }

  // ─── Aggiungi all'agenda ───────────────────────────────────────────────────

  @Test
  fun addToAgenda_savesACustomEventOnTheFirstFutureDate() = runTest(dispatcher) {
    val saved = slot<CustomEvent>()
    coEvery { agenda.addCustomEvent(capture(saved)) } returns null
    val vm = subscribed()
    val today = LocalDate.of(2026, 12, 8)

    vm.addToAgenda(detail("c1", content = "Colloqui generali il 16/12 dalle 15:30."), today)

    assertEquals("communication-agenda:c1", saved.captured.id)
    assertEquals("2026-12-16", saved.captured.date)
    assertEquals("15:30", saved.captured.time)
    assertEquals(
      AgendaShortcutState.Added(LocalDate.of(2026, 12, 16), foundInText = true),
      vm.state.value.agendaShortcuts["c1"],
    )
    assertEquals(CommunicationsMessageKind.Success, vm.state.value.lastMessage?.kind)
    assertTrue(vm.state.value.lastMessage?.text.orEmpty().contains("16 dicembre"))
  }

  @Test
  fun addToAgenda_reportsTheDateEditedInAgenda() = runTest(dispatcher) {
    coEvery { agenda.addCustomEvent(any()) } coAnswers { firstArg<CustomEvent>().copy(date = "2027-01-08") }
    val vm = subscribed()

    vm.addToAgenda(detail("c1", "Colloqui il 16/12."), LocalDate.of(2026, 12, 8))

    assertEquals(AgendaShortcutState.Added(LocalDate.of(2027, 1, 8), false), vm.state.value.agendaShortcuts["c1"])
    assertEquals(CommunicationsMessageKind.Info, vm.state.value.lastMessage?.kind)
    assertTrue(vm.state.value.lastMessage?.text.orEmpty().contains("8 gennaio 2027"))
  }

  @Test
  fun addToAgenda_withoutADateFallsBackToTomorrow() = runTest(dispatcher) {
    val saved = slot<CustomEvent>()
    coEvery { agenda.addCustomEvent(capture(saved)) } returns null
    val vm = subscribed()

    vm.addToAgenda(detail("c1", content = "Avviso senza date."), LocalDate.of(2026, 12, 8))

    assertEquals("2026-12-09", saved.captured.date)
    assertEquals(
      AgendaShortcutState.Added(LocalDate.of(2026, 12, 9), foundInText = false),
      vm.state.value.agendaShortcuts["c1"],
    )
  }

  @Test
  fun addToAgenda_failureResetsTheButtonAndReportsTheError() = runTest(dispatcher) {
    coEvery { agenda.addCustomEvent(any()) } throws IllegalStateException("Database chiuso")
    val vm = subscribed()

    vm.addToAgenda(detail("c1"), LocalDate.of(2026, 12, 8))

    assertNull(vm.state.value.agendaShortcuts["c1"])
    assertEquals("Database chiuso", vm.state.value.lastMessage?.text)
    assertEquals(CommunicationsMessageKind.Error, vm.state.value.lastMessage?.kind)
  }
}
