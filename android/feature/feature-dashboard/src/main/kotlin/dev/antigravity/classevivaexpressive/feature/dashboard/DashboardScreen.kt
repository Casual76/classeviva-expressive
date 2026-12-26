package dev.antigravity.classevivaexpressive.feature.dashboard

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import dev.antigravity.classevivaexpressive.core.designsystem.theme.identity
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.IntState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureHero
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.GradeDetailContent
import dev.antigravity.classevivaexpressive.core.designsystem.theme.GradePill
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SubjectRowIcon
import dev.antigravity.classevivaexpressive.core.designsystem.theme.accentVividColors
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.designsystem.theme.annotatedChange
import dev.antigravity.classevivaexpressive.core.designsystem.theme.asReadableSubject
import dev.antigravity.classevivaexpressive.core.designsystem.theme.changeHighlight
import dev.antigravity.classevivaexpressive.core.designsystem.theme.gradePaneTint
import dev.antigravity.classevivaexpressive.core.designsystem.theme.lastSyncLabel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.nearDayLabel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.noticeMessage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.rememberMinuteTicker
import dev.antigravity.classevivaexpressive.core.designsystem.theme.subjectPalette
import dev.antigravity.classevivaexpressive.core.designsystem.theme.toFluid
import dev.antigravity.classevivaexpressive.core.domain.change.latestTitleDiff
import dev.antigravity.classevivaexpressive.core.domain.model.joinPending
import dev.antigravity.classevivaexpressive.core.domain.model.signPending
import dev.antigravity.classevivaexpressive.core.domain.model.toJustifyLabel
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolCalendar
import dev.antigravity.classevivaexpressive.core.domain.model.SyncState
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleShape
import dev.antigravity.fluidengine.ui.fluid.FluidColumnsDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidGlassGroup
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDot
import dev.antigravity.fluidengine.ui.fluid.FluidProgressBar
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import dev.antigravity.fluidengine.ui.fluid.FluidVividCard
import dev.antigravity.fluidengine.ui.fluid.FluidVividColors
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasIsGlass
import dev.antigravity.fluidengine.ui.fluid.fluidContentColumns
import dev.antigravity.fluidengine.ui.fluid.fluidExpandOrigin
import dev.antigravity.fluidengine.ui.fluid.fluidGlassGroups
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.icons.Campaign
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.CheckCircle
import dev.antigravity.fluidengine.ui.fluid.icons.Checklist
import dev.antigravity.fluidengine.ui.fluid.icons.ChevronRight
import dev.antigravity.fluidengine.ui.fluid.icons.Description
import dev.antigravity.fluidengine.ui.fluid.icons.Event
import dev.antigravity.fluidengine.ui.fluid.icons.EventBusy
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.School
import dev.antigravity.fluidengine.ui.fluid.icons.Today
import dev.antigravity.fluidengine.ui.fluid.rememberCurrentDate
import dev.antigravity.fluidengine.ui.fluid.rememberFluidScreenMetrics
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidSyncNotice
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardUiState(
  val snapshot: DashboardSnapshot = DashboardSnapshot(),
  val isRefreshing: Boolean = false,
  /** L'orario tipo della settimana: da qui la home sa cosa c'e' domani quando oggi e' finito. */
  val timetable: TimetableTemplate = TimetableTemplate(),
)

// ─── Presentazione delle lezioni ─────────────────────────────────────────────────────────────────

internal data class DashboardLessonPresentation(
  /** L'argomento, o vuoto: mai un testo di ripiego ripetuto a ogni ora. */
  val subtitle: String,
  /** "8:00": l'indicatore della mini-timeline. */
  val startLabel: String,
  val timeRangeLabel: String,
  val tone: FluidTone,
  /** La durata solo quando non e' quella solita della giornata: "60 min" su ogni riga non dice niente. */
  val durationLabel: String?,
  val signed: Boolean,
)

internal fun Lesson.toDashboardPresentation(standardDurationMinutes: Int? = null): DashboardLessonPresentation {
  val topicText = topic?.trim().orEmpty()
  val span = minuteSpan()
  val duration = span?.let { it.end - it.start } ?: durationMinutes
  return DashboardLessonPresentation(
    subtitle = topicText,
    startLabel = span?.start?.clockLabel() ?: time,
    timeRangeLabel = if (span != null) "${span.start.clockLabel()} - ${span.end.clockLabel()}" else time,
    tone = if (isSigned || topicText.isNotBlank()) FluidTone.Success else FluidTone.Neutral,
    durationLabel = if (standardDurationMinutes != null && duration != standardDurationMinutes) "$duration min" else null,
    signed = isSigned,
  )
}

/** La durata piu' frequente della giornata: quella che non vale la pena ripetere. */
internal fun List<Lesson>.standardDurationMinutes(): Int? =
  mapNotNull { lesson -> lesson.minuteSpan()?.let { it.end - it.start } }
    .groupingBy { it }
    .eachCount()
    .maxByOrNull { it.value }
    ?.key

internal enum class LessonTimelineState { Past, Live, Upcoming }

internal fun lessonTimelineState(lesson: Lesson, now: LocalTime): LessonTimelineState {
  val span = lesson.minuteSpan() ?: return LessonTimelineState.Upcoming
  val minute = now.hour * 60 + now.minute
  return when {
    minute >= span.end -> LessonTimelineState.Past
    minute >= span.start -> LessonTimelineState.Live
    else -> LessonTimelineState.Upcoming
  }
}

// ─── ViewModel ───────────────────────────────────────────────────────────────────────────────────

@HiltViewModel
class DashboardViewModel @Inject constructor(
  private val dashboardRepository: DashboardRepository,
  lessonsRepository: LessonsRepository,
) : ViewModel() {
  private val isRefreshing = MutableStateFlow(false)

  val state = combine(
    dashboardRepository.observeDashboard(),
    isRefreshing,
    // Non deve trattenere la home: senza orario la pagina si apre lo stesso, e «domani» arriva dopo.
    lessonsRepository.observeTimetableTemplate()
      .onStart { emit(TimetableTemplate()) }
      .catch { emit(TimetableTemplate()) },
  ) { snapshot, refreshing, timetable ->
    DashboardUiState(snapshot = snapshot, isRefreshing = refreshing, timetable = timetable)
  }.stateIn(
    viewModelScope,
    SharingStarted.WhileSubscribed(5_000),
    DashboardUiState(snapshot = dashboardRepository.latestDashboard() ?: DashboardSnapshot()),
  )

  init {
    requestRefresh(force = false, showIndicator = false)
  }

  fun refresh() {
    requestRefresh(force = true, showIndicator = true)
  }

  private fun requestRefresh(force: Boolean, showIndicator: Boolean) {
    viewModelScope.launch {
      if (showIndicator) {
        isRefreshing.value = true
      }
      dashboardRepository.refreshDashboard(force = force)
      isRefreshing.value = false
    }
  }
}

// ─── Funzioni pure della home ────────────────────────────────────────────────────────────────────

/** How far ahead the home bar is willing to call something "in arrivo". */
private const val DashboardLookaheadDays = 7L

private val ItalianLocale: Locale = Locale.forLanguageTag("it-IT")
private val HeaderDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM", ItalianLocale)
private val DayMonthFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", ItalianLocale)
private val WeekdayDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", ItalianLocale)

/** Oltre questo i dati si dicono vecchi anche se l'ultimo aggiornamento e' andato bene. */
internal const val StaleSyncMillis: Long = 6 * 60 * 60 * 1000L

