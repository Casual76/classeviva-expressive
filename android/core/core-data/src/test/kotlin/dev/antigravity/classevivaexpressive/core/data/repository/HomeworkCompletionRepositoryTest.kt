package dev.antigravity.classevivaexpressive.core.data.repository

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import dev.antigravity.classevivaexpressive.core.domain.wear.WearHomeworkChange
import dev.antigravity.classevivaexpressive.core.domain.wear.WearScope
import dev.antigravity.classevivaexpressive.core.datastore.TimetableTemplateStore
import dev.antigravity.classevivaexpressive.core.data.external.ExternalDashboardInvalidator
import dev.antigravity.classevivaexpressive.core.data.notifications.NotificationScope
import dev.antigravity.classevivaexpressive.core.data.notifications.SyncNotificationDispatcher
import dev.antigravity.classevivaexpressive.core.data.notifications.SyncSnapshotPayloads
import dev.antigravity.classevivaexpressive.core.data.notifications.markSchoolNotificationSessionActive
import dev.antigravity.classevivaexpressive.core.data.notifications.readNotificationRuntimeState
import dev.antigravity.classevivaexpressive.core.data.notifications.reconcileSchoolReminders
import dev.antigravity.classevivaexpressive.core.data.preview.privateAccountPathPart
import dev.antigravity.classevivaexpressive.core.data.sync.SchoolSyncCoordinator
import dev.antigravity.classevivaexpressive.core.data.sync.UserLocalSyncRecorder
import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.database.database.AbsenceDao
import dev.antigravity.classevivaexpressive.core.database.database.AbsenceEntity
import dev.antigravity.classevivaexpressive.core.database.database.AgendaCategoryOverrideDao
import dev.antigravity.classevivaexpressive.core.database.database.AgendaDao
import dev.antigravity.classevivaexpressive.core.database.database.AttachmentCacheDao
import dev.antigravity.classevivaexpressive.core.database.database.AttachmentCacheEntity
import dev.antigravity.classevivaexpressive.core.database.database.ChangeHistoryDao
import dev.antigravity.classevivaexpressive.core.database.database.CommunicationDao
import dev.antigravity.classevivaexpressive.core.database.database.CustomEventDao
import dev.antigravity.classevivaexpressive.core.database.database.DocumentDao
import dev.antigravity.classevivaexpressive.core.database.database.GradeDao
import dev.antigravity.classevivaexpressive.core.database.database.HomeworkCompletionDao
import dev.antigravity.classevivaexpressive.core.database.database.HomeworkCompletionEntity
import dev.antigravity.classevivaexpressive.core.database.database.SeenGradeDao
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheDao
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheEntity
import dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore
import dev.antigravity.classevivaexpressive.core.datastore.SettingsStore
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkRepository
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSource
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationPreferences
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationRuntimeState
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.usecase.PredictiveTimetableUseCase
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

private const val SchoolNotifyConfigFile = "dev.antigravity.classevivaexpressive.core.data.notifications.SchoolNotifyConfigKt"
private const val NotificationSupportFile = "dev.antigravity.classevivaexpressive.core.data.notifications.NotificationSupportKt"

/**
 * La spunta locale «Fatto» / «Da fare» dei compiti: override del `done` del registro, propagazione
 * ad Agenda e Home, persistenza nello scope (studente, anno) e notifica al sync user-local.
 */
class HomeworkCompletionRepositoryTest {

  @get:Rule
  val temporaryFolder = TemporaryFolder()

  private val store = testSessionStore()
  private val currentYear = SchoolYearRef(2026, 2027)
  private val today = LocalDate.now()
  private val schoolYears = mockk<SchoolYearStore>()
  private val cache = mockk<SnapshotCacheDao>()
  private val grades = mockk<GradeDao>()
  private val agenda = mockk<AgendaDao>()
  private val absences = mockk<AbsenceDao>()
  private val communications = mockk<CommunicationDao>()
  private val documents = mockk<DocumentDao>()
  private val history = mockk<ChangeHistoryDao>()
  private val seen = mockk<SeenGradeDao>()
  private val customEvents = mockk<CustomEventDao>()
  private val overrides = mockk<AgendaCategoryOverrideDao>()
  private val attachmentCache = mockk<AttachmentCacheDao>()
  private val sync = mockk<SchoolSyncCoordinator>()
  private val templates = mockk<TimetableTemplateStore>()
  private val timetable = mockk<PredictiveTimetableUseCase>()

