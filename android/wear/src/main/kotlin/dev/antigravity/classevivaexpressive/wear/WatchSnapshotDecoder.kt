package dev.antigravity.classevivaexpressive.wear

import dev.antigravity.classevivaexpressive.core.domain.wear.*
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Una sola decodifica per dettaglio. Le scadenze si valutano anche quando il JSON non cambia. */
internal class WatchSnapshotDecoder {
  private class Cached<T>(val decode: (String?) -> T?) {
    private var raw: String? = null
    private var data: T? = null
    operator fun invoke(status: FluidWearStatus?): T? {
      if (raw != status?.detail) {
        raw = status?.detail
        data = decode(raw)
      }
      return data
    }
  }

  private val schedule = Cached(SchoolWearCodec::decodeSchedule)
  private val tasks = Cached(SchoolWearCodec::decodeTasks)
  private val grades = Cached(SchoolWearCodec::decodeGrades)
  private val requests = Cached(SchoolWearCodec::decodeNoticeboard)
  private val marker = Cached(SchoolWearCodec::decodeSync)

  @Synchronized fun control(status: FluidWearStatus?) = marker(status)
  @Synchronized fun scope(status: FluidWearStatus?) = tasks(status)?.scope

  @Synchronized fun snapshot(
    statuses: Map<String, FluidWearStatus>,
    now: Long,
    zone: ZoneId = ZoneId.systemDefault(),
    showGrades: Boolean = true,
  ): SchoolWearSnapshot {
    val sync = marker(statuses[SchoolWearKeys.Sync])
    val signedOut = sync?.signedOut == true
    val current = if (sync == null) statuses else statuses.filterValues {
      !signedOut && it.updatedAtMillis >= sync.sinceMillis
    }
    fun fresh(key: String) = current[key]?.takeUnless { it.isStale(now) }
    val rawDay = current[SchoolWearKeys.TodaySchedule]
    val day = schedule(fresh(SchoolWearKeys.TodaySchedule))
    val stale = rawDay?.isStale(now) == true
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val date = today.toString()
    val tasksStatus = current[SchoolWearKeys.OpenTasks]
    val work = tasks(fresh(SchoolWearKeys.OpenTasks))?.let { payload ->
      if (payload.scope == null) payload else payload.copy(
        items = payload.items.filter { it.dueDate >= date },
        counts = payload.counts.filter { it.date >= date },
        nextAssessment = payload.nextAssessment?.takeIf { it.dueDate >= date }
          ?: payload.items.firstOrNull { it.kind == WearTaskKind.ASSESSMENT && it.dueDate >= date && !it.done },
      )
    }
    val legacy = current[SchoolWearKeys.Lesson]
    val base = SchoolWearSnapshot(
      lesson = if (stale) null else legacy,
      schedule = day,
      scheduleStale = stale,
      tasks = work,
      openTasksCount = if (work?.scope == null) fresh(SchoolWearKeys.OpenTasks)?.value?.toIntOrNull()
        else work.counts.sumOf { it.homework },
      tasksUpdatedAtMillis = tasksStatus?.updatedAtMillis,
      nextUp = if (tasksStatus?.isStale(now) == true) null else fresh(SchoolWearKeys.NextUp)?.let {
        it.copy(value = dueValue(it.value))
      },
      average = fresh(SchoolWearKeys.Average)?.takeIf { showGrades && it.value != "—" },
      grades = grades(fresh(SchoolWearKeys.RecentGrades)?.takeIf { showGrades }),
      showGrades = showGrades,
      noticeboard = fresh(SchoolWearKeys.Noticeboard),
      requests = requests(fresh(SchoolWearKeys.Requests)),
      toJustify = fresh(SchoolWearKeys.Absences)?.value?.toIntOrNull(),
      todayHomework = work?.counts?.firstOrNull { it.date == date }?.homework
        ?: work?.scope?.let { 0 },
      signedOut = signedOut,
      updatedAtMillis = current.values.maxOfOrNull { it.updatedAtMillis },
      sync = sync,
    )
    val local = when {
      day?.date != null && rawDay != null -> base.localSchedule(day, now, zone, rawDay)
      day?.currentLessonEndMillis?.let { now >= it } == true || legacy?.isStale(now) == true ->
        base.copy(schedule = day?.copy(lessons = day.lessons.map { it.copy(live = false) },
          currentLessonStartMillis = null, currentLessonEndMillis = null))
      else -> base
    }
    if (work?.scope == null || tasksStatus == null) return local
    val next = work.items.firstOrNull { !it.done }
    return local.copy(nextUp = next?.let {
      FluidWearStatus(SchoolWearKeys.NextUp, WearStateMapper.kindLabel(it.kind),
        relativeDate(it.dueDate, today), listOfNotNull(it.subject, it.title).filter(String::isNotBlank).joinToString(" · "),
        updatedAtMillis = tasksStatus.updatedAtMillis, openUri = SchoolWearUris.Tasks)
    } ?: local.nextUp?.takeIf { it.value == "0" })
  }
}

private data class Slot(val entry: WearLessonEntry, val start: Long, val end: Long)

private fun SchoolWearSnapshot.localSchedule(
  payload: WearSchedulePayload, now: Long, zone: ZoneId, source: FluidWearStatus,
): SchoolWearSnapshot {
  val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
  val days = listOf(WearSchoolDay(payload.date ?: return this, payload.lessons)) + payload.following
  for (day in days) {
    val date = runCatching { LocalDate.parse(day.date) }.getOrNull() ?: continue
    if (date < today) continue
    fun millis(value: String) = date.atTime(LocalTime.parse(value)).atZone(zone).toInstant().toEpochMilli()
    val slots = day.lessons.mapNotNull { item ->
      runCatching { Slot(item, millis(item.startTime), millis(item.endTime)) }.getOrNull()?.takeIf { it.end > it.start }
    }.sortedBy { it.start }
    val next = slots.firstOrNull { it.end > now } ?: continue
    val live = now >= next.start
    val label = relativeDate(day.date, today)
    val boundary = if (live) next.end else next.start
    val until = minOf(boundary, source.staleAfterMillis ?: Long.MAX_VALUE)
    val entry = next.entry
    val room = entry.room?.let { if (it.firstOrNull()?.isDigit() == true) "Aula $it" else it }
    val detail = listOfNotNull(label.takeIf { date != today }, room, entry.predictionLabel())
      .joinToString(" · ").ifBlank { null }
    return copy(
      schedule = WearSchedulePayload(
        label, slots.map { it.entry.copy(live = live && it == next) },
        next.start.takeIf { live }, next.end.takeIf { live }, day.date,
      ),
      lesson = FluidWearStatus(
        SchoolWearKeys.Lesson, if (entry.uncertain) "Forse ${entry.subject}" else entry.subject, if (live) entry.endTime else entry.startTime, detail,
        if (live) (now - next.start).toFloat() / (next.end - next.start) else null,
        source.updatedAtMillis, until, SchoolWearUris.Schedule,
      ),
      nextBoundaryMillis = until,
    )
  }
  return copy(lesson = null, schedule = WearSchedulePayload("Oggi", date = today.toString()))
}

internal fun dueValue(value: String): String = if (value == "Dom" || value == "Dom.") "Domani" else value

private val compactDate = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ITALIAN)
internal fun relativeDate(raw: String, today: LocalDate = LocalDate.now()): String {
  val date = runCatching { LocalDate.parse(raw.take(10)) }.getOrNull() ?: return raw
  return when (date) {
    today -> "Oggi"
    today.plusDays(1) -> "Domani"
    else -> date.format(compactDate).replace(".", "")
  }
}
