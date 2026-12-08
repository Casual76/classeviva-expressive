package dev.antigravity.classevivaexpressive.feature.assistant.settings

import android.content.Intent
import app.cash.turbine.test
import dev.antigravity.classevivaexpressive.core.assistant.pampai.AriaBridgeGateway
import dev.antigravity.classevivaexpressive.core.assistant.pampai.LegacyAssistantChatMigrator
import dev.antigravity.classevivaexpressive.core.assistant.pampai.LegacyChatMigrationSummary
import dev.antigravity.classevivaexpressive.core.domain.model.AuthRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistStatus
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTexts
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AssistantSettingsViewModelTest {

  private val dispatcher = StandardTestDispatcher()

  @Before fun setUp() {
    Dispatchers.setMain(dispatcher)
  }

  @After fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun authWithStudent(
    studentId: String = "s-42",
    epochProvider: () -> Long = { 1L },
    sessionFlow: MutableStateFlow<UserSession?> = MutableStateFlow(
      UserSession("tok", studentId, "user", StudentProfile(id = studentId)),
    ),
  ): AuthRepository {
    val auth = mockk<AuthRepository>()
    every { auth.session } returns sessionFlow
    every { auth.authenticationEpoch() } answers { epochProvider() }
    return auth
  }

  @Test fun reflectsReadyStatusLegacyCountAndFullMigrationConfirmation() = runTest {
    val gateway = mockk<AriaBridgeGateway>(relaxed = true)
    val migrator = mockk<LegacyAssistantChatMigrator>()
    val countFlow = MutableStateFlow(3)
    coEvery { gateway.check() } returns AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai")
    every { migrator.observeLegacyCount("s-42") } returns countFlow
    coEvery { migrator.migrateForStudent("s-42", 1L) } coAnswers {
      countFlow.value = 0
      LegacyChatMigrationSummary(
        totalFound = 3,
        transferableCount = 3,
        importedCount = 3,
        alreadyImportedCount = 0,
        deletedLocallyCount = 3,
        remainingCount = 0,
        skippedEmptyCount = 0,
      )
    }

    val vm = AssistantSettingsViewModel(gateway, migrator, authWithStudent())
    val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect() }
    advanceUntilIdle()

    assertTrue(vm.state.value.isReady)
    assertEquals(3, vm.state.value.legacyConversationsCount)

    vm.effects.test {
      vm.migrateLegacyChats()
      advanceUntilIdle()
      val confirmed = awaitItem() as AssistantSettingsEffect.MigrationConfirmed
      assertEquals("Chat trasferite", confirmed.title)
      assertTrue(confirmed.subtitle.contains("3"))
      cancelAndIgnoreRemainingEvents()
    }

    assertEquals(0, vm.state.value.legacyConversationsCount)
    assertEquals(FluidActionState.Idle, vm.state.value.migrationActionState)
    assertFalse(vm.state.value.migrationFeedbackIsError)
    collector.cancel()
  }

  @Test fun partialTransferWithPerThreadErrorAndOversizedReportsBothClearly() = runTest {
    val gateway = mockk<AriaBridgeGateway>(relaxed = true)
    val migrator = mockk<LegacyAssistantChatMigrator>()
    val countFlow = MutableStateFlow(4)
    coEvery { gateway.check() } returns AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai")
    every { migrator.observeLegacyCount("s-42") } returns countFlow
    coEvery { migrator.migrateForStudent("s-42", 1L) } coAnswers {
      countFlow.value = 2
      LegacyChatMigrationSummary(
        totalFound = 4,
        transferableCount = 4,
        importedCount = 2,
        alreadyImportedCount = 0,
        deletedLocallyCount = 2,
        remainingCount = 2,
        skippedEmptyCount = 0,
        oversizedCount = 1,
        firstThreadError = AiAssistError(AiAssistError.Interrupted),
      )
    }

    val vm = AssistantSettingsViewModel(gateway, migrator, authWithStudent())
    val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect() }
    advanceUntilIdle()

    vm.migrateLegacyChats()
    advanceUntilIdle()

    assertEquals(FluidActionState.Failed, vm.state.value.migrationActionState)
    assertTrue(vm.state.value.migrationFeedbackIsError)
    val feedback = requireNotNull(vm.state.value.migrationFeedback)
    assertTrue(feedback.contains("Trasferite 2 chat su 4"))
    assertTrue(feedback.contains("limiti di importazione"))
    assertTrue(feedback.contains("1 restano al sicuro"))
    assertEquals(2, vm.state.value.legacyConversationsCount)
    collector.cancel()
  }

  @Test fun studentSwitchCancelsInFlightMigrationAndClearsPreviousFeedback() = runTest {
    val gateway = mockk<AriaBridgeGateway>(relaxed = true)
    val migrator = mockk<LegacyAssistantChatMigrator>()
    val gate = CompletableDeferred<Unit>()
    val sessionFlow = MutableStateFlow<UserSession?>(
      UserSession("tok1", "s-A", "userA", StudentProfile(id = "s-A")),
    )
    var epoch = 1L
    coEvery { gateway.check() } returns AiAssistStatus(ready = true, hostPackage = "dev.pampa.pampai")
    every { migrator.observeLegacyCount("s-A") } returns MutableStateFlow(2)
    every { migrator.observeLegacyCount("s-B") } returns MutableStateFlow(0)
    coEvery { migrator.migrateForStudent("s-A", 1L) } coAnswers {
      gate.await()
      LegacyChatMigrationSummary(
        totalFound = 2,
        transferableCount = 2,
        importedCount = 2,
        alreadyImportedCount = 0,
        deletedLocallyCount = 2,
        remainingCount = 0,
        skippedEmptyCount = 0,
      )
    }

    val vm = AssistantSettingsViewModel(gateway, migrator, authWithStudent("s-A", { epoch }, sessionFlow))
    val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect() }
    advanceUntilIdle()

    vm.migrateLegacyChats()
    advanceUntilIdle()
    assertTrue(vm.state.value.migrationActionState is FluidActionState.Working)

    // Cambio studente mentre la migrazione di s-A e' in corso!
    epoch = 2L
    sessionFlow.value = UserSession("tok2", "s-B", "userB", StudentProfile(id = "s-B"))
    gate.complete(Unit)
    advanceUntilIdle()

    // Nessun esito o stato di s-A deve contaminare le impostazioni di s-B!
    assertEquals(FluidActionState.Idle, vm.state.value.migrationActionState)
    assertNull(vm.state.value.migrationFeedback)
    assertNull(vm.state.value.lastMigration)
    assertEquals(0, vm.state.value.legacyConversationsCount)
    collector.cancel()
  }

  @Test fun missingPampaStoreShowsInstallHintInsteadOfCrashing() = runTest {
    val gateway = mockk<AriaBridgeGateway>(relaxed = true)
    val migrator = mockk<LegacyAssistantChatMigrator>()
    coEvery { gateway.check() } returns AiAssistStatus(ready = false, error = AiAssistError(AiAssistError.NotInstalled))
    every { gateway.installIntent() } returns null
    every { migrator.observeLegacyCount("s-42") } returns MutableStateFlow(0)

    val vm = AssistantSettingsViewModel(gateway, migrator, authWithStudent())
    val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.state.collect() }
    advanceUntilIdle()

    assertFalse(vm.state.value.isReady)
    assertNull(vm.state.value.installHint)
    vm.openPrimaryPampaiAction()
    advanceUntilIdle()
    assertEquals(AiAssistTexts.installHint("it"), vm.state.value.installHint)

    val fakeIntent = mockk<Intent>(relaxed = true)
    every { gateway.installIntent() } returns fakeIntent
    vm.effects.test {
      vm.openPrimaryPampaiAction()
      advanceUntilIdle()
      val opened = awaitItem() as AssistantSettingsEffect.OpenExternalIntent
      assertEquals(fakeIntent, opened.intent)
      cancelAndIgnoreRemainingEvents()
    }
    collector.cancel()
  }
}