  /** DAO in memoria con la stessa chiave primaria (studentId, schoolYearId, homeworkId) della tabella. */
  private val completionRows = MutableStateFlow<Map<Triple<String, String, String>, HomeworkCompletionEntity>>(emptyMap())
  private val completions = mockk<HomeworkCompletionDao> {
    every { observeForScope(any(), any()) } answers {
      val studentId = firstArg<String>()
      val yearId = secondArg<String>()
      completionRows.map { rows -> rows.values.filter { it.studentId == studentId && it.schoolYearId == yearId } }
    }
    coEvery { getForScope(any(), any()) } answers {
      completionRows.value.values.filter { it.studentId == firstArg() && it.schoolYearId == secondArg() }
    }
    coEvery { getOne(any(), any(), any()) } answers {
      completionRows.value[Triple(firstArg<String>(), secondArg<String>(), thirdArg<String>())]
    }
    coEvery { upsert(any()) } answers {
      val row = firstArg<HomeworkCompletionEntity>()
      completionRows.value = completionRows.value + (Triple(row.studentId, row.schoolYearId, row.homeworkId) to row)
    }
  }

  private val homeworks = listOf(
    homework("hw-open", done = false, dueDate = today.plusDays(1)),
    homework("hw-registry-done", done = true, dueDate = today.plusDays(2)),
  )

  private class RecordingRecorder : UserLocalSyncRecorder by UserLocalSyncRecorder.NoOp {
    val saved = mutableListOf<List<Any>>()
    override suspend fun onHomeworkCompletionSaved(studentId: String, schoolYearId: String, homeworkId: String, done: Boolean) {
      saved += listOf(studentId, schoolYearId, homeworkId, done)
    }
  }

  private class CountingInvalidator : ExternalDashboardInvalidator {
    var calls = 0
    override suspend fun invalidateDashboard() { calls++ }
  }

  init {
    every { schoolYears.observeSelectedSchoolYear() } returns flowOf(currentYear)
    every { schoolYears.lastSelectedSchoolYear } returns currentYear
    coEvery { schoolYears.selectedSchoolYear() } returns currentYear
    every { cache.observeByKey(any()) } returns flowOf(null)
    every { cache.observeByKey(yearScopedCacheKey("student-1", HomeworkSection, currentYear)) } returns
      flowOf(SnapshotCacheEntity("homeworks", Json.encodeToString(homeworks), 1L))
    every { grades.observeByYear(any(), any()) } returns flowOf(emptyList())
    every { agenda.observeByYear(any(), any()) } returns flowOf(emptyList())
    every { absences.observeByYear(any(), any()) } returns flowOf(emptyList())
    every { communications.observeByYear(any(), any()) } returns flowOf(emptyList())
    every { documents.observeByYear(any(), any()) } returns flowOf(emptyList())
    every { history.observeByYearAndKind(any(), any(), any()) } returns flowOf(emptyList())
    every { seen.observeByStudent(any()) } returns flowOf(emptyList())
    every { customEvents.observeAll() } returns flowOf(emptyList())
    every { overrides.observeByYear(any(), any()) } returns flowOf(emptyList())
    every { sync.syncStatus } returns MutableStateFlow(SyncStatus())
    every { sync.attempts } returns MutableStateFlow(emptyMap())
    every { templates.observeTemplate(any()) } returns flowOf(TimetableTemplate())
    every { timetable.generateTimetableTemplate(any()) } returns TimetableTemplate()
    every { timetable.getScheduleForDate(any(), any(), any()) } returns emptyList()
  }

