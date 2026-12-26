package dev.antigravity.classevivaexpressive.feature.communications

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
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
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CommunicationsRestoreTest {
  private val dispatcher = UnconfinedTestDispatcher(TestCoroutineScheduler())
  private val repository = mockk<CommunicationsRepository>(relaxed = true)
  private val dashboard = mockk<DashboardRepository>()
  private val agenda = mockk<AgendaRepository>()
  private val session = MutableStateFlow<UserSession?>(UserSession("", "s1", "", StudentProfile()))
  private val year = MutableStateFlow(SchoolYearRef(2026, 2027))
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
    val vm = CommunicationsViewModel(repository, dashboard, agenda)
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
    vm.updateReplyDraft("c1", "Parteciperò")
    vm.dismissDetail()
    val restored = restore(vm)
    assertEquals("Parteciperò", restored.state.value.replyDrafts["c1"])
    coVerify(exactly = 0) { repository.replyToCommunication(any(), any()) }
  }

  @Test
  fun interruptedReplyKeepsItsTextWithoutAnotherSubmission() = runTest(dispatcher) {
    val pending = CompletableDeferred<Result<CommunicationDetail>>()
    coEvery { repository.replyToCommunication(detail, "Sì") } coAnswers { pending.await() }
    val vm = open()
    vm.updateReplyDraft("c1", "Sì")
    vm.reply(detail, "Sì")
    val restored = restore(vm)
    assertEquals("Sì", restored.state.value.replyDrafts["c1"])
    assertFalse(restored.state.value.isSubmittingAction)
    coVerify(exactly = 1) { repository.replyToCommunication(any(), any()) }
  }

  @Test
  fun registeredReplyRemovesTheLocalDraftEvenIfTheNextReadingIsIncomplete() = runTest(dispatcher) {
    val vm = open()
    vm.updateReplyDraft("c1", "Sì")
    coEvery { repository.getCommunicationDetail("c1", "CIR") } returns Result.success(detail.copy(replyText = "No"))
    vm.openCommunication("c1", "CIR")
    assertEquals("No", vm.state.value.selectedCommunication?.replyText)
    assertNull(vm.state.value.replyDrafts["c1"])
    coEvery { repository.getCommunicationDetail("c1", "CIR") } returns Result.success(detail)
    assertNull(restore(vm).state.value.replyDrafts["c1"])
  }
}
