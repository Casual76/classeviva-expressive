package dev.antigravity.classevivaexpressive.core.data.repository

import androidx.room.Room
import dev.antigravity.classevivaexpressive.core.data.sync.SchoolSyncCoordinator
import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.database.database.AbsenceEntity
import dev.antigravity.classevivaexpressive.core.database.database.GradeEntity
import dev.antigravity.classevivaexpressive.core.database.database.SchoolDatabase
import dev.antigravity.classevivaexpressive.core.database.database.StudentScoreSnapshotEntity
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.util.Base64
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Il punteggio che si vede e quello che si salva, con l'archivio vero e un calcolo salvato dalla 7.17.1. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class StudentScoreRepositoryTest {
  private val app = RuntimeEnvironment.getApplication()
  private val year = SchoolYearRef(2026, 2027)
  private val db = Room.inMemoryDatabaseBuilder(app, SchoolDatabase::class.java).build()
  private val sync = mockk<SchoolSyncCoordinator> {
    coEvery { refreshSections(any(), any(), any()) } returns SyncStatus()
    every { attempts } returns MutableStateFlow(emptyMap())
  }
  private val repository = SchoolDataRepository(
    json = Json, snapshotCacheDao = db.snapshotCacheDao(), syncMetadataDao = db.syncMetadataDao(),
    customEventDao = db.customEventDao(), studentScoreDao = db.studentScoreDao(),
    downloadRecordDao = db.downloadRecordDao(), seenGradeDao = db.seenGradeDao(), subjectGoalDao = db.subjectGoalDao(),
    changeHistoryDao = db.changeHistoryDao(), gradeDao = db.gradeDao(), agendaDao = db.agendaDao(),
    agendaCategoryOverrideDao = db.agendaCategoryOverrideDao(), homeworkCompletionDao = db.homeworkCompletionDao(),
    absenceDao = db.absenceDao(), communicationDao = db.communicationDao(), attachmentCacheDao = db.attachmentCacheDao(),
    materialDao = db.materialDao(), documentDao = db.documentDao(), syncCoordinator = sync, downloadManager = mockk(),
    sessionStore = testSessionStore(), schoolYearStore = mockk { every { observeSelectedSchoolYear() } returns flowOf(year) },
    timetableTemplateStore = mockk(), capabilityResolver = mockk(), predictiveTimetableUseCase = mockk(),
    externalDashboardInvalidators = emptySet(), context = app, reminderRefresher = SchoolReminderRefresher.NoOp,
  )

  /** Come lo salvava la 7.17.1 a settembre: nessun voto, 61 punti lo stesso, e il giudizio della vecchia scala. */
  private val oldPayload = """{"score":61.0,"label":"In crescita","computedAtEpochMillis":1000,"components":[""" +
    """{"title":"Media","value":36.0,"maxValue":60.0,"weight":0.6},{"title":"Frequenza","value":25.0,"maxValue":25.0,"weight":0.25},""" +
    """{"title":"Costanza","value":0.0,"maxValue":15.0,"weight":0.15}],"sharePayload":"vecchio"}"""

  @After fun close() = db.close()

  private suspend fun saveTheOldScore() =
    db.studentScoreDao().upsert(StudentScoreSnapshotEntity("score-1000", oldPayload, 1000L))

  private suspend fun registerGrade(id: String, value: Double?, weight: Double? = null) = db.gradeDao().upsertAll(
    listOf(
      GradeEntity(
        id = id, studentId = "student-1", schoolYearId = year.id, subject = "Matematica", valueLabel = "$value",
        numericValue = value, description = null, date = "2026-10-12", type = "Orale", weight = weight, notes = null,
        period = null, periodCode = null, teacher = null, color = null,
      ),
    ),
  )

  @Test fun withoutGradesThereIsNoScoreAndNothingIsSaved() = runBlocking {
    assertNull("nessun voto: nessun punteggio", repository.observeCurrentScore().first())
    saveTheOldScore()
    // Un giudizio a parole e un voto che non fa media non danno una media.
    registerGrade("giudizio", null)
    registerGrade("escluso", 9.0, weight = 0.0)
    assertNull("nemmeno quello salvato prima", repository.observeCurrentScore().first())
    assertNull(repository.refreshStudentScore(force = true).getOrThrow())
    assertEquals("lo storico resta com'era", listOf(oldPayload), db.studentScoreDao().getAll().map { it.payload })
    assertEquals(61.0, repository.observeSnapshots().first().single().score, 0.0)
    assertEquals(NoStudentScoreMessage, repository.exportCurrentPayload().exceptionOrNull()?.message)
    assertEquals(NoStudentScoreMessage, repository.importPayload(oldPayload).exceptionOrNull()?.message)
  }

  @Test fun withTheFirstGradeTheScoreIsOfTodayAndJoinsTheHistory() = runBlocking {
    saveTheOldScore()
    registerGrade("voto", 8.0)
    db.absenceDao().upsertAll(
      listOf(
        AbsenceEntity(
          id = "a", studentId = "student-1", schoolYearId = year.id, date = "2026-10-13", type = "ABSENCE", justified = true,
          canJustify = false, justificationDate = null, justificationReason = null, justifyUrl = null, detailUrl = null,
        ),
      ),
    )
    // 48 di media, 23,5 di frequenza, 2,5 di costanza.
    val current = repository.observeCurrentScore().first()!!
    assertEquals(74.0, current.score, 0.0)
    assertEquals("Molto buono", current.label)
    assertEquals("solo la pagina aggiunge allo storico", 1, db.studentScoreDao().getAll().size)

    assertEquals(74.0, repository.refreshStudentScore(force = true).getOrThrow()!!.score, 0.0)
    assertEquals(listOf(74.0, 61.0), repository.observeSnapshots().first().map { it.score })
  }

  @Test fun aScoreSharedByAnOlderVersionIsStillCompared() = runBlocking {
    registerGrade("voto", 8.0)
    val shared = Base64.getUrlEncoder().withoutPadding().encodeToString(oldPayload.encodeToByteArray())
    val comparison = repository.importPayload(shared).getOrThrow()
    assertEquals(61.0, comparison.imported.score, 0.0)
    assertEquals(75.5 - 61.0, comparison.difference, 1e-9)
    assertTrue(repository.exportCurrentPayload().getOrThrow().isNotBlank())
  }
}