/**
 * What the docked bar says about this screen once the title has left it.
 *
 * Everything on Home that is waiting for the student, said in the order it would be dealt with, and
 * nothing else.
 */
internal fun buildDashboardFacets(
  snapshot: DashboardSnapshot,
  today: LocalDate,
): List<String> = buildList {
  val unseenGrades = snapshot.unseenGrades.size
  if (unseenGrades > 0) {
    add(if (unseenGrades == 1) "1 voto nuovo" else "$unseenGrades voti nuovi")
  }
  val unread = snapshot.unreadCommunications.size
  if (unread > 0) add(if (unread == 1) "1 da leggere" else "$unread da leggere")
  val until = today.plusDays(DashboardLookaheadDays).toString()
  val assessments = snapshot.upcomingItems.count {
    it.category == AgendaCategory.ASSESSMENT && it.date in today.toString()..until
  }
  if (assessments > 0) {
    add(if (assessments == 1) "1 verifica" else "$assessments verifiche")
  }
  val average = snapshot.averageLabel
  if (average.isNotBlank() && average != "--") add("Media $average")
}

/**
 * Il sottotitolo della testata: la data, corta. Lo stato della sincronizzazione solo quando c'e'
 * qualcosa da dire — mentre aggiorna, quando non ci e' riuscito, offline, o con dati vecchi di ore.
 * A riposo «aggiornato 2 minuti fa» era rumore in cima a ogni apertura.
 */
internal fun dashboardHeaderSubtitle(
  today: LocalDate,
  status: SyncStatus,
  lastSyncLabel: String,
  nowEpochMillis: Long,
): String {
  val date = today.format(HeaderDateFormatter).replace(".", "").replaceFirstChar { it.titlecase(ItalianLocale) }
  val sync = when (status.state) {
    SyncState.SYNCING -> "Aggiornamento…"
    SyncState.ERROR -> "Aggiornamento non riuscito"
    SyncState.OFFLINE -> "Offline"
    SyncState.PARTIAL -> "Dati parziali"
    SyncState.IDLE -> status.lastSuccessfulSyncEpochMillis
      ?.takeIf { nowEpochMillis - it > StaleSyncMillis }
      ?.let { lastSyncLabel.takeIf(String::isNotBlank) }
  }
  return listOfNotNull(date, sync).joinToString(" · ")
}

/** Dove porta un tocco sulla home. */
internal sealed interface DashboardTarget {
  data object Grades : DashboardTarget
  data object Absences : DashboardTarget
  data object Notes : DashboardTarget
  data object Communications : DashboardTarget
  data object Agenda : DashboardTarget
  data object Lessons : DashboardTarget
  data class AgendaEntry(val item: AgendaItem) : DashboardTarget
  data class CommunicationEntry(val communication: Communication) : DashboardTarget
}

internal enum class DashboardTodoKind { Assessment, Homework, Communication, Justification, Note }

/** Una micro-riga di «Da fare»: una frase, un tono, un posto dove andare. */
internal data class DashboardTodo(
  val kind: DashboardTodoKind,
  val label: String,
  val target: DashboardTarget,
)

/** "domani", "oggi", altrimenti il giorno della settimana: "lunedì". Da sette giorni in su con la data: "giovedì 7 gennaio". */
internal fun dueDayWord(date: LocalDate, today: LocalDate): String = when (date.toEpochDay() - today.toEpochDay()) {
  0L -> "oggi"
  1L -> "domani"
  in 2L..6L -> date.dayOfWeek.getDisplayName(TextStyle.FULL, ItalianLocale)
  else -> date.format(WeekdayDateFormatter)
}

private enum class CommunicationAction(val one: String, val many: String) {
  File("1 file da caricare", "%d file da caricare"),
  Reply("1 circolare a cui rispondere", "%d circolari a cui rispondere"),
  Join("1 adesione a cui rispondere", "%d adesioni a cui rispondere"),
  Ack("1 circolare da firmare", "%d circolari da firmare"),
}

/** L'azione principale che una circolare chiede, o null se basta leggerla. */
private fun Communication.primaryAction(): CommunicationAction? = when {
  needsFile -> CommunicationAction.File
  needsReply -> CommunicationAction.Reply
  joinPending() -> CommunicationAction.Join
  signPending() -> CommunicationAction.Ack
  else -> null
}

private fun AgendaItem.readableSubject(): String =
  subject?.takeIf(String::isNotBlank)?.asReadableSubject() ?: title.trim()

/**
 * «Da fare»: solo quello che chiede un gesto, in ordine di scadenza. Vuota quando non c'e' niente,
 * e allora la sezione non occupa un pixel.
 *
 * [dueDate] e' il prossimo giorno di scuola (il lunedi' visto dal venerdi'); senza orario, domani.
 */
internal fun buildDashboardTodos(
  snapshot: DashboardSnapshot,
  today: LocalDate,
  dueDate: LocalDate = today.plusDays(1),
): List<DashboardTodo> = buildList {
  val dueIso = dueDate.toString()
  val dueWord = dueDayWord(dueDate, today)
  val dueItems = snapshot.upcomingItems.filter { it.date.take(10) == dueIso && !it.done }

  val assessments = dueItems.filter { it.category == AgendaCategory.ASSESSMENT }
  assessments.take(MaxAssessmentRows).forEach { item ->
    add(DashboardTodo(DashboardTodoKind.Assessment, "Verifica $dueWord: ${item.readableSubject()}", DashboardTarget.AgendaEntry(item)))
  }
  if (assessments.size > MaxAssessmentRows) {
    val more = assessments.size - MaxAssessmentRows
    add(DashboardTodo(DashboardTodoKind.Assessment, if (more == 1) "Un'altra verifica $dueWord" else "Altre $more verifiche $dueWord", DashboardTarget.Agenda))
  }

  val homework = dueItems.filter { it.category == AgendaCategory.HOMEWORK }
  when (homework.size) {
    0 -> Unit
    1 -> add(DashboardTodo(DashboardTodoKind.Homework, "Compito per $dueWord: ${homework.first().readableSubject()}", DashboardTarget.AgendaEntry(homework.first())))
    else -> add(DashboardTodo(DashboardTodoKind.Homework, "${homework.size} compiti per $dueWord", DashboardTarget.Agenda))
  }

  // Le non lette, piu' le lette con una firma o un'adesione ancora aperta: aprire una circolare non
  // risponde alla scuola, quindi non la toglie dal «Da fare».
  val byAction = (snapshot.unreadCommunications + snapshot.openRequestCommunications)
    .distinctBy { it.id }
    .mapNotNull { communication -> communication.primaryAction()?.let { it to communication } }
    .groupBy({ it.first }, { it.second })
  CommunicationAction.entries.forEach { action ->
    val communications = byAction[action].orEmpty()
    when (communications.size) {
      0 -> Unit
      1 -> add(DashboardTodo(DashboardTodoKind.Communication, action.one, DashboardTarget.CommunicationEntry(communications.first())))
      else -> add(DashboardTodo(DashboardTodoKind.Communication, action.many.format(communications.size), DashboardTarget.Communications))
    }
  }

  val justifications = snapshot.pendingAbsenceJustificationsCount
  if (justifications > 0) {
    add(
      DashboardTodo(
        DashboardTodoKind.Justification,
        toJustifyLabel(justifications),
        DashboardTarget.Absences,
      ),
    )
  }

  val notes = snapshot.highlightedNotes.count { !it.read }
  if (notes > 0) {
    add(DashboardTodo(DashboardTodoKind.Note, if (notes == 1) "1 nota da leggere" else "$notes note da leggere", DashboardTarget.Notes))
  }
}

