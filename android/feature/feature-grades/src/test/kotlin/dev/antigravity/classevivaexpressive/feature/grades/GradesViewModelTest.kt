package dev.antigravity.classevivaexpressive.feature.grades

import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import app.cash.turbine.test
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestCoroutineScheduler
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

@OptIn(ExperimentalCoroutinesApi::class)
class GradesViewModelTest {

  private val testDispatcher = UnconfinedTestDispatcher(TestCoroutineScheduler())
  private val gradesRepository = mockk<GradesRepository>(relaxed = true)
  private val dashboardRepository = mockk<DashboardRepository>(relaxed = true)
  private val schoolYearRepository = mockk<SchoolYearRepository>(relaxed = true)
  private val currentYear = SchoolYearRef(2025, 2026)
  private val previousYear = SchoolYearRef(2024, 2025)

  @Before fun setUp() {
    Dispatchers.setMain(testDispatcher)
    every { dashboardRepository.observeSyncStatus() } returns flowOf(SyncStatus())
    every { dashboardRepository.latestDashboard() } returns null
    every { schoolYearRepository.observeSelectedSchoolYear() } returns flowOf(currentYear)
    every { schoolYearRepository.observeAvailableSchoolYears() } returns flowOf(listOf(currentYear, previousYear))
  }
  @After fun tearDown() { Dispatchers.resetMain() }

  private fun buildViewModel() = GradesViewModel(gradesRepository, dashboardRepository, schoolYearRepository)

  @Test
  fun aPageThatOpensStartsFromTheLastKnownSync() {
    stubEmptyGrades()
    val last = SyncStatus(state = SyncState.PARTIAL, lastSuccessfulSyncEpochMillis = 1_797_500_000_000)
    every { dashboardRepository.latestDashboard() } returns DashboardSnapshot(syncStatus = last)
    every { dashboardRepository.observeSyncStatus() } returns emptyFlow()

    assertEquals(last, buildViewModel().state.value.syncStatus)
  }

  /** La pagina mostra solo il segno nella barra: per quello la Home non si calcola. */
  @Test
  fun theSyncStatusArrivesWithoutComputingTheHome() = runTest {
    stubEmptyGrades()
    val running = SyncStatus(state = SyncState.SYNCING, message = "Sincronizzazione in corso")
    every { dashboardRepository.observeSyncStatus() } returns flowOf(running)

    buildViewModel().state.test {
      assertEquals(running, awaitItem().syncStatus)
      cancelAndIgnoreRemainingEvents()
    }
    verify(exactly = 0) { dashboardRepository.observeDashboard() }
  }

  private fun stubEmptyGrades() {
    every { gradesRepository.observeGrades() } returns flowOf(emptyList())
    every { gradesRepository.observePeriods() } returns flowOf(emptyList())
    every { gradesRepository.observeSeenGradeStates() } returns flowOf(emptyList())
    every { gradesRepository.observeSubjectGoals() } returns flowOf(emptyList())
  }

