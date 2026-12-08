package dev.antigravity.classevivaexpressive.feature.lessons

import app.cash.turbine.test
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingTeacher
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Subject
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProfessorsViewModelTest {

  private val testDispatcher = UnconfinedTestDispatcher(TestCoroutineScheduler())
  private val lessonsRepository = mockk<LessonsRepository>(relaxed = true)
  private val gradesRepository = mockk<GradesRepository>(relaxed = true)
  private val materialsRepository = mockk<MaterialsRepository>(relaxed = true)
  private val meetingsRepository = mockk<MeetingsRepository>(relaxed = true)

  @Before fun setUp() {
    Dispatchers.setMain(testDispatcher)
    val lessons = (1..6).map { week ->
      Lesson(
        id = "l$week",
        subject = "MATEMATICA",
        date = java.time.LocalDate.of(2026, 10, 5).plusWeeks(week.toLong()).toString(),
        time = "08:00",
        durationMinutes = 60,
        topic = "Argomento $week",
        teacher = "ROSSI MARIO",
        isSigned = true,
      )
    }
    every { lessonsRepository.observeLessons() } returns flowOf(lessons)
    every { gradesRepository.observeGrades() } returns flowOf(emptyList())
    every { gradesRepository.observeSubjects() } returns flowOf(
      listOf(Subject(id = "s1", description = "MATEMATICA", order = 1, teachers = listOf("ROSSI MARIO"))),
    )
  }

  @After fun tearDown() { Dispatchers.resetMain() }

  private fun buildViewModel() =
    ProfessorsViewModel(lessonsRepository, gradesRepository, materialsRepository, meetingsRepository)

  @Test
  fun failingAccessorySources_doNotBlockProfessors() = runTest {
    every { materialsRepository.observeMaterials() } returns flow { throw IOException("offline") }
    every { meetingsRepository.observeMeetingTeachers() } returns flow { throw IOException("gateway") }

    buildViewModel().state.test {
      var state = awaitItem()
      while (state.professors.isEmpty()) state = awaitItem()
      assertEquals(listOf("ROSSI MARIO"), state.professors.map { it.teacherName })
      val links = state.linksFor("ROSSI MARIO")
      assertTrue(links.materials.isEmpty())
      assertNull(links.meetingTeacher)
      assertEquals(ProfessorRecentLessonsLimit, links.recentLessons.size)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun meetingTeacher_isLinkedToProfessor() = runTest {
    every { materialsRepository.observeMaterials() } returns flowOf(emptyList())
    every { meetingsRepository.observeMeetingTeachers() } returns flowOf(
      listOf(MeetingTeacher(id = "t9", name = "Rossi Mario", subject = "Matematica")),
    )

    buildViewModel().state.test {
      var state = awaitItem()
      while (state.linksFor("ROSSI MARIO").meetingTeacher == null) state = awaitItem()
      assertEquals("t9", state.linksFor("ROSSI MARIO").meetingTeacher?.id)
      cancelAndIgnoreRemainingEvents()
    }
  }
}
