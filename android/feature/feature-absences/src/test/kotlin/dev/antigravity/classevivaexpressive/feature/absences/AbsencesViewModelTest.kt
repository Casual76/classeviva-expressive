package dev.antigravity.classevivaexpressive.feature.absences

import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.classevivaexpressive.core.domain.model.AbsencesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
class AbsencesViewModelTest {

  private val testDispatcher = UnconfinedTestDispatcher()
  private val absencesRepository = mockk<AbsencesRepository>(relaxed = true)
  private val lessonsRepository = mockk<LessonsRepository>(relaxed = true)
  private val homeworkRepository = mockk<HomeworkRepository>(relaxed = true)
  private val materialsRepository = mockk<MaterialsRepository>(relaxed = true)
  private val absencesFlow = MutableStateFlow<List<AbsenceRecord>>(emptyList())

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    every { absencesRepository.observeAbsences() } returns absencesFlow
    coEvery { absencesRepository.refreshAbsences(any()) } returns Result.success(emptyList())
    stubContext()
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun stubContext(
    lessons: List<Lesson> = emptyList(),
    homeworks: List<Homework> = emptyList(),
    materials: List<MaterialItem> = emptyList(),
    template: TimetableTemplate? = TimetableTemplate(),
  ) {
    every { lessonsRepository.observeLessons() } returns flowOf(lessons)
    every { homeworkRepository.observeHomeworks() } returns flowOf(homeworks)
    every { materialsRepository.observeMaterials() } returns flowOf(materials)
    every { lessonsRepository.observeTimetableTemplate() } returns (template?.let { flowOf(it) } ?: emptyFlow())
  }

  /** Lo stato si legge da `state.value`: un collettore in background tiene viva la condivisione. */
  private fun TestScope.buildViewModel(): AbsencesViewModel {
    val vm = AbsencesViewModel(absencesRepository, lessonsRepository, homeworkRepository, materialsRepository)
    backgroundScope.launch(testDispatcher) { vm.state.collect {} }
    advanceUntilIdle()
    return vm
  }

  private fun absence(
    id: String,
    date: String,
    type: AbsenceType = AbsenceType.ABSENCE,
    justified: Boolean = false,
    canJustify: Boolean = true,
  ) = AbsenceRecord(id = id, date = date, type = type, justified = justified, canJustify = canJustify)

  // ─── Caricamento ─────────────────────────────────────────────────────────

  @Test
  fun absencesFromRepository_areSplitIntoPendingAndHistory() = runTest(testDispatcher) {
    absencesFlow.value = listOf(
      absence("p1", "2026-11-03"),
      absence("h1", "2026-11-04", justified = true),
      absence("p2", "2026-11-05", AbsenceType.LATE, canJustify = false),
    )
    val vm = buildViewModel()

    val state = vm.state.value
    assertEquals(3, state.absences.size)
    assertEquals(listOf("p2", "p1"), state.pending.map { it.id })
    assertEquals(listOf("h1"), state.history.map { it.id })
    assertEquals(2, state.typeCounts[AbsenceType.ABSENCE])
    assertEquals(1, state.typeCounts[AbsenceType.LATE])
  }

  @Test
  fun initialState_hasEmptyLists() = runTest(testDispatcher) {
    val vm = buildViewModel()
    assertTrue(vm.state.value.absences.isEmpty())
    assertTrue(vm.state.value.pending.isEmpty())
  }

  @Test
  fun budget_isComputedFromTheTimetableTemplate() = runTest(testDispatcher) {
    val template = TimetableTemplate(
      slots = (1..5).flatMap { day ->
        (0 until 6).map { hour -> TemplateSlot(dayOfWeek = day, time = "%02d:00".format(8 + hour), durationMinutes = 60, subject = "S") }
      },
    )
    stubContext(template = template)
    absencesFlow.value = listOf(absence("a", "2026-11-02"), absence("b", "2026-11-09"))
    val vm = buildViewModel()

    val budget = vm.state.value.budget
    assertNotNull(budget)
    // Due lunedi' da 6 ore su 30 ore a settimana per 33 settimane.
    assertEquals(12.0, budget!!.estimatedHoursMissed, 0.001)
    assertEquals(247.5, budget.estimatedAnnualHoursLimit, 0.001)
    assertFalse(budget.isWarning)
  }

  @Test
  fun budget_waitsForTheTemplateButTheListDoesNot() = runTest(testDispatcher) {
    stubContext(template = null)
    absencesFlow.value = listOf(absence("a", "2026-11-02"))
    val vm = buildViewModel()

    assertNull(vm.state.value.budget)
    assertEquals(1, vm.state.value.absences.size)
  }

  // ─── Filtri e calendario ─────────────────────────────────────────────────