  private fun repository(
    recorder: UserLocalSyncRecorder = UserLocalSyncRecorder.NoOp,
    invalidators: Set<ExternalDashboardInvalidator> = emptySet(),
    context: Context = mockk(),
    reminders: SchoolReminderRefresher = SchoolReminderRefresher.NoOp,
  ) = SchoolDataRepository(
    json = Json, snapshotCacheDao = cache, syncMetadataDao = mockk(), customEventDao = customEvents,
    studentScoreDao = mockk(), downloadRecordDao = mockk(), seenGradeDao = seen, subjectGoalDao = mockk(),
    changeHistoryDao = history, gradeDao = grades, agendaDao = agenda, agendaCategoryOverrideDao = overrides,
    homeworkCompletionDao = completions,
    absenceDao = absences, communicationDao = communications, attachmentCacheDao = attachmentCache, materialDao = mockk(),
    documentDao = documents, syncCoordinator = sync, downloadManager = mockk(), sessionStore = store,
    schoolYearStore = schoolYears, timetableTemplateStore = templates, capabilityResolver = mockk(),
    predictiveTimetableUseCase = timetable, externalDashboardInvalidators = invalidators, context = context,
    reminderRefresher = reminders, userLocalSync = recorder,
  )

  @Test
  fun watchUsesCurrentYearEvenWhenBrowsingHistoryAndCountsWhatIsToJustify() = runTest {
    every { schoolYears.observeSelectedSchoolYear() } returns flowOf(SchoolYearRef(2025, 2026))
    every { schoolYears.lastSelectedSchoolYear } returns SchoolYearRef(2025, 2026)
    every { templates.observeTemplate(currentYear.id) } returns flowOf(TimetableTemplate())
    every { absences.observeByYear("student-1", currentYear.id) } returns flowOf(
      listOf(false to true, true to true, false to false).map { (justified, canJustify) ->
        AbsenceEntity("$justified-$canJustify", "student-1", currentYear.id, "2026-11-03", "LATE", null, justified, canJustify, null, null, null, null)
      },
    )
    val data = repository().observeWearData("student-1", currentYear).first()
    assertEquals(homeworks, data.homeworks)
    assertEquals(2, data.toJustify)
    assertEquals(2, data.agenda.size)
  }

  @Test
  fun offlineTicksCannotCrossAccountsOrYearsAndReversedDeliverySurvivesRestart() = runTest {
    every { schoolYears.currentSchoolYearRef() } returns currentYear
    coEvery { schoolYears.selectedSchoolYear() } returns SchoolYearRef(2025, 2026)
    val journal = mutableMapOf<String, SnapshotCacheEntity>()
    coEvery { cache.getByKey(any()) } answers { journal[firstArg<String>()] }
    coEvery { cache.upsert(any()) } answers {
      val row = firstArg<SnapshotCacheEntity>()
      journal[row.cacheKey] = row
    }
    val rawKey = yearScopedCacheKey("student-1", HomeworkSection, currentYear)
    journal[rawKey] = SnapshotCacheEntity(rawKey, Json.encodeToString(homeworks), 1L)
    val recorder = RecordingRecorder()
    val scope = WearScope("student-1", currentYear.id)
    val tick = WearHomeworkChange(scope, "hw-open", 101)
    suspend fun apply(change: WearHomeworkChange, id: String, done: Boolean) =
      repository(recorder).saveWearHomework(change, id, done) { it() }
    assertFalse(apply(tick.copy(scope = scope.copy(studentId = "student-2")), "foreign", true))
    assertFalse(apply(tick.copy(scope = scope.copy(schoolYearId = "2025-2026")), "old", true))
    assertFalse(apply(tick.copy(homeworkId = "missing"), "missing", true))
    assertTrue(completionRows.value.isEmpty())
    assertTrue(apply(tick.copy(revision = 102), "undo", false))
    assertFalse(apply(tick, "done", true))
    assertTrue(apply(tick.copy(revision = 102), "undo", false))
    assertEquals(1, recorder.saved.size)
    val row = completionRows.value.values.single()
    assertFalse(row.done)
    assertEquals(currentYear.id, row.schoolYearId)
    assertEquals("undo", journal.values.single { it.cacheKey != rawKey }.payload)
  }

  // --- applyHomeworkCompletions (pura) -------------------------------------------------------------

  @Test
  fun localCompletionOverridesRegistryDoneInBothDirectionsAndKeepsOrder() {
    val result = applyHomeworkCompletions(
      homeworks,
      listOf(completion("hw-open", done = true), completion("hw-registry-done", done = false)),
    )
    assertEquals(listOf("hw-open", "hw-registry-done"), result.map { it.id })
    assertTrue(result[0].done)
    assertFalse(result[1].done)
  }

