package dev.antigravity.classevivaexpressive.feature.lessons

import app.cash.turbine.test
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class LessonsViewModelTest {

  private val testDispatcher = UnconfinedTestDispatcher(TestCoroutineScheduler())
  private val lessonsRepository = mockk<LessonsRepository>(relaxed = true)

  @Before fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }
  @After fun tearDown() { Dispatchers.resetMain() }

  private fun buildViewModel() = LessonsViewModel(lessonsRepository)

  @Test
  fun lessonsFromRepository_areExposedInState() = runTest {
    val today = LocalDate.now().toString()
    val lesson = Lesson(id = "l1", subject = "Matematica", date = today, time = "08:00", durationMinutes = 60)
    every { lessonsRepository.observeLessons() } returns flowOf(listOf(lesson))
    every { lessonsRepository.observeTimetableTemplate() } returns flowOf(TimetableTemplate())

    val vm = buildViewModel()

    vm.state.test {
      val state = awaitItem()
      assertEquals(1, state.lessons.size)
      assertEquals("Matematica", state.lessons.first().subject)
      cancelAndIgnoreRemainingEvents()
    }
  }

  /** L'ordine lo da' gia' il registro letto dall'app: un tocco su una cella non riordina tutto l'anno. */
  @Test
  fun tappingASlotKeepsTheSameLessons() = runTest {
    val lessons = listOf("08:00", "09:00", "10:00").map { time ->
      Lesson(id = "l$time", subject = "Matematica", date = "2026-12-10", time = time, durationMinutes = 60)
    }
    val slot = TemplateSlot(dayOfWeek = 4, time = "08:00", durationMinutes = 60, subject = "Matematica")
    every { lessonsRepository.observeLessons() } returns flowOf(lessons)
    every { lessonsRepository.observeTimetableTemplate() } returns flowOf(TimetableTemplate(slots = listOf(slot)))
    val vm = buildViewModel()

    vm.state.test {
      assertSame(lessons, awaitItem().lessons)
      vm.openSlot(slot)
      val opened = awaitItem()
      assertEquals(slot, opened.inspectingSlot)
      assertSame(lessons, opened.lessons)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun timetableTemplate_isExposedInState() = runTest {
    every { lessonsRepository.observeLessons() } returns flowOf(emptyList())
    every { lessonsRepository.observeTimetableTemplate() } returns flowOf(
      TimetableTemplate(
        slots = listOf(
          TemplateSlot(
            dayOfWeek = DayOfWeek.MONDAY.value,
            time = "08:00",
            endTime = "09:00",
            durationMinutes = 60,
            subject = "Fisica",
            confidence = 0.8f,
            sampleCount = 4,
          ),
        ),
        sampledWeeks = 4,
      ),
    )

    val vm = buildViewModel()

    vm.state.test {
      val state = awaitItem()
      assertEquals(1, state.timetableTemplate.slots.size)
      assertEquals(4, state.timetableTemplate.sampledWeeks)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun editingAndResettingAMovedSlotUseItsOriginalOverrideKey() = runTest {
    val original = TemplateSlot(
      dayOfWeek = DayOfWeek.MONDAY.value, time = "08:00", durationMinutes = 60, subject = "Fisica",
    )
    val moved = original.copy(dayOfWeek = DayOfWeek.TUESDAY.value, time = "09:00")
    val edited = moved.copy(room = "Aula 21")
    val originalKey = "1:08:00"
    every { lessonsRepository.observeLessons() } returns flowOf(emptyList())
    every { lessonsRepository.observeTimetableTemplate() } returns flowOf(
      TimetableTemplate(slots = listOf(moved), manualOverrides = mapOf(originalKey to moved)),
    )
    val vm = buildViewModel()

    vm.state.test {
      var loaded = awaitItem()
      while (loaded.timetableTemplate.manualOverrides.isEmpty()) loaded = awaitItem()
      vm.saveSlotOverride(moved, edited)
      vm.deleteSlotOverride(moved)

      coVerify(exactly = 1) { lessonsRepository.saveSlotOverride(originalKey, edited) }
      coVerify(exactly = 1) { lessonsRepository.deleteSlotOverride(originalKey) }
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun aNewRoomWhileInspectingAMovedSlotCannotResetTheOtherLesson() = runTest {
    val art = TemplateSlot(dayOfWeek = 1, time = "09:00", durationMinutes = 60, subject = "Arte", confirmed = true)
    val physics = art.copy(time = "10:00", subject = "Fisica")
    fun moved(first: TemplateSlot) = TimetableTemplate(
      slots = listOf(first, physics), manualOverrides = mapOf("1:08:00" to first, "1:09:00" to physics),
    )
    val shown = MutableStateFlow(moved(art))
    every { lessonsRepository.observeLessons() } returns flowOf(emptyList())
    every { lessonsRepository.observeTimetableTemplate() } returns shown
    val vm = buildViewModel()
    vm.state.test {
      while (awaitItem().timetableTemplate != shown.value) Unit
      vm.openSlot(art)
      val updated = art.copy(room = "A1")
      shown.value = moved(updated)
      while (awaitItem().timetableTemplate != shown.value) Unit
      val days = buildTimetableDaySections(listOf(DayOfWeek.MONDAY), shown.value.slotsByDay())
      val block = findBlockOf(art, days)
      assertEquals(updated, block.primary)
      vm.resetSlots(block.allSlots)
      coVerify(exactly = 0) { lessonsRepository.deleteSlotOverride(any()) }
      vm.dismissSlot()
      vm.openSlot(updated)
      vm.resetSlots(block.allSlots)
      coVerify(exactly = 1) { lessonsRepository.deleteSlotOverride("1:08:00") }
      coVerify(exactly = 0) { lessonsRepository.deleteSlotOverride("1:09:00") }
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun theEditorKeepsTheOriginalReferenceWhenTheTimetableChanges() = runTest {
    val moved = TemplateSlot(dayOfWeek = 1, time = "09:00", durationMinutes = 60, subject = "Arte")
    val first = TimetableTemplate(slots = listOf(moved), manualOverrides = mapOf("1:08:00" to moved))
    val shown = MutableStateFlow(first)
    every { lessonsRepository.observeLessons() } returns flowOf(emptyList())
    every { lessonsRepository.observeTimetableTemplate() } returns shown
    val vm = buildViewModel()
    vm.state.test {
      while (awaitItem().timetableTemplate != first) Unit
      vm.openSlot(moved)
      vm.startEditing(moved)
      shown.value = TimetableTemplate(slots = listOf(moved))
      while (awaitItem().timetableTemplate != shown.value) Unit
      val edited = moved.copy(room = "A1")
      vm.saveSlotOverride(moved, edited)
      coVerify(exactly = 1) { lessonsRepository.saveSlotOverride("1:08:00", edited) }
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun swipeConfirmsEveryHourOfTheBlock_withoutOpeningTheSheet() = runTest {
    val firstHour = TemplateSlot(
      dayOfWeek = DayOfWeek.MONDAY.value, time = "08:00", endTime = "09:00", durationMinutes = 60,
      subject = "Fisica", teacher = "Rossi", confidence = 0.4f,
    )
    val secondHour = firstHour.copy(time = "09:00", endTime = "10:00")
    every { lessonsRepository.observeLessons() } returns flowOf(emptyList())
    every { lessonsRepository.observeTimetableTemplate() } returns flowOf(
      TimetableTemplate(slots = listOf(firstHour, secondHour)),
    )
    val vm = buildViewModel()

    vm.state.test {
      var loaded = awaitItem()
      while (loaded.timetableTemplate.slots.isEmpty()) loaded = awaitItem()
      vm.confirmSlots(listOf(firstHour, secondHour))

      coVerify(exactly = 1) { lessonsRepository.saveSlotOverride("1:08:00", firstHour.copy(confirmed = true)) }
      coVerify(exactly = 1) { lessonsRepository.saveSlotOverride("1:09:00", secondHour.copy(confirmed = true)) }
      testDispatcher.scheduler.advanceUntilIdle()
      assertNull(vm.state.value.inspectingSlot)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun anAlreadyConfirmedSlotIsNotSavedAgain() = runTest {
    val confirmed = TemplateSlot(
      dayOfWeek = DayOfWeek.MONDAY.value, time = "08:00", durationMinutes = 60, subject = "Fisica", confirmed = true,
    )
    every { lessonsRepository.observeLessons() } returns flowOf(emptyList())
    every { lessonsRepository.observeTimetableTemplate() } returns flowOf(TimetableTemplate(slots = listOf(confirmed)))
    val vm = buildViewModel()

    vm.state.test {
      var loaded = awaitItem()
      while (loaded.timetableTemplate.slots.isEmpty()) loaded = awaitItem()
      vm.confirmSlots(listOf(confirmed))

      coVerify(exactly = 0) { lessonsRepository.saveSlotOverride(any(), any()) }
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun confirmingABlockKeepsEachRoomUnlessTheRoomWasChanged() = runTest {
    val first = TemplateSlot(
      dayOfWeek = 1, time = "08:00", endTime = "09:00", durationMinutes = 60,
      subject = "Fisica", teacher = "Rossi", room = "A1",
    )
    val second = first.copy(time = "09:00", endTime = "10:00", room = "Laboratorio")
    val template = TimetableTemplate(slots = listOf(first, second))
    val block = buildTimetableDaySections(listOf(DayOfWeek.MONDAY), template.slotsByDay()).single().blocks.single()
    every { lessonsRepository.observeLessons() } returns flowOf(emptyList())
    every { lessonsRepository.observeTimetableTemplate() } returns flowOf(template)
    val vm = buildViewModel()

    vm.state.test {
      while (awaitItem().timetableTemplate.slots.isEmpty()) Unit
      vm.openSlot(block.primary)
      vm.confirmSlotsWithRoom(block.allSlots, block.displayRoom())
      coVerify(exactly = 1) { lessonsRepository.saveSlotOverride("1:08:00", first.copy(confirmed = true)) }
      coVerify(exactly = 1) { lessonsRepository.saveSlotOverride("1:09:00", second.copy(confirmed = true)) }

      vm.openSlot(block.primary)
      vm.confirmSlotsWithRoom(block.allSlots, " B2 ")
      coVerify(exactly = 1) { lessonsRepository.saveSlotOverride("1:08:00", first.copy(confirmed = true, room = "B2")) }
      coVerify(exactly = 1) { lessonsRepository.saveSlotOverride("1:09:00", second.copy(confirmed = true, room = "B2")) }
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun theSheetConfirmsWithTheTypedRoom_andClosesWhenSaved() = runTest {
    val slot = TemplateSlot(
      dayOfWeek = DayOfWeek.MONDAY.value, time = "08:00", durationMinutes = 60, subject = "Fisica", room = "Aula 3",
    )
    every { lessonsRepository.observeLessons() } returns flowOf(emptyList())
    every { lessonsRepository.observeTimetableTemplate() } returns flowOf(TimetableTemplate(slots = listOf(slot)))
    val vm = buildViewModel()

    vm.state.test {
      var loaded = awaitItem()
      while (loaded.timetableTemplate.slots.isEmpty()) loaded = awaitItem()
      vm.openSlot(slot)
      testDispatcher.scheduler.advanceUntilIdle()
      assertEquals(slot, vm.state.value.inspectingSlot)

      vm.confirmSlotsWithRoom(listOf(slot), "  Lab 2 ")

      coVerify(exactly = 1) {
        lessonsRepository.saveSlotOverride("1:08:00", slot.copy(confirmed = true, room = "Lab 2"))
      }
      testDispatcher.scheduler.advanceUntilIdle()
      assertNull(vm.state.value.inspectingSlot)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun aBlankRoomInTheSheetClearsIt() = runTest {
    val slot = TemplateSlot(
      dayOfWeek = DayOfWeek.MONDAY.value, time = "08:00", durationMinutes = 60, subject = "Fisica", room = "Aula 3",
    )
    every { lessonsRepository.observeLessons() } returns flowOf(emptyList())
    every { lessonsRepository.observeTimetableTemplate() } returns flowOf(TimetableTemplate(slots = listOf(slot)))
    val vm = buildViewModel()

    vm.state.test {
      var loaded = awaitItem()
      while (loaded.timetableTemplate.slots.isEmpty()) loaded = awaitItem()
      vm.confirmSlotsWithRoom(listOf(slot), "   ")

      coVerify(exactly = 1) {
        lessonsRepository.saveSlotOverride("1:08:00", slot.copy(confirmed = true, room = null))
      }
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun editFromTheSheetReplacesItWithTheEditor() = runTest {
    val slot = TemplateSlot(dayOfWeek = DayOfWeek.MONDAY.value, time = "08:00", durationMinutes = 60, subject = "Fisica")
    every { lessonsRepository.observeLessons() } returns flowOf(emptyList())
    every { lessonsRepository.observeTimetableTemplate() } returns flowOf(TimetableTemplate(slots = listOf(slot)))
    val vm = buildViewModel()

    vm.state.test {
      awaitItem()
      vm.openSlot(slot)
      vm.startEditing(slot)
      testDispatcher.scheduler.advanceUntilIdle()
      assertNull(vm.state.value.inspectingSlot)
      assertEquals(slot, vm.state.value.editingSlot)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun initialState_hasEmptyLessonsList() = runTest {
    every { lessonsRepository.observeLessons() } returns flowOf(emptyList())
    every { lessonsRepository.observeTimetableTemplate() } returns flowOf(TimetableTemplate())

    val vm = buildViewModel()

    vm.state.test {
      val state = awaitItem()
      assertTrue(state.lessons.isEmpty())
      assertTrue(state.timetableTemplate.slots.isEmpty())
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun refresh_callsRepositoryRefresh() = runTest {
    every { lessonsRepository.observeLessons() } returns flowOf(emptyList())
    every { lessonsRepository.observeTimetableTemplate() } returns flowOf(TimetableTemplate())
    coEvery { lessonsRepository.refreshLessons(any()) } returns Result.success(emptyList())

    val vm = buildViewModel()
    vm.refresh()

    coVerify { lessonsRepository.refreshLessons(force = true) }
  }

  @Test
  fun refresh_setsErrorMessageOnFailure() = runTest {
    every { lessonsRepository.observeLessons() } returns flowOf(emptyList())
    every { lessonsRepository.observeTimetableTemplate() } returns flowOf(TimetableTemplate())
    coEvery { lessonsRepository.refreshLessons(any()) } returns Result.failure(Exception("Connessione assente"))

    val vm = buildViewModel()

    vm.refresh()
    testDispatcher.scheduler.advanceUntilIdle()

    val job = launch(testDispatcher) { vm.state.collect {} }
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals("Connessione assente", vm.state.value.lastMessage)
    job.cancel()
  }
}