private const val MaxAssessmentRows = 2

/** Una tessera del bento: un numero (o una parola), cosa e', e dove porta. */
internal data class DashboardKpi(
  val label: String,
  val value: String,
  val detail: String,
  val badge: String? = null,
  val target: DashboardTarget,
)

/**
 * Le due tessere al posto delle tre di prima: la media (con i voti nuovi in un bollino, mai uno
 * zero), e la prossima scadenza vera — o, senza scadenze, le assenze.
 */
internal fun buildDashboardKpis(snapshot: DashboardSnapshot, today: LocalDate): List<DashboardKpi> {
  val unseen = snapshot.unseenGrades.size
  val average = DashboardKpi(
    label = "Media generale",
    value = snapshot.averageNumeric?.let { snapshot.averageLabel } ?: "--",
    detail = if (snapshot.averageNumeric != null) "tutto l'anno, tutte le materie" else "nessun voto che fa media",
    badge = when {
      unseen <= 0 -> null
      unseen == 1 -> "1 nuovo"
      else -> "$unseen nuovi"
    },
    target = DashboardTarget.Grades,
  )
  val todayIso = today.toString()
  val deadline = snapshot.upcomingItems
    .filter {
      !it.done && it.date.take(10) >= todayIso &&
        (it.category == AgendaCategory.ASSESSMENT || it.category == AgendaCategory.HOMEWORK)
    }
    .minByOrNull { "${it.date.take(10)}-${if (it.category == AgendaCategory.ASSESSMENT) 0 else 1}" }
  val second = if (deadline != null) {
    val kind = if (deadline.category == AgendaCategory.ASSESSMENT) "Verifica" else "Compito"
    DashboardKpi(
      label = "Prossima scadenza",
      value = nearDayLabel(deadline.date, today).replaceFirstChar { it.titlecase(ItalianLocale) },
      detail = "$kind · ${deadline.readableSubject()}",
      target = DashboardTarget.AgendaEntry(deadline),
    )
  } else {
    val pending = snapshot.pendingAbsenceJustificationsCount
    val last = snapshot.recentAbsences.maxByOrNull { it.date }
    when {
      pending > 0 -> DashboardKpi("Assenze", pending.toString(), "da giustificare", target = DashboardTarget.Absences)
      last != null -> DashboardKpi(
        label = "Assenze",
        value = runCatching { LocalDate.parse(last.date.take(10)).format(DayMonthFormatter) }.getOrDefault(last.date),
        detail = "ultima assenza",
        target = DashboardTarget.Absences,
      )
      else -> DashboardKpi("Assenze", "Nessuna", "quest'anno", target = DashboardTarget.Absences)
    }
  }
  return listOf(average, second)
}

/** Una riga di «In arrivo»: il giorno solo sulla prima riga del giorno, l'ora solo se e' vera. */
internal data class UpcomingRowPresentation(val item: AgendaItem, val eyebrow: String?)

internal fun upcomingRowPresentations(items: List<AgendaItem>, today: LocalDate): List<UpcomingRowPresentation> {
  var previousDay: String? = null
  return items.map { item ->
    val day = item.date.take(10)
    val dayLabel = if (day == previousDay) null else nearDayLabel(day, today).replaceFirstChar { it.titlecase(ItalianLocale) }
    previousDay = day
    val eyebrow = listOfNotNull(dayLabel, meaningfulClock(item.time)).joinToString(" · ").ifBlank { null }
    UpcomingRowPresentation(item = item, eyebrow = eyebrow)
  }
}

/** Un'ora da mostrare, o null: vuota, non un orario, o la mezzanotte che il registro mette quando l'ora non c'e'. */
internal fun meaningfulClock(value: String?): String? {
  val minutes = parseClockMinutes(value) ?: return null
  return if (minutes == 0) null else minutes.clockLabel()
}

/** "Domani" o "Lunedì 14 dic": la testata della card di domani. Con «da confermare» se la scuola potrebbe essere chiusa. */
internal fun tomorrowCaption(tomorrow: TodayMoment.Tomorrow): String {
  val day = if (tomorrow.daysAhead == 1) {
    "Domani"
  } else {
    "${tomorrow.date.dayOfWeek.getDisplayName(TextStyle.FULL, ItalianLocale).replaceFirstChar { it.titlecase(ItalianLocale) }} " +
      tomorrow.date.format(DayMonthFormatter)
  }
  return day.toConfirmLabel(tomorrow.toConfirm)
}

/** «Adesso», «Prossima», «Domani»: con «da confermare» quando l'orario tipo potrebbe non valere, come sull'orologio. */
internal fun String.toConfirmLabel(toConfirm: Boolean): String = if (toConfirm) "$this · da confermare" else this

/** "1 verifica · 2 compiti", o null quando domani non chiede niente. */
internal fun tomorrowAgendaSummary(tomorrow: TodayMoment.Tomorrow): String? = listOfNotNull(
  tomorrow.assessments.takeIf { it > 0 }?.let { if (it == 1) "1 verifica" else "$it verifiche" },
  tomorrow.homework.takeIf { it > 0 }?.let { if (it == 1) "1 compito" else "$it compiti" },
).joinToString(" · ").ifBlank { null }

// ─── Schermata ───────────────────────────────────────────────────────────────────────────────────

