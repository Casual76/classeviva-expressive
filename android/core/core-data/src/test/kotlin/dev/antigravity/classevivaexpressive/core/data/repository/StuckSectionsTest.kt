package dev.antigravity.classevivaexpressive.core.data.repository

import dev.antigravity.classevivaexpressive.core.data.testSessionStore
import dev.antigravity.classevivaexpressive.core.database.database.SyncMetadataDao
import dev.antigravity.classevivaexpressive.core.database.database.SyncMetadataEntity
import dev.antigravity.classevivaexpressive.core.datastore.SchoolYearStore
import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import dev.antigravity.classevivaexpressive.core.datastore.StoredAuthSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkClass
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class StuckSectionsTest {
  private val hour = 3_600_000L
  private val start = 1_000 * hour
  private val going = row(AgendaSection, attempt = start + 25 * hour, success = start + 25 * hour)

  @Test fun aSectionThatFailsForADayWhileOthersGoSaysSinceWhen() = runTest {
    val failing = row(GradesSection, attempt = start + 25 * hour, success = start, error = "Risposta inattesa")
    assertEquals(listOf(start), since(listOf(failing, going)))
    assertEquals(listOf(null), since(listOf(failing, going), section = AgendaSection))
  }

  @Test fun shortFailuresNoNetworkAndSectionsNeverReadSayNothing() = runTest {
    val failing = row(GradesSection, attempt = start + 25 * hour, success = start + 2 * hour, error = "Errore 503")
    assertEquals("meno di un giorno", listOf(null), since(listOf(failing, going)))
    val offline = going.copy(lastSuccessAtEpochMillis = start, lastError = "Rete assente")
    assertEquals(
      "tutto fermo",
      listOf(null),
      since(listOf(offline.copy(section = GradesSection), offline)),
    )
    assertEquals("mai letta", listOf(null), since(listOf(failing.copy(lastSuccessAtEpochMillis = null), going)))
    val asleep = row(GradesSection, attempt = start, success = start)
    assertEquals("non richiesta, ma nessun errore", listOf(null), since(listOf(asleep, going)))
  }

  @Test fun theLineStaysStillDuringARoundAndGoesAwayOnSuccess() = runTest {
    val failing = row(GradesSection, attempt = start + 25 * hour, success = start, error = "Risposta inattesa")
    val running = failing.copy(lastAttemptAtEpochMillis = start + 26 * hour, lastError = null)
    val recovered = running.copy(lastSuccessAtEpochMillis = start + 26 * hour)
    assertEquals(
      listOf(start, null),
      since(listOf(failing, going), listOf(running, going), listOf(failing, going), listOf(running, going), listOf(recovered, going)),
    )
  }

  @Test fun everyPageAsksForItsOwnSection() = runTest {
    val year = SchoolYearRef(2026, 2027)
    val rows = listOf(GradesSection, AgendaSection, CommunicationsSection, AbsencesSection)
      .mapIndexed { index, section -> row(section, start + 48 * hour, start + index, "Risposta inattesa") } +
      row(LessonsSection, start + 48 * hour, start + 48 * hour)
    val repository = repository(MutableStateFlow(year)) { _, section -> rows.firstOrNull { it.section == section } }

    assertEquals(start, repository.observeGradesStuckSince().first())
    assertEquals(start + 1, repository.observeAgendaStuckSince().first())
    assertEquals(start + 2, repository.observeCommunicationsStuckSince().first())
    assertEquals(start + 3, repository.observeAbsencesStuckSince().first())
  }

  /** Cambiato anno mentre la sezione si sta leggendo, la data dell'anno di prima non resta sulla pagina aperta. */
  @Test fun theLineOfAnotherYearDoesNotStay() = runBlocking {
    val year = SchoolYearRef(2026, 2027)
    val selected = MutableStateFlow(year)
    val repository = repository(selected) { schoolYearId, section ->
      when {
        section != GradesSection -> going.copy(section = section)
        schoolYearId == year.id -> row(section, start + 25 * hour, start, "Risposta inattesa")
        else -> row(section, start + 25 * hour, start + hour)
      }
    }
    val seen = Channel<Long?>(Channel.UNLIMITED)
    val page = launch { repository.observeGradesStuckSince().collect { seen.send(it) } }

    assertEquals(start, seen.receive())
    selected.value = SchoolYearRef(2025, 2026)
    assertNull(withTimeout(5_000) { seen.receive() })
    page.cancel()
  }

  /** Un accesso rinnovato a meta' di un giro e' dello stesso studente: la riga resta dov'e'. */
  @Test fun aRenewedAccessDoesNotHideTheLine() = runBlocking {
    val sessions = testSessionStore()
    var grades = row(GradesSection, start + 25 * hour, start, "Risposta inattesa")
    val repository = repository(MutableStateFlow(SchoolYearRef(2026, 2027)), sessions) { _, section ->
      if (section == GradesSection) grades else going.copy(section = section)
    }
    val seen = Channel<Long?>(Channel.UNLIMITED)
    val page = launch { repository.observeGradesStuckSince().collect { seen.send(it) } }

    assertEquals(start, seen.receive())
    grades = grades.copy(lastAttemptAtEpochMillis = start + 26 * hour, lastError = null)
    val renewed = StudentProfile(id = "student-1")
    sessions.writeAuthSnapshot(StoredAuthSnapshot(session = UserSession("token-2", "student-1", "student", renewed)))
    delay(300)
    assertTrue(seen.isEmpty)
    page.cancel()
  }

  private fun repository(
    selected: Flow<SchoolYearRef>,
    sessions: SessionStore = testSessionStore(),
    metadata: (schoolYearId: String, section: String) -> SyncMetadataEntity?,
  ): SchoolDataRepository {
    val parts = listOf(
      sessions,
      mockk<SchoolYearStore> { every { observeSelectedSchoolYear() } returns selected },
      mockk<SyncMetadataDao> {
        every { observe("student-1", any(), any()) } answers { flowOf(metadata(secondArg(), thirdArg())) }
      },
    )
    val constructor = SchoolDataRepository::class.java.constructors.single { !it.isSynthetic }
    return constructor.newInstance(
      *constructor.parameterTypes.map { type ->
        parts.firstOrNull(type::isInstance) ?: mockkClass(type.kotlin, relaxed = true)
      }.toTypedArray(),
    ) as SchoolDataRepository
  }

  private suspend fun since(vararg states: List<SyncMetadataEntity>, section: String = GradesSection): List<Long?> =
    flowOf(*states).stuckSince(section).toList()

  private fun row(section: String, attempt: Long, success: Long?, error: String? = null) = SyncMetadataEntity(
    studentId = "1", schoolYearId = "2026-2027", section = section,
    lastAttemptAtEpochMillis = attempt, lastSuccessAtEpochMillis = success, lastError = error,
  )
}