  @Test
  fun typeFilter_filtersPendingHistoryAndCalendar() = runTest(testDispatcher) {
    absencesFlow.value = listOf(
      absence("p-abs", "2026-11-03"),
      absence("p-late", "2026-11-04", AbsenceType.LATE),
      absence("h-abs", "2026-10-03", justified = true),
      absence("h-exit", "2026-10-04", AbsenceType.EXIT, justified = true),
    )
    val vm = buildViewModel()

    vm.setTypeFilter(setOf(AbsenceType.LATE, AbsenceType.EXIT))
    advanceUntilIdle()

    val state = vm.state.value
    assertEquals(listOf("p-late"), state.pending.map { it.id })
    assertEquals(listOf("h-exit"), state.history.map { it.id })
    // Nel calendario ci sono anche quelle da giustificare.
    assertEquals(setOf(LocalDate.of(2026, 10, 4), LocalDate.of(2026, 11, 4)), state.calendarDays.keys)
    vm.selectCalendarDate("2026-11-04")
    advanceUntilIdle()
    assertEquals(listOf("p-late"), vm.state.value.selectedDayAbsences.map { it.id })
    // Le pillole contano sempre tutto l'anno, non il filtro.
    assertEquals(2, state.typeCounts[AbsenceType.ABSENCE])

    vm.setTypeFilter(emptySet())
    advanceUntilIdle()
    assertEquals(2, vm.state.value.history.size)
  }

  @Test
  fun calendar_marksEveryDayAndShowsTheTappedOne() = runTest(testDispatcher) {
    absencesFlow.value = listOf(
      absence("pending", "2026-11-03"),
      absence("late", "2026-10-06", AbsenceType.LATE, justified = true),
      absence("exit", "2026-10-06", AbsenceType.EXIT, justified = true),
      absence("abs", "2026-10-07", justified = true),
    )
    val vm = buildViewModel()

    vm.setViewMode(AbsencesViewMode.Calendar)
    vm.selectCalendarDate("2026-10-06")
    advanceUntilIdle()

    val state = vm.state.value
    assertEquals(AbsencesViewMode.Calendar, state.viewMode)
    // L'elenco non ripete quella da giustificare, il calendario si': un mese senza il 3 novembre direbbe che c'eri.
    assertFalse("pending" in state.history.map { it.id })
    assertEquals(AbsenceType.ABSENCE, state.calendarDays.getValue(LocalDate.of(2026, 11, 3)).dominant)
    assertEquals(AbsenceType.EXIT, state.calendarDays.getValue(LocalDate.of(2026, 10, 6)).dominant)
    assertEquals(AbsenceType.ABSENCE, state.calendarDays.getValue(LocalDate.of(2026, 10, 7)).dominant)
    assertEquals(setOf("late", "exit"), state.selectedDayAbsences.map { it.id }.toSet())

    vm.selectCalendarDate(null)
    advanceUntilIdle()
    assertTrue(vm.state.value.selectedDayAbsences.isEmpty())
  }

  // ─── «Cosa ho perso» ─────────────────────────────────────────────────────

  @Test
  fun openDetail_correlatesWhatWasMissedThatDay() = runTest(testDispatcher) {
    stubContext(
      lessons = listOf(
        Lesson(id = "l1", subject = "MATEMATICA", date = "2026-11-03", time = "08:00", durationMinutes = 60, topic = "Derivate"),
        Lesson(id = "l2", subject = "STORIA", date = "2026-11-04", time = "08:00", durationMinutes = 60),
      ),
      homeworks = listOf(
        Homework(id = "h1", subject = "MATEMATICA", description = "Es. 3", dueDate = "2026-11-06", assignedDate = "2026-11-03"),
      ),
      materials = listOf(
        MaterialItem(
          id = "m1", teacherId = "t", teacherName = "Rossi", folderId = "f", folderName = "Dispense", title = "Slide",
          objectId = "o", objectType = "file", sharedAt = "2026-11-03", capabilityState = CapabilityState(),
        ),
      ),
    )
    val target = absence("a1", "2026-11-03", justified = true)
    absencesFlow.value = listOf(target)
    val vm = buildViewModel()

    vm.openDetail(target)
    advanceUntilIdle()

    val state = vm.state.value
    assertEquals("a1", state.detailAbsence?.id)
    val missed = state.missedDay!!
    assertEquals(listOf("MATEMATICA"), missed.lessons.map { it.subject })
    assertEquals(listOf("h1"), missed.homeworks.map { it.id })
    assertEquals(listOf("m1"), missed.materials.map { it.id })

    vm.dismissDetail()
    advanceUntilIdle()
    assertNull(vm.state.value.detailAbsence)
    assertNull(vm.state.value.missedDay)
  }

  // ─── Refresh ─────────────────────────────────────────────────────────────

  @Test
  fun refresh_callsRepositoryRefresh() = runTest(testDispatcher) {
    val vm = buildViewModel()
    vm.refresh()
    advanceUntilIdle()

    coVerify { absencesRepository.refreshAbsences(force = true) }
    assertFalse(vm.state.value.isRefreshing)
  }

  @Test
  fun refreshFailure_isShownAsAnInlineNotice() = runTest(testDispatcher) {
    coEvery { absencesRepository.refreshAbsences(any()) } returns Result.failure(Exception("Offline"))
    val vm = buildViewModel()

    assertEquals("Offline", vm.state.value.lastMessage)
    vm.clearMessage()
    advanceUntilIdle()
    assertNull(vm.state.value.lastMessage)

    vm.reportSiteOpenFailure()
    advanceUntilIdle()
    assertEquals("Impossibile aprire il sito.", vm.state.value.lastMessage)
  }
}
