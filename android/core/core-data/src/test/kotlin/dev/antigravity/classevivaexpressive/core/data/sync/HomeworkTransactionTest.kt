package dev.antigravity.classevivaexpressive.core.data.sync

import androidx.room.Room
import dev.antigravity.classevivaexpressive.core.data.notifications.NotificationScope
import dev.antigravity.classevivaexpressive.core.data.notifications.planSchoolReminders
import dev.antigravity.classevivaexpressive.core.data.repository.AgendaSection
import dev.antigravity.classevivaexpressive.core.data.repository.HistoryKindAgenda
import dev.antigravity.classevivaexpressive.core.data.repository.HistoryKindHomework
import dev.antigravity.classevivaexpressive.core.data.repository.HomeworkDedicatedSection
import dev.antigravity.classevivaexpressive.core.data.repository.HomeworkSection
import dev.antigravity.classevivaexpressive.core.data.repository.yearScopedCacheKey
import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.database.database.AgendaCategoryOverrideEntity
import dev.antigravity.classevivaexpressive.core.database.database.RoomBackupTransactionRunner
import dev.antigravity.classevivaexpressive.core.database.database.SchoolDatabase
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheEntity
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItemVersion
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSource
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationPreferences
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.time.LocalDateTime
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

  private fun coordinator(db: SchoolDatabase, agenda: List<AgendaItem> = emptyList()) = SchoolSyncCoordinator(
    json = Json,
    restClient = mockk(relaxed = true) {
      coEvery { getHomeworksSection() } returns listOf(after)
      coEvery { getAgenda(any(), any()) } returns agenda
    },
    portalClient = mockk(), sessionStore = testSessionStore(),
    schoolYearStore = mockk {
      every { observeSelectedSchoolYear() } returns flowOf(year)
      every { currentSchoolYearRef() } returns year
    },
    timetableTemplateStore = mockk(relaxed = true), snapshotCacheDao = db.snapshotCacheDao(), syncMetadataDao = db.syncMetadataDao(),
    gradeDao = db.gradeDao(), agendaDao = db.agendaDao(), changeHistoryDao = db.changeHistoryDao(),
    absenceDao = db.absenceDao(), communicationDao = db.communicationDao(), materialDao = db.materialDao(),
    documentDao = db.documentDao(), privateAssetStore = mockk(), predictiveTimetableUseCase = mockk(relaxed = true),
    customEventDao = db.customEventDao(), studentScoreDao = db.studentScoreDao(), settingsStore = mockk(),
  ).also { it.snapshotTransactions = RoomBackupTransactionRunner(db) }

  @Test
  fun onlyAnotherKnownSubjectClearsTheChoiceTogetherWithTheAgenda() = runBlocking {
    val student = "student-1"
    val storia = AgendaItem("A", "Verifica", "", "2026-10-27", subject = "Storia", category = AgendaCategory.ASSESSMENT)
    val choice = AgendaCategoryOverrideEntity(student, year.id, "A", "EVENT", 1L)
    val otherYear = choice.copy(schoolYearId = "2025-2026")
    val otherStudent = choice.copy(studentId = "student-2")
    withDatabase { db ->
      val choices = db.agendaCategoryOverrideDao()
      suspend fun refresh(item: AgendaItem) =
        coordinator(db, listOf(item)).refreshSections(force = true, sections = setOf(AgendaSection))
      assertTrue(refresh(storia).failedSections.isEmpty())
      for (row in listOf(choice, otherYear, otherStudent)) choices.upsert(row)
      // L'id remoto B era già stato salvato come A nelle copie precedenti.
      for (subject in listOf(" STORIA ", null, "Fisica", "Materia non specificata", "Storia")) {
        assertTrue(refresh(storia.copy(id = "B", subject = subject)).failedSections.isEmpty())
        assertEquals(setOf(choice, otherYear), choices.getByStudent(student).toSet())
      }
      val physics = storia.copy(id = "B", title = "Dinamica", subject = "Fisica")
      db.openHelper.writableDatabase.execSQL("""
        CREATE TRIGGER interrompi AFTER INSERT ON snapshot_cache WHEN NEW.cacheKey = '${key(AgendaSection)}'
        BEGIN SELECT RAISE(ABORT, 'scrittura interrotta'); END
      """.trimIndent())
      assertTrue(AgendaSection in refresh(physics).failedSections)
      assertEquals("Storia", db.agendaDao().getByYearOnce(student, year.id).single().subject)
      assertEquals(setOf(choice, otherYear), choices.getByStudent(student).toSet())
      db.openHelper.writableDatabase.execSQL("DROP TRIGGER interrompi")
      assertTrue(refresh(physics).failedSections.isEmpty())
      assertEquals(listOf(otherYear), choices.getByStudent(student))
      assertEquals(listOf(otherStudent), choices.getByStudent(otherStudent.studentId))
      assertTrue(db.changeHistoryDao().getAllByKind(HistoryKindAgenda).any { it.itemId == "A" })
      val payload = checkNotNull(db.snapshotCacheDao().getByKey(key(AgendaSection))).payload
      val items = Json.decodeFromString<List<AgendaItem>>(payload)
      assertEquals("A", items.single().id)
      val plan = planSchoolReminders(
        NotificationScope(student, year.id), items, emptyList(), NotificationPreferences(),
        LocalDateTime.of(2026, 10, 26, 10, 0), overrides = choices.getByStudent(student).filter { it.schoolYearId == year.id },
      )
      assertTrue(plan.toSchedule.single().content.title.contains("Fisica"))
    }
  }

  @Test
  fun aMergedHomeworkOfAnotherSubjectCannotInheritEvent() = runBlocking {
    withDatabase { db ->
      val saved = after.copy(subject = "Storia")
      db.snapshotCacheDao().upsert(SnapshotCacheEntity(key(HomeworkSection), Json.encodeToString(listOf(saved)), 1L))
      val choice = AgendaCategoryOverrideEntity("student-1", year.id, "homework-hw-42", "EVENT", 1L)
      val other = choice.copy(agendaItemId = "hw-42")
      val choices = db.agendaCategoryOverrideDao()
      choices.upsert(choice)
      choices.upsert(other)
      assertEquals(listOf(after), coordinator(db).refreshHomeworks(force = true))
      assertEquals(listOf(other), choices.getByStudent("student-1"))
      val plan = planSchoolReminders(
        NotificationScope("student-1", year.id), emptyList(), listOf(after), NotificationPreferences(),
        LocalDateTime.of(2026, 10, 26, 10, 0), overrides = choices.getByStudent("student-1"),
      )
      assertEquals("school:homework:student-1:hw-42:2026-10-28", plan.toSchedule.single().id)
    }
  }

  @Test
  fun oldSubjectlessEventStillRingsAsChosenAfterTheFirstRefresh() = runBlocking {
    val old = """[{"id":"A","title":"Prova","subtitle":"","date":"2026-10-27","category":"EVENT"}]"""
    val item = Json.decodeFromString<List<AgendaItem>>(old).single()
    val key = key(AgendaSection)
    val student = "student-1"
    withDatabase { db ->
      coordinator(db, listOf(item)).refreshSections(true, setOf(AgendaSection))
      db.snapshotCacheDao().upsert(SnapshotCacheEntity(key, old, 1L))
      db.agendaCategoryOverrideDao().upsert(AgendaCategoryOverrideEntity(student, year.id, "A", "ASSESSMENT", 1L))
    }
    withDatabase { db ->
      val result = coordinator(db, listOf(item.copy(id = "B"))).refreshSections(true, setOf(AgendaSection))
      assertTrue(result.failedSections.isEmpty())
      val updated = checkNotNull(db.snapshotCacheDao().getByKey(key)).payload
      val plan = planSchoolReminders(
        NotificationScope(student, year.id), Json.decodeFromString<List<AgendaItem>>(updated), emptyList(),
        NotificationPreferences(), LocalDateTime.of(2026, 10, 26, 10, 0), overrides = db.agendaCategoryOverrideDao().getByStudent(student),
      )
      assertEquals("school:assessment:student-1:A:2026-10-27", plan.toSchedule.single().id)
    }
  }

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
