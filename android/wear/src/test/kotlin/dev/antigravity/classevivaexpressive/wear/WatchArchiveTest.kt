package dev.antigravity.classevivaexpressive.wear

import dev.antigravity.classevivaexpressive.core.domain.wear.*
import dev.antigravity.fluidengine.wear.sync.*
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class WatchArchiveTest {
  private val zone = ZoneId.of("Europe/Rome")
  private val today = LocalDate.of(2026, 12, 10)
  private fun at(hour: Int, minute: Int = 0, days: Long = 0L) =
    today.plusDays(days).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

  private val scope = WearScope("S1", "2026-2027")
  private fun status(key: String, raw: String, version: Long = at(7)) =
    FluidWearStatus(key, key, "0", raw, updatedAtMillis = version)

  @Test fun wholeDayOfflineBoundariesAndMidnight() {
    val schedule = WearSchedulePayload(
      "Oggi",
      listOf(
        WearLessonEntry("08:00", "09:00", "Italiano", live = false),
        WearLessonEntry("09:00", "10:00", "Storia", live = false),
        WearLessonEntry("10:15", "11:15", "Latino", live = true),
      ),
      date = today.toString(),
      following = listOf(WearSchoolDay(today.plusDays(1).toString(), listOf(WearLessonEntry("08:00", "09:00", "Musica")))),
    )
    val rich = status(SchoolWearKeys.TodaySchedule, SchoolWearCodec.encodeSchedule(schedule)).copy(staleAfterMillis = at(0, days = 2))
    val data = mapOf(rich.key to rich, SchoolWearKeys.Lesson to status(SchoolWearKeys.Lesson, "vecchio"))
    val decoder = WatchSnapshotDecoder()
    fun read(now: Long) = decoder.snapshot(data, now, zone)
    assertEquals("Prossima", WearStateMapper.lessonHeading(read(at(7)), at(7)))
    assertEquals(at(8), read(at(7)).nextBoundaryMillis)
    assertEquals("Italiano", read(at(8)).lesson?.title)
    assertEquals("09:00", read(at(8)).lesson?.value)
    assertEquals("Adesso", WearStateMapper.lessonHeading(read(at(8)), at(8)))
    assertEquals(0.5f, read(at(8, 30)).lesson!!.progress!!, 0.001f)
    assertEquals("Storia", read(at(9)).lesson?.title)
    assertEquals(at(10), read(at(9)).nextBoundaryMillis)
    assertEquals(listOf(false, true, false), read(at(9)).schedule!!.lessons.map { it.live })
    assertNull(read(at(10)).lesson?.progress)
    assertEquals(at(10, 15), read(at(10)).nextBoundaryMillis)
    assertEquals("Latino", read(at(10, 15)).lesson?.title)
    assertEquals("Domani", read(at(11, 15)).schedule?.dayLabel)
    assertEquals("Musica", read(at(23)).lesson?.title)
    assertEquals(at(8, days = 1), read(at(23)).nextBoundaryMillis)
    assertEquals("Oggi", read(at(0, days = 1)).schedule?.dayLabel)
    assertEquals("Adesso", WearStateMapper.lessonHeading(read(at(8, days = 1)), at(8, days = 1)))
    assertNull(read(at(10, days = 1)).nextBoundaryMillis)
    assertNull(read(at(0, days = 2)).lesson)
    assertTrue(read(at(0, days = 2)).scheduleStale)
  }

  @Test fun countsAndDatesRollOverLocallyAndExpiredRichKeysAreHidden() {
    val date = today.toString()
    val tomorrow = today.plusDays(1).toString()
    val tasks = WearTasksPayload(
      items = listOf(WearTaskEntry("a", "Tema", dueDate = date), WearTaskEntry("b", "Test", dueDate = tomorrow, kind = WearTaskKind.ASSESSMENT)),
      counts = listOf(WearDueCounts(date, homework = 21, totalHomework = 22), WearDueCounts(tomorrow, assessments = 1)),
      scope = scope,
    )
    val raw = status(SchoolWearKeys.OpenTasks, SchoolWearCodec.encodeTasks(tasks)).copy(staleAfterMillis = at(10, days = 1))
    val grades = status(SchoolWearKeys.RecentGrades, SchoolWearCodec.encodeGrades(WearGradesPayload(7.5)))
      .copy(staleAfterMillis = at(9))
    val data = mapOf(raw.key to raw, grades.key to grades)
    val decoder = WatchSnapshotDecoder()
    val first = decoder.snapshot(data, at(8), zone)
    assertSame(first.grades, decoder.snapshot(data, at(8, 10), zone).grades)
    assertEquals(21, first.todayHomework)
    assertEquals("21 compiti da fare\n21 per oggi", WearStateMapper.tasksSummary(first))
    assertEquals("21 compiti · 1 verifica", WearStateMapper.tasksSubtitle(first.tasks))
    assertEquals("Aggiornato alle 07:00", WearStateMapper.updatedLabel(first, zone, at(8)))
    val next = decoder.snapshot(data, at(0, days = 1), zone)
    assertEquals(0, next.todayHomework)
    assertEquals("1 verifica", WearStateMapper.tasksSubtitle(next.tasks))
    assertEquals("Oggi", next.nextUp?.value)
    assertNull(next.grades)
    assertNull(decoder.snapshot(data, at(10, days = 1), zone).tasks)
    assertEquals("Domani", relativeDate(tomorrow, today))
    assertEquals("mar 15 dic", relativeDate("2026-12-15", today))
  }

  @Test fun offlineTickIsInvalidatedOnScopeChangeAndAbsentDataIsRemovedOnlyOnFullPull() {
    val disk = FluidWearMemoryStore()
    val archive = WatchArchive(disk)
    val sync = archive.sync
    val key = SchoolWearKeys.OpenTasks
    fun publish(account: WearScope) = archive.update {
      sync.statuses.put(status(key, SchoolWearCodec.encodeTasks(WearTasksPayload(scope = account))))
    }
    assertFalse(archive.snapshot(emptyMap(), at(7)).signedOut)
    publish(scope)
    val first = archive.enqueueHomework(scope, "hw", SchoolWearEvents.MarkHomeworkDone)!!
    val second = archive.enqueueHomework(scope, "hw", SchoolWearEvents.UndoHomeworkDone)!!
    assertTrue(SchoolWearCodec.decodeChange(second.payload)!!.revision > SchoolWearCodec.decodeChange(first.payload)!!.revision)
    assertEquals(second, WearStateMapper.latestHomeworkDelivery("hw", sync.outbox.deliveries.value, scope)?.event)
    archive.update {}
    assertEquals(2, sync.outbox.due().size)
    assertEquals(2, archive.due().size)
    val other = scope.copy(studentId = "S2")
    sync.outbox.markSent(first.id)
    val invalidated = mutableListOf<String>()
    archive.update(forget = { invalidated += it }) {
      sync.statuses.put(status(key, SchoolWearCodec.encodeTasks(WearTasksPayload(scope = other))))
    }
    assertEquals(listOf(first.id), invalidated)
    assertTrue(archive.due(resendAll = true).isEmpty())
    assertEquals(FluidWearDeliveryState.Expired, archive.delivery(first.id)?.state)
    assertFalse(archive.delivery(first.id)!!.confirmedByPhone)
    val restored = WatchArchive(disk)
    assertTrue(restored.due(resendAll = true).isEmpty())
    restored.update {
      restored.sync.statuses.put(status(key, SchoolWearCodec.encodeTasks(WearTasksPayload(scope = scope))))
    }
    assertTrue(restored.due(resendAll = true).isEmpty())
    val receipt = FluidWearReceipt(first.id, FluidWearReceiptOutcome.Registered, sync.now())
    restored.update { restored.sync.route(FluidWearPaths.receipt(first.id), FluidWearFormat.encode(receipt)) }
    assertEquals(FluidWearDeliveryState.Registered, restored.delivery(first.id)?.state)
    assertTrue(restored.delivery(first.id)!!.confirmedByPhone)
    assertNull(WearStateMapper.latestHomeworkDelivery("hw", sync.outbox.deliveries.value, other))
    assertNull(archive.enqueueHomework(scope, "hw", SchoolWearEvents.MarkHomeworkDone))
    archive.enqueueHomework(other, "hw", SchoolWearEvents.MarkHomeworkDone)
    publish(other.copy(schoolYearId = "2027-2028"))
    assertTrue(archive.due(resendAll = true).isEmpty())
    archive.update(emptySet()) {}
    assertTrue(sync.statuses.statuses.value.isEmpty())
    assertTrue(archive.snapshot(emptyMap(), at(7)).signedOut)
  }

  @Test fun oneDiskWriteAndOneRedrawPerAffectedSurfaceThenNoneOnIdenticalPull() {
    var writes = 0
    val memory = FluidWearMemoryStore()
    val counting = object : FluidWearStore by memory {
      override fun write(name: String, bytes: ByteArray) { writes++; memory.write(name, bytes) }
    }
    val archive = WatchArchive(counting)
    fun pull() = archive.update(SchoolWearKeys.All.toSet()) {
      SchoolWearKeys.All.forEach { archive.sync.statuses.put(status(it, "")) }
    }
    val first = WatchSurfaces.targets(pull())
    assertEquals(1, writes)
    assertEquals(WatchSurfaces.Tiles, first.first)
    assertEquals(WatchSurfaces.Complications, first.second)
    assertTrue(pull().isEmpty())
    assertEquals(1, writes)
    assertEquals(listOf(OverviewTileService::class.java), WatchSurfaces.targets(setOf(SchoolWearKeys.OpenTasks)).first)
    assertTrue(WatchSurfaces.targets(setOf(SchoolWearKeys.OpenTasks)).second.isEmpty())
    assertTrue(WatchSurfaces.targets(setOf(SchoolWearKeys.Sync)).first.isEmpty())
    assertTrue(WatchSurfaces.targets(setOf(SchoolWearKeys.Sync)).second.isEmpty())
    val restored = WatchArchive(counting)
    assertEquals(SchoolWearKeys.All.toSet(), restored.sync.statuses.statuses.value.keys)
    val off = WearSyncPayload(signedOut = true, sinceMillis = at(9))
    restored.update { restored.sync.statuses.put(status(SchoolWearKeys.Sync, SchoolWearCodec.encodeSync(off), at(9))) }
    assertEquals(setOf(SchoolWearKeys.Sync), restored.sync.statuses.statuses.value.keys)
    assertEquals(2, writes)
    val snapshot = restored.snapshot(restored.sync.statuses.statuses.value, at(9))
    assertTrue(snapshot.signedOut && snapshot.isEmpty)
  }

  @Test fun firstOpenEmptyStaleAndSilentArchiveRequestSyncWithoutDeliveryHello() {
    val disk = FluidWearMemoryStore()
    var now = at(7)
    val first = WatchArchive(disk, clock = { now }).syncOnOpen()!!
    assertEquals(SchoolWearEvents.RequestSync, first.type)
    assertTrue(SchoolWearCodec.decodeSync(first.payload)!!.versions.isEmpty())
    val archive = WatchArchive(disk, clock = { now })
    assertNull(archive.syncOnOpen())
    assertEquals(first, archive.due().single().event)
    archive.sync.outbox.markSent(first.id)
    assertTrue(archive.due(resendAll = true).isEmpty())
    now = at(7, 16)
    assertNotNull(archive.syncOnOpen())
    val key = SchoolWearKeys.TodaySchedule
    val payload = SchoolWearCodec.encodeSchedule(WearSchedulePayload("Oggi", date = today.toString()))
    val day = status(key, payload, now).copy(staleAfterMillis = at(8))
    archive.update { archive.sync.statuses.put(day) }
    now = at(7, 40)
    assertNull(archive.syncOnOpen())
    now = at(8)
    val stale = archive.syncOnOpen()!!
    assertEquals(mapOf(key to day.updatedAtMillis), SchoolWearCodec.decodeSync(stale.payload)!!.versions)
    assertNull(archive.syncOnOpen())
    archive.update { archive.sync.statuses.put(day.copy(updatedAtMillis = now, staleAfterMillis = null)) }
    now = at(13, 59)
    assertNull(archive.syncOnOpen())
    now = at(14)
    assertNotNull(archive.syncOnOpen())
  }

  @Test fun refreshFlushesOnlyOnceAndChecksReachability() = kotlinx.coroutines.test.runTest {
    val archive = WatchArchive(FluidWearMemoryStore())
    var flushes = 0
    val refresh = archive.requestSync({ flushes++ }, { false })!!
    assertEquals(1, flushes)
    assertEquals(false, refresh.reachable)
    assertEquals(refresh.event, archive.sync.outbox.due().single().event)
  }

  @Test fun legacySummaryUsesExactCountAndPendingRequestsAreVisible() {
    val old = WearTasksPayload(List(15) { WearTaskEntry("h$it", "Esercizi", dueDate = "Oggi") })
    val raw = status(SchoolWearKeys.OpenTasks, SchoolWearCodec.encodeTasks(old)).copy(value = "29")
    val snapshot = WearStateMapper.snapshot(mapOf(raw.key to raw))
    assertEquals("29 in scadenza", WearStateMapper.tasksSubtitle(snapshot.tasks, count = snapshot.openTasksCount))
    val board = status(SchoolWearKeys.Noticeboard, "Tutto letto")
    assertEquals("1 da firmare\n2 adesioni", WearStateMapper.noticeboardSubtitle(
      board, at(7), WearNoticeboardPayload(signatures = 1, joins = 2),
    ))
  }

  @Test fun refreshRequiresBothTheMatchingRequestAndAllData() {
    val event = FluidWearEvent("req", SchoolWearEvents.RequestSync, "", at(8))
    val queued = FluidWearDelivery(event, FluidWearDeliveryState.Queued)
    val received = queued.copy(state = FluidWearDeliveryState.Registered)
    val expected = WearSyncPayload(requestId = event.id, versions = mapOf("media" to at(9)))
    val data = mapOf("media" to status("media", "", at(9)))
    assertEquals("Richiesta in coda", WearStateMapper.refreshLabel(queued, null, emptyMap()))
    assertEquals("Richiesta ricevuta dal telefono", WearStateMapper.refreshLabel(received, expected, emptyMap()))
    assertEquals("Richiesta ricevuta dal telefono", WearStateMapper.refreshLabel(received, expected.copy(requestId = "old"), data))
    assertEquals("Dati aggiornati", WearStateMapper.refreshLabel(received, expected, data))
  }

  @Test fun possibleHolidayNeverLooksLikeAConfirmedLesson() {
    val lesson = WearLessonEntry("08:00", "09:00", "Arte", fromTemplate = true, uncertain = true)
    val raw = status(SchoolWearKeys.TodaySchedule, SchoolWearCodec.encodeSchedule(
      WearSchedulePayload("Oggi", listOf(lesson), date = today.toString()),
    ))
    val snapshot = WatchSnapshotDecoder().snapshot(mapOf(raw.key to raw), at(8), zone)
    assertEquals("Forse Arte", snapshot.lesson?.title)
    assertEquals("Da confermare", snapshot.lesson?.detail)
    assertTrue(WearStateMapper.lessonDetail(lesson).contains("Da confermare"))
  }

  @Test fun legacyPhoneWirePayloadsHaveNoScopeOrDateAndKeepTheirOwnExpiry() {
    val day = status(SchoolWearKeys.TodaySchedule, """{"dayLabel":"Oggi","lessons":[{"startTime":"08:00","endTime":"09:00","subject":"Arte","live":true}],"currentLessonStartMillis":${at(8)},"currentLessonEndMillis":${at(9)}}""")
    val lesson = status(SchoolWearKeys.Lesson, "Aula 2 · fino alle 09:00")
      .copy(title = "Arte", value = "09:00", staleAfterMillis = at(9))
    val tasks = status(SchoolWearKeys.OpenTasks, """{"items":[{"id":"hw","title":"Tema","dueDate":"Dom","canMarkDone":true}]}""").copy(value = "1")
    val archive = WatchArchive(FluidWearMemoryStore())
    archive.update { listOf(day, lesson, tasks).forEach {
      archive.sync.route(FluidWearPaths.status(it.key), FluidWearFormat.encode(it))
    } }
    fun read(time: Long) = archive.snapshot(archive.sync.statuses.statuses.value, time)
    assertEquals("Arte", read(at(8)).lesson?.title)
    assertNull(read(at(8)).schedule?.date)
    assertEquals("Tema", read(at(8)).tasks?.items?.single()?.title)
    assertNull(read(at(8)).tasks?.scope)
    assertNull(archive.enqueueHomework(scope, "hw", SchoolWearEvents.MarkHomeworkDone))
    assertTrue(read(at(9)).staleSchedule(at(9)))
    assertFalse(read(at(9)).schedule!!.lessons.single().live)
  }
}
