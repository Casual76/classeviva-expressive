package dev.antigravity.classevivaexpressive.core.data.repository

import androidx.room.Room
import dev.antigravity.classevivaexpressive.core.database.database.CommunicationEntity
import dev.antigravity.classevivaexpressive.core.database.database.SchoolDatabase
import dev.antigravity.classevivaexpressive.core.database.database.SchoolDatabaseMigrations
import dev.antigravity.classevivaexpressive.core.database.database.SyncMetadataEntity
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardActionType
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class NoticeboardRoomTest {
  private val app = RuntimeEnvironment.getApplication()
  private val db = Room.inMemoryDatabaseBuilder(app, SchoolDatabase::class.java).build()
  private val dao = db.communicationDao()
  private val pending = CommunicationEntity(
    id = "1", studentId = "A", schoolYearId = "2025-2026", pubId = "101", evtCode = "CF",
    title = "Circolare", contentPreview = "", sender = "Scuola", date = "2026-03-20", read = false,
    attachments = "[]", category = null, needsAck = true, needsReply = false, needsJoin = true,
    needsFile = false, actions = "[]", noticeboardAttachments = "[]", capabilityState = "{}",
    joinReply = "PENDING", signReply = "PENDING",
  )

  @Test fun anOldReadCannotHideRequestsAddedDuringTheCall() = runBlocking {
    val old = pending.copy(needsAck = false, needsJoin = false, signReply = null, joinReply = null)
    dao.upsertAll(listOf(old))
    dao.replaceByYearKeepingReplies("A", old.schoolYearId, listOf(pending.copy(signReply = null, joinReply = null)))
    assertEquals(pending.copy(read = true), dao.saveRead(old, old))
  }

  @After fun close() = db.close()

  @Test fun migrateAnExistingRefusalFromVersion15() = runBlocking {
    val name = "noticeboard-migration.db"
    val schema = File("../core-database/schemas/${SchoolDatabase::class.java.name}/15.json")
    val database = Json.parseToJsonElement(schema.readText()).jsonObject.getValue("database").jsonObject
    app.openOrCreateDatabase(name, 0, null).use { sqlite ->
      database.getValue("entities").jsonArray.forEach { item ->
        val entity = item.jsonObject
        val table = entity.getValue("tableName").jsonPrimitive.content
        fun create(statement: String) = sqlite.execSQL(statement.replace("\${TABLE_NAME}", table))
        create(entity.getValue("createSql").jsonPrimitive.content)
        entity["indices"]?.jsonArray?.forEach { create(it.jsonObject.getValue("createSql").jsonPrimitive.content) }
      }
      sqlite.execSQL(
        """INSERT INTO communications VALUES ('1','A','2025-2026','101','CF','Circolare','','Scuola',
          '2026-03-20',1,'[]',NULL,1,0,1,0,'[]','[]','{}','NO','YES')""",
      )
      sqlite.version = 15
    }
    val migrated = Room.databaseBuilder(app, SchoolDatabase::class.java, name)
      .addMigrations(*SchoolDatabaseMigrations).build()
    try {
      val notices = migrated.communicationDao()
      notices.upsertAll(listOf(pending.copy(studentId = "B")))
      assertEquals(
        pending.copy(read = true, joinReply = "NO", signReply = "YES"),
        notices.getById("A", pending.schoolYearId, "1"),
      )
    } finally {
      migrated.close()
      app.deleteDatabase(name)
    }
  }

  @Test fun theStudentsThePhoneKnowsAreReadFromTheirData() = runBlocking {
    assertEquals(emptyList<String>(), db.syncMetadataDao().getKnownStudentIds())
    db.syncMetadataDao().upsert(SyncMetadataEntity("anna", "2025-2026", "grades", 1L, 1L, null))
    db.syncMetadataDao().upsert(SyncMetadataEntity("anna", "2025-2026", "agenda", 1L, 1L, null))
    db.syncMetadataDao().upsert(SyncMetadataEntity("bruno", "2025-2026", "grades", 1L, 1L, null))
    assertEquals(setOf("anna", "bruno"), db.syncMetadataDao().getKnownStudentIds().toSet())
    assertEquals(2, db.syncMetadataDao().getKnownStudentIds().size)
  }

  @Test fun answerBeforeTheFirstSyncIsInsertedAndSurvivesALateRead() = runBlocking {
    val declined = pending.copy(joinReply = "NO")
    dao.saveRead(declined, null, NoticeboardActionType.JOIN)
    val saved = dao.saveRead(pending.copy(signReply = "YES"), pending)
    assertEquals("NO", saved.joinReply)
    assertEquals("YES", saved.signReply)
    assertEquals(true, saved.read)
    val merged = dao.replaceByYearKeepingReplies("A", pending.schoolYearId, listOf(pending, pending.copy(id = "2")))
    assertEquals(saved, merged.first())
    assertEquals(false, merged.last().read)
  }

  @Test fun staleRefreshCannotReplaceANewerDecline() = runBlocking {
    dao.upsertAll(listOf(pending))
    val stale = pending.copy()
    dao.upsertAll(listOf(pending.copy(joinReply = "NO", read = true)))
    val merged = dao.replaceByYearKeepingReplies("A", pending.schoolYearId, listOf(stale))
    assertEquals("NO", merged.single().joinReply)
    assertEquals("NO", dao.getReplies("A", pending.schoolYearId).single().joinReply)
    assertEquals(true, dao.getById("A", pending.schoolYearId, "1")?.read)
  }

  @Test fun omittedNoticeDoesNotReappearInTheListUntilItReturnsWithItsAnswer() = runBlocking {
    dao.upsertAll(listOf(pending.copy(joinReply = "NO", read = true)))
    repeat(2) {
      dao.replaceByYearKeepingReplies("A", pending.schoolYearId, emptyList())
      assertEquals(null, dao.getById("A", pending.schoolYearId, pending.id))
    }
    val other = pending.copy(studentId = "B")
    val anotherYear = pending.copy(schoolYearId = "2026-2027")
    assertEquals(other, dao.replaceByYearKeepingReplies("B", other.schoolYearId, listOf(other)).single())
    assertEquals(anotherYear, dao.replaceByYearKeepingReplies("A", anotherYear.schoolYearId, listOf(anotherYear)).single())
    val restored = dao.replaceByYearKeepingReplies("A", pending.schoolYearId, listOf(pending)).single()
    assertEquals("NO", restored.joinReply)
    assertEquals(true, restored.read)
    assertEquals("NO", dao.getReplies("A", pending.schoolYearId).single().joinReply)
  }

  @Test fun answeringOneRequestAlsoSavesAnotherExplicitAnswer() = runBlocking {
    dao.upsertAll(listOf(pending))
    val updated = pending.copy(joinReply = "YES", signReply = "NO")
    val saved = dao.saveRead(updated, pending, NoticeboardActionType.JOIN)
    assertEquals("YES", saved.joinReply)
    assertEquals("NO", saved.signReply)
    val late = dao.saveRead(pending.copy(joinReply = "NO"), pending, NoticeboardActionType.JOIN)
    assertEquals("NO", late.signReply)
  }

  @Test fun directReadCanRecoverAnArchivedAnswerWithoutRestoringOtherNotices() = runBlocking {
    dao.upsertAll(listOf(pending.copy(joinReply = "NO", read = true), pending.copy(id = "2")))
    dao.replaceByYearKeepingReplies("A", pending.schoolYearId, emptyList())
    assertEquals("NO", dao.getReplies("A", pending.schoolYearId).single().joinReply)
    assertEquals("NO", dao.saveRead(pending, null).joinReply)
    assertEquals(null, dao.archivedReply("A", pending.schoolYearId, pending.id))
    assertEquals(null, dao.getById("A", pending.schoolYearId, "2"))
  }

  @Test fun lateJoinCannotReopenASignatureArchivedDuringTheRequest() = runBlocking {
    dao.upsertAll(listOf(pending))
    dao.saveRead(pending.copy(signReply = "YES"), pending, NoticeboardActionType.ACKNOWLEDGE)
    dao.replaceByYearKeepingReplies("A", pending.schoolYearId, emptyList())
    val late = dao.saveRead(pending.copy(joinReply = "NO"), pending, NoticeboardActionType.JOIN)
    assertEquals("NO", late.joinReply)
    assertEquals("YES", late.signReply)
    assertEquals("YES", dao.getReplies("A", pending.schoolYearId).single().signReply)
  }

  @Test fun sameNoticeCanBelongToDifferentStudentsAndYears() = runBlocking {
    dao.upsertAll(listOf(
      pending.copy(joinReply = "NO"),
      pending.copy(studentId = "B", joinReply = "YES"),
      pending.copy(schoolYearId = "2026-2027"),
    ))
    assertEquals("NO", dao.getReplies("A", pending.schoolYearId).singleOrNull()?.joinReply)
    assertEquals("YES", dao.getReplies("B", pending.schoolYearId).single().joinReply)
    assertEquals("PENDING", dao.getReplies("A", "2026-2027").single().joinReply)
    dao.markRead("A", pending.schoolYearId, "1")
    assertEquals(false, dao.getById("B", pending.schoolYearId, "1")?.read)
    assertEquals(false, dao.getById("A", "2026-2027", "1")?.read)
    assertEquals(true, dao.getByPubIdAndEvtCode("A", pending.schoolYearId, "101", "CF")?.read)
  }
}
