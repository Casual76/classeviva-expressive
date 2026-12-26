package dev.antigravity.classevivaexpressive.core.data.sync

import androidx.room.Room
import dev.antigravity.classevivaexpressive.core.data.repository.HistoryKindHomework
import dev.antigravity.classevivaexpressive.core.data.repository.HomeworkDedicatedSection
import dev.antigravity.classevivaexpressive.core.data.repository.HomeworkSection
import dev.antigravity.classevivaexpressive.core.data.repository.yearScopedCacheKey
import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.database.database.RoomBackupTransactionRunner
import dev.antigravity.classevivaexpressive.core.database.database.SchoolDatabase
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheEntity
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItemVersion
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSource
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class HomeworkTransactionTest {
  private val year = SchoolYearRef(2026, 2027)
  private val before = Homework("hw-42", "Arte", "Disegno", "2026-10-27", source = HomeworkSource.DEDICATED)
  private val after = before.copy(dueDate = "2026-10-28")
  private fun key(section: String) = yearScopedCacheKey("student-1", section, year)

  private suspend fun withDatabase(block: suspend (SchoolDatabase) -> Unit) {
    val db = Room.databaseBuilder(RuntimeEnvironment.getApplication(), SchoolDatabase::class.java, "compiti.db").build()
    try { block(db) } finally { db.close() }
  }

  private fun coordinator(db: SchoolDatabase) = SchoolSyncCoordinator(
    json = Json,
    restClient = mockk(relaxed = true) {
      coEvery { getHomeworksSection() } returns listOf(after)
      coEvery { getAgenda(any(), any()) } returns emptyList()
    },
    portalClient = mockk(), sessionStore = testSessionStore(),
    schoolYearStore = mockk {
      every { observeSelectedSchoolYear() } returns flowOf(year)
      every { currentSchoolYearRef() } returns year
    },
    timetableTemplateStore = mockk(), snapshotCacheDao = db.snapshotCacheDao(), syncMetadataDao = db.syncMetadataDao(),
    gradeDao = db.gradeDao(), agendaDao = db.agendaDao(), changeHistoryDao = db.changeHistoryDao(),
    absenceDao = db.absenceDao(), communicationDao = db.communicationDao(), materialDao = db.materialDao(),
    documentDao = db.documentDao(), privateAssetStore = mockk(), predictiveTimetableUseCase = mockk(),
    customEventDao = db.customEventDao(), studentScoreDao = db.studentScoreDao(), settingsStore = mockk(),
  ).also { it.homeworkTransactions = RoomBackupTransactionRunner(db) }

  @Test
  fun interruptedHomeworkWriteLeavesOneDeadlineAfterReopeningOffline() = runBlocking {
    val copies = listOf(HomeworkDedicatedSection, HomeworkSection)
    val saved = copies.map {
      SnapshotCacheEntity(key(it), Json.encodeToString(listOf(before)), 1L)
    }
    withDatabase { db -> saved.forEach { db.snapshotCacheDao().upsert(it) } }
    val failures = listOf("change_history") + copies.map { "snapshot_cache WHEN NEW.cacheKey = '${key(it)}'" }
    for (target in failures) {
      withDatabase { db ->
        db.openHelper.writableDatabase.execSQL("""
          CREATE TRIGGER interrompi AFTER INSERT ON $target
          BEGIN SELECT RAISE(ABORT, 'scrittura interrotta'); END
        """.trimIndent())
        val status = coordinator(db).refreshSections(force = true, sections = setOf(HomeworkSection))
        assertEquals(target, listOf(HomeworkSection), status.failedSections)
      }
      withDatabase { db ->
        assertEquals(target, saved.toSet(), db.snapshotCacheDao().getByKeys(copies.map(::key)).toSet())
        assertTrue(target, db.changeHistoryDao().getAllByKind(HistoryKindHomework).isEmpty())
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER interrompi")
      }
    }
    withDatabase { db -> assertEquals(listOf(after), coordinator(db).refreshHomeworks(force = true)) }
    withDatabase { db ->
      assertEquals(Json.encodeToString(listOf(after)), db.snapshotCacheDao().getByKey(key(HomeworkDedicatedSection))?.payload)
      val version = db.changeHistoryDao().getAllByKind(HistoryKindHomework).single()
      assertEquals(before.dueDate, Json.decodeFromString<AgendaItemVersion>(version.payload).date)
    }
  }
}