@Composable
fun DashboardRoute(
  onNavigateGrades: () -> Unit,
  onNavigateAgenda: () -> Unit,
  onNavigateLessons: () -> Unit,
  onNavigateCommunications: () -> Unit,
  onOpenGrade: (String) -> Unit,
  modifier: Modifier = Modifier,
  /** Apre l'impegno toccato, non l'agenda in generale. */
  onOpenAgendaItem: (AgendaItem) -> Unit = { onNavigateAgenda() },
  /** Apre la circolare toccata, non la bacheca in generale. */
  onOpenCommunication: (Communication) -> Unit = { onNavigateCommunications() },
  onOpenHomework: (String) -> Unit = { onNavigateAgenda() },
  onNavigateAbsences: () -> Unit = {},
  /** Le note disciplinari da leggere. Senza, la riga porta alla bacheca. */
  onNavigateNotes: () -> Unit = onNavigateCommunications,
  viewModel: DashboardViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val snapshot = state.snapshot
  val today = rememberCurrentDate()
  val lessons = remember(snapshot.todayLessons) { snapshot.todayLessons.inDayOrder() }
  val recentGrades = remember(snapshot.recentGrades) { snapshot.recentGrades.take(4) }
  val upcoming = remember(snapshot.upcomingItems, today) {
    upcomingRowPresentations(snapshot.upcomingItems.take(4), today)
  }
  val unreadCommunications = remember(snapshot.unreadCommunications) { snapshot.unreadCommunications.take(3) }
  val unseenGradeIds = remember(snapshot.unseenGrades) { snapshot.unseenGrades.mapTo(mutableSetOf()) { it.id } }
  val nextDay = remember(today, state.timetable, snapshot.upcomingItems, snapshot.calendar) {
    nextSchoolDay(today, state.timetable, snapshot.upcomingItems, snapshot.calendar)
  }
  val todos = remember(snapshot, today, nextDay) {
    buildDashboardTodos(snapshot, today, nextDay?.date ?: today.plusDays(1))
  }
  val kpis = remember(snapshot, today) { buildDashboardKpis(snapshot, today) }

  val firstName = snapshot.profile.identity().firstName
  val titleText = snapshot.headline.ifBlank { "Ciao, $firstName" }
  val titleFacets = remember(snapshot, today) { buildDashboardFacets(snapshot, today) }
  val subtitle = dashboardHeaderSubtitle(
    today = today,
    status = snapshot.syncStatus,
    lastSyncLabel = snapshot.syncStatus.lastSyncLabel(),
    nowEpochMillis = System.currentTimeMillis(),
  )

  // Il voto si apre qui, non altrove: toccarlo in home portava alla scheda Voti e apriva il
  // pop-up li'. Due schermate per guardare un numero.
  var openedGrade by remember { mutableStateOf<Grade?>(null) }
  var gradeOrigin by remember { mutableStateOf<Rect?>(null) }
  val metrics = rememberFluidScreenMetrics()
  // La lista della pagina: sul tablet la colonna piu' corta la legge per fermarsi sotto la barra in alto.
  val listState = rememberLazyListState()
  // Dove finisce la barra in alto col suo velo, nelle coordinate della lista (che cominciano sotto la barra).
  val stickyTop = (FluidScreenDefaults.topOverlayInset() - FluidScreenDefaults.topBarHeight()).coerceAtLeast(0.dp)
  val openGrade: (Grade, Rect?) -> Unit = { grade, bounds ->
    gradeOrigin = bounds
    openedGrade = grade
  }
  val open: (DashboardTarget) -> Unit = { target ->
    when (target) {
      DashboardTarget.Grades -> onNavigateGrades()
      DashboardTarget.Absences -> onNavigateAbsences()
      DashboardTarget.Notes -> onNavigateNotes()
      DashboardTarget.Communications -> onNavigateCommunications()
      DashboardTarget.Agenda -> onNavigateAgenda()
      DashboardTarget.Lessons -> onNavigateLessons()
      is DashboardTarget.AgendaEntry -> onOpenAgendaItem(target.item)
      is DashboardTarget.CommunicationEntry -> onOpenCommunication(target.communication)
    }
  }
  val sections = DashboardSections(
    lessons = lessons,
    lessonsToConfirm = snapshot.lessonsToConfirm,
    timetable = state.timetable,
    calendar = snapshot.calendar,
    upcomingAll = snapshot.upcomingItems,
    today = today,
    todos = todos,
    kpis = kpis,
    recentGrades = recentGrades,
    unseenGradeIds = unseenGradeIds,
    upcoming = upcoming,
    unreadCommunications = unreadCommunications,
    unreadCount = snapshot.unreadCommunications.size,
  )

  FluidScreen(
    modifier = modifier,
    title = titleText,
    contentMaxWidth = FluidColumnsDefaults.WideContentMaxWidth,
    metrics = metrics,
    ambient = FeatureIdentity.Overview.ambient(),
    subtitle = subtitle,
    titleFacets = titleFacets,
    toolbar = {
      sync(status = snapshot.syncStatus.toFluid(), onRetry = viewModel::refresh)
      button("refresh", FluidIcons.Refresh, "Aggiorna", viewModel::refresh)
    },
    isRefreshing = state.isRefreshing,
    onRefresh = viewModel::refresh,
    itemSpacing = 14.dp,
    listState = listState,
  ) {
    if (snapshot.syncStatus.noticeMessage() != null) {
      item {
        FluidSyncNotice(status = snapshot.syncStatus.toFluid(), onRetry = viewModel::refresh)
      }
    }
    if (snapshot.syncStatus.tooManyRequests && snapshot.syncStatus.lastSuccessfulSyncEpochMillis == null &&
      lessons.isEmpty() && recentGrades.isEmpty() && upcoming.isEmpty() && unreadCommunications.isEmpty() &&
      todos.isEmpty() && snapshot.recentAbsences.isEmpty() && snapshot.averageNumeric == null
    ) return@FluidScreen
    val columns = metrics.columns()
    if (columns > 1) {
      item(key = DashboardTabletKey) {
        DashboardTabletPanes(
          sections = sections,
          columns = columns,
          contentWidth = metrics.contentWidth,
          listState = listState,
          stickyTop = stickyTop,
          onOpenGrade = openGrade,
          onOpen = open,
        )
      }
    } else {
      // 1. Adesso / prossima / domani.
      item(key = "dashboard:today") {
        TodayHeroHost(sections = sections, onOpen = onNavigateLessons)
      }
      // 2. Cosa chiede un gesto: solo se c'e'.
      if (todos.isNotEmpty()) {
        item(key = "dashboard:todo:header") { DashboardSectionHeader("Da fare") }
        fluidGlassGroups(todos, key = "dashboard:todo") { todo -> TodoRow(todo) { open(todo.target) } }
      }
      // 3. Come vado.
      item(key = "dashboard:kpi") { DashboardKpiBento(kpis = kpis, onOpen = open) }
      // 4. L'orario di oggi.
      if (lessons.isNotEmpty()) {
        item(key = "dashboard:lessons:header") {
          DashboardSectionHeader("Orario di oggi", actionLabel = "Orario", onAction = onNavigateLessons)
        }
        item(key = "dashboard:lessons") {
          TodayTimeline(lessons = lessons, toConfirm = snapshot.lessonsToConfirm, onOpen = onNavigateLessons)
        }
      }
      // 5. Ultimi voti.
      item(key = "dashboard:grades:header") {
        DashboardSectionHeader("Ultimi voti", actionLabel = "Tutti", onAction = onNavigateGrades)
      }
      if (recentGrades.isEmpty()) {
        item(key = "dashboard:grades:empty") { DashboardQuietLine("Nessun voto ancora", FluidIcons.School) }
      } else {
        fluidGlassGroups(recentGrades, key = "dashboard:grades") { grade ->
          RecentGradeRow(grade, unseen = grade.id in unseenGradeIds, today = today, onOpen = openGrade)
        }
      }
      // 6. In arrivo.
      if (upcoming.isEmpty()) {
        item(key = "dashboard:upcoming:empty") {
          DashboardQuietLine("Nessun impegno in arrivo", FluidIcons.Event, onClick = onNavigateAgenda)
        }
      } else {
        item(key = "dashboard:upcoming:header") {
          DashboardSectionHeader("In arrivo", actionLabel = "Agenda", onAction = onNavigateAgenda)
        }
        fluidGlassGroups(upcoming, key = "dashboard:upcoming") { row ->
          UpcomingRow(row) { onOpenAgendaItem(row.item) }
        }
      }
      // 7. Bacheca.
      if (unreadCommunications.isEmpty()) {
        item(key = "dashboard:board:empty") {
          DashboardQuietLine("Bacheca in ordine", FluidIcons.CheckCircle, onClick = onNavigateCommunications)
        }
      } else {
        item(key = "dashboard:board:header") {
          DashboardSectionHeader(
            "Bacheca",
            detail = unreadLabel(snapshot.unreadCommunications.size),
            actionLabel = "Tutte",
            onAction = onNavigateCommunications,
          )
        }
        fluidGlassGroups(unreadCommunications, key = "dashboard:board") { communication ->
          UnreadCommunicationRow(communication, today) { onOpenCommunication(communication) }
        }
      }
    }
  }

  // Dichiarato sempre, visibile a comando: un portale dentro un `?.let` si smonterebbe alla
  // chiusura e porterebbe via l'animazione di uscita.
  FluidGlassModalPortal(
    item = openedGrade,
    onDismissRequest = { openedGrade = null },
    origin = { gradeOrigin },
    paneTitle = "Dettaglio voto",
    paneTint = openedGrade?.let { gradePaneTint(it) },
  ) { grade ->
    GradeDetailContent(grade = grade, modifier = Modifier.verticalScroll(rememberScrollState()))
  }
}

