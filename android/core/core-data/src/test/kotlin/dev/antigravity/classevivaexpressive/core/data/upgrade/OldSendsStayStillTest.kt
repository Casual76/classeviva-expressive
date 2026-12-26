package dev.antigravity.classevivaexpressive.core.data.upgrade

import android.content.Context
import android.util.Log
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dev.antigravity.classevivaexpressive.core.data.notifications.SyncNotificationDispatcher
import dev.antigravity.classevivaexpressive.core.data.notifications.SyncSnapshotPayloads
import dev.antigravity.classevivaexpressive.core.data.sync.SchoolSyncCoordinator
import dev.antigravity.classevivaexpressive.core.data.sync.SchoolSyncWorker
import dev.antigravity.classevivaexpressive.core.data.sync.SyncWorkScheduler
import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.database.database.AbsenceDao
import dev.antigravity.classevivaexpressive.core.database.database.AbsenceEntity
import dev.antigravity.classevivaexpressive.core.database.database.AgendaDao
import dev.antigravity.classevivaexpressive.core.database.database.CommunicationDao
import dev.antigravity.classevivaexpressive.core.database.database.CommunicationEntity
import dev.antigravity.classevivaexpressive.core.database.database.GradeDao
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheDao
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheEntity
import dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore
import dev.antigravity.classevivaexpressive.core.datastore.SettingsStore
import dev.antigravity.classevivaexpressive.core.datastore.TimetableTemplateStore
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSubmission
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.usecase.PredictiveTimetableUseCase
import dev.antigravity.classevivaexpressive.core.network.client.ApiSessionManager
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaApiService
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaAuthService
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaRestClient
import dev.antigravity.classevivaexpressive.core.network.client.PortalClient
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkClass
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkObject
import io.mockk.unmockkStatic
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * Chi aggiorna dalla 7.17.1, dalla 8.0.0 o dalla 8.0.1 con qualcosa rimasto da mandare alla scuola: un'assenza da
 * giustificare, una circolare che aspetta risposta, file, firma e adesione. Dopo l'aggiornamento non parte niente da solo.
 *
 * Quelle versioni non salvano gli invii su disco: di loro restano le righe e il lavoro di sincronizzazione in coda, con il
 * nome della classe e il numero dei giri falliti. Qui si parte da li', col coordinatore vero e un ClasseViva finto che
 * annota tutto quello che riceve.
 */
class OldSendsStayStillTest {
  private val server = MockWebServer()
  private val asked = ConcurrentLinkedQueue<String>()
  private val year = SchoolYearRef(2026, 2027)
  private val store = testSessionStore()
  private val cache = ConcurrentHashMap<String, SnapshotCacheEntity>()
  private val portal = mockk<PortalClient>(relaxed = true)
  private val years = mockk<SchoolYearStore>(relaxed = true) {
    every { observeSelectedSchoolYear() } returns flowOf(year)
    every { currentSchoolYearRef() } returns year
  }
  private val timetables = mockk<TimetableTemplateStore>(relaxed = true) {
    every { observeTemplate(any()) } returns flowOf(TimetableTemplate())
  }
  private val snapshots = mockk<SnapshotCacheDao>(relaxed = true) {
    coEvery { getByKey(any()) } answers { cache[firstArg()] }
    coEvery { upsert(any()) } answers { firstArg<SnapshotCacheEntity>().let { cache[it.cacheKey] = it } }
  }

