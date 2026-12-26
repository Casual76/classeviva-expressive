package dev.antigravity.classevivaexpressive.feature.communications

import dev.antigravity.classevivaexpressive.core.designsystem.theme.PickedAttachment
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardActionType
import dev.antigravity.classevivaexpressive.core.domain.model.SubmissionUncertain
import dev.antigravity.classevivaexpressive.core.domain.model.UnknownReply
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaRepository
import dev.antigravity.classevivaexpressive.core.domain.model.AuthRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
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

internal fun boardViewModel(
  communications: CommunicationsRepository,
  dashboard: DashboardRepository,
  agenda: AgendaRepository,
  saved: SavedStateHandle = SavedStateHandle(),
  session: MutableStateFlow<UserSession?> = MutableStateFlow(UserSession("", "s1", "", StudentProfile())),
  year: MutableStateFlow<SchoolYearRef> = MutableStateFlow(SchoolYearRef(2026, 2027)),
  epoch: MutableStateFlow<Long> = MutableStateFlow(1L),
): CommunicationsViewModel {
  val auth = mockk<AuthRepository>()
  every { auth.session } returns session
  every { auth.observeDataEpoch() } returns epoch
  every { auth.authenticationEpoch() } answers { epoch.value }
  val years = mockk<SchoolYearRepository>()
  every { years.observeSelectedSchoolYear() } returns year
  return CommunicationsViewModel(communications, dashboard, agenda, saved, auth, years)
}

