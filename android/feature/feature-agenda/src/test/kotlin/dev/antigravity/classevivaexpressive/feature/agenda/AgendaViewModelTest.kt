package dev.antigravity.classevivaexpressive.feature.agenda

import kotlinx.coroutines.flow.emptyFlow
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import app.cash.turbine.test
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategoryEdit
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaRepository
import dev.antigravity.classevivaexpressive.core.domain.model.CustomEvent
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaViewMode
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.ViewPreferencesRepository
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AgendaViewModelTest {

  private val testDispatcher = UnconfinedTestDispatcher(TestCoroutineScheduler())
  private val agendaRepository = mockk<AgendaRepository>(relaxed = true)
  private val dashboardRepository = mockk<DashboardRepository>(relaxed = true)
  private val viewPreferences = mockk<ViewPreferencesRepository>(relaxed = true)
  private val lessonsRepository = mockk<LessonsRepository>(relaxed = true)
  private val gradesRepository = mockk<GradesRepository>(relaxed = true)

  @Before fun setUp() {
    Dispatchers.setMain(testDispatcher)
    every { dashboardRepository.observeSyncStatus() } returns flowOf(SyncStatus())
    every { dashboardRepository.latestDashboard() } returns null
    every { viewPreferences.observeAgendaViewMode() } returns flowOf(AgendaViewMode.MONTH)
  }
  @After fun tearDown() { Dispatchers.resetMain() }

  private fun buildViewModel() = AgendaViewModel(agendaRepository, dashboardRepository, viewPreferences, lessonsRepository, gradesRepository)

  @Test
  fun aPageThatOpensStartsFromTheLastKnownSync() {
    val last = SyncStatus(state = SyncState.PARTIAL, lastSuccessfulSyncEpochMillis = 1_797_500_000_000)
    every { dashboardRepository.latestDashboard() } returns DashboardSnapshot(syncStatus = last)
    every { dashboardRepository.observeSyncStatus() } returns emptyFlow()

    assertEquals(last, buildViewModel().state.value.syncStatus)
  }

  /** La pagina mostra solo il segno nella barra: per quello la Home non si calcola. */
  @Test
  fun theSyncStatusArrivesWithoutComputingTheHome() = runTest {
    every { agendaRepository.observeAgenda() } returns flowOf(emptyList())
    every { agendaRepository.observeCustomEvents() } returns flowOf(emptyList())
    val running = SyncStatus(state = SyncState.SYNCING, message = "Sincronizzazione in corso")
    every { dashboardRepository.observeSyncStatus() } returns flowOf(running)

    buildViewModel().state.test {
      assertEquals(running, awaitItem().syncStatus)
      cancelAndIgnoreRemainingEvents()
    }
    verify(exactly = 0) { dashboardRepository.observeDashboard() }
  }

  // ─── Caricamento voci agenda ──────────────────────────────────────────────

  @Test
  fun agendaItemsFromRepository_areExposedInState() = runTest {
    val item = AgendaItem(id = "i1", title = "Verifica chimica", subtitle = "Chimica", date = "2026-03-25", category = AgendaCategory.ASSESSMENT)
    every { agendaRepository.observeAgenda() } returns flowOf(listOf(item))
    every { agendaRepository.observeCustomEvents() } returns flowOf(emptyList())

    val vm = buildViewModel()

    vm.state.test {
      val state = awaitItem()
      assertEquals(1, state.items.size)
      assertEquals("i1", state.items.first().id)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun homeworkItemsArePresentInAgendaState() = runTest {
    val homework = AgendaItem(id = "hw1", title = "Compito di fisica", subtitle = "Fisica", date = "2026-03-26", category = AgendaCategory.HOMEWORK)
    every { agendaRepository.observeAgenda() } returns flowOf(listOf(homework))
    every { agendaRepository.observeCustomEvents() } returns flowOf(emptyList())

    val vm = buildViewModel()

    vm.state.test {
      val state = awaitItem()
      assertEquals(AgendaCategory.HOMEWORK, state.items.first().category)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun customEventsFromRepository_areExposedInState() = runTest {
    val event = CustomEvent(id = "c1", title = "Mio evento", description = "Descrizione", subject = "Personale", date = "2026-04-01")
    every { agendaRepository.observeAgenda() } returns flowOf(emptyList())
    every { agendaRepository.observeCustomEvents() } returns flowOf(listOf(event))

    val vm = buildViewModel()

    vm.state.test {
      val state = awaitItem()
      assertEquals(1, state.customEvents.size)
      assertEquals("c1", state.customEvents.first().id)
      cancelAndIgnoreRemainingEvents()
    }
  }

  // ─── Aggiunta evento personalizzato ──────────────────────────────────────

  @Test
  fun addCustomEvent_callsRepositoryWithCorrectData() = runTest {
    every { agendaRepository.observeAgenda() } returns flowOf(emptyList())
    every { agendaRepository.observeCustomEvents() } returns flowOf(emptyList())

    val vm = buildViewModel()
    vm.addCustomEvent(
      title = "Ripetizione",
      description = "Matematica con prof",
      subject = "Matematica",
      date = "2026-04-05",
      time = "15:00",
    )

    coVerify {
      agendaRepository.addCustomEvent(
        match {
          it.title == "Ripetizione" &&
            it.subject == "Matematica" &&
            it.date == "2026-04-05" &&
            it.time == "15:00" &&
            it.category == AgendaCategory.CUSTOM
        },
      )
    }
  }

  @Test
  fun customEventSaveReportsSuccessAfterPersistenceAndKeepsTheChosenCategory() = runTest(testDispatcher) {
    val persisted = CompletableDeferred<Unit>()
    coEvery { agendaRepository.addCustomEvent(any()) } coAnswers {
      persisted.await()
      null
    }
    val vm = buildViewModel()

    vm.eventSaveState.test {
      assertEquals(FluidActionState.Idle, awaitItem())
      repeat(2) {
        vm.saveCustomEvent(
          title = " Ripasso ",
          description = " Esercizi ",
          subject = " Matematica ",
          date = "2026-04-05",
          time = " ",
          category = AgendaCategory.HOMEWORK,
        )
      }

      coVerify(exactly = 1) {
        agendaRepository.addCustomEvent(
          match {
            it.title == "Ripasso" && it.description == "Esercizi" && it.subject == "Matematica" &&
              it.date == "2026-04-05" && it.time == null && it.category == AgendaCategory.HOMEWORK
          },
        )
      }
      assertTrue(awaitItem() is FluidActionState.Working)
      expectNoEvents()
      persisted.complete(Unit)
      assertEquals(FluidActionState.Succeeded, awaitItem())
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun customEventSaveCanBeRetriedAfterRepositoryFailure() = runTest(testDispatcher) {
    coEvery { agendaRepository.addCustomEvent(any()) } throws IllegalStateException("Salvataggio non riuscito")
    val vm = buildViewModel()

    vm.saveCustomEvent("Ripasso", "", "", "2026-04-05", null, AgendaCategory.CUSTOM)
    testDispatcher.scheduler.runCurrent()
    assertEquals(FluidActionState.Failed, vm.eventSaveState.value)

    coEvery { agendaRepository.addCustomEvent(any()) } returns null
    vm.saveCustomEvent("Ripasso", "", "", "2026-04-05", null, AgendaCategory.CUSTOM)
    testDispatcher.scheduler.runCurrent()
    assertEquals(FluidActionState.Succeeded, vm.eventSaveState.value)

    vm.resetEventSaveState()
    assertEquals(FluidActionState.Idle, vm.eventSaveState.value)
  }

  // ─── Modifica ed eliminazione evento personale ───────────────────────────

  @Test
  fun savingAnEditedEvent_updatesItKeepingIdAndCreationDate() = runTest(testDispatcher) {
    val original = CustomEvent(
      id = "custom-7",
      title = "Ripasso",
      description = "",
      subject = "Storia",
      date = "2026-04-05",
      time = "15:00",
      category = AgendaCategory.CUSTOM,
      createdAt = "2026-04-01T10:00",
    )
    val vm = buildViewModel()

    vm.saveCustomEvent(" Ripasso finale ", " Capitoli 3-4 ", "Storia", "2026-04-06", " ", AgendaCategory.HOMEWORK, original)
    testDispatcher.scheduler.runCurrent()

    coVerify(exactly = 1) {
      agendaRepository.updateCustomEvent(
        CustomEvent(
          id = "custom-7",
          title = "Ripasso finale",
          description = "Capitoli 3-4",
          subject = "Storia",
          date = "2026-04-06",
          time = null,
          category = AgendaCategory.HOMEWORK,
          createdAt = "2026-04-01T10:00",
        ),
      )
    }
    coVerify(exactly = 0) { agendaRepository.addCustomEvent(any()) }
    assertEquals(FluidActionState.Succeeded, vm.eventSaveState.value)
  }

  @Test
  fun updateCustomEvent_forwardsToRepository() = runTest(testDispatcher) {
    val event = CustomEvent(id = "custom-1", title = "Gita", description = "", subject = "", date = "2026-05-02")
    val vm = buildViewModel()

    vm.updateCustomEvent(event)
    testDispatcher.scheduler.runCurrent()

    coVerify { agendaRepository.updateCustomEvent(event) }
  }

  @Test
  fun deleteCustomEvent_removesItFromRepository() = runTest(testDispatcher) {
    val vm = buildViewModel()

    vm.deleteCustomEvent("custom-1")
    testDispatcher.scheduler.runCurrent()

    coVerify { agendaRepository.removeCustomEvent("custom-1") }
  }

  @Test
  fun setCategory_persistsSelectedOverride() = runTest {
    every { agendaRepository.observeAgenda() } returns flowOf(emptyList())
    every { agendaRepository.observeCustomEvents() } returns flowOf(emptyList())

    val item = AgendaItem("agenda-42", "Storia", "", "2026-03-26", category = AgendaCategory.ASSESSMENT)
    val edit = AgendaCategoryEdit("student-1", "2025-2026", item)
    every { agendaRepository.beginCategoryEdit(item) } returns edit
    coEvery { agendaRepository.setCategoryOverride(edit, AgendaCategory.HOMEWORK) } returns true
    val vm = buildViewModel()
    vm.openCategory(item)
    vm.setCategory(checkNotNull(vm.categoryEdit), AgendaCategory.HOMEWORK)

    coVerify { agendaRepository.setCategoryOverride(edit, AgendaCategory.HOMEWORK) }
    assertEquals(null, vm.categoryError)
  }

  @Test
  fun categoryPickerExplainsWhyAChangedRowWasNotSaved() = runTest {
    val item = AgendaItem("A", "Storia", "", "2026-03-26", category = AgendaCategory.ASSESSMENT)
    val edit = AgendaCategoryEdit("student-1", "2025-2026", item)
    every { agendaRepository.beginCategoryEdit(item) } returns edit
    coEvery { agendaRepository.setCategoryOverride(edit, AgendaCategory.EVENT) } returns false
    val vm = buildViewModel()
    vm.openCategory(item)
    vm.setCategory(checkNotNull(vm.categoryEdit), AgendaCategory.EVENT)
    assertEquals(null, vm.categoryEdit)
    assertEquals("La voce è cambiata. Riaprila e riprova.", vm.categoryError)
  }

  // ─── Refresh ──────────────────────────────────────────────────────────────

  @Test
  fun refresh_callsRepositoryRefresh() = runTest {
    every { agendaRepository.observeAgenda() } returns flowOf(emptyList())
    every { agendaRepository.observeCustomEvents() } returns flowOf(emptyList())
    coEvery { agendaRepository.refreshAgenda(any()) } returns Result.success(emptyList())

    val vm = buildViewModel()
    vm.refresh()

    coVerify { agendaRepository.refreshAgenda(force = true) }
  }

  @Test
  fun refresh_resetsIsRefreshingWhenComplete() = runTest {
    every { agendaRepository.observeAgenda() } returns flowOf(emptyList())
    every { agendaRepository.observeCustomEvents() } returns flowOf(emptyList())
    coEvery { agendaRepository.refreshAgenda(any()) } returns Result.success(emptyList())

    val vm = buildViewModel()
    vm.refresh()
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(!vm.state.value.isRefreshing)
  }

  // ─── Vista ricordata ──────────────────────────────────────────────────────

  @Test
  fun rememberedWeek_isExposedAsWeekMode() = runTest {
    every { agendaRepository.observeAgenda() } returns flowOf(emptyList())
    every { agendaRepository.observeCustomEvents() } returns flowOf(emptyList())
    every { viewPreferences.observeAgendaViewMode() } returns flowOf(AgendaViewMode.WEEK)

    buildViewModel().state.test {
      assertTrue(awaitItem().weekMode)
      cancelAndIgnoreRemainingEvents()
    }
  }

  // ─── «Ripassa» ────────────────────────────────────────────────────────────

  @Test
  fun reviewSources_combineLessonsAndGrades() = runTest {
    val lesson = Lesson(id = "l1", subject = "STORIA", date = "2026-03-20", time = "09:00", durationMinutes = 60, topic = "Rivoluzione francese")
    val grade = Grade(id = "g1", subject = "STORIA", valueLabel = "7", numericValue = 7.0, date = "2026-03-01", type = "Scritto")
    every { lessonsRepository.observeLessons() } returns flowOf(listOf(lesson))
    every { gradesRepository.observeGrades() } returns flowOf(listOf(grade))

    buildViewModel().reviewSources.test {
      var sources = awaitItem()
      if (sources.lessons.isEmpty()) sources = awaitItem()
      assertEquals(listOf(lesson), sources.lessons)
      assertEquals(listOf(grade), sources.grades)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun choosingTheWeek_isSaved() = runTest {
    buildViewModel().setWeekMode(true)
    coVerify { viewPreferences.setAgendaViewMode(AgendaViewMode.WEEK) }
  }
}