  @Test
  fun initialState_hasEmptyGradesList() = runTest {
    every { gradesRepository.observeGrades() } returns flowOf(emptyList())
    every { gradesRepository.observePeriods() } returns flowOf(emptyList())
    every { gradesRepository.observeSeenGradeStates() } returns flowOf(emptyList())
    every { gradesRepository.observeSubjectGoals() } returns flowOf(emptyList())

    val vm = buildViewModel()

    vm.state.test {
      val state = awaitItem()
      assertTrue(state.grades.isEmpty())
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun gradesFromRepository_areExposedInState() = runTest {
    val grade = Grade(id = "g1", subject = "Matematica", valueLabel = "8", numericValue = 8.0, date = "2026-03-20", type = "Scritto")
    every { gradesRepository.observeGrades() } returns flowOf(listOf(grade))
    every { gradesRepository.observePeriods() } returns flowOf(emptyList())
    every { gradesRepository.observeSeenGradeStates() } returns flowOf(emptyList())
    every { gradesRepository.observeSubjectGoals() } returns flowOf(emptyList())

    val vm = buildViewModel()

    vm.state.test {
      val state = awaitItem()
      assertEquals(1, state.grades.size)
      assertEquals("g1", state.grades.first().id)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun selectPeriod_updatesPeriodCodeInState() = runTest {
    every { gradesRepository.observeGrades() } returns flowOf(emptyList())
    every { gradesRepository.observePeriods() } returns flowOf(emptyList())
    every { gradesRepository.observeSeenGradeStates() } returns flowOf(emptyList())
    every { gradesRepository.observeSubjectGoals() } returns flowOf(emptyList())

    val vm = buildViewModel()

    vm.state.test {
      awaitItem() // initial
      vm.selectPeriod("P2")
      val updated = awaitItem()
      assertEquals("P2", updated.selectedPeriodCode)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun refresh_callsRepositoryRefresh() = runTest {
    every { gradesRepository.observeGrades() } returns flowOf(emptyList())
    every { gradesRepository.observePeriods() } returns flowOf(emptyList())
    every { gradesRepository.observeSeenGradeStates() } returns flowOf(emptyList())
    every { gradesRepository.observeSubjectGoals() } returns flowOf(emptyList())
    coEvery { gradesRepository.refreshGrades(any()) } returns Result.success(emptyList())

    val vm = buildViewModel()
    vm.refresh()

    coVerify { gradesRepository.refreshGrades(force = true) }
  }

  @Test
  fun openGrade_markGradeSeenInRepository() = runTest {
    every { gradesRepository.observeGrades() } returns flowOf(emptyList())
    every { gradesRepository.observePeriods() } returns flowOf(emptyList())
    every { gradesRepository.observeSeenGradeStates() } returns flowOf(emptyList())
    every { gradesRepository.observeSubjectGoals() } returns flowOf(emptyList())

    val vm = buildViewModel()
    vm.openGrade("g1")

    coVerify { gradesRepository.markGradeSeen("g1") }
  }

  @Test
  fun schoolYears_areExposedInState() = runTest {
    stubEmptyGrades()

    val vm = buildViewModel()

    vm.state.test {
      val state = expectMostRecentItem()
      assertEquals(currentYear, state.selectedSchoolYear)
      assertEquals(listOf(currentYear, previousYear), state.availableSchoolYears)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun schoolYearSourceThatNeverEmits_doesNotHoldBackGrades() = runTest {
    val grade = Grade(id = "g1", subject = "Matematica", valueLabel = "8", numericValue = 8.0, date = "2026-03-20", type = "Scritto")
    every { gradesRepository.observeGrades() } returns flowOf(listOf(grade))
    every { gradesRepository.observePeriods() } returns flowOf(emptyList())
    every { gradesRepository.observeSeenGradeStates() } returns flowOf(emptyList())
    every { gradesRepository.observeSubjectGoals() } returns flowOf(emptyList())
    every { schoolYearRepository.observeSelectedSchoolYear() } returns emptyFlow()
    every { schoolYearRepository.observeAvailableSchoolYears() } returns emptyFlow()

    val vm = buildViewModel()

    vm.state.test {
      val state = expectMostRecentItem()
      assertEquals(listOf("g1"), state.grades.map { it.id })
      assertNull(state.selectedSchoolYear)
      assertTrue(state.availableSchoolYears.isEmpty())
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun selectSchoolYear_switchesYearResetsPeriodAndRefreshes() = runTest {
    stubEmptyGrades()
    coEvery { gradesRepository.refreshGrades(any()) } returns Result.success(emptyList())

    val vm = buildViewModel()

    vm.state.test {
      vm.selectPeriod("P2")
      assertEquals("P2", expectMostRecentItem().selectedPeriodCode)

      vm.selectSchoolYear(previousYear)

      assertNull(expectMostRecentItem().selectedPeriodCode)
      cancelAndIgnoreRemainingEvents()
    }
    coVerify { schoolYearRepository.selectSchoolYear(previousYear) }
    // Una volta all'avvio e una dopo il cambio d'anno.
    coVerify(exactly = 2) { gradesRepository.refreshGrades(force = false) }
  }
}
