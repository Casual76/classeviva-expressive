package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialAsset
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingBooking
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingSlot
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingTeacher
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.RepositoryRefreshMetadata
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolbookCourse
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SecondaryScreensViewModelTest {

  private val testDispatcher = UnconfinedTestDispatcher(TestCoroutineScheduler())

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun documentsState_exposesSchoolbooksFailureSeparatelyFromAuthenticEmptyDocuments() = runTest(testDispatcher) {
    val repository = mockk<DocumentsRepository>(relaxed = true)
    every { repository.observeDocuments() } returns MutableStateFlow(emptyList<DocumentItem>())
    every { repository.observeSchoolbooks() } returns MutableStateFlow(emptyList<SchoolbookCourse>())
    every { repository.observeDocumentsRefreshMetadata() } returns MutableStateFlow(RepositoryRefreshMetadata())
    every { repository.observeSchoolbooksRefreshMetadata() } returns MutableStateFlow(
      RepositoryRefreshMetadata(
        lastAttemptAtEpochMillis = 20L,
        lastSuccessAtEpochMillis = 10L,
        refreshError = "Libri non disponibili",
      ),
    )
    coEvery { repository.refreshDocuments(any()) } returns Result.success(emptyList())
    val viewModel = DocumentsViewModel(repository)
    val collection = backgroundScope.launch(testDispatcher) { viewModel.state.collect() }

    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(null, viewModel.state.value.documentsRefreshError)
    assertEquals("Libri non disponibili", viewModel.state.value.schoolbooksRefreshError)
    assertTrue(viewModel.state.value.schoolbooksAreStale)
    assertFalse(viewModel.state.value.documentsAreStale)
    collection.cancel()
  }

  @Test
  fun materialLinkDetection_isCaseInsensitive() {
    assertTrue(material(objectType = "LINK").isLinkMaterial())
    assertTrue(material(objectType = "Link").isLinkMaterial())
    assertFalse(material(objectType = "FILE").isLinkMaterial())
  }

  @Test
  fun materialsViewModel_preservesExternalUrlReturnedByRepository() = runTest(testDispatcher) {
    val repository = mockk<MaterialsRepository>(relaxed = true)
    val item = material(objectType = "LINK")
    val expected = MaterialAsset(
      id = item.id,
      title = item.title,
      objectType = item.objectType,
      externalUrl = "https://example.test/resource",
    )
    every { repository.observeMaterials() } returns MutableStateFlow(listOf(item))
    every { repository.observeMaterialsRefreshMetadata() } returns MutableStateFlow(RepositoryRefreshMetadata())
    coEvery { repository.refreshMaterials(any()) } returns Result.success(listOf(item))
    coEvery { repository.openAsset(item) } returns Result.success(expected)
    val viewModel = MaterialsViewModel(repository)
    var received: MaterialAsset? = null

    viewModel.openAsset(item, onAsset = { received = it }, onError = {})
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(expected.externalUrl, received?.externalUrl)
  }

  @Test
  fun materialsViewModel_lateSlowOpenAssetNeverReplacesNewerSelectionOrDismissal() = runTest(testDispatcher) {
    val repository = mockk<MaterialsRepository>(relaxed = true)
    val itemA = material(objectType = "FILE").copy(id = "mat-a", title = "File A")
    val itemB = material(objectType = "FILE").copy(id = "mat-b", title = "File B")
    val assetA = MaterialAsset(id = "mat-a", title = "File A", objectType = "FILE", contentUri = "content://test/a.pdf")
    val assetB = MaterialAsset(id = "mat-b", title = "File B", objectType = "FILE", contentUri = "content://test/b.pdf")
    val slowA = CompletableDeferred<Result<MaterialAsset>>()
    every { repository.observeMaterials() } returns MutableStateFlow(listOf(itemA, itemB))
    every { repository.observeMaterialsRefreshMetadata() } returns MutableStateFlow(RepositoryRefreshMetadata())
    coEvery { repository.refreshMaterials(any()) } returns Result.success(listOf(itemA, itemB))
    coEvery { repository.openAsset(itemA) } coAnswers { slowA.await() }
    coEvery { repository.openAsset(itemB) } returns Result.success(assetB)

    val viewModel = MaterialsViewModel(repository)
    val opened = mutableListOf<String>()

    viewModel.openAsset(itemA, onAsset = { opened += it.id }, onError = {})
    viewModel.openAsset(itemB, onAsset = { opened += it.id }, onError = {})
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(listOf("mat-b"), opened)

    // Anche se la risposta di A arriva dopo, non deve mai riaprire o sostituire B.
    slowA.complete(Result.success(assetA))
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(listOf("mat-b"), opened)

    // E se l'utente chiude il foglio (`cancelPendingAssetOpen`), un completamento tardivo viene ignorato.
    val slowAfterDismiss = CompletableDeferred<Result<MaterialAsset>>()
    coEvery { repository.openAsset(itemA) } coAnswers { slowAfterDismiss.await() }
    viewModel.openAsset(itemA, onAsset = { opened += it.id }, onError = {})
    viewModel.cancelPendingAssetOpen()
    slowAfterDismiss.complete(Result.success(assetA))
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(listOf("mat-b"), opened)
  }

  @Test
  fun documentsViewModel_lateSlowOpenDocumentIsIgnoredAfterDismissOrNewSelection() = runTest(testDispatcher) {
    val repository = mockk<DocumentsRepository>(relaxed = true)
    val docA = DocumentItem(id = "doc-a", title = "Pagella A", detail = "")
    val docB = DocumentItem(id = "doc-b", title = "Pagella B", detail = "")
    val assetA = dev.antigravity.classevivaexpressive.core.domain.model.DocumentAsset(
      id = "doc-a", title = "Pagella A", contentUri = "content://test/a.pdf",
    )
    val assetB = dev.antigravity.classevivaexpressive.core.domain.model.DocumentAsset(
      id = "doc-b", title = "Pagella B", contentUri = "content://test/b.pdf",
    )
    val slowA = CompletableDeferred<Result<dev.antigravity.classevivaexpressive.core.domain.model.DocumentAsset>>()
    every { repository.observeDocuments() } returns MutableStateFlow(listOf(docA, docB))
    every { repository.observeSchoolbooks() } returns MutableStateFlow(emptyList())
    every { repository.observeDocumentsRefreshMetadata() } returns MutableStateFlow(RepositoryRefreshMetadata())
    every { repository.observeSchoolbooksRefreshMetadata() } returns MutableStateFlow(RepositoryRefreshMetadata())
    coEvery { repository.refreshDocuments(any()) } returns Result.success(listOf(docA, docB))
    coEvery { repository.openDocument(docA) } coAnswers { slowA.await() }
    coEvery { repository.openDocument(docB) } returns Result.success(assetB)

    val viewModel = DocumentsViewModel(repository)
    val collection = backgroundScope.launch(testDispatcher) { viewModel.state.collect() }

    viewModel.openDocument(docA)
    viewModel.openDocument(docB)
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals("doc-b", viewModel.state.value.selectedAsset?.id)

    slowA.complete(Result.success(assetA))
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals("doc-b", viewModel.state.value.selectedAsset?.id)

    // Anche `queueDownload(docA)` lento che completa dopo `openDocument(docB)` o `dismissDocument()`
    // non deve mai sovrascrivere `selectedAsset` di B con A.
    val slowDownloadA = CompletableDeferred<Result<dev.antigravity.classevivaexpressive.core.domain.model.DocumentAsset>>()
    coEvery { repository.openDocument(docA) } returns Result.success(assetA)
    coEvery { repository.queueDownload(docA) } coAnswers { slowDownloadA.await() }
    viewModel.openDocument(docA)
    viewModel.queueDownload(docA)
    assertTrue(viewModel.state.value.isDownloadingDocument)

    viewModel.openDocument(docB)
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals("doc-b", viewModel.state.value.selectedAsset?.id)
    assertFalse(viewModel.state.value.isDownloadingDocument)

    slowDownloadA.complete(Result.success(assetA))
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals("doc-b", viewModel.state.value.selectedAsset?.id)
    assertEquals(null, viewModel.state.value.downloadMessage)

    collection.cancel()
  }

  @Test
  fun meetingBookingSignalsConfirmationOnlyAfterTheRepositorySucceeds() = runTest(testDispatcher) {
    val teacher = MeetingTeacher(id = "teacher", name = "Docente")
    val slot = MeetingSlot(id = "slot", teacherId = teacher.id, date = "2026-12-10", startTime = "10:00")
    val booking = MeetingBooking(id = "booking", teacher = teacher, slot = slot, status = "confirmed")
    val repository = mockk<MeetingsRepository>()
    every { repository.observeMeetingTeachers() } returns MutableStateFlow(listOf(teacher))
    every { repository.observeMeetingSlots() } returns MutableStateFlow(listOf(slot))
    every { repository.observeMeetingBookings() } returns MutableStateFlow(emptyList())
    coEvery { repository.refreshMeetings(false) } returns Result.success(emptyList())
    val response = CompletableDeferred<Result<MeetingBooking>>()
    coEvery { repository.bookMeeting(slot) } coAnswers { response.await() }
    val viewModel = MeetingsViewModel(repository)
    val confirmed = mutableListOf<MeetingBooking>()

    viewModel.selectSlot(slot)
    viewModel.bookSelectedSlot { confirmed.add(it) }
    viewModel.bookSelectedSlot { confirmed.add(it) }
    assertTrue(confirmed.isEmpty())

    response.complete(Result.success(booking))
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf(booking), confirmed)
    coVerify(exactly = 1) { repository.bookMeeting(slot) }
  }

  private fun material(objectType: String) = MaterialItem(
    id = "material-1",
    teacherId = "teacher-1",
    teacherName = "Docente",
    folderId = "folder-1",
    folderName = "Cartella",
    title = "Risorsa",
    objectId = "object-1",
    objectType = objectType,
    sharedAt = "2026-05-10",
    capabilityState = CapabilityState(),
  )
}
