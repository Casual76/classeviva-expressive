package dev.antigravity.classevivaexpressive.wear

import dev.antigravity.classevivaexpressive.core.data.repository.WearSchoolData
import dev.antigravity.classevivaexpressive.core.domain.math.GradeMath
import dev.antigravity.classevivaexpressive.core.domain.model.hasOpenRequest
import dev.antigravity.classevivaexpressive.core.domain.model.joinPending
import dev.antigravity.classevivaexpressive.core.domain.model.signPending
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearSelectionPolicy
import dev.antigravity.classevivaexpressive.core.domain.wear.WearDueCounts
import dev.antigravity.classevivaexpressive.core.domain.wear.WearNoticeboardPayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearSchoolDay
import dev.antigravity.classevivaexpressive.core.domain.wear.WearScope
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.overallGradeAverage
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearCodec
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearUris
import dev.antigravity.classevivaexpressive.core.domain.wear.WearGradeEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearGradesPayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearLessonEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearSchedulePayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskKind
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTasksPayload
import dev.antigravity.classevivaexpressive.dayLabel
import dev.antigravity.classevivaexpressive.readableSubject
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Tutti gli ingressi del mapper, ora compresa: con gli stessi ingressi esce sempre la stessa lista. */
data class SchoolWearInput(
  val timetable: TimetableTemplate = TimetableTemplate(),
  /** Lezioni del registro, con la loro data. */
  val lessons: List<Lesson> = emptyList(),
  val grades: List<Grade> = emptyList(),
  val periods: List<Period> = emptyList(),
  val homeworks: List<Homework> = emptyList(),
  /** L'agenda gia' fusa coi compiti (`observeAgenda`): la categoria scelta vale anche per le righe `homework-*`. */
  val agenda: List<AgendaItem> = emptyList(),
  val communications: List<Communication> = emptyList(),
  val notes: List<Note> = emptyList(),
  val now: LocalDateTime,
  val nowMillis: Long,
  val zoneId: ZoneId,
  val scope: WearScope? = null,
  val lastCompletedId: String? = null,
  val toJustify: Int = 0,
) {
  companion object {
    fun of(data: WearSchoolData, nowMillis: Long, zoneId: ZoneId): SchoolWearInput = SchoolWearInput(
      timetable = data.timetable,
      lessons = data.lessons,
      grades = data.grades,
      periods = data.periods,
      homeworks = data.homeworks,
      agenda = data.agenda,
      communications = data.communications,
      notes = data.notes,
      lastCompletedId = data.lastCompletedId,
      toJustify = data.toJustify,
      now = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMillis), zoneId),
      nowMillis = nowMillis,
      zoneId = zoneId,
    )
  }
}

/**
 * Dal registro agli stati di `:engine-wear-sync`, uno per ogni chiave di [SchoolWearKeys].
 *
 * Le regole sono quelle della Home e dell'hub «Altro» (stessa lezione in corso / prossima di
 * `nextLessonLabel`, stessa media di `overallGradeAverage`, stesse scadenze aperte di
 * `upcomingOpenAgendaItems`), cosi' polso, widget e app dicono la stessa cosa.
 *
 * Puro e deterministico: niente orologio di sistema, niente I/O.
 */
object SchoolWearSnapshotMapper {

  /** Il valore grande di Tile e complicazioni: oltre questi caratteri non si legge piu'. */
  const val MaxValueLength: Int = 7

  /** Le chiavi sintetiche restano brevi anche quando la lista porta il testo esteso. */
  const val MaxTextLength: Int = 80
  private const val MaxTaskLength = 400
  private const val MaxNoticeLength = 200
  private const val MaxTasksBytes = 63 * 1024

  const val MaxScheduleLessons: Int = 12
  const val MaxTasks: Int = 15
  const val MaxGrades: Int = 12

  /** Passi dell'anello della lezione in corso: abbastanza fini da muoversi, abbastanza grossi da non ripubblicare ogni minuto. */
  private const val ProgressSteps: Int = 10