@OptIn(ExperimentalCoroutinesApi::class)
class CommunicationsRestoreTest {
  private val dispatcher = UnconfinedTestDispatcher(TestCoroutineScheduler())
  private val repository = mockk<CommunicationsRepository>(relaxed = true)
  private val dashboard = mockk<DashboardRepository>()
  private val agenda = mockk<AgendaRepository>()
  private val session = MutableStateFlow<UserSession?>(UserSession("", "s1", "", StudentProfile()))
  private val year = MutableStateFlow(SchoolYearRef(2026, 2027))
  private val epoch = MutableStateFlow(1L)
  private var saved = SavedStateHandle()
  private val detail = CommunicationDetail(
    communication = Communication("c1", "c1", "CIR", "Gita", "Testo", "Scuola", "2026-12-10", true),
    content = "Testo", replyUrl = "https://scuola.test/risposta",
    sourceStudentId = session.value?.studentId, sourceSchoolYearId = year.value.id,
  )

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
    every { repository.observeCommunications() } returns flowOf(listOf(detail.communication))
    every { repository.observeNotes() } returns flowOf(emptyList())
    every { dashboard.observeSyncStatus() } returns flowOf(SyncStatus())
    every { dashboard.latestDashboard() } returns null
    coEvery { repository.refreshCommunications(any()) } returns Result.success(emptyList())
    coEvery { repository.getCommunicationDetail("c1", "CIR") } returns Result.success(detail)
  }

  @After fun tearDown() = Dispatchers.resetMain()

  private fun TestScope.open(): CommunicationsViewModel {
    val vm = boardViewModel(repository, dashboard, agenda, saved, session, year, epoch)
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
    vm.openCommunication("c1", "CIR")
    return vm
  }

  private fun TestScope.restore(vm: CommunicationsViewModel): CommunicationsViewModel {
    // Alla ricreazione arriva solo lo stato salvato prima che il processo si fermasse.
    saved = SavedStateHandle(saved.keys().associateWith { saved.get<Any>(it) })
    vm.viewModelScope.cancel()
    return open()
  }

  @Test
  fun restoresDraftAfterProcessDeathWithoutSendingIt() = runTest(dispatcher) {
    val vm = open()
    vm.updateReplyDraft(detail, "Parteciperò")
    vm.dismissDetail()
    coEvery { repository.getCommunicationDetail("c1", "CIR") } returns Result.failure(Exception("Offline"))
    val restored = restore(vm)
    assertEquals("Parteciperò", restored.state.value.replyDrafts["c1"])
    assertTrue(restored.state.value.repliesToVerify.isEmpty())
    coVerify(exactly = 0) { repository.replyToCommunication(any(), any()) }
  }

  @Test
  fun interruptedReplyKeepsItsTextWithoutAnotherSubmission() = runTest(dispatcher) {
    val pending = CompletableDeferred<Result<CommunicationDetail>>()
    coEvery { repository.replyToCommunication(detail, "Sì") } coAnswers { pending.await() }
    val vm = open()
    vm.updateReplyDraft("c1", "Sì")
    vm.reply(detail, "Sì")
    assertTrue(vm.state.value.isSubmittingAction)
    assertTrue(vm.state.value.repliesToVerify.isEmpty())
    val restored = restore(vm)
    assertEquals("Sì", restored.state.value.replyDrafts["c1"])
    assertFalse(restored.state.value.isSubmittingAction)
    assertEquals(setOf("c1"), restored.state.value.repliesToVerify)
    assertNull(restored.state.value.lastMessage)
    assertEquals(setOf("c1"), restore(restored).state.value.repliesToVerify)
    coVerify(exactly = 1) { repository.replyToCommunication(any(), any()) }
  }

  @Test
  fun aDifferentRegisteredReplyStopsTheDraftWithoutThrowingItAway() = runTest(dispatcher) {
    val vm = open()
    vm.updateReplyDraft("c1", "Sì")
    coEvery { repository.getCommunicationDetail("c1", "CIR") } returns Result.success(detail.copy(replyChecked = true, replyText = "No"))
    vm.openCommunication("c1", "CIR")
    assertEquals("No", vm.state.value.selectedCommunication?.replyText)
    vm.updateReplyDraft(detail, "Bozza tardiva")
    vm.reply(detail, "Sì")
    coVerify(exactly = 0) { repository.replyToCommunication(any(), any()) }
    assertEquals("Sì", vm.state.value.replyDrafts["c1"])
    coEvery { repository.getCommunicationDetail("c1", "CIR") } returns Result.success(detail.copy(replyChecked = true, replyText = "Sì"))
    assertNull(restore(vm).state.value.replyDrafts["c1"])
  }

  @Test
  fun aDraftEqualOnlyToTheShortenedReplyIsNotThrownAway() = runTest(dispatcher) {
    // A schermo la data e il recapito si tolgono: il testo registrato resta diverso da quello scritto.
    for ((written, registered) in listOf("ore 15" to "2026-12-20 ore 15", "Contatto Anna" to "Contatto Anna <anna@example.org>")) {
      saved = SavedStateHandle()
      coEvery { repository.getCommunicationDetail("c1", "CIR") } returns Result.success(detail)
      val vm = open()
      vm.updateReplyDraft("c1", written)
      coEvery { repository.getCommunicationDetail("c1", "CIR") } returns
        Result.success(detail.copy(replyChecked = true, replyText = written, replyForComparison = registered))
      vm.openCommunication("c1", "CIR")
      assertEquals(written, vm.state.value.replyDrafts["c1"])
      val again = restore(vm)
      again.openCommunication("c1", "CIR")
      again.reply(detail, written)
      assertEquals(written, again.state.value.replyDrafts["c1"])
    }
    coVerify(exactly = 0) { repository.replyToCommunication(any(), any()) }
  }

  @Test
  fun uncertainPortalResultStaysUncertainUntilTheRegisterAnswers() = runTest(dispatcher) {
    val vm = open()
    coEvery { repository.replyToCommunication(detail, "Sì") } returns
      Result.failure(SubmissionUncertain(UnknownReply))
    vm.reply(detail, "Sì")
    val restored = restore(vm)
    assertEquals("Sì", restored.state.value.replyDrafts["c1"])
    assertEquals(setOf("c1"), restored.state.value.repliesToVerify)
    coEvery { repository.getCommunicationDetail("c1", "CIR") } returns Result.success(detail.copy(replyText = "Sì"))
    restored.openCommunication("c1", "CIR")
    assertEquals(setOf("c1"), restored.state.value.repliesToVerify)
    assertEquals("Sì", restored.state.value.replyDrafts["c1"])
    coEvery { repository.getCommunicationDetail("c1", "CIR") } returns Result.success(detail.copy(replyChecked = true, replyText = "No"))
    restored.openCommunication("c1", "CIR")
    assertTrue(restored.state.value.repliesToVerify.isEmpty())
    // Il registro ha un'altra risposta: quella che si era scritta resta leggibile finche' non la si toglie.
    assertEquals("Sì", restored.state.value.replyDrafts["c1"])
    val again = restore(restored)
    assertEquals("Sì", again.state.value.replyDrafts["c1"])
    again.discardDraft("c1")
    assertTrue(again.state.value.replyDrafts.isEmpty())
    assertTrue(saved.keys().isEmpty())
    coVerify(exactly = 1) { repository.replyToCommunication(any(), any()) }
  }

  @Test
  fun aChangedMessageAndAnOfflineReopeningCannotRepeatAnUncertainReply() = runTest(dispatcher) {
    val vm = open()
    coEvery { repository.replyToCommunication(any(), any()) } returns Result.failure(SubmissionUncertain("Esito ignoto"))
    vm.reply(detail, "Sì")
    vm.updateReplyDraft(detail, "")
    vm.reply(detail, "Sì")
    coEvery { repository.getCommunicationDetail("c1", "CIR") } returns Result.failure(Exception("Offline"))
    val reopened = restore(vm)
    reopened.reply(detail, "Sì")
    assertEquals("Sì", reopened.state.value.replyDrafts["c1"])
    coVerify(exactly = 1) { repository.replyToCommunication(any(), any()) }
    coEvery { repository.getCommunicationDetail("c1", "CIR") } returns Result.success(detail.copy(replyChecked = true))
    reopened.openCommunication("c1", "CIR")
    assertEquals("L'ultimo invio non risulta ancora sul registro.", reopened.state.value.lastMessage?.text)
    reopened.reply(detail, "Sì")
    coVerify(exactly = 2) { repository.replyToCommunication(any(), any()) }
  }

  @Test
  fun aDifferentRegisteredTextIsShownWithoutAnnouncingSuccess() = runTest(dispatcher) {
    val vm = open()
    coEvery { repository.replyToCommunication(detail, "Sì") } returns Result.failure(
      SubmissionUncertain("Registro", registered = detail.copy(replyChecked = true, replyText = "No")),
    )
    vm.reply(detail, "Sì") { error("Non è stata confermata") }
    assertEquals("No", vm.state.value.selectedCommunication?.replyText)
    assertEquals("Sì", vm.state.value.replyDrafts["c1"])
    assertTrue(vm.state.value.repliesToVerify.isEmpty())
  }

  @Test
  fun explicitFailureReturnsToDraftAndConfirmationClearsTheSavedReply() = runTest(dispatcher) {
    val vm = open()
    coEvery { repository.replyToCommunication(detail, "Sì") } returns Result.failure(Exception("Offline"))
    vm.reply(detail, "Sì")
    val restored = restore(vm)
    assertEquals("Sì", restored.state.value.replyDrafts["c1"])
    assertTrue(restored.state.value.repliesToVerify.isEmpty())
    coEvery { repository.replyToCommunication(detail, "Sì") } returns Result.success(detail.copy(replyText = "Sì"))
    restored.reply(detail, "Sì")
    assertTrue(saved.keys().isEmpty())
    assertTrue(restore(restored).state.value.replyDrafts.isEmpty())
  }

  @Test
  fun draftsAreSeparateByYearAndClearedOnLogoutEvenForTheSameStudent() = runTest(dispatcher) {
    val vm = open()
    val student = session.value
    vm.updateReplyDraft("c1", "Anno corrente")
    year.value = SchoolYearRef(2025, 2026)
    assertTrue(vm.state.value.replyDrafts.isEmpty())
    vm.updateReplyDraft("c1", "Anno precedente")
    year.value = SchoolYearRef(2026, 2027)
    assertEquals("Anno corrente", vm.state.value.replyDrafts["c1"])
    session.value = null
    assertTrue(vm.state.value.replyDrafts.isEmpty())
    assertTrue(saved.keys().isEmpty())
    session.value = student
    assertTrue(restore(vm).state.value.replyDrafts.isEmpty())
  }

  @Test
  fun anotherStudentCannotRecoverTheSameNotice() = runTest(dispatcher) {
    val vm = open()
    vm.updateReplyDraft("c1", "Privato")
    vm.viewModelScope.cancel()
    session.value = session.value!!.copy(studentId = "s2")
    val other = restore(vm)
    assertTrue(other.state.value.replyDrafts.isEmpty())
    assertTrue(saved.keys().isEmpty())
  }

  @Test
  fun aNewLoginCannotReceiveTheOldSubmissionResult() = runTest(dispatcher) {
    val pending = CompletableDeferred<Result<CommunicationDetail>>()
    coEvery { repository.replyToCommunication(any(), any()) } coAnswers { pending.await() }
    val vm = open()
    vm.reply(detail, "Sì")
    epoch.value++
    assertNull(vm.state.value.pendingAnswer)
    assertTrue(saved.keys().isEmpty())
    vm.updateReplyDraft("c1", "Nuova bozza")
    pending.complete(Result.success(detail.copy(replyText = "Sì")))
    assertNull(vm.state.value.lastMessage)
    assertEquals("Nuova bozza", restore(vm).state.value.replyDrafts["c1"])
  }

  @Test
  fun logoutDuringFileReadingDiscardsTheOldTarget() = runTest(dispatcher) {
    val file = CompletableDeferred<PickedAttachment>()
    val vm = open()
    assertTrue(vm.beginUpload(detail))
    vm.upload(checkNotNull(vm.uploadChoice.value).first) { file.await() }
    session.value = null
    file.complete(PickedAttachment("modulo.pdf", null, byteArrayOf(1)))
    coVerify(exactly = 0) { repository.uploadCommunicationFile(any(), any(), any(), any()) }
    assertNull(vm.state.value.pendingAnswer)
    assertNull(vm.state.value.selectedCommunication)
    assertTrue(saved.keys().isEmpty())
  }

  @Test
  fun lateFileOrCancellationFromAPreviousYearCannotConsumeTheNewChoice() = runTest(dispatcher) {
    val vm = open()
    assertTrue(vm.beginUpload(detail))
    val old = checkNotNull(vm.uploadChoice.value).first
    year.value = SchoolYearRef(2025, 2026)
    val next = detail.copy(sourceSchoolYearId = year.value.id)
    assertTrue(vm.beginUpload(next))
    val current = checkNotNull(vm.uploadChoice.value).first
    vm.upload(old) { error("File dell'anno sbagliato") }
    vm.upload(old, null)
    coEvery { repository.uploadCommunicationFile(any(), any(), any(), any()) } returns Result.success(next)
    vm.upload(current) { PickedAttachment("nuovo.pdf", null, byteArrayOf(2)) }
    coVerify(exactly = 1) { repository.uploadCommunicationFile(next, "nuovo.pdf", null, any()) }
    coVerify(exactly = 1) { repository.uploadCommunicationFile(any(), any(), any(), any()) }
  }

  @Test
  fun anUncertainFileNeedsConsentAndAFailedRetryDoesNotClearTheWarning() = runTest(dispatcher) {
    val vm = open()
    coEvery { repository.uploadCommunicationFile(any(), any(), any(), any()) } returns
      Result.failure(SubmissionUncertain("Esito ignoto")) andThen Result.failure(Exception("Offline"))
    assertTrue(vm.beginUpload(detail))
    vm.upload(checkNotNull(vm.uploadChoice.value).first) { PickedAttachment("a.pdf", null, byteArrayOf(1)) }
    val uncertain = checkNotNull(vm.state.value.selectedCommunication)
    assertTrue(uncertain.verifyFile)
    assertFalse(vm.beginUpload(uncertain))
    assertTrue(vm.beginUpload(uncertain.copy(fileConfirmed = true)))
    vm.upload(checkNotNull(vm.uploadChoice.value).first) { PickedAttachment("b.pdf", null, byteArrayOf(2)) }
    assertFalse(vm.beginUpload(checkNotNull(vm.state.value.selectedCommunication)))
    coVerify(exactly = 2) { repository.uploadCommunicationFile(any(), any(), any(), any()) }
  }

  @Test
  fun restoringAnUncertainFileStillNeedsConsentAndKeepsTheWrittenDraft() = runTest(dispatcher) {
    val vm = open()
    vm.updateReplyDraft(detail, "Bozza")
    coEvery { repository.uploadCommunicationFile(any(), any(), any(), any()) } returns Result.failure(SubmissionUncertain("Esito ignoto"))
    assertTrue(vm.beginUpload(detail))
    vm.upload(checkNotNull(vm.uploadChoice.value).first) { PickedAttachment("privato.pdf", null, byteArrayOf(1)) }
    val restored = restore(vm)
    assertTrue(checkNotNull(restored.state.value.selectedCommunication).verifyFile)
    assertFalse(restored.beginUpload(detail))
    assertEquals("Bozza", restored.state.value.replyDrafts["c1"])
    assertFalse(saved.get<ArrayList<String>>("board.replies").orEmpty().any { "privato.pdf" in it })
    coVerify(exactly = 1) { repository.uploadCommunicationFile(any(), any(), any(), any()) }
  }

  @Test
  fun oversizedUncertainTextKeepsOnlyTheBlockAfterRestore() = runTest(dispatcher) {
    val vm = open()
    coEvery { repository.replyToCommunication(any(), any()) } returns Result.failure(SubmissionUncertain(UnknownReply))
    vm.reply(detail, "x".repeat(16_000))
    val restored = restore(vm)
    assertTrue(restored.state.value.replyDrafts["c1"].isNullOrEmpty())
    restored.reply(detail, "Altro testo")
    coVerify(exactly = 1) { repository.replyToCommunication(any(), any()) }
  }

  @Test
  fun theFileNoticeNeverClaimsReceiptAfterA2xx() = runTest(dispatcher) {
    val vm = open()
    coEvery { repository.uploadCommunicationFile(any(), any(), any(), any()) } returns Result.success(detail)
    assertTrue(vm.beginUpload(detail))
    vm.upload(checkNotNull(vm.uploadChoice.value).first) { PickedAttachment("a.pdf", null, byteArrayOf(1)) }
    assertEquals("File mandato. Controlla sul sito che ci sia.", vm.state.value.lastMessage?.text)
    assertEquals(CommunicationsMessageKind.Info, vm.state.value.lastMessage?.kind)
    assertFalse(vm.beginUpload(detail))
  }

  @Test
  fun aFileLinkDoesNotDisableTheIndependentReply() = runTest(dispatcher) {
    val both = detail.copy(fileUploadUrl = "https://web.spaggiari.eu/carica")
    coEvery { repository.getCommunicationDetail("c1", "CIR") } returns Result.success(both)
    val vm = open()
    coEvery { repository.uploadCommunicationFile(any(), any(), any(), any()) } returns Result.failure(
      dev.antigravity.classevivaexpressive.core.domain.model.CompleteOnSite("https://web.spaggiari.eu/modulo"),
    )
    assertTrue(vm.beginUpload(both))
    vm.upload(checkNotNull(vm.uploadChoice.value).first) { PickedAttachment("a.pdf", null, byteArrayOf(1)) }
    val page = checkNotNull(vm.state.value.selectedCommunication)
    assertTrue(NoticeboardActionType.UPLOAD in page.siteActions)
    assertFalse(vm.beginUpload(page))
    assertFalse(NoticeboardActionType.REPLY in page.siteActions)
    coEvery { repository.replyToCommunication(any(), any()) } returns Result.success(both.copy(replyText = "Sì"))
    vm.reply(page, "Sì")
    coVerify(exactly = 1) { repository.replyToCommunication(any(), "Sì") }
    assertTrue(NoticeboardActionType.UPLOAD in checkNotNull(vm.state.value.selectedCommunication).siteActions)
  }

  @Test
  fun aReplyLinkDoesNotDisableTheIndependentUpload() = runTest(dispatcher) {
    val both = detail.copy(fileUploadUrl = "https://web.spaggiari.eu/carica")
    coEvery { repository.getCommunicationDetail("c1", "CIR") } returns Result.success(both)
    val vm = open()
    coEvery { repository.replyToCommunication(any(), any()) } returns Result.failure(
      dev.antigravity.classevivaexpressive.core.domain.model.CompleteOnSite("https://web.spaggiari.eu/rispondi"),
    )
    vm.reply(both, "Sì")
    val page = checkNotNull(vm.state.value.selectedCommunication)
    assertTrue(NoticeboardActionType.REPLY in page.siteActions)
    assertFalse(NoticeboardActionType.UPLOAD in page.siteActions)
    assertTrue(vm.beginUpload(page))
    assertEquals("Sì", vm.state.value.replyDrafts["c1"])
  }

  @Test
  fun ordinaryDraftsCannotEvictAnUnconfirmedReply() = runTest(dispatcher) {
    val vm = open()
    coEvery { repository.replyToCommunication(detail, "Sì") } returns Result.failure(SubmissionUncertain(UnknownReply))
    vm.reply(detail, "Sì")
    for (i in 2..12) vm.updateReplyDraft("c$i", "Testo $i")
    val restored = restore(vm)
    assertEquals(setOf("c1"), restored.state.value.repliesToVerify)
    assertEquals("Sì", restored.state.value.replyDrafts["c1"])
    assertEquals("Testo 12", restored.state.value.replyDrafts["c12"])
    assertEquals(8, restored.state.value.replyDrafts.size)
    coVerify(exactly = 1) { repository.replyToCommunication(any(), any()) }
  }

  @Test
  fun unrestrictedWritingNeverRestoresHalfOfADraft() = runTest(dispatcher) {
    val vm = open()
    val limit = "à".repeat(15_999)
    vm.updateReplyDraft("c1", limit)
    assertEquals(limit, restore(vm).state.value.replyDrafts["c1"])
    val next = open()
    next.updateReplyDraft("c1", "x".repeat(16_000))
    assertEquals(16_000, next.state.value.replyDrafts["c1"]?.length)
    assertNull(restore(next).state.value.replyDrafts["c1"])
  }

  @Test
  fun theBudgetIncludesIdsAndNeverTruncatesText() = runTest(dispatcher) {
    val vm = open()
    val text = "à".repeat(8_000)
    for (i in 1..8) vm.updateReplyDraft("$i" + "k".repeat(200), text)
    val values = checkNotNull(saved.get<ArrayList<String>>("board.replies"))
    assertTrue(values.sumOf { it.length * 2 + 12 } < 64_000)
    val restored = restore(vm).state.value.replyDrafts
    assertTrue(restored.isNotEmpty())
    assertTrue(restored.values.all { it == text })
  }

  @Test
  fun aNewLoginCannotRecoverASnapshotTakenBeforeLogout() = runTest(dispatcher) {
    val vm = open()
    vm.updateReplyDraft("c1", "Prima dell'uscita")
    vm.viewModelScope.cancel()
    session.value = session.value!!.copy(loginId = "secondo")
    assertTrue(restore(vm).state.value.replyDrafts.isEmpty())
  }
}