  @Test
  fun homeworkWithoutLocalRowKeepsRegistryValue() {
    val result = applyHomeworkCompletions(homeworks, listOf(completion("unrelated", done = true)))
    assertEquals(homeworks, result)
    assertTrue(applyHomeworkCompletions(homeworks, emptyList()) === homeworks)
  }

  // --- Propagazione: Compiti, Agenda, Home --------------------------------------------------------

  @Test
  fun setHomeworkDoneTruePropagatesToHomeworksAgendaAndDashboard() = runTest {
    val repo = repository()
    assertFalse(repo.observeHomeworks().first().single { it.id == "hw-open" }.done)
    assertTrue(repo.observeDashboard().first().upcomingItems.any { it.id == "homework-hw-open" })

    repo.setHomeworkDone("hw-open", done = true)

    assertTrue(repo.observeHomeworks().first().single { it.id == "hw-open" }.done)
    val agendaItem = repo.observeAgenda().first().single { it.id == "homework-hw-open" }
    assertTrue("l'agenda deve vedere la spunta locale", agendaItem.done)
    assertFalse(
      "un compito svolto non e' piu' una scadenza aperta in Home",
      repo.observeDashboard().first().upcomingItems.any { it.id == "homework-hw-open" },
    )
  }

  @Test
  fun setHomeworkDoneFalseReopensAHomeworkTheRegistryMarkedDone() = runTest {
    val repo = repository()
    assertTrue(repo.observeHomeworks().first().single { it.id == "hw-registry-done" }.done)
    assertFalse(repo.observeDashboard().first().upcomingItems.any { it.id == "homework-hw-registry-done" })

    repo.setHomeworkDone("hw-registry-done", done = false)

    assertFalse(repo.observeHomeworks().first().single { it.id == "hw-registry-done" }.done)
    assertFalse(repo.observeAgenda().first().single { it.id == "homework-hw-registry-done" }.done)
    assertTrue(repo.observeDashboard().first().upcomingItems.any { it.id == "homework-hw-registry-done" })
  }

  @Test
  fun setHomeworkDonePersistsInCurrentScopeNotifiesSyncAndInvalidatesWidget() = runTest {
    val recorder = RecordingRecorder()
    val invalidator = CountingInvalidator()
    val repo = repository(recorder = recorder, invalidators = setOf(invalidator))

    repo.setHomeworkDone("hw-open", done = true)
    repo.setHomeworkDone("hw-open", done = false)

    val row = completionRows.value.getValue(Triple("student-1", currentYear.id, "hw-open"))
    assertFalse("l'ultima spunta vince (upsert sulla stessa chiave)", row.done)
    assertEquals(1, completionRows.value.size)
    assertEquals(
      listOf(
        listOf("student-1", currentYear.id, "hw-open", true),
        listOf("student-1", currentYear.id, "hw-open", false),
      ),
      recorder.saved,
    )
    assertEquals(2, invalidator.calls)
  }

  @Test
  fun theEveningReminderFollowsTheChoiceMadeOnThePhone() = runTest {
    val settingsStore = mockk<SettingsStore> { every { settings } returns flowOf(AppSettings()) }
    val context = mockk<Context>(relaxed = true)
    val planned = mutableListOf<List<Homework>>()
    every { schoolYears.currentSchoolYearRef() } returns currentYear
    coEvery { cache.getByKey(any()) } returns null
    coEvery { cache.getByKey(yearScopedCacheKey("student-1", HomeworkSection, currentYear)) } returns
      SnapshotCacheEntity("homeworks", Json.encodeToString(homeworks), 1L)
    val refresher = DefaultSchoolReminderRefresher(context, settingsStore, cache, store, schoolYears, completions, Json, overrides)
    val repo = repository(reminders = refresher)
    fun open() = planned.last().filterNot(Homework::done).map(Homework::id)
    mockkStatic(SchoolNotifyConfigFile)
    try {
      every { markSchoolNotificationSessionActive(any(), any()) } just Runs
      every { reconcileSchoolReminders(any(), any(), null, capture(planned), any(), any(), any(), any()) } just Runs

      refresher.refreshFromCache()
      assertEquals(listOf("hw-open"), open())
      // Il registro lo dice fatto, ma sul telefono e' tornato da fare: la sera va ricordato.
      repo.setHomeworkDone("hw-registry-done", done = false)
      assertEquals(listOf("hw-open", "hw-registry-done"), open())
      repo.setHomeworkDone("hw-open", done = true)
      assertEquals(listOf("hw-registry-done"), open())
      // Anche la scelta fatta dal polso.
      coEvery { cache.upsert(any()) } just Runs
      val undo = WearHomeworkChange(WearScope("student-1", currentYear.id), "hw-open", System.currentTimeMillis())
      assertTrue(repo.saveWearHomework(undo, "undo", false) { it() })
      assertEquals(listOf("hw-open", "hw-registry-done"), open())
    } finally {
      unmockkStatic(SchoolNotifyConfigFile)
    }
  }

