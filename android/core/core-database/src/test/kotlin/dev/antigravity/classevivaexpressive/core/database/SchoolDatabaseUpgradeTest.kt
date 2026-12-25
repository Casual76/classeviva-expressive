package dev.antigravity.classevivaexpressive.core.database

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.classevivaexpressive.core.database.database.SchoolDatabase
import dev.antigravity.classevivaexpressive.core.database.database.SchoolDatabaseMigrations
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Chi aggiorna da una versione vecchia ritrova quello che ha scritto a mano.
 *
 * Ogni database nasce dallo schema che quella versione ha davvero esportato, si riempie con righe
 * inventate e si apre con lo stesso Room dell'app: le stesse migrazioni, più quella automatica
 * 11→12, e il confronto dello schema che Room fa all'apertura.
 *
 * L'orario e le sue correzioni non passano di qui: stanno in un DataStore, non nel database.
 */
@RunWith(AndroidJUnit4::class)
class SchoolDatabaseUpgradeTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val dbName = "school-database-upgrade-test.db"

  @After fun tearDown() {
    context.deleteDatabase(dbName)
  }

  @Test fun fromVersion10() = upgradeKeepsUserRows(10)

  @Test fun fromVersion11() = upgradeKeepsUserRows(11)

  @Test fun fromVersion12() = upgradeKeepsUserRows(12)

  @Test fun fromVersion13() = upgradeKeepsUserRows(13)

  @Test fun fromVersion14() = upgradeKeepsUserRows(14)

  @Test fun fromVersion15() = upgradeKeepsUserRows(15)

  @Test fun theCurrentVersionOpensAsItIs() = upgradeKeepsUserRows(CurrentVersion)

  /**
   * Prima della 10 gli schemi non venivano esportati: le tabelle che i passaggi 6→10 cambiano sono
   * scritte a mano, le altre sono quelle della 10.
   */
  @Test fun fromVersion6() = upgradeKeepsUserRows(6) { db ->
    createFromExportedSchema(db, 10, except = AddedBetween6And10 + ChangedBetween6And10)
    db.execSQL(
      """
      CREATE TABLE grades (
        id TEXT NOT NULL PRIMARY KEY, studentId TEXT NOT NULL, schoolYearId TEXT NOT NULL, subject TEXT NOT NULL,
        valueLabel TEXT NOT NULL, numericValue REAL, description TEXT, date TEXT NOT NULL, type TEXT NOT NULL,
        weight REAL, notes TEXT, period TEXT, periodCode TEXT, teacher TEXT, color TEXT
      )
      """.trimIndent(),
    )
    db.execSQL(
      """
      CREATE TABLE materials (
        id TEXT NOT NULL PRIMARY KEY, studentId TEXT NOT NULL, schoolYearId TEXT NOT NULL, teacherId TEXT NOT NULL,
        teacherName TEXT NOT NULL, folderId TEXT NOT NULL, folderName TEXT NOT NULL, title TEXT NOT NULL,
        objectId TEXT NOT NULL, objectType TEXT NOT NULL, sharedAt TEXT NOT NULL, capabilityState TEXT NOT NULL,
        attachments TEXT NOT NULL
      )
      """.trimIndent(),
    )
    db.execSQL(
      """
      CREATE TABLE documents (
        id TEXT NOT NULL PRIMARY KEY, studentId TEXT NOT NULL, schoolYearId TEXT NOT NULL, title TEXT NOT NULL,
        detail TEXT NOT NULL, viewUrl TEXT, confirmUrl TEXT, capabilityState TEXT NOT NULL
      )
      """.trimIndent(),
    )
  }

  private fun upgradeKeepsUserRows(
    from: Int,
    createTables: (SQLiteDatabase) -> Unit = { createFromExportedSchema(it, from) },
  ) {
    val tables = UserTables.filterValues { it.since <= from }
    val before = context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null).use { sqlite ->
      createTables(sqlite)
      tables.values.forEach { rows -> rows.inserts.forEach(sqlite::execSQL) }
      sqlite.version = from
      tables.keys.associateWith { table -> sqlite.rawQuery("SELECT * FROM $table", null).use { it.rows() } }
    }
    tables.forEach { (table, rows) -> assertEquals(table, rows.inserts.size, before.getValue(table).size) }

    val upgraded = Room.databaseBuilder(context, SchoolDatabase::class.java, dbName)
      .addMigrations(*SchoolDatabaseMigrations)
      .allowMainThreadQueries()
      .build()
    try {
      val db = upgraded.openHelper.writableDatabase
      assertEquals(CurrentVersion, db.version)
      tables.keys.forEach { table -> assertEquals("$table dalla versione $from", before.getValue(table), db.rowsOf(table)) }
      // Le tabelle nate dopo ci sono, vuote.
      (UserTables.keys - tables.keys).forEach { table -> assertTrue(table, db.rowsOf(table).isEmpty()) }
    } finally {
      upgraded.close()
    }
  }

  /** I dati del registro, nelle tabelle che le migrazioni dalla 10 alla 16 rifanno o puliscono: ogni colonna di prima resta uguale. */
  @Test fun registerDataSurvivesEveryUpgrade() {
    for (from in 10 until CurrentVersion) {
      context.deleteDatabase(dbName)
      val before = context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null).use { sqlite ->
        createFromExportedSchema(sqlite, from)
        val rows = RegisterRows.filterValues { from >= it.since }
        rows.values.forEach { row -> row.inserts.forEach(sqlite::execSQL) }
        if (from >= 15) sqlite.execSQL("UPDATE communications SET joinReply = 'YES', signReply = 'NO'")
        sqlite.version = from
        rows.keys.associateWith { table -> sqlite.rawQuery("SELECT * FROM $table", null).use { it.rows() } }
      }
      val upgraded = Room.databaseBuilder(context, SchoolDatabase::class.java, dbName)
        .addMigrations(*SchoolDatabaseMigrations)
        .allowMainThreadQueries()
        .build()
      try {
        val db = upgraded.openHelper.writableDatabase
        for ((table, old) in before) {
          // La 14→15 toglie i colloqui, e soltanto quelli.
          val kept = if (from < 15) old.filterNot { row -> row.values.any { it.orEmpty().contains("meeting_") } }.toSet() else old
          val columns = old.first().keys
          assertEquals("$table dalla versione $from", kept, db.rowsOf(table).map { row -> row.filterKeys { it in columns } }.toSet())
        }
      } finally {
        upgraded.close()
      }
    }
  }

  private fun createFromExportedSchema(db: SQLiteDatabase, version: Int, except: Set<String> = emptySet()) {
    val schema = context.assets.open("${SchoolDatabase::class.java.name}/$version.json").bufferedReader().use { it.readText() }
    Json.parseToJsonElement(schema).jsonObject.getValue("database").jsonObject.getValue("entities").jsonArray
      .map { it.jsonObject }
      .forEach { entity ->
        val table = entity.getValue("tableName").jsonPrimitive.content
        if (table in except) return@forEach
        val indices = entity["indices"]?.jsonArray.orEmpty().map { it.jsonObject }
        (listOf(entity) + indices).forEach { item: JsonObject ->
          db.execSQL(item.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
        }
      }
  }

  private fun SupportSQLiteDatabase.rowsOf(table: String) = query("SELECT * FROM $table").use { it.rows() }

  /** Le righe per nome di colonna: l'ordine delle colonne non conta. */
  private fun Cursor.rows(): Set<Map<String, String?>> = buildSet {
    while (moveToNext()) add(columnNames.associateWith { getString(getColumnIndexOrThrow(it)) })
  }

  /** Che cosa scrive la persona, e da quale versione la tabella esiste. */
  private class UserRows(val since: Int, vararg val inserts: String)

  private companion object {
    const val CurrentVersion = 16
    val AddedBetween6And10 = setOf("attachment_cache", "change_history", "sync_metadata")
    val ChangedBetween6And10 = setOf("grades", "materials", "documents")

    val RegisterRows = mapOf(
      "grades" to UserRows(
        10,
        "INSERT INTO grades (id, studentId, schoolYearId, subject, valueLabel, numericValue, description, date, type, " +
          "weight, periodCode, teacher, color, firstSeenAtMs) VALUES ('voto-1', 'studente-a', '2024-2025', 'MATEMATICA', " +
          "'8', 8.0, 'Verifica', '2025-05-10', 'Scritto', 100.0, 'P2', 'ROSSI', 'green', 12345)",
      ),
      "change_history" to UserRows(
        10,
        "INSERT INTO change_history (id, studentId, schoolYearId, itemKind, itemId, recordedAtEpochMillis, payload) VALUES " +
          "('storia-1', 'studente-a', '2024-2025', 'GRADE', 'voto-1', 1000, '{\"valueLabel\":\"7\"}')",
      ),
      "communications" to UserRows(
        10,
        "INSERT INTO communications (id, studentId, schoolYearId, pubId, evtCode, title, contentPreview, sender, date, " +
          "read, attachments, category, needsAck, needsReply, needsJoin, needsFile, actions, noticeboardAttachments, " +
          "capabilityState) VALUES ('circolare-1', 'studente-a', '2025-2026', 'p1', 'CF', 'Uscita', 'Testo', 'Segreteria', " +
          "'2026-03-01', 1, '[]', NULL, 1, 0, 1, 0, '[]', '[]', '{}')",
      ),
      "snapshot_cache" to UserRows(
        10,
        "INSERT INTO snapshot_cache (cacheKey, payload, updatedAtEpochMillis) VALUES ('studente-a::2025-2026::grades', '[1]', 1000)",
        "INSERT INTO snapshot_cache (cacheKey, payload, updatedAtEpochMillis) VALUES ('studente-a::2025-2026::meeting_teachers', '[]', 1000)",
      ),
      "sync_metadata" to UserRows(
        10,
        "INSERT INTO sync_metadata (studentId, schoolYearId, section, lastAttemptAtEpochMillis, lastSuccessAtEpochMillis) VALUES " +
          "('studente-a', '2025-2026', 'grades', 1000, 1000)",
        "INSERT INTO sync_metadata (studentId, schoolYearId, section, lastAttemptAtEpochMillis, lastSuccessAtEpochMillis) VALUES " +
          "('studente-a', '2025-2026', 'meeting_slots', 1000, 1000)",
      ),
      "assistant_conversations" to UserRows(
        12,
        "INSERT INTO assistant_conversations (id, studentId, title, createdAtEpochMillis, updatedAtEpochMillis, lastProvider) VALUES " +
          "(1, 'studente-a', 'Aiuto in fisica', 1000, 2000, 'openai')",
      ),
    )

    val UserTables = mapOf(
      "custom_events" to UserRows(
        6,
        "INSERT INTO custom_events (id, payload, date, time, createdAt) VALUES " +
          "('evento-1', '{\"title\":\"Ripasso d''inglese\"}', '2026-04-10', '15:30', '2026-04-01T10:00:00')",
        "INSERT INTO custom_events (id, payload, date, time, createdAt) VALUES " +
          "('evento-2', '{\"title\":\"Gita\"}', '2026-05-02', NULL, NULL)",
      ),
      "subject_goals" to UserRows(
        6,
        "INSERT INTO subject_goals (id, studentId, subject, periodCode, targetAverage, updatedAtEpochMillis) VALUES " +
          "('obiettivo-1', 'studente-a', 'MATEMATICA', NULL, 7.5, 1000)",
        "INSERT INTO subject_goals (id, studentId, subject, periodCode, targetAverage, updatedAtEpochMillis) VALUES " +
          "('obiettivo-2', 'studente-b', 'MATEMATICA', 'Q1', 8.25, 2000)",
      ),
      "student_score_snapshots" to UserRows(
        6,
        "INSERT INTO student_score_snapshots (id, payload, createdAtEpochMillis) VALUES " +
          "('punteggio-1', '{\"score\":72.0}', 3000)",
      ),
      "seen_grades" to UserRows(
        6,
        "INSERT INTO seen_grades (id, studentId, gradeId, seenAtEpochMillis) VALUES " +
          "('studente-a::voto-1', 'studente-a', 'voto-1', 4000)",
      ),
      "read_notes" to UserRows(
        6,
        "INSERT INTO read_notes (studentId, noteId, readAtMs) VALUES ('studente-a', 'nota-1', 5000)",
      ),
      "agenda_category_overrides" to UserRows(
        13,
        "INSERT INTO agenda_category_overrides " +
          "(studentId, schoolYearId, agendaItemId, category, updatedAtEpochMillis) VALUES " +
          "('studente-a', '2025-2026', 'impegno-1', 'HOMEWORK', 6000)",
      ),
      "homework_completions" to UserRows(
        14,
        "INSERT INTO homework_completions (studentId, schoolYearId, homeworkId, done, updatedAtEpochMillis) VALUES " +
          "('studente-a', '2025-2026', 'compito-1', 1, 7000)",
        "INSERT INTO homework_completions (studentId, schoolYearId, homeworkId, done, updatedAtEpochMillis) VALUES " +
          "('studente-a', '2025-2026', 'compito-2', 0, 8000)",
      ),
    )
  }
}