  private const val NextLessonGraceMillis: Long = 15 * 60 * 1000L

  fun map(input: SchoolWearInput): List<FluidWearStatus> = listOf(
    lesson(input),
    average(input),
    nextUp(input),
    noticeboard(input),
    todaySchedule(input),
    openTasks(input),
    recentGrades(input),
    requests(input),
    status(input, SchoolWearKeys.Absences, "Da giustificare", input.toJustify.toString(), null, null, null, SchoolWearUris.Home),
  )

  // ---------------------------------------------------------------------------------------------
  // Lezione
  // ---------------------------------------------------------------------------------------------

  fun lesson(input: SchoolWearInput): FluidWearStatus {
    val today = input.now.toLocalDate()
    val clock = input.now.toLocalTime()
    val todayWindows = todayWindows(input)

    todayWindows.firstOrNull { !clock.isBefore(it.start) && clock.isBefore(it.end) }?.let { current ->
      val startMillis = input.millisOf(today, current.start)
      val endMillis = input.millisOf(today, current.end)
      val end = current.end.format(ClockFormat)
      return status(
        input = input,
        key = SchoolWearKeys.Lesson,
        title = subjectLabel(current.subject),
        value = end,
        detail = roomLabel(current.room)?.let { "$it · fino alle $end" } ?: "In corso · fino alle $end",
        progress = progressBetween(input.nowMillis, startMillis, endMillis),
        staleAfterMillis = endMillis,
        openUri = SchoolWearUris.Schedule,
      )
    }

    todayWindows.firstOrNull { it.start.isAfter(clock) }?.let { next ->
      val startMillis = input.millisOf(today, next.start)
      return status(
        input = input,
        key = SchoolWearKeys.Lesson,
        title = subjectLabel(next.subject),
        value = next.start.format(ClockFormat),
        detail = roomLabel(next.room)?.let { "Prossima · $it" } ?: "Prossima lezione",
        progress = null,
        staleAfterMillis = startMillis + NextLessonGraceMillis,
        openUri = SchoolWearUris.Schedule,
      )
    }

    nextSchoolDay(input)?.let { (day, windows) ->
      val first = windows.first()
      return status(
        input = input,
        key = SchoolWearKeys.Lesson,
        title = dayLabel(day, today),
        value = first.start.format(ClockFormat),
        detail = listOfNotNull(subjectLabel(first.subject), roomLabel(first.room)).joinToString(" · "),
        progress = null,
        staleAfterMillis = input.millisOf(day, first.start),
        openUri = SchoolWearUris.Schedule,
      )
    }

    return status(
      input = input,
      key = SchoolWearKeys.Lesson,
      title = "Orario",
      value = EmptyValue,
      detail = "Nessuna lezione",
      progress = null,
      staleAfterMillis = null,
      openUri = SchoolWearUris.Schedule,
    )
  }

  // ---------------------------------------------------------------------------------------------
  // Orario del giorno (JSON per la schermata scorrevole)
  // ---------------------------------------------------------------------------------------------

