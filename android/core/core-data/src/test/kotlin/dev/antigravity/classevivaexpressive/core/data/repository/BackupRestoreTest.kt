package dev.antigravity.classevivaexpressive.core.data.repository

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import dev.antigravity.classevivaexpressive.core.data.notifications.NotificationScope
import dev.antigravity.classevivaexpressive.core.data.notifications.SyncSnapshotPayloads
import dev.antigravity.classevivaexpressive.core.data.notifications.encodeNotificationCheckpoint
import dev.antigravity.classevivaexpressive.core.data.notifications.notificationCheckpointCacheKey
import dev.antigravity.classevivaexpressive.core.data.sync.observePersistedSyncStatus
import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.database.database.CustomEventEntity
import dev.antigravity.classevivaexpressive.core.database.database.RoomBackupTransactionRunner
import dev.antigravity.classevivaexpressive.core.database.database.SchoolDatabase
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheEntity
import dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore
import dev.antigravity.classevivaexpressive.core.datastore.SettingsStore
import dev.antigravity.classevivaexpressive.core.datastore.TimetableTemplateStore
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.CustomEvent
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearSelectionPolicy
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.ThemeMode
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class BackupRestoreTest {
  @get:Rule val folder = TemporaryFolder()
  private val app = RuntimeEnvironment.getApplication()
  private val years = SchoolYearSelectionPolicy.available(LocalDate.now())
  private val year = "2025-2026"
  private val original = AppSettings(amoledEnabled = true, subjectColors = mapOf("arte" to 123))
  private val scope = NotificationScope("student-1", year)
  private val checkpoint = SnapshotCacheEntity(
    notificationCheckpointCacheKey(scope), encodeNotificationCheckpoint(SyncSnapshotPayloads(grades = "[]", scope = scope)), 1L,
  )
  private val corrected = TemplateSlot(1, "08:00", durationMinutes = 60, subject = "STORIA")
  private val event = CustomEvent("e1", "Da conservare", "", "", "2026-03-16")
  private val saved = CustomEventEntity(event.id, Json.encodeToString(event), event.date, null)
  private val file = requireNotNull(javaClass.getResourceAsStream("/backup/8.0.1.json")).bufferedReader().use { it.readText() }
    .replace(""""selectedSchoolYearId":"2025-2026"""", """"selectedSchoolYearId":"${years.last().id}"""")

  private fun contextWithFiles(directory: File): Context = object : ContextWrapper(app) {
    override fun getApplicationContext(): Context = this
    override fun getFilesDir(): File = directory
  }

  private inner class Phone(val files: File, name: String) {
    val db = Room.databaseBuilder(app, SchoolDatabase::class.java, name).build()
    val context = contextWithFiles(files)
    val settings = SettingsStore(context)
    val selection = SchoolYearStore(context)
    val timetable = TimetableTemplateStore(context)
    val repo = DefaultAppBackupRepository(
      Json { ignoreUnknownKeys = true; encodeDefaults = true }, settings, selection, timetable,
      db.customEventDao(), db.seenGradeDao(), db.subjectGoalDao(), db.studentScoreDao(), db.gradeDao(),
      db.changeHistoryDao(), db.snapshotCacheDao(), RoomBackupTransactionRunner(db), testSessionStore(),
      db.homeworkCompletionDao(), emptySet(), app, SchoolReminderRefresher.NoOp,
    )

    suspend fun seed() {
      settings.writeSettings(original)
      selection.selectSchoolYear(years.first())
      timetable.writeOverride(year, "1:08:00", corrected)
      db.customEventDao().upsert(saved)
      db.snapshotCacheDao().upsert(checkpoint)
    }

    suspend fun checkOriginal(reason: String) {
      assertEquals(reason, original, settings.readSettings())
      assertEquals(reason, checkpoint, db.snapshotCacheDao().getByKey(checkpoint.cacheKey))
      assertEquals(reason, years.first(), selection.selectedSchoolYear())
      assertEquals(reason, corrected, timetable.readAllTemplates().getValue(year).manualOverrides["1:08:00"])
      assertEquals(reason, listOf(saved), db.customEventDao().getAll())
      assertTrue(reason, db.gradeDao().getAll().isEmpty())
      assertTrue(reason, db.studentScoreDao().getAll().isEmpty())
      assertTrue(reason, db.subjectGoalDao().getAll().isEmpty())
      assertTrue(reason, db.homeworkCompletionDao().getAll().isEmpty())
    }

    suspend fun checkImported() {
      assertEquals(ThemeMode.DARK, settings.readSettings().themeMode)
      assertEquals(years.last(), selection.selectedSchoolYear())
      assertEquals("ARTE", timetable.readAllTemplates().getValue(year).manualOverrides.getValue("1:08:00").subject)
      assertEquals("Disegno", Json.decodeFromString<CustomEvent>(db.customEventDao().getAll().single().payload).title)
      assertEquals("g1", db.gradeDao().getAll().single().id)
      assertTrue(db.homeworkCompletionDao().getAll().single().done)
    }
  }

  // I DataStore non si possono aprire due volte nello stesso processo. Si riaprono copie dei byte rimasti.
  private suspend fun reopen(first: Phone, name: String, check: suspend Phone.() -> Unit) {
    first.db.close()
    val copy = folder.newFolder()
    first.files.copyRecursively(copy, overwrite = true)
    val next = Phone(copy, name)
    try { next.check() } finally { next.db.close() }
  }

  @Test
  fun brokenEventOrScoreCannotReplaceTheSameIdOnDisk() = runBlocking {
    val name = "stesso-id.db"
    val phone = Phone(folder.newFolder(), name)
    phone.seed()
    phone.repo.importBackup(file).getOrThrow()
    val events = phone.db.customEventDao().getAll()
    val scores = phone.db.studentScoreDao().getAll()
    val root = Json.parseToJsonElement(file).jsonObject
    for (section in listOf("customEvents", "scoreSnapshots")) {
      val row = root.getValue(section).jsonArray.single().jsonObject
      val broken = JsonObject(row + ("payload" to JsonPrimitive("{}")))
      val damaged = JsonObject(root + (section to JsonArray(listOf(broken))))
      assertTrue(phone.repo.importBackup(damaged.toString()).isFailure)
    }
    reopen(phone, name) {
      checkImported()
      assertEquals(events, db.customEventDao().getAll())
      assertEquals(scores, db.studentScoreDao().getAll())
    }
  }

  @Test
  fun ordinaryPreferenceKeysAloneContainTheRestoreAndALogoutClearsThem() = runBlocking {
    val name = "ritorno.db"
    val phone = Phone(folder.newFolder(), name)
    phone.seed()
    phone.repo.importBackup(file).getOrThrow()
    val copy = folder.newFolder()
    phone.files.copyRecursively(copy, overwrite = true)
    val context = contextWithFiles(copy)
    val settings = SettingsStore(context)
    val timetable = TimetableTemplateStore(context)
    assertEquals(ThemeMode.DARK, settings.readSettings().themeMode)
    assertEquals(years.last(), SchoolYearStore(context).selectedSchoolYear())
    assertEquals("ARTE", timetable.readAllTemplates().getValue(year).manualOverrides.getValue("1:08:00").subject)
    settings.update { it.copy(subjectColors = emptyMap()) }
    timetable.writeAllTemplates(emptyMap())
    phone.db.close()
    val nextFiles = folder.newFolder()
    copy.copyRecursively(nextFiles, overwrite = true)
    val next = Phone(nextFiles, name)
    try {
      assertTrue(next.timetable.readAllTemplates().isEmpty())
      assertTrue(next.settings.readSettings().subjectColors.isEmpty())
    } finally { next.db.close() }
  }

  @Test
  fun aFileWithoutYearOrTimetableLeavesBothAlone() = runBlocking {
    val name = "secondo.db"
    val phone = Phone(folder.newFolder(), name)
    phone.repo.importBackup(file).getOrThrow()
    phone.repo.importBackup("""{"version":1,"settings":{"themeMode":"DARK","networkConfig":{}},"seenGrades":[],"timetableTemplates":{}}""").getOrThrow()
    reopen(phone, name) { checkImported() }
  }

  /** Con le ore del ripristino la pagina diceva «Aggiornato adesso» accanto a un aggiornamento non riuscito. */
  @Test
  fun aRestoreNeverCountsAsAnUpdateFromTheRegister() = runBlocking {
    val exportedAt = 1_773_660_000_000L
    val gradesKey = yearScopedCacheKey("student-1", GradesSection, SchoolYearRef(2025, 2026))
    val periodsKey = yearScopedCacheKey("student-1", PeriodsSection, SchoolYearRef(2025, 2026))
    val root = Json.parseToJsonElement(file).jsonObject - "gradeMetadata"
    fun dated(time: Long) = JsonObject(root + ("exportedAtEpochMillis" to JsonPrimitive(time))).toString()
    suspend fun lastUpdate(name: String, readAt: Long?, backup: String): Long? {
      val phone = Phone(folder.newFolder(), name)
      try {
        if (readAt != null) phone.db.snapshotCacheDao().upsert(SnapshotCacheEntity(gradesKey, "[]", readAt))
        phone.repo.importBackup(backup).getOrThrow()
        assertTrue("g1" in phone.db.snapshotCacheDao().getByKey(gradesKey)!!.payload)
        return observePersistedSyncStatus(phone.db.snapshotCacheDao(), "student-1", SchoolYearRef(2025, 2026)).first()
          .status.lastSuccessfulSyncEpochMillis
      } finally { phone.db.close() }
    }

    assertEquals("telefono vuoto: l'ora del file", exportedAt, lastUpdate("vuoto.db", null, dated(exportedAt)))
    assertEquals("resta l'ultima lettura vera", 5_000L, lastUpdate("letto.db", 5_000L, dated(exportedAt)))
    assertEquals("un file senza ora non ne inventa una", null, lastUpdate("senza-ora.db", null, dated(0L)))
    val before = System.currentTimeMillis()
    val ahead = lastUpdate("avanti.db", null, dated(before + 86_400_000L))!!
    assertTrue("un orologio avanti non porta nel futuro", ahead <= System.currentTimeMillis())
    assertEquals("dopo un file senza ora vale quella del successivo", exportedAt, lastUpdate("due-file.db", 0L, dated(exportedAt)))
    for (time in listOf(0L, exportedAt, before + 86_400_000L)) {
      val periods = GradeMetadataBackupEntry("student-1", year, PeriodsSection, "[]", time)
      val withPeriods = JsonObject(root + ("gradeMetadata" to Json.encodeToJsonElement(listOf(periods))))
      val phone = Phone(folder.newFolder(), "periodi-$time.db")
      try {
        phone.db.snapshotCacheDao().upsert(SnapshotCacheEntity(periodsKey, "[]", 5_000L))
        phone.repo.importBackup(withPeriods.toString()).getOrThrow()
        val kept = phone.db.snapshotCacheDao().getByKey(periodsKey)!!.updatedAtEpochMillis
        assertEquals("anche per i periodi resta la lettura vera, file del $time", 5_000L, kept)
      } finally { phone.db.close() }
    }
  }

  @Test
  fun aNewExportKeepsAllFieldsOfThe801File() = runBlocking {
    val phone = Phone(folder.newFolder(), "formato.db")
    try {
      phone.repo.importBackup(file).getOrThrow()
      val exported = phone.repo.exportBackup().getOrThrow()
      fun contents(text: String) = Json.parseToJsonElement(text).jsonObject - "exportedAtEpochMillis"
      assertEquals(contents(file), contents(exported))
    } finally { phone.db.close() }
  }

  @Test
  fun failedPreferencesLeaveOnlyTheCompletedWritesOnDisk() = runBlocking {
    for ((index, stop) in listOf("settings", "school_year", "timetable").withIndex()) {
      val name = "partial-$index.db"
      val phone = Phone(folder.newFolder(), name)
      phone.seed()
      val blocked = "datastore/classeviva_$stop.preferences_pb.preferences_pb.tmp"
      assertTrue(File(phone.files, "$blocked/piena").mkdirs())
      val message = phone.repo.importBackup(file).exceptionOrNull()?.message.orEmpty()
      val pending = listOf("le impostazioni, l’anno scolastico e l’orario", "l’anno scolastico e l’orario", "l’orario")
      assertTrue(stop, message.startsWith("Ripristino incompleto."))
      assertTrue(stop, message.contains("i voti"))
      assertTrue(stop, message.contains("gli eventi"))
      assertTrue(stop, message.contains("gli obiettivi"))
      assertTrue(stop, message.contains("da ripristinare " + pending[index] + "."))
      assertTrue(stop, message.contains("riprova con lo stesso file", ignoreCase = true))
      reopen(phone, name) {
        assertEquals("g1", db.gradeDao().getAll().single().id)
        assertEquals("Disegno", Json.decodeFromString<CustomEvent>(db.customEventDao().getAll().single().payload).title)
        assertEquals(if (index == 0) original.themeMode else ThemeMode.DARK, settings.readSettings().themeMode)
        assertEquals(if (index < 2) years.first() else years.last(), selection.selectedSchoolYear())
        assertEquals(corrected, timetable.readAllTemplates().getValue(year).manualOverrides["1:08:00"])
        assertTrue(File(files, blocked).deleteRecursively())
        repo.importBackup(file).getOrThrow()
        checkImported()
      }
    }
  }

  @Test
  fun interruptedRoomWritesLeaveEverythingIntactEvenAfterRestart() = runBlocking {
    val inserts = listOf(
      "custom_events", "seen_grades", "subject_goals", "student_score_snapshots", "grades",
      "change_history WHEN NEW.itemKind = 'grade'", "change_history WHEN NEW.itemKind = 'agenda'",
      "change_history WHEN NEW.itemKind = 'homework'", "homework_completions",
      "snapshot_cache WHEN NEW.cacheKey LIKE '%::subjects'", "snapshot_cache WHEN NEW.cacheKey LIKE '%::grades'",
      "snapshot_cache WHEN NEW.cacheKey LIKE '%::notification_checkpoint'",
    )
    for ((index, stop) in inserts.withIndex()) {
      val name = "stop-$index.db"
      val phone = Phone(folder.newFolder(), name)
      phone.seed()
      phone.db.openHelper.writableDatabase.execSQL("""
        CREATE TRIGGER interrompi AFTER INSERT ON $stop
        BEGIN SELECT RAISE(ABORT, 'scrittura interrotta'); END
      """.trimIndent())
      assertTrue(stop, phone.repo.importBackup(file).isFailure)
      phone.checkOriginal(stop)
      reopen(phone, name) { checkOriginal(stop) }
    }
  }

  @Test
  fun committedDataSurviveRestartRepeatedRestoreAndSubsequentEdits() = runBlocking {
    val name = "completo.db"
    val phone = Phone(folder.newFolder(), name)
    phone.seed()
    phone.repo.importBackup(file).getOrThrow()
    reopen(phone, name) {
      checkImported()
      repo.importBackup(file).getOrThrow()
      checkImported()
      settings.update { it.copy(hapticsEnabled = false) }
      timetable.writeOverride(year, "1:08:00", corrected)
      selection.selectSchoolYear(years.first())
      assertEquals(ThemeMode.DARK, settings.readSettings().themeMode)
      assertEquals(years.first(), selection.selectedSchoolYear())
      assertEquals(corrected, timetable.readAllTemplates().getValue(year).manualOverrides["1:08:00"])
    }
  }

  @Test
  fun oldMovesSurviveTwoImportsAndAReopenWithoutFoldingModernMoves() = runBlocking {
    for (version in listOf("7.17.1", "8.0.0", "8.0.1")) {
      val name = "moves-$version.db"
      val phone = Phone(folder.newFolder(), name)
      val text = requireNotNull(javaClass.getResourceAsStream("/backup/$version.json")).bufferedReader().use { it.readText() }
      repeat(2) { phone.repo.importBackup(text).getOrThrow() }
      reopen(phone, name) {
        val expected = when (version) {
          "7.17.1" -> mapOf("1:08:00" to "10:00")
          "8.0.0" -> mapOf("1:08:00" to "09:00", "1:09:00" to "10:00")
          else -> mapOf("1:08:00" to "08:00")
        }
        assertEquals(expected, timetable.readAllTemplates().getValue(year).manualOverrides.mapValues { it.value.time })
        assertEquals("e1", db.customEventDao().getAll().single().id)
        assertEquals("g1", db.gradeDao().getAll().single().id)
        assertEquals("g1", db.seenGradeDao().getAll().single().gradeId)
        assertEquals("ARTE", db.subjectGoalDao().getAll().single().subject)
        assertEquals(1, db.studentScoreDao().getAll().size)
        for (kind in listOf(HistoryKindGrade, HistoryKindAgenda, HistoryKindHomework)) {
          assertEquals(1, db.changeHistoryDao().getAllByKind(kind).size)
        }
        assertEquals(if (version == "7.17.1") 0 else 1, db.homeworkCompletionDao().getAll().size)
      }
    }
  }
}
