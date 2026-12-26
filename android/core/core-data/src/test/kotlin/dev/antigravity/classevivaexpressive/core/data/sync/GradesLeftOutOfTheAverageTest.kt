package dev.antigravity.classevivaexpressive.core.data.sync

import android.util.Log
import dev.antigravity.classevivaexpressive.core.data.notifications.gradeNotificationChanges
import dev.antigravity.classevivaexpressive.core.data.repository.GradesSection
import dev.antigravity.classevivaexpressive.core.data.repository.toGrade
import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.database.database.ChangeHistoryDao
import dev.antigravity.classevivaexpressive.core.database.database.BackupTransactionRunner
import dev.antigravity.classevivaexpressive.core.database.database.GradeDao
import dev.antigravity.classevivaexpressive.core.database.database.GradeEntity
import dev.antigravity.classevivaexpressive.core.database.database.SnapshotCacheDao
import dev.antigravity.classevivaexpressive.core.database.database.SyncMetadataDao
import dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.classevivaexpressive.core.domain.model.effectiveWeight
import dev.antigravity.classevivaexpressive.core.network.client.ApiSessionManager
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaApiService
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaAuthService
import dev.antigravity.classevivaexpressive.core.network.client.ClassevivaRestClient
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/**
 * Cinque voti senza codice, dello stesso giorno, della stessa materia e con lo stesso numero, dalla risposta del
 * registro alla tabella. Li distingue il peso: riscritto a zero per quelli esclusi, cinque voti diventavano tre.
 */
class GradesLeftOutOfTheAverageTest {
  private val year = SchoolYearRef(startYear = 2025, endYear = 2026)
  private val session = UserSession(
    token = "token",
    studentId = "55",
    username = "student",
    profile = StudentProfile(id = "55", name = "Nome", surname = "Cognome"),
  )
  private val changeHistoryDao = mockk<ChangeHistoryDao>(relaxed = true)

  /** La tabella dei voti: come in Room, due righe con lo stesso id sono una riga sola. */
  private var table = emptyList<GradeEntity>()

  private val fiveGrades = """{"grades":[
    {"subjectDesc":"MATEMATICA","evtDate":"2026-03-20","decimalValue":6,"displayValue":"6","componentDesc":"Scritto","weightFactor":1,"color":"green","canceled":false},
    {"subjectDesc":"MATEMATICA","evtDate":"2026-03-20","decimalValue":6,"displayValue":"6","componentDesc":"Scritto","weightFactor":0.5,"color":"green","canceled":true},
    {"subjectDesc":"MATEMATICA","evtDate":"2026-03-20","decimalValue":6,"displayValue":"6","componentDesc":"Scritto","weightFactor":0.25,"color":"green","canceled":true},
    {"subjectDesc":"MATEMATICA","evtDate":"2026-03-20","decimalValue":6,"displayValue":"6","componentDesc":"Scritto","weightFactor":0,"color":"blue"},
    {"subjectDesc":"MATEMATICA","evtDate":"2026-03-20","decimalValue":6,"displayValue":"6","componentDesc":"Scritto","weightFactor":100,"color":"green","noAverage":true}
  ]}"""

  /** Gli stessi cinque com'erano nella tabella della 7.17.1, con gli id che calcolava lei. */
  private val savedBy7171 = listOf(
    saved("grade-fgp3r8", 1.0, "green"),
    saved("grade-ezqoao", 0.5, "green"),
    saved("grade-12idvkw", 0.25, "green"),
    saved("grade-eznhd1", 0.0, "blue"),
    saved("grade-17e5z2c", 100.0, "green"),
  )

  private fun saved(id: String, weight: Double, color: String) = GradeEntity(
    id = id, studentId = session.studentId, schoolYearId = year.id, subject = "MATEMATICA", valueLabel = "6",
    numericValue = 6.0, description = null, date = "2026-03-20", type = "Scritto", weight = weight, notes = null,
    period = null, periodCode = null, teacher = null, color = color,
  )