  fun todaySchedule(input: SchoolWearInput): FluidWearStatus {
    val today = input.now.toLocalDate()
    val clock = input.now.toLocalTime()
    val todayWindows = todayWindows(input)
    // Oggi finche' c'e' ancora una lezione da fare o in corso; poi il prossimo giorno di scuola.
    val (day, windows) = if (todayWindows.any { clock.isBefore(it.end) }) {
      today to todayWindows
    } else {
      nextSchoolDay(input) ?: (today to todayWindows)
    }
    val current = if (day == today) {
      todayWindows.firstOrNull { !clock.isBefore(it.start) && clock.isBefore(it.end) }
    } else {
      null
    }
    val label = dayLabel(day, today)
    fun entries(slots: List<LessonWindow>, active: LessonWindow?) = slots.take(MaxScheduleLessons).map { window ->
      WearLessonEntry(
        startTime = window.start.format(ClockFormat),
        endTime = window.end.format(ClockFormat),
        subject = subjectLabel(window.subject),
        room = window.room?.let { clean(it, 40) },
        teacher = window.teacher?.let { clean(it, 40) }?.takeIf(String::isNotEmpty),
        live = window == active,
        fromTemplate = window.fromTemplate,
        uncertain = window.uncertain,
      )
    }
    val lessons = entries(windows, current)
    // Anche la prossima giornata è utilizzabile senza telefono. Le vecchie versioni leggono il primo giorno.
    val following = if (day == today) nextSchoolDay(input)?.let { (date, slots) ->
      WearSchoolDay(date.toString(), entries(slots, null))
    } else null
    val payload = WearSchedulePayload(
      date = day.toString(),
      following = listOfNotNull(following),
      dayLabel = label,
      lessons = lessons,
      currentLessonStartMillis = current?.let { input.millisOf(today, it.start) },
      currentLessonEndMillis = current?.let { input.millisOf(today, it.end) },
    )
    return status(
      input = input,
      key = SchoolWearKeys.TodaySchedule,
      title = label,
      value = lessons.size.toString(),
      detail = SchoolWearCodec.encodeSchedule(payload),
      progress = null,
      staleAfterMillis = input.millisOf((following?.date?.toLocalDateOrNull() ?: day).plusDays(1), LocalTime.MIDNIGHT),
      openUri = SchoolWearUris.Schedule,
      rich = true,
    )
  }

  // ---------------------------------------------------------------------------------------------
  // Media e voti recenti
  // ---------------------------------------------------------------------------------------------

  fun average(input: SchoolWearInput): FluidWearStatus {
    val average = overallAverage(input.grades)
    val counted = input.grades.count { it.numericValue?.isFinite() == true }
    if (average == null) {
      return status(
        input = input,
        key = SchoolWearKeys.Average,
        title = "Media",
        value = EmptyValue,
        detail = "Nessun voto",
        progress = null,
        staleAfterMillis = null,
        openUri = SchoolWearUris.Grades,
      )
    }
    return status(
      input = input,
      key = SchoolWearKeys.Average,
      title = "Media",
      value = formatAverage(average),
      detail = if (counted == 1) "1 voto" else "$counted voti",
      progress = (average / 10.0).toFloat().coerceIn(0f, 1f),
      staleAfterMillis = null,
      openUri = SchoolWearUris.Grades,
    )
  }

  fun recentGrades(input: SchoolWearInput): FluidWearStatus {
    val average = overallAverage(input.grades)
    val grades = input.grades
      .sortedWith(compareByDescending<Grade> { it.date }.thenByDescending { it.id })
      .take(MaxGrades)
      .map { grade ->
        WearGradeEntry(
          subject = subjectLabel(grade.subject),
          displayValue = clean(grade.valueLabel, 8).ifEmpty { grade.numericValue?.let(::formatAverage) ?: EmptyValue },
          numericValue = grade.numericValue?.takeIf(Double::isFinite),
          date = grade.date.take(10),
          type = grade.type.takeIf(String::isNotBlank)?.let { clean(it, 40) },
        )
      }
    val payload = WearGradesPayload(
      overallAverage = average,
      periodLabel = if (average == null) null else "Anno scolastico",
      grades = grades,
    )
    return status(
      input = input,
      key = SchoolWearKeys.RecentGrades,
      title = "Voti",
      value = average?.let(::formatAverage) ?: EmptyValue,
      detail = SchoolWearCodec.encodeGrades(payload),
      progress = null,
      staleAfterMillis = null,
      openUri = SchoolWearUris.Grades,
      rich = true,
    )
  }

  /** La media della Home: ogni materia conta una volta ([overallGradeAverage]). */
  internal fun overallAverage(grades: List<Grade>): Double? = overallGradeAverage(grades)

  /** «8,25», «7,5», «10»: [GradeMath.format] con la virgola italiana, mai piu' di [MaxValueLength] caratteri. */
  internal fun formatAverage(value: Double): String =
    GradeMath.format(value).replace('.', ',').take(MaxValueLength)