/** Tutto quello che la home mostra, gia' calcolato: telefono e tablet lo dispongono diversamente. */
private data class DashboardSections(
  val lessons: List<Lesson>,
  /** Quelle solo previste in un giorno in cui la scuola potrebbe essere chiusa. */
  val lessonsToConfirm: Set<String>,
  val timetable: TimetableTemplate,
  val calendar: SchoolCalendar,
  val upcomingAll: List<AgendaItem>,
  val today: LocalDate,
  val todos: List<DashboardTodo>,
  val kpis: List<DashboardKpi>,
  val recentGrades: List<Grade>,
  val unseenGradeIds: Set<String>,
  val upcoming: List<UpcomingRowPresentation>,
  val unreadCommunications: List<Communication>,
  val unreadCount: Int,
)

private fun unreadLabel(count: Int): String = if (count == 1) "1 da leggere" else "$count da leggere"

// ─── Testate e righe discrete ────────────────────────────────────────────────────────────────────

/**
 * La testata di una sezione, con l'azione a destra («Orario ›»): al posto del chip solitario che
 * stava sotto le tessere senza appartenere a niente.
 */
@Composable
private fun DashboardSectionHeader(
  title: String,
  modifier: Modifier = Modifier,
  detail: String? = null,
  actionLabel: String? = null,
  onAction: (() -> Unit)? = null,
) {
  Row(
    modifier = modifier.fillMaxWidth().heightIn(min = DashboardSectionHeaderHeight),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    FluidSectionHeader(title, modifier = Modifier.weight(1f), detail = detail)
    if (actionLabel != null && onAction != null) {
      SectionAction(label = actionLabel, onClick = onAction)
    }
  }
}

@Composable
private fun SectionAction(label: String, onClick: () -> Unit) {
  val color = MaterialTheme.colorScheme.primary
  Row(
    modifier = Modifier
      .heightIn(min = 48.dp)
      .clip(FluidCapsuleShape)
      .fluidPressable(onClick = onClick, role = Role.Button)
      .padding(start = 10.dp, end = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(text = label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = color)
    FluidIcon(FluidIcons.ChevronRight, contentDescription = null, tint = color, size = 18.dp)
  }
}

/** Una sezione in colonna (tablet): la testata e quello che introduce. */
@Composable
private fun DashboardSection(
  title: String,
  modifier: Modifier = Modifier,
  detail: String? = null,
  actionLabel: String? = null,
  onAction: (() -> Unit)? = null,
  content: @Composable () -> Unit,
) {
  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    DashboardSectionHeader(title, detail = detail, actionLabel = actionLabel, onAction = onAction)
    content()
  }
}

/** Una riga sola, discreta, al posto di uno stato vuoto con titolo e spiegazione. */
@Composable
private fun DashboardQuietLine(text: String, icon: ImageVector, onClick: (() -> Unit)? = null) {
  val color = MaterialTheme.colorScheme.onSurfaceVariant
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = if (onClick != null) 48.dp else 40.dp)
      .clip(ContinuousCornerShape(FluidRadius.Small))
      .then(if (onClick != null) Modifier.fluidPressable(onClick = onClick, role = Role.Button) else Modifier)
      .padding(horizontal = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    FluidIcon(icon, contentDescription = null, tint = color, size = 18.dp)
    Text(text = text, style = MaterialTheme.typography.bodyMedium, color = color)
  }
}

// ─── Da fare ─────────────────────────────────────────────────────────────────────────────────────

private fun DashboardTodoKind.tone(): FluidTone = when (this) {
  DashboardTodoKind.Assessment -> FluidTone.Danger
  DashboardTodoKind.Homework -> FluidTone.Warning
  DashboardTodoKind.Communication -> FluidTone.Primary
  DashboardTodoKind.Justification -> FluidTone.Warning
  DashboardTodoKind.Note -> FluidTone.Info
}

private fun DashboardTodoKind.icon(): ImageVector = when (this) {
  DashboardTodoKind.Assessment -> FluidIcons.School
  DashboardTodoKind.Homework -> FluidIcons.Checklist
  DashboardTodoKind.Communication -> FluidIcons.Campaign
  DashboardTodoKind.Justification -> FluidIcons.EventBusy
  DashboardTodoKind.Note -> FluidIcons.Description
}

@Composable
private fun TodoRow(todo: DashboardTodo, onClick: () -> Unit) {
  FluidListRow(
    title = todo.label,
    subtitle = "",
    titleMaxLines = 2,
    tone = todo.kind.tone(),
    leading = { FluidIcon(todo.kind.icon(), contentDescription = null) },
    onClick = onClick,
    animatePress = true,
  )
}

// ─── Bento ───────────────────────────────────────────────────────────────────────────────────────

/** Da questa scala del testo le tessere si impilano: affiancate a 2,0 si spezzavano a ogni parola. */
private const val KpiStackFontScale = 1.3f

@Composable
private fun DashboardKpiBento(kpis: List<DashboardKpi>, onOpen: (DashboardTarget) -> Unit) {
  // Con "100 nuovi" il bollino prende anche lo spazio che restava al numero.
  if (LocalDensity.current.fontScale >= KpiStackFontScale || kpis.any { (it.badge?.length ?: 0) > 8 }) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      kpis.forEach { kpi -> KpiTile(kpi, Modifier.fillMaxWidth(), stacked = true) { onOpen(kpi.target) } }
    }
  } else {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      kpis.forEach { kpi -> KpiTile(kpi, Modifier.weight(1f), stacked = false) { onOpen(kpi.target) } }
    }
  }
}

