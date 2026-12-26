package dev.antigravity.classevivaexpressive.core.data.repository

import android.content.Context
import dev.antigravity.classevivaexpressive.core.data.external.ExternalDashboardInvalidator
import dev.antigravity.classevivaexpressive.core.data.notifications.NotificationScope
import dev.antigravity.classevivaexpressive.core.data.notifications.SyncSnapshotPayloads
import dev.antigravity.classevivaexpressive.core.data.notifications.decodeNotificationCheckpoint
import dev.antigravity.classevivaexpressive.core.data.notifications.encodeNotificationCheckpoint
import dev.antigravity.classevivaexpressive.core.data.notifications.gradeNotificationChanges
import dev.antigravity.classevivaexpressive.core.data.notifications.notificationCheckpointCacheKey
import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.data.preview.PrivateSessionDataCleaner
import dev.antigravity.classevivaexpressive.core.data.sync.SchoolSyncCoordinator
import dev.antigravity.classevivaexpressive.core.data.sync.captureAccountWork
import dev.antigravity.classevivaexpressive.core.database.database.BackupTransactionRunner
import dev.antigravity.classevivaexpressive.core.database.database.ChangeHistoryDao
import dev.antigravity.classevivaexpressive.core.database.database.ChangeHistoryEntity
import dev.antigravity.classevivaexpressive.core.database.database.CustomEventDao
import dev.antigravity.classevivaexpressive.core.database.database.GradeDao
import dev.antigravity.classevivaexpressive.core.database.database.GradeEntity
import dev.antigravity.classevivaexpressive.core.database.database.HomeworkCompletionDao
import dev.antigravity.classevivaexpressive.core.database.database.HomeworkCompletionEntity
import dev.antigravity.classevivaexpressive.core.database.database.SeenGradeDao
import dev.antigravity.classevivaexpressive.core.database.database.SeenGradeEntity
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheDao
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheEntity
import dev.antigravity.classevivaexpressive.core.database.database.StudentScoreDao
import dev.antigravity.classevivaexpressive.core.database.database.SubjectGoalDao
import dev.antigravity.classevivaexpressive.core.database.database.SubjectGoalEntity
import dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore
import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import dev.antigravity.classevivaexpressive.core.datastore.SettingsStore
import dev.antigravity.classevivaexpressive.core.datastore.TimetableTemplateStore
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.FeatureCapabilityMode
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.OtherStudentBackupException
import dev.antigravity.classevivaexpressive.core.domain.model.RegistroFeature
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.resetMain
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.Collections
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppBackupRepositoryTest {

  private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }

  private val settingsStore = mockk<SettingsStore>(relaxed = true)
  private val schoolYearStore = mockk<SchoolYearStore>(relaxed = true)
  private val timetableTemplateStore = mockk<TimetableTemplateStore>(relaxed = true)
  private val customEventDao = mockk<CustomEventDao>(relaxed = true)
  private val seenGradeDao = mockk<SeenGradeDao>(relaxed = true)
  private val subjectGoalDao = mockk<SubjectGoalDao>(relaxed = true)
  private val studentScoreDao = mockk<StudentScoreDao>(relaxed = true)
  private val gradeDao = mockk<GradeDao>(relaxed = true)
  private val changeHistoryDao = mockk<ChangeHistoryDao>(relaxed = true)
  private val snapshotCacheDao = mockk<SnapshotCacheDao>(relaxed = true)
  private val homeworkCompletionDao = mockk<HomeworkCompletionDao>(relaxed = true)

  /** Esegue il blocco e registra che c'e' stata una transazione: basta a provare l'atomicita'. */
  private class RecordingTransactionRunner : BackupTransactionRunner {
    var started = 0
    var inside = false
    var afterCommit: suspend () -> Unit = {}
    override suspend fun <T> inTransaction(block: suspend () -> T): T {
      started++
      inside = true
      val result = try {
        block()
      } finally {
        inside = false
      }
      afterCommit()
      return result
    }
  }

  private val transactionRunner = RecordingTransactionRunner()
  private val context = mockk<Context>(relaxed = true)
  private val widget = mockk<ExternalDashboardInvalidator>(relaxed = true)
  private val reminders = mockk<SchoolReminderRefresher>(relaxed = true)

  private fun repository(sessionStore: SessionStore = testSessionStore()) = DefaultAppBackupRepository(
    json = json,
    settingsStore = settingsStore,
    schoolYearStore = schoolYearStore,
    timetableTemplateStore = timetableTemplateStore,
    customEventDao = customEventDao,
    seenGradeDao = seenGradeDao,
    subjectGoalDao = subjectGoalDao,
    studentScoreDao = studentScoreDao,
    gradeDao = gradeDao,
    changeHistoryDao = changeHistoryDao,
    snapshotCacheDao = snapshotCacheDao,
    transactionRunner = transactionRunner,
    sessionStore = sessionStore,
    homeworkCompletionDao = homeworkCompletionDao,
    externalDashboardInvalidators = setOf(widget),
    context = context,
    reminderRefresher = reminders,
  )

  private fun grade(
    id: String,
    year: String = "2024-2025",
    studentId: String = "student-1",
    numericValue: Double? = 8.5,
  ) = GradeEntity(
    id = id,
    studentId = studentId,
    schoolYearId = year,
    subject = "FILOSOFIA",
    valueLabel = numericValue?.toString() ?: "N.C.",
    numericValue = numericValue,
    description = "Interrogazione",
    date = "2025-03-14",
    type = "Orale",
    weight = 1.0,
    notes = "note",
    period = "Pentamestre",
    periodCode = "P2",
    teacher = "ROSSI",
    color = "green",
    firstSeenAtMs = 1_700_000_000_000L,
  )

  private fun stubEmptyStores() {
    coEvery { settingsStore.readSettings() } returns AppSettings()
    coEvery { schoolYearStore.selectedSchoolYear() } returns SchoolYearRef(2024, 2025)
    coEvery { timetableTemplateStore.readAllTemplates() } returns emptyMap()
    coEvery { customEventDao.getAll() } returns emptyList()
    coEvery { seenGradeDao.getAll() } returns emptyList()
    coEvery { subjectGoalDao.getAll() } returns emptyList()
    coEvery { studentScoreDao.getAll() } returns emptyList()
    coEvery { changeHistoryDao.getAllByKind(any()) } returns emptyList()
    coEvery { snapshotCacheDao.getByKeys(any()) } returns emptyList()
    coEvery { homeworkCompletionDao.getAll() } returns emptyList()
    coEvery { homeworkCompletionDao.getByStudent(any()) } returns emptyList()
  }

  private fun example(version: String): String =
    requireNotNull(javaClass.getResourceAsStream("/backup/$version.json")).bufferedReader().use { it.readText() }

  private val header = """"settings":${json.encodeToString(AppSettings())},"seenGrades":[]"""
  private val emptyBackup = """$header,"timetableTemplates":{}"""

  private fun freeSpace(room: Long?, preferences: Long?) {
    fun volume(bytes: Long?) = object : File("archivio") {
      override fun getTotalSpace() = 1_000_000_000L
      override fun getUsableSpace() = bytes ?: throw SecurityException()
    }
    every { context.filesDir } returns volume(preferences)
    every { context.getDatabasePath(any()) } returns object : File("archivio/scuola.db") {
      override fun getParentFile(): File = volume(room)
    }
  }

  @Test
  fun insufficientSpaceOnEitherVolumeStopsBeforeRoom() = runTest {
    stubEmptyStores()
    val repo = repository()
    val minimum = 20L * 1024 * 1024
    val error = "Non c'è abbastanza spazio per il ripristino. Liberane un po' e riprova. Non è cambiato nulla."
    freeSpace(room = minimum - 1, preferences = minimum)
    assertTrue(repo.importBackup("{}").exceptionOrNull() is BackupFileException)
    assertEquals(error, repo.importBackup(example("7.17.1")).exceptionOrNull()?.message)
    freeSpace(room = null, preferences = 0)
    assertEquals(error, repo.importBackup(example("8.0.1")).exceptionOrNull()?.message)
    freeSpace(room = minimum, preferences = minimum)
    val large = """{"version":3,$emptyBackup,"extra":"${"à".repeat(1_100_000)}"}"""
    assertEquals(error, repo.importBackup(large).exceptionOrNull()?.message)
    assertEquals(0, transactionRunner.started)
    coVerify(exactly = 0) { settingsStore.writeSettings(any()) }
    coVerify(exactly = 0) { widget.invalidateDashboard() }
    coVerify(exactly = 0) { reminders.refreshFromCache() }
  }

  @Test
  fun exactlyEnoughSpaceAllowsImport() = runTest {
    stubEmptyStores()
    val minimum = 20L * 1024 * 1024
    freeSpace(room = minimum, preferences = minimum)
    repository().importBackup(example("8.0.1")).getOrThrow()
    assertEquals(1, transactionRunner.started)
  }

  @Test
  fun unreadableFreeSpaceDoesNotBlockImport() = runTest {
    stubEmptyStores()
    freeSpace(room = null, preferences = null)
    repository().importBackup(example("8.0.1")).getOrThrow()
    assertEquals(1, transactionRunner.started)
  }

  @Test
  fun aForeignDocumentCannotResetPreferences() = runTest {
    stubEmptyStores()
    val repo = repository()
    listOf(
      "{}", """{"un'altra app":true}""", """{"version":3}""", """{"settings":{},"timetableTemplates":{}}""",
      """{"version":3,"settings":{}}""", """{"version":3,"settings":{"other":true}}""",
      """{"version":"3",$emptyBackup}""", """{"version":3,"timetableTemplates":{}}""",
      """{"version":3,"settings":{},"selectedSchoolYearId":null}""",
      """{"version":3,"settings":{},"exportedByStudentId":null}""",
      """{"version":3,"settings":{},"timetableTemplates":{"2025-2026":{}}}""",
      """{"version":3,"settings":{},"timetableTemplates":{"2025-2026":{"sampledWeeks":1}}}""",
      """{"version":3,"settings":{},"seenGrades":[]}""",
      """{"version":3,"settings":{"networkConfig":{"featureModes":{"GRADES":"DIRECT_REST"}}}}""",
      """{"version":3,$header,"timetableTemplates":{"2025-2026":{"slots":[]}}}""",
      """{"version":3,$header,"timetableTemplates":{"2025-2026":{"manualOverrides":{}}}}""",
      example("8.0.1").dropLast(2),
    ).forEach { document ->
      assertTrue(document.take(60), repo.importBackup(document, acceptOtherStudents = true).exceptionOrNull() is BackupFileException)
    }
    assertEquals(0, transactionRunner.started)
    coVerify(exactly = 0) { settingsStore.writeSettings(any()) }
    coVerify(exactly = 0) { widget.invalidateDashboard() }
  }

  @Test
  fun publishedFilesAndFormatTwoCanBeRestoredTwice() = runTest {
    stubEmptyStores()
    val repo = repository()
    val v2 = """{"version":2,$emptyBackup,"grades":[${legacyGrade("g1", "student-1")}]}"""
    assertEquals(1, repo.importBackup(v2).getOrThrow().grades)
    for (version in listOf("7.17.1", "8.0.0", "8.0.1")) {
      repeat(2) {
        val summary = repo.importBackup(example(version)).getOrThrow()
        assertEquals(1, summary.grades)
        assertEquals(1, summary.gradeHistory)
        assertEquals(1, summary.timetableTemplates)
        assertEquals(1, summary.scoreSnapshots)
        assertEquals(1, summary.customEvents)
        assertEquals(1, summary.seenGrades)
        assertEquals(1, summary.subjectGoals)
      }
    }
  }

  @Test
  fun oldOutOfRangeGoalIsReportedWithoutReplacingTheCurrentOne() = runTest {
    stubEmptyStores()
    val repo = repository()
    val ok = SubjectGoalEntity("student-1::ARTE::", "student-1", "ARTE", null, 8.0, 1L)
    val odd = SubjectGoalEntity("student-1::LATINO::", "student-1", "LATINO", null, 37.0, 1L)
    coEvery { subjectGoalDao.getAll() } returns listOf(ok, odd)
    val saved = slot<List<SubjectGoalEntity>>()
    coEvery { subjectGoalDao.upsertAll(capture(saved)) } returns Unit
    val summary = repo.importBackup(repo.exportBackup().getOrThrow()).getOrThrow()
    assertEquals(listOf(ok), saved.captured)
    assertEquals(1, summary.skippedGoals)
    assertEquals(1, summary.subjectGoals)
  }

  @Test
  fun oldRowsWithoutSubjectOrNumericGradeKeepTheirOriginalValues() = runTest {
    stubEmptyStores()
    val repo = repository()
    val grade = grade("g", year = "2017-2018", numericValue = null).copy(subject = "", date = "2018-01-10")
    val story = ChangeHistoryEntity("h", "student-1", grade.schoolYearId, HistoryKindGrade, "g", 1L,
      """{"recordedAtEpochMillis":1,"subject":"","valueLabel":"i","date":"2018-01-10","type":"Orale"}""")
    coEvery { gradeDao.getAll() } returns listOf(grade, grade.copy(id = "g2", subject = "Arte", valueLabel = ""))
    coEvery { changeHistoryDao.getAllByKind(HistoryKindGrade) } returns listOf(story)
    val restored = slot<List<GradeEntity>>()
    coEvery { gradeDao.upsertAll(capture(restored)) } returns Unit
    val summary = repo.importBackup(repo.exportBackup().getOrThrow()).getOrThrow()
    assertEquals(1, summary.gradeHistory)
    assertEquals(grade, restored.captured.first())
    assertEquals("", restored.captured.last().valueLabel)
    val old = """{"version":3,$header,"exportedByStudentId":"student-1","selectedSchoolYearId":"2017-2018",
      "timetableTemplates":{"2017-2018":{"manualOverrides":{},"slots":[{"dayOfWeek":1,"time":"08:00","durationMinutes":60,"subject":"","teacher":"Rossi"}]}}}"""
    assertEquals(1, repo.importBackup(old).getOrThrow().timetableTemplates)
  }

  @Test
  fun oldDatesTimesAndGradesOutsideTheUsualScaleArePreserved() = runTest {
    stubEmptyStores()
    val repo = repository()
    val row = grade("g1", numericValue = 15.0).copy(date = "14/03/2025")
    val oldGrade = """{"recordedAtEpochMillis":1,"subject":"Arte","valueLabel":"12","date":"14/03/2025","type":"Orale"}"""
    val oldAppointment = """{"recordedAtEpochMillis":1,"title":"Arte","subtitle":"","date":"14.03.2025","time":"prima ora","category":"HOMEWORK"}"""
    val stories = listOf(HistoryKindGrade, HistoryKindAgenda, HistoryKindHomework).map { kind ->
      ChangeHistoryEntity("h-$kind", row.studentId, row.schoolYearId, kind, "g1", 1L,
        if (kind == HistoryKindGrade) oldGrade else oldAppointment)
    }
    val periods = """[{"code":"P1","order":1,"description":"Primo","label":"1","isFinal":false,"startDate":"01/09/2024","endDate":"31/01/2025"}]"""
    val meta = SnapshotCacheEntity("student-1::2024-2025::periods", periods, 2L)
    coEvery { snapshotCacheDao.getByKeys(any()) } returns listOf(meta)
    coEvery { gradeDao.getAll() } returns listOf(row)
    stories.forEach { entry -> coEvery { changeHistoryDao.getAllByKind(entry.itemKind) } returns listOf(entry) }
    val written = mutableListOf<List<ChangeHistoryEntity>>()
    coEvery { changeHistoryDao.upsertAll(capture(written)) } returns Unit
    repo.importBackup(repo.exportBackup().getOrThrow()).getOrThrow()
    coVerify { gradeDao.upsertAll(listOf(row)) }
    coVerify { snapshotCacheDao.upsert(meta) }
    assertEquals(stories, written.flatten())
  }

  @Test
  fun oldHoursAndRegisterDatesSurviveWithoutRewritingKeysOrValues() = runTest {
    stubEmptyStores()
    val repo = repository()
    val written = slot<Map<String, TimetableTemplate>>()
    coEvery { timetableTemplateStore.importTemplates(capture(written)) } returns Unit
    val rows = slot<List<GradeEntity>>()
    coEvery { gradeDao.upsertAll(capture(rows)) } returns Unit
    for (version in listOf("7.17.1", "8.0.0", "8.0.1")) {
      val original = json.parseToJsonElement(example(version)).jsonObject
      val year = "2025-2026"
      val template = original.getValue("timetableTemplates").jsonObject.getValue(year).jsonObject
      val lesson = json.decodeFromString<TimetableTemplate>(template.toString()).slots.single()
      for (hour in listOf("8:00", "٠٨:٠٠")) {
        val edited = lesson.copy(time = hour, endTime = null, confirmed = true)
        val timetable = TimetableTemplate(manualOverrides = mapOf("1:$hour" to edited))
        val document = JsonObject(original + ("timetableTemplates" to json.parseToJsonElement(json.encodeToString(mapOf(year to timetable)))))
        repo.importBackup(document.toString()).getOrThrow()
        assertEquals(timetable, written.captured.getValue(year))
      }
      val grade = original.getValue("grades").jsonArray.single().jsonObject
      val old = JsonObject(grade + ("date" to JsonPrimitive("2026-02-30")))
      repo.importBackup(JsonObject(original + ("grades" to JsonArray(listOf(old)))).toString()).getOrThrow()
      assertEquals("2026-02-30", rows.captured.single().date)
    }
  }

  @Test
  fun anUnusableGoalStillIdentifiesItsOwnerBeforeBeingSkipped() = runTest {
    stubEmptyStores()
    val repo = repository()
    val goal = SubjectGoalEntity("id", "student-2", "", null, 8.0, 1L)
    val file = """{"version":1,$emptyBackup,"subjectGoals":[${json.encodeToString(goal)}]}"""
    assertTrue(repo.importBackup(file).exceptionOrNull() is OtherStudentBackupException)
    assertEquals(0, transactionRunner.started)
    val summary = repo.importBackup(file, acceptOtherStudents = true).getOrThrow()
    assertEquals(0, summary.subjectGoals)
    assertEquals(1, summary.skippedGoals)
    coVerify { subjectGoalDao.upsertAll(emptyList()) }
  }

  @Test
  fun aDamagedRowRejectsTheWholeFileBeforeAnyWriteOrQuestion() = runTest {
    stubEmptyStores()
    val repo = repository()
    val root = json.parseToJsonElement(example("8.0.1")).jsonObject
    fun broken(section: String, key: String, value: JsonPrimitive): String {
      val row = root.getValue(section).jsonArray.single().jsonObject
      return JsonObject(root + (section to JsonArray(listOf(JsonObject(row + (key to value)))))).toString()
    }
    val unreadable = listOf("customEvents", "scoreSnapshots", "gradeHistory", "agendaHistory", "homeworkHistory", "gradeMetadata")
      .map { broken(it, "payload", JsonPrimitive("{}")) }
    val malformed = listOf(
      broken("customEvents", "id", JsonPrimitive("other")),
      broken("subjectGoals", "targetAverage", JsonPrimitive("illeggibile")),
      broken("seenGrades", "gradeId", JsonPrimitive("")),
      broken("grades", "date", JsonPrimitive("")),
      broken("grades", "schoolYearId", JsonPrimitive("2025-2027")),
      broken("gradeMetadata", "section", JsonPrimitive("grades")),
      broken("homeworkCompletions", "homeworkId", JsonPrimitive(" ")),
      broken("homeworkCompletions", "studentId", JsonPrimitive("")),
      JsonObject(root + ("settings" to json.parseToJsonElement("""{"other":true}"""))).toString(),
      JsonObject(root + ("timetableTemplates" to json.parseToJsonElement("""{"2025-2026":{"other":true}}"""))).toString(),
      root.toString().replace("\"glassPreference\":null", "\"glassPreference\":4.0"),
      root.toString().replaceFirst("2025-2026", "errore"),
      root.toString().replace("\"dayOfWeek\":1", "\"dayOfWeek\":9"),
      root.toString().replace("1:08:00", "1:08:99"),
      root.toString().replace("\"durationMinutes\":60", "\"durationMinutes\":0"),
      JsonObject(root + ("grades" to JsonArray(List(2) { root.getValue("grades").jsonArray.single() }))).toString(),
    )
    (unreadable + malformed).forEachIndexed { index, file ->
      assertEquals("caso $index", "Il file non è un backup valido o è danneggiato.", repo.importBackup(file).exceptionOrNull()?.message)
    }
    val foreign = unreadable.first().replace("student-1", "student-2")
    assertFalse(repo.importBackup(foreign).exceptionOrNull() is OtherStudentBackupException)
    assertTrue(repo.importBackup(foreign, acceptOtherStudents = true).isFailure)
    assertEquals(0, transactionRunner.started)
    coVerify(exactly = 0) { settingsStore.writeSettings(any()) }
    coVerify(exactly = 0) { customEventDao.upsertAll(any()) }
    coVerify(exactly = 0) { studentScoreDao.upsertAll(any()) }
    coVerify(exactly = 0) { widget.invalidateDashboard() }
  }

  @Test
  fun backupRedrawsTheWidgetOnceAfterTheTransaction() = runTest {
    stubEmptyStores()
    val store = testSessionStore()
    val repo = repository(store)
    val epoch = store.accountGuard.authenticationEpoch()
    var committed = false
    coEvery { widget.invalidateDashboard() } answers {
      committed = transactionRunner.started == 1 && !transactionRunner.inside
    }
    assertTrue(repo.importBackupFrom(epoch) { """{"version":99}""" }.isFailure)
    coVerify(exactly = 0) { widget.invalidateDashboard() }

    repo.importBackupFrom(epoch) {
      """{"version":3,$header,"exportedByStudentId":"student-1","timetableTemplates":{"2026-2027":{"slots":[],"manualOverrides":{}}}}"""
    }.getOrThrow()
    coVerify(exactly = 1) { widget.invalidateDashboard() }
    coVerify(exactly = 1) { reminders.refreshFromCache() }
    assertTrue(committed)
  }

  @Test
  fun homeworkCompletionsRoundTripThroughExportAndImportInsideTheTransaction() = runTest {
    val completions = listOf(
      HomeworkCompletionEntity("student-1", "2025-2026", "hw-1", done = true, updatedAtEpochMillis = 1_760_000_000_000L),
      HomeworkCompletionEntity("student-1", "2025-2026", "hw-2", done = false, updatedAtEpochMillis = 1_760_000_100_000L),
    )
    stubEmptyStores()
    coEvery { homeworkCompletionDao.getAll() } returns completions

    val payload = repository().exportBackup().getOrThrow()
    // Nel file viaggiano solo identita' e spunta, mai testo del compito.
    assertTrue(payload.contains("\"homeworkCompletions\""))

    val restored = slot<List<HomeworkCompletionEntity>>()
    var writtenInsideTransaction = false
    coEvery { homeworkCompletionDao.upsertAll(capture(restored)) } answers {
      writtenInsideTransaction = transactionRunner.inside
    }
    repository().importBackup(payload).getOrThrow()

    assertEquals(completions, restored.captured)
    assertTrue("le spunte vanno scritte dentro la transazione", writtenInsideTransaction)
  }

  @Test
  fun v3PayloadWithoutHomeworkCompletionsStillImports() = runTest {
    stubEmptyStores()
    val v3 = """
      {
        "version": 3,
        "exportedAtEpochMillis": 1700000000000,
        $emptyBackup,
        "customEvents": [],
        "agendaHistory": [],
        "homeworkHistory": []
      }
    """.trimIndent()
    val restored = slot<List<HomeworkCompletionEntity>>()
    coEvery { homeworkCompletionDao.upsertAll(capture(restored)) } returns Unit

    val summary = repository().importBackup(v3).getOrThrow()

    assertTrue(summary.settingsImported)
    assertTrue(restored.captured.isEmpty())
  }

  /** Le stesse due correzioni sono una lezione sola in un file della 7.17.1, due lezioni in uno della 8.0. */
  @Test
  fun timetableCorrectionsAreReadTheWayTheVersionThatWroteThemMeant() = runTest {
    stubEmptyStores()
    fun slot(time: String) = """{"dayOfWeek":1,"time":"$time","durationMinutes":60,"subject":"ARTE"}"""
    val templates = """"timetableTemplates":{"2026-2027":{"slots":[${slot("08:00")}],"manualOverrides":{"1:08:00":${slot("09:00")},"1:09:00":${slot("10:00")}}}}"""
    val written = mutableListOf<Map<String, TimetableTemplate>>()
    coEvery { timetableTemplateStore.importTemplates(capture(written)) } returns Unit

    repository().importBackup("""{"version":3,$header,$templates}""", acceptOtherStudents = true).getOrThrow()
    repository().importBackup("""{"version":3,$header,$templates,"homeworkCompletions":[]}""", acceptOtherStudents = true).getOrThrow()

    val (published, today) = written.map { it.getValue("2026-2027").manualOverrides }
    assertEquals(mapOf("1:08:00" to "10:00"), published.mapValues { it.value.time })
    assertEquals(mapOf("1:08:00" to "09:00", "1:09:00" to "10:00"), today.mapValues { it.value.time })
  }

  /** Scrivere un orario vuoto vuol dire «lo studente e' uscito», e cancella la copia di un file rovinato. */
  @Test
  fun aFileWithoutTimetablesLeavesTheTimetableAlone() = runTest {
    stubEmptyStores()

    repository().importBackup("""{"version":1,$emptyBackup}""").getOrThrow()

    coVerify(exactly = 0) { timetableTemplateStore.importTemplates(any()) }
    coVerify(exactly = 0) { timetableTemplateStore.writeAllTemplates(any()) }
  }

  @Test
  fun homeworkCompletionEntryDecodesWithoutTimestamp() {
    val entry = json.decodeFromString<HomeworkCompletionBackupEntry>(
      """{"studentId":"student-1","schoolYearId":"2025-2026","homeworkId":"hw-1","done":true}""",
    )
    assertEquals(0L, entry.updatedAtEpochMillis)
    assertEquals(HomeworkCompletionEntity("student-1", "2025-2026", "hw-1", true, 0L), entry.toEntity())
  }

  @Test
  fun gradesRoundTripThroughExportAndImport() = runTest {
    val original = listOf(
      grade("g1"),
      grade("g2", year = "2025-2026", numericValue = null),
    )
    stubEmptyStores()
    coEvery { gradeDao.getAll() } returns original

    val payload = repository().exportBackup().getOrThrow()

    val restored = slot<List<GradeEntity>>()
    coEvery { gradeDao.upsertAll(capture(restored)) } returns Unit

    val summary = repository().importBackup(payload).getOrThrow()

    assertEquals(2, summary.grades)
    assertEquals(listOf("2024-2025", "2025-2026"), summary.gradeSchoolYears)
    // Campo per campo: e' il test centrale del lotto, e l'unico che prende una mappatura sbagliata.
    assertEquals(original, restored.captured)
  }

  @Test
  fun gradeHistoryRoundTrips() = runTest {
    val history = listOf(
      ChangeHistoryEntity(
        id = "h1",
        studentId = "student-1",
        schoolYearId = "2024-2025",
        itemKind = HistoryKindGrade,
        itemId = "g1",
        recordedAtEpochMillis = 1_700_000_000_000L,
        payload = """{"valueLabel":"7","recordedAtEpochMillis":1700000000000,"subject":"ARTE","date":"2025-03-14","type":"Orale"}""",
      ),
    )
    stubEmptyStores()
    coEvery { gradeDao.getAll() } returns listOf(grade("g1"))
    coEvery { changeHistoryDao.getAllByKind(HistoryKindGrade) } returns history

    val payload = repository().exportBackup().getOrThrow()
    val restored = mutableListOf<List<ChangeHistoryEntity>>()
    coEvery { changeHistoryDao.upsertAll(capture(restored)) } returns Unit

    val summary = repository().importBackup(payload).getOrThrow()

    assertEquals(1, summary.gradeHistory)
    assertEquals(history, restored.flatten())
  }

  @Test
  fun agendaAndHomeworkHistoryRoundTripWithTheirKind() = runTest {
    fun entry(id: String, kind: String) = ChangeHistoryEntity(
      id = id,
      studentId = "student-1",
      schoolYearId = "2026-2027",
      itemKind = kind,
      itemId = "item-$id",
      recordedAtEpochMillis = 1_790_000_000_000L,
      payload = """{"title":"Pag 1371","recordedAtEpochMillis":1790000000000,"subtitle":"","date":"2026-10-10","category":"HOMEWORK"}""",
    )
    val agenda = listOf(entry("a1", HistoryKindAgenda))
    val homework = listOf(entry("h1", HistoryKindHomework))
    stubEmptyStores()
    coEvery { changeHistoryDao.getAllByKind(HistoryKindAgenda) } returns agenda
    coEvery { changeHistoryDao.getAllByKind(HistoryKindHomework) } returns homework

    val payload = repository().exportBackup().getOrThrow()
    val restored = mutableListOf<List<ChangeHistoryEntity>>()
    coEvery { changeHistoryDao.upsertAll(capture(restored)) } returns Unit
    repository().importBackup(payload).getOrThrow()

    assertEquals(agenda + homework, restored.flatten())
  }

  @Test
  fun v1PayloadStillImports() = runTest {
    // Una stringa v1 letterale, come l'avrebbe scritta la versione precedente. E' l'unico modo di
    // rendere verificabile la promessa di retro-compatibilita' invece che sperata.
    val v1 = """
      {
        "version": 1,
        "exportedAtEpochMillis": 1700000000000,
        "settings": {"themeMode":"SYSTEM","networkConfig":{}},
        "selectedSchoolYearId": "2024-2025",
        "timetableTemplates": {},
        "customEvents": [],
        "seenGrades": [],
        "subjectGoals": [],
        "scoreSnapshots": []
      }
    """.trimIndent()

    val summary = repository().importBackup(v1).getOrThrow()

    assertEquals(0, summary.grades)
    assertEquals(0, summary.gradeHistory)
    assertTrue(summary.settingsImported)
    assertTrue(summary.gradeSchoolYears.isEmpty())
  }

  @Test
  fun aBackupOfThePublishedVersionStillImportsEvenIfItNamesTheMeetings() = runTest {
    // Le impostazioni come le esporta la 7.17.1 (`encodeDefaults`): l'elenco delle funzioni c'e' sempre, colloqui compresi.
    stubEmptyStores()
    val settings = slot<AppSettings>()
    coEvery { settingsStore.writeSettings(capture(settings)) } returns Unit

    repository().importBackup(
      """
      {
        "version": 3,
        "seenGrades": [], "timetableTemplates": {},
        "settings": {
          "themeMode": "DARK",
          "networkConfig": {
            "featureModes": { "GRADES": "DIRECT_PORTAL", "MEETINGS": "DIRECT_REST", "NOTES": "DIRECT_REST" },
            "gatewayBaseUrl": "https://gateway.example/"
          }
        }
      }
      """.trimIndent(),
    ).getOrThrow()

    val network = settings.captured.networkConfig
    assertEquals("https://gateway.example/", network.gatewayBaseUrl)
    assertEquals(
      mapOf(
        RegistroFeature.GRADES to FeatureCapabilityMode.DIRECT_PORTAL,
        RegistroFeature.NOTES to FeatureCapabilityMode.DIRECT_REST,
      ),
      network.featureModes,
    )
  }

  @Test
  fun futureVersionIsRejected() = runTest {
    val result = repository().importBackup("""{"version": 99}""")
    assertTrue(result.isFailure)
    assertTrue(
      result.exceptionOrNull()?.message.orEmpty().contains("versione non supportata"),
    )
  }

  @Test
  fun zeroOrNegativeVersionIsRejected() = runTest {
    assertTrue(repository().importBackup("""{"version": 0}""").isFailure)
    assertTrue(repository().importBackup("""{"version": -1}""").isFailure)
  }

  @Test
  fun gradeEntryDecodesWithOnlyItsRequiredFields() {
    // Se qualcuno toglie un `= null` da GradeBackupEntry, questo test cade. E' la difesa del
    // disaccoppiamento fra il file e lo schema del database.
    val minimal = """
      {
        "id": "g1",
        "studentId": "student-1",
        "schoolYearId": "2024-2025",
        "subject": "STORIA",
        "valueLabel": "7",
        "date": "2025-03-14",
        "type": "Orale"
      }
    """.trimIndent()

    val entry = json.decodeFromString<GradeBackupEntry>(minimal)

    assertEquals("g1", entry.id)
    assertEquals(null, entry.numericValue)
    assertEquals(null, entry.firstSeenAtMs)
  }

  @Test
  fun importRebuildsTheGradesSnapshot() = runTest {
    stubEmptyStores()
    coEvery { gradeDao.getAll() } returns listOf(grade("g1"), grade("g2"))
    coEvery { gradeDao.getByYearOnce("student-1", "2024-2025") } returns listOf(grade("g1"), grade("g2"))
    val payload = repository().exportBackup().getOrThrow()

    val written = mutableListOf<SnapshotCacheEntity>()
    coEvery { snapshotCacheDao.upsert(capture(written)) } returns Unit

    repository().importBackup(payload).getOrThrow()

    val snapshot = written.firstOrNull { it.cacheKey == "student-1::2024-2025::grades" }
    assertNotNull("lo snapshot dei voti va ricostruito al restore", snapshot)
    val decoded = json.decodeFromString<List<Grade>>(snapshot!!.payload)
    assertEquals(listOf("g1", "g2"), decoded.map { it.id })
  }

  @Test
  fun restoreAcknowledgesImportedGradesButKeepsUnrelatedNotificationsPending() = runTest {
    stubEmptyStores()
    val scope = NotificationScope("student-1", "2025-2026")
    val key = notificationCheckpointCacheKey(scope)
    val existing = grade("known", scope.schoolYearId)
    val pending = grade("pending", scope.schoolYearId)
    val restored = grade("g1", scope.schoolYearId)
    val before = SyncSnapshotPayloads(
      scope = scope, grades = json.encodeToString(listOf(existing.toGrade())), notes = "avviso in sospeso",
    )
    val rows = listOf(existing, pending, restored)
    coEvery { gradeDao.getByYearOnce(scope.studentId, scope.schoolYearId) } returns rows
    coEvery { gradeDao.getAll() } returns listOf(restored)
    coEvery { snapshotCacheDao.getByKey(key) } returns SnapshotCacheEntity(key, encodeNotificationCheckpoint(before), 1)
    val written = mutableListOf<SnapshotCacheEntity>()
    coEvery { snapshotCacheDao.upsert(capture(written)) } answers { assertTrue(transactionRunner.inside) }

    val repo = repository()
    repo.importBackup(repo.exportBackup().getOrThrow()).getOrThrow()
    val checkpoint = requireNotNull(decodeNotificationCheckpoint(written.single { it.cacheKey == key }.payload))
    assertEquals(before.notes, checkpoint.notes)
    val changes = gradeNotificationChanges(json.decodeFromString<List<Grade>>(requireNotNull(checkpoint.grades)), rows.map { it.toGrade() })
    assertEquals(listOf("pending"), changes.newItems.map { it.id })
    assertTrue(changes.updatedItems.isEmpty())
  }

  @Test
  fun aFailurePreparingExternalUpdatesAfterCommitCannotReportARollback() = runTest {
    stubEmptyStores()
    coEvery { customEventDao.getAll() } throws java.io.IOException()
    coEvery { reminders.refreshFromCache() } throws java.io.IOException()
    val result = repository().importBackup(example("8.0.1"))
    assertTrue(result.isSuccess)
    coVerify(exactly = 1) { widget.invalidateDashboard() }
    coVerify(exactly = 1) { reminders.refreshFromCache() }
  }

  @Test
  fun failedPreferencesAfterRoomStillRefreshTheWidgetAndReminders() = runTest {
    stubEmptyStores()
    coEvery { settingsStore.writeSettings(any()) } throws java.io.IOException()
    val failure = repository().importBackup(example("8.0.1")).exceptionOrNull()
    assertTrue(failure is PartialBackupException)
    coVerify(exactly = 0) { timetableTemplateStore.importTemplates(any()) }
    coVerify(exactly = 1) { widget.invalidateDashboard() }
    coVerify(exactly = 1) { reminders.refreshFromCache() }
    coVerify(exactly = 0) { schoolYearStore.selectSchoolYear(any()) }
  }

  @Test
  fun expiredSchoolYearIsNotAnnouncedAsActiveOnPartialImport() = runTest {
    stubEmptyStores()
    every { schoolYearStore.lastSelectedSchoolYear } returns SchoolYearRef(2026, 2027)
    coEvery { timetableTemplateStore.importTemplates(any()) } throws java.io.IOException()
    val failure = repository().importBackup(example("8.0.1")).exceptionOrNull()
    assertTrue(failure is PartialBackupException)
    assertTrue(failure?.message.orEmpty().contains("ora è attivo un altro anno"))
  }

  @Test
  fun failedSettingsWithoutYearOrTimetableOnlyMentionWhatTheFileContains() = runTest {
    stubEmptyStores()
    coEvery { settingsStore.writeSettings(any()) } throws java.io.IOException()
    val result = repository().importBackup("""{"version":1,$emptyBackup}""")
    assertEquals(
      "Ripristino incompleto. Restano da ripristinare le impostazioni. Riprova con lo stesso file per completare il ripristino.",
      result.exceptionOrNull()?.message,
    )
  }

  @Test
  fun importRunsEveryRoomWriteInOneTransaction() = runTest {
    stubEmptyStores()
    coEvery { gradeDao.getAll() } returns listOf(grade("g1"))
    val payload = repository().exportBackup().getOrThrow()

    var gradesWrittenInsideTransaction = false
    coEvery { gradeDao.upsertAll(any()) } answers { gradesWrittenInsideTransaction = transactionRunner.inside }

    repository().importBackup(payload).getOrThrow()

    assertEquals(1, transactionRunner.started)
    assertTrue("i voti vanno scritti dentro la transazione", gradesWrittenInsideTransaction)
    coVerify(exactly = 1) { gradeDao.upsertAll(any()) }
  }

  @Test
  fun exportTakesOnlyTheStudentWhoSignedInAndNamesThemAsOwner() = runTest {
    stubEmptyStores()
    fun history(id: String, student: String, kind: String) =
      ChangeHistoryEntity(id, student, "2024-2025", kind, "item-$id", 1L, "{}")
    val students = listOf("student-2", "student-1")
    // Il primo voto e' di chi usava il telefono prima: era lui, per errore, il proprietario del file.
    coEvery { gradeDao.getAll() } returns students.map { grade("grade-$it", studentId = it) }
    coEvery { seenGradeDao.getAll() } returns students.map { SeenGradeEntity("seen-$it", it, "grade-$it", 1L) }
    coEvery { subjectGoalDao.getAll() } returns students.map { SubjectGoalEntity("goal-$it", it, "STORIA", null, 7.0, 1L) }
    coEvery { homeworkCompletionDao.getAll() } returns students.map { HomeworkCompletionEntity(it, "2024-2025", "hw-$it", true, 1L) }
    listOf(HistoryKindGrade, HistoryKindAgenda, HistoryKindHomework).forEach { kind ->
      coEvery { changeHistoryDao.getAllByKind(kind) } returns students.map { history("$kind-$it", it, kind) }
    }

    val payload = repository().exportBackup().getOrThrow()

    assertFalse("nel file ci sono dati di un altro studente", "student-2" in payload)
    val root = json.parseToJsonElement(payload).jsonObject
    assertEquals("student-1", root.getValue("exportedByStudentId").jsonPrimitive.content)
    listOf("grades", "seenGrades", "subjectGoals", "homeworkCompletions", "gradeHistory", "agendaHistory", "homeworkHistory")
      .forEach { section -> assertEquals(section, 1, root.getValue(section).jsonArray.size) }
  }

  @Test
  fun aBackupOfAnotherStudentWritesNothingUntilTheUserAgrees() = runTest {
    stubEmptyStores()
    val payload = """
      {
        "version": 3,
        "seenGrades": [], "timetableTemplates": {},
        "settings": { "themeMode":"SYSTEM", "networkConfig":{}, "subjectColors": { "STORIA": -65536 } },
        "exportedByStudentId": "student-2",
        "grades": [${legacyGrade("g1", "student-2")}, ${legacyGrade("g2", "student-2")}],
        "homeworkCompletions": []
      }
    """.trimIndent()

    val refused = repository().importBackup(payload).exceptionOrNull()

    assertFalse((refused as OtherStudentBackupException).includesActiveStudent)
    coVerify(exactly = 0) { settingsStore.writeSettings(any()) }
    coVerify(exactly = 0) { timetableTemplateStore.importTemplates(any()) }
    coVerify(exactly = 0) { customEventDao.upsertAll(any()) }
    assertEquals(0, transactionRunner.started)

    val summary = repository().importBackup(payload, acceptOtherStudents = true).getOrThrow()

    // Il file e' tutto del suo proprietario, ma chi importa non ne vedra' nessun voto: va detto.
    assertEquals(2, summary.grades)
    assertEquals(2, summary.skippedForeignStudentGrades)
    coVerify(exactly = 1) { settingsStore.writeSettings(any()) }
  }

  @Test
  fun theQuestionIsNotAskedWhenTheAccountChangedWhileTheFileWasRead() = runTest {
    stubEmptyStores()
    val store = testSessionStore()
    val readStarted = CompletableDeferred<Unit>()
    val releaseRead = CompletableDeferred<Unit>()
    val pending = async {
      repository(store).importBackupFrom(store.accountGuard.authenticationEpoch(), acceptOtherStudents = false) {
        readStarted.complete(Unit)
        releaseRead.await()
        """{"version":3,"exportedByStudentId":"student-2",$emptyBackup}"""
      }
    }
    readStarted.await()
    store.clearAndRun {}
    releaseRead.complete(Unit)

    val failure = pending.await().exceptionOrNull()
    assertTrue("$failure", failure != null && failure !is OtherStudentBackupException)
  }

  @Test
  fun oldPersonalDataCanBelongToSomeoneElseEvenWithMyGradesAlone() = runTest {
    stubEmptyStores()
    val repo = repository().apply { confirmLegacyPersonalData = true }
    val root = json.parseToJsonElement(example("7.17.1")).jsonObject
    val onlyGrades = JsonObject(root.filterKeys { it in setOf("version", "grades", "exportedByStudentId", "seenGrades") } +
      mapOf("settings" to json.parseToJsonElement(json.encodeToString(AppSettings())), "timetableTemplates" to JsonObject(emptyMap())))
    val mixed = JsonObject(onlyGrades + ("customEvents" to root.getValue("customEvents"))).toString()
    val question = repo.importBackup(mixed).exceptionOrNull()
    assertTrue(question is OtherStudentBackupException && question.unknownOwner)
    assertEquals(0, transactionRunner.started)
    coVerify(exactly = 0) { customEventDao.upsertAll(any()) }
    assertEquals(1, repo.importBackup(mixed, acceptOtherStudents = true).getOrThrow().customEvents)
    assertTrue(repo.importBackup(onlyGrades.toString()).isSuccess)
    assertTrue(repo.importBackup(example("8.0.0")).isSuccess)
    assertTrue(repo.importBackup(example("8.0.1")).isSuccess)
  }

  /** Un file della 7.17.1 fatto prima del primo voto non dice di chi e': si chiede. Con un voto di chi importa, no. */
  @Test
  fun personalDataWithoutAnOwnerAreImportedOnlyAfterTheQuestion() = runTest {
    stubEmptyStores()
    val timetable = """"timetableTemplates":{"2026-2027":{"manualOverrides":{},"slots":[{"dayOfWeek":1,"time":"08:00","durationMinutes":60,"subject":"ARTE"}]}}"""

    val question = repository().importBackup("""{"version":3,$header,"grades":[],$timetable}""").exceptionOrNull()

    assertTrue("$question", (question as OtherStudentBackupException).unknownOwner)
    coVerify(exactly = 0) { timetableTemplateStore.importTemplates(any()) }

    val mine = """{"version":3,$header,"exportedByStudentId":"student-1","grades":[${legacyGrade("g1", "student-1")}],$timetable}"""
    assertTrue(repository().importBackup(mine).isSuccess)
  }

  /** L'import aggiunge un voto ai trenta che ci sono: la copia per il confronto li tiene tutti, o tornerebbero nuovi. */
  @Test
  fun aPartialBackupDoesNotMakeTheOtherGradesNewAgain() = runTest {
    stubEmptyStores()
    val saved = (1..30).map { grade("g$it", year = "2025-2026") }
    coEvery { gradeDao.getByYearOnce("student-1", "2025-2026") } returns saved
    val written = mutableListOf<SnapshotCacheEntity>()
    coEvery { snapshotCacheDao.upsert(capture(written)) } returns Unit

    repository().importBackup("""{"version":3,$emptyBackup,"exportedByStudentId":"student-1","grades":[${legacyGrade("g1", "student-1")}]}""").getOrThrow()

    val snapshot = json.parseToJsonElement(written.single { it.cacheKey.endsWith("::grades") }.payload).jsonArray
    assertEquals(saved.map { it.id }, snapshot.map { it.jsonObject.getValue("id").jsonPrimitive.content })
  }

  @Test
  fun aBlankOwnerIsNotAnotherStudent() = runTest {
    stubEmptyStores()
    assertTrue(repository().importBackup("""{"version":3,"exportedByStudentId":"   ",$emptyBackup}""").isSuccess)
  }

  @Test
  fun aBackupOfThePublishedVersionWithMoreStudentsStillImportsAfterTheQuestion() = runTest {
    // Come lo scrive la 7.17.1 su un telefono usato da due studenti: tutti i voti, e il proprietario preso dal primo.
    stubEmptyStores()
    val payload = """
      {
        "version": 3,
        $emptyBackup,
        "exportedByStudentId": "student-2",
        "grades": [${legacyGrade("g1", "student-2")}, ${legacyGrade("g2", "student-1")}, ${legacyGrade("g3", "student-1")}]
      }
    """.trimIndent()
    val restored = slot<List<GradeEntity>>()
    coEvery { gradeDao.upsertAll(capture(restored)) } returns Unit

    val question = repository().importBackup(payload).exceptionOrNull()
    val summary = repository().importBackup(payload, acceptOtherStudents = true).getOrThrow()

    assertTrue((question as OtherStudentBackupException).includesActiveStudent)
    assertEquals(listOf("g1", "g2", "g3"), restored.captured.map { it.id })
    assertEquals(3, summary.grades)
    assertEquals(1, summary.skippedForeignStudentGrades)
  }

  @Test
  fun withoutASignedInStudentNothingIsExportedOrImported() = runTest {
    val signedOut = repository(testSessionStore(session = null))

    assertTrue(signedOut.exportBackup().isFailure)
    assertTrue(signedOut.importBackup("""{"version":3,$emptyBackup}""").isFailure)

    coVerify(exactly = 0) { gradeDao.getAll() }
    coVerify(exactly = 0) { settingsStore.writeSettings(any()) }
  }

  private fun legacyGrade(id: String, studentId: String) =
    """{"id":"$id","studentId":"$studentId","schoolYearId":"2025-2026","subject":"STORIA","valueLabel":"7","date":"2026-03-14","type":"Orale"}"""

  @Test
  fun exportCarriesPeriodsAndSubjectsOfEveryYearWithGrades() = runTest {
    stubEmptyStores()
    coEvery { gradeDao.getAll() } returns listOf(grade("g1"), grade("g2", year = "2025-2026"))
    coEvery { snapshotCacheDao.getByKeys(any()) } returns listOf(
      SnapshotCacheEntity("student-1::2024-2025::periods", """[{"code":"P2","order":2,"description":"Secondo","label":"2","isFinal":false,"startDate":"2025-02-01","endDate":"2025-06-07"}]""", 1L),
      SnapshotCacheEntity("student-1::2025-2026::subjects", """[{"id":"s","description":"STORIA","order":1}]""", 2L),
    )

    val payload = repository().exportBackup().getOrThrow()

    // Le chiavi richieste sono le due sezioni per ognuno dei due anni.
    val requested = slot<List<String>>()
    coVerify { snapshotCacheDao.getByKeys(capture(requested)) }
    assertEquals(
      listOf(
        "student-1::2024-2025::periods",
        "student-1::2024-2025::subjects",
        "student-1::2025-2026::periods",
        "student-1::2025-2026::subjects",
      ),
      requested.captured,
    )
    assertTrue(payload.contains("gradeMetadata"))

    val restored = mutableListOf<SnapshotCacheEntity>()
    coEvery { snapshotCacheDao.upsert(capture(restored)) } returns Unit
    repository().importBackup(payload).getOrThrow()

    assertTrue(restored.any { it.cacheKey == "student-1::2024-2025::periods" })
    assertTrue(restored.any { it.cacheKey == "student-1::2025-2026::subjects" })
  }

  @Test
  fun admittedBlockingSafWriteKeepsLogoutWaitingEvenWhenExportCallerIsCancelled() = runTest {
    stubEmptyStores()
    val sessionStore = testSessionStore()
    val writeStarted = CompletableDeferred<Unit>()
    val releaseWrite = CountDownLatch(1)
    val logoutRequested = CompletableDeferred<Unit>()
    val order = Collections.synchronizedList(mutableListOf<String>())
    val export = async {
      repository(sessionStore).exportBackupTo(sessionStore.accountGuard.authenticationEpoch()) {
        writeStarted.complete(Unit)
        // Like OutputStream.write: ordinary coroutine cancellation cannot interrupt it.
        releaseWrite.await()
        order += "write completed"
      }
    }
    try {
      writeStarted.await()
      export.cancel()
      val logout = async {
        logoutRequested.complete(Unit)
        sessionStore.clearAndRun { order += "logout cleanup" }
      }
      logoutRequested.await()
      assertFalse(logout.isCompleted)
      assertEquals("student-1", sessionStore.readCurrentSession()!!.studentId)
      releaseWrite.countDown()
      export.join()
      logout.await()
      assertEquals(listOf("write completed", "logout cleanup"), order.toList())
      assertEquals(null, sessionStore.readCurrentSession())
    } finally { releaseWrite.countDown() }
  }

  @Test
  fun exportSerializationThatLosesOwnershipCannotOpenTheSafDestination() = runTest {
    stubEmptyStores()
    val sessionStore = testSessionStore()
    val original = sessionStore.readAuthSnapshot()!!
    val readStarted = CompletableDeferred<Unit>()
    val releaseRead = CompletableDeferred<Unit>()
    coEvery { gradeDao.getAll() } coAnswers {
      readStarted.complete(Unit)
      releaseRead.await()
      emptyList()
    }
    var destinationOpened = false
    val export = async { repository(sessionStore).exportBackupTo(sessionStore.accountGuard.authenticationEpoch()) { destinationOpened = true } }
    readStarted.await()
    sessionStore.clearAndRun {}
    sessionStore.writeAuthSnapshot(original.copy(session = original.session!!.copy(studentId = "student-b")))
    releaseRead.complete(Unit)

    assertTrue(export.await().isFailure)
    assertFalse(destinationOpened)
    assertEquals("student-b", sessionStore.readCurrentSession()!!.studentId)
  }

  @Test
  fun importReaderFromPreviousAccountCannotCommitSettingsTemplatesOrRowsToReplacement() = runTest {
    assertSuspendedReaderCannotAdoptReplacement(sameStudent = false)
  }

  @Test
  fun importReaderFromPreviousLoginCannotCommitAfterSameStudentReentry() = runTest {
    assertSuspendedReaderCannotAdoptReplacement(sameStudent = true)
  }

  private suspend fun assertSuspendedReaderCannotAdoptReplacement(sameStudent: Boolean) = kotlinx.coroutines.coroutineScope {
    stubEmptyStores()
    val sessionStore = testSessionStore()
    val original = sessionStore.readAuthSnapshot()!!
    val readStarted = CompletableDeferred<Unit>()
    val releaseRead = CompletableDeferred<Unit>()
    val pendingImport = async {
      repository(sessionStore).importBackupFrom(sessionStore.accountGuard.authenticationEpoch()) {
        readStarted.complete(Unit)
        releaseRead.await()
        """{"version":3,$header,"selectedSchoolYearId":"2024-2025","timetableTemplates":{"2024-2025":{"slots":[],"manualOverrides":{}}}}"""
      }
    }
    readStarted.await()
    sessionStore.clearAndRun {}
    val replacement = if (sameStudent) original else original.copy(session = original.session!!.copy(studentId = "student-b"))
    sessionStore.writeAuthSnapshot(replacement)
    releaseRead.complete(Unit)

    assertTrue(pendingImport.await().isFailure)
    coVerify(exactly = 0) { settingsStore.writeSettings(any()) }
    coVerify(exactly = 0) { schoolYearStore.selectSchoolYear(any()) }
    coVerify(exactly = 0) { timetableTemplateStore.importTemplates(any()) }
    coVerify(exactly = 0) { customEventDao.upsertAll(any()) }
    coVerify(exactly = 0) { seenGradeDao.upsertAll(any()) }
    coVerify(exactly = 0) { subjectGoalDao.upsertAll(any()) }
    coVerify(exactly = 0) { studentScoreDao.upsertAll(any()) }
    coVerify(exactly = 0) { gradeDao.upsertAll(any()) }
    assertEquals(0, transactionRunner.started)
    assertEquals(replacement, sessionStore.readAuthSnapshot())
  }

  @Test
  fun safCallbacksPropagateCancellationAndDoNotTurnItIntoFailureResults() = runTest {
    stubEmptyStores()
    val store = testSessionStore()
    val epoch = store.accountGuard.authenticationEpoch()
    val exporterCancellation = runCatching {
      repository(store).exportBackupTo(epoch) { throw CancellationException("cancelled") }
    }.exceptionOrNull()
    val readerCancellation = runCatching {
      repository(store).importBackupFrom(epoch) { throw CancellationException("cancelled") }
    }.exceptionOrNull()
    assertTrue(exporterCancellation is CancellationException)
    assertTrue(readerCancellation is CancellationException)
    coVerify(exactly = 0) { settingsStore.writeSettings(any()) }
  }

  @Test
  fun cancelledBlockingSafReadCannotCommitItsLatePayload() = runTest {
    stubEmptyStores()
    val readStarted = CompletableDeferred<Unit>()
    val releaseRead = CountDownLatch(1)
    val store = testSessionStore()
    val epoch = store.accountGuard.authenticationEpoch()
    val pending = async {
      repository(store).importBackupFrom(epoch) {
        readStarted.complete(Unit)
        releaseRead.await()
        """{"version":3,$emptyBackup}"""
      }
    }
    try {
      readStarted.await()
      pending.cancel()
      releaseRead.countDown()
      pending.join()
      assertTrue(pending.isCancelled)
      coVerify(exactly = 0) { settingsStore.writeSettings(any()) }
      coVerify(exactly = 0) { timetableTemplateStore.importTemplates(any()) }
      coVerify(exactly = 0) { customEventDao.upsertAll(any()) }
      assertEquals(0, transactionRunner.started)
    } finally { releaseRead.countDown() }
  }

  @Test
  fun cancellationAtRoomReturnStillCompletesTheAdmittedRestore() = runTest {
    stubEmptyStores()
    val committed = CompletableDeferred<Unit>()
    val resume = CompletableDeferred<Unit>()
    transactionRunner.afterCommit = { committed.complete(Unit); resume.await() }
    val pending = async { repository().importBackup(example("8.0.1")) }
    try {
      committed.await()
      pending.cancel()
    } finally { resume.complete(Unit) }
    pending.join()
    assertTrue(pending.isCancelled)
    coVerify(exactly = 1) { settingsStore.writeSettings(any()) }
    coVerify(exactly = 1) { schoolYearStore.selectSchoolYear(any()) }
    coVerify(exactly = 1) { timetableTemplateStore.importTemplates(any()) }
    coVerify(exactly = 1) { widget.invalidateDashboard() }
    coVerify(exactly = 1) { reminders.refreshFromCache() }
  }

  @Test
  fun truncatedUtf8IsReportedAsAnInvalidFileBeforeRoom() = runTest {
    val store = testSessionStore()
    val result = repository(store).importBackupFrom(store.accountGuard.authenticationEpoch()) {
      byteArrayOf(0x7b, 0x22, 0xc3.toByte()).decodeToString(throwOnInvalidSequence = true)
    }
    assertTrue(result.exceptionOrNull() is BackupFileException)
    assertEquals(0, transactionRunner.started)
  }

  @Test
  fun safAndMalformedPayloadFailuresDoNotExposeProviderPathsOrPayloadText() = runTest {
    stubEmptyStores()
    val store = testSessionStore()
    val epoch = store.accountGuard.authenticationEpoch()
    val exported = repository(store).exportBackupTo(epoch) { throw java.io.IOException("content://private/file personal-data") }
    val imported = repository(store).importBackupFrom(epoch) { "personal-data secret malformed payload" }
    assertEquals("Esportazione backup non riuscita.", exported.exceptionOrNull()?.message)
    assertEquals("Il file non è un backup valido o è danneggiato.", imported.exceptionOrNull()?.message)
    // Nelle prove le coroutine ricopiano l'errore e tengono il primo come causa: conta che nessuno dei due riporti i dati.
    for (error in listOf(exported, imported)) generateSequence(error.exceptionOrNull()) { it.cause }.take(5).forEach {
      assertFalse(it.toString(), "personal-data" in it.toString() || "content://" in it.toString())
    }
  }

  @Test
  fun pickerResultFromAnotherAccountCannotOpenAnySafReaderOrWriter() = runTest {
    assertStalePickerDoesNotOpenSaf(sameStudent = false)
  }

  @Test
  fun pickerResultFromPreviousLoginOfSameStudentCannotOpenAnySafReaderOrWriter() = runTest {
    assertStalePickerDoesNotOpenSaf(sameStudent = true)
  }

  private suspend fun assertStalePickerDoesNotOpenSaf(sameStudent: Boolean) {
    val sessionStore = testSessionStore()
    val pickerEpoch = sessionStore.accountGuard.authenticationEpoch()
    val original = sessionStore.readAuthSnapshot()!!
    sessionStore.clearAndRun {}
    val replacement = if (sameStudent) original else original.copy(session = original.session!!.copy(studentId = "student-b"))
    sessionStore.writeAuthSnapshot(replacement)
    var readerOpened = false
    var writerOpened = false

    val export = repository(sessionStore).exportBackupTo(pickerEpoch) { writerOpened = true }
    val imported = repository(sessionStore).importBackupFrom(pickerEpoch) {
      readerOpened = true
      """{"version":3,$emptyBackup}"""
    }

    assertTrue(export.isFailure)
    assertTrue(imported.isFailure)
    assertFalse(readerOpened)
    assertFalse(writerOpened)
    coVerify(exactly = 0) { gradeDao.getAll() }
    coVerify(exactly = 0) { settingsStore.writeSettings(any()) }
    coVerify(exactly = 0) { timetableTemplateStore.importTemplates(any()) }
    coVerify(exactly = 0) { customEventDao.upsertAll(any()) }
    assertEquals(replacement, sessionStore.readAuthSnapshot())
  }

  @Test
  fun realMainLogoutKeepsHeartbeatRunningWhileAnAdmittedSafWriterOwnsTheGate() = runTest {
    withDedicatedMain {
      withBlockedSafWriter { store, _, releaseWrite, order ->
        val sync = mockk<SchoolSyncCoordinator>(relaxed = true)
        val cleaner = mockk<PrivateSessionDataCleaner>(relaxed = true)
        coEvery { cleaner.clear("student-1") } coAnswers { order += "logout cleanup" }
        val auth = SchoolAuthRepository(store, sync, mockk(relaxed = true), cleaner)
        val logoutEntered = CompletableDeferred<Unit>()
        val logout = async(Dispatchers.Main) {
          logoutEntered.complete(Unit)
          auth.logout()
        }
        // This timeout runs on a real clock, independently of the Main thread being tested.
        withContext(Dispatchers.Default) { withTimeout(5_000) { logoutEntered.await() } }
        val heartbeat = async(Dispatchers.Main) { "Main advanced" }
        assertEquals("Main advanced", withContext(Dispatchers.Default) { withTimeout(5_000) { heartbeat.await() } })
        assertFalse(logout.isCompleted)
        assertEquals("student-1", store.readCurrentSession()!!.studentId)

        releaseWrite.countDown()
        logout.await()
        assertEquals(listOf("write completed", "logout cleanup"), order.toList())
        assertEquals(null, store.readCurrentSession())
      }
    }
  }

  @Test
  fun backupAndCoherentSnapshotCaptureOnRealMainNeverWaitSynchronouslyForSafGate() = runTest {
    withDedicatedMain {
      withBlockedSafWriter { store, epoch, releaseWrite, _ ->
        val secondExport = async(Dispatchers.Main) { repository(store).exportBackupTo(epoch) {} }
        val imported = async(Dispatchers.Main) { repository(store).importBackupFrom(epoch) { """{"version":3,$emptyBackup}""" } }
        val captured = async(Dispatchers.Main) {
          val snapshot = store.captureAuthSnapshot()
          val work = store.captureAccountWork(allowOffline = true)
          assertEquals(snapshot.snapshot!!.session, work.session)
          assertEquals(snapshot.lease, work.lease)
          snapshot
        }
        val heartbeat = async(Dispatchers.Main) { "Main advanced" }
        assertEquals("Main advanced", withContext(Dispatchers.Default) { withTimeout(5_000) { heartbeat.await() } })
        assertEquals("student-1", captured.await().snapshot!!.session!!.studentId)
        assertFalse(secondExport.isCompleted)
        assertFalse(imported.isCompleted)

        releaseWrite.countDown()
        assertTrue(secondExport.await().isSuccess)
        assertTrue(imported.await().isSuccess)
        coVerify(exactly = 1) { settingsStore.writeSettings(any()) }
      }
    }
  }

  private suspend fun withDedicatedMain(block: suspend CoroutineScope.() -> Unit) {
    val main = Executors.newSingleThreadExecutor { Thread(it, "cie-backup-test-main") }.asCoroutineDispatcher()
    Dispatchers.setMain(main)
    try { coroutineScope { block() } }
    finally { Dispatchers.resetMain(); main.close() }
  }

  private suspend fun withBlockedSafWriter(
    block: suspend CoroutineScope.(SessionStore, Long, CountDownLatch, MutableList<String>) -> Unit,
  ) = coroutineScope {
    stubEmptyStores()
    val store = testSessionStore()
    val epoch = store.captureAuthSnapshot().authenticationEpoch
    val writeStarted = CompletableDeferred<Unit>()
    val releaseWrite = CountDownLatch(1)
    val order = Collections.synchronizedList(mutableListOf<String>())
    val export = async {
      repository(store).exportBackupTo(epoch) {
        writeStarted.complete(Unit)
        releaseWrite.await()
        order += "write completed"
      }
    }
    try {
      writeStarted.await()
      block(this, store, epoch, releaseWrite, order)
    } finally {
      releaseWrite.countDown()
      withContext(NonCancellable) { export.join() }
    }
  }
}
