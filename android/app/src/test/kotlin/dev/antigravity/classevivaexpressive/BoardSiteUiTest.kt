package dev.antigravity.classevivaexpressive

import android.content.Intent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.lifecycle.SavedStateHandle
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaRepository
import dev.antigravity.classevivaexpressive.core.domain.model.AuthRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.classevivaexpressive.feature.communications.CommunicationsRoute
import dev.antigravity.classevivaexpressive.feature.communications.CommunicationsViewModel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

internal fun boardViewModel(repository: CommunicationsRepository, dashboard: DashboardRepository): CommunicationsViewModel {
  val auth = mockk<AuthRepository>()
  every { auth.session } returns MutableStateFlow(UserSession("", "studente", "", StudentProfile()))
  every { auth.observeDataEpoch() } returns flowOf(1L)
  every { auth.authenticationEpoch() } returns 1L
  val years = mockk<SchoolYearRepository>()
  every { years.observeSelectedSchoolYear() } returns flowOf(SchoolYearRef(2026, 2027))
  return CommunicationsViewModel(repository, dashboard, mockk<AgendaRepository>(relaxed = true), SavedStateHandle(), auth, years)
}

class BoardSiteUiTest : PageTest() {
  @Test
  @Config(qualifiers = "it-rIT-w1280dp-h800dp-xhdpi")
  fun anAnswerOpensTheSiteAndNothingIsSent() {
    val page = "https://web.spaggiari.eu/sif/app/default/bacheca_personale.php?com_id=7"
    val detail = CommunicationDetail(
      communication = Communication("a", "a", "CIR", "Circolare a", "Testo", "Scuola", "2026-12-10", true, needsReply = true, needsFile = true),
      content = "Testo", portalDetailUrl = page, sourceStudentId = "studente", sourceSchoolYearId = "2026-2027",
    )
    val repository = mockk<CommunicationsRepository>(relaxed = true)
    every { repository.observeCommunications() } returns flowOf(listOf(detail.communication))
    every { repository.observeNotes() } returns flowOf(emptyList())
    coEvery { repository.getCommunicationDetail("a", "CIR") } returns Result.success(detail)
    coEvery { repository.refreshCommunications(any()) } returns Result.success(emptyList())
    val dashboard = mockk<DashboardRepository>(relaxed = true)
    every { dashboard.observeSyncStatus() } returns flowOf(SyncStatus())
    every { dashboard.latestDashboard() } returns null
    val vm = boardViewModel(repository, dashboard)
    show { CommunicationsRoute(viewModel = vm) }
    vm.openCommunication("a", "CIR")
    advance(1_500)
    for (gone in listOf("Carica file", "Invia risposta", "Scrivi una risposta")) {
      compose.onAllNodes(hasText(gone) and hasClickAction()).assertCountEquals(0)
    }
    tap("Apri il sito")
    val opened = shadowOf(compose.activity).nextStartedActivity
    assertEquals(Intent.ACTION_VIEW, opened.action)
    assertEquals(page, opened.dataString)
    coVerify(exactly = 0) { repository.replyToCommunication(any(), any()) }
    coVerify(exactly = 0) { repository.uploadCommunicationFile(any(), any(), any(), any()) }
  }
}
