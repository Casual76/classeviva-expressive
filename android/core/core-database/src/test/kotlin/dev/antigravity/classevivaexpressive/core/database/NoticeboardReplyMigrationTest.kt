package dev.antigravity.classevivaexpressive.core.database

import androidx.sqlite.db.SupportSQLiteDatabase
import dev.antigravity.classevivaexpressive.core.database.database.CommunicationEntity
import dev.antigravity.classevivaexpressive.core.database.database.MIGRATION_14_15
import dev.antigravity.classevivaexpressive.core.database.database.SchoolDatabaseMigrations
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * La migrazione 14 -> 15 aggiunge le risposte alle circolari (adesione e firma) senza toccare le
 * righe esistenti, e toglie le sole righe dei colloqui: due colonne TEXT nulle e senza valore di serie, come le vuole Room per i due
 * campi `String?` di [CommunicationEntity].
 */
class NoticeboardReplyMigrationTest {

  private fun recordingDatabase(statements: MutableList<String>): SupportSQLiteDatabase =
    Proxy.newProxyInstance(
      SupportSQLiteDatabase::class.java.classLoader,
      arrayOf(SupportSQLiteDatabase::class.java),
    ) { _, method, args ->
      when (method.name) {
        "execSQL" -> {
          statements += args!![0] as String
          null
        }
        "toString" -> "RecordingDatabase"
        "hashCode" -> 0
        "equals" -> false
        else -> throw UnsupportedOperationException(method.name)
      }
    } as SupportSQLiteDatabase

  @Test
  fun migration14To15AddsTwoNullableReplyColumnsAndDropsOnlyMeetingRows() {
    assertEquals(14, MIGRATION_14_15.startVersion)
    assertEquals(15, MIGRATION_14_15.endVersion)

    val statements = mutableListOf<String>()
    MIGRATION_14_15.migrate(recordingDatabase(statements))

    assertEquals(4, statements.size)
    assertEquals("ALTER TABLE `communications` ADD COLUMN `joinReply` TEXT", statements[0])
    assertEquals("ALTER TABLE `communications` ADD COLUMN `signReply` TEXT", statements[1])
    assertTrue(statements.take(2).none { sql -> listOf("NOT NULL", "DEFAULT").any { sql.uppercase().contains(it) } })
    // Le cancellazioni toccano solo i colloqui tolti: le tre sezioni, mai una riga di un'altra.
    val deletes = statements.drop(2)
    assertTrue(deletes.all { it.startsWith("DELETE FROM `snapshot_cache`") || it.startsWith("DELETE FROM `sync_metadata`") })
    val cache = deletes.first { "snapshot_cache" in it }
    listOf("meeting\\_teachers", "meeting\\_slots", "meeting\\_bookings").forEach { assertTrue(cache.contains("'%::$it' ESCAPE")) }
    assertEquals(3, Regex("LIKE").findAll(cache).count())
    assertEquals(
      "DELETE FROM `sync_metadata` WHERE `section` IN ('meeting_teachers', 'meeting_slots', 'meeting_bookings')",
      deletes.first { "sync_metadata" in it },
    )
    assertTrue(statements.none { it.uppercase().contains("DROP") })
    assertTrue(MIGRATION_14_15 in SchoolDatabaseMigrations)
  }

  @Test
  fun existingRowsStartWithoutAKnownReply() {
    val entity = CommunicationEntity(
      id = "1", studentId = "s", schoolYearId = "y", pubId = "1", evtCode = "CF", title = "t",
      contentPreview = "", sender = "", date = "", read = false, attachments = "[]", category = null,
      needsAck = true, needsReply = false, needsJoin = true, needsFile = false, actions = "[]",
      noticeboardAttachments = "[]", capabilityState = "{}",
    )
    assertNull(entity.joinReply)
    assertNull(entity.signReply)
  }
}
