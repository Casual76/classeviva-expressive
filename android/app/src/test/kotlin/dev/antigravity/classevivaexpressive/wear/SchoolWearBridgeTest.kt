package dev.antigravity.classevivaexpressive.wear

import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.StudentProfile
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.UserSession
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearEvents
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import dev.antigravity.fluidengine.wear.sync.FluidWearEvent
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SchoolWearBridgeTest {
  private val zone: ZoneId = ZoneId.of("Europe/Rome")
  private val baseMillis = LocalDateTime.of(2026, 12, 10, 10, 0).atZone(zone).toInstant().toEpochMilli()

  private val signedIn = UserSession(token = "t", studentId = "S1", username = "u", profile = StudentProfile())

  private class FakeTransport : WearStatusTransport {
    val published = mutableListOf<FluidWearStatus>()
    val withdrawn = mutableListOf<String>()
    var failPublish: Throwable? = null
    var failWithdraw: Throwable? = null

    override suspend fun publish(status: FluidWearStatus) {
      failPublish?.let { throw it }
      published += status
    }

    override suspend fun withdraw(key: String) {
      failWithdraw?.let { throw it }
      withdrawn += key
    }
  }

  private class Sources {
    val timetable = MutableStateFlow(TimetableTemplate())
    val lessons = MutableStateFlow(emptyList<Lesson>())
    val grades = MutableStateFlow(emptyList<Grade>())
    val periods = MutableStateFlow(emptyList<Period>())
    val agenda = MutableStateFlow(emptyList<AgendaItem>())
    val homeworks = MutableStateFlow(emptyList<Homework>())
    val communications = MutableStateFlow(emptyList<Communication>())
    val notes = MutableStateFlow(emptyList<Note>())

    fun asSources() = SchoolWearSources(timetable, lessons, grades, periods, agenda, homeworks, communications, notes)
  }

  private fun TestScope.publisher(
    session: MutableStateFlow<UserSession?>,
    sources: Sources,
    transport: WearStatusTransport,
  ) = SchoolWearPublisher(
    session = session,
    sources = sources.asSources(),
    transport = transport,
    clock = SchoolWearClock(nowMillis = { baseMillis + testScheduler.currentTime }, zoneId = { zone }),
    ioDispatcher = StandardTestDispatcher(testScheduler),
    debounceMillis = 500L,
    tickMillis = 60_000L,
  )

  // --- Publisher ---------------------------------------------------------------------------------

  @Test
  fun signedInPublishesEveryKeyOnceThenOnlyWhatChanges() = runTest {
    val session = MutableStateFlow<UserSession?>(signedIn)
    val sources = Sources()
    val transport = FakeTransport()
    publisher(session, sources, transport).start(backgroundScope)

    advanceTimeBy(600)
    runCurrent()
    assertEquals(SchoolWearKeys.All, transport.published.map { it.key })

    // Un battito con gli stessi dati non ripubblica niente (updatedAtMillis non conta).
    transport.published.clear()
    advanceTimeBy(60_000)
    runCurrent()
    assertEquals(emptyList<String>(), transport.published.map { it.key })

    // Un voto nuovo cambia solo media e voti recenti.
    sources.grades.value = listOf(
      Grade(id = "g1", subject = "MATEMATICA", valueLabel = "8", numericValue = 8.0, date = "2026-12-09", type = "Scritto"),
    )
    advanceTimeBy(600)
    runCurrent()
    assertEquals(
      setOf(SchoolWearKeys.Average, SchoolWearKeys.RecentGrades),
      transport.published.map { it.key }.toSet(),
    )
    assertEquals("8", transport.published.first { it.key == SchoolWearKeys.Average }.value)
    assertTrue(transport.withdrawn.isEmpty())
  }

  @Test
  fun logoutWithdrawsEveryKeyOnlyOnce() = runTest {
    val session = MutableStateFlow<UserSession?>(signedIn)
    val transport = FakeTransport()
    val publisher = publisher(session, Sources(), transport)
    publisher.start(backgroundScope)
    advanceTimeBy(600)
    runCurrent()

    session.value = null
    runCurrent()
    assertEquals(SchoolWearKeys.All, transport.withdrawn)

    // Gia' ritirato: ne' il battito ne' una richiesta del polso ripetono le cancellazioni.
    advanceTimeBy(120_000)
    runCurrent()
    publisher.publishNow()
    runCurrent()
    assertEquals(SchoolWearKeys.All, transport.withdrawn)
  }

  @Test
  fun signedOutAtStartWithdrawsEverythingAndPublishesNothing() = runTest {
    val transport = FakeTransport()
    publisher(MutableStateFlow(null), Sources(), transport).start(backgroundScope)
    advanceTimeBy(600)
    runCurrent()

    assertEquals(SchoolWearKeys.All, transport.withdrawn)
    assertTrue(transport.published.isEmpty())
  }

  @Test
  fun publishNowForcesEveryKeyEvenIfUnchanged() = runTest {
    val transport = FakeTransport()
    val publisher = publisher(MutableStateFlow(signedIn), Sources(), transport)
    publisher.start(backgroundScope)
    advanceTimeBy(600)
    runCurrent()
    transport.published.clear()

    publisher.publishNow()
    assertEquals(SchoolWearKeys.All, transport.published.map { it.key })
  }

  @Test
  fun startTwiceDoesNotStartASecondLoop() = runTest {
    val transport = FakeTransport()
    val publisher = publisher(MutableStateFlow(signedIn), Sources(), transport)
    val first = publisher.start(backgroundScope)
    val second = publisher.start(backgroundScope)
    advanceTimeBy(600)
    runCurrent()

    assertTrue(first === second)
    assertEquals(SchoolWearKeys.All.size, transport.published.size)
  }

  @Test
  fun transportErrorsAreAbsorbedAndRetriedOnTheNextTick() = runTest {
    val transport = FakeTransport().apply { failPublish = IllegalStateException("API Wearable non disponibile") }
    val publisher = publisher(MutableStateFlow(signedIn), Sources(), transport)
    val job = publisher.start(backgroundScope)
    advanceTimeBy(600)
    runCurrent()
    assertTrue(job.isActive)
    assertTrue(transport.published.isEmpty())

    // Anche un Task di Play services annullato da solo non ferma il ciclo.
    transport.failPublish = CancellationException("Task annullato")
    advanceTimeBy(60_000)
    runCurrent()
    assertTrue(job.isActive)

    transport.failPublish = null
    advanceTimeBy(60_000)
    runCurrent()
    assertEquals(SchoolWearKeys.All, transport.published.map { it.key })

    // publishNow non lancia neanche lui.
    transport.failPublish = LinkageError("play-services-wearable assente")
    publisher.publishNow()
    assertTrue(job.isActive)
  }

  @Test
  fun failedWithdrawalIsRetriedOnTheNextRequest() = runTest {
    val session = MutableStateFlow<UserSession?>(null)
    val transport = FakeTransport().apply { failWithdraw = RuntimeException("offline") }
    val publisher = publisher(session, Sources(), transport)
    publisher.start(backgroundScope)
    runCurrent()
    assertTrue(transport.withdrawn.isEmpty())

    transport.failWithdraw = null
    publisher.publishNow()
    assertEquals(SchoolWearKeys.All, transport.withdrawn)
  }

  @Test
  fun absorbWearErrorsRethrowsARealCancellation() = runTest {
    var afterAbsorb = false
    val job = launch {
      absorbWearErrors { awaitCancellation() }
      afterAbsorb = true
    }
    runCurrent()
    job.cancel()
    runCurrent()

    assertTrue(job.isCancelled)
    assertFalse(afterAbsorb)
    assertFalse(absorbWearErrors { throw CancellationException("Task annullato") })
    assertTrue(absorbWearErrors { })
  }

  // --- Eventi del polso --------------------------------------------------------------------------

  private class HandlerProbe(signedIn: Boolean) {
    var signedIn = signedIn
    val saved = mutableListOf<Pair<String, Boolean>>()
    var publishCount = 0
    var failSave: Exception? = null
    var failPublish: Exception? = null

    val handler = SchoolWearEventHandler(
      isSignedIn = { this.signedIn },
      setHomeworkDone = { id, done ->
        failSave?.let { throw it }
        saved += id to done
      },
      publishNow = {
        publishCount++
        failPublish?.let { throw it }
      },
    )
  }

  private fun event(type: String, payload: String = "") =
    FluidWearEvent(id = "evt-1", type = type, payload = payload, createdAtMillis = baseMillis)

  @Test
  fun markHomeworkDoneSavesAndRepublishes() = runTest {
    val probe = HandlerProbe(signedIn = true)

    assertTrue(probe.handler.handle(event(SchoolWearEvents.MarkHomeworkDone, "hw-42")))
    assertEquals(listOf("hw-42" to true), probe.saved)
    assertEquals(1, probe.publishCount)
  }

  @Test
  fun undoHomeworkDoneSavesAndRepublishes() = runTest {
    val probe = HandlerProbe(signedIn = true)

    assertTrue(probe.handler.handle(event(SchoolWearEvents.UndoHomeworkDone, " hw-42 ")))
    assertEquals(listOf("hw-42" to false), probe.saved)
    assertEquals(1, probe.publishCount)
  }

  @Test
  fun requestSyncRepublishesWithoutSaving() = runTest {
    val probe = HandlerProbe(signedIn = true)

    assertTrue(probe.handler.handle(event(SchoolWearEvents.RequestSync)))
    assertTrue(probe.saved.isEmpty())
    assertEquals(1, probe.publishCount)
  }

  @Test
  fun signedOutRefusesEverything() = runTest {
    val probe = HandlerProbe(signedIn = false)

    assertFalse(probe.handler.handle(event(SchoolWearEvents.MarkHomeworkDone, "hw-42")))
    assertFalse(probe.handler.handle(event(SchoolWearEvents.UndoHomeworkDone, "hw-42")))
    assertFalse(probe.handler.handle(event(SchoolWearEvents.RequestSync)))
    assertTrue(probe.saved.isEmpty())
    assertEquals(0, probe.publishCount)
  }

  @Test
  fun blankPayloadOrUnknownTypeIsRefused() = runTest {
    val probe = HandlerProbe(signedIn = true)

    assertFalse(probe.handler.handle(event(SchoolWearEvents.MarkHomeworkDone, "")))
    assertFalse(probe.handler.handle(event(SchoolWearEvents.UndoHomeworkDone, "   ")))
    assertFalse(probe.handler.handle(event("play_music", "x")))
    assertTrue(probe.saved.isEmpty())
    assertEquals(0, probe.publishCount)
  }

  @Test
  fun saveFailureIsRefusedWithoutCrashing() = runTest {
    val probe = HandlerProbe(signedIn = true).apply { failSave = IllegalStateException("Room chiuso") }

    assertFalse(probe.handler.handle(event(SchoolWearEvents.MarkHomeworkDone, "hw-42")))
    assertEquals(0, probe.publishCount)
  }

  @Test
  fun republishFailureDoesNotChangeTheReceipt() = runTest {
    val probe = HandlerProbe(signedIn = true).apply { failPublish = RuntimeException("Wearable API non disponibile") }

    assertTrue(probe.handler.handle(event(SchoolWearEvents.MarkHomeworkDone, "hw-42")))
    assertTrue(probe.handler.handle(event(SchoolWearEvents.RequestSync)))
    assertEquals(listOf("hw-42" to true), probe.saved)
  }
}