  @Test
  fun aFirstReadingKeepsThemFiveWithTheIdsOfTheOldVersion() {
    refresh()

    assertEquals(savedBy7171.map { it.id to it.weight }, table.map { it.id to it.weight })
    assertEquals(listOf(1.0), table.map { it.toGrade().effectiveWeight() }.filter { it > 0.0 })
  }

  @Test
  fun theOnesSavedBy7171StayFiveWithoutNoticesOrHistory() {
    table = savedBy7171

    refresh()
    refresh()

    assertEquals(savedBy7171.map { it.id to it.weight }, table.map { it.id to it.weight })
    val changes = gradeNotificationChanges(savedBy7171.map { it.toGrade() }, table.map { it.toGrade() })
    assertEquals(0, changes.newItems.size)
    assertEquals(0, changes.updatedItems.size)
    coVerify(exactly = 0) { changeHistoryDao.upsertAll(any()) }
    assertEquals(listOf(1.0), table.map { it.toGrade().effectiveWeight() }.filter { it > 0.0 })
  }

  private fun refresh() = runBlocking {
    mockkStatic(Log::class)
    every { Log.i(any(), any()) } returns 0
    every { Log.e(any(), any()) } returns 0
    val server = MockWebServer().apply { start() }
    try {
      val retrofit = Retrofit.Builder().baseUrl(server.url("/rest/")).addConverterFactory(GsonConverterFactory.create()).build()
      val manager = mockk<ApiSessionManager> {
        every { currentSession() } returns session
        every { canUseRest() } returns true
      }
      val rest = ClassevivaRestClient(
        Json, retrofit.create(ClassevivaApiService::class.java), retrofit.create(ClassevivaAuthService::class.java), manager,
      )
      server.enqueue(MockResponse().setBody(fiveGrades))
      assertEquals(emptyList<String>(), coordinator(rest).refreshSections(force = true, sections = setOf(GradesSection)).failedSections)
    } finally {
      server.shutdown()
    }
  }

  private fun coordinator(rest: ClassevivaRestClient): SchoolSyncCoordinator {
    val gradeDao = mockk<GradeDao>(relaxed = true) {
      coEvery { getByYearOnce(any(), any()) } answers { table }
      coEvery { replaceByYear(any(), any(), any()) } answers {
        table = thirdArg<List<GradeEntity>>().associateBy { it.id }.values.toList()
      }
    }
    return SchoolSyncCoordinator(
      json = Json,
      restClient = rest,
      portalClient = mockk(relaxed = true),
      sessionStore = testSessionStore(null).also { it.writeSession(session) },
      schoolYearStore = mockk<SchoolYearStore>(relaxed = true) {
        every { observeSelectedSchoolYear() } returns flowOf(year)
        every { currentSchoolYearRef() } returns year
      },
      timetableTemplateStore = mockk(relaxed = true),
      snapshotCacheDao = mockk<SnapshotCacheDao>(relaxed = true) { coEvery { getByKey(any()) } returns null },
      syncMetadataDao = mockk<SyncMetadataDao>(relaxed = true) { coEvery { get(any(), any(), any()) } returns null },
      gradeDao = gradeDao,
      agendaDao = mockk(relaxed = true),
      changeHistoryDao = changeHistoryDao,
      absenceDao = mockk(relaxed = true),
      communicationDao = mockk(relaxed = true),
      materialDao = mockk(relaxed = true),
      documentDao = mockk(relaxed = true),
      privateAssetStore = mockk(relaxed = true),
      predictiveTimetableUseCase = mockk(relaxed = true),
      customEventDao = mockk(relaxed = true),
      studentScoreDao = mockk(relaxed = true),
      settingsStore = mockk(relaxed = true),
    ).also {
      it.snapshotTransactions = object : BackupTransactionRunner {
        override suspend fun <T> inTransaction(block: suspend () -> T): T = block()
      }
      it.attachSession(session)
    }
  }
}
