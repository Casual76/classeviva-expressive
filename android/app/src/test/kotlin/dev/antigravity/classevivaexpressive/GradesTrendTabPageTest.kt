package dev.antigravity.classevivaexpressive

import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRepository
import dev.antigravity.classevivaexpressive.feature.grades.GradesRoute
import dev.antigravity.classevivaexpressive.feature.grades.GradesViewModel
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertFalse
import org.junit.Test

/** «Andamento» in Voti con un solo voto blu: niente da disegnare, ma la scheda lo dice invece di restare bianca. */
class GradesTrendTabPageTest : PageTest() {
  private fun open(color: String) {
    val repository = mockk<GradesRepository>(relaxed = true)
    every { repository.observeGrades() } returns flowOf(
      listOf(Grade(id = "g1", subject = "Fisica", valueLabel = "4", numericValue = 4.0, date = "2026-09-20", type = "Scritto", color = color)),
    )
    every { repository.observePeriods() } returns flowOf(emptyList())
    every { repository.observeSeenGradeStates() } returns flowOf(emptyList())
    every { repository.observeSubjectGoals() } returns flowOf(emptyList())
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
    tap("Andamento")
  }

  @Test
  fun withOnlyABlueGradeItSaysWhyThereIsNoChart() {
    open(color = "blue")
    assertShown("Nessun voto che fa media")
  }

  @Test
  fun aGradeThatCountsIsDrawn() {
    open(color = "red")
    assertShown("Andamento del periodo")
    assertFalse(words().contains("Nessun voto che fa media"))
  }
}
