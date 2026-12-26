package dev.antigravity.classevivaexpressive.feature.communications

import dev.antigravity.classevivaexpressive.core.domain.model.AgendaRepository
import dev.antigravity.classevivaexpressive.core.domain.model.AuthRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardReply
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
import org.junit.Before
import org.junit.Test

internal fun boardViewModel(
  communications: CommunicationsRepository,
  dashboard: DashboardRepository,
  agenda: AgendaRepository,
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
  return CommunicationsViewModel(communications, dashboard, agenda, auth, years)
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
  private val detail = CommunicationDetail(
    communication = Communication("c1", "c1", "CIR", "Gita", "Testo", "Scuola", "2026-12-10", true, needsAck = true, needsJoin = true),
    content = "Testo",
    signatureChecked = true,
    sourceStudentId = session.value?.studentId,
    sourceSchoolYearId = year.value.id,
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
    val vm = boardViewModel(repository, dashboard, agenda, session, year, epoch)
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect {} }
    vm.openCommunication("c1", "CIR")
    return vm
  }

  @Test
  fun switchingYearOrLogoutDismissesDetailAndClearsMessage() = runTest(dispatcher) {
    val vm = open()
    vm.reportPortalOpenFailure()
    assertEquals("c1", vm.state.value.selectedCommunication?.communication?.id)
    assertEquals("Impossibile aprire il registro.", vm.state.value.lastMessage?.text)

    year.value = SchoolYearRef(2025, 2026)
    assertNull(vm.state.value.selectedCommunication)
    assertNull(vm.state.value.lastMessage)

    vm.openCommunication("c1", "CIR")
    vm.reportPortalOpenFailure()
    session.value = null
    assertNull(vm.state.value.selectedCommunication)
    assertNull(vm.state.value.lastMessage)
  }

  @Test
  fun aNewLoginCannotReceiveTheOldAnswerResult() = runTest(dispatcher) {
    val pending = CompletableDeferred<Result<CommunicationDetail>>()
    coEvery { repository.joinCommunication(detail, true) } coAnswers { pending.await() }
    val vm = open()
    var sent = 0
    vm.join(detail, accept = true) { sent++ }
    epoch.value++
    assertNull(vm.state.value.selectedCommunication)
    pending.complete(Result.success(detail.copy(communication = detail.communication.copy(joinReply = NoticeboardReply.YES))))
    assertNull(vm.state.value.lastMessage)
    assertNull(vm.state.value.selectedCommunication)
    assertNull(vm.state.value.pendingAnswer)
    assertFalse(vm.state.value.isSubmittingAction)
    assertEquals(0, sent)
  }

  @Test
  fun scopeChangeDuringListAcknowledgementDiscardsTheResult() = runTest(dispatcher) {
    val pendingDetail = detail.copy(communication = detail.communication.copy(signReply = NoticeboardReply.PENDING))
    val read = CompletableDeferred<Result<CommunicationDetail>>()
    val vm = open()
    vm.dismissDetail()
    coEvery { repository.getCommunicationDetail("c1", "CIR") } coAnswers { read.await() }
    vm.acknowledgeFromList("c1", "CIR") { error("Non deve confermare dopo il cambio anno") }
    year.value = SchoolYearRef(2025, 2026)
    read.complete(Result.success(pendingDetail))
    coVerify(exactly = 0) { repository.acknowledgeCommunication(any(), any()) }
    assertNull(vm.state.value.selectedCommunication)
    assertNull(vm.state.value.lastMessage)
    assertFalse(vm.state.value.isSubmittingAction)
  }
}
