package dev.antigravity.classevivaexpressive.core.data.sync

import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardActionType
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardReply
import android.util.Log
import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.data.testTimetableStore
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import dev.antigravity.classevivaexpressive.core.data.repository.AbsencesSection
import dev.antigravity.classevivaexpressive.core.data.repository.AgendaSection
import dev.antigravity.classevivaexpressive.core.data.repository.CommunicationsSection
import dev.antigravity.classevivaexpressive.core.data.repository.GradesSection
import dev.antigravity.classevivaexpressive.core.data.repository.HomeworkSection
import dev.antigravity.classevivaexpressive.core.data.repository.LessonsSection
import dev.antigravity.classevivaexpressive.core.data.repository.MaterialsSection
import dev.antigravity.classevivaexpressive.core.data.repository.DocumentsSection
import dev.antigravity.classevivaexpressive.core.data.repository.NotesSection
import dev.antigravity.classevivaexpressive.core.data.repository.PeriodsSection
import dev.antigravity.classevivaexpressive.core.data.repository.SchoolbooksSection
import dev.antigravity.classevivaexpressive.core.data.repository.SubjectsSection
import dev.antigravity.classevivaexpressive.core.data.repository.yearScopedCacheKey
import dev.antigravity.classevivaexpressive.core.data.preview.PrivateAssetStore
import dev.antigravity.classevivaexpressive.core.data.preview.CachedPrivateAsset
import dev.antigravity.classevivaexpressive.core.database.database.AbsenceDao
import dev.antigravity.classevivaexpressive.core.database.database.AbsenceEntity
import dev.antigravity.classevivaexpressive.core.database.database.AgendaDao
import dev.antigravity.classevivaexpressive.core.database.database.AgendaItemEntity
import dev.antigravity.classevivaexpressive.core.database.database.BackupTransactionRunner
import dev.antigravity.classevivaexpressive.core.database.database.ChangeHistoryDao
import dev.antigravity.classevivaexpressive.core.database.database.CommunicationDao
import dev.antigravity.classevivaexpressive.core.database.database.CommunicationEntity
import dev.antigravity.classevivaexpressive.core.database.database.DocumentDao
import dev.antigravity.classevivaexpressive.core.database.database.GradeDao
import dev.antigravity.classevivaexpressive.core.database.database.GradeEntity
import dev.antigravity.classevivaexpressive.core.database.database.MaterialDao
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheEntity
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheDao
import dev.antigravity.classevivaexpressive.core.database.database.SyncMetadataDao
import dev.antigravity.classevivaexpressive.core.database.database.SyncMetadataEntity
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceJustificationRequest
import dev.antigravity.classevivaexpressive.core.domain.model.SubmissionUncertain
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.classevivaexpressive.core.domain.model.AttachmentPayload
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItemVersion
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityState
import dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore
import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import dev.antigravity.classevivaexpressive.core.datastore.TimetableTemplateStore
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.filterGradesByPeriod
import dev.antigravity.classevivaexpressive.core.domain.model.overallGradeAverage
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentKind
import dev.antigravity.classevivaexpressive.core.domain.model.GradeVersion
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSource
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSubmission
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearFallbackEvent
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.classevivaexpressive.core.domain.usecase.PredictiveTimetableUseCase
import dev.antigravity.classevivaexpressive.core.network.client.ApiSessionManager
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaApiService
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaAuthService
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaNetworkException
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaRestClient
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaSchoolYearNotStartedException
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaUnrecognizedPayloadException
import dev.antigravity.classevivaexpressive.core.network.client.NetworkDocumentStream
import dev.antigravity.classevivaexpressive.core.network.client.PortalClient
import dev.antigravity.classevivaexpressive.core.network.client.PortalSubmissionUnconfirmedException
import java.io.ByteArrayInputStream
import java.time.LocalDate
import io.mockk.coEvery
import io.mockk.Called
import io.mockk.coVerify
import dev.antigravity.classevivaexpressive.core.network.client.NoticeboardServerReplies
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class SchoolSyncCoordinatorTest {
  @get:Rule val folder = TemporaryFolder()

  private val restClient = mockk<ClassevivaRestClient>(relaxed = true).also { client ->
    // Without this a relaxed mock answers the token route with an empty section.
    coEvery { client.getHomeworksSection() } throws ClassevivaNetworkException("v1 non disponibile")
  }
  private val portalClient = mockk<PortalClient>(relaxed = true)
  private val sessionStore = testSessionStore(null)
  private val schoolYearStore = mockk<SchoolYearStore>(relaxed = true)
  private val timetableTemplateStore = mockk<TimetableTemplateStore>(relaxed = true)
  private val snapshotCacheDao = mockk<SnapshotCacheDao>(relaxed = true)
  private val syncMetadataDao = mockk<SyncMetadataDao>(relaxed = true)
  private val metadataRows = mutableMapOf<Triple<String, String, String>, SyncMetadataEntity>()
  private val gradeDao = mockk<GradeDao>(relaxed = true)
  private val agendaDao = mockk<AgendaDao>(relaxed = true)
  private val changeHistoryDao = mockk<ChangeHistoryDao>(relaxed = true)
  private val absenceDao = mockk<AbsenceDao>(relaxed = true)
  private val communicationDao = mockk<CommunicationDao>(relaxed = true)
  private val materialDao = mockk<MaterialDao>(relaxed = true)
  private val documentDao = mockk<DocumentDao>(relaxed = true)
  private val privateAssetStore = mockk<PrivateAssetStore>(relaxed = true)
  private val predictiveTimetableUseCase = mockk<PredictiveTimetableUseCase>(relaxed = true)

  init {
    coEvery { communicationDao.saveRead(any(), any(), any()) } answers { firstArg<CommunicationEntity>().copy(read = true) }
    coEvery { communicationDao.replaceByYearKeepingReplies(any(), any(), any()) } answers { thirdArg() }
    // An absent Room row is null, not MockK's relaxed entity with a synthetic success time of 0.
    coEvery { syncMetadataDao.get(any(), any(), any()) } answers {
      metadataRows[Triple(firstArg<String>(), secondArg<String>(), thirdArg<String>())]
    }
    coEvery { syncMetadataDao.upsert(any()) } answers {
      firstArg<SyncMetadataEntity>().let { metadataRows[Triple(it.studentId, it.schoolYearId, it.section)] = it }
    }
  }

  private val currentYear = SchoolYearRef(startYear = 2025, endYear = 2026)
  private val session = UserSession(
    token = "token",
    studentId = "55",
    username = "student",
    profile = StudentProfile(id = "55", name = "Nome", surname = "Cognome"),
  )

  private fun buildCoordinator(
    selectedYears: Flow<SchoolYearRef> = flowOf(currentYear),
    calendarCurrentYear: SchoolYearRef = currentYear,
    restClient: ClassevivaRestClient = this.restClient,
    templates: TimetableTemplateStore = timetableTemplateStore,
  ): SchoolSyncCoordinator {
    sessionStore.writeSession(session)
    every { schoolYearStore.observeSelectedSchoolYear() } returns selectedYears
    every { schoolYearStore.currentSchoolYearRef() } returns calendarCurrentYear
    every { timetableTemplateStore.observeTemplate(any()) } returns flowOf(TimetableTemplate())
    every { predictiveTimetableUseCase.generateTimetableTemplate(any()) } returns TimetableTemplate()

    return SchoolSyncCoordinator(
      json = Json,
      restClient = restClient,
      portalClient = portalClient,
      sessionStore = sessionStore,
      schoolYearStore = schoolYearStore,
      timetableTemplateStore = templates,
      snapshotCacheDao = snapshotCacheDao,
      syncMetadataDao = syncMetadataDao,
      gradeDao = gradeDao,
      agendaDao = agendaDao,
      changeHistoryDao = changeHistoryDao,
      absenceDao = absenceDao,
      communicationDao = communicationDao,
      materialDao = materialDao,
      documentDao = documentDao,
      privateAssetStore = privateAssetStore,
      predictiveTimetableUseCase = predictiveTimetableUseCase,
      customEventDao = mockk(relaxed = true),
      studentScoreDao = mockk(relaxed = true),
      settingsStore = mockk(relaxed = true),
    ).also {
      it.snapshotTransactions = object : BackupTransactionRunner {
        override suspend fun <T> inTransaction(block: suspend () -> T): T = block()
      }
      it.attachSession(session)
    }
  }

  @Test
  fun logoutDuringSelectedYearReadCannotStartRefreshForTheReplacementAccount() = runTest {
    stubLog()
    val entered = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val coordinator = buildCoordinator(selectedYears = flow {
      entered.complete(Unit)
      release.await()
      emit(currentYear)
    })
    val request = async { runCatching { coordinator.refreshSections(force = true, sections = setOf(MaterialsSection)) } }
    entered.await()
    sessionStore.clear()
    sessionStore.writeSession(session.copy(studentId = "99", token = "replacement"))
    release.complete(Unit)

    assertTrue(request.await().isFailure)
    coVerify(exactly = 0) { restClient.getMaterials() }
    coVerify(exactly = 0) { materialDao.replaceByYear(any(), any(), any()) }
  }

  @Test
  fun refreshMaterials_preservesInFlightSnapshotAcrossTransparentTokenRotation() = runTest {
    stubLog()
    val coordinator = buildCoordinator()
    val initialLease = sessionStore.accountGuard.capture()
    coEvery { restClient.getMaterials() } coAnswers {
      sessionStore.writeSession(session.copy(token = "rotated-token"))
      emptyList()
    }

    val status = coordinator.refreshSections(force = true, sections = setOf(MaterialsSection))

    assertEquals(initialLease, sessionStore.accountGuard.capture())
    assertEquals(SyncState.IDLE, status.state)
    coVerify(exactly = 1) { materialDao.replaceByYear(session.studentId, currentYear.id, emptyList()) }
  }

  @Test
  fun refreshAll_noLongerAsksThePortalForMeetings() = runTest {
    // I colloqui sono stati tolti (14/12): la prima sincronizzazione finiva sempre con un errore
    // «colloqui» perche' la pagina del portale non rispondeva. Ora il giro completo non la chiede.
    stubLog()
    stubFullRefresh()
    val coordinator = buildCoordinator()

    val status = coordinator.refreshAll(force = true)

    assertTrue(status.failedSections.none { it.startsWith("meeting") })
    assertFalse(status.message.orEmpty().contains("colloqui", ignoreCase = true))
  }

  @Test
  fun interruptedRefreshKeepsTheLastFailureForANewPage() = runTest {
    stubLog()
    val coordinator = buildCoordinator()
    val key = Triple(session.studentId, currentYear.id, GradesSection)
    metadataRows[key] = SyncMetadataEntity(session.studentId, currentYear.id, GradesSection, 2L, 1L, "Errore")
    coEvery { restClient.getGrades() } throws CancellationException("stop")
    val result = runCatching { coordinator.refreshSections(force = true, sections = setOf(GradesSection)) }
    assertTrue(result.exceptionOrNull() is CancellationException)
    assertEquals("Errore", metadataRows.getValue(key).lastError)
  }

  @Test
  fun refreshSections_cancellationStopsBeforeTheNextEndpointAndRestoresVisibleStatus() = runTest {
    stubLog()
    val coordinator = buildCoordinator()
    val previous = dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus(lastSuccessfulSyncEpochMillis = 123L)
    coordinator.syncStatus.value = previous
    coEvery { restClient.getNotes() } throws CancellationException("refresh cancelled")

    val outcome = runCatching {
      coordinator.refreshSections(force = true, sections = setOf(NotesSection, MaterialsSection))
    }

    assertTrue(outcome.exceptionOrNull() is CancellationException)
    assertEquals(previous, coordinator.syncStatus.value)
    coVerify(exactly = 0) { restClient.getMaterials() }
    coVerify(exactly = 0) { syncMetadataDao.upsert(match { it.lastSuccessAtEpochMillis != null }) }
  }

  /** App riaperta senza rete: il coordinatore non ricorda nessun aggiornamento riuscito, e «adesso» non lo e'. */
  @Test
  fun refreshSections_whenEverythingFailsNeverCallsItAnUpdate() = runTest {
    stubLog()
    coEvery { restClient.getNotes() } throws java.io.IOException("Nessuna connessione a Internet.")
    coEvery { restClient.getMaterials() } throws java.io.IOException("Nessuna connessione a Internet.")
    val coordinator = buildCoordinator()

    // Due volte: la prima volta l'ora sbagliata faceva sembrare a posto anche la seconda.
    repeat(2) {
      coordinator.refreshSections(force = it == 1, sections = setOf(NotesSection, MaterialsSection))

      assertEquals(null, coordinator.syncStatus.value.lastSuccessfulSyncEpochMillis)
      assertEquals(SyncState.PARTIAL, coordinator.syncStatus.value.state)
    }

    coEvery { restClient.getNotes() } returns emptyList()
    coordinator.refreshSections(force = true, sections = setOf(NotesSection, MaterialsSection))
    assertTrue("una sezione arrivata e' un aggiornamento", coordinator.syncStatus.value.lastSuccessfulSyncEpochMillis != null)
  }

  @Test
  fun refreshSections_aFailureAlreadyToldKeepsItsWords() = runTest {
    stubLog()
    coEvery { restClient.getNotes() } throws java.io.IOException("Nessuna connessione a Internet.")
    coEvery { restClient.getMaterials() } throws java.io.IOException("Nessuna connessione a Internet.")
    val coordinator = buildCoordinator()

    coordinator.refreshSections(force = true, sections = setOf(NotesSection))
    val told = coordinator.syncStatus.value.message
    coordinator.refreshSections(force = false, sections = setOf(MaterialsSection))

    assertTrue("$told", told!!.contains("note"))
    assertEquals(told, coordinator.syncStatus.value.message)
    assertEquals(SyncState.PARTIAL, coordinator.syncStatus.value.state)
  }

  private val absence = AbsenceRecord("a", "2025-11-17", AbsenceType.ABSENCE, justified = false, canJustify = true, source = session.studentId to currentYear.id)

  private fun keepSnapshots(): Map<String, SnapshotCacheEntity> {
    val cache = mutableMapOf<String, SnapshotCacheEntity>()
    val local = MutableStateFlow(listOf("a", "b", "c", "ok").map {
      AbsenceEntity(it, session.studentId, currentYear.id, absence.date, "ABSENCE", null, false, true, null, null, null, null)
    })
    every { absenceDao.observeByYear(any(), any()) } returns local
    coEvery { absenceDao.replaceByYear(any(), any(), any()) } answers { local.value = thirdArg() }
    coEvery { snapshotCacheDao.getByKey(any()) } answers { cache[firstArg()] }
    coEvery { snapshotCacheDao.upsert(any()) } answers {
      firstArg<SnapshotCacheEntity>().let { cache[it.cacheKey] = it }
    }
    return cache
  }

  @Test
  fun acceptedJustificationWithFailedReadCannotBePostedAgainBeforeRefresh() = runTest {
    stubLog()
    val cache = keepSnapshots()
    val coordinator = buildCoordinator()
    coEvery { restClient.getAbsences(any(), any(), any()) } throws ClassevivaNetworkException("500")
    val request = AbsenceJustificationRequest(
      absence.id, "Visita di controllo", AttachmentPayload("cert.pdf", "application/pdf", "Y2VydA=="),
    )
    val first = coordinator.justifyAbsence(absence, request = request)
    assertTrue(first.exceptionOrNull() is SubmissionUncertain)
    assertFalse(cache.values.any { "Visita di controllo" in it.payload })
    assertFalse(cache.values.any { "Y2VydA==" in it.payload || "cert.pdf" in it.payload })
    assertTrue(coordinator.justifyAbsence(absence, request = request).isFailure)
    coVerify(exactly = 1) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
    coVerify(exactly = 1) { restClient.getAbsences(any(), any(), any()) }

    coEvery { restClient.getAbsences(any(), any(), any()) } returns listOf(absence.copy(justified = true))
    assertTrue(coordinator.refreshAbsences(force = true).getOrThrow().single().justified)
    assertFalse(cache.values.any { "Visita di controllo" in it.payload })
    coVerify(exactly = 1) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
    coVerify(exactly = 2) { restClient.getAbsences(any(), any(), any()) }
  }

  @Test
  fun retryAfterFailedReadDoesNotRepeatThePost() = runTest {
    stubLog()
    keepSnapshots()
    val coordinator = buildCoordinator()
    coEvery { restClient.getAbsences(any(), any(), any()) } throws ClassevivaNetworkException("500")
    repeat(2) { assertTrue(coordinator.justifyAbsence(absence, "Visita").isFailure) }
    coVerify(exactly = 1) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
    coVerify(exactly = 1) { restClient.getAbsences(any(), any(), any()) }
  }

  @Test
  fun a429StillStopsTheGroupWithFullStorage() = runTest {
    val coordinator = buildCoordinator()
    keepSnapshots()
    coEvery { portalClient.justifyAbsence(any(), any(), any(), any(), any()) } coAnswers {
      coEvery { snapshotCacheDao.upsert(any()) } throws IllegalStateException("disco pieno")
      throw dev.antigravity.classevivaexpressive.core.network.client.ClassevivaRateLimitedException(600_000L)
    }
    assertTrue(coordinator.justifyAbsence(absence, "Visita").exceptionOrNull() is JustificationPausedException)
    coVerify(exactly = 0) { restClient.getAbsences(any(), any(), any()) }
  }

  @Test
  fun aFreshNegativeReadingReleasesOnlyTheMatchingAttempt() = runTest {
    stubLog()
    val coordinator = buildCoordinator()
    keepSnapshots()
    coEvery { restClient.getAbsences(any(), any(), any()) } throws ClassevivaNetworkException("500")
    coordinator.justifyAbsence(absence, "Visita")
    for (other in listOf(absence.copy(explicit = false), absence.copy(type = AbsenceType.EXIT), absence.copy(date = "2025-11-18"))) {
      coEvery { restClient.getAbsences(any(), any(), any()) } returns listOf(other)
      coordinator.refreshAbsences(force = true)
      assertTrue(coordinator.attempts.value.keys.any { it.third == absence.id })
      assertTrue(coordinator.justifyAbsence(absence, "Visita").isFailure)
    }
    coVerify(exactly = 1) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
    coEvery { restClient.getAbsences(any(), any(), any()) } returns listOf(absence)
    coordinator.refreshAbsences(force = true)
    coEvery { restClient.getAbsences(any(), any(), any()) } returns listOf(absence.copy(justified = true))
    assertTrue(coordinator.justifyAbsence(absence, "Visita").isSuccess)
    coVerify(exactly = 2) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
  }

  @Test
  fun aVerifiedEmptyYearRemovesTheMissingRowAndItsBlock() = runTest {
    stubLog()
    keepSnapshots()
    val sync = buildCoordinator()
    coEvery { restClient.getAbsences(any(), any(), any()) } returns emptyList()
    assertTrue(sync.justifyAbsence(absence).exceptionOrNull() is SubmissionUncertain)
    assertTrue(sync.refreshAbsences(force = true).getOrThrow().isEmpty())
    assertTrue(sync.attempts.value.isEmpty())
    assertTrue(sync.justifyAbsence(absence).isFailure)
    coVerify(exactly = 1) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
  }

  @Test
  fun anotherReceiptCanResolveAnEarlierUncertainSubmission() = runTest {
    keepSnapshots()
    val sync = buildCoordinator()
    coEvery { restClient.getAbsences(any(), any(), any()) } throws ClassevivaNetworkException("500")
    assertTrue(sync.justifyAbsence(absence).isFailure)
    val b = absence.copy(id = "b")
    coEvery { restClient.getAbsences(any(), any(), any()) } returns listOf(absence.copy(justified = true), b.copy(justified = true))
    assertTrue(sync.justifyAbsence(b).isSuccess)
    assertTrue(sync.attempts.value.keys.none { it.third in listOf("a", "b") })
    assertTrue(sync.justifyAbsence(absence).getOrThrow().single { it.id == "a" }.justified)
    coVerify(exactly = 2) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
  }

  @Test
  fun noPostForAnAbsenceNowMissingOrAlreadyJustified() = runTest {
    val coordinator = buildCoordinator()
    keepSnapshots()
    every { absenceDao.observeByYear(any(), any()) } returns flowOf(emptyList())
    assertTrue(coordinator.justifyAbsence(absence).isFailure)
    val row = AbsenceEntity(
      "a", session.studentId, currentYear.id, absence.date, "ABSENCE", null, true, true, null, null, null, null,
    )
    every { absenceDao.observeByYear(any(), any()) } returns flowOf(listOf(row))
    assertTrue(coordinator.justifyAbsence(absence).getOrThrow().single().justified)
    coVerify(exactly = 0) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
  }

  @Test
  fun onlyTheSameJustifiedAbsenceIsAReceipt() = runTest {
    val coordinator = buildCoordinator()
    keepSnapshots()
    val another = absence.copy(id = "altra", justified = true)
    val ok = absence.copy(id = "ok")
    val c = absence.copy(id = "c")
    val replies = listOf(listOf(absence, another, absence.copy(id = "b"), c, ok), listOf(another, c, ok), listOf(ok), listOf(ok.copy(justified = true)))
    coEvery { restClient.getAbsences(any(), any(), any()) } returnsMany replies
    for (id in listOf("a", "b", "c")) {
      val result = coordinator.justifyAbsence(absence.copy(id = id), "Visita")
      assertTrue(result.exceptionOrNull() is SubmissionUncertain)
    }
    assertTrue(coordinator.justifyAbsence(absence.copy(id = "ok"), "Visita").isSuccess)
    coVerify(exactly = 4) { restClient.getAbsences(any(), any(), any()) }
    coVerify(exactly = 4) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
  }

  @Test
  fun missingAStillProtectsAlreadyJustifiedBOnAnotherPage() = runTest {
    keepSnapshots()
    val sync = buildCoordinator()
    val b = absence.copy(id = "b")
    coEvery { restClient.getAbsences(any(), any(), any()) } returns listOf(b.copy(justified = true))
    assertTrue(sync.justifyAbsence(absence).exceptionOrNull() is SubmissionUncertain)
    assertTrue(sync.justifyAbsence(b).getOrThrow().single { it.id == "b" }.justified)
    coVerify(exactly = 1) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
  }

  @Test
  fun bCannotUseTheAddressSupersededByTheReceiptOfA() = runTest {
    keepSnapshots()
    val sync = buildCoordinator()
    val b = absence.copy(id = "b")
    coEvery { restClient.getAbsences(any(), any(), any()) } returns
      listOf(absence.copy(justified = true), b.copy(justifyUrl = "/nuova"))
    assertTrue(sync.justifyAbsence(absence).isSuccess)
    assertTrue(sync.justifyAbsence(b).isFailure)
    coVerify(exactly = 1) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
  }

  @Test
  fun aLaterContradictionBlocksTheEarlierJustificationOnEverySheet() = runTest {
    keepSnapshots()
    val sync = buildCoordinator()
    val b = absence.copy(id = "b")
    coEvery { restClient.getAbsences(any(), any(), any()) } returns
      listOf(absence.copy(justified = true), b) andThen listOf(absence, b.copy(justified = true))
    assertTrue(sync.justifyAbsence(absence).isSuccess)
    assertTrue(sync.justifyAbsence(b).isSuccess)
    assertFalse(absenceDao.observeByYear(session.studentId, currentYear.id).first().single { it.id == "a" }.justified)
    assertTrue(sync.justifyAbsence(absence).exceptionOrNull() is SubmissionUncertain)
    coVerify(exactly = 2) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
  }

  @Test
  fun immediateNegativeIsNotPermissionToRepeatThePost() = runTest {
    stubLog()
    keepSnapshots()
    val sync = buildCoordinator()
    coEvery { restClient.getAbsences(any(), any(), any()) } returns listOf(absence)
    val first = sync.justifyAbsence(absence).exceptionOrNull()
    assertTrue(first is SubmissionUncertain)
    assertEquals("Richiesta mandata, ma sul registro l'assenza non risulta ancora giustificata. Ricontrolla più tardi.", first?.message)
    assertTrue(sync.justifyAbsence(absence).isFailure)
    coVerify(exactly = 1) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
    sync.refreshAbsences(force = true)
    sync.justifyAbsence(absence)
    coVerify(exactly = 2) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
  }

  @Test
  fun anOmittedRowCannotBePostedOnSecondTapOrAnotherSheet() = runTest {
    stubLog()
    keepSnapshots()
    val sync = buildCoordinator()
    val b = absence.copy(id = "b")
    coEvery { restClient.getAbsences(any(), any(), any()) } returns listOf(absence.copy(justified = true))
    assertTrue(sync.justifyAbsence(absence).isSuccess)
    repeat(2) { assertTrue(sync.justifyAbsence(b).isFailure) }
    coVerify(exactly = 1) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
    coEvery { restClient.getAbsences(any(), any(), any()) } returns listOf(b)
    sync.refreshAbsences(force = true)
    sync.justifyAbsence(b)
    coVerify(exactly = 2) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
  }

  @Test
  fun aSchoolThatNeverWritesTheStateStillGetsEveryAbsenceOnce() = runTest {
    stubLog()
    keepSnapshots()
    val sync = buildCoordinator()
    val b = absence.copy(id = "b")
    coEvery { restClient.getAbsences(any(), any(), any()) } returns listOf(absence.copy(explicit = false), b.copy(explicit = false))
    for (row in listOf(absence, b)) assertTrue(sync.justifyAbsence(row).exceptionOrNull() is SubmissionUncertain)
    sync.refreshAbsences(force = true).getOrThrow()
    for (row in listOf(absence, b)) assertTrue(sync.justifyAbsence(row).exceptionOrNull() is SubmissionUncertain)
    coVerify(exactly = 2) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
  }

  @Test
  fun anUnverifiedChangeOfBStopsItsFirstSubmission() = runTest {
    stubLog()
    val b = absence.copy(id = "b")
    val changes = listOf(b.copy(explicit = false, detailUrl = "/altra"), b.copy(explicit = false, canJustify = false))
    for (changed in changes) {
      keepSnapshots()
      val sync = buildCoordinator()
      coEvery { restClient.getAbsences(any(), any(), any()) } returns listOf(absence.copy(justified = true), changed)
      assertTrue(sync.justifyAbsence(absence).isSuccess)
      assertTrue(sync.justifyAbsence(b).isFailure)
    }
    coVerify(exactly = 2) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
  }

  @Test
  fun anOmittedRowComesBackAfterARefreshEvenWithoutItsState() = runTest {
    stubLog()
    keepSnapshots()
    val sync = buildCoordinator()
    val b = absence.copy(id = "b")
    coEvery { restClient.getAbsences(any(), any(), any()) } returns listOf(absence.copy(justified = true))
    assertTrue(sync.justifyAbsence(absence).isSuccess)
    assertTrue(sync.justifyAbsence(b).isFailure)
    coEvery { restClient.getAbsences(any(), any(), any()) } returns listOf(absence.copy(justified = true), b.copy(explicit = false))
    sync.refreshAbsences(force = true).getOrThrow()
    sync.justifyAbsence(b)
    coVerify(exactly = 2) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
  }

  @Test
  fun aChangedUnconfirmedRowDoesNotBlockAnotherVerifiedRow() = runTest {
    stubLog()
    keepSnapshots()
    val sync = buildCoordinator()
    val b = absence.copy(id = "b")
    coEvery { restClient.getAbsences(any(), any(), any()) } throws ClassevivaNetworkException("500")
    sync.justifyAbsence(absence)
    coEvery { restClient.getAbsences(any(), any(), any()) } returns
      listOf(absence.copy(date = "2025-11-18"), b.copy(justified = true))
    sync.refreshAbsences(force = true)
    assertTrue(sync.justifyAbsence(absence).isFailure)
    assertTrue(sync.justifyAbsence(b).getOrThrow().single { it.id == "b" }.justified)
    coVerify(exactly = 1) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
  }

  @Test
  fun diskFailureWhileSavingTheCheckCannotResendB() = runTest {
    keepSnapshots()
    val sync = buildCoordinator()
    val b = absence.copy(id = "b")
    coEvery { restClient.getAbsences(any(), any(), any()) } returns listOf(b.copy(justified = true))
    coEvery { absenceDao.replaceByYear(any(), any(), any()) } throws IllegalStateException("Disco pieno")
    assertTrue(sync.justifyAbsence(absence).isFailure)
    assertTrue(sync.justifyAbsence(b).isFailure)
    coVerify(exactly = 1) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
  }

  @Test
  fun missingTargetInTheReceiptCannotClearTheSavedYear() = runTest {
    val coordinator = buildCoordinator()
    val cache = keepSnapshots()
    coEvery { restClient.getAbsences(any(), any(), any()) } returns emptyList()
    assertTrue(coordinator.justifyAbsence(absence, "Visita").exceptionOrNull() is SubmissionUncertain)
    assertFalse(cache.values.any { "Visita" in it.payload })
    coVerify(exactly = 0) { absenceDao.replaceByYear(any(), any(), any()) }
    coVerify(exactly = 1) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
    coVerify(exactly = 1) { restClient.getAbsences(any(), any(), any()) }
  }

  @Test
  fun activePostBlocksAnotherSheetEvenIfTheFirstIsCancelled() = runTest {
    keepSnapshots()
    val coordinator = buildCoordinator()
    val started = CompletableDeferred<Unit>()
    coEvery { portalClient.justifyAbsence(any(), any(), any(), any(), any()) } coAnswers {
      arg<dev.antigravity.classevivaexpressive.core.network.client.SchoolForm>(4).beforePost()
      started.complete(Unit)
      awaitCancellation()
    }
    val first = async { coordinator.justifyAbsence(absence) }
    started.await()
    assertTrue(coordinator.justifyAbsence(absence).isFailure)
    first.cancelAndJoin()
    assertTrue(coordinator.justifyAbsence(absence).exceptionOrNull() is SubmissionUncertain)
    coVerify(exactly = 1) { portalClient.justifyAbsence(any(), any(), any(), any(), any()) }
  }

  @Test
  fun aYearChangedDuringTheFormGetCannotReachThePost() = runTest {
    keepSnapshots()
    val year = MutableStateFlow(currentYear)
    val coordinator = buildCoordinator(year)
    var posts = 0
    coEvery { portalClient.justifyAbsence(any(), any(), any(), any(), any()) } coAnswers {
      year.value = SchoolYearRef(2024, 2025)
      arg<dev.antigravity.classevivaexpressive.core.network.client.SchoolForm>(4).beforePost()
      posts++
      Unit
    }
    assertTrue(coordinator.justifyAbsence(absence).isFailure)
    assertEquals(0, posts)
    coVerify(exactly = 0) { restClient.getAbsences(any(), any(), any()) }
  }

  @Test
  fun aRejectedFormLeavesTheAbsenceAvailableAndDoesNotReread() = runTest {
    val coordinator = buildCoordinator()
    val cache = keepSnapshots()
    coEvery { portalClient.justifyAbsence(any(), any(), any(), any(), any()) } throws ClassevivaNetworkException("Modulo assente")
    assertEquals("Modulo assente", coordinator.justifyAbsence(absence, "Visita").exceptionOrNull()?.message)
    assertFalse(cache.values.any { "Visita" in it.payload })
    coVerify(exactly = 0) { restClient.getAbsences(any(), any(), any()) }
  }

  /** Assenze appena aggiornate non si richiedono: quello che torna e' lo stato dell'app, che puo' parlare di altro. */
  @Test
  fun refreshAbsences_doesNotReportTheFailureOfAnotherSection() = runTest {
    stubLog()
    coEvery { restClient.getAbsences(any(), any(), any()) } returns emptyList()
    val coordinator = buildCoordinator()
    fun failed(section: String) = dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus(
      state = SyncState.PARTIAL,
      message = "Nessuna connessione a Internet: $section.",
      failedSections = listOf(section),
    )
    assertTrue(coordinator.refreshAbsences(force = true).isSuccess)

    coordinator.syncStatus.value = failed(MaterialsSection)
    assertEquals(null, coordinator.refreshAbsences(force = false).exceptionOrNull())

    coordinator.syncStatus.value = failed(AbsencesSection)
    assertTrue(coordinator.refreshAbsences(force = false).isFailure)
    coVerify(exactly = 1) { restClient.getAbsences(any(), any(), any()) }
  }

  @Test
  fun refreshHomeworks_cancelledPortalFetchDoesNotStartRestFallbackOrAgenda() = runTest {
    homeworkTestCache()
    val coordinator = buildCoordinator()
    coEvery { portalClient.getHomeworksIndex(any()) } throws CancellationException("portal cancelled")

    val outcome = runCatching { coordinator.refreshHomeworks(force = true) }

    assertTrue(outcome.exceptionOrNull() is CancellationException)
    assertEquals(SyncState.IDLE, coordinator.syncStatus.value.state)
    coVerify(exactly = 0) { restClient.getHomeworksIndex() }
    coVerify(exactly = 0) { restClient.getHomeworks() }
    coVerify(exactly = 0) { restClient.getAgenda(any(), any()) }
  }

  @Test
  fun refreshSections_cancelledJobReleasesTheRefreshGateAndAllowsAnImmediateRetry() = runTest {
    stubLog()
    val coordinator = buildCoordinator()
    val entered = CompletableDeferred<Unit>()
    coEvery { restClient.getNotes() } coAnswers {
      entered.complete(Unit)
      awaitCancellation()
    }
    val request = async { coordinator.refreshSections(force = true, sections = setOf(NotesSection, MaterialsSection)) }
    entered.await()

    request.cancelAndJoin()

    assertEquals(SyncState.IDLE, coordinator.syncStatus.value.state)
    coVerify(exactly = 0) { restClient.getMaterials() }
    coEvery { restClient.getNotes() } returns emptyList()
    coordinator.refreshSections(force = false, sections = setOf(NotesSection, MaterialsSection))
    coVerify(exactly = 2) { restClient.getNotes() }
    coVerify(exactly = 1) { restClient.getMaterials() }
  }

  @Test
  fun refreshSections_unchangedSuccessfulPayloadRemainsFreshAfterCoordinatorRecreation() = runTest {
    val cache = homeworkTestCache()
    val key = yearScopedCacheKey(session.studentId, NotesSection, currentYear)
    cache[key] = SnapshotCacheEntity(key, "[]", 1L)
    val metadata = mutableMapOf<String, SyncMetadataEntity>()
    coEvery { syncMetadataDao.get(any(), any(), any()) } answers { metadata[thirdArg<String>()] }
    coEvery { syncMetadataDao.upsert(any()) } answers {
      firstArg<SyncMetadataEntity>().also { metadata[it.section] = it }
    }
    coEvery { restClient.getNotes() } returns emptyList()

    buildCoordinator().refreshSections(force = true, sections = setOf(NotesSection))
    buildCoordinator().refreshSections(force = false, sections = setOf(NotesSection))

    coVerify(exactly = 1) { restClient.getNotes() }
    assertEquals(1L, cache.getValue(key).updatedAtEpochMillis)
    assertTrue(metadata.getValue(NotesSection).lastSuccessAtEpochMillis != null)
  }

  @Test
  fun recalculationKeepsTheCorrectionSavedWhileReadingAgenda() = runBlocking<Unit> {
    homeworkTestCache()
    val before = folder.newFolder()
    val store = testTimetableStore(before)
    val coordinator = buildCoordinator(templates = store)
    val learned = TemplateSlot(dayOfWeek = 1, time = "08:00", durationMinutes = 60, subject = "Arte")
    val edited = learned.copy(room = "A1")
    every { predictiveTimetableUseCase.generateTimetableTemplate(any()) } returns TimetableTemplate(slots = listOf(learned))
    coEvery { restClient.getLessons(any(), any()) } returns emptyList()
    coEvery { agendaDao.getByYearOnce(session.studentId, currentYear.id) } coAnswers {
      store.writeOverride(currentYear.id, "1:08:00", edited)
      emptyList()
    }

    coordinator.refreshSections(force = true, sections = setOf(LessonsSection))

    val after = folder.newFolder()
    before.copyRecursively(after)
    val saved = testTimetableStore(after).readAllTemplates().getValue(currentYear.id)
    assertEquals(listOf(learned), saved.slots)
    assertEquals(mapOf("1:08:00" to edited), saved.manualOverrides)
  }

  @Test
  fun refreshSections_fastDateWindowDoesNotSuppressFullRefreshOnTheSameCoordinator() = runTest {
    val cache = homeworkTestCache()
    val year = liveSchoolYear()
    val key = yearScopedCacheKey(session.studentId, LessonsSection, year)
    cache[key] = SnapshotCacheEntity(key, "[]", 1L)
    coEvery { restClient.getLessons(any(), any()) } returns emptyList()
    val coordinator = buildCoordinator(flowOf(year), year)

    coordinator.refreshCurrentSchoolYearForNotifications(force = true, sections = setOf(LessonsSection), mode = BackgroundSyncMode.FAST)
    coordinator.refreshSections(force = false, sections = setOf(LessonsSection))

    coVerify(exactly = 2) { restClient.getLessons(any(), any()) }
    coVerify(exactly = 1) { restClient.getLessons("${year.startYear}-09-01", "${year.endYear}-08-31") }
    assertEquals(1L, cache.getValue(key).updatedAtEpochMillis)
  }

  @Test
  fun refreshSections_fastSuccessDoesNotCertifyAnnualCacheAfterCoordinatorRecreation() = runTest {
    val cache = homeworkTestCache()
    val year = liveSchoolYear()
    val key = yearScopedCacheKey(session.studentId, LessonsSection, year)
    cache[key] = SnapshotCacheEntity(key, "[]", 1L)
    coEvery { restClient.getLessons(any(), any()) } returns emptyList()

    buildCoordinator(flowOf(year), year).refreshCurrentSchoolYearForNotifications(
      force = true, sections = setOf(LessonsSection), mode = BackgroundSyncMode.FAST,
    )
    assertFalse(cache.containsKey(fullRefreshFreshnessCacheKey(session.studentId, LessonsSection, year)))
    buildCoordinator(flowOf(year), year).refreshSections(force = false, sections = setOf(LessonsSection))
    buildCoordinator(flowOf(year), year).refreshSections(force = false, sections = setOf(LessonsSection))

    // The first foreground read fetches the year; its unchanged but fully validated result then
    // remains fresh through another coordinator recreation.
    coVerify(exactly = 2) { restClient.getLessons(any(), any()) }
    coVerify(exactly = 1) { restClient.getLessons("${year.startYear}-09-01", "${year.endYear}-08-31") }
    assertEquals(1L, cache.getValue(key).updatedAtEpochMillis)
  }

  @Test
  fun refreshSections_fastPayloadChangeDoesNotExtendAnExpiredFullValidation() = runTest {
    val cache = homeworkTestCache()
    val year = liveSchoolYear()
    val key = yearScopedCacheKey(session.studentId, LessonsSection, year)
    coEvery { restClient.getLessons(any(), any()) } returns emptyList()
    buildCoordinator(flowOf(year), year).refreshSections(force = true, sections = setOf(LessonsSection))
    val validationKey = fullRefreshFreshnessCacheKey(session.studentId, LessonsSection, year)
    cache[validationKey] = cache.getValue(validationKey).copy(payload = "1", updatedAtEpochMillis = 1L)
    val recentLesson = dev.antigravity.classevivaexpressive.core.domain.model.Lesson(
      id = "recent-lesson", date = LocalDate.now().toString(), subject = "Matematica", time = "08:00",
      durationMinutes = 60,
    )
    coEvery { restClient.getLessons(any(), any()) } returns listOf(recentLesson)

    buildCoordinator(flowOf(year), year).refreshCurrentSchoolYearForNotifications(
      force = true, sections = setOf(LessonsSection), mode = BackgroundSyncMode.FAST,
    )
    assertEquals("1", cache.getValue(validationKey).payload)
    val changedAt = cache.getValue(key).updatedAtEpochMillis
    assertTrue(changedAt > 1L)
    buildCoordinator(flowOf(year), year).refreshSections(force = false, sections = setOf(LessonsSection))

    coVerify(exactly = 3) { restClient.getLessons(any(), any()) }
    coVerify(exactly = 2) { restClient.getLessons("${year.startYear}-09-01", "${year.endYear}-08-31") }
    assertEquals(changedAt, cache.getValue(key).updatedAtEpochMillis)
  }

  private fun liveSchoolYear(): SchoolYearRef {
    val today = LocalDate.now()
    val start = if (today.monthValue >= 9) today.year else today.year - 1
    return SchoolYearRef(startYear = start, endYear = start + 1)
  }

  @Test
  fun markAllCommunicationsReadRemotely_marksOnlySuccessfulItemsAndFailsWhenSomeCallsFail() = runTest {
    val coordinator = buildCoordinator()
    val first = communicationEntity(id = "ok-1", pubId = "11", evtCode = "CIR")
    val second = communicationEntity(id = "ko-2", pubId = "22", evtCode = "CIR")

    coEvery { communicationDao.getUnread(session.studentId, currentYear.id) } returns listOf(first, second)
    coEvery { restClient.markNoticeboardRead(match { it.pubId == "11" && it.evtCode == "CIR" }) } returns null
    coEvery { restClient.markNoticeboardRead(match { it.pubId == "22" && it.evtCode == "CIR" }) } throws
      ClassevivaNetworkException("Errore remoto")

    val result = coordinator.markAllCommunicationsReadRemotely()

    assertTrue(result.isFailure)
    coVerify(exactly = 1) { communicationDao.markRead(session.studentId, currentYear.id, "ok-1") }
    coVerify(exactly = 0) { communicationDao.markRead(any(), any(), "ko-2") }
    coVerify(exactly = 0) { communicationDao.markAllRead(any(), any()) }
  }

  @Test
  fun markAllCommunicationsReadRemotely_marksLocalOnlyEntriesWithoutCallingRest() = runTest {
    val coordinator = buildCoordinator()
    val localOnly = communicationEntity(id = "local-1", pubId = "", evtCode = "")

    coEvery { communicationDao.getUnread(session.studentId, currentYear.id) } returns listOf(localOnly)

    val result = coordinator.markAllCommunicationsReadRemotely()

    assertTrue(result.isSuccess)
    coVerify(exactly = 1) { communicationDao.markRead(session.studentId, currentYear.id, "local-1") }
    coVerify(exactly = 0) { restClient.markNoticeboardRead(any(), any()) }
    coVerify(exactly = 0) { restClient.markNoticeboardRead(any()) }
  }

  /** Le chiamate alla bacheca passano dal client vero, contro un ClasseViva finto. */
  private fun useNoticeboard(server: NoticeboardServer) {
    coEvery { restClient.getCommunications() } coAnswers { server.client.getCommunications() }
    coEvery { restClient.markNoticeboardRead(any(), any()) } coAnswers { server.client.markNoticeboardRead(firstArg(), secondArg()) }
    coEvery { restClient.markNoticeboardRead(any()) } coAnswers { server.client.markNoticeboardRead(firstArg()) }
  }

  @Test
  fun markAllRead_sendsOneRequestForEachAndNeverRereadsTheBoard() = runTest {
    val coordinator = buildCoordinator()
    val unread = (1..12).map { communicationEntity(id = "c$it", pubId = "$it", evtCode = "CF").copy(needsAck = it == 1) }
    coEvery { communicationDao.getUnread(session.studentId, currentYear.id) } returns unread

    NoticeboardServer(session).use { server ->
      useNoticeboard(server)
      val result = coordinator.markAllCommunicationsReadRemotely()

      assertTrue("${result.exceptionOrNull()}", result.isSuccess)
      assertEquals("elenchi scaricati", 0, server.lists.get())
      assertEquals("circolari segnate", 12, server.reads.get())
      assertEquals(unread.map { it.pubId }.toSet(), server.accepted.toSet())
    }
    unread.drop(1).forEach { entity -> coVerify(exactly = 1) { communicationDao.saveRead(entity, entity) } }
    // La lettura non spegne la firma ancora da dare.
    coVerify(exactly = 1) { communicationDao.saveRead(unread.first().copy(signReply = "PENDING"), unread.first()) }
  }

  @Test
  fun markAllRead_stopsAtTheFirstTooManyRequestsAndSaysHowManyAreLeft() = runTest {
    val coordinator = buildCoordinator()
    val unread = (1..40).map { communicationEntity(id = "c$it", pubId = "$it", evtCode = "CF") }
    coEvery { communicationDao.getUnread(session.studentId, currentYear.id) } returns unread

    NoticeboardServer(session, acceptedReads = 5).use { server ->
      useNoticeboard(server)
      val result = coordinator.markAllCommunicationsReadRemotely()

      assertEquals(
        "Troppe richieste a Classeviva: restano 35 comunicazioni da segnare. Riprova tra qualche minuto.",
        result.exceptionOrNull()?.message,
      )
      // Le 5 accettate, il primo rifiuto e al piu' le 3 gia' partite insieme.
      assertTrue("richieste: ${server.reads.get()}", server.reads.get() in 6..9)
      assertEquals(5, server.accepted.size)
      unread.forEach { entity ->
        coVerify(exactly = if (entity.pubId in server.accepted) 1 else 0) { communicationDao.saveRead(entity, any()) }
      }
    }
    coVerify(exactly = 0) { communicationDao.markRead(any(), any(), any()) }
    coVerify(exactly = 0) { communicationDao.markAllRead(any(), any()) }
  }

  private fun answerableDetail(
    joinUrl: String? = null,
    acknowledgeUrl: String? = null,
  ) = CommunicationDetail(
    communication = Communication(
      id = "9873375",
      pubId = "25836170",
      evtCode = "CF",
      title = "Gita a Firenze",
      contentPreview = "Preview",
      sender = "Scuola",
      date = "2026-05-20",
      read = false,
      needsAck = true,
      needsJoin = true,
    ),
    content = "Dettaglio",
    joinUrl = joinUrl,
    acknowledgeUrl = acknowledgeUrl,
    sourceStudentId = session.studentId,
    sourceSchoolYearId = currentYear.id,
  )

  @Test
  fun portalRefreshKeepsTheOriginOfTheDetail() = runTest {
    val coordinator = buildCoordinator()
    val detail = answerableDetail().copy(portalDetailUrl = "https://web.spaggiari.eu/circolare")
    val remote = detail.copy(sourceStudentId = null, sourceSchoolYearId = null, replyChecked = true, replyText = "Risposta")
    coEvery { restClient.getCommunicationDetail(detail.communication) } returns remote
    val replied = coordinator.replyToCommunication(detail, "Risposta").getOrThrow()
    val uploaded = coordinator.uploadCommunicationFile(detail, "file.txt", "text/plain", byteArrayOf(1)).getOrThrow()
    for (updated in listOf(replied, uploaded)) {
      assertEquals(session.studentId, updated.sourceStudentId)
      assertEquals(currentYear.id, updated.sourceSchoolYearId)
    }
  }

  @Test
  fun acceptedPortalSubmissionsAreNotRetriedForALocalReadError() = runTest {
    val coordinator = buildCoordinator()
    val detail = answerableDetail().copy(portalDetailUrl = "https://web.spaggiari.eu/circolare")
    coEvery { communicationDao.markRead(any(), any(), any()) } throws IllegalStateException("disk full")
    coEvery { restClient.getCommunicationDetail(detail.communication) } returns detail.copy(replyChecked = true, replyText = "Risposta")
    val reply = coordinator.replyToCommunication(detail, "Risposta")
    val upload = coordinator.uploadCommunicationFile(detail, "file.txt", "text/plain", byteArrayOf(1))
    assertEquals("Risposta", reply.getOrThrow().replyText)
    assertTrue(upload.isSuccess)
    coVerify(exactly = 1) { portalClient.replyNoticeboard(any(), any(), any()) }
    coVerify(exactly = 1) { portalClient.uploadNoticeboard(any(), any(), any()) }
  }

  @Test
  fun aDifferentRegisteredReplyIsNeverOverwrittenByTheDraft() = runTest {
    val coordinator = buildCoordinator()
    val detail = answerableDetail().copy(replyUrl = "/rispondi")
    coEvery { restClient.getCommunicationDetail(detail.communication) } returns detail.copy(replyChecked = true, replyText = "No")
    val result = coordinator.replyToCommunication(detail, "Sì")
    assertEquals("No", (result.exceptionOrNull() as? SubmissionUncertain)?.registered?.replyText)
    coVerify(exactly = 1) { portalClient.replyNoticeboard(any(), any(), any()) }
    coVerify(exactly = 1) { restClient.getCommunicationDetail(detail.communication) }
  }

  @Test
  fun aReplyOnTwoLinesIsTheSameReplyWhenTheRegisterCleansItUp() = runTest {
    val coordinator = buildCoordinator()
    val detail = answerableDetail().copy(replyUrl = "/rispondi")
    coEvery { restClient.getCommunicationDetail(detail.communication) } returns detail.copy(replyChecked = true, replyText = "Va bene. Grazie")
    assertTrue(coordinator.replyToCommunication(detail, "Va bene.\nGrazie ").isSuccess)
  }

  @Test
  fun ambiguousPortalReplyNeedsTheSameTextInTheExistingDetailRead() = runTest {
    val coordinator = buildCoordinator()
    val detail = answerableDetail().copy(replyUrl = "/rispondi")
    coEvery { restClient.getCommunicationDetail(detail.communication) } returns detail.copy(replyChecked = true, replyText = "Sì")
    assertEquals("Sì", coordinator.replyToCommunication(detail, "Sì").getOrThrow().replyText)
    assertTrue(coordinator.replyToCommunication(detail, "Sì").isFailure)
    val other = detail.copy(communication = detail.communication.copy(id = "2", pubId = "3"))
    coEvery { restClient.getCommunicationDetail(other.communication) } returns other
    assertTrue(coordinator.replyToCommunication(other, "No").isFailure)
    coEvery { portalClient.replyNoticeboard(any(), any(), any()) } throws PortalSubmissionUnconfirmedException()
    assertTrue(coordinator.replyToCommunication(other, "Forse").isFailure)
    coVerify(exactly = 2) { restClient.getCommunicationDetail(any<Communication>()) }
    coVerify(exactly = 0) { restClient.markNoticeboardRead(any(), any()) }
    coVerify(exactly = 2) { portalClient.replyNoticeboard(any(), any(), any()) }
  }

  @Test
  fun aStalePageCannotReplyAgainAfterAnotherPageFindsTheText() = runTest {
    val sync = buildCoordinator()
    val stale = answerableDetail().copy(replyUrl = "/pagina")
    val comm = stale.communication
    coEvery { communicationDao.getByPubIdAndEvtCode(any(), any(), any(), any()) } returns null
    coEvery { portalClient.replyNoticeboard(any(), any(), any()) } throws PortalSubmissionUnconfirmedException()
    assertTrue(sync.replyToCommunication(stale, "Sì").isFailure)
    coEvery { restClient.getCommunicationDetail(comm.pubId, comm.evtCode) } returns
      stale.copy(replyChecked = true, replyText = "Sì")
    assertEquals("Sì", sync.getCommunicationDetail(comm.pubId, comm.evtCode).getOrThrow().replyText)
    assertTrue(sync.replyToCommunication(stale, "Sì").isFailure)
    coVerify(exactly = 1) { portalClient.replyNoticeboard(any(), any(), any()) }
  }

  @Test
  fun failedDetailAfterPostBlocksAnotherReplyEvenFromAnotherPage() = runTest {
    val coordinator = buildCoordinator()
    val detail = answerableDetail().copy(portalDetailUrl = "/pagina")
    coEvery { restClient.getCommunicationDetail(any<Communication>()) } throws ClassevivaNetworkException("500")
    repeat(2) {
      assertTrue(coordinator.replyToCommunication(detail, "Sì").exceptionOrNull() is SubmissionUncertain)
    }
    coVerify(exactly = 1) { portalClient.replyNoticeboard(any(), any(), any()) }
    coVerify(exactly = 1) { restClient.getCommunicationDetail(detail.communication) }
  }

  @Test
  fun aRejectedSecondFileDoesNotResolveTheLostFirstResponse() = runTest {
    val sync = buildCoordinator()
    val detail = answerableDetail().copy(fileUploadUrl = "/pagina")
    var first = true
    coEvery { portalClient.uploadNoticeboard(any(), any(), any()) } coAnswers {
      if (!first) throw ClassevivaNetworkException("403")
      first = false
      throw PortalSubmissionUnconfirmedException()
    }
    suspend fun send(page: CommunicationDetail) = sync.uploadCommunicationFile(page, "a.pdf", null, byteArrayOf(1)).exceptionOrNull()
    val pending = checkNotNull((send(detail) as SubmissionUncertain).registered)
    assertEquals("403", send(pending.copy(fileConfirmed = true))?.message)
    assertTrue(send(detail) is SubmissionUncertain)
    coVerify(exactly = 2) { portalClient.uploadNoticeboard(any(), any(), any()) }
    coVerify(exactly = 0) { restClient.getCommunicationDetail(any<Communication>()) }
  }

  @Test
  fun onlyAnExplicitNewReadingCanReleaseTheUncertainReply() = runTest {
    val coordinator = buildCoordinator()
    val detail = answerableDetail().copy(replyUrl = "/pagina")
    val comm = detail.communication
    coEvery { communicationDao.getByPubIdAndEvtCode(any(), any(), any(), any()) } returns null
    coEvery { portalClient.replyNoticeboard(any(), any(), any()) } throws PortalSubmissionUnconfirmedException()
    assertTrue(coordinator.replyToCommunication(detail, "Sì").isFailure)
    coEvery { restClient.getCommunicationDetail(comm.pubId, comm.evtCode) } returns
      detail andThen detail.copy(replyChecked = true)
    repeat(2) {
      val reread = coordinator.getCommunicationDetail(comm.pubId, comm.evtCode).getOrThrow()
      assertTrue(coordinator.replyToCommunication(reread, "Sì").isFailure)
    }
    coVerify(exactly = 2) { portalClient.replyNoticeboard(any(), any(), any()) }
  }

  @Test
  fun anAmbiguousReadingCannotConfirmEvenAnIdenticalReply() = runTest {
    val sync = buildCoordinator()
    val detail = answerableDetail().copy(replyUrl = "/pagina")
    coEvery { restClient.getCommunicationDetail(detail.communication) } returns detail.copy(replyText = "Sì")
    repeat(2) { assertTrue(sync.replyToCommunication(detail, "Sì").exceptionOrNull() is SubmissionUncertain) }
    coVerify(exactly = 1) { portalClient.replyNoticeboard(any(), any(), any()) }
  }

  @Test
  fun aPortalOkWithoutTheTextDoesNotConfirmOrAllowAnotherReply() = runTest {
    val sync = buildCoordinator()
    val detail = answerableDetail().copy(replyUrl = "/pagina")
    coEvery { restClient.getCommunicationDetail(detail.communication) } returns detail
    repeat(2) { assertTrue(sync.replyToCommunication(detail, "Sì").exceptionOrNull() is SubmissionUncertain) }
    coVerify(exactly = 1) { portalClient.replyNoticeboard(any(), any(), any()) }
  }

  @Test
  fun anImmediateEmptyReplyIsNotPermissionToSendAgain() = runTest {
    val sync = buildCoordinator()
    val detail = answerableDetail().copy(replyUrl = "/pagina")
    coEvery { restClient.getCommunicationDetail(detail.communication) } returns detail.copy(replyChecked = true)
    val result = sync.replyToCommunication(detail, "Sì")
    assertEquals("Testo mandato, ma sul registro la risposta non risulta ancora. Ricontrolla più tardi.", result.exceptionOrNull()?.message)
    assertTrue(sync.replyToCommunication(detail, "Sì").isFailure)
    coVerify(exactly = 1) { portalClient.replyNoticeboard(any(), any(), any()) }
  }

  @Test
  fun fileConsentBelongsToOneAttemptEvenWithTwoPages() = runTest {
    val sync = buildCoordinator()
    val detail = answerableDetail().copy(fileUploadUrl = "/pagina")
    val comm = detail.communication
    coEvery { communicationDao.getByPubIdAndEvtCode(any(), any(), any(), any()) } returns null
    coEvery { restClient.getCommunicationDetail(comm.pubId, comm.evtCode) } returns detail
    coEvery { portalClient.uploadNoticeboard(any(), any(), any()) } throws PortalSubmissionUnconfirmedException()
    suspend fun send(page: CommunicationDetail) = sync.uploadCommunicationFile(page, "a.pdf", null, byteArrayOf(1))
    assertTrue(send(detail).isFailure)
    val first = sync.getCommunicationDetail(comm.pubId, comm.evtCode).getOrThrow().copy(fileConfirmed = true)
    val second = sync.getCommunicationDetail(comm.pubId, comm.evtCode).getOrThrow().copy(fileConfirmed = true)
    assertTrue(send(first).isFailure)
    assertTrue(send(second).isFailure)
    coVerify(exactly = 2) { portalClient.uploadNoticeboard(any(), any(), any()) }
  }

  @Test
  fun fileWithA2xxRequiresANewChoiceWithoutAnotherRead() = runTest {
    val sync = buildCoordinator()
    val detail = answerableDetail().copy(fileUploadUrl = "/pagina")
    coEvery { restClient.getCommunicationDetail(detail.communication) } returns detail
    assertTrue(sync.uploadCommunicationFile(detail, "a.pdf", null, byteArrayOf(1)).getOrThrow().verifyFile)
    assertTrue(sync.uploadCommunicationFile(detail, "a.pdf", null, byteArrayOf(1)).isFailure)
    coVerify(exactly = 1) { portalClient.uploadNoticeboard(any(), any(), any()) }
    coVerify(exactly = 0) { restClient.getCommunicationDetail(any<Communication>()) }
  }

  @Test
  fun aFile429BehindARedirectStopsTheQueuedReplyEvenWithFullStorage() = runTest {
    keepSnapshots()
    val sync = buildCoordinator()
    val detail = answerableDetail().copy(portalDetailUrl = "/pagina")
    val entered = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    coEvery { portalClient.uploadNoticeboard(any(), any(), any()) } coAnswers {
      entered.complete(Unit)
      release.await()
      coEvery { snapshotCacheDao.upsert(any()) } throws IllegalStateException("Disco pieno")
      throw PortalSubmissionUnconfirmedException(
        dev.antigravity.classevivaexpressive.core.network.client.ClassevivaRateLimitedException(600_000L),
      )
    }
    val first = async { sync.uploadCommunicationFile(detail, "a.pdf", null, byteArrayOf(1)) }
    entered.await()
    val queued = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { sync.replyToCommunication(detail, "Sì") }
    release.complete(Unit)
    assertTrue(first.await().exceptionOrNull() is SubmissionUncertain)
    assertTrue(queued.await().isFailure)
    coVerify(exactly = 0) { portalClient.replyNoticeboard(any(), any(), any()) }
  }

  @Test
  fun a429ReadingTheReplyAlsoStopsTheFile() = runTest {
    keepSnapshots()
    val sync = buildCoordinator()
    val detail = answerableDetail().copy(portalDetailUrl = "/pagina")
    coEvery { restClient.getCommunicationDetail(detail.communication) } throws
      dev.antigravity.classevivaexpressive.core.network.client.ClassevivaRateLimitedException(600_000L)
    assertTrue(sync.replyToCommunication(detail, "Sì").exceptionOrNull() is SubmissionUncertain)
    assertTrue(sync.uploadCommunicationFile(detail, "a.pdf", null, byteArrayOf(1)).isFailure)
    coVerify(exactly = 0) { portalClient.uploadNoticeboard(any(), any(), any()) }
  }

  @Test
  fun anEarlierReadCannotClearTheReplyFoundByThePost() = runTest {
    val sync = buildCoordinator()
    val detail = answerableDetail().copy(replyUrl = "/pagina")
    val comm = detail.communication
    val entered = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    coEvery { communicationDao.getByPubIdAndEvtCode(any(), any(), any(), any()) } returns null
    coEvery { restClient.getCommunicationDetail(comm.pubId, comm.evtCode) } coAnswers {
      entered.complete(Unit)
      release.await()
      detail.copy(replyChecked = true)
    }
    val old = async { sync.getCommunicationDetail(comm.pubId, comm.evtCode) }
    entered.await()
    coEvery { restClient.getCommunicationDetail(comm) } returns detail.copy(replyChecked = true, replyText = "Sì")
    assertTrue(sync.replyToCommunication(detail, "Sì").isSuccess)
    release.complete(Unit)
    assertTrue(old.await().isFailure)
    assertTrue(sync.replyToCommunication(detail, "Sì").isFailure)
    coVerify(exactly = 1) { portalClient.replyNoticeboard(any(), any(), any()) }
  }

  @Test
  fun a429ReopeningTheNoticeKeepsTheCachedDetailAndStopsUploads() = runTest {
    keepSnapshots()
    val sync = buildCoordinator()
    val entity = communicationEntity(id = "2690", pubId = "2690", evtCode = "CIR")
    coEvery { communicationDao.getByPubIdAndEvtCode(any(), any(), any(), any()) } returns entity
    coEvery { restClient.getCommunicationDetail(any<Communication>()) } throws
      dev.antigravity.classevivaexpressive.core.network.client.ClassevivaRateLimitedException(600_000L)
    val cached = sync.getCommunicationDetail("2690", "CIR").getOrThrow()
    assertFalse(cached.replyChecked)
    assertTrue(sync.uploadCommunicationFile(cached.copy(fileUploadUrl = "/pagina"), "x", null, byteArrayOf(1)).isFailure)
    coVerify(exactly = 0) { portalClient.uploadNoticeboard(any(), any(), any()) }
  }

  @Test
  fun oldScopeCannotSubmitAReplyOrFile() = runTest {
    val coordinator = buildCoordinator()
    val detail = answerableDetail().copy(portalDetailUrl = "https://web.spaggiari.eu/circolare")
    for (stale in listOf(detail.copy(sourceStudentId = "other"), detail.copy(sourceSchoolYearId = "2024-2025"))) {
      assertTrue(coordinator.replyToCommunication(stale, "Risposta").isFailure)
      assertTrue(coordinator.uploadCommunicationFile(stale, "file.txt", "text/plain", byteArrayOf(1)).isFailure)
    }
    coVerify(exactly = 0) { portalClient.replyNoticeboard(any(), any(), any()) }
    coVerify(exactly = 0) { portalClient.uploadNoticeboard(any(), any(), any()) }
  }

  @Test
  fun openDetailCannotSendAnAnswerAfterSwitchingScope() = runTest {
    val coordinator = buildCoordinator()
    val detail = answerableDetail()
    assertTrue(coordinator.joinCommunication(detail.copy(sourceStudentId = "other")).isFailure)
    assertTrue(coordinator.joinCommunication(detail.copy(sourceStudentId = null, sourceSchoolYearId = null)).isFailure)
    assertTrue(coordinator.acknowledgeCommunication(detail.copy(sourceSchoolYearId = "2024-2025")).isFailure)
    coVerify(exactly = 0) { restClient.respondNoticeboard(any(), any(), any()) }
  }

  @Test
  fun acknowledgeCommunication_signsOnClasseVivaAndSavesTheAnswer() = runTest {
    val coordinator = buildCoordinator()
    val detail = answerableDetail(acknowledgeUrl = "https://web.spaggiari.eu/sif/app/default/bacheca_personale.php")
    val signed = detail.copy(communication = detail.communication.copy(read = true, signReply = NoticeboardReply.YES))
    coEvery { restClient.respondNoticeboard(any(), join = null, sign = true) } returns signed

    val result = coordinator.acknowledgeCommunication(detail)

    assertTrue(result.isSuccess)
    assertEquals(NoticeboardReply.YES, result.getOrThrow().communication.signReply)
    coVerify(exactly = 1) { restClient.respondNoticeboard(detail.communication, join = null, sign = true) }
    coVerify(exactly = 1) {
      communicationDao.saveRead(
        match { it.id == "9873375" && it.studentId == session.studentId && it.schoolYearId == currentYear.id && it.signReply == "YES" },
        match { it.id == "9873375" }, NoticeboardActionType.ACKNOWLEDGE,
      )
    }
    // Il portale e' un ripiego: con ClasseViva che risponde non si tocca.
    verify { portalClient wasNot Called }
  }

  @Test
  fun homeworkWithoutAnAddressSaysToUseTheSite() = runTest {
    val result = buildCoordinator().submitHomework(HomeworkSubmission(homeworkId = "hw-1", text = "Svolto"))

    assertEquals("Questo compito non si consegna dall'app: fallo sul sito di ClasseViva.", result.exceptionOrNull()?.message)
    coVerify(exactly = 0) { portalClient.submitHomework(any(), any(), any()) }
  }

  @Test
  fun answerDoesNotReportSuccessIfLocalStorageFails() = runTest {
    val coordinator = buildCoordinator()
    val detail = answerableDetail()
    val answered = detail.copy(communication = detail.communication.copy(joinReply = NoticeboardReply.NO))
    coEvery { restClient.respondNoticeboard(any(), join = false, sign = null) } returns answered
    coEvery { communicationDao.saveRead(any(), any(), any()) } throws IllegalStateException("disk full")

    assertTrue(coordinator.joinCommunication(detail, accept = false).isFailure)
    coVerify(exactly = 1) { restClient.respondNoticeboard(any(), join = false, sign = null) }
  }

  @Test
  fun joinCommunication_declineIsSentAndSaved() = runTest {
    val coordinator = buildCoordinator()
    val detail = answerableDetail()
    val declined = detail.copy(communication = detail.communication.copy(read = true, joinReply = NoticeboardReply.NO))
    coEvery { restClient.respondNoticeboard(any(), join = false, sign = null) } returns declined

    val result = coordinator.joinCommunication(detail, accept = false)

    assertTrue(result.isSuccess)
    coVerify(exactly = 1) {
      communicationDao.saveRead(match { it.id == "9873375" && it.joinReply == "NO" }, any(), NoticeboardActionType.JOIN)
    }
  }

  @Test
  fun answers_neverFallBackToAPortalFormFoundByKeywords() = runTest {
    // Il modulo del portale si trovava a parole chiave e poteva mandare una firma al posto di
    // un'adesione: se ClasseViva non registra, la risposta fallisce e non si salva niente.
    val coordinator = buildCoordinator()
    val joinUrl = "https://web.spaggiari.eu/sif/app/default/bacheca_personale.php?a=join"
    val detail = answerableDetail(joinUrl = joinUrl, acknowledgeUrl = joinUrl)
    coEvery { restClient.respondNoticeboard(any(), any(), any()) } throws
      ClassevivaNetworkException("ClasseViva non ha registrato la risposta.")

    val joinYes = coordinator.joinCommunication(detail)
    val joinNo = coordinator.joinCommunication(detail, accept = false)
    val sign = coordinator.acknowledgeCommunication(detail)

    assertTrue(joinYes.isFailure && joinNo.isFailure && sign.isFailure)
    verify { portalClient wasNot Called }
    coVerify(exactly = 0) { communicationDao.saveRead(any(), any(), any()) }
    coVerify(exactly = 0) { communicationDao.markRead(any(), any(), any()) }
  }

  @Test
  fun markReadRemotely_keepsTheRequestOpenWithTheRepliesSavedOnClasseViva() = runTest {
    val coordinator = buildCoordinator()
    val entity = communicationEntity(id = "c1", pubId = "11", evtCode = "CF").copy(needsAck = true, needsJoin = true)
    // Letta senza firmare: `replSign` null, `replJoin` col suo `false` di serie.
    coEvery { restClient.markNoticeboardRead(match { it.pubId == "11" && it.evtCode == "CF" }) } returns
      NoticeboardServerReplies(joined = false, signed = null)

    val result = coordinator.markCommunicationsReadRemotely(listOf(entity))

    assertTrue(result.isSuccess)
    coVerify(exactly = 1) {
      communicationDao.saveRead(entity.copy(joinReply = "PENDING", signReply = "PENDING"), entity)
    }
  }

  @Test
  fun markReadRemotely_savesASignatureGivenElsewhere() = runTest {
    val coordinator = buildCoordinator()
    val entity = communicationEntity(id = "c2", pubId = "12", evtCode = "CF").copy(needsAck = true)
    coEvery { communicationDao.getUnread(session.studentId, currentYear.id) } returns listOf(entity)
    coEvery { restClient.markNoticeboardRead(match { it.pubId == "12" && it.evtCode == "CF" }) } returns
      NoticeboardServerReplies(joined = false, signed = true)

    val result = coordinator.markAllCommunicationsReadRemotely()

    assertTrue(result.isSuccess)
    // L'adesione non e' chiesta: resta com'era (null). La firma data sul sito si salva.
    coVerify(exactly = 1) { communicationDao.saveRead(entity.copy(signReply = "YES"), entity) }
  }

  @Test
  fun refreshingCommunicationsKeepsTheSavedAnswers() = runTest {
    val coordinator = buildCoordinator()
    val detail = answerableDetail()
    val signed = detail.copy(communication = detail.communication.copy(read = true, signReply = NoticeboardReply.YES))
    coEvery { restClient.respondNoticeboard(any(), join = null, sign = true) } returns signed
    // L'elenco di ClasseViva non porta le risposte: tornano dalle righe salvate.
    coEvery { restClient.getCommunications() } returns listOf(detail.communication)
    coEvery { communicationDao.replaceByYearKeepingReplies(any(), any(), any()) } answers {
      thirdArg<List<CommunicationEntity>>().map { it.copy(joinReply = "NO", signReply = "YES", read = true) }
    }
    coEvery { snapshotCacheDao.getByKey(any()) } returns null

    coordinator.acknowledgeCommunication(detail)

    coVerify {
      communicationDao.replaceByYearKeepingReplies(
        session.studentId,
        currentYear.id,
        match { rows -> rows.single().joinReply == null && rows.single().signReply == null },
      )
      snapshotCacheDao.upsert(match { snapshot ->
        val saved = Json.decodeFromString<List<Communication>>(snapshot.payload).single()
        saved.joinReply == NoticeboardReply.NO && saved.signReply == NoticeboardReply.YES && saved.read
      })
    }
    coVerify(exactly = 0) { communicationDao.getReplies(any(), any()) }
  }

  @Test
  fun refreshHomeworks_usesAgendaHomeworkItemsWhenHomeworkEndpointIsEmpty() = runTest {
    mockkStatic(Log::class)
    every { Log.i(any(), any()) } returns 0
    val cache = mutableMapOf<String, SnapshotCacheEntity>()
    coEvery { snapshotCacheDao.upsert(any()) } answers {
      (invocation.args[0] as SnapshotCacheEntity).also { cache[it.cacheKey] = it }
    }
    coEvery { snapshotCacheDao.getByKey(any()) } answers { cache[invocation.args[0] as String] }
    coEvery { restClient.getHomeworks() } returns emptyList()
    coEvery { restClient.getAgenda("2025-09-01", "2026-08-31") } returns listOf(
      AgendaItem(
        id = "a1",
        title = "Portare matematica -- Studiare la dimostrazione ... pag 1274",
        subtitle = "MATEMATICA",
        date = "2026-05-07",
        subject = "MATEMATICA",
        category = AgendaCategory.HOMEWORK,
        createdAt = "2026-05-01T12:30",
      ),
      AgendaItem(
        id = "a2",
        title = "Rousseau pp. 518-521",
        subtitle = "FILOSOFIA",
        date = "2026-05-07",
        subject = "FILOSOFIA",
        category = AgendaCategory.HOMEWORK,
      ),
    )
    val coordinator = buildCoordinator()

    val result = coordinator.refreshHomeworks(force = true)

    assertEquals(2, result.size)
    assertTrue(result.any { it.description == "Portare matematica -- Studiare la dimostrazione ... pag 1274" })
    assertTrue(result.any { it.description == "Portare matematica -- Studiare la dimostrazione ... pag 1274" && it.createdAt == "2026-05-01T12:30" })
    assertTrue(result.any { it.description == "Rousseau pp. 518-521" })
  }

  @Test
  fun refreshHomeworks_keepsCreatedAtFromAgendaWhenRestHomeworkIsDuplicate() = runTest {
    mockkStatic(Log::class)
    every { Log.i(any(), any()) } returns 0
    val cache = mutableMapOf<String, SnapshotCacheEntity>()
    coEvery { snapshotCacheDao.upsert(any()) } answers {
      (invocation.args[0] as SnapshotCacheEntity).also { cache[it.cacheKey] = it }
    }
    coEvery { snapshotCacheDao.getByKey(any()) } answers { cache[invocation.args[0] as String] }
    // La vecchia chiamata v1 entra in gioco solo quando la sezione Compiti non risponde.
    coEvery { restClient.getHomeworksIndex() } throws ClassevivaNetworkException("404")
    coEvery { portalClient.getHomeworksIndex(any()) } throws ClassevivaNetworkException("404")
    coEvery { restClient.getHomeworks() } returns listOf(
      Homework(
        id = "hw1",
        subject = "MATEMATICA",
        description = "Esercizi pag. 45-47",
        dueDate = "2026-03-25",
      ),
    )
    coEvery { restClient.getAgenda("2025-09-01", "2026-08-31") } returns listOf(
      AgendaItem(
        id = "a1",
        title = "Esercizi pag. 45-47",
        subtitle = "MATEMATICA",
        date = "2026-03-25",
        subject = "MATEMATICA",
        category = AgendaCategory.HOMEWORK,
        createdAt = "2026-03-20T18:45",
        history = listOf(
          AgendaItemVersion(
            recordedAtEpochMillis = 1_776_000_000_000,
            title = "Esercizi pag. 45",
            subtitle = "MATEMATICA",
            date = "2026-03-25",
            subject = "MATEMATICA",
            category = AgendaCategory.HOMEWORK,
          ),
        ),
      ),
    )
    val coordinator = buildCoordinator()

    val result = coordinator.refreshHomeworks(force = true)

    assertEquals(1, result.size)
    assertEquals("2026-03-20T18:45", result.single().createdAt)
    assertEquals("Esercizi pag. 45", result.single().history.single().title)
  }

  @Test
  fun refreshHomeworks_keepsAgendaHomeworkWhenEveryHomeworkEndpointFails() = runTest {
    val cache = homeworkTestCache()
    coEvery { restClient.getHomeworksIndex() } throws ClassevivaNetworkException("401")
    coEvery { portalClient.getHomeworksIndex(any()) } throws ClassevivaNetworkException("login")
    coEvery { restClient.getHomeworks() } throws ClassevivaNetworkException("404")
    coEvery { restClient.getAgenda(any(), any()) } returns listOf(agendaHomework(id = "a1", title = "Rousseau pp. 518-521"))
    val coordinator = buildCoordinator()

    val result = coordinator.refreshHomeworks(force = true)

    assertEquals(listOf("agenda-a1"), result.map { it.id })
    assertTrue(cache.keys.none { it.endsWith("::homeworks_dedicated") })
  }

  @Test
  fun refreshHomeworks_foldsAgendaTwinIntoDedicatedHomework() = runTest {
    homeworkTestCache()
    coEvery { portalClient.getHomeworksIndex(any()) } returns listOf(dedicatedHomework())
    coEvery { restClient.getAgenda(any(), any()) } returns listOf(
      agendaHomework(id = "a1", title = "Pag 1371 es 282, 283, 311", subject = null),
      agendaHomework(id = "a2", title = "Rousseau pp. 518-521"),
    )
    val coordinator = buildCoordinator()

    val result = coordinator.refreshHomeworks(force = true)

    assertEquals(listOf("agenda-a2", "hw-1"), result.map { it.id })
    val dedicated = result.single { it.id == "hw-1" }
    assertEquals(listOf("a1"), dedicated.linkedAgendaIds)
    assertEquals("BIANCHI ANNA", dedicated.teacher)
    coVerify(exactly = 0) { restClient.getHomeworks() }
  }

  @Test
  fun refreshHomeworks_keepsCachedDedicatedHomeworkWhenTheSectionStopsAnswering() = runTest {
    val cache = homeworkTestCache()
    cache.putJson(dedicatedCacheKey(), listOf(dedicatedHomework()))
    coEvery { restClient.getHomeworksIndex() } throws ClassevivaNetworkException("500")
    coEvery { portalClient.getHomeworksIndex(any()) } throws ClassevivaNetworkException("500")
    coEvery { restClient.getAgenda(any(), any()) } returns emptyList()
    val coordinator = buildCoordinator()

    val result = coordinator.refreshHomeworks(force = true)

    assertEquals(listOf("hw-1"), result.map { it.id })
  }

  @Test
  fun refreshHomeworks_allSourcesFailWithoutCreatingAnAuthenticEmptySnapshot() = runTest {
    val cache = homeworkTestCache()
    coEvery { portalClient.getHomeworksIndex(any()) } throws ClassevivaNetworkException("Portale non disponibile.")
    coEvery { restClient.getHomeworksIndex() } throws ClassevivaNetworkException("Compiti non disponibili.")
    coEvery { restClient.getHomeworks() } throws ClassevivaNetworkException("Compiti non disponibili.")
    coEvery { restClient.getAgenda(any(), any()) } throws ClassevivaNetworkException("Agenda non disponibile.")
    val coordinator = buildCoordinator()

    val status = coordinator.refreshSections(force = true, sections = setOf(HomeworkSection))

    assertEquals(listOf(HomeworkSection), status.failedSections)
    assertFalse(cache.containsKey(yearScopedCacheKey(session.studentId, HomeworkSection, currentYear)))
    coVerify { syncMetadataDao.upsert(match { it.section == HomeworkSection && it.lastError != null && it.lastSuccessAtEpochMillis == null }) }
  }

  @Test
  fun refreshHomeworks_allSourcesFailPreservesTheEntireMergedSnapshot() = runTest {
    val cache = homeworkTestCache()
    val key = yearScopedCacheKey(session.studentId, HomeworkSection, currentYear)
    val saved = listOf(dedicatedHomework().copy(linkedAgendaIds = listOf("old-agenda-twin")))
    cache.putJson(key, saved)
    coEvery { portalClient.getHomeworksIndex(any()) } throws ClassevivaNetworkException("offline")
    coEvery { restClient.getHomeworksIndex() } throws ClassevivaNetworkException("offline")
    coEvery { restClient.getHomeworks() } throws ClassevivaNetworkException("offline")
    coEvery { restClient.getAgenda(any(), any()) } throws ClassevivaNetworkException("offline")
    val coordinator = buildCoordinator()

    val result = coordinator.refreshHomeworks(force = true)

    assertEquals(saved, result)
    assertEquals(listOf(HomeworkSection), coordinator.syncStatus.value.failedSections)
    assertEquals(1L, cache.getValue(key).updatedAtEpochMillis)
  }

  @Test
  fun refreshHomeworks_failedAgendaKeepsSavedAgendaWhileUpdatingDedicatedAndReportsPartial() = runTest {
    val cache = homeworkTestCache()
    val key = yearScopedCacheKey(session.studentId, HomeworkSection, currentYear)
    val savedAgenda = dedicatedHomework().copy(id = "agenda-saved", description = "Compito agenda", source = HomeworkSource.AGENDA)
    cache.putJson(key, listOf(savedAgenda))
    coEvery { portalClient.getHomeworksIndex(any()) } returns listOf(dedicatedHomework(description = "Compito aggiornato"))
    coEvery { restClient.getAgenda(any(), any()) } throws ClassevivaNetworkException("Agenda non disponibile.")
    val coordinator = buildCoordinator()

    val result = coordinator.refreshHomeworks(force = true)

    assertEquals(setOf("agenda-saved", "hw-1"), result.map { it.id }.toSet())
    assertEquals("Compito aggiornato", result.single { it.id == "hw-1" }.description)
    assertEquals(listOf(HomeworkSection), coordinator.syncStatus.value.failedSections)
  }

  @Test
  fun refreshHomeworks_fastDedicatedFailureIsNotRecordedAsFreshSuccess() = runTest {
    val cache = homeworkTestCache()
    cache.putJson(dedicatedCacheKey(), listOf(dedicatedHomework()))
    coEvery { portalClient.getHomeworksIndex(any()) } throws ClassevivaNetworkException("offline")
    coEvery { restClient.getHomeworksIndex() } throws ClassevivaNetworkException("offline")
    coEvery { restClient.getHomeworks() } throws ClassevivaNetworkException("offline")
    coEvery { restClient.getAgenda(any(), any()) } returns emptyList()
    val coordinator = buildCoordinator()

    val status = coordinator.refreshCurrentSchoolYearForNotifications(force = true, sections = setOf(HomeworkSection), mode = BackgroundSyncMode.FAST)

    assertEquals(listOf(HomeworkSection), status.failedSections)
    coVerify { syncMetadataDao.upsert(match { it.section == HomeworkSection && it.lastError != null && it.lastSuccessAtEpochMillis == null }) }
    assertEquals(listOf("hw-1"), Json.decodeFromString<List<Homework>>(cache.getValue(yearScopedCacheKey(session.studentId, HomeworkSection, currentYear)).payload).map { it.id })
  }

  @Test
  fun refreshHomeworks_readsTheSectionWithTheTokenBeforeThePortal() = runTest {
    homeworkTestCache()
    coEvery { restClient.getHomeworksSection() } returns listOf(dedicatedHomework())
    coEvery { restClient.getAgenda(any(), any()) } returns emptyList()
    val coordinator = buildCoordinator()

    val result = coordinator.refreshHomeworks(force = true)

    assertEquals(listOf("hw-1"), result.map { it.id })
    coVerify(exactly = 0) { portalClient.getHomeworksIndex(any()) }
    coVerify(exactly = 0) { restClient.getHomeworksIndex() }
    coVerify(exactly = 0) { restClient.getHomeworks() }
  }

  @Test
  fun refreshHomeworks_readsTheSectionThroughThePortalWhenTheTokenRouteFails() = runTest {
    homeworkTestCache()
    coEvery { restClient.currentStudentId() } returns "55"
    coEvery { portalClient.getHomeworksIndex("55") } returns listOf(dedicatedHomework())
    coEvery { restClient.getAgenda(any(), any()) } returns emptyList()
    val coordinator = buildCoordinator()

    val result = coordinator.refreshHomeworks(force = true)

    assertEquals(listOf("hw-1"), result.map { it.id })
    coVerify(exactly = 0) { restClient.getHomeworksIndex() }
  }

  @Test
  fun refreshHomeworks_triesTheTokenWhenThePortalRefuses() = runTest {
    homeworkTestCache()
    coEvery { portalClient.getHomeworksIndex(any()) } throws ClassevivaNetworkException("login")
    coEvery { restClient.getHomeworksIndex() } returns listOf(dedicatedHomework())
    coEvery { restClient.getAgenda(any(), any()) } returns emptyList()
    val coordinator = buildCoordinator()

    val result = coordinator.refreshHomeworks(force = true)

    assertEquals(listOf("hw-1"), result.map { it.id })
  }

  @Test
  fun refreshHomeworks_recordsPreviousVersionWhenDedicatedHomeworkChanges() = runTest {
    val cache = homeworkTestCache()
    cache.putJson(dedicatedCacheKey(), listOf(dedicatedHomework(description = "Pag 1371 es 282, 283")))
    coEvery { portalClient.getHomeworksIndex(any()) } returns listOf(dedicatedHomework(description = "Pag 1371 es 282, 283, 311"))
    coEvery { restClient.getAgenda(any(), any()) } returns emptyList()
    val coordinator = buildCoordinator()

    coordinator.refreshHomeworks(force = true)

    coVerify {
      changeHistoryDao.upsertAll(
        match { entries ->
          val entry = entries.single()
          val version = Json.decodeFromString<AgendaItemVersion>(entry.payload)
          entry.itemKind == "homework" && entry.itemId == "hw-1" && version.title == "Pag 1371 es 282, 283"
        },
      )
    }
  }

  @Test
  fun refreshHomeworks_doesNotRecordHistoryForTheDoneFlagOrTheFirstRead() = runTest {
    val cache = homeworkTestCache()
    coEvery { portalClient.getHomeworksIndex(any()) } returns listOf(dedicatedHomework())
    coEvery { restClient.getAgenda(any(), any()) } returns emptyList()
    val coordinator = buildCoordinator()

    coordinator.refreshHomeworks(force = true)
    coEvery { portalClient.getHomeworksIndex(any()) } returns listOf(dedicatedHomework().copy(done = true))
    coordinator.refreshHomeworks(force = true)

    assertTrue(cache.containsKey(dedicatedCacheKey()))
    coVerify(exactly = 0) { changeHistoryDao.upsertAll(any()) }
  }

  /** Ogni sezione risponde «200» senza la sua chiave. */
  private fun stubUnrecognizedAnswers() {
    val unrecognized = ClassevivaUnrecognizedPayloadException()
    coEvery { restClient.getGrades() } throws unrecognized
    coEvery { restClient.getPeriods() } throws unrecognized
    coEvery { restClient.getSubjects() } throws unrecognized
    coEvery { restClient.getLessons(any(), any()) } throws unrecognized
    coEvery { restClient.getAgenda(any(), any()) } throws unrecognized
    coEvery { restClient.getAbsences(any(), any(), any()) } throws unrecognized
    coEvery { restClient.getCommunications() } throws unrecognized
    coEvery { restClient.getNotes() } throws unrecognized
    coEvery { restClient.getMaterials() } throws unrecognized
    coEvery { restClient.getDocuments() } throws unrecognized
    coEvery { restClient.getSchoolbooks() } throws unrecognized
  }

  private val sectionsFromAnArray = setOf(
    GradesSection, PeriodsSection, SubjectsSection, LessonsSection, AgendaSection, AbsencesSection,
    CommunicationsSection, NotesSection, MaterialsSection, DocumentsSection, SchoolbooksSection,
  )

  @Test
  fun refreshSections_unrecognizedAnswerNeverReplacesSavedRows() = runTest {
    val cache = homeworkTestCache()
    val saved = """[{"id":"saved"}]"""
    val keys = sectionsFromAnArray.map { yearScopedCacheKey(session.studentId, it, currentYear) }
    keys.forEach { cache[it] = SnapshotCacheEntity(it, saved, 1L) }
    stubUnrecognizedAnswers()

    val status = buildCoordinator().refreshSections(force = true, sections = sectionsFromAnArray)

    assertEquals(sectionsFromAnArray, status.failedSections.toSet())
    assertTrue(status.message.orEmpty(), status.message.orEmpty().startsWith("Risposta di ClasseViva non riconosciuta, restano i dati salvati: "))
    keys.forEach { assertEquals(it, saved, cache.getValue(it).payload) }
    coVerify(exactly = 0) { gradeDao.replaceByYear(any(), any(), any()) }
    coVerify(exactly = 0) { agendaDao.replaceByYear(any(), any(), any()) }
    coVerify(exactly = 0) { absenceDao.replaceByYear(any(), any(), any()) }
    coVerify(exactly = 0) { communicationDao.replaceByYearKeepingReplies(any(), any(), any()) }
    coVerify(exactly = 0) { materialDao.replaceByYear(any(), any(), any()) }
    coVerify(exactly = 0) { documentDao.replaceByYear(any(), any(), any()) }
  }

  /** La strada intera, dal «200 {}» del registro alla tabella dei voti. */
  @Test
  fun refreshGrades_emptyObjectFromTheRegisterDoesNotWipeTheSavedGrades() = kotlinx.coroutines.runBlocking {
    val cache = homeworkTestCache()
    val key = yearScopedCacheKey(session.studentId, GradesSection, currentYear)
    val saved = """[{"id":"saved"}]"""
    cache[key] = SnapshotCacheEntity(key, saved, 1L)
    val server = MockWebServer().apply { start() }
    try {
      val retrofit = Retrofit.Builder().baseUrl(server.url("/rest/")).addConverterFactory(GsonConverterFactory.create()).build()
      val manager = mockk<ApiSessionManager> {
        every { currentSession() } returns session
        every { canUseRest() } returns true
      }
      val rest = ClassevivaRestClient(
        Json, retrofit.create(ClassevivaApiService::class.java), retrofit.create(ClassevivaAuthService::class.java), manager,
      )
      val coordinator = buildCoordinator(restClient = rest)

      server.enqueue(MockResponse().setBody("{}"))
      assertEquals(listOf(GradesSection), coordinator.refreshSections(force = true, sections = setOf(GradesSection)).failedSections)
      assertEquals(saved, cache.getValue(key).payload)
      coVerify(exactly = 0) { gradeDao.replaceByYear(any(), any(), any()) }

      server.enqueue(MockResponse().setBody("""{"grades":[]}"""))
      assertEquals(emptyList<String>(), coordinator.refreshSections(force = true, sections = setOf(GradesSection)).failedSections)
      coVerify(exactly = 1) { gradeDao.replaceByYear(session.studentId, currentYear.id, emptyList()) }
    } finally {
      server.shutdown()
    }
  }

  @Test
  fun refreshSections_unrecognizedAnswerIsNotAFixedErrorWhereNothingWasEverSaved() = runTest {
    val cache = homeworkTestCache()
    val neverUsed = yearScopedCacheKey(session.studentId, NotesSection, currentYear)
    cache[neverUsed] = SnapshotCacheEntity(neverUsed, "[]", 1L)
    stubUnrecognizedAnswers()
    coEvery { portalClient.getHomeworksIndex(any()) } throws ClassevivaUnrecognizedPayloadException()
    coEvery { restClient.getHomeworksIndex() } throws ClassevivaUnrecognizedPayloadException()

    val status = buildCoordinator().refreshSections(force = true, sections = sectionsFromAnArray + HomeworkSection)

    assertEquals(emptyList<String>(), status.failedSections)
    assertEquals(SyncState.IDLE, status.state)
    assertEquals(null, status.lastSuccessfulSyncEpochMillis)
    assertTrue(metadataRows.values.none { it.lastSuccessAtEpochMillis != null })
    // Non si salva niente: una lista vuota inventata farebbe sembrare nuovi tutti i voti della prima risposta buona.
    val saved = sectionsFromAnArray.filter { yearScopedCacheKey(session.studentId, it, currentYear) in cache }
    assertEquals(listOf(NotesSection), saved)
    assertTrue(dedicatedCacheKey() !in cache)
    coVerify(exactly = 0) { gradeDao.replaceByYear(any(), any(), any()) }
    coVerify(exactly = 0) { agendaDao.replaceByYear(any(), any(), any()) }
    // Agenda e Compiti leggono la stessa risposta: la richiesta resta una.
    coVerify(exactly = 1) { restClient.getAgenda(any(), any()) }
  }

  @Test
  fun archivedPeriodsKeepTheOctoberGradeAndTheirLastSuccess() = runTest {
    val past = SchoolYearRef(2024, 2025)
    val first = Period("Q1", 1, "Primo quadrimestre", "Primo", false, "2024-09-10", "2025-01-31")
    val grade = Grade("1", "Arte", "8", 8.0, date = "2024-10-10", type = "Orale")
    val cache = homeworkTestCache()
    val key = yearScopedCacheKey(session.studentId, PeriodsSection, past)
    val saved = SnapshotCacheEntity(key, Json.encodeToString(listOf(first)), 1L)
    cache[key] = saved
    val metadataKey = Triple(session.studentId, past.id, PeriodsSection)
    metadataRows[metadataKey] = SyncMetadataEntity(session.studentId, past.id, PeriodsSection, 2L, 1L, null)
    coEvery { restClient.getPeriods() } returns listOf(first.copy(startDate = "2025-09-10", endDate = "2026-01-31"))
    val coordinator = buildCoordinator(selectedYears = flowOf(past))

    val status = coordinator.refreshSections(force = true, sections = setOf(GradesSection, PeriodsSection))

    val periods = Json.decodeFromString<List<Period>>(cache.getValue(key).payload)
    assertEquals(8.0, overallGradeAverage(filterGradesByPeriod(listOf(grade), periods, "Q1")))
    assertEquals(saved, cache[key])
    coVerify(exactly = 0) { restClient.getPeriods() }
    assertEquals(null, status.lastSuccessfulSyncEpochMillis)
    assertTrue(status.message.orEmpty().contains("periodi"))
    assertEquals(1L, metadataRows.getValue(metadataKey).lastSuccessAtEpochMillis)
    assertFalse(cache.containsKey(fullRefreshFreshnessCacheKey(session.studentId, PeriodsSection, past)))
  }

  /** Voti e Libri di un anno passato il registro non li pubblica: aprirli non li aggiorna, e «adesso» non e' vero. */
  @Test
  fun refreshSections_aPastYearIsNotUpdatedByAskingForWhatTheRegisterDoesNotPublish() = runTest {
    stubLog()
    val past = SchoolYearRef(2024, 2025)
    val key = Triple(session.studentId, past.id, GradesSection)
    metadataRows[key] = SyncMetadataEntity(session.studentId, past.id, GradesSection, 2L, 1L, null)
    val coordinator = buildCoordinator(selectedYears = flowOf(past))

    val status = coordinator.refreshSections(force = true, sections = setOf(GradesSection))

    assertEquals(SyncState.IDLE, status.state)
    assertEquals(null, coordinator.syncStatus.value.lastSuccessfulSyncEpochMillis)
    assertEquals(1L, metadataRows.getValue(key).lastSuccessAtEpochMillis)
    assertEquals(null, metadataRows.getValue(key).lastError)

    coEvery { restClient.getNotes() } returns emptyList()
    coordinator.refreshSections(force = true, sections = setOf(GradesSection, NotesSection))
    assertTrue(coordinator.syncStatus.value.lastSuccessfulSyncEpochMillis != null)
    assertEquals(1L, metadataRows.getValue(key).lastSuccessAtEpochMillis)
  }

  /** Il portale risponde qualcosa che non si capisce: resta la strada REST, che per qualcuno e' l'unica che va. */
  @Test
  fun refreshHomeworks_anAnswerThatIsNotUnderstoodDoesNotStopTheNextWay() = runTest {
    homeworkTestCache()
    coEvery { portalClient.getHomeworksIndex(any()) } throws ClassevivaUnrecognizedPayloadException()
    coEvery { restClient.getHomeworksIndex() } returns listOf(dedicatedHomework())
    coEvery { restClient.getAgenda(any(), any()) } returns emptyList()

    val coordinator = buildCoordinator()
    assertTrue(coordinator.refreshHomeworks(force = true).isEmpty())
    coVerify(exactly = 0) { restClient.getHomeworksIndex() }
    assertEquals(listOf("hw-1"), coordinator.refreshHomeworks(force = true).map { it.id })
    coVerify(exactly = 1) { portalClient.getHomeworksIndex(any()) }
    coVerify(exactly = 1) { restClient.getHomeworksIndex() }
  }

  /** Al giro dopo una risposta non capita si prova `w1` al posto del portale: una volta, anche se risponde una lista vuota. */
  @Test fun anEmptyListFromTheOtherWayDoesNotShutThePortalOut() = runTest {
    homeworkTestCache()
    coEvery { portalClient.getHomeworksIndex(any()) } throws ClassevivaUnrecognizedPayloadException()
    coEvery { restClient.getHomeworksIndex() } returns emptyList()
    coEvery { restClient.getAgenda(any(), any()) } returns emptyList()
    val coordinator = buildCoordinator()
    coordinator.refreshHomeworks(force = true)
    coEvery { portalClient.getHomeworksIndex(any()) } returns listOf(dedicatedHomework())

    assertTrue(coordinator.refreshHomeworks(force = true).isEmpty())
    assertEquals(listOf("hw-1"), coordinator.refreshHomeworks(force = true).map { it.id })
    coVerify(exactly = 1) { restClient.getHomeworksIndex() }
  }

  /** Al giro dopo una risposta non capita anche `w1` puo' non rispondere: e' un guasto, e la sezione non risulta letta. */
  @Test fun aFailureOfTheOtherWayIsToldAndIsNotAnUpdate() = runTest {
    val cache = homeworkTestCache()
    cache.putJson(dedicatedCacheKey(), emptyList())
    coEvery { portalClient.getHomeworksIndex(any()) } throws ClassevivaUnrecognizedPayloadException()
    coEvery { restClient.getHomeworksIndex() } throws ClassevivaNetworkException("Nessuna connessione a Internet.")
    coEvery { restClient.getAgenda(any(), any()) } returns emptyList()
    val coordinator = buildCoordinator()
    coordinator.refreshSections(force = true, sections = setOf(HomeworkSection))
    val key = Triple(session.studentId, currentYear.id, HomeworkSection)
    val before = metadataRows.getValue(key).lastSuccessAtEpochMillis

    val status = coordinator.refreshSections(force = true, sections = setOf(HomeworkSection))

    assertEquals(listOf(HomeworkSection), status.failedSections)
    assertEquals(before, metadataRows.getValue(key).lastSuccessAtEpochMillis)
    coVerify(exactly = 1) { restClient.getHomeworksIndex() }
    coVerify(exactly = 0) { restClient.getHomeworks() }
  }

  /** Risposta non capita, poi un guasto, poi l'app riaperta: il guasto vale di piu', la pagina riprova subito. */
  @Test fun aFailureAfterAnUnknownAnswerIsAskedAgain() = runTest {
    homeworkTestCache()
    coEvery { restClient.getNotes() } throws ClassevivaUnrecognizedPayloadException()
    buildCoordinator().refreshSections(force = true, sections = setOf(NotesSection))
    // Da sola la risposta non capita aspetta cinque minuti.
    buildCoordinator().refreshSections(force = false, sections = setOf(NotesSection))
    coVerify(exactly = 1) { restClient.getNotes() }

    coEvery { restClient.getNotes() } throws ClassevivaNetworkException("Nessuna connessione a Internet.")
    buildCoordinator().refreshSections(force = true, sections = setOf(NotesSection))
    buildCoordinator().refreshSections(force = false, sections = setOf(NotesSection))
    coVerify(exactly = 3) { restClient.getNotes() }
  }

  /** Tutte le fonti in errore di rete: e' un guasto, non una risposta che non si capisce. */
  @Test fun aRealFailureOfHomeworkIsNotAlsoAnUnknownAnswer() = runTest {
    val cache = homeworkTestCache()
    val offline = ClassevivaNetworkException("Nessuna connessione a Internet.")
    coEvery { portalClient.getHomeworksIndex(any()) } throws offline
    coEvery { restClient.getHomeworksIndex() } throws offline
    coEvery { restClient.getHomeworks() } throws offline
    coEvery { restClient.getAgenda(any(), any()) } throws offline

    val status = buildCoordinator().refreshSections(force = true, sections = setOf(HomeworkSection))

    assertEquals(listOf(HomeworkSection), status.failedSections)
    assertTrue(status.message.orEmpty(), "Dati non verificati" !in status.message.orEmpty())
    assertTrue(cache.values.none { it.payload == "unknown" })
  }

  @Test fun cancelledAgendaDoesNotRepeatTheDedicatedRequestDuringTheFastPause() = runTest {
    homeworkTestCache()
    coEvery { restClient.getHomeworksSection() } returns listOf(dedicatedHomework())
    coEvery { restClient.getAgenda(any(), any()) } throws CancellationException("pagina chiusa")
    val coordinator = buildCoordinator()
    val cancelled = runCatching { coordinator.refreshHomeworks(force = true) }.exceptionOrNull()
    assertTrue(cancelled is CancellationException)
    coEvery { restClient.getAgenda(any(), any()) } returns emptyList()
    coordinator.refreshCurrentSchoolYearForNotifications(
      force = true, sections = setOf(HomeworkSection), mode = BackgroundSyncMode.FAST,
    )
    coVerify(exactly = 1) { restClient.getHomeworksSection() }
  }

  @Test fun anUnknownFirstRestIndexDoesNotRepeatV1OrBypassTheTwentyMinuteWait() = runTest {
    homeworkTestCache()
    coEvery { portalClient.getHomeworksIndex(any()) } throws ClassevivaNetworkException("Portale non disponibile")
    coEvery { restClient.getHomeworksIndex() } throws ClassevivaUnrecognizedPayloadException()
    coEvery { restClient.getHomeworks() } throws ClassevivaNetworkException("v1 non disponibile")
    coEvery { restClient.getAgenda(any(), any()) } returns emptyList()
    val coordinator = buildCoordinator()
    repeat(2) {
      coordinator.refreshCurrentSchoolYearForNotifications(
        force = true, sections = setOf(HomeworkSection), mode = BackgroundSyncMode.FAST,
      )
    }
    coVerify(exactly = 1) { restClient.getHomeworksSection() }
    coVerify(exactly = 1) { portalClient.getHomeworksIndex(any()) }
    coVerify(exactly = 1) { restClient.getHomeworksIndex() }
    coVerify(exactly = 0) { restClient.getHomeworks() }
  }

  @Test
  fun refreshSections_emptyListUnderTheRightKeyStillEmptiesTheSection() = runTest {
    val cache = homeworkTestCache()
    val key = yearScopedCacheKey(session.studentId, NotesSection, currentYear)
    cache[key] = SnapshotCacheEntity(key, """[{"id":"saved"}]""", 1L)
    coEvery { restClient.getNotes() } returns emptyList()

    val status = buildCoordinator().refreshSections(force = true, sections = setOf(NotesSection))

    assertEquals(emptyList<String>(), status.failedSections)
    assertEquals("[]", cache.getValue(key).payload)
  }

  /** Chi aggiorna da una versione molto vecchia ha la cache vuota e i voti solo nella tabella: contano come salvati. */
  @Test
  fun refreshGrades_unrecognizedAnswerKeepsGradesFoundOnlyInTheTable() = runTest {
    homeworkTestCache()
    stubUnrecognizedAnswers()
    coEvery { gradeDao.getByYearOnce(session.studentId, currentYear.id) } returns
      listOf(gradeEntity("g1", "Matematica", "8", 8.0, "2025-11-07", "Scritto"))

    val status = buildCoordinator().refreshSections(force = true, sections = setOf(GradesSection))

    assertEquals(listOf(GradesSection), status.failedSections)
    coVerify(exactly = 0) { gradeDao.replaceByYear(any(), any(), any()) }
  }

  @Test
  fun refreshHomeworks_unrecognizedAnswerKeepsSavedHomeworkAndIsSilentWhereTheSectionIsUnused() = runTest {
    val cache = homeworkTestCache()
    val unrecognized = ClassevivaUnrecognizedPayloadException()
    coEvery { portalClient.getHomeworksIndex(any()) } throws unrecognized
    coEvery { restClient.getHomeworksIndex() } throws unrecognized
    coEvery { restClient.getHomeworks() } throws unrecognized
    coEvery { restClient.getAgenda(any(), any()) } returns emptyList()

    cache.putJson(dedicatedCacheKey(), emptyList())
    assertEquals(emptyList<String>(), buildCoordinator().refreshSections(force = true, sections = setOf(HomeworkSection)).failedSections)

    cache.putJson(dedicatedCacheKey(), listOf(dedicatedHomework()))
    assertEquals(listOf(HomeworkSection), buildCoordinator().refreshSections(force = true, sections = setOf(HomeworkSection)).failedSections)
    assertEquals(listOf("hw-1"), Json.decodeFromString<List<Homework>>(cache.getValue(dedicatedCacheKey()).payload).map { it.id })
  }

  private fun homeworkTestCache(): MutableMap<String, SnapshotCacheEntity> {
    mockkStatic(Log::class)
    every { Log.i(any(), any()) } returns 0
    val cache = mutableMapOf<String, SnapshotCacheEntity>()
    coEvery { snapshotCacheDao.upsert(any()) } answers {
      (invocation.args[0] as SnapshotCacheEntity).also { cache[it.cacheKey] = it }
    }
    coEvery { snapshotCacheDao.getByKey(any()) } answers { cache[invocation.args[0] as String] }
    return cache
  }

  private fun dedicatedCacheKey(): String = yearScopedCacheKey(session.studentId, "homeworks_dedicated", currentYear)

  private fun MutableMap<String, SnapshotCacheEntity>.putJson(key: String, value: List<Homework>) {
    put(key, SnapshotCacheEntity(cacheKey = key, payload = Json.encodeToString(value), updatedAtEpochMillis = 1L))
  }

  private fun dedicatedHomework(description: String = "Pag 1371 es 282, 283, 311") = Homework(
    id = "hw-1",
    subject = "MATEMATICA",
    description = description,
    dueDate = "2026-05-07",
    teacher = "BIANCHI ANNA",
    source = HomeworkSource.DEDICATED,
  )

  private fun agendaHomework(id: String, title: String, subject: String? = "FILOSOFIA") = AgendaItem(
    id = id,
    title = title,
    subtitle = subject.orEmpty(),
    date = "2026-05-07",
    subject = subject,
    category = AgendaCategory.HOMEWORK,
  )

  @Test
  fun refreshAll_recordsPreviousGradeVersionWhenExistingGradeChanges() = runTest {
    mockkStatic(Log::class)
    every { Log.i(any(), any()) } returns 0
    every { Log.e(any(), any()) } returns 0
    coEvery { gradeDao.getByYearOnce(session.studentId, currentYear.id) } returns listOf(
      GradeEntity(
        id = "g1",
        studentId = session.studentId,
        schoolYearId = currentYear.id,
        subject = "Matematica",
        valueLabel = "7",
        numericValue = 7.0,
        description = "Prima versione",
        date = "2026-03-20",
        type = "Scritto",
        weight = 1.0,
        notes = null,
        period = null,
        periodCode = null,
        teacher = "Prof Rossi",
        color = null,
      ),
    )
    coEvery { agendaDao.getByYearOnce(session.studentId, currentYear.id) } returns emptyList()
    coEvery { restClient.getProfile() } returns session.profile
    coEvery { restClient.getGrades() } returns listOf(
      Grade(
        id = "g1",
        subject = "Matematica",
        valueLabel = "8",
        numericValue = 8.0,
        description = "Versione corretta",
        date = "2026-03-20",
        type = "Scritto",
        weight = 1.0,
        teacher = "Prof Rossi",
      ),
    )
    coEvery { restClient.getPeriods() } returns emptyList()
    coEvery { restClient.getSubjects() } returns emptyList()
    coEvery { restClient.getLessons(any(), any()) } returns emptyList()
    coEvery { restClient.getHomeworks() } returns emptyList()
    coEvery { restClient.getAgenda(any(), any()) } returns emptyList()
    coEvery { restClient.getAbsences(any(), any(), any()) } returns emptyList()
    coEvery { restClient.getCommunications() } returns emptyList()
    coEvery { restClient.getNotes() } returns emptyList()
    coEvery { restClient.getMaterials() } returns emptyList()
    coEvery { restClient.getDocuments() } returns emptyList()
    coEvery { restClient.getSchoolbooks() } returns emptyList()
    val coordinator = buildCoordinator()

    coordinator.refreshAll(force = true)

    coVerify {
      changeHistoryDao.upsertAll(
        match { entries ->
          val version = Json.decodeFromString<GradeVersion>(entries.single().payload)
          entries.single().itemKind == "grade" &&
            entries.single().itemId == "g1" &&
            version.valueLabel == "7" &&
            version.description == "Prima versione"
        },
      )
    }
  }

  @Test
  fun refreshAll_preservesLocalGradeIdWhenRemoteIdChangesAndContentChanges() = runTest {
    stubLog()
    coEvery { gradeDao.getByYearOnce(session.studentId, currentYear.id) } returns listOf(
      gradeEntity(
        id = "local-g1",
        subject = "Matematica",
        valueLabel = "7",
        numericValue = 7.0,
        description = "Prima versione",
        date = "2026-03-20",
        type = "Scritto",
      ),
    )
    coEvery { agendaDao.getByYearOnce(session.studentId, currentYear.id) } returns emptyList()
    stubFullRefresh(
      grades = listOf(
        Grade(
          id = "remote-g1-new",
          subject = "Matematica",
          valueLabel = "8",
          numericValue = 8.0,
          description = "Versione corretta",
          date = "2026-03-20",
          type = "Scritto",
        ),
      ),
    )
    val coordinator = buildCoordinator()

    coordinator.refreshAll(force = true)

    coVerify {
      gradeDao.replaceByYear(any(), any(),
        match { entities ->
          entities.single().id == "local-g1" &&
            entities.single().valueLabel == "8"
        },
      )
    }
    coVerify {
      changeHistoryDao.upsertAll(
        match { entries ->
          val version = Json.decodeFromString<GradeVersion>(entries.single().payload)
          entries.single().itemKind == "grade" &&
            entries.single().itemId == "local-g1" &&
            version.valueLabel == "7" &&
            version.description == "Prima versione"
        },
      )
    }
  }

  @Test
  fun refreshAll_ignoresDerivedGradeChangesWhenCoreContentIsSame() = runTest {
    stubLog()
    coEvery { gradeDao.getByYearOnce(session.studentId, currentYear.id) } returns listOf(
      gradeEntity(
        id = "g1",
        subject = "Matematica",
        valueLabel = "7",
        numericValue = 7.0,
        description = "Versione",
        date = "2026-03-20",
        type = "Scritto",
        teacher = null,
        color = null,
      ),
    )
    coEvery { agendaDao.getByYearOnce(session.studentId, currentYear.id) } returns emptyList()
    stubFullRefresh(
      grades = listOf(
        Grade(
          id = "g1",
          subject = "Matematica",
          valueLabel = "7",
          numericValue = 7.0,
          description = "Versione",
          date = "2026-03-20",
          type = "Scritto",
          teacher = "Prof Rossi",
          color = "#FF0000",
        ),
      ),
    )
    val coordinator = buildCoordinator()

    coordinator.refreshAll(force = true)

    coVerify(exactly = 0) { changeHistoryDao.upsertAll(any()) }
  }

  @Test
  fun refreshAll_ignoresGradeParserBaselineChangesAfterAppUpdate() = runTest {
    stubLog()
    coEvery { gradeDao.getByYearOnce(session.studentId, currentYear.id) } returns listOf(
      gradeEntity(
        id = "g1",
        subject = "Matematica",
        valueLabel = "7.00",
        numericValue = 7.0,
        description = "Interrogazione",
        date = "2026-03-20",
        type = "Valutazione",
        weight = null,
        notes = null,
        period = null,
        periodCode = null,
      ),
    )
    coEvery { agendaDao.getByYearOnce(session.studentId, currentYear.id) } returns emptyList()
    stubFullRefresh(
      grades = listOf(
        Grade(
          id = "g1",
          subject = "matematica",
          valueLabel = "7",
          numericValue = 7.0,
          description = "Interrogazione",
          date = "2026-03-20",
          type = "Orale",
          weight = 1.0,
          period = "Primo trimestre",
          periodCode = "P1",
          teacher = "Prof Rossi",
          color = "#FF0000",
        ),
      ),
    )
    val coordinator = buildCoordinator()

    coordinator.refreshAll(force = true)

    coVerify(exactly = 0) { changeHistoryDao.upsertAll(any()) }
  }

  @Test
  fun twoDifferentFallbackKeysCannotGiveAwayTheSameExamTwice() = runTest {
    stubLog()
    val day = "2026-04-10"
    val exam = AgendaCategory.ASSESSMENT
    val initial = agendaEntity("A", "Storia", day, exam, time = "09:00", subject = "Storia")
    coEvery { agendaDao.getByYearOnce(session.studentId, currentYear.id) } returns listOf(initial)
    coEvery { snapshotCacheDao.getByKey(any()) } returns null
    val history = AgendaItem("B", "Storia", "", day, time = "10:00", subject = "Storia", category = exam)
    val physics = history.copy(id = "C", title = "Fisica", time = "09:00", subject = "Fisica")
    val coordinator = buildCoordinator()
    for (incoming in listOf(listOf(history, physics), listOf(physics, history))) {
      coEvery { restClient.getAgenda(any(), any()) } returns incoming
      assertTrue(coordinator.refreshSections(true, setOf(AgendaSection)).failedSections.isEmpty())
    }
    coVerify(exactly = 2) {
      agendaDao.replaceByYear(session.studentId, currentYear.id, match { rows ->
        rows.associate { it.id to it.title } == mapOf("A" to "Storia", "C" to "Fisica")
      })
    }
    coVerify(exactly = 0) { agendaDao.deleteCategoryOverride(any(), any(), any()) }
  }

  @Test
  fun movingAnExamCannotTakeTheIdOfItsReplacementWithIt() = runTest {
    stubLog()
    val day = "2026-04-10"
    val initial = agendaEntity("A", "Storia", day, AgendaCategory.ASSESSMENT, subject = "Storia")
    coEvery { agendaDao.getByYearOnce(session.studentId, currentYear.id) } returns listOf(initial)
    coEvery { snapshotCacheDao.getByKey(any()) } returns null
    val moved = AgendaItem("A", "Storia", "", "2026-05-07", subject = "Storia", category = AgendaCategory.ASSESSMENT)
    val next = AgendaItem("B", "Fisica", "", day, subject = "Fisica", category = AgendaCategory.ASSESSMENT)
    val coordinator = buildCoordinator()
    for (incoming in listOf(listOf(moved, next), listOf(next, moved))) {
      coEvery { restClient.getAgenda(any(), any()) } returns incoming
      coordinator.refreshSections(force = true, sections = setOf(AgendaSection))
    }
    coVerify(exactly = 2) {
      agendaDao.replaceByYear(session.studentId, currentYear.id, match { rows ->
        rows.associate { it.id to it.title } == mapOf("A" to "Storia", "B" to "Fisica")
      })
    }
  }

  @Test
  fun refreshAll_recordsAgendaHistoryWithStableLocalIdWhenRemoteIdChanges() = runTest {
    stubLog()
    coEvery { gradeDao.getByYearOnce(session.studentId, currentYear.id) } returns emptyList()
    coEvery { agendaDao.getByYearOnce(session.studentId, currentYear.id) } returns listOf(
      agendaEntity(
        id = "local-a1",
        title = "Verifica capitolo 1",
        date = "2026-04-10",
        detail = "Ripassare capitolo 1",
        subject = "Storia",
        category = AgendaCategory.ASSESSMENT,
      ),
    )
    stubFullRefresh(
      agenda = listOf(
        AgendaItem(
          id = "remote-a1-new",
          title = "Verifica capitoli 1-2",
          subtitle = "Storia",
          date = "2026-04-10",
          detail = "Ripassare capitoli 1 e 2",
          subject = "Storia",
          category = AgendaCategory.ASSESSMENT,
        ),
      ),
    )
    val coordinator = buildCoordinator()

    coordinator.refreshAll(force = true)

    coVerify {
      agendaDao.replaceByYear(any(), any(),
        match { entities ->
          entities.single().id == "local-a1" &&
            entities.single().title == "Verifica capitoli 1-2"
        },
      )
    }
    coVerify {
      changeHistoryDao.upsertAll(
        match { entries ->
          val version = Json.decodeFromString<AgendaItemVersion>(entries.single().payload)
          entries.single().itemKind == "agenda" &&
            entries.single().itemId == "local-a1" &&
            version.title == "Verifica capitolo 1" &&
            version.detail == "Ripassare capitolo 1"
        },
      )
    }
  }

  @Test
  fun refreshAll_recordsAgendaHistoryWhenTeacherAddsTextAfterBaseline() = runTest {
    stubLog()
    coEvery { gradeDao.getByYearOnce(session.studentId, currentYear.id) } returns emptyList()
    coEvery { agendaDao.getByYearOnce(session.studentId, currentYear.id) } returns listOf(
      agendaEntity(
        id = "a1",
        title = "Verifica",
        subtitle = "Storia",
        date = "2026-04-10",
        detail = null,
        subject = "Storia",
        category = AgendaCategory.ASSESSMENT,
        firstSeenAtMs = 1_000L,
      ),
    )
    stubFullRefresh(
      agenda = listOf(
        AgendaItem(
          id = "a1",
          title = "Verifica",
          subtitle = "Storia",
          date = "2026-04-10",
          detail = "Ripassare capitolo 1",
          subject = "Storia",
          category = AgendaCategory.ASSESSMENT,
        ),
      ),
    )
    val coordinator = buildCoordinator()

    coordinator.refreshAll(force = true)

    coVerify {
      changeHistoryDao.upsertAll(
        match { entries ->
          val version = Json.decodeFromString<AgendaItemVersion>(entries.single().payload)
          entries.single().itemKind == "agenda" &&
            entries.single().itemId == "a1" &&
            version.detail == null
        },
      )
    }
  }

  @Test
  fun refreshAll_matchesAgendaByDateCategoryAndTimeWhenSubjectIsMissing() = runTest {
    stubLog()
    coEvery { gradeDao.getByYearOnce(session.studentId, currentYear.id) } returns emptyList()
    coEvery { agendaDao.getByYearOnce(session.studentId, currentYear.id) } returns listOf(
      agendaEntity(
        id = "local-a1",
        title = "Verifica capitolo 1",
        subtitle = "",
        date = "2026-04-10",
        time = "10:00",
        detail = "Ripassare capitolo 1",
        subject = null,
        category = AgendaCategory.ASSESSMENT,
      ),
    )
    stubFullRefresh(
      agenda = listOf(
        AgendaItem(
          id = "remote-a1-new",
          title = "Verifica capitoli 1-2",
          subtitle = "",
          date = "2026-04-10",
          time = "10:00",
          detail = "Ripassare capitoli 1 e 2",
          subject = null,
          category = AgendaCategory.ASSESSMENT,
        ),
      ),
    )
    val coordinator = buildCoordinator()

    coordinator.refreshAll(force = true)

    coVerify {
      agendaDao.replaceByYear(any(), any(),
        match { entities ->
          entities.single().id == "local-a1" &&
            entities.single().title == "Verifica capitoli 1-2"
        },
      )
    }
    coVerify {
      changeHistoryDao.upsertAll(
        match { entries ->
          val version = Json.decodeFromString<AgendaItemVersion>(entries.single().payload)
          entries.single().itemKind == "agenda" &&
            entries.single().itemId == "local-a1" &&
            version.title == "Verifica capitolo 1"
        },
      )
    }
  }

  @Test
  fun refreshAll_doesNotUseSemanticMatchWhenGradeIdentityIsAmbiguous() = runTest {
    stubLog()
    coEvery { gradeDao.getByYearOnce(session.studentId, currentYear.id) } returns listOf(
      gradeEntity(id = "g1", subject = "Matematica", valueLabel = "7", numericValue = 7.0, date = "2026-03-20", type = "Scritto"),
      gradeEntity(id = "g2", subject = "Matematica", valueLabel = "8", numericValue = 8.0, date = "2026-03-20", type = "Scritto"),
    )
    coEvery { agendaDao.getByYearOnce(session.studentId, currentYear.id) } returns emptyList()
    stubFullRefresh(
      grades = listOf(
        Grade(
          id = "remote-ambiguous",
          subject = "Matematica",
          valueLabel = "9",
          numericValue = 9.0,
          date = "2026-03-20",
          type = "Scritto",
        ),
      ),
    )
    val coordinator = buildCoordinator()

    coordinator.refreshAll(force = true)

    coVerify {
      gradeDao.replaceByYear(any(), any(),
        match { entities ->
          entities.single().id == "remote-ambiguous"
        },
      )
    }
    coVerify(exactly = 0) { changeHistoryDao.upsertAll(any()) }
  }

  @Test
  fun refreshAll_keepsDistinctLocalIdsForDuplicateGradesWithoutRemoteIds() = runTest {
    stubLog()
    coEvery { gradeDao.getByYearOnce(session.studentId, currentYear.id) } returns listOf(
      gradeEntity(
        id = "local-existing",
        subject = "Matematica",
        valueLabel = "7",
        numericValue = 7.0,
        date = "2026-03-20",
        type = "Scritto",
      ),
    )
    coEvery { agendaDao.getByYearOnce(session.studentId, currentYear.id) } returns emptyList()
    stubFullRefresh(
      grades = listOf(
        Grade(
          id = "",
          subject = "Matematica",
          valueLabel = "7",
          numericValue = 7.0,
          date = "2026-03-20",
          type = "Scritto",
        ),
        Grade(
          id = "",
          subject = "Matematica",
          valueLabel = "8",
          numericValue = 8.0,
          date = "2026-03-20",
          type = "Scritto",
        ),
      ),
    )
    val coordinator = buildCoordinator()

    coordinator.refreshAll(force = true)

    coVerify {
      gradeDao.replaceByYear(any(), any(),
        match { entities ->
          entities.size == 2 &&
            entities.map { it.id }.distinct().size == 2 &&
            entities.any { it.id == "local-existing" && it.valueLabel == "7" } &&
            entities.any { it.id != "local-existing" && it.valueLabel == "8" }
        },
      )
    }
  }

  @Test
  fun refreshAll_gradesWithoutRemoteIdKeepTheirIdWhenTheLabelBecomesTheTeachersOne() = runTest {
    stubLog()
    // Due voti dello stesso giorno, salvati dalla 7.17.1 col decimale come etichetta.
    coEvery { gradeDao.getByYearOnce(session.studentId, currentYear.id) } returns listOf(
      gradeEntity(id = "local-a", subject = "Matematica", valueLabel = "7.75", numericValue = 7.75, date = "2026-03-20", type = "Scritto"),
      gradeEntity(id = "local-b", subject = "Matematica", valueLabel = "8.5", numericValue = 8.5, date = "2026-03-20", type = "Scritto"),
    )
    coEvery { agendaDao.getByYearOnce(session.studentId, currentYear.id) } returns emptyList()
    stubFullRefresh(
      grades = listOf(
        Grade(id = "", subject = "Matematica", valueLabel = "8-", numericValue = 7.75, date = "2026-03-20", type = "Scritto"),
        Grade(id = "", subject = "Matematica", valueLabel = "8½", numericValue = 8.5, date = "2026-03-20", type = "Scritto"),
      ),
    )

    buildCoordinator().refreshAll(force = true)

    coVerify {
      gradeDao.replaceByYear(any(), any(),
        match { entities -> entities.map { it.id to it.valueLabel } == listOf("local-a" to "8-", "local-b" to "8½") },
      )
    }
    coVerify(exactly = 0) { changeHistoryDao.upsertAll(any()) }
  }

  @Test
  fun refreshSections_schoolYearNotStartedFallsBackOnceAndNeverWalksTheArchive() = runTest {
    stubLog()
    val requested = SchoolYearRef(2026, 2027)
    val fallback = currentYear
    val selectedYears = MutableStateFlow(requested)
    val event = SchoolYearFallbackEvent(
      id = "fallback-1",
      requested = requested,
      selected = fallback,
    )
    coEvery { schoolYearStore.selectAutomaticFallback(requested) } coAnswers {
      selectedYears.value = fallback
      event
    }
    coEvery { schoolYearStore.selectAutomaticFallback(fallback) } returns null
    var gradeFetches = 0
    coEvery { restClient.getGrades() } answers {
      when (gradeFetches++) {
        0, 2 -> throw ClassevivaSchoolYearNotStartedException("Anno non aperto")
        else -> emptyList()
      }
    }
    val coordinator = buildCoordinator(selectedYears = selectedYears)

    coordinator.refreshSections(force = true, sections = setOf(GradesSection))
    assertEquals(fallback, selectedYears.value)

    coordinator.refreshSections(force = true, sections = setOf(GradesSection))

    assertEquals(fallback, selectedYears.value)
    assertEquals(3, gradeFetches)
    coVerify(exactly = 1) { schoolYearStore.selectAutomaticFallback(requested) }
    coVerify(exactly = 1) { schoolYearStore.selectAutomaticFallback(fallback) }
    coVerify(exactly = 0) { schoolYearStore.selectSchoolYear(any()) }
  }

  @Test
  fun refreshCurrentSchoolYearForNotifications_neverMutatesSelectionOnTyped422() = runTest {
    stubLog()
    coEvery { restClient.getGrades() } throws
      ClassevivaSchoolYearNotStartedException("Anno non aperto")
    val coordinator = buildCoordinator()

    coordinator.refreshCurrentSchoolYearForNotifications(
      force = true,
      sections = setOf(GradesSection),
      mode = BackgroundSyncMode.FAST,
    )

    coVerify(exactly = 0) { schoolYearStore.selectAutomaticFallback(any()) }
    coVerify(exactly = 0) { schoolYearStore.selectSchoolYear(any()) }
  }

  @Test
  fun refreshCurrentSchoolYearMaintenance_neverMutatesSelectionOnTyped422() = runTest {
    stubLog()
    stubFullRefresh()
    coEvery { restClient.getGrades() } throws
      ClassevivaSchoolYearNotStartedException("Anno non aperto")
    val coordinator = buildCoordinator()

    coordinator.refreshCurrentSchoolYearMaintenance(force = true)

    coVerify(exactly = 0) { schoolYearStore.selectAutomaticFallback(any()) }
    coVerify(exactly = 0) { schoolYearStore.selectSchoolYear(any()) }
  }

  @Test
  fun refreshCurrentSchoolYearForNotifications_fastSyncSkipsMaintenanceSectionsAndReusesAgendaFetch() = runTest {
    stubLog()
    coEvery { snapshotCacheDao.getByKey(any()) } returns null
    coEvery { restClient.getHomeworks() } returns emptyList()
    coEvery { restClient.getAgenda(any(), any()) } returns listOf(
      AgendaItem(
        id = "a1",
        title = "Verifica",
        subtitle = "Matematica",
        date = "2026-06-05",
        subject = "Matematica",
        category = AgendaCategory.ASSESSMENT,
      ),
    )
    coEvery { agendaDao.getByYearOnce(session.studentId, currentYear.id) } returns emptyList()
    val coordinator = buildCoordinator()

    coordinator.refreshCurrentSchoolYearForNotifications(
      force = true,
      sections = setOf(HomeworkSection, AgendaSection),
      mode = BackgroundSyncMode.FAST,
    )

    coVerify(exactly = 1) { restClient.getAgenda(any(), any()) }
    coVerify(exactly = 0) { restClient.getProfile() }
    coVerify(exactly = 0) { restClient.getMaterials() }
    coVerify(exactly = 0) { restClient.getDocuments() }
    coVerify(exactly = 0) { restClient.getSchoolbooks() }
    verify(exactly = 0) { predictiveTimetableUseCase.generateTimetableTemplate(any()) }
  }

  @Test
  fun refreshCurrentSchoolYearForNotifications_partialFastSyncDoesNotPublishGlobalPartialWhenSomeSectionsSucceed() = runTest {
    stubLog()
    coEvery { snapshotCacheDao.getByKey(any()) } returns null
    coEvery { gradeDao.getByYearOnce(session.studentId, currentYear.id) } returns emptyList()
    coEvery { restClient.getGrades() } returns listOf(
      Grade(
        id = "g1",
        subject = "Matematica",
        valueLabel = "8",
        numericValue = 8.0,
        date = "2026-05-12",
        type = "Scritto",
      ),
    )
    coEvery { restClient.getNotes() } throws ClassevivaNetworkException("Endpoint note non disponibile")
    val coordinator = buildCoordinator()

    val status = coordinator.refreshCurrentSchoolYearForNotifications(
      force = true,
      sections = setOf(GradesSection, NotesSection),
      mode = BackgroundSyncMode.FAST,
    )

    assertEquals(SyncState.PARTIAL, status.state)
    assertEquals(listOf(NotesSection), status.failedSections)
    assertEquals(SyncState.IDLE, coordinator.syncStatus.value.state)
    assertEquals(null, coordinator.syncStatus.value.message)
  }

  @Test
  fun refreshSections_automaticPartialDoesNotPublishGlobalPartialWhenSomeSectionsSucceed() = runTest {
    stubLog()
    coEvery { snapshotCacheDao.getByKey(any()) } returns null
    coEvery { gradeDao.getByYearOnce(session.studentId, currentYear.id) } returns emptyList()
    coEvery { restClient.getGrades() } returns listOf(
      Grade(
        id = "g1",
        subject = "Matematica",
        valueLabel = "8",
        numericValue = 8.0,
        date = "2026-05-12",
        type = "Scritto",
      ),
    )
    coEvery { restClient.getNotes() } throws ClassevivaNetworkException("Endpoint note non disponibile")
    val coordinator = buildCoordinator()

    val status = coordinator.refreshSections(
      force = false,
      sections = setOf(GradesSection, NotesSection),
    )

    assertEquals(SyncState.PARTIAL, status.state)
    assertEquals(SyncState.IDLE, coordinator.syncStatus.value.state)
    assertEquals(null, coordinator.syncStatus.value.message)
  }

  @Test
  fun refreshSections_manualPartialPublishesGlobalPartial() = runTest {
    stubLog()
    coEvery { snapshotCacheDao.getByKey(any()) } returns null
    coEvery { gradeDao.getByYearOnce(session.studentId, currentYear.id) } returns emptyList()
    coEvery { restClient.getGrades() } returns listOf(
      Grade(
        id = "g1",
        subject = "Matematica",
        valueLabel = "8",
        numericValue = 8.0,
        date = "2026-05-12",
        type = "Scritto",
      ),
    )
    coEvery { restClient.getNotes() } throws ClassevivaNetworkException("Endpoint note non disponibile")
    val coordinator = buildCoordinator()

    val status = coordinator.refreshSections(
      force = true,
      sections = setOf(GradesSection, NotesSection),
    )

    assertEquals(SyncState.PARTIAL, status.state)
    assertEquals(SyncState.PARTIAL, coordinator.syncStatus.value.state)
    assertEquals(listOf(NotesSection), coordinator.syncStatus.value.failedSections)
  }

  @Test
  fun refreshCurrentSchoolYearMaintenance_partialDoesNotPublishGlobalPartialWhenSomeSectionsSucceed() = runTest {
    stubLog()
    stubFullRefresh()
    coEvery { restClient.getNotes() } throws ClassevivaNetworkException("Note non disponibili")
    val coordinator = buildCoordinator()

    val status = coordinator.refreshCurrentSchoolYearMaintenance(force = true)

    assertEquals(SyncState.PARTIAL, status.state)
    assertEquals(SyncState.IDLE, coordinator.syncStatus.value.state)
    assertEquals(null, coordinator.syncStatus.value.message)
  }

  @Test
  fun refreshCurrentSchoolYearForNotifications_doesNotRewriteUnchangedSnapshotPayload() = runTest {
    stubLog()
    val key = yearScopedCacheKey(session.studentId, NotesSection, currentYear)
    coEvery { snapshotCacheDao.getByKey(key) } returns SnapshotCacheEntity(
      cacheKey = key,
      payload = "[]",
      updatedAtEpochMillis = 123L,
    )
    coEvery { restClient.getNotes() } returns emptyList()
    val coordinator = buildCoordinator()

    coordinator.refreshCurrentSchoolYearForNotifications(
      force = true,
      sections = setOf(NotesSection),
      mode = BackgroundSyncMode.FAST,
    )

    coVerify(exactly = 0) { snapshotCacheDao.upsert(match { it.cacheKey == key }) }
    coVerify(exactly = 1) {
      snapshotCacheDao.upsert(match {
        it.cacheKey == syncStatusCacheKey(session.studentId) && it.payload.toLongOrNull() != null
      })
    }
  }

  @Test
  fun refreshMaterials_replacesTheRoomYearAtomically() = runTest {
    stubLog()
    val material = MaterialItem(
      id = "same-remote-id",
      teacherId = "teacher",
      teacherName = "Docente",
      folderId = "folder",
      folderName = "Cartella",
      title = "Dispensa",
      objectId = "object",
      objectType = "FILE",
      sharedAt = "2026-04-01",
      capabilityState = CapabilityState(),
    )
    coEvery { restClient.getMaterials() } returns listOf(material)
    val coordinator = buildCoordinator()

    coordinator.refreshSections(force = true, sections = setOf(MaterialsSection))

    coVerify(exactly = 1) {
      materialDao.replaceByYear(
        session.studentId,
        currentYear.id,
        match { entities -> entities.single().id == material.id },
      )
    }
  }

  @Test
  fun refreshDocuments_namespacesSameRemoteIdByDocumentKind() = runTest {
    stubLog()
    coEvery { restClient.getDocuments() } returns listOf(
      DocumentItem(id = "same-id", title = "Documento", detail = "Documento"),
      DocumentItem(
        id = "same-id",
        title = "Pagella",
        detail = "Pagella",
        kind = DocumentKind.SCHOOL_REPORT,
        portalViewUrl = "https://web.spaggiari.eu/report/view",
      ),
    )
    val coordinator = buildCoordinator()

    coordinator.refreshSections(force = true, sections = setOf(DocumentsSection))

    coVerify(exactly = 1) {
      documentDao.replaceByYear(
        session.studentId,
        currentYear.id,
        match { entities ->
          entities.map { it.id }.toSet() == setOf("DOCUMENT::same-id", "SCHOOL_REPORT::same-id")
        },
      )
    }
  }

  @Test
  fun refreshSchoolbooks_persistsSectionFailureInsteadOfAnAuthenticEmptyState() = runTest {
    stubLog()
    coEvery { syncMetadataDao.get(session.studentId, currentYear.id, SchoolbooksSection) } returns null
    coEvery { restClient.getSchoolbooks() } throws ClassevivaNetworkException("Libri non disponibili")
    val coordinator = buildCoordinator()

    val status = coordinator.refreshSections(force = true, sections = setOf(SchoolbooksSection))

    assertTrue(SchoolbooksSection in status.failedSections)
    coVerify {
      syncMetadataDao.upsert(match { metadata ->
        metadata.studentId == session.studentId &&
          metadata.schoolYearId == currentYear.id &&
          metadata.section == SchoolbooksSection &&
          metadata.lastError != null
      })
    }
  }

  @Test
  fun refreshMaterials_discardsAccountAResponseAfterSessionChangesToAccountB() = runTest {
    stubLog()
    val fetchStarted = CompletableDeferred<Unit>()
    val releaseFetch = CompletableDeferred<Unit>()
    val material = MaterialItem(
      id = "material-a",
      teacherId = "teacher",
      teacherName = "Docente",
      folderId = "folder",
      folderName = "Cartella",
      title = "Dispensa A",
      objectId = "object-a",
      objectType = "FILE",
      sharedAt = "2026-04-01",
      capabilityState = CapabilityState(),
    )
    coEvery { restClient.getMaterials() } coAnswers {
      fetchStarted.complete(Unit)
      releaseFetch.await()
      listOf(material)
    }
    val coordinator = buildCoordinator()

    val refresh = async {
      coordinator.refreshSections(force = true, sections = setOf(MaterialsSection))
    }
    fetchStarted.await()
    val accountB = session.copy(
      token = "token-b",
      studentId = "99",
      username = "student-b",
      profile = session.profile.copy(id = "99"),
    )
    sessionStore.clear()
    sessionStore.writeSession(accountB)
    coordinator.attachSession(null)
    coordinator.attachSession(accountB)
    releaseFetch.complete(Unit)

    val status = refresh.await()

    assertEquals(SyncState.ERROR, status.state)
    coVerify(exactly = 0) { materialDao.replaceByYear(any(), any(), any()) }
    coVerify(exactly = 0) {
      snapshotCacheDao.upsert(match { it.cacheKey == yearScopedCacheKey("99", MaterialsSection, currentYear) })
    }
    verifyOrder {
      restClient.setSession(session)
      restClient.setSession(null)
      restClient.setSession(accountB)
    }
  }

  @Test
  fun openMaterial_discardsTemporaryAssetWhenLogoutAndAccountSwitchWinTheRace() = runTest {
    val streamStarted = CompletableDeferred<Unit>()
    val releaseStream = CompletableDeferred<Unit>()
    val material = MaterialItem(
      id = "material-a",
      teacherId = "teacher",
      teacherName = "Docente",
      folderId = "folder",
      folderName = "Cartella",
      title = "Dispensa A",
      objectId = "object-a",
      objectType = "FILE",
      sharedAt = "2026-04-01",
      capabilityState = CapabilityState(),
    )
    val cacheId = "${material.id}:${material.objectId}:${material.sharedAt}"
    val stream = mockk<NetworkDocumentStream>(relaxed = true)
    every { stream.fileName } returns "dispensa-a.pdf"
    every { stream.mimeType } returns "application/pdf"
    every { stream.byteStream() } returns ByteArrayInputStream("account-a".encodeToByteArray())
    every { privateAssetStore.find(session.studentId, currentYear.id, cacheId) } returns null
    coEvery {
      privateAssetStore.store(
        studentId = session.studentId,
        schoolYearId = currentYear.id,
        assetId = cacheId,
        displayName = "dispensa-a.pdf",
        mimeType = "application/pdf",
        input = any(),
        validateBeforeCommit = any(),
        admitCommit = any(),
      )
    } coAnswers {
      @Suppress("UNCHECKED_CAST")
      (invocation.args[6] as () -> Unit).invoke()
      "content://private/account-a.pdf"
    }
    coEvery { restClient.openMaterialStream(material) } coAnswers {
      streamStarted.complete(Unit)
      releaseStream.await()
      stream
    }
    val coordinator = buildCoordinator()

    val open = async { coordinator.openMaterial(material) }
    streamStarted.await()
    sessionStore.clear()
    val accountB = session.copy(token = "token-b", studentId = "99", username = "student-b")
    sessionStore.writeSession(accountB)
    coordinator.attachSession(null)
    coordinator.attachSession(accountB)
    releaseStream.complete(Unit)

    assertTrue(open.await().isFailure)
    verify(exactly = 0) { privateAssetStore.delete(session.studentId, currentYear.id, cacheId) }
  }

  @Test
  fun openMaterial_streamsAuthenticatedBodyDirectlyIntoPrivateAccountCache() = runTest {
    val material = MaterialItem(
      id = "material-1",
      teacherId = "teacher",
      teacherName = "Docente",
      folderId = "folder",
      folderName = "Cartella",
      title = "Dispensa",
      objectId = "object-1",
      objectType = "FILE",
      sharedAt = "2026-04-01",
      capabilityState = CapabilityState(),
    )
    val stream = mockk<NetworkDocumentStream>(relaxed = true)
    every { stream.fileName } returns "dispensa.pdf"
    every { stream.mimeType } returns "application/pdf"
    every { stream.byteStream() } returns ByteArrayInputStream("pdf-body".encodeToByteArray())
    every { privateAssetStore.find(session.studentId, currentYear.id, any()) } returns null
    coEvery {
      privateAssetStore.store(
        studentId = session.studentId,
        schoolYearId = currentYear.id,
        assetId = any(),
        displayName = "dispensa.pdf",
        mimeType = "application/pdf",
        input = any(),
        validateBeforeCommit = any(),
        admitCommit = any(),
      )
    } coAnswers {
      @Suppress("UNCHECKED_CAST")
      (invocation.args[6] as () -> Unit).invoke()
      "content://private/dispensa.pdf"
    }
    coEvery { restClient.openMaterialStream(material) } returns stream
    val coordinator = buildCoordinator()

    val asset = coordinator.openMaterial(material).getOrThrow()

    assertEquals("content://private/dispensa.pdf", asset.contentUri)
    coVerify(exactly = 1) { restClient.openMaterialStream(material) }
    verify(exactly = 1) { stream.byteStream() }
    verify(exactly = 1) { stream.close() }
  }

  @Test
  fun openMaterial_returnsSafeExternalUrlForUppercaseLinkWithoutStartingAStream() = runTest {
    val externalUrl = "https://example.test/resource"
    val material = MaterialItem(
      id = "link-1",
      teacherId = "teacher",
      teacherName = "Docente",
      folderId = "folder",
      folderName = "Cartella",
      title = "Risorsa esterna",
      objectId = "object-link",
      objectType = "LINK",
      sharedAt = "2026-04-01",
      capabilityState = CapabilityState(),
      attachments = listOf(
        RemoteAttachment(
          id = "attachment-1",
          name = "Apri risorsa",
          url = externalUrl,
          mimeType = "text/html",
        ),
      ),
    )
    every { restClient.resolveMaterialExternalUrl(material) } returns externalUrl
    val coordinator = buildCoordinator()

    val asset = coordinator.openMaterial(material).getOrThrow()

    assertEquals(externalUrl, asset.externalUrl)
    assertEquals(null, asset.contentUri)
    coVerify(exactly = 0) { restClient.openMaterialStream(any()) }
    coVerify(exactly = 0) { privateAssetStore.store(any(), any(), any(), any(), any(), any(), any(), any()) }
  }

  @Test
  fun openDocument_returnsAccountScopedCachedAssetWithoutNetwork() = runTest {
    val document = DocumentItem(
      id = "doc-1",
      title = "Pagella.pdf",
      detail = "Documento",
      remoteHash = "revision-1",
    )
    every {
      privateAssetStore.find(
        studentId = session.studentId,
        schoolYearId = currentYear.id,
        assetId = any(),
      )
    } returns CachedPrivateAsset("content://cached/doc-1", "Pagella.pdf")
    val coordinator = buildCoordinator()

    val asset = coordinator.openDocument(document).getOrThrow()

    assertEquals("content://cached/doc-1", asset.contentUri)
    coVerify(exactly = 0) { restClient.openDocumentStream(any()) }
    coVerify(exactly = 0) { portalClient.openSchoolReport(any(), any()) }
  }

  @Test
  fun getCommunicationDetail_marksReadWhenOpeningDetail() = runTest {
    val coordinator = buildCoordinator()
    val entity = communicationEntity(id = "2690", pubId = "2690", evtCode = "CIR")
    val base = Communication(
      id = "2690",
      pubId = "2690",
      evtCode = "CIR",
      title = "3B - entrata posticipata l'8/5",
      contentPreview = "Preview",
      sender = "Scuola",
      date = "2026-05-07",
      read = false,
    )
    val detail = CommunicationDetail(
      communication = base,
      content = "La classe 3B entrerà alle ore 9:10 il giorno 8/5.",
    )
    coEvery { communicationDao.getByPubIdAndEvtCode(session.studentId, currentYear.id, "2690", "CIR") } returns entity
    coEvery { restClient.getCommunicationDetail(any<Communication>()) } returns detail

    val result = coordinator.getCommunicationDetail(pubId = "2690", evtCode = "CIR")

    assertTrue(result.isSuccess)
    assertTrue(result.getOrThrow().communication.read)
    coVerify(exactly = 1) { communicationDao.saveRead(match { it.id == "2690" }, entity) }
  }

  private fun stubLog() {
    mockkStatic(Log::class)
    every { Log.i(any(), any()) } returns 0
    every { Log.e(any(), any()) } returns 0
  }

  private fun stubFullRefresh(
    grades: List<Grade> = emptyList(),
    agenda: List<AgendaItem> = emptyList(),
  ) {
    coEvery { restClient.getProfile() } returns session.profile
    coEvery { restClient.getGrades() } returns grades
    coEvery { restClient.getPeriods() } returns emptyList()
    coEvery { restClient.getSubjects() } returns emptyList()
    coEvery { restClient.getLessons(any(), any()) } returns emptyList()
    coEvery { restClient.getHomeworks() } returns emptyList()
    coEvery { restClient.getAgenda(any(), any()) } returns agenda
    coEvery { restClient.getAbsences(any(), any(), any()) } returns emptyList()
    coEvery { restClient.getCommunications() } returns emptyList()
    coEvery { restClient.getNotes() } returns emptyList()
    coEvery { restClient.getMaterials() } returns emptyList()
    coEvery { restClient.getDocuments() } returns emptyList()
    coEvery { restClient.getSchoolbooks() } returns emptyList()
  }

  private fun gradeEntity(
    id: String,
    subject: String,
    valueLabel: String,
    numericValue: Double?,
    date: String,
    type: String,
    description: String? = null,
    weight: Double? = null,
    notes: String? = null,
    period: String? = null,
    periodCode: String? = null,
    teacher: String? = null,
    color: String? = null,
  ) = GradeEntity(
    id = id,
    studentId = session.studentId,
    schoolYearId = currentYear.id,
    subject = subject,
    valueLabel = valueLabel,
    numericValue = numericValue,
    description = description,
    date = date,
    type = type,
    weight = weight,
    notes = notes,
    period = period,
    periodCode = periodCode,
    teacher = teacher,
    color = color,
  )

  private fun agendaEntity(
    id: String,
    title: String,
    date: String,
    category: AgendaCategory,
    subtitle: String = "",
    time: String? = null,
    detail: String? = null,
    subject: String? = null,
    teacher: String? = null,
    sharePayload: String? = null,
    createdAt: String? = null,
    firstSeenAtMs: Long? = null,
  ) = AgendaItemEntity(
    id = id,
    studentId = session.studentId,
    schoolYearId = currentYear.id,
    title = title,
    subtitle = subtitle,
    date = date,
    time = time,
    detail = detail,
    subject = subject,
    teacher = teacher,
    category = category.name,
    sharePayload = sharePayload,
    createdAt = createdAt,
    firstSeenAtMs = firstSeenAtMs,
  )

  private fun communicationEntity(
    id: String,
    pubId: String,
    evtCode: String,
  ) = CommunicationEntity(
    id = id,
    studentId = session.studentId,
    schoolYearId = currentYear.id,
    pubId = pubId,
    evtCode = evtCode,
    title = "Circolare $id",
    contentPreview = "Preview",
    sender = "Scuola",
    date = "2026-03-20",
    read = false,
    attachments = "[]",
    category = null,
    needsAck = false,
    needsReply = false,
    needsJoin = false,
    needsFile = false,
    actions = "[]",
    noticeboardAttachments = "[]",
    capabilityState = """{"status":"AVAILABLE","label":"Dettaglio disponibile"}""",
  )
}