  @Before fun start() {
    mockkStatic(Log::class)
    every { Log.i(any(), any()) } returns 0
    every { Log.w(any(), any<String>()) } returns 0
    mockkObject(SyncWorkScheduler)
    every { SyncWorkScheduler.scheduleNext(any(), any()) } just Runs
    every { SyncWorkScheduler.cancel(any()) } just Runs
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        val path = request.path.orEmpty()
        asked += "${request.method} $path"
        return MockResponse().setBody(
          when {
            "/absences/" in path -> """{"events":[{"evtId":"a1","evtCode":"ABA0","evtDate":"2026-11-17","isJustified":false,"justifyUrl":"$JustifyUrl"}]}"""
            path.endsWith("/noticeboard") -> """{"items":[{"cntId":"c1","pubId":"77","evtCode":"CF","cntTitle":"Gita","evtDate":"2026-11-17",
              "readStatus":false,"needSign":true,"needReply":true,"needJoin":true,"needFile":true}]}"""
            "/noticeboard/read/" in path -> """{"item":{"text":"Testo"},"reply":{"replJoin":true,"replSign":null}}"""
            else -> """{"grades":[],"lessons":[],"agenda":[],"items":[],"periods":[],"subjects":[],"NTTE":[],"NTCL":[],"NTWN":[],"NTST":[]}"""
          },
        )
      }
    }
    server.start()
  }

  @After fun stop() {
    unmockkObject(SyncWorkScheduler)
    unmockkStatic(Log::class)
    server.shutdown()
  }

  @Test fun theWorkLeftInTheQueueOnlyReads() = runBlocking {
    assertEquals("il nome salvato nella coda del telefono", QueuedWorker, SchoolSyncWorker::class.java.name)
    // Subito, e dopo tre giri andati male prima dell'aggiornamento.
    for (failures in listOf(0, 3)) {
      asked.clear()
      queuedWork(failures).doWork()
      assertAsked("/absences/", "/noticeboard", "/agenda/")
      assertNothingSent()
    }
  }

  @Test fun openingTheUpdatedAppOnlyReads() = runBlocking {
    val coordinator = coordinator()
    coordinator.refreshAll(force = true)
    val absences = coordinator.refreshAbsences(force = true).getOrThrow()
    coordinator.refreshHomeworks(force = true)

    assertAsked("/absences/", "/noticeboard", "/agenda/")
    assertEquals("l'assenza e' ancora da giustificare", listOf(false), absences.map { it.justified })
    assertNothingSent()
  }

  /** Senza questo, le due prove sopra sarebbero verdi anche con un ClasseViva finto che non si accorge di niente. */
  @Test fun theSameRegisterNoticesWhatAPersonSends() = runBlocking {
    val coordinator = coordinator()
    coordinator.submitHomework(HomeworkSubmission("h1", text = "Fatto", submitUrl = "https://web.spaggiari.eu/compiti/1"))
    coVerify(exactly = 1) { portal.submitHomework("https://web.spaggiari.eu/compiti/1", "Fatto", null) }

    coordinator.joinCommunication(
      CommunicationDetail(
        communication = Communication(
          id = "c1", pubId = "77", evtCode = "CF", title = "Gita", contentPreview = "", sender = "Scuola", date = "2026-11-17",
          read = false, needsJoin = true,
        ),
        content = "Testo", sourceStudentId = "student-1", sourceSchoolYearId = year.id,
      ),
    )
    assertTrue("$asked", sent().any { "/noticeboard/read/CF/77" in it })
  }

  private fun assertAsked(vararg parts: String) =
    parts.forEach { part -> assertTrue("mai chiesto $part: $asked", asked.any { part in it }) }

  /** L'elenco dei documenti e l'accesso sono letture, anche se ClasseViva le vuole in POST. */
  private fun sent() = asked.filterNot { it.startsWith("GET ") || it.endsWith("/documents") || "/auth/" in it }

  private fun assertNothingSent() {
    assertEquals(emptyList<String>(), sent())
    coVerify(exactly = 0) { portal.submitHomework(any(), any(), any()) }
    coVerify(exactly = 0) { portal.justifyAbsence(any(), any(), any(), any(), any()) }
    coVerify(exactly = 0) { portal.replyNoticeboard(any(), any(), any()) }
    coVerify(exactly = 0) { portal.uploadNoticeboard(any(), any(), any()) }
  }

  private fun queuedWork(failures: Int): SchoolSyncWorker {
    val parameters = mockk<WorkerParameters>(relaxed = true) {
      every { inputData } returns workDataOf(QueuedFailures to failures)
    }
    val settings = mockk<SettingsStore>(relaxed = true) {
      every { settings } returns MutableStateFlow(AppSettings(periodicSyncEnabled = true))
    }
    val notices = mockk<SyncNotificationDispatcher> {
      coEvery { dispatch(any(), any()) } coAnswers { secondArg<SyncSnapshotPayloads>() }
    }
    return SchoolSyncWorker(
      mockk<Context>(relaxed = true), parameters, store, settings, years, snapshots, coordinator(), notices, timetables,
      mockk(relaxed = true), emptySet(),
    )
  }

  private fun coordinator(): SchoolSyncCoordinator {
    val retrofit = Retrofit.Builder().baseUrl(server.url("/rest/")).client(OkHttpClient())
      .addConverterFactory(GsonConverterFactory.create()).build()
    val auth = retrofit.create(ClassevivaAuthService::class.java)
    val json = Json { ignoreUnknownKeys = true }
    val absences = mockk<AbsenceDao>(relaxed = true) {
      every { observeByYear(any(), any()) } returns flowOf(
        listOf(AbsenceEntity("a1", "student-1", year.id, "2026-11-17", "ABSENCE", null, false, true, null, null, JustifyUrl, null)),
      )
    }
    val communications = mockk<CommunicationDao>(relaxed = true) { coEvery { getUnread(any(), any()) } returns listOf(waitingNotice()) }
    val parts = listOf(
      json, absences, communications, portal, store, years, timetables, snapshots,
      mockk<GradeDao>(relaxed = true) { coEvery { getByYearOnce(any(), any()) } returns emptyList() },
      mockk<AgendaDao>(relaxed = true) { coEvery { getByYearOnce(any(), any()) } returns emptyList() },
      PredictiveTimetableUseCase(),
      ClassevivaRestClient(json, retrofit.create(ClassevivaApiService::class.java), auth, ApiSessionManager(store, auth)),
    )
    // Quello che qui non conta e' finto, qualunque cosa sia: la prova non dipende dall'elenco delle dipendenze.
    val constructor = SchoolSyncCoordinator::class.java.constructors.single { !it.isSynthetic }
    val arguments = constructor.parameterTypes.map { type ->
      parts.firstOrNull(type::isInstance) ?: mockkClass(type.kotlin, relaxed = true)
    }
    return (constructor.newInstance(*arguments.toTypedArray()) as SchoolSyncCoordinator)
      .also { it.attachSession(store.readCurrentSession()) }
  }

  private fun waitingNotice() = CommunicationEntity(
    id = "c1", studentId = "student-1", schoolYearId = year.id, pubId = "77", evtCode = "CF", title = "Gita", contentPreview = "",
    sender = "Scuola", date = "2026-11-17", read = false, attachments = "[]", category = null, needsAck = true, needsReply = true,
    needsJoin = true, needsFile = true, actions = "[]", noticeboardAttachments = "[]",
    capabilityState = """{"status":"AVAILABLE","label":"Dettaglio"}""",
  )

  private companion object {
    const val JustifyUrl = "https://web.spaggiari.eu/assenze/giustifica?id=a1"

    /** Come li hanno scritti la 7.17.1, la 8.0.0 e la 8.0.1: non si cambiano insieme al codice. */
    const val QueuedWorker = "dev.antigravity.classevivaexpressive.core.data.sync.SchoolSyncWorker"
    const val QueuedFailures = "consecutive_failures"
  }
}