  @Test
  fun theBackgroundUpdateKeepsTheChoiceMadeOnThePhoneInTheReminder() = runTest {
    completionRows.value = listOf(completion("hw-open", done = true), completion("hw-registry-done", done = false))
      .associateBy { Triple(it.studentId, it.schoolYearId, it.homeworkId) }
    val settingsStore = mockk<SettingsStore> {
      every { settings } returns flowOf(AppSettings(notificationPreferences = NotificationPreferences(enabled = false)))
    }
    val planned = mutableListOf<List<Homework>>()
    val current = SyncSnapshotPayloads(
      homeworks = Json.encodeToString(homeworks),
      scope = NotificationScope("student-1", currentYear.id),
    )
    val dispatcher = SyncNotificationDispatcher(mockk(relaxed = true), Json, settingsStore, completions, overrides)
    mockkStatic(SchoolNotifyConfigFile, NotificationSupportFile)
    mockkStatic(NotificationManagerCompat::class)
    try {
      every { NotificationManagerCompat.from(any()) } returns mockk(relaxed = true)
      every { readNotificationRuntimeState(any()) } returns NotificationRuntimeState()
      every { markSchoolNotificationSessionActive(any(), any()) } just Runs
      every { reconcileSchoolReminders(any(), any(), null, capture(planned), any(), any(), any(), any()) } just Runs

      dispatcher.dispatch(SyncSnapshotPayloads(), current)
      assertEquals(listOf("hw-registry-done"), planned.single().filterNot(Homework::done).map(Homework::id))

      // Le spunte non si leggono: i promemoria non si toccano, e cio' che si e' avvisato resta segnato.
      coEvery { completions.getForScope(any(), any()) } throws IllegalStateException("archivio pieno")
      assertEquals(current.scope, dispatcher.dispatch(SyncSnapshotPayloads(), current).scope)
      assertEquals(1, planned.size)

      // Una cancellazione del worker non va ingoiata: deve propagarsi.
      coEvery { completions.getForScope(any(), any()) } throws CancellationException("worker annullato")
      val caught = runCatching { dispatcher.dispatch(SyncSnapshotPayloads(), current) }.exceptionOrNull()
      assertTrue("attesa CancellationException, ottenuto $caught", caught is CancellationException)
    } finally {
      unmockkStatic(NotificationManagerCompat::class)
      unmockkStatic(SchoolNotifyConfigFile, NotificationSupportFile)
    }
  }

  @Test
  fun refusedWearHomeworkDoesNotRefreshEveningReminders() = runTest {
    val refresher = mockk<SchoolReminderRefresher>(relaxed = true)
    every { schoolYears.currentSchoolYearRef() } returns currentYear
    val repo = repository(reminders = refresher)
    val wrongScope = WearHomeworkChange(WearScope("other-student", currentYear.id), "hw-open", System.currentTimeMillis())

    assertFalse(repo.saveWearHomework(wrongScope, "ev-refused", true) { it() })
    coVerify(exactly = 0) { refresher.refreshFromCache() }
  }

  @Test
  fun completionOfAnotherStudentOrYearIsIgnored() = runTest {
    completionRows.value = mapOf(
      Triple("student-2", currentYear.id, "hw-open") to HomeworkCompletionEntity("student-2", currentYear.id, "hw-open", true, 1L),
      Triple("student-1", "2025-2026", "hw-open") to HomeworkCompletionEntity("student-1", "2025-2026", "hw-open", true, 1L),
    )
    assertFalse(repository().observeHomeworks().first().single { it.id == "hw-open" }.done)
  }

