package dev.antigravity.classevivaexpressive

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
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
import org.junit.Assert.assertNotEquals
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

class BoardUploadUiTest : PageTest() {
  private fun detail(id: String) = CommunicationDetail(
    communication = Communication(id, id, "CIR", "Circolare $id", "Testo", "Scuola", "2026-12-10", true),
    content = "Testo",
    fileUploadUrl = "https://scuola.test/$id",
    sourceStudentId = "studente",
    sourceSchoolYearId = "2026-2027",
  )

  @Test
  @Config(qualifiers = "en-rUS-w1280dp-h800dp-xhdpi")
  fun cancelledPickerCannotConsumeTheNextChoice() {
    val first = detail("a")
    val repository = mockk<CommunicationsRepository>(relaxed = true)
    every { repository.observeCommunications() } returns flowOf(listOf(first.communication))
    every { repository.observeNotes() } returns flowOf(emptyList())
    coEvery { repository.getCommunicationDetail("a", "CIR") } returns Result.success(first)
    coEvery { repository.refreshCommunications(any()) } returns Result.success(emptyList())
    val dashboard = mockk<DashboardRepository>(relaxed = true)
    every { dashboard.observeSyncStatus() } returns flowOf(SyncStatus())
    every { dashboard.latestDashboard() } returns null
    val vm = boardViewModel(repository, dashboard)
    show { CommunicationsRoute(viewModel = vm) }
    vm.openCommunication("a", "CIR")
    advance(1_500)
    tap("Carica file")
    val old = shadowOf(compose.activity).nextStartedActivityForResult
    compose.runOnUiThread { shadowOf(compose.activity).receiveResult(old.intent, Activity.RESULT_CANCELED, null) }
    advance(500)
    tap("Carica file")
    val next = shadowOf(compose.activity).nextStartedActivityForResult
    assertNotEquals(old.requestCode, next.requestCode)
    val uri = Uri.parse("content://scuola.test/vecchio.pdf")
    shadowOf(compose.activity.applicationContext.contentResolver).registerInputStreamSupplier(uri) { byteArrayOf(1).inputStream() }
    compose.runOnUiThread {
      compose.activity.activityResultRegistry.dispatchResult(old.requestCode, Activity.RESULT_OK, Intent().setData(uri))
      compose.activity.activityResultRegistry.dispatchResult(next.requestCode, Activity.RESULT_CANCELED, null)
    }
    advance(500)
    coVerify(exactly = 0) { repository.uploadCommunicationFile(any(), any(), any(), any()) }
  }

  @Test
  @Config(qualifiers = "en-rUS-w1280dp-h800dp-xhdpi")
  fun pickerReturnsToOriginalNoticeOnceAfterScreenRecreation() {
    val first = detail("a")
    val next = detail("b")
    val repository = mockk<CommunicationsRepository>(relaxed = true)
    every { repository.observeCommunications() } returns flowOf(listOf(first.communication, next.communication))
    every { repository.observeNotes() } returns flowOf(emptyList())
    coEvery { repository.refreshCommunications(any()) } returns Result.success(emptyList())
    coEvery { repository.getCommunicationDetail("a", "CIR") } returns Result.success(first)
    coEvery { repository.getCommunicationDetail("b", "CIR") } returns Result.success(next)
    var sent = false
    coEvery { repository.uploadCommunicationFile(any(), any(), any(), any()) } coAnswers { sent = true; Result.success(first) }
    val dashboard = mockk<DashboardRepository>(relaxed = true)
    every { dashboard.observeSyncStatus() } returns flowOf(SyncStatus())
    every { dashboard.latestDashboard() } returns null
    val vm = boardViewModel(repository, dashboard)
    val visible = mutableStateOf(true)
    show {
      val saved = rememberSaveableStateHolder()
      if (visible.value) saved.SaveableStateProvider("board") {
        CommunicationsRoute(viewModel = vm)
      }
    }
    vm.openCommunication("a", "CIR")
    advance(1_500)
    tap("Carica file")
    val picker = shadowOf(compose.activity).nextStartedActivityForResult
    assertEquals(Intent.ACTION_OPEN_DOCUMENT, picker.intent.action)

    // Come al cambio di lingua, restano il ViewModel e lo stato salvabile del launcher.
    visible.value = false
    advance(300)
    vm.openCommunication("b", "CIR")
    visible.value = true
    advance(1_500)
    val uri = Uri.parse("content://scuola.test/modulo.pdf")
    val bytes = byteArrayOf(1, 2, 3)
    shadowOf(compose.activity.applicationContext.contentResolver).registerInputStreamSupplier(uri) { bytes.inputStream() }
    compose.runOnUiThread {
      shadowOf(compose.activity).receiveResult(picker.intent, Activity.RESULT_OK, Intent().setData(uri))
    }
    // Il file si legge su un altro filo e poi torna qui: si aspetta lui, non un tempo dell'orologio finto.
    val limit = System.nanoTime() + 10_000_000_000L
    while (!sent && System.nanoTime() < limit) { Thread.sleep(10); advance(16) }

    coVerify(exactly = 1) { repository.uploadCommunicationFile(first, any(), any(), bytes) }
    coVerify(exactly = 1) { repository.uploadCommunicationFile(any(), any(), any(), any()) }
    assertEquals("b", vm.state.value.selectedCommunication?.communication?.id)
  }
}
