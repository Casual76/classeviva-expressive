package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkRepository
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeworkViewModelTest {

  private val testDispatcher = UnconfinedTestDispatcher(TestCoroutineScheduler())
  private val homeworks = MutableStateFlow(listOf(Homework(id = "hw", subject = "MATEMATICA", description = "Esercizi", dueDate = "2026-03-11")))
  private val repository = mockk<HomeworkRepository>(relaxed = true)

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    every { repository.observeHomeworks() } returns homeworks
    coEvery { repository.refreshHomeworks(any()) } returns Result.success(emptyList())
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun toggleDoneIsOptimisticAndCallsTheRepository() = runTest(testDispatcher) {
    coEvery { repository.setHomeworkDone(any(), any()) } returns Unit
    val viewModel = HomeworkViewModel(repository)
    val collection = backgroundScope.launch(testDispatcher) { viewModel.state.collect() }

    viewModel.toggleDone(viewModel.state.value.homeworks.single())

    assertTrue(viewModel.state.value.homeworks.single().done)
    assertNotNull(viewModel.state.value.lastToggle)
    coVerify(exactly = 1) { repository.setHomeworkDone("hw", true) }
    collection.cancel()
  }

  @Test
  fun aFailedToggleGoesBackAndSaysSo() = runTest(testDispatcher) {
    coEvery { repository.setHomeworkDone(any(), any()) } throws IllegalStateException("Disco pieno")
    val viewModel = HomeworkViewModel(repository)
    val collection = backgroundScope.launch(testDispatcher) { viewModel.state.collect() }

    viewModel.toggleDone(viewModel.state.value.homeworks.single())
    testDispatcher.scheduler.advanceUntilIdle()

    assertFalse(viewModel.state.value.homeworks.single().done)
    assertNull(viewModel.state.value.lastToggle)
    assertEquals("Disco pieno", viewModel.state.value.message)
    collection.cancel()
  }

  @Test
  fun undoPutsTheHomeworkBack() = runTest(testDispatcher) {
    coEvery { repository.setHomeworkDone(any(), any()) } returns Unit
    val viewModel = HomeworkViewModel(repository)
    val collection = backgroundScope.launch(testDispatcher) { viewModel.state.collect() }

    viewModel.toggleDone(viewModel.state.value.homeworks.single())
    viewModel.undoLastToggle()

    assertFalse(viewModel.state.value.homeworks.single().done)
    assertNull(viewModel.state.value.lastToggle)
    coVerify(exactly = 1) { repository.setHomeworkDone("hw", true) }
    coVerify(exactly = 1) { repository.setHomeworkDone("hw", false) }
    collection.cancel()
  }

  @Test
  fun attachmentFallsBackWhenItCannotBeDownloaded() = runTest(testDispatcher) {
    val attachment = RemoteAttachment(id = "a1", name = "scheda.pdf", url = "https://example.org/scheda.pdf")
    coEvery { repository.resolveAttachmentLocalPath(attachment) } returns Result.failure(IllegalStateException("offline"))
    val viewModel = HomeworkViewModel(repository)
    val collection = backgroundScope.launch(testDispatcher) { viewModel.state.collect() }
    val opened = mutableListOf<String>()
    val fallbacks = mutableListOf<RemoteAttachment>()

    viewModel.openAttachment(attachment, onReady = { opened += it }, onFallback = { fallbacks += it })

    assertTrue(opened.isEmpty())
    assertEquals(listOf(attachment), fallbacks)
    assertEquals(HomeworkAttachmentTransfer.Failed, viewModel.state.value.attachmentTransfers["a1"])
    collection.cancel()
  }

  @Test
  fun attachmentOpensFromItsLocalPath() = runTest(testDispatcher) {
    val attachment = RemoteAttachment(id = "a1", name = "scheda.pdf")
    coEvery { repository.resolveAttachmentLocalPath(attachment) } returns Result.success("/cache/scheda.pdf")
    val viewModel = HomeworkViewModel(repository)
    val collection = backgroundScope.launch(testDispatcher) { viewModel.state.collect() }
    val opened = mutableListOf<String>()

    viewModel.openAttachment(attachment, onReady = { opened += it }, onFallback = {})

    assertEquals(listOf("/cache/scheda.pdf"), opened)
    assertEquals(HomeworkAttachmentTransfer.Ready, viewModel.state.value.attachmentTransfers["a1"])
    collection.cancel()
  }
}
