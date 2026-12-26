package dev.antigravity.classevivaexpressive

import dev.antigravity.classevivaexpressive.core.designsystem.theme.StudentIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.studentIdentity
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsencesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentKind
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolCalendar
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDay
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearSelectionPolicy
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectKeys
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.toJustifyCount
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow

/**
 * Quello che l'hub «Altro» sa del registro, gia' ridotto a numeri ed etichette brevi.
 *
 * Non e' un secondo cruscotto: ogni campo e' il valore che sta a destra di una voce dell'indice, e
 * null (o zero) vuol dire «non c'e' niente da dire», cioe' niente badge. Calcolato solo mentre la
 * pagina e' sulla schermata ([MainViewModel.moreHubSummary] e' `WhileSubscribed`): l'avvio dell'app
 * non legge una riga in piu'.
 */
data class MoreHubSummary(
  /** Assenze, ritardi e uscite non ancora giustificati. */
  val pendingAbsencesCount: Int = 0,
  /** Tutte le assenze dell'anno: la base dell'anello «giustificate». */
  val totalAbsencesCount: Int = 0,
  /** Compiti non svolti che scadono oggi o dopo. */
  val openHomeworksCount: Int = 0,
  /** La materia del compito aperto piu' vicino, scritta per leggerla («Matematica», non «MATEMATICA»). */
  val nextHomeworkSubject: String? = null,
  /** «Adesso · Matematica», «10:00 · Fisica», «Domani 08:00 · Fisica», «Lun 08:00 · Inglese». */
  val nextLessonLabel: String? = null,
  val unreadNotesCount: Int = 0,
  val totalNotesCount: Int = 0,
  val materialsCount: Int = 0,
  /** «Pagella» se c'e' un esito, altrimenti «3 documenti»; null se non c'e' niente. */
  val documentsBadge: String? = null,
  val professorsCount: Int = 0,
  /** «84/100» dall'ultimo punteggio, se c'e'. */
  val studentScoreLabel: String? = null,
  /** Chi e' lo studente: lo stesso nome, le stesse iniziali e lo stesso colore delle Impostazioni. */
  val student: StudentIdentity = studentIdentity(""),
  val schoolClass: String = "",
  val schoolYearLabel: String? = null,
  val isSyncHealthy: Boolean = true,
  /** Di chi sono questi numeri: un riepilogo conservato non si mostra a un altro studente o in un altro anno. */
  val studentId: String = "",
  val schoolYearId: String? = null,
)

/**
 * Il riepilogo da mostrare a [studentId] nell'anno [schoolYearId]: questo, se e' il loro, altrimenti uno vuoto.
 * La pagina parte dall'ultimo riepilogo calcolato, che dopo un cambio di account o di anno e' di qualcun altro.
 */
internal fun MoreHubSummary.heldFor(studentId: String, schoolYearId: String?): MoreHubSummary =
  if (this.studentId == studentId && this.schoolYearId == schoolYearId) this
  else MoreHubSummary(studentId = studentId, schoolYearId = schoolYearId)

/**
 * Numero e stato mostrati dal tile «Assenze» nell'hub «Altro»:
 * - con assenze ancora da giustificare mette in evidenza quel conteggio urgente;
 * - con tutte le assenze gia' giustificate mostra il totale reale e «Tutte giustificate»
 *   (invece di «0 · In ordine», che sembrava dire zero assenze in tutto l'anno);
 * - con zero assenze totali mostra «0 · In ordine».
 */
internal data class AbsencesTileDisplay(
  val number: Int,
  val badgeLabel: String,
  val badgeTone: FluidTone,
)

internal fun absencesTileDisplay(pending: Int, total: Int): AbsencesTileDisplay = when {
  pending > 0 -> AbsencesTileDisplay(
    number = pending,
    badgeLabel = "da giustificare",
    badgeTone = FluidTone.Danger,
  )
  total > 0 -> AbsencesTileDisplay(
    number = total,
    badgeLabel = if (total == 1) "Giustificata" else "Tutte giustificate",
    badgeTone = FluidTone.Success,
  )
  else -> AbsencesTileDisplay(
    number = 0,
    badgeLabel = "In ordine",
    badgeTone = FluidTone.Success,
  )
}

