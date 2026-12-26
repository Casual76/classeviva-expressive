package dev.antigravity.classevivaexpressive.core.data.sync

import android.util.Log
import dev.antigravity.classevivaexpressive.core.data.repository.AgendaSection
import dev.antigravity.classevivaexpressive.core.data.repository.GradesSection
import dev.antigravity.classevivaexpressive.core.data.repository.HomeworkSection
import dev.antigravity.classevivaexpressive.core.data.repository.LessonsSection
import dev.antigravity.classevivaexpressive.core.data.repository.NotesSection
import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.database.database.AbsenceDao
import dev.antigravity.classevivaexpressive.core.database.database.AbsenceEntity
import dev.antigravity.classevivaexpressive.core.database.database.BackupTransactionRunner
import dev.antigravity.classevivaexpressive.core.database.database.AgendaDao
import dev.antigravity.classevivaexpressive.core.database.database.CommunicationDao
import dev.antigravity.classevivaexpressive.core.database.database.CommunicationEntity
import dev.antigravity.classevivaexpressive.core.database.database.GradeDao
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheDao
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheEntity
import dev.antigravity.classevivaexpressive.core.database.database.SyncMetadataDao
import dev.antigravity.classevivaexpressive.core.database.database.SyncMetadataEntity
import dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore
import dev.antigravity.classevivaexpressive.core.datastore.TimetableTemplateStore
import dev.antigravity.classevivaexpressive.core.domain.model.SubmissionUncertain
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.usecase.PredictiveTimetableUseCase
import dev.antigravity.classevivaexpressive.core.network.client.ApiSessionManager
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaApiService
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaAuthService
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaRateLimitedException
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaRestClient
import dev.antigravity.classevivaexpressive.core.network.client.PortalClient
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkClass
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** Un 429 vero, da un server vero, fino alla pausa del sottofondo. */
class RequestPauseTest {
  private val server = MockWebServer()
  private val year = SchoolYearRef(2026, 2027)
  private val store = testSessionStore()
  private val cache = ConcurrentHashMap<String, SnapshotCacheEntity>()
  private val metadata = ConcurrentHashMap<String, SyncMetadataEntity>()
  private val gradeDao = mockk<GradeDao>(relaxed = true)
  private val agendaDao = mockk<AgendaDao>(relaxed = true)
  private val communicationDao = mockk<CommunicationDao>(relaxed = true)
  private val portal = mockk<PortalClient>(relaxed = true)
  private val sections = setOf(GradesSection, LessonsSection, HomeworkSection, AgendaSection, NotesSection)
  private var limited: MockResponse? = null
  private var offline = false
  private var now = 1_800_000_000_000L

