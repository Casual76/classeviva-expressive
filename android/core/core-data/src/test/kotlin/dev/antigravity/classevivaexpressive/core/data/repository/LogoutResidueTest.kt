package dev.antigravity.classevivaexpressive.core.data.repository

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.antigravity.classevivaexpressive.core.data.preview.PrivateSessionDataCleaner
import dev.antigravity.classevivaexpressive.core.data.sync.SchoolSyncCoordinator
import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.database.database.SchoolDatabase
import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import io.mockk.mockk
import io.mockk.mockkClass
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Che cosa resta nel database dopo «Disconnetti», tabella per tabella: è quello che la finestra di conferma delle
 * Impostazioni racconta (`DisconnectDeviceMessage`). Se questo elenco cambia, va cambiato anche quel testo.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class LogoutResidueTest {
  private val app = RuntimeEnvironment.getApplication()
  private val student = "student-1"

  @Test fun logoutRemovesOnlyWhatTheConfirmationSays() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(app, SchoolDatabase::class.java).build()
    try {
      val raw = db.openHelper.writableDatabase
      val tables = raw.names("SELECT name FROM sqlite_master WHERE type = 'table' ORDER BY name")
        .filterNot { it.startsWith("sqlite_") || it == "android_metadata" || it == "room_master_table" }
      tables.forEach { raw.insertOneRow(it) }
      val store = testSessionStore()
      val coordinator = coordinator(db, store)
      val cleaner = PrivateSessionDataCleaner(
        app, mockk(relaxed = true), db.attachmentCacheDao(), db.downloadRecordDao(), mockk(relaxed = true), db.homeworkCompletionDao(),
      )

      SchoolAuthRepository(store, coordinator, mockk(relaxed = true), cleaner).logout()

      assertNull(store.readCurrentSession())
      val emptied = tables.filter { table -> raw.query("SELECT 1 FROM `$table`").use { it.count } == 0 }
      assertEquals(
        listOf("attachment_cache", "custom_events", "download_records", "homework_completions", "student_score_snapshots"),
        emptied,
      )
    } finally { db.close() }
  }

  /** Il coordinatore vero sulle tabelle vere; tutto il resto è finto, scelto per tipo. */
  private fun coordinator(db: SchoolDatabase, store: SessionStore): SchoolSyncCoordinator {
    val tables = SchoolDatabase::class.java.methods
      .filter { it.name.endsWith("Dao") && it.parameterCount == 0 }.associate { it.returnType to it.invoke(db) }
    val constructor = SchoolSyncCoordinator::class.java.constructors.single { !it.isSynthetic }
    val parts = constructor.parameterTypes.map { type ->
      when (type) {
        Json::class.java -> Json
        SessionStore::class.java -> store
        else -> tables[type] ?: mockkClass(type.kotlin, relaxed = true)
      }
    }
    return constructor.newInstance(*parts.toTypedArray()) as SchoolSyncCoordinator
  }

  private fun SupportSQLiteDatabase.names(sql: String): List<String> =
    query(sql).use { rows -> buildList { while (rows.moveToNext()) add(rows.getString(0)) } }

  /** Una riga dello studente che esce, qualunque sia la tabella: le chiavi composte cominciano dal suo codice. */
  private fun SupportSQLiteDatabase.insertOneRow(table: String) {
    val values = ContentValues()
    query("PRAGMA table_info(`$table`)").use { columns ->
      while (columns.moveToNext()) {
        when (columns.getString(columns.getColumnIndexOrThrow("type"))) {
          "TEXT" -> {
            val name = columns.getString(columns.getColumnIndexOrThrow("name"))
            values.put(name, if (name == "studentId") student else "$student::1")
          }
          else -> values.put(columns.getString(columns.getColumnIndexOrThrow("name")), 1)
        }
      }
    }
    insert(table, SQLiteDatabase.CONFLICT_ABORT, values)
  }
}