  @Test
  fun setHomeworkDoneRejectsBlankId() = runTest {
    val result = runCatching { repository().setHomeworkDone(" ", done = true) }
    assertTrue(result.isFailure)
    assertTrue(completionRows.value.isEmpty())
  }

  // --- resolveAttachmentLocalPath tramite HomeworkRepository --------------------------------------

  @Test
  fun homeworkRepositoryResolvesAttachmentWithTheSharedPrivateCachePipeline() = runTest {
    val context = mockk<Context>()
    val filesDir = temporaryFolder.newFolder("files")
    every { context.filesDir } returns filesDir
    val cacheDir = File(filesDir, "attachment_cache/${privateAccountPathPart("student-1")}").apply { mkdirs() }
    val cachedFile = File(cacheDir, "compito_1.pdf").apply { writeText("pdf") }
    coEvery { attachmentCache.getByUrlKey(any()) } answers {
      AttachmentCacheEntity(
        urlKey = firstArg(),
        sourceUrl = "https://web.spaggiari.eu/fml/app/default/didattica_genitori.php?a=downloadContenuto&contenuto_id=1",
        localPath = cachedFile.absolutePath,
        fileName = cachedFile.name,
        mimeType = "application/pdf",
        downloadedAtMs = System.currentTimeMillis(),
        lastAccessedMs = System.currentTimeMillis(),
      )
    }
    coEvery { attachmentCache.upsert(any()) } returns Unit
    coEvery { attachmentCache.getExpiredBefore(any()) } returns emptyList()

    val homeworkRepository: HomeworkRepository = repository(context = context)
    val path = homeworkRepository.resolveAttachmentLocalPath(
      RemoteAttachment(
        id = "att-1",
        name = "compito.pdf",
        url = "https://web.spaggiari.eu/fml/app/default/didattica_genitori.php?a=downloadContenuto&contenuto_id=1",
        mimeType = "application/pdf",
      ),
    ).getOrThrow()

    assertEquals(cachedFile.absolutePath, path)
    coVerify(exactly = 0) { sync.downloadAttachmentToFile(any(), any()) }
    coVerify { attachmentCache.getByUrlKey(match { it.startsWith("student-1::") }) }
  }

  @Test
  fun homeworkRepositoryAttachmentWithoutUrlFails() = runTest {
    val homeworkRepository: HomeworkRepository = repository()
    val result = homeworkRepository.resolveAttachmentLocalPath(RemoteAttachment(id = "att-1", name = "x.pdf", url = null))
    assertTrue(result.isFailure)
  }

  @Test
  fun interfaceDefaultsStayBackwardCompatibleForFakes() = runTest {
    val fake = object : HomeworkRepository {
      override fun observeHomeworks() = flowOf(emptyList<Homework>())
      override suspend fun refreshHomeworks(force: Boolean) = Result.success(emptyList<Homework>())
      override suspend fun getHomeworkDetail(id: String) = Result.failure<dev.antigravity.classevivaexpressive.core.domain.model.HomeworkDetail>(UnsupportedOperationException())
      override suspend fun submitHomework(submission: dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSubmission) =
        Result.failure<dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSubmissionReceipt>(UnsupportedOperationException())
      override suspend fun queueAttachmentDownload(attachment: RemoteAttachment) = Result.failure<Long>(UnsupportedOperationException())
    }
    fake.setHomeworkDone("hw", true)
    assertTrue(fake.resolveAttachmentLocalPath(RemoteAttachment(id = "a", name = "a")).exceptionOrNull() is UnsupportedOperationException)
  }

  private fun homework(id: String, done: Boolean, dueDate: LocalDate) = Homework(
    id = id,
    subject = "Matematica",
    description = "Esercizi $id",
    dueDate = dueDate.toString(),
    done = done,
    source = HomeworkSource.DEDICATED,
  )

  private fun completion(homeworkId: String, done: Boolean) = HomeworkCompletionEntity(
    studentId = "student-1",
    schoolYearId = currentYear.id,
    homeworkId = homeworkId,
    done = done,
    updatedAtEpochMillis = 1L,
  )
}