  @Before fun start() {
    mockkStatic(Log::class)
    every { Log.i(any(), any()) } returns 0
    every { Log.w(any(), any<String>()) } returns 0
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse =
        if (offline) MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START)
        else limited?.takeIf { request.path.orEmpty().let { "/lessons/" in it || "/noticeboard/read/" in it } } ?: MockResponse().setBody(
          """{"grades":[],"lessons":[],"agenda":[],"items":[],"NTTE":[],"NTCL":[],"NTWN":[],"NTST":[]}""",
        )
    }
    server.start()
  }

  @After fun stop() {
    unmockkStatic(Log::class)
    server.shutdown()
  }

  @Test fun theFirstProfile429KeepsLoginAndSkipsTheAutomaticRound() = runBlocking {
    val session = checkNotNull(store.session.value)
    store.writeSession(session.copy(studentId = "123", profile = session.profile.copy(id = "123")))
    val started = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse {
        if (request.path == "/rest/v1/auth/login") return MockResponse().setBody("""{"token":"fresh","ident":"S123X"}""")
        if (started.complete(Unit)) runBlocking { release.await() }
        return tooMany("600")
      }
    }

    val sync = coordinator()
    val login = async { sync.login("student", "demo") }
    started.await()
    try {
      sync.refreshSections(force = false, sections = sections, refreshProfile = true)
      assertEquals(2, server.requestCount)
    } finally {
      release.complete(Unit)
    }
    val result = login.await()
    assertTrue(sync.syncStatus.value.message.orEmpty().contains("non sono ancora arrivati"))
    assertEquals(SyncState.ERROR, sync.syncStatus.value.state)
    assertTrue(sync.syncStatus.value.tooManyRequests)
    assertNull(sync.syncStatus.value.lastSuccessfulSyncEpochMillis)
    val reopened = coordinator()
    reopened.refreshSections(force = false, sections = sections)
    assertEquals(SyncState.ERROR, reopened.syncStatus.value.state)
    assertTrue(reopened.syncStatus.value.tooManyRequests)
    assertEquals("fresh", result.token)
    assertEquals(result, store.readCurrentSession())
    assertEquals(RestAuthenticationState.READY, store.authenticationState.value.rest)
    assertEquals(2, server.requestCount)
    assertEquals("POST", server.takeRequest().method)
    assertEquals("/rest/v1/students/123/card", server.takeRequest().path)
    assertTrue(metadata.isEmpty())
    assertTrue(cache.values.any { it.payload == (now + 600_000L).toString() })
    now += 599_000L
    assertTrue(background(coordinator()).tooManyRequests)
    assertEquals(2, server.requestCount)
  }

  @Test fun theRoundEndsAtTheFirst429AndWhatWasNotAskedIsNotCalledUpdated() = runBlocking {
    limited = tooMany("1800")
    val status = background(coordinator())

    // Voti e il 429 delle lezioni: compiti (con tre strade), agenda e note non partono nemmeno.
    assertEquals(2, server.requestCount)
    coVerify(exactly = 0) { agendaDao.replaceByYear(any(), any(), any()) }
    assertTrue(status.tooManyRequests)
    assertEquals(sections - GradesSection, status.failedSections.toSet())
    assertNotNull(metadata.getValue(GradesSection).lastSuccessAtEpochMillis)
    for (section in sections - GradesSection) {
      assertNull(section, metadata.getValue(section).lastSuccessAtEpochMillis)
      assertNotNull(section, metadata.getValue(section).lastError)
    }
  }

  @Test fun aFailedResultWriteCannotLoseThePause() = runBlocking {
    limited = tooMany("600")
    val sync = coordinator(failResults = true)
    runCatching { background(sync) }
    assertEquals(2, server.requestCount)
    assertTrue(cache.values.any { it.payload == (now + 600_000L).toString() })
    limited = null
    assertTrue(background(coordinator()).tooManyRequests)
    assertEquals(2, server.requestCount)
  }

  @Test fun theBackgroundWaitsAsLongAsAskedEvenAfterARestart() = runBlocking {
    limited = tooMany("1800")
    background(coordinator())
    limited = null
    val sent = server.requestCount

    now += TimeUnit.MINUTES.toMillis(29)
    assertTrue(background(coordinator()).tooManyRequests)
    coordinator().refreshSections(force = false, sections = sections)
    assertTrue(coordinator().refreshCurrentSchoolYearMaintenance(force = true).tooManyRequests)
    assertEquals(sent, server.requestCount)

    now += TimeUnit.MINUTES.toMillis(2)
    assertEquals(SyncState.IDLE, background(coordinator()).state)
    assertTrue(server.requestCount > sent)
  }

  @Test fun refreshByHandStillGoesAndSaysWhyItFailed() = runBlocking {
    limited = tooMany("600")
    background(coordinator())
    val sent = server.requestCount
    val coordinator = coordinator()

    coordinator.refreshSections(force = true, sections = sections)
    assertTrue(server.requestCount > sent)
    assertTrue(
      coordinator.syncStatus.value.message.orEmpty(),
      coordinator.syncStatus.value.message.orEmpty().startsWith("ClasseViva riceve troppe richieste, riprova tra 10 minuti: "),
    )

    // Se a mano va, il registro ha smesso di frenare: riparte anche il sottofondo.
    limited = null
    coordinator.refreshSections(force = true, sections = sections)
    assertFalse(background(coordinator).tooManyRequests)
  }

  @Test fun successfulManualRefreshDoesNotEndTheWaitForSchoolPosts() = runBlocking {
    val a = AbsenceRecord("a", "2026-11-17", AbsenceType.ABSENCE, justified = false, canJustify = true, source = "student-1" to year.id)
    coEvery { portal.justifyAbsence(any(), any(), any(), any(), any()) } throws ClassevivaRateLimitedException(600_000L)
    coordinator().justifyAbsence(a)
    coordinator().refreshSections(force = true, sections = setOf(GradesSection))
    now += 599_000L
    coordinator().justifyAbsence(a)
    coVerify(exactly = 1) { portal.justifyAbsence(any(), any(), any(), any(), any()) }
    now += 2_000L
    coordinator().justifyAbsence(a)
    coVerify(exactly = 2) { portal.justifyAbsence(any(), any(), any(), any(), any()) }
  }

  @Test fun unknownFirstAnswerDoesNotLiftThePauseOrStampSuccess() = runBlocking {
    limited = tooMany("1800")
    val runner = coordinator()
    runner.refreshSections(force = true, sections = setOf(LessonsSection))
    limited = MockResponse().setBody("{}")
    val status = runner.refreshSections(force = true, sections = setOf(LessonsSection))
    assertNull(status.lastSuccessfulSyncEpochMillis)
    assertNull(metadata.getValue(LessonsSection).lastSuccessAtEpochMillis)
    assertTrue(background(coordinator()).tooManyRequests)
    assertEquals(2, server.requestCount)
  }

  /** Un tentativo a mano senza rete non dice che il registro ha smesso di frenare. */
  @Test fun refreshByHandWithoutNetworkDoesNotEndTheWait() = runBlocking {
    limited = tooMany("1800")
    background(coordinator())
    limited = null
    offline = true
    coordinator().refreshSections(force = true, sections = sections)
    offline = false

    assertTrue(background(coordinator()).tooManyRequests)
  }

  /** Il registro frena anche mentre si segnano lette le circolari: fra due minuti il sottofondo non deve ripartire. */
  @Test fun tooManyRequestsWhileMarkingNoticesReadAlsoStopTheBackground() = runBlocking {
    coEvery { communicationDao.getUnread(any(), any()) } returns listOf(notice())
    limited = tooMany("1800")
    assertTrue(coordinator().markAllCommunicationsReadRemotely().isFailure)
    assertEquals(1, server.requestCount)
    limited = null

    now += TimeUnit.MINUTES.toMillis(29)
    assertTrue(background(coordinator()).tooManyRequests)
    assertEquals(1, server.requestCount)
    now += TimeUnit.MINUTES.toMillis(2)
    assertFalse(background(coordinator()).tooManyRequests)
  }

  @Test fun withoutAReadableWaitItIsAQuarterOfAnHourAndNeverMoreThanSixHours() = runBlocking {
    limited = tooMany(null)
    background(coordinator())
    limited = null
    now += TimeUnit.MINUTES.toMillis(14)
    assertTrue(background(coordinator()).tooManyRequests)
    now += TimeUnit.MINUTES.toMillis(2)
    assertFalse(background(coordinator()).tooManyRequests)

    limited = tooMany("864000")
    background(coordinator())
    limited = null
    now += TimeUnit.MINUTES.toMillis(359)
    assertTrue(background(coordinator()).tooManyRequests)
    now += TimeUnit.MINUTES.toMillis(2)
    assertFalse(background(coordinator()).tooManyRequests)
  }

  @Test fun justificationWaitSurvivesReopeningAndDoesNotCountAsSent() = runBlocking {
    val a = AbsenceRecord("a", "2026-11-17", AbsenceType.ABSENCE, justified = false, canJustify = true, source = "student-1" to year.id)
    coEvery { portal.justifyAbsence(any(), any(), any(), any(), any()) } throws ClassevivaRateLimitedException(600_000L)
    assertTrue(coordinator().justifyAbsence(a, "Visita").isFailure)
    now += 599_000L
    assertTrue(coordinator().justifyAbsence(a.copy(id = "b"), "Visita").isFailure)
    assertTrue(cache.values.any { it.payload == (now + 1_000L).toString() })
    coVerify(exactly = 1) { portal.justifyAbsence(any(), any(), any(), any(), any()) }
    assertTrue(background(coordinator()).tooManyRequests)
    assertEquals(0, server.requestCount)
    assertFalse(cache.values.any { "Visita" in it.payload })
    now += 2_000L
    assertTrue(coordinator().justifyAbsence(a, "Visita").isFailure)
    coVerify(exactly = 2) { portal.justifyAbsence(any(), any(), any(), any(), any()) }
  }

  @Test fun a429WhileCheckingAnAcceptedFormPausesWithoutSavingTheReason() = runBlocking {
    val a = AbsenceRecord("a", "2026-11-17", AbsenceType.ABSENCE, justified = false, canJustify = true, source = "student-1" to year.id)
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse = tooMany("600")
    }
    val failure = coordinator().justifyAbsence(a, "Visita").exceptionOrNull()
    assertTrue(failure is SubmissionUncertain)
    assertFalse(cache.values.any { "Visita" in it.payload })
    assertTrue(coordinator().justifyAbsence(a.copy(id = "b"), "Visita").isFailure)
    assertTrue(background(coordinator()).tooManyRequests)
    coVerify(exactly = 1) { portal.justifyAbsence(any(), any(), any(), any(), any()) }
    assertEquals(1, server.requestCount)
  }

  @Test fun two404sCannotClearAnUncertainSubmission() = runBlocking {
    val sync = coordinator()
    val a = AbsenceRecord("a", "2026-11-17", AbsenceType.ABSENCE, justified = false, canJustify = true, source = "student-1" to year.id)
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest) = MockResponse().setResponseCode(404)
    }
    assertTrue(sync.justifyAbsence(a, "Visita").exceptionOrNull() is SubmissionUncertain)
    sync.refreshAbsences(force = true)
    assertTrue(sync.justifyAbsence(a, "Visita").exceptionOrNull() is SubmissionUncertain)
    coVerify(exactly = 1) { portal.justifyAbsence(any(), any(), any(), any(), any()) }
  }

  @Test fun aTyped422DoesNotStartANewRoundAfter429() = runBlocking {
    val years = mockk<SchoolYearStore>(relaxed = true) {
      every { observeSelectedSchoolYear() } returns flowOf(year)
      every { currentSchoolYearRef() } returns year
      coEvery { selectAutomaticFallback(any()) } returns null
    }
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse =
        if ("/lessons/" in request.path.orEmpty()) tooMany("60")
        else MockResponse().setResponseCode(422).setBody("school year not started")
    }
    val result = coordinator(years).refreshSections(force = true, sections = setOf(GradesSection, LessonsSection))
    assertTrue(result.schoolYearNotStarted && result.tooManyRequests)
    coVerify(exactly = 0) { years.selectAutomaticFallback(any()) }
  }

  @Test fun aShorterNoticeboardPauseCannotCancelTheLongerOne() = runBlocking {
    limited = tooMany("1800")
    background(coordinator())
    coEvery { communicationDao.getUnread(any(), any()) } returns listOf(notice())
    limited = tooMany("60")
    assertTrue(coordinator().markAllCommunicationsReadRemotely().isFailure)
    limited = null
    now += TimeUnit.MINUTES.toMillis(5)
    assertTrue(background(coordinator()).tooManyRequests)
  }

  @Test fun movingTheClockBackCannotReactivateAnExpiredPause() = runBlocking {
    limited = tooMany("600")
    background(coordinator())
    limited = null
    now += TimeUnit.MINUTES.toMillis(12)
    assertFalse(background(coordinator()).tooManyRequests)
    now -= TimeUnit.MINUTES.toMillis(10)
    assertFalse(background(coordinator()).tooManyRequests)
  }

  private fun notice() = CommunicationEntity(
    id = "c1", studentId = checkNotNull(store.session.value).studentId, schoolYearId = year.id, pubId = "1", evtCode = "CF",
    title = "Circolare", contentPreview = "", sender = "Scuola", date = "2026-10-20", read = false, attachments = "[]",
    category = null, needsAck = false, needsReply = false, needsJoin = false, needsFile = false, actions = "[]",
    noticeboardAttachments = "[]", capabilityState = """{"status":"AVAILABLE","label":"Dettaglio"}""",
  )

  private fun tooMany(retryAfter: String?) = MockResponse().setResponseCode(429).apply {
    retryAfter?.let { addHeader("Retry-After", it) }
  }

  private suspend fun background(coordinator: SchoolSyncCoordinator) =
    coordinator.refreshCurrentSchoolYearForNotifications(force = true, sections = sections, mode = BackgroundSyncMode.FAST)

  private fun coordinator(years: SchoolYearStore? = null, failResults: Boolean = false): SchoolSyncCoordinator {
    val retrofit = Retrofit.Builder().baseUrl(server.url("/rest/")).client(OkHttpClient())
      .addConverterFactory(GsonConverterFactory.create()).build()
    val auth = retrofit.create(ClassevivaAuthService::class.java)
    val json = Json { ignoreUnknownKeys = true }
    val snapshotCacheDao = mockk<SnapshotCacheDao>(relaxed = true) {
      coEvery { getByKey(any()) } answers { cache[firstArg()] }
      coEvery { upsert(any()) } answers { firstArg<SnapshotCacheEntity>().let { cache[it.cacheKey] = it } }
    }
    val syncMetadataDao = mockk<SyncMetadataDao>(relaxed = true) {
      coEvery { get(any(), any(), any()) } answers { metadata[thirdArg()] }
      coEvery { upsert(any()) } answers {
        val row = firstArg<SyncMetadataEntity>()
        if (failResults && row.lastSuccessAtEpochMillis != null) error("Disco pieno")
        metadata[row.section] = row
      }
    }
    coEvery { gradeDao.getByYearOnce(any(), any()) } returns emptyList()
    coEvery { agendaDao.getByYearOnce(any(), any()) } returns emptyList()
    val schoolYearStore = years ?: mockk<SchoolYearStore>(relaxed = true) {
      every { observeSelectedSchoolYear() } returns flowOf(year)
      every { currentSchoolYearRef() } returns year
    }
    val timetables = mockk<TimetableTemplateStore>(relaxed = true) {
      every { observeTemplate(any()) } returns flowOf(TimetableTemplate())
    }
    val absences = mockk<AbsenceDao>(relaxed = true) {
      every { observeByYear(any(), any()) } returns flowOf(listOf("a", "b").map {
        AbsenceEntity(it, "student-1", year.id, "2026-11-17", "ABSENCE", null, false, true, null, null, null, null)
      })
    }
    val parts = listOf(
      json, absences, portal, store, schoolYearStore, snapshotCacheDao, syncMetadataDao, gradeDao, agendaDao, communicationDao,
      timetables,
      PredictiveTimetableUseCase(),
      ClassevivaRestClient(json, retrofit.create(ClassevivaApiService::class.java), auth, ApiSessionManager(store, auth)),
    )
    // Quello che qui non conta e' finto, qualunque cosa sia: la prova non dipende dall'elenco delle dipendenze.
    val constructor = SchoolSyncCoordinator::class.java.constructors.single { !it.isSynthetic }
    val arguments = constructor.parameterTypes.map { type ->
      parts.firstOrNull(type::isInstance) ?: mockkClass(type.kotlin, relaxed = true)
    }
    return (constructor.newInstance(*arguments.toTypedArray()) as SchoolSyncCoordinator).also {
      it.snapshotTransactions = object : BackupTransactionRunner {
        override suspend fun <T> inTransaction(block: suspend () -> T): T = block()
      }
      it.attachSession(store.readCurrentSession())
      it.requestPauseClock = { now }
    }
  }
}
