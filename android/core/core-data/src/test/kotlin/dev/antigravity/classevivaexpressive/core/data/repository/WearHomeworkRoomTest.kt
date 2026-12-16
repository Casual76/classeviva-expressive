package dev.antigravity.classevivaexpressive.core.data.repository

import androidx.room.Room
import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.database.database.HomeworkCompletionEntity
import dev.antigravity.classevivaexpressive.core.database.database.SchoolDatabase
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheEntity
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.wear.WearHomeworkChange
import dev.antigravity.classevivaexpressive.core.domain.wear.WearScope
import io.mockk.every
import io.mockk.mockk
import java.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class WearHomeworkRoomTest {
  private val app = RuntimeEnvironment.getApplication()
  private val year = SchoolYearRef(2026, 2027)
  private val student = "student-1"
  private val ten = Instant.parse("2026-12-10T10:00:00Z").toEpochMilli()
  private val tick = WearHomeworkChange(WearScope(student, year.id), "hw", ten)
  private val eventKey = yearScopedCacheKey(student, "wear-event:hw", year)

  private fun writer(db: SchoolDatabase) = WearHomeworkWriter(db, SchoolDataRepository(
    json = Json, snapshotCacheDao = db.snapshotCacheDao(), syncMetadataDao = db.syncMetadataDao(),
    customEventDao = db.customEventDao(), studentScoreDao = db.studentScoreDao(),
    downloadRecordDao = db.downloadRecordDao(), seenGradeDao = db.seenGradeDao(), subjectGoalDao = db.subjectGoalDao(),
    changeHistoryDao = db.changeHistoryDao(), gradeDao = db.gradeDao(), agendaDao = db.agendaDao(),
    agendaCategoryOverrideDao = db.agendaCategoryOverrideDao(), homeworkCompletionDao = db.homeworkCompletionDao(),
    absenceDao = db.absenceDao(), communicationDao = db.communicationDao(), attachmentCacheDao = db.attachmentCacheDao(),
    materialDao = db.materialDao(), documentDao = db.documentDao(), syncCoordinator = mockk(), downloadManager = mockk(),
    sessionStore = testSessionStore(), schoolYearStore = mockk { every { currentSchoolYearRef() } returns year },
    timetableTemplateStore = mockk(), capabilityResolver = mockk(), predictiveTimetableUseCase = mockk(),
    externalDashboardInvalidators = emptySet(), context = app, reminderRefresher = SchoolReminderRefresher.NoOp,
  ))

  private suspend fun SchoolDatabase.useDatabase(block: suspend (SchoolDatabase) -> Unit) {
    try { block(this) } finally { close() }
  }

  private suspend fun seed(db: SchoolDatabase) {
    val items = listOf(Homework("hw", "Arte", "Disegno", "2026-12-11"))
    db.snapshotCacheDao().upsert(SnapshotCacheEntity(
      yearScopedCacheKey(student, HomeworkSection, year), Json.encodeToString(items), ten,
    ))
  }

  @Test fun wristDoneAtTenPhoneUndoneAtElevenReconnectAtNoon() = runBlocking {
    Room.inMemoryDatabaseBuilder(app, SchoolDatabase::class.java).build().useDatabase { db ->
      seed(db)
      val phone = HomeworkCompletionEntity(student, year.id, "hw", false, ten + 3_600_000)
      db.homeworkCompletionDao().upsert(phone)
      android.os.SystemClock.setCurrentTimeMillis(ten + 2 * 3_600_000L)
      val writer = writer(db)
      assertFalse(writer.save(tick, "offline", true))
      assertEquals(phone, db.homeworkCompletionDao().getAll().single())
      assertNull(db.snapshotCacheDao().getByKey(eventKey))
      assertTrue(writer.save(tick.copy(revision = phone.updatedAtEpochMillis - 2_000), "skew", true))
      assertTrue(db.homeworkCompletionDao().getAll().single().done)
    }
  }

  @Test fun futureRevisionIsBoundedInBothRowsAndDoesNotBlockLaterChoices() = runBlocking {
    Room.inMemoryDatabaseBuilder(app, SchoolDatabase::class.java).build().useDatabase { db ->
      seed(db)
      val writer = writer(db)
      val before = System.currentTimeMillis()
      assertTrue(writer.save(tick.copy(revision = Long.MAX_VALUE), "ahead", true))
      val saved = db.homeworkCompletionDao().getAll().single().updatedAtEpochMillis
      assertTrue(saved in (before + 5_000)..(System.currentTimeMillis() + 5_000))
      assertEquals(saved, db.snapshotCacheDao().getByKey(eventKey)?.updatedAtEpochMillis)
      db.homeworkCompletionDao().upsert(HomeworkCompletionEntity(student, year.id, "hw", false, saved + 60_000))
      assertFalse(writer.save(tick.copy(revision = Long.MAX_VALUE), "ahead-again", true))
      assertFalse(db.homeworkCompletionDao().getAll().single().done)
    }
  }

  @Test fun journalFailureRollsBackTickAndTwoOfflineChoicesKeepTheirOriginalTimes() = runBlocking {
    Room.inMemoryDatabaseBuilder(app, SchoolDatabase::class.java).build().useDatabase { db ->
      seed(db)
      val writer = writer(db)
      val sql = db.openHelper.writableDatabase
      sql.execSQL("""CREATE TRIGGER reject_event BEFORE INSERT ON snapshot_cache
        BEGIN SELECT RAISE(ABORT, 'journal unavailable'); END""")
      val error = runCatching { writer.save(tick, "done", true) }.exceptionOrNull()
      assertTrue(error.toString(), error?.message?.contains("journal unavailable") == true)
      assertTrue(db.homeworkCompletionDao().getAll().isEmpty())
      assertNull(db.snapshotCacheDao().getByKey(eventKey))
      sql.execSQL("DROP TRIGGER reject_event")
      assertTrue(writer.save(tick, "done", true))
      val second = tick.copy(revision = ten + 60_000)
      assertTrue(writer.save(second, "undo", false))
      assertEquals(HomeworkCompletionEntity(student, year.id, "hw", false, second.revision),
        db.homeworkCompletionDao().getAll().single())
      assertEquals("undo", db.snapshotCacheDao().getByKey(eventKey)?.payload)
    }
  }

  @Test fun redeliveryAfterReopeningDatabaseAcknowledgesWithoutOverwritingLaterPhoneChoice() = runBlocking {
    fun open() = Room.databaseBuilder(app, SchoolDatabase::class.java, "redelivery.db").build()
    val phone = HomeworkCompletionEntity(student, year.id, "hw", false, ten + 3_600_000)
    open().useDatabase { db ->
      seed(db)
      assertTrue(writer(db).save(tick, "done", true))
      db.homeworkCompletionDao().upsert(phone)
    }
    open().useDatabase { db ->
      assertTrue(writer(db).save(tick, "done", true))
      assertEquals(phone, db.homeworkCompletionDao().getAll().single())
    }
  }
}
