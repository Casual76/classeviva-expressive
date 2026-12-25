package dev.antigravity.classevivaexpressive.core.data.sync

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.work.Data
import androidx.work.WorkerParameters
import dev.antigravity.classevivaexpressive.core.data.notifications.AccessChannelId
import dev.antigravity.classevivaexpressive.core.data.notifications.SyncNotificationDispatcher
import dev.antigravity.classevivaexpressive.core.data.notifications.buildAccessExpiredMessage
import dev.antigravity.classevivaexpressive.core.data.notifications.installSchoolNotifications
import dev.antigravity.classevivaexpressive.core.data.preview.PrivateSessionDataCleaner
import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.datastore.CieCredentials
import dev.antigravity.classevivaexpressive.core.datastore.SettingsStore
import dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore
import dev.antigravity.classevivaexpressive.core.datastore.StoredAuthSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.AuthMethod
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationPreferences
import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.fluidengine.notify.testing.FluidNotifyTesting
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class AccessExpiredNoticeTest {
  private val app: Context = RuntimeEnvironment.getApplication()
  private val manager = app.getSystemService(NotificationManager::class.java)
  private val store = testSessionStore()
  private val settings = MutableStateFlow(AppSettings(periodicSyncEnabled = true))
  private val coordinator = mockk<SchoolSyncCoordinator>(relaxed = true)
  private val cleaner = PrivateSessionDataCleaner(app, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true))

  @Before fun start() {
    FluidNotifyTesting.reset()
    installSchoolNotifications(app)
    mockkObject(SyncWorkScheduler)
    every { SyncWorkScheduler.scheduleNext(any(), any()) } just Runs
    every { SyncWorkScheduler.cancel(any()) } just Runs
    coEvery { coordinator.refreshCurrentSchoolYearForNotifications(any(), any(), any()) } returns SyncStatus()
  }

  @After fun stop() {
    unmockkObject(SyncWorkScheduler)
    FluidNotifyTesting.reset()
  }

  @Test fun passwordExpiringDuringARunIsAnnouncedOnceAndNeverAgain() = runBlocking {
    expireDuringNextRun()
    run()
    val notice = assertNotNullNotice()
    assertEquals("Accesso da aggiornare", notice.extras.getString(Notification.EXTRA_TITLE))
    assertEquals("Finché non accedi di nuovo non arrivano novità.", notice.extras.getString(Notification.EXTRA_TEXT))
    assertEquals("classevivaexpressive://open/access", buildAccessExpiredMessage().open)
    verify(exactly = 0) { SyncWorkScheduler.scheduleNext(any(), any()) }

    // Tolto dalla persona: ne' un altro giro ne' un processo nuovo (riavvio, aggiornamento dell'app) lo ripetono.
    manager.cancelAll()
    run()
    assertNull(notice())
    FluidNotifyTesting.reset()
    installSchoolNotifications(app)
    run()
    assertNull(notice())
  }

  @Test fun cieExpiredBeforeTheRunIsAnnouncedToo() = runBlocking {
    val now = store.readAuthSnapshot()!!
    store.writeAuthSnapshot(StoredAuthSnapshot(
      session = now.session!!.copy(authMethod = AuthMethod.CIE, ident = "S1"),
      cie = CieCredentials("pa", "refresh", "S1", 1L),
      authenticationState = now.authenticationState.copy(rest = RestAuthenticationState.REAUTHENTICATION_REQUIRED),
    ))
    run()
    assertNotNullNotice()
    Unit
  }

  /** Con l'app aperta la scadenza fa annullare il giro in corso: l'avviso parte lo stesso. */
  @Test fun aRunCancelledByTheExpiryStillAnnouncesIt() = runBlocking {
    val expired = CompletableDeferred<Unit>()
    coEvery { coordinator.refreshCurrentSchoolYearForNotifications(any(), any(), any()) } coAnswers {
      expire()
      expired.complete(Unit)
      awaitCancellation()
    }
    val job = launch { worker().doWork() }
    expired.await()
    job.cancelAndJoin()
    drain()
    assertNotNullNotice()
    Unit
  }

  @Test fun aNewAccessRemovesItAndTheNextExpiryIsAnnouncedAgain() = runBlocking {
    expireDuringNextRun()
    run()
    assertNotNullNotice()
    renew()
    cleaner.markNotificationSessionActive("student-1")
    drain()
    assertNull(notice())
    expireDuringNextRun()
    run()
    assertNotNullNotice()
    // Se l'app e' morta prima di toglierlo, lo toglie il primo giro riuscito.
    renew()
    coEvery { coordinator.refreshCurrentSchoolYearForNotifications(any(), any(), any()) } returns SyncStatus()
    run()
    assertNull(notice())
  }

  @Test fun restoreChecksTheDurableSessionAfterInterruptedCleanup() = runBlocking {
    val auth = dev.antigravity.classevivaexpressive.core.data.repository.SchoolAuthRepository(
      store, coordinator, mockk(relaxed = true), cleaner,
    )
    expireDuringNextRun()
    run()
    auth.restore()
    drain()
    assertNotNullNotice()
    renew()
    auth.restore()
    drain()
    assertNull(notice())
    expireDuringNextRun()
    run()
    assertNotNullNotice()
    store.clear()
    auth.restore()
    drain()
    assertNull(notice())
  }

  @Test fun logoutRemovesItAndForgetsIt() = runBlocking {
    expireDuringNextRun()
    run()
    assertNotNullNotice()
    cleaner.clear("student-1")
    drain()
    assertNull(notice())
    renew()
    expireDuringNextRun()
    run()
    assertNotNullNotice()
    Unit
  }

  @Test fun switchesAlreadyTurnedOffAreRespected() = runBlocking {
    settings.value = AppSettings(periodicSyncEnabled = true, notificationPreferences = NotificationPreferences(enabled = false))
    expireDuringNextRun()
    run()
    assertNull(notice())
    settings.value = AppSettings(periodicSyncEnabled = true)
    Shadows.shadowOf(manager).setNotificationsEnabled(false)
    run()
    assertNull(notice())
    // Non detto non vuol dire gia' detto: riaccese le notifiche, il giro dopo lo dice.
    Shadows.shadowOf(manager).setNotificationsEnabled(true)
    run()
    assertNotNullNotice()
    Unit
  }

  private fun expire() {
    val now = store.readAuthSnapshot()!!
    store.writeAuthSnapshot(now.copy(authenticationState = now.authenticationState.copy(rest = RestAuthenticationState.REAUTHENTICATION_REQUIRED)))
  }

  private fun renew() {
    val now = store.readAuthSnapshot()!!
    store.writeAuthSnapshot(now.copy(authenticationState = now.authenticationState.copy(rest = RestAuthenticationState.READY)))
  }

  private fun expireDuringNextRun() {
    coEvery { coordinator.refreshCurrentSchoolYearForNotifications(any(), any(), any()) } coAnswers {
      expire()
      SyncStatus(state = SyncState.ERROR)
    }
  }

  private fun notice(): Notification? = manager.activeNotifications.singleOrNull { it.notification.channelId == AccessChannelId }?.notification

  private fun assertNotNullNotice(): Notification = notice().also { assertNotNull(it) }!!

  private fun drain() = ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS)

  private fun worker(): SchoolSyncWorker {
    val params = mockk<WorkerParameters>(relaxed = true)
    every { params.inputData } returns Data.EMPTY
    return SchoolSyncWorker(
      app, params, store,
      mockk<SettingsStore> { every { settings } returns this@AccessExpiredNoticeTest.settings },
      mockk<SchoolYearStore> { every { currentSchoolYearRef() } returns SchoolYearRef(2026, 2027) },
      mockk(relaxed = true) { coEvery { getByKey(any()) } returns null },
      coordinator, mockk<SyncNotificationDispatcher>(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), emptySet(),
    )
  }

  private suspend fun run() {
    worker().doWork()
    drain()
    assertTrue(manager.activeNotifications.count { it.notification.channelId == AccessChannelId } <= 1)
  }
}
