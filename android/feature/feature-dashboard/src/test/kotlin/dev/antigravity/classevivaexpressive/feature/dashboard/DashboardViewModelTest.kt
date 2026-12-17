package dev.antigravity.classevivaexpressive.feature.dashboard

import kotlinx.coroutines.flow.emptyFlow
import app.cash.turbine.test
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModelTest {

  private val testDispatcher = UnconfinedTestDispatcher(TestCoroutineScheduler())
  private val dashboardRepository = mockk<DashboardRepository>(relaxed = true)
  private val lessonsRepository = mockk<LessonsRepository>(relaxed = true)

  @Before fun setUp() {
    Dispatchers.setMain(testDispatcher)
    every { lessonsRepository.observeTimetableTemplate() } returns flowOf(TimetableTemplate())
    every { dashboardRepository.latestDashboard() } returns null
  }
  @After fun tearDown() { Dispatchers.resetMain() }

  private fun buildViewModel() = DashboardViewModel(dashboardRepository, lessonsRepository)

  @Test
  fun theHomeStartsFromTheLastKnownSnapshot() {
    val last = DashboardSnapshot(profile = StudentProfile(id = "55", name = "Ada", surname = "Lovelace"))
    every { dashboardRepository.latestDashboard() } returns last
    every { dashboardRepository.observeDashboard() } returns emptyFlow()

    assertEquals(last, buildViewModel().state.value.snapshot)
  }

  // ─── Caricamento snapshot dashboard ──────────────────────────────────────

  @Test
  fun dashboardSnapshotFromRepository_isExposedInState() = runTest {
    val profile = StudentProfile(id = "55", name = "Ada", surname = "Lovelace")
    val snapshot = DashboardSnapshot(profile = profile, averageLabel = "8.5")
    every { dashboardRepository.observeDashboard() } returns flowOf(snapshot)

    val vm = buildViewModel()

    vm.state.test {
      val state = awaitItem()
      assertEquals("Ada", state.snapshot.profile.name)
      assertEquals("8.5", state.snapshot.averageLabel)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun initialState_hasDefaultEmptySnapshot() = runTest {
    every { dashboardRepository.observeDashboard() } returns flowOf(DashboardSnapshot())
    coEvery { dashboardRepository.refreshDashboard(any()) } returns Result.success(DashboardSnapshot())

    val vm = buildViewModel()

    vm.state.test {
      val state = awaitItem()
      assertFalse(state.isRefreshing)
      cancelAndIgnoreRemainingEvents()
    }
  }

  // ─── Stato di sync ────────────────────────────────────────────────────────

  @Test
  fun syncStatusIdleInSnapshot_noRefreshingIndicator() = runTest {
    val snapshot = DashboardSnapshot(syncStatus = SyncStatus(state = SyncState.IDLE))
    every { dashboardRepository.observeDashboard() } returns flowOf(snapshot)
    coEvery { dashboardRepository.refreshDashboard(any()) } returns Result.success(snapshot)

    val vm = buildViewModel()

    vm.state.test {
      val state = awaitItem()
      assertFalse(state.isRefreshing)
      assertEquals(SyncState.IDLE, state.snapshot.syncStatus.state)
      cancelAndIgnoreRemainingEvents()
    }
  }

  // ─── Refresh ──────────────────────────────────────────────────────────────

  @Test
  fun refresh_callsRepositoryRefresh() = runTest {
    every { dashboardRepository.observeDashboard() } returns flowOf(DashboardSnapshot())
    coEvery { dashboardRepository.refreshDashboard(any()) } returns Result.success(DashboardSnapshot())

    val vm = buildViewModel()
    vm.refresh()

    coVerify { dashboardRepository.refreshDashboard(force = true) }
  }

  @Test
  fun refresh_leavesRefreshingDisabledAfterCompletion() = runTest {
    every { dashboardRepository.observeDashboard() } returns flowOf(DashboardSnapshot())
    coEvery { dashboardRepository.refreshDashboard(any()) } returns Result.success(DashboardSnapshot())

    val vm = buildViewModel()
    vm.refresh()
    testDispatcher.scheduler.advanceUntilIdle()

    assertFalse(vm.state.value.isRefreshing)
  }

  // ─── Orario tipo (per «Domani») ─────────────────────────────────────────

  @Test
  fun timetableTemplate_isExposedInState() = runTest {
    val template = TimetableTemplate(
      slots = listOf(TemplateSlot(dayOfWeek = 3, time = "08:00", durationMinutes = 60, subject = "MATEMATICA")),
    )
    every { dashboardRepository.observeDashboard() } returns flowOf(DashboardSnapshot())
    every { lessonsRepository.observeTimetableTemplate() } returns flowOf(template)

    val vm = buildViewModel()

    vm.state.test {
      var state = awaitItem()
      while (state.timetable != template) state = awaitItem()
      assertEquals("MATEMATICA", state.timetable.slots.single().subject)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun failingTimetable_doesNotBlockTheDashboard() = runTest {
    every { dashboardRepository.observeDashboard() } returns flowOf(DashboardSnapshot(averageLabel = "7.0"))
    every { lessonsRepository.observeTimetableTemplate() } returns flow { throw IllegalStateException("boom") }

    val vm = buildViewModel()

    vm.state.test {
      var state = awaitItem()
      while (state.snapshot.averageLabel != "7.0") state = awaitItem()
      assertTrue(state.timetable.slots.isEmpty())
      cancelAndIgnoreRemainingEvents()
    }
  }
}
