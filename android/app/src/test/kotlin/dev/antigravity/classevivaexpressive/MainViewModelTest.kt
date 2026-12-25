package dev.antigravity.classevivaexpressive

import dev.antigravity.classevivaexpressive.core.designsystem.theme.studentIdentity
import android.os.SystemClock
import app.cash.turbine.test
import dev.antigravity.classevivaexpressive.core.data.sync.AccountSyncScheduler
import dev.antigravity.classevivaexpressive.core.datastore.SecureSessionStorageException
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.AuthRepository
import dev.antigravity.classevivaexpressive.core.domain.model.AuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.PortalAuthenticationState
import dev.antigravity.classevivaexpressive.cie.CieLoginOutcome
import dev.antigravity.classevivaexpressive.cie.CieLoginResult
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentKind
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationRuntimeState
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearFallbackEvent
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearSelectionPolicy
import dev.antigravity.classevivaexpressive.core.domain.model.SettingsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaLoginException
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaNetworkException
import dev.antigravity.classevivaexpressive.core.network.client.LoginFailureReason
import dev.antigravity.fluidengine.foundation.AppUpdateInstallState
import dev.antigravity.fluidengine.foundation.AppUpdater
import dev.antigravity.fluidengine.foundation.AvailableAppUpdate
import dev.antigravity.fluidengine.foundation.UpdateChannel
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.clearMocks
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArrayList
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import dev.antigravity.fluidengine.ui.fluid.FluidNotificationTone
import kotlinx.coroutines.flow.flatMapLatest
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import kotlinx.coroutines.flow.emitAll

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {
  private val testScheduler = TestCoroutineScheduler()
  private val testDispatcher = UnconfinedTestDispatcher(testScheduler)

  private lateinit var accountSyncScheduler: AccountSyncScheduler

  @Before fun setUp() {
    Dispatchers.setMain(testDispatcher)
    accountSyncScheduler = mockk(relaxed = true)
    coEvery { accountSyncScheduler.schedule(any(), any()) } returns Unit
    coEvery { accountSyncScheduler.cancel(any()) } returns Unit
    mockkStatic(SystemClock::class)
    every { SystemClock.elapsedRealtime() } returns 1_000L
  }

  @After fun tearDown() {
    unmockkStatic(SystemClock::class)
    Dispatchers.resetMain()
  }

  @Test
  fun logoutCleanupFailureRemainsVisibleAfterTheAccountPageDisappears() = runTest {
    val auth = FakeAuthRepository(session())
    auth.logoutAction = {
      auth.session.value = null
      throw java.io.IOException("private-path-or-account-detail")
    }
    val viewModel = MainViewModel(auth, FakeSettingsRepository(AppSettings()), RecordingAppUpdater(),
      FakeSchoolYearRepository(), FakeDashboardRepository(), accountSyncScheduler)
    testScheduler.advanceUntilIdle()

    // No destination/notification collector exists while the account is being removed.
    viewModel.logout()
    testScheduler.advanceUntilIdle()
    assertEquals(null, auth.session.value)
    viewModel.inAppNotifications.test {
      val notice = awaitItem()
      assertEquals("Pulizia incompleta", notice.title)
      assertEquals("Sei uscito dall’account. La pulizia dei dati locali non è stata completata.", notice.message)
      assertEquals(FluidNotificationTone.Warning, notice.tone)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun browserCleanupWarningDoesNotTurnACompletedLoginIntoAuthenticationFailure() = runTest {
    val original = session()
    val auth = FakeAuthRepository(original)
    val viewModel = MainViewModel(auth, FakeSettingsRepository(AppSettings()), RecordingAppUpdater(),
      FakeSchoolYearRepository(), FakeDashboardRepository(), accountSyncScheduler)
    testScheduler.advanceUntilIdle()
    assertEquals(42L, viewModel.beginCieLogin())

    viewModel.completeCieLogin(CieLoginResult(CieLoginOutcome.Success, browserCleanupComplete = false))
    viewModel.inAppNotifications.test {
      assertEquals("Pulizia del browser incompleta", awaitItem().title)
      cancelAndIgnoreRemainingEvents()
    }
    val state = viewModel.uiState.filter { !it.isLoading }.first()
    assertSame(original, state.session)
    assertEquals(1, state.authenticationSuccessVersion)
    assertEquals(false, state.isAuthenticating)
    assertEquals(null, state.authError)
  }

  @Test
  fun failedDurableLogoutPreservesAccountAndReportsASafeError() = runTest {
    val original = session()
    val auth = FakeAuthRepository(original)
    auth.logoutAction = { throw java.io.IOException("sensitive-storage-detail") }
    val viewModel = MainViewModel(auth, FakeSettingsRepository(AppSettings()), RecordingAppUpdater(),
      FakeSchoolYearRepository(), FakeDashboardRepository(), accountSyncScheduler)

    viewModel.inAppNotifications.test {
      viewModel.logout()
      val notice = awaitItem()
      assertSame(original, auth.session.value)
      assertEquals("Uscita non completata", notice.title)
      assertEquals("Non è stato possibile salvare l’uscita dall’account. Riprova.", notice.message)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun aPendingLogoutBlocksDuplicateLogoutAndBothLoginMethods() = runTest {
    val gate = CompletableDeferred<Unit>()
    val auth = FakeAuthRepository(session())
    auth.logoutAction = { gate.await() }
    val viewModel = MainViewModel(auth, FakeSettingsRepository(AppSettings()), RecordingAppUpdater(),
      FakeSchoolYearRepository(), FakeDashboardRepository(), accountSyncScheduler)
    testScheduler.advanceUntilIdle()

    viewModel.uiState.filter { !it.isLoading }.test {
      awaitItem()
      viewModel.logout()
      assertEquals(true, awaitItem().isAuthenticating)
      viewModel.logout()
      viewModel.login("new-student", "synthetic-secret")
      assertEquals(null, viewModel.beginCieLogin())
      assertEquals(1, auth.logoutCount)
      assertEquals(0, auth.loginCount)
      gate.complete(Unit)
      assertEquals(false, awaitItem().isAuthenticating)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun ignoreUpdateVersion_isRememberedSoTheNextCheckDoesNotOfferItAgain() = runTest {
    val settingsRepository = FakeSettingsRepository(AppSettings())
    val viewModel = MainViewModel(
      authRepository = FakeAuthRepository(),
      settingsRepository = settingsRepository,
      updater = RecordingAppUpdater(),
      schoolYearRepository = FakeSchoolYearRepository(),
      dashboardRepository = FakeDashboardRepository(),
      accountSyncScheduler = accountSyncScheduler,
    )
    testScheduler.advanceUntilIdle()

    viewModel.ignoreUpdateVersion("6.0.4")
    testScheduler.advanceUntilIdle()

    assertEquals("6.0.4", settingsRepository.observeSettings().first().ignoredStableUpdateVersion)
  }

  @Test
  fun notificationPermissionResult_refreshesRuntimeStateAndLiveTimetableWhenGranted() = runTest {
    val settingsRepository = FakeSettingsRepository(AppSettings())
    val viewModel = MainViewModel(
      authRepository = FakeAuthRepository(session()),
      settingsRepository = settingsRepository,
      updater = RecordingAppUpdater(),
      schoolYearRepository = FakeSchoolYearRepository(),
      dashboardRepository = FakeDashboardRepository(),
      accountSyncScheduler = accountSyncScheduler,
    )
    testScheduler.advanceUntilIdle()
    settingsRepository.resetCounters()

    viewModel.onNotificationPermissionResult(granted = true)
    testScheduler.advanceUntilIdle()

    assertEquals(1, settingsRepository.notificationRuntimeRefreshCount)
    assertEquals(1, settingsRepository.liveTimetableRefreshCount)
  }

  @Test
  fun notificationPermissionResult_refreshesRuntimeStateOnlyWhenDenied() = runTest {
    val settingsRepository = FakeSettingsRepository(AppSettings())
    val viewModel = MainViewModel(
      authRepository = FakeAuthRepository(),
      settingsRepository = settingsRepository,
      updater = RecordingAppUpdater(),
      schoolYearRepository = FakeSchoolYearRepository(),
      dashboardRepository = FakeDashboardRepository(),
      accountSyncScheduler = accountSyncScheduler,
    )
    testScheduler.advanceUntilIdle()
    settingsRepository.resetCounters()

    viewModel.onNotificationPermissionResult(granted = false)
    testScheduler.advanceUntilIdle()

    assertEquals(1, settingsRepository.notificationRuntimeRefreshCount)
    assertEquals(0, settingsRepository.liveTimetableRefreshCount)
  }

  @Test
  fun onAppResumed_stillReconcilesRemindersWhenLiveTimetableIsOffButAgendaOrHomeworkEnabled() = runTest {
    val settingsRepository = FakeSettingsRepository(
      AppSettings(
        notificationPreferences = dev.antigravity.classevivaexpressive.core.domain.model.NotificationPreferences(
          enabled = true,
          liveTimetable = false,
          agenda = true,
          homework = false,
        ),
      ),
    )
    val viewModel = MainViewModel(
      authRepository = FakeAuthRepository(session()),
      settingsRepository = settingsRepository,
      updater = RecordingAppUpdater(),
      schoolYearRepository = FakeSchoolYearRepository(),
      dashboardRepository = FakeDashboardRepository(),
      accountSyncScheduler = accountSyncScheduler,
    )
    testScheduler.advanceUntilIdle()
    settingsRepository.resetCounters()

    every { SystemClock.elapsedRealtime() } returns 120_000L
    viewModel.onAppResumed()
    testScheduler.advanceUntilIdle()

    assertEquals(1, settingsRepository.liveTimetableRefreshCount)
  }

  @Test
  fun schoolYearFallback_becomesGlobalNoticeAndCanBeAcknowledged() = runTest {
    val schoolYears = FakeSchoolYearRepository()
    val viewModel = MainViewModel(
      authRepository = FakeAuthRepository(),
      settingsRepository = FakeSettingsRepository(AppSettings()),
      updater = RecordingAppUpdater(),
      schoolYearRepository = schoolYears,
      dashboardRepository = FakeDashboardRepository(),
      accountSyncScheduler = accountSyncScheduler,
    )
    val event = SchoolYearFallbackEvent(
      id = "school-year:2026-2027:2025-2026",
      requested = SchoolYearRef(2026, 2027),
      selected = SchoolYearRef(2025, 2026),
    )

    viewModel.inAppNotifications.test {
      schoolYears.emitFallback(event)
      val notice = awaitItem()

      assertEquals(true, notice.id.endsWith(event.id))
      assertEquals(true, notice.message.contains(event.requested.label))
      assertEquals(true, notice.message.contains(event.selected.label))

      viewModel.acknowledgeInAppNotification(notice.id)
      testScheduler.advanceUntilIdle()
      assertEquals(listOf(event.id), schoolYears.acknowledgedIds)
      cancelAndIgnoreRemainingEvents()
    }
  }

  /**
   * A refresh that fails has to say so where the user is looking. Before this the whole report was
   * the colour of a glyph in the corner of the bar.
   */
  @Test
  fun failedSync_isAnnouncedWithItsOwnMessage() = runTest {
    val dashboard = FakeDashboardRepository()
    val viewModel = MainViewModel(
      authRepository = FakeAuthRepository(),
      settingsRepository = FakeSettingsRepository(AppSettings()),
      updater = RecordingAppUpdater(),
      schoolYearRepository = FakeSchoolYearRepository(),
      dashboardRepository = dashboard,
      accountSyncScheduler = accountSyncScheduler,
    )

    viewModel.inAppNotifications.test {
      dashboard.publish(
        SyncStatus(
          state = SyncState.PARTIAL,
          message = "Aggiornamento incompleto: bacheca",
          failedSections = listOf("communications"),
        ),
      )

      val notice = awaitItem()
      assertEquals("Aggiornamento incompleto: bacheca", notice.message)
      assertEquals(FluidNotificationTone.Warning, notice.tone)

      // Nothing durable is behind it, so acknowledging must not ask the store to forget an event
      // it never recorded.
      viewModel.acknowledgeInAppNotification(notice.id)
      testScheduler.advanceUntilIdle()
      cancelAndIgnoreRemainingEvents()
    }
  }

  /** A successful sync is not news, and neither is the status the app happened to start with. */
  @Test
  fun successfulSync_saysNothing() = runTest {
    val dashboard = FakeDashboardRepository()
    val viewModel = MainViewModel(
      authRepository = FakeAuthRepository(),
      settingsRepository = FakeSettingsRepository(AppSettings()),
      updater = RecordingAppUpdater(),
      schoolYearRepository = FakeSchoolYearRepository(),
      dashboardRepository = dashboard,
      accountSyncScheduler = accountSyncScheduler,
    )

    viewModel.inAppNotifications.test {
      dashboard.publish(SyncStatus(state = SyncState.SYNCING, message = "Sincronizzazione in corso"))
      dashboard.publish(
        SyncStatus(state = SyncState.IDLE, lastSuccessfulSyncEpochMillis = 1_000L),
      )
      testScheduler.advanceUntilIdle()

      expectNoEvents()
      cancelAndIgnoreRemainingEvents()
    }
  }

  /**
   * Showing last year's noticeboard beside an empty Voti with nothing said about it is the app
   * looking broken in the one situation where it is doing exactly what the registro allows.
   */
  @Test
  fun choosingAnArchivedYear_saysWhatWillBeMissing() = runTest {
    val schoolYears = FakeSchoolYearRepository()
    val viewModel = MainViewModel(
      authRepository = FakeAuthRepository(),
      settingsRepository = FakeSettingsRepository(AppSettings()),
      updater = RecordingAppUpdater(),
      schoolYearRepository = schoolYears,
      dashboardRepository = FakeDashboardRepository(),
      accountSyncScheduler = accountSyncScheduler,
    )
    val archived = SchoolYearRef.previousOf(SchoolYearSelectionPolicy.current(LocalDate.now()))

    viewModel.inAppNotifications.test {
      schoolYears.select(archived)

      val notice = awaitItem()
      assertEquals(true, notice.title.contains(archived.label))
      assertEquals(true, notice.message.contains("voti"))
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun choosingTheCurrentYearAgain_saysNothing() = runTest {
    val current = SchoolYearSelectionPolicy.current(LocalDate.now())
    val schoolYears = FakeSchoolYearRepository(SchoolYearRef.previousOf(current))
    val viewModel = MainViewModel(
      authRepository = FakeAuthRepository(),
      settingsRepository = FakeSettingsRepository(AppSettings()),
      updater = RecordingAppUpdater(),
      schoolYearRepository = schoolYears,
      dashboardRepository = FakeDashboardRepository(),
      accountSyncScheduler = accountSyncScheduler,
    )

    viewModel.inAppNotifications.test {
      schoolYears.select(current)
      testScheduler.advanceUntilIdle()

      expectNoEvents()
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test fun cieAndPasswordShareOneBusyOwnerAndCancellationKeepsTheAccount() = runTest {
    val auth = FakeAuthRepository(session())
    val model = mainViewModel(auth)
    model.uiState.test {
      testScheduler.advanceUntilIdle()
      val saved = auth.session.value
      assertEquals(42L, model.beginCieLogin())
      assertEquals(null, model.beginCieLogin())
      model.login("studente", "private-password")
      assertEquals(0, auth.loginCount)
      assertEquals(true, model.uiState.value.isAuthenticating)
      model.completeCieLogin(CieLoginOutcome.Cancelled)
      testScheduler.advanceUntilIdle()
      assertSame(saved, model.uiState.value.session)
      assertEquals(null, model.uiState.value.authError)
      assertEquals(false, model.uiState.value.isAuthenticating)
      cancelAndIgnoreRemainingEvents()
    }
  }

  /** Ogni causa dice che cosa fare: controllare le credenziali serve solo quando il registro le ha rifiutate. */
  @Test fun aFailedPasswordLoginSaysWhatToDo() = runTest {
    val expected = listOf(
      ClassevivaLoginException(LoginFailureReason.CREDENTIALS_REJECTED) to
        "Classeviva non ha accettato username e password. Controllali. Se la scuola li ha disattivati, gli studenti possono entrare con la CIE.",
      ClassevivaLoginException(LoginFailureReason.UNREACHABLE) to
        "Non riesco a raggiungere Classeviva. Controlla la connessione e riprova.",
      ClassevivaLoginException(LoginFailureReason.SERVICE_UNAVAILABLE) to
        "Classeviva non è disponibile in questo momento: non dipende dalle tue credenziali. Riprova tra qualche minuto.",
      ClassevivaLoginException(LoginFailureReason.SEVERAL_PROFILES) to
        "A queste credenziali sono collegati più profili. Entra con il codice personale, quello che inizia per S (studente) o per G (genitore).",
      ClassevivaNetworkException("Per cambiare studente, esci prima dall'account corrente.") to
        "Per cambiare studente, esci prima dall'account corrente.",
      SecureSessionStorageException() to "Impossibile leggere o salvare l'accesso protetto. Riprova.",
      ClassevivaNetworkException("secret-payload") to "Accesso non riuscito. Riprova tra qualche minuto.",
    )
    val auth = FakeAuthRepository()
    val model = mainViewModel(auth)
    model.uiState.test {
      for ((failure, message) in expected) {
        testScheduler.advanceUntilIdle()
        auth.loginGate = CompletableDeferred(Result.failure(failure))
        model.login("studente", "private-password")
        testScheduler.advanceUntilIdle()
        assertEquals(message, model.uiState.value.authError)
      }
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test fun duplicatePasswordSubmissionsAndStaleCieResultsCannotReleaseTheBusyOwner() = runTest {
    val auth = FakeAuthRepository().apply { loginGate = CompletableDeferred() }
    val model = mainViewModel(auth)
    model.uiState.test {
      testScheduler.advanceUntilIdle()
      assertEquals(42L, model.beginCieLogin())
      model.completeCieLogin(CieLoginOutcome.Cancelled)
      model.login("studente", "private-password")
      model.login("studente", "private-password")
      model.completeCieLogin(CieLoginOutcome.Cancelled)
      assertEquals(1, auth.loginCount)
      assertEquals(null, model.beginCieLogin())
      assertEquals(true, model.uiState.value.isAuthenticating)
      auth.loginGate!!.complete(Result.failure(Exception("secret-payload")))
      testScheduler.advanceUntilIdle()
      assertEquals(false, model.uiState.value.isAuthenticating)
      assertEquals(false, model.uiState.value.authError.orEmpty().contains("secret-payload"))
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test fun restReauthenticationSuspendsNetworkButPortalExpiryDoesNot() = runTest {
    val auth = FakeAuthRepository(session())
    val settings = FakeSettingsRepository(AppSettings(periodicSyncEnabled = true))
    val model = mainViewModel(auth, settings)
    model.uiState.test {
      testScheduler.advanceUntilIdle()
      clearMocks(accountSyncScheduler, answers = false)
      settings.resetCounters()
      auth.authenticationState.value = AuthenticationState(rest = RestAuthenticationState.REAUTHENTICATION_REQUIRED)
      testScheduler.advanceUntilIdle()
      coVerify(exactly = 1) { accountSyncScheduler.cancel(42L) }
      coVerify(exactly = 0) { accountSyncScheduler.schedule(any(), any()) }
      model.onNotificationPermissionResult(true)
      testScheduler.advanceUntilIdle()
      assertEquals(0, settings.liveTimetableRefreshCount)
      assertSame(auth.session.value, model.uiState.value.session)
      auth.authenticationState.value = AuthenticationState(rest = RestAuthenticationState.READY, portal = PortalAuthenticationState.REAUTHENTICATION_REQUIRED)
      testScheduler.advanceUntilIdle()
      coVerify(exactly = 1) { accountSyncScheduler.schedule(42L, "student") }
      settings.resetCounters()
      model.onNotificationPermissionResult(true)
      testScheduler.advanceUntilIdle()
      assertEquals(1, settings.liveTimetableRefreshCount)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test fun cieFailureIsGenericAndDoesNotDiscardOfflineIdentity() = runTest {
    val auth = FakeAuthRepository(session())
    val model = mainViewModel(auth)
    model.uiState.test {
      testScheduler.advanceUntilIdle()
      val saved = auth.session.value
      model.beginCieLogin()
      model.completeCieLogin(CieLoginOutcome.TimedOut)
      testScheduler.advanceUntilIdle()
      assertSame(saved, model.uiState.value.session)
      assertEquals(CieLoginOutcome.TimedOut.message, model.uiState.value.authError)
      assertEquals(false, model.uiState.value.isAuthenticating)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test fun backgroundSchedulingUsesIdentityEpochAndIgnoresSameIdentityTokenRotation() = runTest {
    val auth = FakeAuthRepository(session())
    val model = mainViewModel(auth, FakeSettingsRepository(AppSettings(periodicSyncEnabled = true)))
    model.uiState.test {
      testScheduler.advanceUntilIdle()
      coVerify(exactly = 1) { accountSyncScheduler.schedule(42L, "student") }
      clearMocks(accountSyncScheduler, answers = false)
      auth.session.value = auth.session.value!!.copy(token = "rotated-token")
      testScheduler.advanceUntilIdle()
      coVerify(exactly = 0) { accountSyncScheduler.schedule(any(), any()) }
      coVerify(exactly = 0) { accountSyncScheduler.cancel(any()) }

      auth.epoch = 43L
      auth.session.value = null
      auth.authenticationState.value = AuthenticationState()
      testScheduler.advanceUntilIdle()
      coVerify(atLeast = 1) { accountSyncScheduler.cancel(43L) }
      coVerify(exactly = 0) { accountSyncScheduler.cancel(42L) }
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun storageUnavailableBlocksLoginAndCieKeepsSyncChainAndAllowsRetryRestore() = runTest {
    val auth = FakeAuthRepository(initialSession = null)
    auth.authenticationState.value = AuthenticationState(rest = RestAuthenticationState.STORAGE_UNAVAILABLE)
    val recovered = session()
    var restoreAttempts = 0
    auth.restoreAction = {
      restoreAttempts++
      if (restoreAttempts >= 3) {
        auth.session.value = recovered
        auth.authenticationState.value = AuthenticationState(rest = RestAuthenticationState.READY)
        recovered
      } else {
        null
      }
    }
    val viewModel = mainViewModel(auth)
    testScheduler.advanceUntilIdle()

    coVerify(exactly = 0) { accountSyncScheduler.cancel(any()) }

    viewModel.login("student", "secret")
    assertEquals(null, viewModel.beginCieLogin())
    assertEquals(0, auth.loginCount)

    // First manual retry still fails and reports an error without cancelling periodic sync.
    viewModel.retryStorageRestore()
    testScheduler.advanceUntilIdle()
    val failedState = viewModel.uiState.filter { !it.isLoading }.first()
    assertEquals(RestAuthenticationState.STORAGE_UNAVAILABLE, failedState.authentication.rest)
    assertEquals("L’archivio di accesso protetto non è ancora disponibile. Riprova.", failedState.authError)
    coVerify(exactly = 0) { accountSyncScheduler.cancel(any()) }

    // Second manual retry recovers the session and clears the error.
    viewModel.retryStorageRestore()
    testScheduler.advanceUntilIdle()
    val state = viewModel.uiState.filter { !it.isLoading }.first()
    assertEquals(3, restoreAttempts)
    assertSame(recovered, state.session)
    assertEquals(RestAuthenticationState.READY, state.authentication.rest)
    assertEquals(null, state.authError)
  }

  @Test
  fun startingOverIsOfferedOnlyAfterAFailedRetryAndLeadsToTheLogin() = runTest {
    val auth = FakeAuthRepository(initialSession = null)
    auth.authenticationState.value = AuthenticationState(rest = RestAuthenticationState.STORAGE_UNAVAILABLE)
    auth.startOverAction = { auth.authenticationState.value = AuthenticationState(rest = RestAuthenticationState.SIGNED_OUT); true }
    val viewModel = mainViewModel(auth)
    testScheduler.advanceUntilIdle()

    // Prima di aver riavviato il telefono si puo' solo riprovare, e la pagina dice che cosa fare.
    repeat(2) { viewModel.retryStorageRestore(); testScheduler.advanceUntilIdle() }
    assertEquals(false, viewModel.canStartOver.value)
    assertEquals(
      "L’accesso salvato non si apre ancora. Libera un po’ di spazio, riavvia il telefono e riprova: se non basta, potrai ricominciare.",
      viewModel.uiState.filter { !it.isLoading && !it.isAuthenticating }.first().authError,
    )
    auth.canStartOver = true

    // Non ancora offerto: chiederlo lo stesso non cancella niente.
    assertEquals(false, viewModel.canStartOver.value)
    viewModel.startOver()
    testScheduler.advanceUntilIdle()
    assertEquals(0, auth.startOverCount)

    viewModel.retryStorageRestore()
    testScheduler.advanceUntilIdle()
    assertEquals(true, viewModel.canStartOver.value)
    viewModel.startOver()
    viewModel.startOver()
    testScheduler.advanceUntilIdle()

    assertEquals(1, auth.startOverCount)
    assertEquals(false, viewModel.canStartOver.value)
    val state = viewModel.uiState.filter { !it.isLoading && !it.isAuthenticating }.first()
    assertEquals(MainAppGate.Login, resolveMainAppGate(state))
    assertEquals(null, state.authError)
  }

  @Test
  fun whenStartingOverFailsThePageStaysAndSaysIt() = runTest {
    val auth = FakeAuthRepository(initialSession = null)
    auth.authenticationState.value = AuthenticationState(rest = RestAuthenticationState.STORAGE_UNAVAILABLE)
    auth.startOverAction = { throw java.io.IOException("dettaglio-riservato") }
    auth.canStartOver = true
    val viewModel = mainViewModel(auth)
    testScheduler.advanceUntilIdle()
    viewModel.retryStorageRestore()
    testScheduler.advanceUntilIdle()
    viewModel.startOver()
    testScheduler.advanceUntilIdle()

    val state = viewModel.uiState.filter { !it.isLoading && !it.isAuthenticating }.first()
    assertEquals(MainAppGate.StorageUnavailable, resolveMainAppGate(state))
    assertEquals("Non sono riuscito a ricominciare. Libera un po’ di spazio, riavvia il telefono e riprova.", state.authError)
    assertEquals(true, viewModel.canStartOver.value)
  }

  @Test
  fun resolveMainAppGate_routesStorageUnavailableAwayFromLogin() {
    assertEquals(MainAppGate.Loading, resolveMainAppGate(MainUiState(isLoading = true)))
    assertEquals(
      MainAppGate.StorageUnavailable,
      resolveMainAppGate(
        MainUiState(
          isLoading = false,
          session = null,
          authentication = AuthenticationState(rest = RestAuthenticationState.STORAGE_UNAVAILABLE),
        ),
      ),
    )
    assertEquals(
      MainAppGate.Login,
      resolveMainAppGate(
        MainUiState(
          isLoading = false,
          session = null,
          authentication = AuthenticationState(rest = RestAuthenticationState.SIGNED_OUT),
        ),
      ),
    )
    assertEquals(
      MainAppGate.Authenticated,
      resolveMainAppGate(
        MainUiState(
          isLoading = false,
          session = session(),
          authentication = AuthenticationState(rest = RestAuthenticationState.READY),
        ),
      ),
    )
  }

  @Test fun tabBadges_reflectUnseenGradesUnreadCommunicationsAndUnjustifiedAbsences() = runTest {
    val dashboard = FakeDashboardRepository()
    dashboard.publish(
      DashboardSnapshot(
        unseenGrades = listOf(
          dev.antigravity.classevivaexpressive.core.domain.model.Grade(
            id = "g1",
            subject = "Matematica",
            valueLabel = "8",
            numericValue = 8.0,
            date = "2026-04-01",
            type = "Scritto",
          ),
        ),
        unreadCommunications = listOf(
          dev.antigravity.classevivaexpressive.core.domain.model.Communication(
            id = "c1",
            pubId = "1",
            evtCode = "CF",
            title = "Circolare",
            contentPreview = "",
            sender = "Segreteria",
            date = "2026-04-01",
            read = false,
          ),
          dev.antigravity.classevivaexpressive.core.domain.model.Communication(
            id = "c2",
            pubId = "2",
            evtCode = "CF",
            title = "Circolare 2",
            contentPreview = "",
            sender = "Segreteria",
            date = "2026-04-02",
            read = false,
          ),
        ),
        pendingAbsenceJustificationsCount = 4,
      ),
    )
    val model = MainViewModel(
      authRepository = FakeAuthRepository(session()),
      settingsRepository = FakeSettingsRepository(AppSettings()),
      updater = RecordingAppUpdater(),
      schoolYearRepository = FakeSchoolYearRepository(),
      dashboardRepository = dashboard,
      accountSyncScheduler = accountSyncScheduler,
    )

    model.tabBadges.test {
      testScheduler.advanceUntilIdle()
      val badges = expectMostRecentItem()
      assertEquals(1, badges.unseenGrades)
      assertEquals(2, badges.unreadCommunications)
      assertEquals(4, badges.unjustifiedAbsences)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test fun authConfirmationEmitsOnceOnLoginSuccessAndClearsWhenConsumed() = runTest {
    val auth = FakeAuthRepository()
    auth.loginGate = CompletableDeferred(Result.success(session()))
    val model = mainViewModel(auth)

    model.pendingAuthConfirmation.test {
      assertEquals(null, awaitItem())
      model.login("studente", "synthetic-pass")
      assertEquals("Studente", awaitItem())
      model.consumeAuthConfirmation()
      assertEquals(null, awaitItem())
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test fun authConfirmationShowsTheSameNameAsTheRestOfTheApp() = runTest {
    // Il registro da' il nome in maiuscolo: la conferma d'accesso usa lo stesso nome intero delle Impostazioni e
    // dell'hub «Altro» («Mario Rossi»), non «MARIO».
    val auth = FakeAuthRepository()
    auth.loginGate = CompletableDeferred(
      Result.success(session().copy(profile = StudentProfile(name = "MARIO", surname = "ROSSI"))),
    )
    val model = mainViewModel(auth)

    model.pendingAuthConfirmation.test {
      assertEquals(null, awaitItem())
      model.login("studente", "synthetic-pass")
      assertEquals("Mario Rossi", awaitItem())
      cancelAndIgnoreRemainingEvents()
    }
  }

  private fun mainViewModel(
    auth: FakeAuthRepository,
    settings: FakeSettingsRepository = FakeSettingsRepository(AppSettings()),
  ) = MainViewModel(auth, settings, RecordingAppUpdater(), FakeSchoolYearRepository(), FakeDashboardRepository(), accountSyncScheduler)

  @Test
  fun linkYearSwitchSelectsTheRequestedYearAndReportsSuccess() = runTest {
    val years = FakeSchoolYearRepository(SchoolYearRef(2025, 2026))
    val viewModel = MainViewModel(FakeAuthRepository(session()), FakeSettingsRepository(AppSettings()), RecordingAppUpdater(),
      years, FakeDashboardRepository(), accountSyncScheduler)
    testScheduler.advanceUntilIdle()

    viewModel.switchSchoolYearForLink("2024-2025")
    testScheduler.advanceUntilIdle()

    assertEquals(LinkYearSwitchState.Switched("2024-2025"), viewModel.linkYearSwitch.value)
    assertEquals(SchoolYearRef(2024, 2025), years.observeSelectedSchoolYear().first())
    viewModel.consumeLinkYearSwitch()
    assertEquals(LinkYearSwitchState.Idle, viewModel.linkYearSwitch.value)
  }

  @Test
  fun linkYearSwitchExplainsAFallbackInsteadOfOpeningTheWrongYear() = runTest {
    val years = FakeSchoolYearRepository(SchoolYearRef(2025, 2026))
    // The repository keeps the current year: the requested one is not available for this profile.
    years.selectAction = {}
    val viewModel = MainViewModel(FakeAuthRepository(session()), FakeSettingsRepository(AppSettings()), RecordingAppUpdater(),
      years, FakeDashboardRepository(), accountSyncScheduler)
    testScheduler.advanceUntilIdle()

    viewModel.switchSchoolYearForLink("2020-2021")
    testScheduler.advanceUntilIdle()

    val failed = viewModel.linkYearSwitch.value as LinkYearSwitchState.Failed
    assertEquals("2020-2021", failed.schoolYearId)
    assertEquals("L’anno 2020/21 non è disponibile per questo profilo: è rimasto selezionato il 2025/26.", failed.message)
  }

  @Test
  fun linkYearSwitchRejectsAnInvalidYearAndReportsRepositoryErrors() = runTest {
    val years = FakeSchoolYearRepository(SchoolYearRef(2025, 2026))
    years.selectAction = { throw java.io.IOException("offline") }
    val viewModel = MainViewModel(FakeAuthRepository(session()), FakeSettingsRepository(AppSettings()), RecordingAppUpdater(),
      years, FakeDashboardRepository(), accountSyncScheduler)
    testScheduler.advanceUntilIdle()

    viewModel.switchSchoolYearForLink("2024-2026")
    assertEquals(
      LinkYearSwitchState.Failed("2024-2026", "Il collegamento indica un anno scolastico non valido."),
      viewModel.linkYearSwitch.value,
    )

    viewModel.switchSchoolYearForLink("2024-2025")
    testScheduler.advanceUntilIdle()
    assertEquals(
      LinkYearSwitchState.Failed("2024-2025", "Non è stato possibile passare all’anno 2024/25: offline"),
      viewModel.linkYearSwitch.value,
    )
  }

  @Test
  fun schoolYearIdsParseOnlyConsecutiveYears() {
    assertEquals(SchoolYearRef(2024, 2025), parseSchoolYearId("2024-2025"))
    assertEquals(null, parseSchoolYearId("2024-2026"))
    assertEquals(null, parseSchoolYearId("2024"))
    assertEquals(null, parseSchoolYearId("abc-def"))
    assertEquals("2024/25", schoolYearLabelOf("2024-2025"))
    assertEquals("anno-x", schoolYearLabelOf("anno-x"))
  }

  @Test
  fun refreshingAltroAsksTheRegisterOnceAtATime() = runTest(testDispatcher) {
    val dashboard = FakeDashboardRepository().also { it.refreshGate = CompletableDeferred() }
    val viewModel = MainViewModel(
      FakeAuthRepository(session()), FakeSettingsRepository(AppSettings()), RecordingAppUpdater(),
      FakeSchoolYearRepository(), dashboard, accountSyncScheduler,
    )
    testScheduler.advanceUntilIdle()
    dashboard.refreshes.clear()

    viewModel.refreshMoreHub()
    viewModel.refreshMoreHub()
    testScheduler.advanceUntilIdle()
    assertEquals("tutto «Altro», anche se i dati sono recenti", listOf(true), dashboard.hubRefreshes)
    assertEquals("non il solo quadro della Home", emptyList<Boolean>(), dashboard.refreshes)
    assertEquals("student", viewModel.moreHubRefreshingFor.value)

    dashboard.refreshGate?.complete(Unit)
    testScheduler.advanceUntilIdle()
    assertEquals(null, viewModel.moreHubRefreshingFor.value)
  }

  @Test
  fun theSpinnerOfAltroBelongsToTheStudentWhoAskedForIt() = runTest(testDispatcher) {
    val dashboard = FakeDashboardRepository().also { it.refreshGate = CompletableDeferred() }
    val auth = FakeAuthRepository(session().copy(studentId = "anna"))
    val viewModel = MainViewModel(
      auth, FakeSettingsRepository(AppSettings()), RecordingAppUpdater(), FakeSchoolYearRepository(), dashboard, accountSyncScheduler,
    )
    testScheduler.advanceUntilIdle()

    viewModel.refreshMoreHub()
    testScheduler.advanceUntilIdle()
    assertEquals("anna", viewModel.moreHubRefreshingFor.value)

    // Anna esce mentre il registro risponde piano, ed entra Bruno: la rotella e' di Anna, e la pagina di Bruno non la mostra.
    auth.session.value = session().copy(studentId = "bruno")
    testScheduler.advanceUntilIdle()
    assertEquals("anna", viewModel.moreHubRefreshingFor.value)

    viewModel.refreshMoreHub()
    testScheduler.advanceUntilIdle()
    assertEquals("Bruno non aspetta Anna", listOf(true, true), dashboard.hubRefreshes)
    assertEquals("quello di Anna si ferma", 1, dashboard.hubCancellations)
    assertEquals("bruno", viewModel.moreHubRefreshingFor.value)

    dashboard.refreshGate?.complete(Unit)
    testScheduler.advanceUntilIdle()
    assertEquals(null, viewModel.moreHubRefreshingFor.value)
  }

  @Test
  fun altroNeverUsesADashboardOfSomeoneElse() = runTest(testDispatcher) {
    val dashboard = FakeDashboardRepository()
    dashboard.publish(DashboardSnapshot(todayLessons = listOf(
      Lesson(id = "l1", subject = "FISICA", date = "2026-12-10", time = "09:00", durationMinutes = 60),
    )))
    // Il quadro ancora in giro e' di Anna, che e' appena uscita.
    dashboard.latestIsCurrent = false
    val viewModel = MainViewModel(
      FakeAuthRepository(session()), FakeSettingsRepository(AppSettings()), RecordingAppUpdater(),
      FakeSchoolYearRepository(), dashboard, accountSyncScheduler,
      MoreHubSources(clock = flowOf(java.time.LocalDateTime.of(2026, 12, 10, 9, 30)), computeOn = testDispatcher),
    )
    val seen = openAltro(viewModel)
    assertEquals("$seen", listOf<String?>(null), seen.map { it.nextLessonLabel }.distinct())
  }

  @Test
  fun reenteringAltroKeepsTheLessonOfNow() = runTest(testDispatcher) {
    val dashboard = FakeDashboardRepository().also { it.slow = true }
    dashboard.publish(DashboardSnapshot(todayLessons = listOf(
      Lesson(id = "l1", subject = "FISICA", date = "2026-12-10", time = "09:00", durationMinutes = 60),
    )))
    val viewModel = MainViewModel(
      FakeAuthRepository(session()), FakeSettingsRepository(AppSettings()), RecordingAppUpdater(),
      FakeSchoolYearRepository(), dashboard, accountSyncScheduler,
      MoreHubSources(clock = flowOf(java.time.LocalDateTime.of(2026, 12, 10, 9, 30)), computeOn = testDispatcher),
    )
    openAltro(viewModel)
    val seen = openAltro(viewModel)
    assertEquals("$seen", listOf("Adesso · Fisica"), seen.map { it.nextLessonLabel }.distinct())
  }

  /** «Altro» riceve dalla Home le chiusure, e non da' per certa un'ora che e' da confermare. */
  @Test
  fun altroFollowsTheClosedDaysOfHome() = runTest(testDispatcher) {
    val lesson = Lesson(id = "l1", subject = "FISICA", date = "2026-12-10", time = "09:00", durationMinutes = 60)
    val thursdays = dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate(
      slots = listOf(dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot(dayOfWeek = 4, time = "09:00", durationMinutes = 60, subject = "FISICA")),
    )
    val closed = dev.antigravity.classevivaexpressive.core.domain.model.SchoolCalendar.of(
      emptyList(),
      listOf(dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem(
        id = "c", title = "Scuola chiusa", subtitle = "", date = "2026-12-10", category = dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory.EVENT,
      )),
    )
    fun labels(snapshot: DashboardSnapshot, timetable: dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate): List<String?> {
      val dashboard = FakeDashboardRepository().also { it.publish(snapshot) }
      val viewModel = MainViewModel(
        FakeAuthRepository(session()), FakeSettingsRepository(AppSettings()), RecordingAppUpdater(),
        FakeSchoolYearRepository(), dashboard, accountSyncScheduler,
        MoreHubSources(timetable = flowOf(timetable), clock = flowOf(java.time.LocalDateTime.of(2026, 12, 10, 9, 30)), computeOn = testDispatcher),
      )
      return listOf(openAltro(viewModel).last().nextLessonLabel)
    }
    assertEquals(listOf<String?>("Gio 17 dic 09:00 · Fisica"), labels(DashboardSnapshot(calendar = closed), thursdays))
    assertEquals(
      listOf<String?>(null),
      labels(DashboardSnapshot(todayLessons = listOf(lesson), lessonsToConfirm = setOf("l1")), dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate()),
    )
  }

  /** Quello che la pagina «Altro» vede ogni volta che la si apre, da quando la si apre. */
  private fun kotlinx.coroutines.test.TestScope.openAltro(viewModel: MainViewModel): MutableList<MoreHubSummary> {
    val seen = mutableListOf<MoreHubSummary>()
    val page = backgroundScope.launch { viewModel.moreHubSummary.collect { seen += it } }
    testScheduler.advanceUntilIdle()
    page.cancel()
    // La pagina chiusa da piu' dei 5 secondi in cui il riepilogo resta vivo.
    testScheduler.advanceTimeBy(6_000)
    testScheduler.runCurrent()
    return seen
  }

  /** Il registro risponde dopo un po', come Room fuori dal thread principale. */
  private fun <T> slowly(value: T) = kotlinx.coroutines.flow.flow {
    kotlinx.coroutines.delay(100)
    emit(value)
  }

  @Test
  fun reenteringAltroNeverPassesThroughZero() = runTest(testDispatcher) {
    val viewModel = MainViewModel(
      FakeAuthRepository(session()), FakeSettingsRepository(AppSettings()), RecordingAppUpdater(),
      FakeSchoolYearRepository(), FakeDashboardRepository(), accountSyncScheduler,
      MoreHubSources(
        absences = slowly(listOf(absence("a1", justified = false), absence("a2", justified = false))),
        notes = slowly(listOf(note("n1", read = false))),
        clock = flowOf(java.time.LocalDateTime.of(2026, 12, 10, 9, 30)),
        computeOn = testDispatcher,
      ),
    )
    openAltro(viewModel)
    repeat(2) {
      val seen = openAltro(viewModel)
      assertEquals("$seen", listOf(2), seen.map { it.pendingAbsencesCount }.distinct())
      assertEquals("$seen", listOf(1), seen.map { it.unreadNotesCount }.distinct())
    }
  }

  @Test
  fun anotherStudentNeverSeesTheNumbersOfTheOneBefore() = runTest(testDispatcher) {
    val auth = FakeAuthRepository(session().copy(studentId = "anna"))
    val absences = auth.session.flatMapLatest { session ->
      if (session?.studentId == "anna") flowOf((1..7).map { absence("a$it", justified = false) })
      else slowly(listOf(absence("b1", justified = false)))
    }
    val viewModel = MainViewModel(
      auth, FakeSettingsRepository(AppSettings()), RecordingAppUpdater(), FakeSchoolYearRepository(),
      FakeDashboardRepository(), accountSyncScheduler,
      MoreHubSources(absences = absences, clock = flowOf(java.time.LocalDateTime.of(2026, 12, 10, 9, 30)), computeOn = testDispatcher),
    )
    assertEquals(7, openAltro(viewModel).last().pendingAbsencesCount)

    auth.session.value = session().copy(studentId = "bruno")
    testScheduler.advanceUntilIdle()
    val year = viewModel.selectedSchoolYear.value?.id
    assertEquals(
      "la pagina scarta il riepilogo di Anna",
      MoreHubSummary(studentId = "bruno", schoolYearId = year),
      viewModel.moreHubSummary.value.heldFor("bruno", year),
    )
    val seen = openAltro(viewModel).filter { it.studentId == "bruno" }
    assertEquals("$seen", listOf(0, 1), seen.map { it.pendingAbsencesCount }.distinct())
  }

  @Test
  fun anotherYearNeverShowsTheNumbersOfTheOneBefore() = runTest(testDispatcher) {
    val years = FakeSchoolYearRepository(SchoolYearRef(2026, 2027))
    val absences = years.observeSelectedSchoolYear().flatMapLatest { year ->
      if (year.startYear == 2026) flowOf((1..7).map { absence("a$it", justified = false) })
      else slowly(listOf(absence("b1", justified = false)))
    }
    val viewModel = MainViewModel(
      FakeAuthRepository(session()), FakeSettingsRepository(AppSettings()), RecordingAppUpdater(), years,
      FakeDashboardRepository(), accountSyncScheduler,
      MoreHubSources(absences = absences, clock = flowOf(java.time.LocalDateTime.of(2026, 12, 10, 9, 30)), computeOn = testDispatcher),
    )
    assertEquals(7, openAltro(viewModel).last().pendingAbsencesCount)

    years.select(SchoolYearRef(2025, 2026))
    testScheduler.advanceUntilIdle()
    assertEquals(
      "la pagina scarta il riepilogo dell'anno prima",
      MoreHubSummary(studentId = "student", schoolYearId = "2025-2026"),
      viewModel.moreHubSummary.value.heldFor("student", "2025-2026"),
    )
    val seen = openAltro(viewModel).filter { it.schoolYearId == "2025-2026" }
    assertEquals("$seen", listOf(0, 1), seen.map { it.pendingAbsencesCount }.distinct())
  }

  @Test
  fun theSyncStatusOfAltroIsReadyBeforeThePageOpens() = runTest(testDispatcher) {
    val dashboard = FakeDashboardRepository()
    val done = SyncStatus(state = SyncState.IDLE, lastSuccessfulSyncEpochMillis = 1_000L)
    dashboard.publish(done)
    val viewModel = MainViewModel(
      FakeAuthRepository(session()), FakeSettingsRepository(AppSettings()), RecordingAppUpdater(),
      FakeSchoolYearRepository(), dashboard, accountSyncScheduler,
    )
    // La shell lo raccoglie da quando e' sullo schermo; «Altro» lo legge e basta.
    val shell = backgroundScope.launch { viewModel.syncStatus.collect {} }
    testScheduler.advanceUntilIdle()
    assertEquals(done, viewModel.syncStatus.value)

    // Aprire, lasciare e riaprire la pagina non lo fa ripartire da «mai completata».
    val seen = mutableListOf<SyncStatus>()
    val status = backgroundScope.launch { viewModel.syncStatus.collect { seen += it } }
    repeat(2) {
      val page = backgroundScope.launch { viewModel.moreHubSummary.collect {} }
      testScheduler.advanceUntilIdle()
      page.cancel()
      testScheduler.advanceTimeBy(6_000)
      testScheduler.runCurrent()
    }
    assertEquals(listOf(done), seen)
    status.cancel()
    shell.cancel()
  }

  // Dal critico su 1c02b44.

  @Test
  fun aYearSwitchWithAltroOpenNeverTagsOldNumbersWithTheNewYear() = runTest(testDispatcher) {
    val years = FakeSchoolYearRepository(SchoolYearRef(2026, 2027))
    val absences = years.observeSelectedSchoolYear().flatMapLatest { year ->
      if (year.startYear == 2026) flowOf((1..7).map { absence("a$it", justified = false) })
      else slowly(listOf(absence("b1", justified = false)))
    }
    val viewModel = MainViewModel(
      FakeAuthRepository(session()), FakeSettingsRepository(AppSettings()), RecordingAppUpdater(), years,
      FakeDashboardRepository(), accountSyncScheduler,
      MoreHubSources(absences = absences, clock = flowOf(java.time.LocalDateTime.of(2026, 12, 10, 9, 30)), computeOn = testDispatcher),
    )
    val seen = mutableListOf<MoreHubSummary>()
    // La pagina resta aperta (o chiusa da meno di 5 s: Impostazioni e ritorno, tablet a due pannelli).
    val page = backgroundScope.launch { viewModel.moreHubSummary.collect { seen += it } }
    testScheduler.advanceUntilIdle()
    assertEquals(7, seen.last().pendingAbsencesCount)

    years.select(SchoolYearRef(2025, 2026))
    testScheduler.advanceUntilIdle()
    val leaked = seen.filter { it.schoolYearId == "2025-2026" && it.pendingAbsencesCount == 7 }
    page.cancel()
    assertEquals("numeri del 2026/27 etichettati 2025/26 e quindi mostrati: $leaked", emptyList<MoreHubSummary>(), leaked)
    assertEquals("la pagina aperta passa all'anno nuovo", "2025-2026" to 1, seen.last().schoolYearId to seen.last().pendingAbsencesCount)
  }

  @Test
  fun anAccountSwitchWithin5sNeverTagsAnnasNumbersAsBrunos() = runTest(testDispatcher) {
    val auth = FakeAuthRepository(session().copy(studentId = "anna"))
    val absences = auth.session.flatMapLatest { session ->
      if (session?.studentId == "anna") flowOf((1..7).map { absence("a$it", justified = false) })
      else slowly(listOf(absence("b1", justified = false)))
    }
    val viewModel = MainViewModel(
      auth, FakeSettingsRepository(AppSettings()), RecordingAppUpdater(), FakeSchoolYearRepository(),
      FakeDashboardRepository(), accountSyncScheduler,
      MoreHubSources(absences = absences, clock = flowOf(java.time.LocalDateTime.of(2026, 12, 10, 9, 30)), computeOn = testDispatcher),
    )
    val seen = mutableListOf<MoreHubSummary>()
    val page = backgroundScope.launch { viewModel.moreHubSummary.collect { seen += it } }
    testScheduler.advanceUntilIdle()
    page.cancel()
    // Anna esce, Bruno entra entro i 5 secondi in cui il riepilogo resta vivo.
    testScheduler.advanceTimeBy(1_000); testScheduler.runCurrent()
    auth.session.value = session().copy(studentId = "bruno")
    testScheduler.runCurrent()
    val shown = viewModel.moreHubSummary.value
    val year = viewModel.selectedSchoolYear.value?.id
    assertEquals(
      "la pagina di Bruno mostrerebbe le 7 assenze di Anna",
      0, shown.heldFor("bruno", year).pendingAbsencesCount,
    )
  }

  @Test
  fun returningToAltroAfterARefreshEndedNeverFlashesTheSpinner() = runTest(testDispatcher) {
    val dashboard = FakeDashboardRepository().also { it.refreshGate = CompletableDeferred() }
    val viewModel = MainViewModel(
      FakeAuthRepository(session()), FakeSettingsRepository(AppSettings()), RecordingAppUpdater(),
      FakeSchoolYearRepository(), dashboard, accountSyncScheduler,
    )
    var spinner = backgroundScope.launch { viewModel.moreHubRefreshingFor.collect {} }
    testScheduler.advanceUntilIdle()
    viewModel.refreshMoreHub()
    testScheduler.advanceUntilIdle()
    assertEquals("student", viewModel.moreHubRefreshingFor.value)
    // Tocca «Aggiorna» e va su Home: la pagina «Altro» smette di raccogliere.
    spinner.cancel()
    testScheduler.advanceTimeBy(6_000); testScheduler.runCurrent()
    dashboard.refreshGate?.complete(Unit)
    testScheduler.advanceUntilIdle()
    // Torna su «Altro»: il primo fotogramma legge .value (collectAsStateWithLifecycle).
    val firstFrame = viewModel.moreHubRefreshingFor.value
    val frames = mutableListOf<String?>()
    spinner = backgroundScope.launch { viewModel.moreHubRefreshingFor.collect { frames += it } }
    testScheduler.advanceUntilIdle()
    spinner.cancel()
    assertEquals("primo fotogramma con la rotella accesa, poi spenta: $frames", null, firstFrame)
  }

  @Test
  fun aStaleFinallyNeverTurnsOffTheSpinnerOfANewerRefresh() = runTest(testDispatcher) {
    // A1 di Anna fermato da Bruno ma che finisce tardi (parte non cancellabile), poi Anna rientra e chiede A2.
    val firstGate = CompletableDeferred<Unit>()
    val laterGate = CompletableDeferred<Unit>()
    var calls = 0
    var running = 0
    val snapshots = MutableStateFlow(DashboardSnapshot())
    val dashboard = object : DashboardRepository {
      override fun observeDashboard(): Flow<DashboardSnapshot> = snapshots
      override suspend fun refreshDashboard(force: Boolean): Result<DashboardSnapshot> = Result.success(snapshots.value)
      override suspend fun refreshMoreHub(force: Boolean): Result<DashboardSnapshot> {
        val call = ++calls
        running++
        try {
          if (call == 1) kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { firstGate.await() }
          else laterGate.await()
        } finally {
          running--
        }
        return Result.success(snapshots.value)
      }
    }
    val auth = FakeAuthRepository(session().copy(studentId = "anna"))
    val viewModel = MainViewModel(
      auth, FakeSettingsRepository(AppSettings()), RecordingAppUpdater(), FakeSchoolYearRepository(), dashboard,
      accountSyncScheduler,
    )
    testScheduler.advanceUntilIdle()
    viewModel.refreshMoreHub() // A1
    testScheduler.advanceUntilIdle()
    auth.session.value = session().copy(studentId = "bruno")
    testScheduler.advanceUntilIdle()
    viewModel.refreshMoreHub() // B1, cancella A1 (che pero' non si ferma subito)
    testScheduler.advanceUntilIdle()
    auth.session.value = session().copy(studentId = "anna")
    testScheduler.advanceUntilIdle()
    viewModel.refreshMoreHub() // A2, cancella B1
    testScheduler.advanceUntilIdle()
    assertEquals("anna", viewModel.moreHubRefreshingFor.value)
    firstGate.complete(Unit) // A1 finisce ora: il suo finally vede "anna" e spegne la rotella di A2
    testScheduler.advanceUntilIdle()
    val stillRunning = running
    val spinning = viewModel.moreHubRefreshingFor.value == "anna"
    viewModel.refreshMoreHub() // un altro tocco: parte A3 accanto ad A2?
    testScheduler.advanceUntilIdle()
    val callsAfterTap = calls
    laterGate.complete(Unit)
    testScheduler.advanceUntilIdle()
    assertEquals("A2 e' ancora in corso ($stillRunning) ma la rotella e' spenta; chiamate $callsAfterTap", stillRunning > 0, spinning)
  }

  @Test
  fun aRefreshThatAnswersAtOnceTurnsTheSpinnerOff() = runTest(testDispatcher) {
    // Main.immediate fa partire subito un launch normale: se finisse prima di essere ricordato come l'aggiornamento
    // in corso, il suo finally non si riconoscerebbe e la rotella resterebbe accesa per sempre.
    val dashboard = FakeDashboardRepository()
    val viewModel = MainViewModel(
      FakeAuthRepository(session()), FakeSettingsRepository(AppSettings()), RecordingAppUpdater(),
      FakeSchoolYearRepository(), dashboard, accountSyncScheduler,
    )
    testScheduler.advanceUntilIdle()
    viewModel.refreshMoreHub()
    testScheduler.advanceUntilIdle()
    assertEquals(null, viewModel.moreHubRefreshingFor.value)
    viewModel.refreshMoreHub()
    testScheduler.advanceUntilIdle()
    assertEquals(2, dashboard.hubRefreshes.size)
    assertEquals(null, viewModel.moreHubRefreshingFor.value)
  }

  @Test
  fun moreHubSummary_collectsLiveCountsFromEverySectionOnlyWhileObserved() = runTest(testDispatcher) {
    // Giovedi' 10 dicembre 2026, 9:30: Matematica e' in corso.
    val now = java.time.LocalDateTime.of(2026, 12, 10, 9, 30)
    val viewModel = MainViewModel(
      authRepository = FakeAuthRepository(session().copy(profile = StudentProfile(name = "Mario", surname = "Rossi", schoolClass = "4F"))),
      settingsRepository = FakeSettingsRepository(AppSettings()),
      updater = RecordingAppUpdater(),
      schoolYearRepository = FakeSchoolYearRepository(SchoolYearRef(2026, 2027)),
      dashboardRepository = FakeDashboardRepository(),
      accountSyncScheduler = accountSyncScheduler,
      moreHubSources = MoreHubSources(
        absences = flowOf(listOf(
          absence("a1", justified = false),
          absence("a2", justified = true),
          absence("a3", justified = false),
        )),
        homeworks = flowOf(listOf(
          Homework(id = "h1", subject = "MATEMATICA", description = "Esercizi", dueDate = "2026-12-11"),
          Homework(id = "h2", subject = "FISICA", description = "", dueDate = "2026-12-14"),
          Homework(id = "h3", subject = "STORIA", description = "", dueDate = "2026-12-01"),
          Homework(id = "h4", subject = "INGLESE", description = "", dueDate = "2026-12-12", done = true),
        )),
        timetable = flowOf(TimetableTemplate(slots = listOf(
          TemplateSlot(dayOfWeek = 4, time = "09:00", durationMinutes = 60, subject = "MATEMATICA", teacher = "Rossi"),
          TemplateSlot(dayOfWeek = 4, time = "10:00", durationMinutes = 60, subject = "FISICA", teacher = "Bianchi"),
        ))),
        notes = flowOf(listOf(note("n1", read = false), note("n2", read = true))),
        materials = flowOf(listOf(material("m1"), material("m2"))),
        documents = flowOf(listOf(DocumentItem(id = "d1", title = "Pagella", detail = "", kind = DocumentKind.SCHOOL_REPORT))),
        studentScore = flowOf(StudentScoreSnapshot(84.4, "Ottimo", 0L, emptyList(), "")),
        clock = flowOf(now),
        computeOn = testDispatcher,
      ),
    )
    testScheduler.advanceUntilIdle()
    // Nessuno guarda la pagina «Altro»: il riepilogo non si calcola (e l'avvio non paga niente).
    assertEquals(MoreHubSummary(), viewModel.moreHubSummary.value)

    val observer = backgroundScope.launch { viewModel.moreHubSummary.collect {} }
    testScheduler.advanceUntilIdle()

    assertEquals(
      MoreHubSummary(
        pendingAbsencesCount = 2,
        totalAbsencesCount = 3,
        openHomeworksCount = 2,
        nextHomeworkSubject = "Matematica",
        nextLessonLabel = "Adesso · Matematica",
        unreadNotesCount = 1,
        totalNotesCount = 2,
        materialsCount = 2,
        documentsBadge = "Pagella",
        professorsCount = 2,
        studentScoreLabel = "84/100",
        student = studentIdentity("Mario", "Rossi"),
        schoolClass = "4F",
        schoolYearLabel = "2026/27",
        isSyncHealthy = true,
        studentId = "student",
        schoolYearId = "2026-2027",
      ),
      viewModel.moreHubSummary.value,
    )
    observer.cancel()
  }

  @Test
  fun moreHubSummary_aBrokenSectionLosesOnlyItsOwnBadge() = runTest(testDispatcher) {
    val dashboard = FakeDashboardRepository()
    val viewModel = MainViewModel(
      authRepository = FakeAuthRepository(session()),
      settingsRepository = FakeSettingsRepository(AppSettings()),
      updater = RecordingAppUpdater(),
      schoolYearRepository = FakeSchoolYearRepository(),
      dashboardRepository = dashboard,
      accountSyncScheduler = accountSyncScheduler,
      moreHubSources = MoreHubSources(
        homeworks = kotlinx.coroutines.flow.flow { throw java.io.IOException("database chiuso") },
        notes = flowOf(listOf(note("n1", read = false))),
        // Una sorgente che non risponde mai non deve tenere ferma la pagina.
        materials = kotlinx.coroutines.flow.flow { CompletableDeferred<Unit>().await() },
        clock = flowOf(java.time.LocalDateTime.of(2026, 12, 10, 9, 30)),
        computeOn = testDispatcher,
      ),
    )
    val observer = backgroundScope.launch { viewModel.moreHubSummary.collect {} }
    testScheduler.advanceUntilIdle()

    val summary = viewModel.moreHubSummary.value
    assertEquals(0, summary.openHomeworksCount)
    assertEquals(null, summary.nextHomeworkSubject)
    assertEquals(0, summary.materialsCount)
    assertEquals(1, summary.unreadNotesCount)
    assertEquals("Studente", summary.student.displayName)
    assertEquals(true, summary.isSyncHealthy)

    dashboard.publish(SyncStatus(state = SyncState.ERROR, message = "offline"))
    testScheduler.advanceUntilIdle()
    assertEquals(false, viewModel.moreHubSummary.value.isSyncHealthy)
    assertEquals(1, viewModel.moreHubSummary.value.unreadNotesCount)
    observer.cancel()
  }

  /** Tutto l'anno di lezioni si rilegge fuori dal thread principale, che intanto anima l'apertura di «Altro». */
  @Test
  fun moreHubSummary_isComputedOffTheMainThread() = runTest(testDispatcher) {
    val main = Thread.currentThread()
    val readOn = CopyOnWriteArrayList<Thread>()
    val year = listOf(Lesson(id = "l1", subject = "FISICA", date = "2026-12-10", time = "09:00", durationMinutes = 60))
    val lessons = object : AbstractList<Lesson>() {
      override val size: Int get() = year.size
      override fun get(index: Int): Lesson = year[index].also { readOn += Thread.currentThread() }
    }
    val viewModel = MainViewModel(
      FakeAuthRepository(session()), FakeSettingsRepository(AppSettings()), RecordingAppUpdater(),
      FakeSchoolYearRepository(), FakeDashboardRepository(), accountSyncScheduler,
      MoreHubSources(lessons = flowOf(lessons), clock = flowOf(java.time.LocalDateTime.of(2026, 12, 10, 9, 30))),
    )
    val page = backgroundScope.launch { viewModel.moreHubSummary.collect {} }
    // Il calcolo sta su un thread vero, che l'orologio finto di runTest non aspetta.
    val label = withContext(Dispatchers.Default) {
      withTimeout(10_000) { viewModel.moreHubSummary.first { it.nextLessonLabel != null }.nextLessonLabel }
    }
    page.cancel()
    assertEquals("Adesso · Fisica", label)
    assertEquals("letture sul thread principale", emptyList<Thread>(), readOn.filter { it === main })
    assertEquals(true, readOn.isNotEmpty())
  }

  private fun absence(id: String, justified: Boolean) = AbsenceRecord(
    id = id,
    date = "2026-11-0${id.last()}",
    type = AbsenceType.ABSENCE,
    justified = justified,
  )

  private fun note(id: String, read: Boolean) = Note(
    id = id,
    categoryCode = "NTCL",
    categoryLabel = "Nota disciplinare",
    title = "Nota",
    contentPreview = "",
    date = "2026-11-20",
    author = "Docente",
    read = read,
    severity = "",
  )

  private fun material(id: String) = MaterialItem(
    id = id,
    teacherId = "t1",
    teacherName = "Rossi",
    folderId = "f1",
    folderName = "Cartella",
    title = "File $id",
    objectId = id,
    objectType = "file",
    sharedAt = "2026-11-20",
    capabilityState = CapabilityState(),
  )

  private fun session() = UserSession(
    token = "token",
    studentId = "student",
    username = "studente",
    profile = StudentProfile(name = "Studente"),
  )
}

private class FakeAuthRepository(
  initialSession: UserSession? = null,
) : AuthRepository {
  override val session = MutableStateFlow(initialSession)
  override val authenticationState = MutableStateFlow(AuthenticationState(
    rest = if (initialSession == null) RestAuthenticationState.SIGNED_OUT else RestAuthenticationState.READY,
  ))
  var loginCount = 0
  var loginGate: CompletableDeferred<Result<UserSession>>? = null
  var restoreAction: (suspend () -> UserSession?)? = null
  var logoutAction: (suspend () -> Unit)? = null
  var logoutCount = 0
  var epoch: Long = 42L
  override fun authenticationEpoch(): Long = epoch
  override suspend fun restore(): UserSession? = restoreAction?.invoke()
  override suspend fun login(username: String, password: String): Result<UserSession> {
    loginCount++
    return loginGate?.await() ?: Result.failure(UnsupportedOperationException())
  }
  override suspend fun logout() {
    logoutCount++
    logoutAction?.invoke()
  }
  var canStartOver = false
  override fun canStartOver(): Boolean = canStartOver
  var startOverCount = 0
  var startOverAction: (suspend () -> Boolean)? = null
  override suspend fun startOver(): Boolean {
    startOverCount++
    return startOverAction?.invoke() ?: false
  }
}

private class FakeSettingsRepository(
  settings: AppSettings,
) : SettingsRepository {
  private val settings = MutableStateFlow(settings)
  var notificationRuntimeRefreshCount = 0
    private set
  var liveTimetableRefreshCount = 0
    private set

  fun resetCounters() {
    notificationRuntimeRefreshCount = 0
    liveTimetableRefreshCount = 0
  }

  override fun observeSettings(): Flow<AppSettings> = settings
  override fun observeNotificationRuntimeState(): Flow<NotificationRuntimeState> {
    return flowOf(NotificationRuntimeState())
  }
  override suspend fun updateThemeMode(mode: dev.antigravity.classevivaexpressive.core.domain.model.ThemeMode) = Unit
  override suspend fun updateAccentMode(mode: dev.antigravity.classevivaexpressive.core.domain.model.AccentMode) = Unit
  override suspend fun updateCustomAccent(name: String) = Unit
  override suspend fun setDynamicColorEnabled(enabled: Boolean) = Unit
  override suspend fun setAmoledEnabled(enabled: Boolean) = Unit
  override suspend fun setHapticsEnabled(enabled: Boolean) = Unit
  override suspend fun setGlassPreference(preference: Float?) = Unit
  override suspend fun updateAppearance(patch: dev.antigravity.classevivaexpressive.core.domain.model.AppearancePatch) = Unit
  override suspend fun setNotificationsEnabled(enabled: Boolean) = Unit
  override suspend fun setPeriodicSyncEnabled(enabled: Boolean) = Unit
  override suspend fun updateNotificationPreferences(
    preferences: dev.antigravity.classevivaexpressive.core.domain.model.NotificationPreferences,
  ) = Unit
  override suspend fun setNotificationCategoryEnabled(channelId: String, enabled: Boolean) = Unit
  override suspend fun refreshNotificationRuntimeState() {
    notificationRuntimeRefreshCount += 1
  }
  override suspend fun sendTestNotification(): Result<Unit> = Result.success(Unit)
  override suspend fun sendTestNotificationForChannel(channelId: String): Result<Unit> = Result.success(Unit)
  override suspend fun updateGatewayBaseUrl(url: String) = Unit
  override suspend fun refreshLiveTimetable() {
    liveTimetableRefreshCount += 1
  }
  override suspend fun ignoreStableUpdateVersion(version: String) {
    settings.value = settings.value.copy(ignoredStableUpdateVersion = version)
  }
  override suspend fun setSubjectColor(key: String, argb: Int?) {
    val colors = settings.value.subjectColors
    settings.value = settings.value.copy(subjectColors = if (argb == null) colors - key else colors + (key to argb))
  }
  override suspend fun resetSubjectColors() {
    settings.value = settings.value.copy(subjectColors = emptyMap())
  }
}

private class FakeSchoolYearRepository(
  initialYear: SchoolYearRef = SchoolYearSelectionPolicy.current(LocalDate.now()),
) : SchoolYearRepository {
  private val fallbacks = MutableSharedFlow<SchoolYearFallbackEvent>(extraBufferCapacity = 1)
  private val selected = MutableStateFlow(initialYear)
  val acknowledgedIds = mutableListOf<String>()

  suspend fun emitFallback(event: SchoolYearFallbackEvent) {
    fallbacks.emit(event)
  }

  fun select(year: SchoolYearRef) {
    selected.value = year
  }

  override fun observeSelectedSchoolYear(): Flow<SchoolYearRef> = selected

  override fun observeAvailableSchoolYears(): Flow<List<SchoolYearRef>> =
    flowOf(listOf(SchoolYearRef(2025, 2026)))

  override fun observeFallbackEvents(): Flow<SchoolYearFallbackEvent> = fallbacks

  /** What selecting a year does; by default it becomes the selected year. */
  var selectAction: suspend (SchoolYearRef) -> Unit = { select(it) }

  override suspend fun selectSchoolYear(year: SchoolYearRef) {
    selectAction(year)
  }

  override suspend fun selectAutomaticFallback(requested: SchoolYearRef): SchoolYearFallbackEvent? = null

  override suspend fun acknowledgeFallbackEvent(id: String) {
    acknowledgedIds += id
  }
}

private class FakeDashboardRepository : DashboardRepository {
  private val snapshots = MutableStateFlow(DashboardSnapshot())

  fun publish(status: SyncStatus) {
    snapshots.value = snapshots.value.copy(syncStatus = status)
  }

  fun publish(snapshot: DashboardSnapshot) {
    snapshots.value = snapshot
  }

  override fun observeDashboard(): Flow<DashboardSnapshot> =
    if (slow) kotlinx.coroutines.flow.flow { kotlinx.coroutines.delay(100); emitAll(snapshots) } else snapshots

  val refreshes = mutableListOf<Boolean>()
  var refreshGate: CompletableDeferred<Unit>? = null

  override suspend fun refreshDashboard(force: Boolean): Result<DashboardSnapshot> {
    refreshes += force
    refreshGate?.await()
    return Result.success(snapshots.value)
  }

  val hubRefreshes = mutableListOf<Boolean>()
  var hubCancellations = 0

  override suspend fun refreshMoreHub(force: Boolean): Result<DashboardSnapshot> {
    hubRefreshes += force
    try {
      refreshGate?.await()
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
      hubCancellations++
      throw cancelled
    }
    return Result.success(snapshots.value)
  }

  /** Il quadro arriva dopo un po', come dal database; l'ultimo calcolato c'e' subito. */
  var slow = false

  /** Falso quando il quadro pubblicato non e' dello studente e dell'anno di adesso (come fa il repository vero). */
  var latestIsCurrent = true

  override fun latestDashboard(): DashboardSnapshot? = snapshots.value.takeIf { latestIsCurrent }
}

private class RecordingAppUpdater : AppUpdater {
  override suspend fun check(
    currentVersionName: String,
    channel: UpdateChannel,
    ignoredVersion: String,
  ): Result<AvailableAppUpdate?> = Result.success(null)

  override fun install(update: AvailableAppUpdate): Flow<AppUpdateInstallState> =
    flowOf(AppUpdateInstallState.Installed(update.apkAsset))
}