/**
 * I flussi da cui l'hub legge, uno per sezione.
 *
 * Una classe a parte, e non otto parametri del [MainViewModel], per due ragioni: il ViewModel della
 * shell non diventa il deposito di tutti i repository, e un test passa solo i flussi che gli servono.
 * Ogni flusso e' freddo: nessuno lo apre finche' la pagina «Altro» non chiede il riepilogo.
 */
class MoreHubSources(
  val absences: Flow<List<AbsenceRecord>> = emptyFlow(),
  val homeworks: Flow<List<Homework>> = emptyFlow(),
  val lessons: Flow<List<Lesson>> = emptyFlow(),
  val timetable: Flow<TimetableTemplate> = emptyFlow(),
  val notes: Flow<List<Note>> = emptyFlow(),
  val materials: Flow<List<MaterialItem>> = emptyFlow(),
  val documents: Flow<List<DocumentItem>> = emptyFlow(),
  val studentScore: Flow<StudentScoreSnapshot?> = emptyFlow(),
  /** L'ora con cui si leggono «adesso» e «domani»: di serie l'orologio, ribattuto ogni minuto. */
  val clock: Flow<LocalDateTime> = minuteClock(),
  /** Dove si calcola il riepilogo: rilegge le lezioni di tutto l'anno, e il thread principale sta animando la pagina. */
  val computeOn: CoroutineDispatcher = Dispatchers.Default,
) {
  @Inject
  constructor(
    absences: AbsencesRepository,
    homework: HomeworkRepository,
    lessons: LessonsRepository,
    communications: CommunicationsRepository,
    materials: MaterialsRepository,
    documents: DocumentsRepository,
    studentScore: StudentScoreRepository,
  ) : this(
    absences = absences.observeAbsences(),
    homeworks = homework.observeHomeworks(),
    lessons = lessons.observeLessons(),
    timetable = lessons.observeTimetableTemplate(),
    notes = communications.observeNotes(),
    materials = materials.observeMaterials(),
    documents = documents.observeDocuments(),
    studentScore = studentScore.observeCurrentScore(),
  )

  companion object {
    /** Nessuna sezione: l'hub mostra solo l'indice. Per i test e le anteprime. */
    val Empty = MoreHubSources(clock = emptyFlow())
  }
}

/** L'ora adesso e poi allo scoccare di ogni minuto, finche' qualcuno ascolta. */
private fun minuteClock(): Flow<LocalDateTime> = flow {
  while (true) {
    val now = LocalDateTime.now()
    emit(now)
    delay((60 - now.second) * 1_000L - now.nano / 1_000_000L)
  }
}

/** Tutti gli ingressi del riepilogo in un posto: l'aritmetica sotto non sa niente di flussi. */
internal data class MoreHubInputs(
  val studentId: String = "",
  val schoolYearId: String? = null,
  val now: LocalDateTime = LocalDateTime.now(),
  val student: StudentIdentity = studentIdentity(""),
  val schoolClass: String = "",
  val schoolYearLabel: String? = null,
  val syncStatus: SyncStatus = SyncStatus(),
  val todayLessons: List<Lesson> = emptyList(),
  val calendar: SchoolCalendar = SchoolCalendar(),
  val absences: List<AbsenceRecord> = emptyList(),
  val homeworks: List<Homework> = emptyList(),
  val lessons: List<Lesson> = emptyList(),
  val timetable: TimetableTemplate = TimetableTemplate(),
  val notes: List<Note> = emptyList(),
  val materials: List<MaterialItem> = emptyList(),
  val documents: List<DocumentItem> = emptyList(),
  val studentScore: StudentScoreSnapshot? = null,
)