  // ---------------------------------------------------------------------------------------------
  // Compiti e verifiche
  // ---------------------------------------------------------------------------------------------

  fun nextUp(input: SchoolWearInput): FluidWearStatus {
    val today = input.now.toLocalDate()
    val next = openTaskCandidates(input).firstOrNull()
      ?: return status(
        input = input,
        key = SchoolWearKeys.NextUp,
        title = "Compiti",
        value = "0",
        detail = "Tutto fatto",
        progress = null,
        staleAfterMillis = null,
        openUri = SchoolWearUris.Tasks,
      )
    val entry = next.entry
    return status(
      input = input,
      key = SchoolWearKeys.NextUp,
      title = when (entry.kind) {
        WearTaskKind.ASSESSMENT -> "Verifica"
        WearTaskKind.HOMEWORK -> "Compito"
        WearTaskKind.EVENT -> "Agenda"
      },
      value = dueLabel(next.due, today),
      detail = listOfNotNull(entry.subject, entry.title.takeIf(String::isNotEmpty)).joinToString(" · ").ifEmpty { "Da fare" },
      progress = null,
      // Una scadenza passata non e' piu' «la prossima»: l'orologio la spegne a mezzanotte.
      staleAfterMillis = input.millisOf(next.due.plusDays(1), LocalTime.MIDNIGHT),
      openUri = SchoolWearUris.Tasks,
    )
  }

  /**
   * I compiti aperti e le verifiche/eventi in arrivo, in ordine di data. Ci sono anche i compiti
   * gia' segnati come fatti che non sono ancora scaduti (`done = true`), dopo quelli aperti: cosi'
   * il polso puo' annullare una spunta. Il valore grande conta solo quelli aperti.
   */
  fun openTasks(input: SchoolWearInput): FluidWearStatus {
    val today = input.now.toLocalDate()
    val open = openTaskCandidates(input, today).map { it.entry }
    val changed = input.agenda.filter { it.category != AgendaCategory.HOMEWORK }.mapTo(hashSetOf()) { it.id }
    val done = input.homeworks.filter { it.done && "$MergedHomeworkPrefix${it.id}" !in changed }
      .filter { it.dueDate.toLocalDateOrNull()?.isBefore(today) == false }
      .sortedWith(compareByDescending<Homework> { it.id == input.lastCompletedId }.thenBy { it.dueDate }.thenBy { it.id })
      .map { it.toEntry(LocalDate.parse(it.dueDate.take(10))) }
    // Riserva l'ultimo posto alla spunta appena fatta, anche con una lista piena.
    val reserve = if (done.firstOrNull()?.id == input.lastCompletedId && done.isNotEmpty()) 1 else 0
    val items = (open.take(MaxTasks - reserve) + done).take(MaxTasks)
    val counts = (open + done).groupBy { it.dueDate }.toSortedMap().map { (date, entries) ->
      WearDueCounts(
        date,
        homework = entries.count { it.kind == WearTaskKind.HOMEWORK && !it.done },
        assessments = entries.count { it.kind == WearTaskKind.ASSESSMENT },
        events = entries.count { it.kind == WearTaskKind.EVENT },
        totalHomework = entries.count { it.kind == WearTaskKind.HOMEWORK },
      )
    }
    val payload = WearTasksPayload(items, input.scope, counts, open.firstOrNull { it.kind == WearTaskKind.ASSESSMENT })
    return status(
      input = input,
      key = SchoolWearKeys.OpenTasks,
      title = "Compiti",
      value = open.size.toString(),
      detail = encodeTasks(payload),
      progress = null,
      staleAfterMillis = null,
      openUri = SchoolWearUris.Tasks,
      rich = true,
    )
  }

