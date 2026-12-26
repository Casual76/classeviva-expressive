package dev.antigravity.classevivaexpressive

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.unit.dp
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentAsset
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentKind
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.RepositoryRefreshMetadata
import dev.antigravity.classevivaexpressive.feature.dashboard.DocumentDetailRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.DocumentsRoute
import dev.antigravity.classevivaexpressive.feature.dashboard.DocumentsViewModel
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.MenuBook
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config

@Config(qualifiers = "en-rUS-w1280dp-h900dp-xhdpi")
class DocumentPaneTest : PageTest() {
  private val width = mutableStateOf(1_000.dp)
  private val pages = mutableListOf<String>()
  private var exits = 0

  private fun openReport() {
    val report = DocumentItem("pagella", "Primo periodo", "PDF", DocumentKind.SCHOOL_REPORT)
    val repository = mockk<DocumentsRepository>()
    every { repository.observeDocuments() } returns flowOf(listOf(report))
    every { repository.observeSchoolbooks() } returns flowOf(emptyList())
    every { repository.observeDocumentsRefreshMetadata() } returns flowOf(RepositoryRefreshMetadata())
    every { repository.observeSchoolbooksRefreshMetadata() } returns flowOf(RepositoryRefreshMetadata())
    coEvery { repository.refreshDocuments(any()) } returns Result.success(listOf(report))
    val vm = DocumentsViewModel(repository)
    show {
      BackHandler { exits++ }
      Box(Modifier.width(width.value)) {
        AdaptiveListDetail(
          ambient = FeatureIdentity.Documents.ambient(),
          emptyTitle = "Nessun documento aperto",
          emptyMessage = "Scegli una pagella.",
          emptyIcon = FluidIcons.MenuBook,
          onOpenPage = { pages += it },
          list = { inPane, selectedId, onOpen ->
            DocumentsRoute(onOpenDocument = onOpen, inPane = inPane, selectedId = selectedId, viewModel = vm)
          },
          detail = { DocumentDetailRoute(documentId = it, onBack = null, viewModel = vm) },
        )
      }
    }
    tap("Primo periodo")
    button("Chiudi il dettaglio").assertExists()
  }

  @Test
  fun switchingToBooksCancelsDirectOpenOnPhone() {
    val report = DocumentItem("pagella", "Primo periodo", "PDF", DocumentKind.SCHOOL_REPORT)
    val repository = mockk<DocumentsRepository>()
    every { repository.observeDocuments() } returns flowOf(listOf(report))
    every { repository.observeSchoolbooks() } returns flowOf(emptyList())
    every { repository.observeDocumentsRefreshMetadata() } returns flowOf(RepositoryRefreshMetadata())
    every { repository.observeSchoolbooksRefreshMetadata() } returns flowOf(RepositoryRefreshMetadata())
    coEvery { repository.refreshDocuments(any()) } returns Result.success(listOf(report))
    val pending = CompletableDeferred<Result<DocumentAsset>>()
    coEvery { repository.openDocument(report) } coAnswers { pending.await() }
    val vm = DocumentsViewModel(repository)
    show { Box(Modifier.width(600.dp)) { DocumentsRoute(viewModel = vm) } }
    tap("Primo periodo")
    assertEquals(report.id, vm.state.value.openingDocumentId)
    tap("Libri")
    assertEquals(null, vm.state.value.openingDocumentId)
    pending.complete(Result.failure(IllegalStateException("Lettura tardiva")))
    advance(500)
    assertEquals(null, vm.state.value.lastError)
  }

  @Test
  fun narrowingAfterSwitchingToBooksDoesNotReopenTheReport() {
    openReport()
    tap("Libri")
    width.value = 600.dp
    advance(1_500)
    assertEquals(emptyList<String>(), pages)
    button("Libri").assertIsSelected()
  }

  @Test
  fun backAfterSwitchingToBooksLeavesOnFirstPress() {
    openReport()
    tap("Libri")
    compose.activity.onBackPressedDispatcher.onBackPressed()
    advance(500)
    assertEquals(1, exits)
  }

  @Test
  fun narrowingWithTheReportStillOpenShowsItsPageOnce() {
    openReport()
    width.value = 600.dp
    advance(1_500)
    assertEquals(listOf("pagella"), pages)
  }
}