internal fun buildMoreHubSummary(inputs: MoreHubInputs): MoreHubSummary {
  val today = inputs.now.toLocalDate()
  val openHomeworks = inputs.homeworks
    .filter { !it.done }
    .mapNotNull { homework -> homework.dueDate.toLocalDateOrNull()?.takeIf { !it.isBefore(today) }?.let { homework to it } }
    .sortedBy { (_, due) -> due }
  val nextHomework = openHomeworks.firstOrNull()?.first
  return MoreHubSummary(
    pendingAbsencesCount = inputs.absences.toJustifyCount(),
    totalAbsencesCount = inputs.absences.size,
    openHomeworksCount = openHomeworks.size,
    nextHomeworkSubject = nextHomework?.let { readableSubject(it.subject) ?: SubjectKeys.familyIn(it.description)?.let(SubjectKeys::familyLabel) },
    nextLessonLabel = nextLessonLabel(inputs.now, inputs.todayLessons + inputs.lessons, inputs.timetable, inputs.calendar),
    unreadNotesCount = inputs.notes.count { !it.read },
    totalNotesCount = inputs.notes.size,
    materialsCount = inputs.materials.size,
    documentsBadge = documentsBadge(inputs.documents),
    professorsCount = professorsCount(inputs.timetable),
    studentScoreLabel = inputs.studentScore?.let { "${it.score.roundToInt().coerceIn(0, 100)}/100" },
    student = inputs.student,
    schoolClass = inputs.schoolClass,
    schoolYearLabel = inputs.schoolYearLabel,
    isSyncHealthy = inputs.syncStatus.isHealthy(),
    studentId = inputs.studentId,
    schoolYearId = inputs.schoolYearId,
  )
}

/**
 * Un anno non ancora aperto non e' un guasto (vedi la notifica della shell): il pallino resta verde.
 * In aggiornamento nemmeno: e' il registro che lavora.
 */
private fun SyncStatus.isHealthy(): Boolean = schoolYearNotStarted ||
  state == SyncState.IDLE || state == SyncState.SYNCING

private fun documentsBadge(documents: List<DocumentItem>): String? = when {
  documents.any { it.kind == DocumentKind.SCHOOL_REPORT } -> "Pagella"
  documents.isNotEmpty() -> if (documents.size == 1) "1 documento" else "${documents.size} documenti"
  else -> null
}

private fun professorsCount(timetable: TimetableTemplate): Int =
  timetable.withOverridesApplied().slots
    .mapNotNull { it.teacher?.trim()?.takeIf(String::isNotEmpty)?.lowercase(Locale.ITALIAN) }
    .toSet()
    .size

/** Un'ora del giorno: una lezione firmata o uno slot dell'orario tipo. */
private data class LessonWindow(val start: LocalTime, val end: LocalTime, val subject: String, val toConfirm: Boolean = false) {
  val label: String get() = (if (toConfirm) "forse " else "") + (readableSubject(subject) ?: subject.trim())
}

/**
 * La lezione in corso o la prossima, in una riga breve.
 *
 * Oggi conta prima il registro (le lezioni firmate e quelle del giorno), poi l'orario tipo per le
 * ore non ancora firmate; i giorni dopo li conosce solo l'orario tipo. Nessuna lezione nei prossimi
 * sette giorni (estate, orario non ancora ricavato): null, e la card dice solo «Orario settimanale».
 * L'orario tipo non vale nei giorni di chiusura, e dice «forse» in quelli incerti ([SchoolCalendar]).
 */