  // Le date dei conteggi non hanno un limite nel registro. Solo per dati anomali riduciamo
  // l’orizzonte, partendo dalle scadenze più lontane. Gli identificativi non vanno mai troncati.
  private fun encodeTasks(payload: WearTasksPayload): String {
    var work = payload
    while (true) {
      val json = SchoolWearCodec.encodeTasks(work)
      // Ogni unità UTF-16 occupa al massimo tre byte. Di norma non serve una seconda copia.
      if (json.length <= MaxTasksBytes / 3 || json.toByteArray().size <= MaxTasksBytes) return json
      work = when {
        work.counts.isNotEmpty() -> work.copy(counts = work.counts.take(work.counts.size / 2))
        work.items.isNotEmpty() -> work.copy(items = work.items.dropLast(1))
        else -> WearTasksPayload()
      }
    }
  }

  private data class TaskCandidate(val entry: WearTaskEntry, val due: LocalDate, val time: String)

  /** Le scadenze aperte da oggi in poi: compiti non fatti + verifiche/eventi d'agenda (mai le righe `homework-*`). */
  private fun openTaskCandidates(input: SchoolWearInput, today: LocalDate = input.now.toLocalDate()): List<TaskCandidate> {
    val merged = input.agenda.filter { it.id.startsWith(MergedHomeworkPrefix) }
      .associateBy { it.id.removePrefix(MergedHomeworkPrefix) }
    val ids = input.homeworks.mapTo(hashSetOf()) { "$MergedHomeworkPrefix${it.id}" }
    val homeworks = input.homeworks
      .filter { !it.done && (merged[it.id]?.category ?: AgendaCategory.HOMEWORK) == AgendaCategory.HOMEWORK }
      .mapNotNull { homework ->
        val due = homework.dueDate.toLocalDateOrNull()?.takeIf { !it.isBefore(today) } ?: return@mapNotNull null
        TaskCandidate(homework.toEntry(due), due, "")
      }
    val agenda = input.agenda
      .filter { item ->
        !item.done &&
          item.category != AgendaCategory.LESSON &&
          !(item.category == AgendaCategory.HOMEWORK && item.id in ids)
      }
      .mapNotNull { item ->
        val due = item.date.toLocalDateOrNull()?.takeIf { !it.isBefore(today) } ?: return@mapNotNull null
        val kind = when (item.category) {
          AgendaCategory.ASSESSMENT -> WearTaskKind.ASSESSMENT
          AgendaCategory.HOMEWORK -> WearTaskKind.HOMEWORK
          else -> WearTaskKind.EVENT
        }
        TaskCandidate(
          entry = WearTaskEntry(
            id = item.id,
            title = clean(item.title.ifBlank { item.subtitle }, if (kind == WearTaskKind.EVENT) MaxTextLength else MaxTaskLength),
            subject = item.subject?.let(::readableSubject)?.let { clean(it, 40) },
            dueDate = due.toString(),
            kind = kind,
            done = false,
            canMarkDone = false,
          ),
          due = due,
          time = item.time.orEmpty(),
        )
      }
    return (homeworks + agenda).sortedWith(
      compareBy<TaskCandidate> { it.due }
        .thenBy { kindPriority(it.entry.kind) }
        .thenBy { it.time }
        .thenBy { it.entry.id },
    )
  }

  /** A parita' di giorno una verifica viene prima: e' quella che non si recupera. */
  private fun kindPriority(kind: WearTaskKind): Int = when (kind) {
    WearTaskKind.ASSESSMENT -> 0
    WearTaskKind.HOMEWORK -> 1
    WearTaskKind.EVENT -> 2
  }

  private fun Homework.toEntry(due: LocalDate): WearTaskEntry = WearTaskEntry(
    id = id,
    title = clean(description, MaxTaskLength),
    subject = (readableSubject(subject) ?: subject).let { clean(it, 40) }.takeIf(String::isNotEmpty),
    dueDate = due.toString(),
    kind = WearTaskKind.HOMEWORK,
    done = done,
    canMarkDone = true,
  )

  /** «Oggi», «Domani», altrimenti «14/05»: sempre entro [MaxValueLength] caratteri. */
  internal fun dueLabel(due: LocalDate, today: LocalDate): String = when (due) {
    today -> "Oggi"
    today.plusDays(1) -> "Domani"
    else -> due.format(ShortDateFormat)
  }

