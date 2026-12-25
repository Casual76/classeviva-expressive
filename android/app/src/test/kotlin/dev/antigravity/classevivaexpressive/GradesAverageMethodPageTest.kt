package dev.antigravity.classevivaexpressive

import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRepository
import dev.antigravity.classevivaexpressive.feature.grades.GradesRoute
import dev.antigravity.classevivaexpressive.feature.grades.GradesViewModel
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertFalse
import org.junit.Test
import org.robolectric.annotation.Config

/** In Voti la media si spiega da sola: la riga sotto si apre e dice perche' non e' quella di tutti i voti insieme. */
@Config(qualifiers = "en-rUS-w360dp-h900dp-xhdpi")
class GradesAverageMethodPageTest : PageTest() {
  private val row = "Come si calcola la media"

  private fun grade(id: String, subject: String, value: Double, period: String) = Grade(
    id = id, subject = subject, valueLabel = "$value", numericValue = value, date = "2026-11-10", type = "Orale", periodCode = period,
  )

  private fun open(grades: List<Grade>) {
    val repository = mockk<GradesRepository>(relaxed = true)
    every { repository.observeGrades() } returns flowOf(grades)
    every { repository.observePeriods() } returns flowOf(
      listOf(Period(code = "Q1", order = 1, description = "Primo", label = "1° periodo", isFinal = false, startDate = "2026-09-10", endDate = "2027-01-31")),
    )
    every { repository.observeSeenGradeStates() } returns flowOf(emptyList())
    every { repository.observeSubjectGoals() } returns flowOf(emptyList())
    // Un oggetto vero e non un mock: dello stato della sincronizzazione la pagina legge quello che le serve.
    val dashboard = object : DashboardRepository {
      override fun observeDashboard() = flowOf(DashboardSnapshot())
      override suspend fun refreshDashboard(force: Boolean) = Result.success(DashboardSnapshot())
      override suspend fun refreshMoreHub(force: Boolean) = Result.success(DashboardSnapshot())
    }
    val years = mockk<SchoolYearRepository>(relaxed = true)
    every { years.observeSelectedSchoolYear() } returns flowOf()
    every { years.observeAvailableSchoolYears() } returns flowOf()
    val viewModel = GradesViewModel(repository, dashboard, years)
    show { GradesRoute(viewModel = viewModel) }
  }

  @Test
  fun theExplanationOpensUnderTheAverage() {
    open(listOf(grade("m1", "Matematica", 6.0, "Q1"), grade("m2", "Matematica", 7.0, "Q1"), grade("s1", "Storia", 9.0, "Q1")))
    val note = "Ogni materia conta una volta. Con tutti i voti insieme sarebbe 7,33."
    assertFalse("chiusa finche' non la si tocca", words().contains(note))
    tap(row)
    assertShown(note)
  }

  @Test
  fun withOneSubjectThereIsNoRow() {
    open(listOf(grade("m1", "Matematica", 6.0, "Q1"), grade("m2", "Matematica", 7.0, "Q1")))
    assertShown("Matematica")
    assertGone(row)
  }
}
