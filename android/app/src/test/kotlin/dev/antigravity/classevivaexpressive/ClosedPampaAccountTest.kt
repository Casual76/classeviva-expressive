package dev.antigravity.classevivaexpressive

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import dev.antigravity.classevivaexpressive.core.data.sync.UserLocalSyncUiState
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.classevivaexpressive.feature.assistant.settings.AssistantSettingsUiState
import dev.antigravity.classevivaexpressive.feature.assistant.settings.AssistantSettingsViewModel
import dev.antigravity.classevivaexpressive.feature.settings.SettingsRoute
import dev.antigravity.classevivaexpressive.feature.settings.SettingsUiState
import dev.antigravity.classevivaexpressive.feature.settings.SettingsViewModel
import dev.antigravity.fluidengine.account.AccountState
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Il primo giorno Pampa Store tiene chiuso l'Account Pampa: le Impostazioni non lo nominano e non invitano a entrare. */
class ClosedPampaAccountTest : PageTest() {
  private val accountVisible = MutableStateFlow(false)
  private val accountState = MutableStateFlow<AccountState>(AccountState.SignedOut)
  private val session = UserSession("token", "1", "S1", StudentProfile(id = "1", name = "Anna", surname = "Prova"))

  private fun showSettings() {
    val viewModel = mockk<SettingsViewModel>(relaxed = true)
    every { viewModel.state } returns MutableStateFlow(SettingsUiState(session = session))
    every { viewModel.userSyncState } returns MutableStateFlow(UserLocalSyncUiState())
    every { viewModel.backupConfirmation } returns MutableStateFlow(null)
    every { viewModel.otherStudentBackup } returns MutableStateFlow(null)
    every { viewModel.subjectRows } returns MutableStateFlow(emptyList())
    val assistant = mockk<AssistantSettingsViewModel>(relaxed = true)
    every { assistant.state } returns MutableStateFlow(AssistantSettingsUiState())
    every { assistant.effects } returns MutableSharedFlow()
    show { SettingsRoute(viewModel = viewModel, assistantViewModel = assistant, accountVisible = accountVisible, accountState = accountState) }
  }

  private fun says(text: String) = words().contains(text, ignoreCase = true)

  private fun assertNoAccount() {
    for (text in listOf("Account Pampa", "Pampa Store", "Sincronizzazione cifrata", "Dati personali tra dispositivi")) {
      assertFalse("«$text» in: ${words()}", says(text))
    }
  }

  @Test
  fun theAccountPageSpeaksOnlyOfTheRegister() {
    showSettings()
    compose.onNodeWithTag("settings_profile").performSemanticsAction(SemanticsActions.OnClick)
    advance(1_500)
    assertTrue(words(), says("Anno scolastico"))
    assertNoAccount()

    accountVisible.value = true
    advance(1_000)
    assertTrue(words(), says("Account Pampa"))
  }

  @Test
  fun theDataPageKeepsOnlyTheBackup() {
    showSettings()
    tap("Dati e backup")
    assertTrue(words(), says("Backup manuale"))
    assertNoAccount()

    accountVisible.value = true
    advance(1_000)
    assertTrue(words(), says("Sincronizzazione cifrata"))
  }

  /** Chi ha scaricato l'app da GitHub non ha Pampa Store: niente invito a installarlo per un account che e' chiuso. */
  @Test
  fun withoutPampaStoreNothingInvitesToTheAccount() {
    accountState.value = AccountState.NoStore
    accountVisible.value = true
    showSettings()
    tap("Dati e backup")
    assertTrue(words(), says("Backup manuale"))
    assertNoAccount()
  }
}