  // ---------------------------------------------------------------------------------------------
  // Bacheca
  // ---------------------------------------------------------------------------------------------

  fun requests(input: SchoolWearInput): FluidWearStatus {
    val pending = input.communications.filter { it.hasOpenRequest() }
    val payload = WearNoticeboardPayload(
      unread = input.communications.count { !it.read } + input.notes.count { !it.read },
      signatures = pending.count { it.signPending() },
      joins = pending.count { it.joinPending() },
      pendingTitles = pending.take(30).map { clean(it.title, MaxNoticeLength) },
    )
    return status(input, SchoolWearKeys.Requests, "Richieste", pending.size.toString(),
      SchoolWearCodec.encodeNoticeboard(payload), null, null, SchoolWearUris.Home, rich = true)
  }

  fun noticeboard(input: SchoolWearInput): FluidWearStatus {
    val unreadCommunications = input.communications.count { !it.read }
    val unreadNotes = input.notes.count { !it.read }
    val parts = buildList {
      if (unreadCommunications > 0) add(if (unreadCommunications == 1) "1 circolare" else "$unreadCommunications circolari")
      if (unreadNotes > 0) add(if (unreadNotes == 1) "1 nota" else "$unreadNotes note")
    }
    return status(
      input = input,
      key = SchoolWearKeys.Noticeboard,
      title = "Bacheca",
      value = countLabel(unreadCommunications + unreadNotes),
      detail = parts.joinToString(" · ").ifEmpty { "Tutto letto" },
      progress = null,
      staleAfterMillis = null,
      openUri = SchoolWearUris.Home,
    )
  }

  // ---------------------------------------------------------------------------------------------
  // Supporto
  // ---------------------------------------------------------------------------------------------

  /** Un'ora del giorno: una lezione firmata o uno slot dell'orario tipo. */
  internal data class LessonWindow(
    val start: LocalTime,
    val end: LocalTime,
    val subject: String,
    val room: String?,
    val teacher: String?,
    val fromTemplate: Boolean = false,
    val uncertain: Boolean = false,
  )

  /**
   * Le ore di oggi come in `nextLessonLabel`: prima il registro (lezioni firmate e del giorno), poi
   * l'orario tipo per le ore non ancora firmate.
   */
  internal fun todayWindows(input: SchoolWearInput) = windowsOn(input, input.now.toLocalDate())

  private fun windowsOn(input: SchoolWearInput, today: LocalDate): List<LessonWindow> {
    val template = input.timetable.withOverridesApplied()
    val fromRegister = input.lessons
      .filter { it.subject.isNotBlank() && it.date.toLocalDateOrNull() == today }
      .mapNotNull { lesson ->
        val start = lesson.time.toLocalTimeOrNull() ?: return@mapNotNull null
        val end = lesson.endTime?.toLocalTimeOrNull()
          ?: start.plusMinutes(lesson.durationMinutes.coerceAtLeast(1).toLong())
        LessonWindow(start, end, lesson.subject, lesson.room?.takeIf(String::isNotBlank), lesson.teacher)
      }
    val predicted = when (schoolDay(input, today)) {
      SchoolDay.Closed -> emptyList()
      SchoolDay.Regular -> template.windowsOn(today.dayOfWeek)
      SchoolDay.Uncertain -> template.windowsOn(today.dayOfWeek).map { it.copy(uncertain = true) }
    }
    return (fromRegister + predicted.filter { slot ->
      fromRegister.none { kotlin.math.abs(it.start.toSecondOfDay() - slot.start.toSecondOfDay()) <= 600 }
    })
      .distinctBy { it.start }
      .sortedBy { it.start }
  }