internal fun nextLessonLabel(
  now: LocalDateTime,
  lessons: List<Lesson>,
  timetable: TimetableTemplate,
  calendar: SchoolCalendar = SchoolCalendar(),
): String? {
  val today = now.toLocalDate()
  val clock = now.toLocalTime()
  val template = if (timetable.sourceSchoolYear?.let { it != SchoolYearSelectionPolicy.current(today) } == true) {
    TimetableTemplate()
  } else timetable.withOverridesApplied()
  fun expected(day: LocalDate): List<LessonWindow> = when (calendar.on(day, today)) {
    SchoolDay.Closed -> emptyList()
    SchoolDay.Regular -> template.windowsOn(day.dayOfWeek)
    SchoolDay.Uncertain -> template.windowsOn(day.dayOfWeek).map { it.copy(toConfirm = true) }
  }
  val fromRegister = lessons
    .filter { it.subject.isNotBlank() && it.date.take(10).toLocalDateOrNull() == today }
    .mapNotNull { lesson ->
      val start = lesson.time.toLocalTimeOrNull() ?: return@mapNotNull null
      val end = lesson.endTime?.toLocalTimeOrNull() ?: start.plusMinutes(lesson.durationMinutes.coerceAtLeast(1).toLong())
      LessonWindow(start, end, lesson.subject)
    }
  val registerStarts = fromRegister.map { it.start }.toSet()
  val todayWindows = (fromRegister + expected(today).filter { it.start !in registerStarts })
    .distinctBy { it.start }
    .sortedBy { it.start }

  todayWindows.firstOrNull { !clock.isBefore(it.start) && clock.isBefore(it.end) }?.let { current ->
    return "Adesso · ${current.label}"
  }
  todayWindows.firstOrNull { it.start.isAfter(clock) }?.let { next ->
    return "${next.start.format(ClockFormat)} · ${next.label}"
  }
  for (offset in 1L..7L) {
    val day = today.plusDays(offset)
    val first = expected(day).firstOrNull() ?: continue
    // A sette giorni il nome del giorno e' quello di oggi: ci vuole la data.
    val date = if (offset == 7L) " ${day.format(DayMonthFormat)}" else ""
    return "${dayLabel(day, today)}$date ${first.start.format(ClockFormat)} · ${first.label}"
  }
  return null
}

private fun TimetableTemplate.windowsOn(day: DayOfWeek): List<LessonWindow> = slots
  .filter { it.weekday == day && it.subject.isNotBlank() }
  .mapNotNull { slot ->
    val start = slot.time.toLocalTimeOrNull() ?: return@mapNotNull null
    val end = slot.endTime?.toLocalTimeOrNull() ?: start.plusMinutes(slot.durationMinutes.coerceAtLeast(1).toLong())
    LessonWindow(start, end, slot.subject)
  }
  .sortedBy { it.start }

/** «Oggi», «Domani», o il giorno in tre lettere («Gio»). */
internal fun dayLabel(day: LocalDate, today: LocalDate): String = when (day) {
  today -> "Oggi"
  today.plusDays(1) -> "Domani"
  else -> day.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ITALIAN)
    .removeSuffix(".")
    .replaceFirstChar { it.titlecase(Locale.ITALIAN) }
}

/**
 * Il nome di una materia da leggere: quello della famiglia se c'e' («Scienze naturali» per «SCIENZE
 * NATURALI, CHIMICA E GEOGRAFIA»), altrimenti il nome del registro con le maiuscole al posto giusto.
 * Null per un nome vuoto.
 */
internal fun readableSubject(raw: String?): String? {
  val trimmed = raw?.substringBefore(" / ")?.trim()?.takeIf(String::isNotEmpty) ?: return null
  SubjectKeys.keyOf(trimmed)?.let(SubjectKeys::familyLabel)?.let { return it }
  val lower = trimmed.lowercase(Locale.ITALIAN)
  return if (trimmed == trimmed.uppercase(Locale.ITALIAN)) lower.replaceFirstChar { it.titlecase(Locale.ITALIAN) } else trimmed
}

private val ClockFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val DayMonthFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ITALIAN)

private fun String.toLocalDateOrNull(): LocalDate? =
  takeIf(String::isNotBlank)?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }

private fun String.toLocalTimeOrNull(): LocalTime? =
  trim().takeIf(String::isNotEmpty)?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