@Composable
private fun KpiTile(kpi: DashboardKpi, modifier: Modifier, stacked: Boolean, onClick: () -> Unit) {
  val secondary = MaterialTheme.colorScheme.onSurfaceVariant
  FluidCard(modifier = modifier, onClick = onClick, glass = true) {
    Text(
      text = kpi.label.uppercase(),
      style = MaterialTheme.typography.labelMedium,
      fontWeight = FontWeight.SemiBold,
      color = secondary,
      maxLines = if (stacked) 2 else 1,
      overflow = TextOverflow.Ellipsis,
    )
    // Il bollino sulla riga del numero, che e' piu' alta di lui: le due tessere restano alte uguali.
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(
        text = kpi.value,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f, fill = false),
        // Col bollino accanto e il testo ingrandito «7,46» non ci sta a 360 dp: si stringe, non si tronca.
        autoSize = if (kpi.target != DashboardTarget.Grades) null else TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = MaterialTheme.typography.headlineSmall.fontSize),
      )
      kpi.badge?.let { FluidStatusBadge(label = it, tone = FluidTone.Primary) }
    }
    Text(
      text = kpi.detail,
      style = MaterialTheme.typography.bodySmall,
      color = secondary,
      minLines = if (stacked) 1 else 2,
      maxLines = if (stacked) 3 else 2,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

// ─── Adesso / Prossima / Domani ──────────────────────────────────────────────────────────────────

/**
 * La testata della giornata con il suo orologio al minuto. Sta in un elemento a parte perche' il
 * battito del minuto ricomponga solo lei, non tutta la pagina.
 */
@Composable
private fun TodayHeroHost(sections: DashboardSections, onOpen: () -> Unit) {
  val nowState = rememberMinuteTicker()
  val moment by remember(sections.lessons, sections.timetable, sections.upcomingAll, sections.today, sections.calendar) {
    derivedStateOf {
      resolveTodayMoment(
        lessons = sections.lessons,
        now = nowState.value.toLocalTime(),
        today = sections.today,
        template = sections.timetable,
        upcomingItems = sections.upcomingAll,
        calendar = sections.calendar,
      )
    }
  }
  TodayHero(
    lessons = sections.lessons,
    toConfirm = sections.lessonsToConfirm,
    moment = moment,
    now = { nowState.value.toLocalTime() },
    onOpen = onOpen,
  )
}

/**
 * La cosa che conta adesso.
 *
 * In lezione, la lezione piena del colore della materia, col pallino vivo e la barra di quanto ne
 * e' passato. Fra un'ora e l'altra, la prossima. A giornata finita, domani: la prima ora e cosa c'e'
 * da portare. Solo in vacanza torna la fascia della sezione.
 */
@Composable
private fun TodayHero(
  lessons: List<Lesson>,
  toConfirm: Set<String>,
  moment: TodayMoment,
  now: () -> LocalTime,
  onOpen: () -> Unit,
) {
  when (moment) {
    is TodayMoment.Live -> {
      val target = liveProgress(lessons, moment, now())
      val animated by animateFloatAsState(targetValue = target, label = "live lesson progress")
      LessonMomentCard(
        caption = "Adesso".toConfirmLabel(lessons[moment.index].id in toConfirm),
        live = true,
        lesson = lessons[moment.index],
        trailing = if (moment.minutesLeft <= 1) "finisce ora" else "ancora ${moment.minutesLeft} min",
        progress = { animated },
        next = moment.next?.let(lessons::getOrNull),
        onOpen = onOpen,
      )
    }
    is TodayMoment.Next -> {
      val lesson = lessons[moment.index]
      LessonMomentCard(
        caption = "Prossima".toConfirmLabel(lesson.id in toConfirm),
        live = false,
        lesson = lesson,
        trailing = if (moment.minutesUntil < 60) {
          "fra ${moment.minutesUntil} min"
        } else {
          "alle ${lesson.minuteSpan()?.start?.clockLabel() ?: lesson.time}"
        },
        progress = null,
        next = null,
        onOpen = onOpen,
      )
    }
    is TodayMoment.Tomorrow -> TomorrowCard(tomorrow = moment, onOpen = onOpen)
    TodayMoment.Over, TodayMoment.Empty -> FeatureHero(
      identity = FeatureIdentity.Overview,
      eyebrow = if (moment == TodayMoment.Over) "Giornata finita" else "Oggi",
      value = if (moment == TodayMoment.Over) lessons.size.toString() else "Libero",
      label = when {
        moment == TodayMoment.Empty -> "nessuna lezione in vista"
        lessons.size == 1 -> "lezione oggi"
        else -> "lezioni oggi"
      },
      icon = FluidIcons.Today,
    )
  }
}

@Composable
private fun rememberLegibleVivid(colors: FluidVividColors): FluidVividColors =
  remember(colors) { legibleVividColors(colors) }

@Composable
private fun LessonMomentCard(
  caption: String,
  live: Boolean,
  lesson: Lesson,
  trailing: String,
  progress: (() -> Float)?,
  next: Lesson?,
  onOpen: () -> Unit,
) {
  val colors = rememberLegibleVivid(subjectPalette().vivid(lesson.subject))
  FluidVividCard(colors = colors, onClick = onOpen) {
    val content = LocalContentColor.current
    // Mai grigio su colore: il secondario e' il colore del testo quasi pieno, e la card e' gia'
    // stata portata dove anche lui fa 4,5:1 ([legibleVividColors]).
    val secondary = content.copy(alpha = VividSecondaryAlpha)
    Row(verticalAlignment = Alignment.CenterVertically) {
      if (live) {
        FluidLiveDot(color = content, contentDescription = "In corso")
        Spacer(Modifier.width(8.dp))
      }
      Text(
        text = caption.uppercase(),
        style = FluidTextStyles.uppercaseCaption,
        fontWeight = FontWeight.SemiBold,
        color = secondary,
        modifier = Modifier.weight(1f),
      )
      Text(text = trailing, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
    Spacer(Modifier.height(6.dp))
    Text(
      text = lesson.subject.asReadableSubject(),
      style = MaterialTheme.typography.headlineSmall,
      fontWeight = FontWeight.SemiBold,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text = listOfNotNull(
        lesson.toDashboardPresentation().timeRangeLabel,
        lesson.room?.takeIf(String::isNotBlank),
        lesson.teacher?.takeIf(String::isNotBlank),
      ).joinToString(" · "),
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = FontWeight.Medium,
      color = secondary,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
    if (progress != null) {
      Spacer(Modifier.height(12.dp))
      VividProgressBar(progress = progress, colors = colors)
    }
    if (next != null) {
      Spacer(Modifier.height(10.dp))
      Text(
        text = "Poi: ${next.subject.asReadableSubject()} · ${next.minuteSpan()?.start?.clockLabel() ?: next.time}",
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        color = secondary,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

/**
 * La barra dell'engine sopra la card vivida. La barra misura la sua pista e il riempimento sulla
 * palette della pagina; qui la "pagina" e' la card, quindi le si da' una palette in cui la superficie
 * e' il colore della card e il testo e' quello della card: pista e riempimento escono dal colore
 * del testo, che sulla card si legge per costruzione.
 */
@Composable
private fun VividProgressBar(progress: () -> Float, colors: FluidVividColors) {
  val scheme = MaterialTheme.colorScheme
  val cardScheme = remember(scheme, colors) {
    scheme.copy(
      surface = colors.start,
      surfaceContainerLow = colors.end,
      surfaceContainerHigh = lerp(colors.start, colors.end, 0.5f),
      onSurface = colors.content,
    )
  }
  CompositionLocalProvider(LocalFluidCanvasIsGlass provides false) {
    MaterialTheme(colorScheme = cardScheme) {
      FluidProgressBar(progress = progress, color = colors.content, height = 6.dp)
    }
  }
}

@Composable
private fun TomorrowCard(tomorrow: TodayMoment.Tomorrow, onOpen: () -> Unit) {
  val base = tomorrow.firstSubject?.let { subjectPalette().vivid(it) } ?: accentVividColors()
  val colors = rememberLegibleVivid(base)
  FluidVividCard(colors = colors, onClick = onOpen) {
    val secondary = LocalContentColor.current.copy(alpha = VividSecondaryAlpha)
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(
        text = tomorrowCaption(tomorrow).uppercase(),
        style = FluidTextStyles.uppercaseCaption,
        fontWeight = FontWeight.SemiBold,
        color = secondary,
        modifier = Modifier.weight(1f),
      )
      if (tomorrow.lessonCount > 0) {
        Text(
          text = if (tomorrow.lessonCount == 1) "1 ora" else "${tomorrow.lessonCount} ore",
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
        )
      }
    }
    Spacer(Modifier.height(6.dp))
    Text(
      text = tomorrow.firstSubject?.asReadableSubject() ?: "Impegni in agenda",
      style = MaterialTheme.typography.headlineSmall,
      fontWeight = FontWeight.SemiBold,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
    tomorrow.firstStart?.let { start ->
      Text(
        text = "Prima ora · ${start.clockLabel()}",
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
        color = secondary,
      )
    }
    tomorrowAgendaSummary(tomorrow)?.let { summary ->
      Spacer(Modifier.height(10.dp))
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FluidIcon(FluidIcons.Event, contentDescription = null, size = 16.dp)
        Text(text = summary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
      }
    }
  }
}

// ─── Orario di oggi: mini-timeline ───────────────────────────────────────────────────────────────

@Composable
private fun TodayTimeline(lessons: List<Lesson>, toConfirm: Set<String>, onOpen: () -> Unit, modifier: Modifier = Modifier) {
  val nowState = rememberMinuteTicker()
  val standard = remember(lessons) { lessons.standardDurationMinutes() }
  val now = nowState.value.toLocalTime()
  FluidGlassGroup(lessons, modifier = modifier) { lesson ->
    TimelineLessonRow(
      lesson = lesson,
      presentation = remember(lesson, standard) { lesson.toDashboardPresentation(standard) },
      state = lessonTimelineState(lesson, now),
      toConfirm = lesson.id in toConfirm,
      onClick = onOpen,
    )
  }
}

/**
 * Una lezione in una riga: l'ora, la tacca del colore della materia, la materia e l'argomento se
 * c'e'. Le lezioni concluse si attenuano (in onSurfaceVariant, che resta leggibile), quella in
 * corso ha il pallino vivo, una firmata un segno di spunta. Niente durata se e' quella di sempre.
 */
@Composable
private fun TimelineLessonRow(
  lesson: Lesson,
  presentation: DashboardLessonPresentation,
  state: LessonTimelineState,
  toConfirm: Boolean,
  onClick: () -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val past = state == LessonTimelineState.Past
  val live = state == LessonTimelineState.Live
  val textColor = if (past) scheme.onSurfaceVariant else scheme.onSurface
  val mark = subjectPalette().mark(lesson.subject).let { if (past) it.copy(alpha = 0.4f) else it }
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .height(IntrinsicSize.Min)
      .fluidPressable(onClick = onClick, role = Role.Button)
      .then(if (live) Modifier.background(scheme.primary.copy(alpha = 0.08f)) else Modifier)
      .padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = presentation.startLabel,
      style = MaterialTheme.typography.labelLarge,
      fontWeight = if (live) FontWeight.Bold else FontWeight.Medium,
      color = if (live) scheme.primary else textColor,
      modifier = Modifier.widthIn(min = 44.dp),
    )
    Spacer(Modifier.width(8.dp))
    Box(
      modifier = Modifier
        .width(4.dp)
        .fillMaxHeight()
        .heightIn(min = 24.dp)
        .clip(FluidCapsuleShape)
        .background(mark),
    )
    Spacer(Modifier.width(12.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = lesson.subject.asReadableSubject(),
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = if (live) FontWeight.SemiBold else FontWeight.Normal,
        color = textColor,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      val detail = listOfNotNull(
        "Da confermare".takeIf { toConfirm },
        presentation.subtitle.takeIf(String::isNotBlank),
        presentation.durationLabel,
      ).joinToString(" · ")
      if (detail.isNotBlank()) {
        Text(
          text = detail,
          style = MaterialTheme.typography.bodySmall,
          color = scheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
    when {
      live -> {
        Spacer(Modifier.width(8.dp))
        FluidLiveDot(color = scheme.primary, contentDescription = "In corso")
      }
      presentation.signed -> {
        Spacer(Modifier.width(8.dp))
        FluidIcon(FluidIcons.Check, contentDescription = "Firmata", tint = scheme.onSurfaceVariant, size = 16.dp)
      }
    }
  }
}

// ─── Ultimi voti ─────────────────────────────────────────────────────────────────────────────────

/** "Scritto/Grafico" -> "Scritto": il tipo corto, quello che si dice. */
internal fun shortGradeType(type: String): String =
  type.substringBefore("/").trim().replaceFirstChar { it.titlecase(ItalianLocale) }.ifBlank { "Voto" }

/**
 * Un voto in una riga a tutta larghezza: la materia intera a sinistra, il voto colorato a destra.
 * Al posto del pager a una carta (telefono) e delle tessere strette che spezzavano i nomi (tablet).
 */
@Composable
private fun RecentGradeRow(grade: Grade, unseen: Boolean, today: LocalDate, onOpen: (Grade, Rect?) -> Unit) {
  var bounds by remember { mutableStateOf<Rect?>(null) }
  val newLabel: (@Composable () -> Unit)? = if (unseen) {
    { FluidStatusBadge("NUOVO", tone = FluidTone.Primary) }
  } else {
    null
  }
  FluidListRow(
    title = grade.subject.asReadableSubject(),
    subtitle = "${shortGradeType(grade.type)} · ${nearDayLabel(grade.date, today)}",
    modifier = Modifier.fluidExpandOrigin { bounds = it },
    titleMaxLines = 2,
    subtitleMaxLines = 1,
    leading = { SubjectRowIcon(grade.subject) },
    badge = { GradePill(value = grade.valueLabel, numericValue = grade.numericValue) },
    labels = newLabel,
    onClick = { onOpen(grade, bounds) },
    disclosure = false,
    animatePress = true,
  )
}

// ─── In arrivo / Bacheca ─────────────────────────────────────────────────────────────────────────

private val DashboardSectionHeaderHeight = 48.dp

/**
 * Il genere dell'impegno: che venga dall'agenda lo dice gia' la sezione, che sia una verifica e non
 * un compito no — ed e' la prima cosa che si vuole sapere.
 */
private fun AgendaCategory.upcomingBadge(): Pair<String, FluidTone> = when (this) {
  AgendaCategory.ASSESSMENT -> "VERIFICA" to FluidTone.Danger
  AgendaCategory.HOMEWORK -> "COMPITO" to FluidTone.Warning
  AgendaCategory.LESSON -> "LEZIONE" to FluidTone.Neutral
  AgendaCategory.EVENT, AgendaCategory.CUSTOM -> "EVENTO" to FluidTone.Success
}

@Composable
private fun UpcomingRow(row: UpcomingRowPresentation, onClick: () -> Unit) {
  val item = row.item
  val (badgeLabel, badgeTone) = item.category.upcomingBadge()
  // Come in agenda: le parole cambiate dall'ultima versione restano evidenziate.
  val highlight = changeHighlight()
  val title = remember(item, highlight) {
    item.latestTitleDiff()?.let { annotatedChange(it, highlight, showRemoved = false) } ?: AnnotatedString(item.title)
  }
  FluidListRow(
    title = title,
    titleMaxLines = 2,
    subtitle = item.subtitle,
    subtitleMaxLines = 1,
    eyebrow = row.eyebrow,
    tone = badgeTone,
    leading = { FluidIcon(FluidIcons.Event, contentDescription = null) },
    onClick = onClick,
    labels = { FluidStatusBadge(badgeLabel, tone = badgeTone) },
    animatePress = true,
  )
}

private fun Communication.actionBadge(): String = when (primaryAction()) {
  CommunicationAction.File -> "FILE"
  CommunicationAction.Reply -> "RISPONDI"
  CommunicationAction.Join -> "ADESIONE"
  CommunicationAction.Ack -> "FIRMA"
  null -> "NUOVA"
}

@Composable
private fun UnreadCommunicationRow(communication: Communication, today: LocalDate, onClick: () -> Unit) {
  FluidListRow(
    title = communication.title,
    titleMaxLines = 2,
    subtitle = communication.sender,
    subtitleMaxLines = 1,
    eyebrow = nearDayLabel(communication.date, today),
    tone = FluidTone.Warning,
    leading = { FluidIcon(FluidIcons.Campaign, contentDescription = null) },
    onClick = onClick,
    labels = { FluidStatusBadge(communication.actionBadge(), tone = FluidTone.Warning) },
    animatePress = true,
  )
}

// ─── Tablet ──────────────────────────────────────────────────────────────────────────────────────

/**
 * La home di un tablet.
 *
 * A sinistra la giornata: adesso (o domani), cosa c'e' da fare, come vado e l'orario di oggi. A
 * destra quello che aspetta: i voti in righe a tutta larghezza — la materia intera, il voto a
 * destra — e poi in arrivo e bacheca, affiancate quando c'e' posto.
 */
@Composable
private fun DashboardTabletPanes(
  sections: DashboardSections,
  columns: Int,
  contentWidth: Dp,
  listState: LazyListState,
  stickyTop: Dp,
  onOpenGrade: (Grade, Rect?) -> Unit,
  onOpen: (DashboardTarget) -> Unit,
) {
  val fontScale = LocalDensity.current.fontScale
  val spacing = FluidColumnsDefaults.Spacing
  val rightWidth = if (contentWidth.isSpecified) (contentWidth - spacing) * (columns - 1) / columns else 0.dp
  // Le altezze delle due colonne: la piu' corta resta in vista mentre la lunga scorre (vedi [stickyColumnShift]).
  val leftHeight = remember { mutableIntStateOf(0) }
  val rightHeight = remember { mutableIntStateOf(0) }
  val stickyTopPx = with(LocalDensity.current) { stickyTop.toPx() }

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(spacing),
  ) {
    // TalkBack legge una colonna intera e poi l'altra: senza gruppi l'ordine seguirebbe la posizione sullo schermo, e
    // la colonna corta, spostata mentre la lunga scorre, si mescolerebbe all'altra.
    Column(
      modifier = Modifier
        .weight(1f)
        .semantics { isTraversalGroup = true; traversalIndex = 0f }
        .onSizeChanged { leftHeight.intValue = it.height }
        .dashboardStickyColumn(listState, leftHeight, rightHeight, stickyTopPx),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      TodayHeroHost(sections = sections, onOpen = { onOpen(DashboardTarget.Lessons) })
      if (sections.todos.isNotEmpty()) {
        DashboardSection(title = "Da fare") {
          FluidGlassGroup(sections.todos) { todo -> TodoRow(todo) { onOpen(todo.target) } }
        }
      }
      DashboardKpiBento(kpis = sections.kpis, onOpen = onOpen)
      if (sections.lessons.isNotEmpty()) {
        DashboardSection(
          title = "Orario di oggi",
          actionLabel = "Orario",
          onAction = { onOpen(DashboardTarget.Lessons) },
        ) {
          TodayTimeline(
            lessons = sections.lessons,
            toConfirm = sections.lessonsToConfirm,
            onOpen = { onOpen(DashboardTarget.Lessons) },
          )
        }
      }
    }

    Column(
      modifier = Modifier
        .weight((columns - 1).toFloat())
        .semantics { isTraversalGroup = true; traversalIndex = 1f }
        .onSizeChanged { rightHeight.intValue = it.height }
        .dashboardStickyColumn(listState, rightHeight, leftHeight, stickyTopPx),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      DashboardSection(
        title = "Ultimi voti",
        actionLabel = "Tutti",
        onAction = { onOpen(DashboardTarget.Grades) },
      ) {
        if (sections.recentGrades.isEmpty()) {
          DashboardQuietLine("Nessun voto ancora", FluidIcons.School)
        } else {
          FluidGlassGroup(sections.recentGrades) { grade ->
            RecentGradeRow(
              grade = grade,
              unseen = grade.id in sections.unseenGradeIds,
              today = sections.today,
              onOpen = onOpenGrade,
            )
          }
        }
      }

      val upcoming: @Composable (Modifier) -> Unit = { modifier ->
        if (sections.upcoming.isEmpty()) {
          Box(modifier) {
            DashboardQuietLine("Nessun impegno in arrivo", FluidIcons.Event) { onOpen(DashboardTarget.Agenda) }
          }
        } else {
          DashboardSection(
            title = "In arrivo",
            modifier = modifier,
            actionLabel = "Agenda",
            onAction = { onOpen(DashboardTarget.Agenda) },
          ) {
            FluidGlassGroup(sections.upcoming) { row ->
              UpcomingRow(row) { onOpen(DashboardTarget.AgendaEntry(row.item)) }
            }
          }
        }
      }
      val board: @Composable (Modifier) -> Unit = { modifier ->
        if (sections.unreadCommunications.isEmpty()) {
          Box(modifier) {
            DashboardQuietLine("Bacheca in ordine", FluidIcons.CheckCircle) { onOpen(DashboardTarget.Communications) }
          }
        } else {
          DashboardSection(
            title = "Bacheca",
            modifier = modifier,
            detail = unreadLabel(sections.unreadCount),
            actionLabel = "Tutte",
            onAction = { onOpen(DashboardTarget.Communications) },
          ) {
            FluidGlassGroup(sections.unreadCommunications) { communication ->
              UnreadCommunicationRow(communication, sections.today) {
                onOpen(DashboardTarget.CommunicationEntry(communication))
              }
            }
          }
        }
      }
      val sideBySide = sections.upcoming.isNotEmpty() && sections.unreadCommunications.isNotEmpty() &&
        fluidContentColumns(rightWidth, FluidColumnsDefaults.MinColumn * fontScale, spacing, 2) >= 2
      if (sideBySide) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
          upcoming(Modifier.weight(1f))
          board(Modifier.weight(1f))
        }
      } else {
        upcoming(Modifier)
        board(Modifier)
      }
    }
  }
}

/** La chiave dell'elemento che tiene le due colonne del tablet: la colonna corta ci cerca la sua posizione. */
private const val DashboardTabletKey = "dashboard:tablet"

/**
 * Sposta in giu' questa colonna, se e' la piu' corta delle due, quanto serve perche' a fine scorrimento non finisca
 * sotto la barra in alto ([stickyColumnShift]). Letto in disegno dalla posizione della lista: niente ricomposizioni
 * mentre si scorre, e lo spostamento e' quello dello stesso fotogramma. Lo spostamento di un `graphicsLayer` vale
 * anche per il tocco e per TalkBack.
 */
private fun Modifier.dashboardStickyColumn(
  listState: LazyListState,
  ownHeight: IntState,
  otherHeight: IntState,
  stickyTopPx: Float,
): Modifier = graphicsLayer {
  val own = ownHeight.intValue
  val other = otherHeight.intValue
  translationY = if (own <= 0 || own >= other) {
    0f
  } else {
    val info = listState.layoutInfo
    val item = info.visibleItemsInfo.firstOrNull { it.key == DashboardTabletKey }
    if (item == null) {
      0f
    } else {
      stickyColumnShift(
        columnTop = item.offset.toFloat(),
        columnHeight = own.toFloat(),
        rowHeight = other.toFloat(),
        bandTop = stickyTopPx,
        bandBottom = (info.viewportEndOffset - info.afterContentPadding).toFloat(),
      )
    }
  }
}