  /** Il primo giorno dopo oggi (entro una settimana) con lezioni nell'orario tipo. */
  private fun nextSchoolDay(input: SchoolWearInput): Pair<LocalDate, List<LessonWindow>>? {
    val today = input.now.toLocalDate()
    for (offset in 1L..7L) {
      val day = today.plusDays(offset)
      val windows = windowsOn(input, day)
      if (windows.isNotEmpty()) return day to windows
    }
    return null
  }

  private fun TimetableTemplate.windowsOn(day: DayOfWeek): List<LessonWindow> = slots
    .filter { it.weekday == day && it.subject.isNotBlank() }
    .mapNotNull { slot ->
      val start = slot.time.toLocalTimeOrNull() ?: return@mapNotNull null
      val end = slot.endTime?.toLocalTimeOrNull() ?: start.plusMinutes(slot.durationMinutes.coerceAtLeast(1).toLong())
      LessonWindow(start, end, slot.subject, slot.room?.takeIf(String::isNotBlank), slot.teacher, fromTemplate = true)
    }
    .distinctBy { it.start }
    .sortedBy { it.start }

  private enum class SchoolDay { Regular, Closed, Uncertain }

  /** L'agenda conserva la data iniziale. Una sospensione isolata vale solo per quel giorno. */
  private fun schoolDay(input: SchoolWearInput, day: LocalDate): SchoolDay {
    val year = SchoolYearSelectionPolicy.current(input.now.toLocalDate())
    if (day.dayOfWeek == DayOfWeek.SUNDAY || SchoolYearSelectionPolicy.current(day) != year ||
      day.monthValue in 7..8 || day.toString().takeLast(5) in FixedHolidays
    ) return SchoolDay.Closed
    val periods = input.periods.mapNotNull {
      val start = it.startDate.toLocalDateOrNull() ?: return@mapNotNull null
      val end = it.endDate.toLocalDateOrNull() ?: return@mapNotNull null
      if (end < start) null else start..end
    }
    if (periods.isNotEmpty() && periods.none { day in it }) return SchoolDay.Closed

    // «Rientro dalle vacanze» è un rientro anche se contiene la parola «vacanze».
    val (returns, events) = input.agenda.filter { it.category == AgendaCategory.EVENT }
      .partition { ReturnToSchool.containsMatchIn(it.title) }
    val returnDates = returns.mapNotNull { it.date.toLocalDateOrNull() }.sorted()
    val christmas = (day.monthValue == 12 && day.dayOfMonth >= 23) || (day.monthValue == 1 && day.dayOfMonth <= 6)
    var christmasEnded = false
    var unconfirmedBreak = false
    for (event in events) {
      val start = event.date.toLocalDateOrNull() ?: continue
      if (start > day || day > start.plusDays(30) || !Closure.containsMatchIn(event.title)) continue
      if (day == start) return SchoolDay.Closed
      val end = closureEnd(event.title, start)
      val vacation = event.title.contains("vacanze", ignoreCase = true)
      if (!vacation && end == null) continue
      val back = returnDates.firstOrNull { it > start }?.takeIf { it <= start.plusDays(30) }
      val resume = listOfNotNull(end?.plusDays(1), back).minOrNull()
      if (resume != null) {
        if (day < resume) return SchoolDay.Closed
        if (start.monthValue == 12 && start.dayOfMonth >= 20) christmasEnded = true
      } else if (day <= start.plusDays(14)) {
        unconfirmedBreak = true
      }
    }
    return if (unconfirmedBreak || (christmas && !christmasEnded)) SchoolDay.Uncertain else SchoolDay.Regular
  }

  private val ReturnToSchool = Regex("""\b(ripresa|rientro|riprendono\s+le\s+lezioni)\b""", RegexOption.IGNORE_CASE)
  private val FixedHolidays = setOf("01-01", "01-06", "04-25", "05-01", "06-02", "11-01", "12-08", "12-25", "12-26")
  private val Closure = Regex(
    "vacanze|sospensione (delle )?(lezioni|attività didattiche)|scuola chiusa|festività", RegexOption.IGNORE_CASE,
  )

