package dev.antigravity.classevivaexpressive.wear

import dev.antigravity.classevivaexpressive.core.data.repository.WearSchoolData
import dev.antigravity.classevivaexpressive.core.domain.model.*
import dev.antigravity.classevivaexpressive.core.domain.wear.*
import dev.antigravity.fluidengine.wear.sync.FluidWearEvent
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SchoolWearBridgeTest {
  private val zone = ZoneId.of("Europe/Rome")
  private val base = LocalDateTime.of(2026, 12, 10, 10, 0).atZone(zone).toInstant().toEpochMilli()
  private val signedIn = UserSession(token = "t", studentId = "S1", username = "u", profile = StudentProfile())
  private val session = MutableStateFlow<UserSession?>(signedIn)
  private val data = MutableStateFlow(WearSchoolData())
  private var reads = 0
  private var blocked = false
  private var writes = 0
  private var saved = WearPublication(node = "watch")
  private val store = object : WearPublicationStore {
    override fun load() = saved
    override fun save(state: WearPublication) { writes++; saved = state }
  }

  private val published = mutableListOf<FluidWearStatus>()
  private val withdrawn = mutableListOf<String>()
  private var publishError: Throwable? = null
  private var failWithdraw = false
  private var failPublish = false
  private var afterPut: () -> Unit = {}
  private val transport = object : WearStatusTransport {
    override suspend fun publish(status: FluidWearStatus): Boolean {
      publishError?.let { throw it }
      if (failPublish) return false
      published += status
      afterPut()
      return true
    }
    override suspend fun withdraw(key: String): Boolean {
      if (failWithdraw) return false
      withdrawn += key
      return true
    }
  }

  private fun TestScope.publisher() = SchoolWearPublisher(
    session, { _, year ->
      assertEquals("2026-2027", year.id)
      reads++
      if (blocked) flow { awaitCancellation() } else data
    }, transport, store,
    clock = SchoolWearClock({ base + testScheduler.currentTime }, { zone }),
    ioDispatcher = StandardTestDispatcher(testScheduler),
  )

  @Test fun noNodeNoReadsThenOnlyOneSeriesEvenAcrossRestartAndRefresh() = runTest {
    saved = WearPublication()
    data.value = WearSchoolData(timetable = TimetableTemplate(slots = listOf(
      TemplateSlot(dayOfWeek = 4, time = "10:00", durationMinutes = 60, subject = "INGLESE"),
    )))
    val first = publisher()
    val job = first.start(backgroundScope)
    assertSame(job, first.start(backgroundScope))
    advanceTimeBy(61_000)
    assertEquals(0, reads)
    assertTrue(published.isEmpty())
    first.seen("n")
    advanceTimeBy(600)
    assertEquals(listOf(SchoolWearKeys.Sync) + SchoolWearKeys.All, published.map { it.key })
    assertEquals(3, writes) // n, ambito, impronte
    job.cancelAndJoin()
    published.clear()
    val next = publisher()
    next.start(backgroundScope)
    advanceTimeBy(3_600_000)
    assertTrue(published.isEmpty())
    assertEquals(3, writes)
    val versions = saved.keys.mapValues { it.value.version }
    assertTrue(next.publishNow("request", versions))
    assertEquals(listOf(SchoolWearKeys.Sync), published.map { it.key })
    assertEquals(versions, SchoolWearCodec.decodeSync(published.single().detail)?.versions)
    assertEquals(3, writes)
    published.clear()
    assertTrue(next.publishNow("missing", versions - SchoolWearKeys.Average))
    assertEquals(listOf(SchoolWearKeys.Average, SchoolWearKeys.Sync), published.map { it.key })
    published.clear()
    data.value = data.value.copy(grades = listOf(Grade("g", "MATEMATICA", "8", 8.0, date = "2026-12-09", type = "Scritto")))
    advanceTimeBy(600)
    assertEquals(listOf(SchoolWearKeys.Average, SchoolWearKeys.RecentGrades), published.map { it.key })
    assertEquals("8", published.first().value)
    published.clear()
    data.value = data.value.copy(homeworks = listOf(Homework("h", "MATEMATICA", "Tema", "2026-12-11")))
    advanceTimeBy(600)
    assertEquals(listOf(SchoolWearKeys.NextUp, SchoolWearKeys.OpenTasks), published.map { it.key })
    assertTrue(withdrawn.isEmpty())
  }

  @Test fun logoutDuringPublishStopsItAndWithdrawsEverythingOnce() = runTest {
    val publisher = publisher()
    publisher.start(backgroundScope)
    afterPut = { if (published.last().key == SchoolWearKeys.Lesson) session.value = null }
    advanceTimeBy(600)
    assertEquals(listOf(SchoolWearKeys.Sync, SchoolWearKeys.Lesson, SchoolWearKeys.Sync), published.map { it.key })
    assertTrue(SchoolWearCodec.decodeSync(published.last().detail)!!.signedOut)
    assertEquals(SchoolWearKeys.All, withdrawn)
    assertTrue(publisher.publishNow())
    advanceTimeBy(120_000)
    assertEquals(SchoolWearKeys.All, withdrawn)
  }

  @Test fun failedWithdrawalSurvivesProcessDeathAndSignedOutRequestRetriesIt() = runTest {
    session.value = null
    failWithdraw = true
    val job = publisher().start(backgroundScope)
    runCurrent()
    assertTrue(saved.pendingWithdrawal)
    assertTrue(withdrawn.isEmpty())
    job.cancelAndJoin()
    val next = publisher()
    next.start(backgroundScope)
    runCurrent()
    failWithdraw = false
    assertTrue(next.publishNow("request"))
    assertEquals(SchoolWearKeys.All, withdrawn)
    assertFalse(saved.pendingWithdrawal)
    assertTrue(published.all { SchoolWearCodec.decodeSync(it.detail)?.signedOut == true })
  }

  @Test fun switchingStudentWithdrawsBeforeReadingNextScope() = runTest {
    val publisher = publisher()
    publisher.start(backgroundScope)
    advanceTimeBy(600)
    blocked = true
    session.value = signedIn.copy(studentId = "S2")
    runCurrent()
    assertEquals(SchoolWearKeys.All, withdrawn)
    assertFalse(publisher.publishNow("late"))
    assertTrue(published.none { SchoolWearCodec.decodeSync(it.detail)?.requestId == "late" })
  }

  @Test fun falseResultAndTransportFailuresAreRetried() = runTest {
    failPublish = true
    val publisher = publisher()
    val job = publisher.start(backgroundScope)
    advanceTimeBy(600)
    assertTrue(published.isEmpty())
    failPublish = false
    publishError = CancellationException("task")
    advanceTimeBy(60_000)
    assertTrue(job.isActive)
    publishError = IllegalStateException()
    advanceTimeBy(60_000)
    publishError = null
    advanceTimeBy(61_000)
    assertEquals(listOf(SchoolWearKeys.Sync) + SchoolWearKeys.All, published.map { it.key })
    publishError = LinkageError()
    assertFalse(publisher.publishNow("error"))
    assertTrue(job.isActive)
  }

  @Test fun absorbWearErrorsRethrowsARealCancellation() = runTest {
    var after = false
    val job = launch { absorbWearErrors { awaitCancellation() }; after = true }
    runCurrent()
    job.cancelAndJoin()
    assertTrue(job.isCancelled)
    assertFalse(after)
    assertFalse(absorbWearErrors { throw CancellationException("task") })
    assertTrue(absorbWearErrors {})
  }

  private fun event(type: String, payload: String = "") = FluidWearEvent("evt", type, payload, base)

  @Test fun scopedChangesKeepIdAndDirectionAndDoNotForcePublication() = runTest {
    val saved = mutableListOf<Pair<String, Boolean>>()
    val change = WearHomeworkChange(WearScope("S1", "2026-2027"), "hw", base)
    val handler = SchoolWearEventHandler({ actual, id, done ->
      assertEquals(change, actual)
      saved += id to done
      true
    }, { _, _ -> error("la spunta non rilegge tutto") })
    val payload = SchoolWearCodec.encodeChange(change)
    assertTrue(handler.handle(event(SchoolWearEvents.MarkHomeworkDone, payload)))
    assertTrue(handler.handle(event(SchoolWearEvents.UndoHomeworkDone, payload)))
    assertFalse(handler.handle(event(SchoolWearEvents.MarkHomeworkDone, "hw")))
    assertFalse(handler.handle(event(SchoolWearEvents.MarkHomeworkDone, "")))
    assertFalse(handler.handle(event("unknown")))
    assertEquals(listOf("evt" to true, "evt" to false), saved)
  }

  @Test fun saveFailureIsRefusedAndRequestSyncRequiresSuccessfulReadEvenWhenSignedOut() = runTest {
    val payload = SchoolWearCodec.encodeChange(WearHomeworkChange(WearScope("S1", "2026-2027"), "hw", base))
    val handler = SchoolWearEventHandler({ _, _, _ -> error("Room") }, { _, _ -> error("offline") })
    assertFalse(handler.handle(event(SchoolWearEvents.MarkHomeworkDone, payload)))
    assertFalse(handler.handle(event(SchoolWearEvents.RequestSync)))
    val publisher = publisher()
    val request = SchoolWearEventHandler({ _, _, _ -> false }, { id, versions -> publisher.publishNow(id, versions) })
    blocked = true
    assertFalse(request.handle(event(SchoolWearEvents.RequestSync)))
    session.value = null
    assertTrue(request.handle(event(SchoolWearEvents.RequestSync)))
    assertEquals(SchoolWearKeys.All, withdrawn)
  }

  @Test fun logoutInterruptsSuspensionEvenWhenAllRetriesAreSpent() = runTest {
    val publisher = publisher()
    assertTrue(publisher.publishNow())
    data.value = WearSchoolData(toJustify = 1)
    failPublish = true
    publisher.start(backgroundScope)
    advanceTimeBy(3_600_000)
    assertEquals(5, reads)
    failPublish = false
    session.value = null
    runCurrent()
    assertEquals(SchoolWearKeys.All, withdrawn)
    assertEquals(5, reads)
  }

  @Test fun hourlyRetryRecoversWithoutOpeningWatchOrChangingAccount() = runTest {
    val publisher = publisher()
    assertTrue(publisher.publishNow())
    data.value = WearSchoolData(toJustify = 2)
    failPublish = true
    publisher.start(backgroundScope)
    advanceTimeBy(3_600_000)
    assertEquals(5, reads)
    failPublish = false
    advanceTimeBy(8 * 60_000)
    assertEquals(6, reads)
    assertEquals("2", published.last { it.key == SchoolWearKeys.Absences }.value)
    advanceTimeBy(3_600_000)
    assertEquals(6, reads)
  }

  @Test fun unavailableWearableBacksOffToHourlyAndResumesOnNewContact() = runTest {
    val publisher = publisher()
    assertTrue(publisher.publishNow())
    data.value = WearSchoolData(toJustify = 1)
    failPublish = true
    publisher.start(backgroundScope)
    advanceTimeBy(62_000)
    assertEquals(3, reads)
    advanceTimeBy(61_000)
    assertEquals(3, reads)
    advanceTimeBy(3_600_000)
    assertEquals(5, reads)
    advanceTimeBy(3_600_000)
    assertEquals(6, reads)
    failPublish = false
    publisher.seen("watch")
    advanceTimeBy(600)
    assertEquals(7, reads)
    assertEquals("1", published.last { it.key == SchoolWearKeys.Absences }.value)
  }
}
