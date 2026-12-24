package dev.antigravity.classevivaexpressive.core.data.repository

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import dev.antigravity.classevivaexpressive.core.database.database.DatabaseModule
import dev.antigravity.classevivaexpressive.core.database.database.SchoolDatabase
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * L'aggiornamento di chi ha la 7.17.1, l'ultima versione pubblicata: il suo archivio (Room 13) si apre con il database di
 * oggi, costruito come lo costruisce l'app, e non perde niente.
 *
 * Le altre prove guardano una migrazione per volta. Questa parte dallo schema esportato della 7.17.1, riempie **tutte** le
 * tabelle e le fa attraversare tutto il percorso fino a oggi: una colonna dimenticata in una copia, o una migrazione
 * tolta dall'elenco, qui si vede.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class UpgradeFromPublishedVersionTest {
  private val app = RuntimeEnvironment.getApplication()

  @After fun deleteDatabase() {
    app.deleteDatabase(DatabaseName)
  }

  @Test fun everyRowOfThePublishedArchiveSurvivesTheUpgrade() {
    val before = createPublishedArchive { sqlite, tables ->
      tables.forEach { table -> listOf("anna", "bruno").forEachIndexed { row, who -> table.insertRow(sqlite, row, who) } }
    }
    assertTrue("lo schema della 7.17.1 ha perso delle tabelle", before.keys.containsAll(UserWrittenTables))

    withUpgradedDatabase { upgraded ->
      before.forEach { (table, rows) ->
        val columns = rows.first().keys
        assertEquals("righe di $table", rows, upgraded.rows(table, columns))
      }
    }
  }

  @Test fun onlyTheMeetingsRemovedFromTheAppLeaveTheArchive() {
    createPublishedArchive { sqlite, _ ->
      listOf("anna::2026-2027::meeting_slots", "full_refresh::anna::2026-2027::meeting_teachers", "anna::2026-2027::lessons")
        .forEach { sqlite.execSQL("INSERT INTO snapshot_cache VALUES (?, '[]', 1)", arrayOf(it)) }
      listOf("meeting_bookings", "grades")
        .forEach { sqlite.execSQL("INSERT INTO sync_metadata VALUES ('anna', '2026-2027', ?, 1, 1, NULL)", arrayOf(it)) }
    }

    withUpgradedDatabase { upgraded ->
      assertEquals(listOf("anna::2026-2027::lessons"), upgraded.rows("snapshot_cache", setOf("cacheKey")).map { it["cacheKey"] })
      assertEquals(listOf("grades"), upgraded.rows("sync_metadata", setOf("section")).map { it["section"] })
    }
  }

  private fun createPublishedArchive(
    fill: (SQLiteDatabase, List<PublishedTable>) -> Unit,
  ): Map<String, List<Map<String, Any?>>> {
    val schema = File("../core-database/schemas/${SchoolDatabase::class.java.name}/$PublishedVersion.json")
    val database = Json.parseToJsonElement(schema.readText()).jsonObject.getValue("database").jsonObject
    val tables = database.getValue("entities").jsonArray.map { PublishedTable(it.jsonObject) }
    return app.openOrCreateDatabase(DatabaseName, 0, null).use { sqlite ->
      tables.forEach { it.create(sqlite) }
      // La tabella con cui Room riconosce lo schema: senza, l'apertura non direbbe niente su quello di partenza.
      database.getValue("setupQueries").jsonArray.forEach { sqlite.execSQL(it.jsonPrimitive.content) }
      fill(sqlite, tables)
      sqlite.version = PublishedVersion
      tables.associate { it.name to sqlite.rows(it.name, it.columns.keys) }
    }
  }

  /** Apre l'archivio come lo apre l'app: stesso nome, stesse migrazioni. Room controlla lo schema d'arrivo all'apertura. */
  private fun withUpgradedDatabase(check: (SQLiteDatabase) -> Unit) {
    val room = DatabaseModule.provideDatabase(app)
    try {
      room.openHelper.writableDatabase
    } finally {
      room.close()
    }
    app.openOrCreateDatabase(DatabaseName, 0, null).use(check)
  }

  private fun SQLiteDatabase.rows(table: String, columns: Set<String>): List<Map<String, Any?>> =
    rawQuery("SELECT ${columns.joinToString { "`$it`" }} FROM `$table` ORDER BY `${columns.first()}`", null).use { cursor ->
      buildList {
        while (cursor.moveToNext()) add(columns.withIndex().associate { (index, name) -> name to cursor.value(index) })
      }
    }

  private fun Cursor.value(index: Int): Any? = when (getType(index)) {
    Cursor.FIELD_TYPE_NULL -> null
    Cursor.FIELD_TYPE_INTEGER -> getLong(index)
    Cursor.FIELD_TYPE_FLOAT -> getDouble(index)
    else -> getString(index)
  }

  private class PublishedTable(private val entity: JsonObject) {
    val name: String = entity.getValue("tableName").jsonPrimitive.content
    val columns: Map<String, JsonObject> = entity.getValue("fields").jsonArray.map { it.jsonObject }
      .associateBy { it.getValue("columnName").jsonPrimitive.content }

    fun create(sqlite: SQLiteDatabase) {
      fun run(statement: String) = sqlite.execSQL(statement.replace("\${TABLE_NAME}", name))
      run(entity.getValue("createSql").jsonPrimitive.content)
      entity["indices"]?.jsonArray?.forEach { run(it.jsonObject.getValue("createSql").jsonPrimitive.content) }
    }

    /** Un valore diverso per ogni colonna e ogni riga: due colonne scambiate in una copia non passano inosservate. */
    fun insertRow(sqlite: SQLiteDatabase, row: Int, who: String) {
      val values: List<Any?> = columns.entries.mapIndexed<Map.Entry<String, JsonObject>, Any?> { index, (column, field) ->
        val optional = field["notNull"]?.jsonPrimitive?.booleanOrNull != true
        when {
          // Le colonne facoltative restano vuote nella seconda riga.
          optional && row == 1 -> null
          field.getValue("affinity").jsonPrimitive.content == "INTEGER" -> 1_000L * (row + 1) + index
          field.getValue("affinity").jsonPrimitive.content == "REAL" -> row + 7.45 + index
          else -> "$who-$column"
        }
      }
      sqlite.execSQL(
        "INSERT INTO `$name` (${columns.keys.joinToString { "`$it`" }}) VALUES (${values.joinToString { "?" }})",
        values.toTypedArray(),
      )
    }
  }

  private companion object {
    const val DatabaseName = "classeviva_expressive_native.db"

    /** Lo schema della 7.17.1 (`stable-classeviva-expressive-v7.17.1`). */
    const val PublishedVersion = 13

    /** Quello che ha scritto la persona, e che il registro non puo' ridare. */
    val UserWrittenTables = setOf(
      "custom_events", "student_score_snapshots", "subject_goals", "agenda_category_overrides", "change_history", "read_notes",
    )
  }
}