  // «Dal 10/12 al 14/12» oppure «dal 10 al 14 dicembre». Il giorno finale è incluso.
  private val ClosureRange = Regex(
    """\bdal\s+\d{1,2}\b.*?\bal\s+(\d{1,2})(?:[/.-](\d{1,2})|\s+(\p{L}+))\b""", RegexOption.IGNORE_CASE,
  )

  private fun closureEnd(title: String, start: LocalDate): LocalDate? {
    val (day, number, name) = ClosureRange.find(title)?.destructured ?: return null
    val month = number.toIntOrNull() ?: java.time.Month.values().firstOrNull {
      it.getDisplayName(java.time.format.TextStyle.FULL, Locale.ITALIAN).equals(name, ignoreCase = true)
    }?.value ?: return null
    val year = if (month < start.monthValue) start.year + 1 else start.year
    return runCatching { LocalDate.of(year, month, day.toInt()) }.getOrNull()?.takeIf { it in start..start.plusDays(30) }
  }

  private fun progressBetween(nowMillis: Long, startMillis: Long, endMillis: Long): Float {
    if (endMillis <= startMillis) return 0f
    val raw = ((nowMillis - startMillis).toDouble() / (endMillis - startMillis)).coerceIn(0.0, 1.0)
    // A gradini: lo stato si ripubblica solo quando l'anello si muove davvero.
    return (kotlin.math.floor(raw * ProgressSteps) / ProgressSteps).toFloat().coerceIn(0f, 1f)
  }

  private fun subjectLabel(raw: String): String = clean(readableSubject(raw) ?: raw, 24).ifEmpty { "Lezione" }

  /** «Aula 3» per «3», lo stesso testo se dice gia' «Aula» o «Lab». */
  private fun roomLabel(room: String?): String? {
    val cleaned = room?.let { clean(it, 24) }?.takeIf(String::isNotEmpty) ?: return null
    val lower = cleaned.lowercase(Locale.ITALIAN)
    return if (lower.startsWith("aula") || lower.startsWith("lab") || lower.startsWith("palestra")) cleaned else "Aula $cleaned"
  }

  private fun countLabel(count: Int): String = if (count > 99) "99+" else count.coerceAtLeast(0).toString()

  /** Spazi compressi, a capo tolti, al massimo [max] caratteri (con «…» se tagliato). */
  internal fun clean(text: String, max: Int): String {
    val collapsed = text.replace(Whitespace, " ").trim()
    if (collapsed.length <= max) return collapsed
    return collapsed.take(max - 1).dropLastWhile { it.isHighSurrogate() }.trimEnd() + "…"
  }

  private fun status(
    input: SchoolWearInput,
    key: String,
    title: String,
    value: String,
    detail: String?,
    progress: Float?,
    staleAfterMillis: Long?,
    openUri: String?,
    rich: Boolean = false,
  ): FluidWearStatus = FluidWearStatus(
    key = key,
    title = clean(title, 24),
    value = value.take(MaxValueLength),
    // Le chiavi ricche portano il JSON gia' limitato a monte (liste e campi tagliati).
    detail = if (rich) detail else detail?.let { clean(it, MaxTextLength) },
    progress = progress,
    updatedAtMillis = input.nowMillis,
    staleAfterMillis = staleAfterMillis,
    openUri = openUri,
  )

  private fun SchoolWearInput.millisOf(day: LocalDate, time: LocalTime): Long =
    day.atTime(time).atZone(zoneId).toInstant().toEpochMilli()

  private const val EmptyValue = "—"
  private const val MergedHomeworkPrefix = "homework-"
  private val Whitespace = Regex("\\s+")
  private val ClockFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
  private val ShortDateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("dd/MM")

  private fun String.toLocalDateOrNull(): LocalDate? =
    takeIf(String::isNotBlank)?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }

  private fun String.toLocalTimeOrNull(): LocalTime? =
    trim().replace('.', ':').takeIf(String::isNotEmpty)?.let { runCatching { LocalTime.parse(if (it.indexOf(':') == 1) "0$it" else it) }.getOrNull() }
}
