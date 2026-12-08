package dev.antigravity.classevivaexpressive.core.database

import androidx.sqlite.db.SupportSQLiteDatabase
import dev.antigravity.classevivaexpressive.core.database.database.MIGRATION_12_13
import dev.antigravity.classevivaexpressive.core.database.database.MIGRATION_13_14
import dev.antigravity.classevivaexpressive.core.database.database.SchoolDatabaseMigrations
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifica JVM (senza dispositivo) della migrazione 13 -> 14: la tabella creata deve combaciare con
 * `HomeworkCompletionEntity`, perche' Room confronta lo schema all'apertura e una colonna diversa e'
 * un crash all'avvio dopo l'aggiornamento.
 */
class HomeworkCompletionMigrationTest {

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

  private fun String.normalizedSql(): String = replace(Regex("\\s+"), " ").replace("( ", "(").replace(" )", ")").trim()

  @Test
  fun migration13To14CreatesScopedHomeworkCompletionsTable() {
    assertEquals(13, MIGRATION_13_14.startVersion)
    assertEquals(14, MIGRATION_13_14.endVersion)

    val statements = mutableListOf<String>()
    MIGRATION_13_14.migrate(recordingDatabase(statements))

    assertEquals(1, statements.size)
    assertEquals(
      "CREATE TABLE IF NOT EXISTS `homework_completions` (" +
        "`studentId` TEXT NOT NULL, `schoolYearId` TEXT NOT NULL, `homeworkId` TEXT NOT NULL, " +
        "`done` INTEGER NOT NULL, `updatedAtEpochMillis` INTEGER NOT NULL, " +
        "PRIMARY KEY(`studentId`, `schoolYearId`, `homeworkId`))",
      statements.single().normalizedSql(),
    )
  }

  @Test
  fun migration13To14IsIdempotentAndDoesNotTouchExistingTables() {
    val statements = mutableListOf<String>()
    val db = recordingDatabase(statements)
    MIGRATION_13_14.migrate(db)
    MIGRATION_13_14.migrate(db)

    assertTrue(statements.all { it.contains("IF NOT EXISTS") })
    assertTrue(statements.none { sql -> listOf("DROP", "DELETE", "ALTER").any { sql.uppercase().contains(it) } })
  }

  @Test
  fun builderMigrationListIsContiguousAndEndsAtVersion14() {
    val migrations = SchoolDatabaseMigrations.toList()
    assertTrue(MIGRATION_12_13 in migrations)
    assertTrue(MIGRATION_13_14 in migrations)
    assertEquals(14, migrations.maxOf { it.endVersion })
    migrations.zipWithNext().forEach { (previous, next) ->
      assertTrue("Migrazioni fuori ordine: ${previous.endVersion} -> ${next.startVersion}", previous.endVersion <= next.startVersion)
    }
    // Ogni migrazione manuale avanza di un solo passo.
    migrations.forEach { assertEquals(1, it.endVersion - it.startVersion) }
  }
}
