package dev.antigravity.classevivaexpressive.qa

import dev.antigravity.classevivaexpressive.core.data.repository.SchoolDataRepository
import dev.antigravity.classevivaexpressive.core.data.repository.SchoolReminderRefresher
import dev.antigravity.classevivaexpressive.core.data.sync.SchoolSyncCoordinator
import dev.antigravity.classevivaexpressive.core.database.database.DatabaseModule
import dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore
import dev.antigravity.classevivaexpressive.core.datastore.SecureSessionPersistence
import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import dev.antigravity.classevivaexpressive.core.datastore.SettingsStore
import dev.antigravity.classevivaexpressive.core.datastore.StoredCredentials
import dev.antigravity.classevivaexpressive.core.datastore.TimetableTemplateStore
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.usecase.PredictiveTimetableUseCase
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import java.net.ProxySelector
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** La giornata inventata riempie davvero la Home, senza l'avviso rosso, e niente lascia il telefono. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DemoDayTest {
  private val app = RuntimeEnvironment.getApplication()
  private val proxies = ProxySelector.getDefault()

  @After fun restoreProxies() = ProxySelector.setDefault(proxies)

  @Test fun theHomeHasAFullDayAndNothingToComplainAbout() = runBlocking {
    val db = DatabaseModule.provideDatabase(app)
    val fixtures = object : OfflineNavigationQaEntryPoint {
      private val session = SessionStore(MemoryPersistence())
      private val settings = SettingsStore(app)
      private val years = SchoolYearStore(app)
      override fun sessionStore() = session
      override fun settingsStore() = settings
      override fun schoolYearStore() = years
      override fun gradeDao() = db.gradeDao()
      override fun database() = db
    }
    val today = LocalDate.now()
    fill(fixtures, today)

    val coordinator = mockk<SchoolSyncCoordinator>(relaxed = true) {
      every { syncStatus } returns MutableStateFlow(SyncStatus())
      every { attempts } returns MutableStateFlow(emptyMap())
    }
    val home = SchoolDataRepository(
      json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true },
      snapshotCacheDao = db.snapshotCacheDao(), syncMetadataDao = db.syncMetadataDao(), customEventDao = db.customEventDao(),
      studentScoreDao = db.studentScoreDao(), downloadRecordDao = db.downloadRecordDao(), seenGradeDao = db.seenGradeDao(),
      subjectGoalDao = db.subjectGoalDao(), changeHistoryDao = db.changeHistoryDao(), gradeDao = db.gradeDao(), agendaDao = db.agendaDao(),
      agendaCategoryOverrideDao = db.agendaCategoryOverrideDao(), homeworkCompletionDao = db.homeworkCompletionDao(),
      absenceDao = db.absenceDao(), communicationDao = db.communicationDao(), attachmentCacheDao = db.attachmentCacheDao(),
      materialDao = db.materialDao(), documentDao = db.documentDao(), syncCoordinator = coordinator, downloadManager = mockk(relaxed = true),
      sessionStore = fixtures.sessionStore(), schoolYearStore = fixtures.schoolYearStore(), timetableTemplateStore = TimetableTemplateStore(app),
      capabilityResolver = mockk(relaxed = true), predictiveTimetableUseCase = PredictiveTimetableUseCase(),
      externalDashboardInvalidators = emptySet(), context = app, reminderRefresher = SchoolReminderRefresher.NoOp,
    ).observeDashboard().first()
    db.close()

    assertEquals("Alex", home.profile.name)
    if (today.dayOfWeek != java.time.DayOfWeek.SUNDAY) assertEquals(5, home.todayLessons.size)
    assertEquals(1, home.unseenGrades.size)
    assertTrue("compiti e verifiche: ${home.upcomingItems.size}", home.upcomingItems.size >= 4)
    assertEquals(1, home.unreadCommunications.size)
    assertEquals(SyncState.IDLE, home.syncStatus.state)
    assertNull(home.syncStatus.message)
    assertTrue("«Aggiornato» invece di «Mai aggiornato»", home.syncStatus.lastSuccessfulSyncEpochMillis != null)
  }

  @Test fun noRequestLeavesThePhone() {
    ProxySelector.setDefault(NowhereProxy)
    val request = Request.Builder().url("https://web.spaggiari.eu/").build()
    assertThrows(IOException::class.java) { OkHttpClient().newCall(request).execute() }
  }

  private class MemoryPersistence : SecureSessionPersistence {
    private var stored: String? = null
    override fun readSnapshot(): String? = stored
    override fun readLegacySession(): String? = null
    override fun readLegacyCredentials(): StoredCredentials? = null
    override fun commit(snapshot: String?): Boolean { stored = snapshot; return true }
  }
}
