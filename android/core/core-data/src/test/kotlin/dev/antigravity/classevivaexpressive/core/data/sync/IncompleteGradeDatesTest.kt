package dev.antigravity.classevivaexpressive.core.data.sync

import androidx.room.Room
import dev.antigravity.classevivaexpressive.core.data.repository.GradesSection
import dev.antigravity.classevivaexpressive.core.data.repository.yearScopedCacheKey
import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.database.database.RoomBackupTransactionRunner
import dev.antigravity.classevivaexpressive.core.database.database.SchoolDatabase
import dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.classevivaexpressive.core.network.client.ApiSessionManager
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaApiService
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaAuthService
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaRestClient
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class IncompleteGradeDatesTest {
  @Test
  fun anIncompleteListOnlyAddsDatedGradesAndKeepsTheLastCompleteSnapshot() = runBlocking {
    val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), SchoolDatabase::class.java).build()
    val server = MockWebServer().apply { start() }
    try {
      val year = SchoolYearRef(2025, 2026)
      val session = UserSession("token", "55", "student", StudentProfile(id = "55"))
      val retrofit = Retrofit.Builder().baseUrl(server.url("/rest/")).addConverterFactory(GsonConverterFactory.create()).build()
      val manager = mockk<ApiSessionManager>(relaxed = true) {
        every { currentSession() } returns session
        every { canUseRest() } returns true
      }
      val rest = ClassevivaRestClient(
        Json, retrofit.create(ClassevivaApiService::class.java), retrofit.create(ClassevivaAuthService::class.java), manager,
      )
      fun createCoordinator() = SchoolSyncCoordinator(
        json = Json, restClient = rest, portalClient = mockk(), sessionStore = testSessionStore(session),
        schoolYearStore = mockk<SchoolYearStore> {
          every { observeSelectedSchoolYear() } returns flowOf(year)
          every { currentSchoolYearRef() } returns year
        },
        timetableTemplateStore = mockk(), snapshotCacheDao = db.snapshotCacheDao(), syncMetadataDao = db.syncMetadataDao(),
        gradeDao = db.gradeDao(), agendaDao = db.agendaDao(), changeHistoryDao = db.changeHistoryDao(),
        absenceDao = db.absenceDao(), communicationDao = db.communicationDao(), materialDao = db.materialDao(),
        documentDao = db.documentDao(), privateAssetStore = mockk(), predictiveTimetableUseCase = mockk(),
        customEventDao = db.customEventDao(), studentScoreDao = db.studentScoreDao(), settingsStore = mockk(),
      ).also {
        it.snapshotTransactions = RoomBackupTransactionRunner(db)
        it.attachSession(session)
      }
      val coordinator = createCoordinator()
      suspend fun read(rows: String): List<String> {
        server.enqueue(MockResponse().setBody("""{"grades":[$rows]}"""))
        return coordinator.refreshSections(force = true, sections = setOf(GradesSection)).failedSections
      }
      val october = """{"id":"a","subject":"Matematica","decimalValue":8,"evtDate":"2025-10-10"}"""
      val absent = """{"id":"b","subject":"Fisica","decimalValue":7,"date":"2025-11-11"}"""
      val added = """{"subject":"Storia","decimalValue":6,"dataRegistrazione":"20260210"}"""
      assertTrue(read("$october,$absent").isEmpty())
      val saved = db.gradeDao().getAll().associateBy { it.id }
      val key = yearScopedCacheKey("55", GradesSection, year)
      val snapshot = checkNotNull(db.snapshotCacheDao().getByKey(key))
      val success = db.syncMetadataDao().get("55", year.id, GradesSection)?.lastSuccessAtEpochMillis
      for (badDate in listOf("", "2026-02-30", "20260230", "ieri")) {
        val missing = """{"id":"a","subject":"Matematica","decimalValue":8}"""
        val unknown = """{"id":"c","subject":"Arte","decimalValue":9,"evtDate":"$badDate"}"""
        assertEquals(listOf(GradesSection), read("$missing,$unknown,$added"))
        val now = db.gradeDao().getAll().associateBy { it.id }
        assertEquals(3, now.size)
        assertEquals(saved.getValue("a"), now["a"])
        assertEquals(saved.getValue("b"), now["b"])
        assertEquals("2026-02-10", now.values.single { it.subject == "Storia" }.date)
        assertTrue(db.changeHistoryDao().getAllByKind("grade").isEmpty())
        assertEquals(snapshot, db.snapshotCacheDao().getByKey(key))
        assertEquals(success, db.syncMetadataDao().get("55", year.id, GradesSection)?.lastSuccessAtEpochMillis)
      }
      // Una nuova istanza non ha memoria dei tentativi, ma eredita la pausa anche dopo una risposta parziale.
      server.enqueue(MockResponse().setBody("""{"grades":[$october,$added]}"""))
      createCoordinator().refreshSections(force = false, sections = setOf(GradesSection))
      assertEquals(5, server.requestCount)
      assertTrue(coordinator.refreshSections(force = true, sections = setOf(GradesSection)).failedSections.isEmpty())
      assertEquals(2, db.gradeDao().getAll().size)
      assertEquals(6, server.requestCount)
      val complete = db.gradeDao().getAll().associateBy { it.id }
      val lastGood = db.snapshotCacheDao().getByKey(key)
      val otherYear = october.replace("2025-10-10", "2024-10-10")
      val conflict = october.replace(":8,", ":5,")
      for (rows in listOf(otherYear, "$october,$conflict", """{"id":"a","evtDate":"2025-10-10"}""")) {
        assertEquals(listOf(GradesSection), read(rows))
        assertEquals(complete, db.gradeDao().getAll().associateBy { it.id })
        assertEquals(lastGood, db.snapshotCacheDao().getByKey(key))
        assertTrue(db.changeHistoryDao().getAllByKind("grade").isEmpty())
      }
      // Il docente sposta a di un giorno e pubblica d nella data lasciata libera.
      val moved = october.replace("2025-10-10", "2025-10-11")
      val other = conflict.replace("id\":\"a", "id\":\"d")
      for (rows in listOf("$other,$moved,$added", "$moved,$other,$added")) {
        assertTrue(read(rows).isEmpty())
        val byId = db.gradeDao().getAll().associateBy { it.id }
        assertEquals(3, byId.size)
        assertEquals("2025-10-11", byId.getValue("a").date)
        assertEquals("2025-10-10", byId.getValue("d").date)
      }
      assertTrue(read("").isEmpty())
      assertTrue(db.gradeDao().getAll().isEmpty())
      assertEquals(12, server.requestCount)

      // Una vecchia risposta non riconosciuta non deve far ripetere l'ultimo tentativo parziale.
      server.enqueue(MockResponse().setBody("{}"))
      coordinator.refreshSections(force = true, sections = setOf(GradesSection))
      assertEquals(listOf(GradesSection), read(otherYear))
      server.enqueue(MockResponse().setBody("""{"grades":[]}"""))
      createCoordinator().refreshSections(force = false, sections = setOf(GradesSection))
      assertEquals(14, server.requestCount)
      // Rimane la risposta vuota preparata per il tentativo che ha rispettato la pausa.
      assertTrue(coordinator.refreshSections(true, setOf(GradesSection)).failedSections.isEmpty())
      assertTrue(read(october).isEmpty())
      val beforeFailure = db.gradeDao().getAll()
      val oldCopy = db.snapshotCacheDao().getByKey(key)
      db.openHelper.writableDatabase.execSQL("""
        CREATE TRIGGER interrompi AFTER INSERT ON snapshot_cache WHEN NEW.cacheKey = '$key'
        BEGIN SELECT RAISE(ABORT, 'copia interrotta'); END
      """.trimIndent())
      assertEquals(listOf(GradesSection), read(conflict))
      assertEquals(oldCopy, db.snapshotCacheDao().getByKey(key))
      assertEquals(beforeFailure, db.gradeDao().getAll())
    } finally {
      server.shutdown()
      db.close()
    }
  }
}
