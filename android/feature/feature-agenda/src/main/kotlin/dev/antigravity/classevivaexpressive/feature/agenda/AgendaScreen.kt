package dev.antigravity.classevivaexpressive.feature.agenda

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.DetailScreen
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ChangeTimeline
import dev.antigravity.classevivaexpressive.core.designsystem.theme.AriaPublishedPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.GradePill
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAriaOpener
import dev.antigravity.classevivaexpressive.core.designsystem.theme.MorphActionRow
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PeriodNavigator
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PublishAriaPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalFluidConfirmationState
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SubjectBlock
import dev.antigravity.classevivaexpressive.core.designsystem.theme.TimeGridDay
import dev.antigravity.classevivaexpressive.core.designsystem.theme.TimeGridEvent
import dev.antigravity.classevivaexpressive.core.designsystem.theme.TimeGridLayer
import dev.antigravity.classevivaexpressive.core.designsystem.theme.WeekTimeGrid
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.designsystem.theme.annotatedChange
import dev.antigravity.classevivaexpressive.core.designsystem.theme.asReadableSubject
import dev.antigravity.classevivaexpressive.core.designsystem.theme.changeHighlight
import dev.antigravity.classevivaexpressive.core.designsystem.theme.changeMetaLabel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.dangerVividColors
import dev.antigravity.classevivaexpressive.core.designsystem.theme.lastSyncLabel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.noticeMessage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.rememberMinuteTicker
import dev.antigravity.classevivaexpressive.core.designsystem.theme.rememberTimeGridMinuteHeight
import dev.antigravity.classevivaexpressive.core.designsystem.theme.stuckSectionNote
import dev.antigravity.classevivaexpressive.core.designsystem.theme.timeGridRange
import dev.antigravity.classevivaexpressive.core.designsystem.theme.toFluid
import dev.antigravity.classevivaexpressive.core.designsystem.theme.weekLabel
import dev.antigravity.classevivaexpressive.core.domain.change.ChangeEntry
import dev.antigravity.classevivaexpressive.core.domain.change.agendaChangeTimeline
import dev.antigravity.classevivaexpressive.core.domain.change.latestTitleDiff
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItemVersion
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaRepository
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaViewMode
import dev.antigravity.classevivaexpressive.core.domain.model.CustomEvent
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolCalendar
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectKeys
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.ViewPreferencesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.latestSyncStatus
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidCalendar
import dev.antigravity.fluidengine.ui.fluid.FluidCalendarMark
import dev.antigravity.fluidengine.ui.fluid.FluidCalendarMarks
import dev.antigravity.fluidengine.ui.fluid.FluidDateCapsule
import dev.antigravity.fluidengine.ui.fluid.FluidDateSelection
import dev.antigravity.fluidengine.ui.fluid.FluidFilter
import dev.antigravity.fluidengine.ui.fluid.FluidFilterChips
import dev.antigravity.fluidengine.ui.fluid.FluidFilterMode
import dev.antigravity.fluidengine.ui.fluid.FluidFilterSelection
import dev.antigravity.fluidengine.ui.fluid.FluidColumnsDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationPreset
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidDetailContent
import dev.antigravity.fluidengine.ui.fluid.FluidFullScreenConfirmation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassTabs
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidInputErrorPill
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailSizes
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSelect
import dev.antigravity.fluidengine.ui.fluid.FluidSelectOption
import dev.antigravity.fluidengine.ui.fluid.FluidSweepOrigin
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import dev.antigravity.fluidengine.ui.fluid.FluidTimeWheel
import dev.antigravity.fluidengine.ui.fluid.FluidVividCard
import dev.antigravity.fluidengine.ui.fluid.FluidVividColors
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSweepController
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.FluidDropletActionButton
import dev.antigravity.fluidengine.ui.fluid.fluidExpandOrigin
import dev.antigravity.fluidengine.ui.fluid.fluidGlassGroups
import dev.antigravity.fluidengine.ui.fluid.fluidRowPressable
import dev.antigravity.fluidengine.ui.fluid.fluidSweepOrigin
import dev.antigravity.fluidengine.ui.fluid.icons.Add
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.CalendarMonth
import dev.antigravity.fluidengine.ui.fluid.icons.Checklist
import dev.antigravity.fluidengine.ui.fluid.icons.Delete
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.ChevronRight
import dev.antigravity.fluidengine.ui.fluid.icons.EditCalendar
import dev.antigravity.fluidengine.ui.fluid.icons.ExpandLess
import dev.antigravity.fluidengine.ui.fluid.icons.ExpandMore
import dev.antigravity.fluidengine.ui.fluid.icons.Event
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.MenuBook
import dev.antigravity.fluidengine.ui.fluid.icons.PriorityHigh
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.Save
import dev.antigravity.fluidengine.ui.fluid.icons.Schedule
import dev.antigravity.fluidengine.ui.fluid.icons.School
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.fluid.rememberCurrentDate
import dev.antigravity.fluidengine.ui.fluid.rememberFluidToolbarTransitionSource
import dev.antigravity.fluidengine.ui.fluid.rememberFluidCalendarState
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidButtonRole
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPriority
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarScope
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidSyncNotice
import dev.antigravity.fluidengine.ui.theme.FluidToneTile
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private val italianLocale: Locale = Locale.forLanguageTag("it-IT")
private val monthOnlyFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM", italianLocale)
private val eventDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", italianLocale)
private val createdAtFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", italianLocale)

/**
 * Facts the docked bar cycles through on the agenda. The month is first because it is the one thing
 * a scrolled agenda stops telling you, and the one you most need to know while you are in it.
 */
/** How far ahead the bar is willing to call something "in arrivo". */
private const val AgendaLookaheadDays = 7L

/**
 * What the docked bar says about this screen once the title has left it.
 *
 * The week ahead, split into the two things that are asked about separately. The whole month's
 * count and the current month's name both used to take a turn here; the month is already the
 * heading of the calendar directly below, and a total across a month answers no question anyone has
 * while looking at a bar.
 */
internal fun buildAgendaFacets(
  items: List<AgendaItem>,
  today: LocalDate,
): List<String> = buildList {
  val from = today.toString()
  val until = today.plusDays(AgendaLookaheadDays).toString()
  val window = items.filter { it.date in from..until }
  val assessments = window.count { it.category == AgendaCategory.ASSESSMENT }
  if (assessments > 0) {
    add(if (assessments == 1) "1 verifica" else "$assessments verifiche")
  }
  val tomorrow = today.plusDays(1).toString()
  val dueTomorrow = items.count { it.date == tomorrow && it.category == AgendaCategory.HOMEWORK }
  if (dueTomorrow > 0) {
    add(if (dueTomorrow == 1) "1 compito domani" else "$dueTomorrow compiti domani")
  }
  val rest = window.size - assessments
  if (rest > 0) add(if (rest == 1) "1 impegno" else "$rest impegni")
}

/** La prossima verifica in arrivo, con quanto manca. */
internal data class UpcomingAssessment(
  val id: String,
  val title: String,
  val subject: String?,
  val date: LocalDate,
  val daysAway: Long,
)

/**
 * La prossima verifica dentro la finestra che la barra gia' conta, o niente.
 *
 * Guarda i prossimi giorni e non il giorno selezionato di proposito. Il giorno selezionato la
 * pagina lo racconta gia' due volte — la fascia in cima ne da' il conteggio e la lista sotto ne
 * mostra il contenuto — mentre quello che la pagina non dice e' quando arriva la prossima verifica,
 * ovunque sia. E una superficie satura agganciata alla selezione lampeggerebbe dentro e fuori a
 * ogni tocco sul calendario, che e' il modo di rendere invisibile un colore.
 *
 * Stessa costante e stessa finestra di [buildAgendaFacets]: due modi di dire la stessa cosa, non
 * due verita' diverse.
 */
internal fun upcomingAssessment(
  items: List<AgendaItem>,
  today: LocalDate,
  lookaheadDays: Long = AgendaLookaheadDays,
): UpcomingAssessment? {
  val from = today.toString()
  val until = today.plusDays(lookaheadDays).toString()
  return items
    .asSequence()
    .filter { it.category == AgendaCategory.ASSESSMENT && it.date in from..until }
    .mapNotNull { item ->
      val date = runCatching { LocalDate.parse(item.date) }.getOrNull() ?: return@mapNotNull null
      UpcomingAssessment(
        id = item.id,
        title = item.title,
        subject = item.subject,
        date = date,
        daysAway = java.time.temporal.ChronoUnit.DAYS.between(today, date),
      )
    }
    .minByOrNull { it.date }
}

/** "oggi", "domani", "fra 3 giorni": il tempo che manca detto come lo direbbe una persona. */
internal fun upcomingAssessmentWhen(daysAway: Long): String = when {
  daysAway <= 0L -> "oggi"
  daysAway == 1L -> "domani"
  else -> "fra $daysAway giorni"
}

internal fun agendaMonthLabel(date: LocalDate): String =
  monthOnlyFormatter.format(date).replaceFirstChar { it.titlecase(italianLocale) }

data class AgendaUiState(
  val items: List<AgendaItem> = emptyList(),
  val customEvents: List<CustomEvent> = emptyList(),
  val isRefreshing: Boolean = false,
  val syncStatus: SyncStatus = SyncStatus(),
  /** L'ultima vista scelta, ricordata fra un'apertura e l'altra. Si mostra solo se c'e' posto. */
  val weekMode: Boolean = false,
)

@HiltViewModel
class AgendaViewModel @Inject constructor(
  private val agendaRepository: AgendaRepository,
  private val dashboardRepository: DashboardRepository,
  private val viewPreferences: ViewPreferencesRepository,
  lessonsRepository: LessonsRepository,
  gradesRepository: GradesRepository,
) : ViewModel() {
  private val isRefreshing = MutableStateFlow(false)
  private val eventSave = MutableStateFlow<FluidActionState>(FluidActionState.Idle)
  internal val eventSaveState = eventSave.asStateFlow()

  val state = combine(
    agendaRepository.observeAgenda(),
    agendaRepository.observeCustomEvents(),
    isRefreshing,
    dashboardRepository.observeDashboard(),
    viewPreferences.observeAgendaViewMode(),
  ) { items, customEvents, refreshing, dashboard, viewMode ->
    AgendaUiState(
      items = items,
      customEvents = customEvents,
      isRefreshing = refreshing,
      syncStatus = dashboard.syncStatus,
      weekMode = viewMode == AgendaViewMode.WEEK,
    )
  }.stateIn(
    viewModelScope,
    SharingStarted.WhileSubscribed(5_000),
    AgendaUiState(syncStatus = dashboardRepository.latestSyncStatus()),
  )

  /**
   * L'orario della settimana, sotto gli impegni nella vista Settimana. Raccolto solo dalla
   * settimana: il mese e il dettaglio di un impegno non lo pagano.
   */
  val timetable: StateFlow<TimetableTemplate> = lessonsRepository.observeTimetableTemplate()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TimetableTemplate())

  /** I giorni di chiusura, gli stessi della Home: li' l'orario della settimana non si disegna. */
  internal val schoolCalendar: StateFlow<SchoolCalendar> = lessonsRepository.observeSchoolCalendar()
    .catch { emit(SchoolCalendar()) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SchoolCalendar())

  /**
   * Le lezioni con il loro argomento e i voti, per il riquadro «Ripassa» di una verifica. Raccolte
   * solo dal dettaglio di una verifica: la lista e il calendario non le pagano.
   */
  internal val reviewSources: StateFlow<AgendaReviewSources> = combine(
    lessonsRepository.observeLessons(),
    gradesRepository.observeGrades(),
  ) { lessons, grades -> AgendaReviewSources(lessons, grades) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AgendaReviewSources())

  internal val stuckSince: StateFlow<Long?> = agendaRepository.observeAgendaStuckSince()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

  fun setWeekMode(week: Boolean) {
    viewModelScope.launch {
      viewPreferences.setAgendaViewMode(if (week) AgendaViewMode.WEEK else AgendaViewMode.MONTH)
    }
  }

  init {
    requestRefresh(force = false, showIndicator = false)
  }

  fun refresh() {
    requestRefresh(force = true, showIndicator = true)
  }

  fun addCustomEvent(
    title: String,
    description: String,
    subject: String,
    date: String,
    time: String?,
  ) {
    viewModelScope.launch {
      persistCustomEvent(title, description, subject, date, time, AgendaCategory.CUSTOM)
    }
  }

  /**
   * Salva il modulo dell'evento. Con [editing] riscrive quell'evento personale tenendone l'id e la
   * data di creazione; senza, ne crea uno nuovo.
   */
  internal fun saveCustomEvent(
    title: String,
    description: String,
    subject: String,
    date: String,
    time: String?,
    category: AgendaCategory,
    editing: CustomEvent? = null,
  ) {
    val previous = eventSave.value
    if (previous is FluidActionState.Working || previous == FluidActionState.Succeeded) return
    if (!eventSave.compareAndSet(previous, FluidActionState.Working())) return
    viewModelScope.launch {
      try {
        if (editing != null) {
          agendaRepository.updateCustomEvent(
            editing.copy(
              title = title.trim(),
              description = description.trim(),
              subject = subject.trim(),
              date = date.trim(),
              time = time?.trim().takeUnless { it.isNullOrBlank() },
              category = category,
            ),
          )
        } else {
          persistCustomEvent(title, description, subject, date, time, category)
        }
        eventSave.value = FluidActionState.Succeeded
      } catch (cancelled: CancellationException) {
        eventSave.value = FluidActionState.Idle
        throw cancelled
      } catch (_: Exception) {
        eventSave.value = FluidActionState.Failed
      }
    }
  }

  internal fun clearEventSaveFailure() {
    eventSave.compareAndSet(FluidActionState.Failed, FluidActionState.Idle)
  }

  internal fun resetEventSaveState() {
    val current = eventSave.value
    if (current !is FluidActionState.Working) {
      eventSave.compareAndSet(current, FluidActionState.Idle)
    }
  }

  internal fun dismissEventSaved() {
    eventSave.compareAndSet(FluidActionState.Succeeded, FluidActionState.Idle)
  }

  private suspend fun persistCustomEvent(
    title: String,
    description: String,
    subject: String,
    date: String,
    time: String?,
    category: AgendaCategory,
  ) {
    agendaRepository.addCustomEvent(
      CustomEvent(
        id = "custom-${UUID.randomUUID()}",
        title = title.trim(),
        description = description.trim(),
        subject = subject.trim(),
        date = date.trim(),
        time = time?.trim().takeUnless { it.isNullOrBlank() },
        category = category,
        createdAt = LocalDateTime.now().toString().take(16),
      ),
    )
  }

  /** Riscrive un evento personale gia' salvato. */
  fun updateCustomEvent(event: CustomEvent) {
    viewModelScope.launch {
      agendaRepository.updateCustomEvent(event)
    }
  }

  /** Toglie un evento personale. Gli impegni del registro non passano da qui: non sono nostri. */
  fun deleteCustomEvent(id: String) {
    viewModelScope.launch {
      agendaRepository.removeCustomEvent(id)
    }
  }

  fun setCategory(itemId: String, category: AgendaCategory) {
    viewModelScope.launch {
      agendaRepository.setCategoryOverride(itemId, category)
    }
  }

  private fun requestRefresh(force: Boolean, showIndicator: Boolean) {
    viewModelScope.launch {
      if (showIndicator) {
        isRefreshing.value = true
      }
      agendaRepository.refreshAgenda(force = force)
      isRefreshing.value = false
    }
  }
}

@Composable
fun AgendaRoute(
  initialAgendaId: String? = null,
  initialDate: String? = null,
  onOpenEntry: ((String) -> Unit)? = null,
  modifier: Modifier = Modifier,
  viewModel: AgendaViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val stuckSince by viewModel.stuckSince.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  val scope = rememberCoroutineScope()
  var showDialog by rememberSaveable { mutableStateOf(false) }
  val saveState by viewModel.eventSaveState.collectAsStateWithLifecycle()
  var saveOrigin by remember { mutableStateOf<FluidSweepOrigin?>(null) }
  val sweepController = LocalFluidSweepController.current
  val rootConfirmation = LocalFluidConfirmationState.current
  val saveButtonKey = remember { Any() }
  val modalHost = LocalFluidGlassModalHostState.current
  var selectedEntry by remember { mutableStateOf<AgendaEntry?>(null) }
  var upcomingSelectedId by rememberSaveable { mutableStateOf<String?>(null) }
  var categoryEntry by remember { mutableStateOf<AgendaEntry?>(null) }
  // L'evento personale che il modulo sta modificando; null quando il modulo ne crea uno nuovo.
  var editingEventId by rememberSaveable { mutableStateOf<String?>(null) }
  var deletingEvent by remember { mutableStateOf<CustomEvent?>(null) }
  var detailOrigin by remember { mutableStateOf<Rect?>(null) }
  val addSource = rememberFluidToolbarTransitionSource(AgendaAddActionId)
  val initialDateValue = remember(initialDate) {
    initialDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
  }
  var selectedDateText by rememberSaveable(initialDateValue) { mutableStateOf(initialDateValue.toString()) }
  var consumedInitialDate by rememberSaveable { mutableStateOf<String?>(null) }
  var consumedInitialAgendaId by rememberSaveable { mutableStateOf<String?>(null) }
  // La vista scelta in questa visita; null finche' non se ne sceglie una (vale quella ricordata).
  var chosenViewName by rememberSaveable { mutableStateOf<String?>(null) }
  var filterName by rememberSaveable { mutableStateOf(AgendaFilter.All.name) }
  // Quante volte si e' chiesto al calendario di raggiungere il giorno scelto da fuori («Oggi», una data
  // arrivata con la navigazione, la prossima verifica). Un tocco nel calendario non conta: li' il
  // calendario e' gia' sul giorno, e riportarlo indietro farebbe saltare la striscia sfogliata.
  var calendarJump by rememberSaveable { mutableStateOf(0) }
  val filter = remember(filterName) { AgendaFilter.valueOf(filterName) }

  val selectedDate = remember(selectedDateText) { LocalDate.parse(selectedDateText) }
  val entries = remember(state.items, state.customEvents) { state.toAgendaEntries() }
  // Gli eventi personali stanno nell'agenda con lo stesso id: e' cosi' che una riga sa di essere
  // modificabile.
  val customEventsById = remember(state.customEvents) { state.customEvents.associateBy { it.id } }
  val editingEvent = editingEventId?.let(customEventsById::get)
  val startEditing: (CustomEvent) -> Unit = { event ->
    viewModel.resetEventSaveState()
    selectedEntry = null
    editingEventId = event.id
    showDialog = true
  }
  val askDelete: (CustomEvent) -> Unit = { event -> deletingEvent = event }
  // Un evento scritto da te si cambia per intero dal modulo; uno del registro cambia solo tipo.
  val changeCategory: (AgendaEntry) -> Unit = { entry ->
    val customEvent = customEventsById[entry.id]
    if (customEvent != null) {
      startEditing(customEvent)
    } else {
      selectedEntry = null
      categoryEntry = entry
    }
  }
  val subjects = remember(entries) { agendaSubjects(entries.mapNotNull { it.subject }) }

  // I filtri valgono ovunque: nel flusso, nei segni del calendario, nel giorno e nella settimana.
  val visibleEntries = remember(entries, filter) { entries.filter { filter.matches(it.category) } }
  val entriesByDate = remember(visibleEntries) {
    visibleEntries.mapNotNull { entry -> entry.date?.let { it to entry } }
      .groupBy({ it.first }, { it.second })
  }
  val weekDays = remember(selectedDate) {
    val monday = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    (0L..6L).map(monday::plusDays)
  }
  val selectedDayEntries = remember(entriesByDate, selectedDate) { entriesByDate[selectedDate].orEmpty() }

  LaunchedEffect(saveState, rootConfirmation) {
    if (saveState == FluidActionState.Succeeded) {
      showDialog = false
      if (rootConfirmation != null) {
        rootConfirmation.show(
          title = "Evento salvato",
          preset = FluidConfirmationPreset.Saved,
          sweepOrigin = saveOrigin,
        )
        viewModel.dismissEventSaved()
      }
    }
  }

  LaunchedEffect(initialAgendaId, initialDate, entries) {
    initialAgendaDateToSelect(initialDate, consumedInitialDate)?.let { date ->
      consumedInitialDate = initialDate
      selectedDateText = date.toString()
      calendarJump++
      // Chi arriva con una data cerca quel giorno: il calendario, non il flusso.
      chosenViewName = AgendaView.Calendar.name
    }
    if (initialAgendaRequestToOpen(initialAgendaId, consumedInitialAgendaId, state.items) != null) {
      entries.firstOrNull { it.id == initialAgendaId }?.let { entry ->
        consumedInitialAgendaId = initialAgendaId
        entry.date?.let {
          selectedDateText = it.toString()
          calendarJump++
        }
        selectedEntry = entry
      }
    }
  }

  val today = rememberCurrentDate()
  val goToToday: () -> Unit = {
    selectedDateText = today.toString()
    calendarJump++
  }
  val titleFacets = remember(state.items, today) { buildAgendaFacets(state.items, today) }
  val nextAssessment = remember(state.items, today) { upcomingAssessment(state.items, today) }
  val assessmentCount = remember(entries, today) {
    upcomingAssessmentCount(entries, today, { it.date }, { it.category })
  }
  val upcomingGroups = remember(entries, today, filter) {
    upcomingAgendaGroups(entries, today, { it.date }, { it.category }, { it.time }, filter)
  }
  val activeUpcomingEntry = remember(upcomingSelectedId, upcomingGroups) {
    resolveUpcomingDetailEntry(upcomingSelectedId, upcomingGroups) { it.id }
  }

  // L'inchiostro dei compiti viene dalla piastrella dell'engine (il suo arancio non e' nel tema):
  // un colore solo per genere in ogni punto della pagina, righe, segni e settimana.
  var homeworkInk by remember { mutableStateOf<Color?>(null) }
  val inks = agendaCategoryInks(homeworkInk)

  // Un impegno toccato: su un pannello solo si apre la sua pagina quando l'app la offre, accanto al
  // calendario invece come pop-up dalla riga — la pagina, larga quanto il tablet, avrebbe coperto il
  // calendario da cui lo si era scelto.
  val openEntry: (AgendaEntry, Rect?, Boolean) -> Unit = { entry, origin, inPane ->
    detailOrigin = origin
    if (onOpenEntry != null && !inPane) onOpenEntry(entry.id) else selectedEntry = entry
  }

  // Gli impegni di un giorno: sotto il calendario o nel flusso su un telefono, nel pannello accanto
  // su uno schermo largo. Scritti una volta sola, cosi' le pagine non possono divergere.
  val dayEntries: LazyListScope.(List<AgendaEntry>, Boolean, String?, String?, ((AgendaEntry, Rect?) -> Unit)?) -> Unit = { dayList, inPane, groupKey, selectedRowId, onSelectRow ->
    if (dayList.isEmpty()) {
      item {
        FluidEmptyState(
          title = "Nulla di pianificato",
          detail = agendaEmptyDetail(filter, "per questa data"),
        )
      }
    } else {
      fluidGlassGroups(dayList, key = groupKey) { entry ->
        var rowBounds by remember { mutableStateOf<Rect?>(null) }
        val handleOpen: () -> Unit = {
          if (onSelectRow != null) onSelectRow(entry, rowBounds) else openEntry(entry, rowBounds, inPane)
        }
        AgendaEntryRow(
          entry = entry,
          modifier = Modifier.fluidExpandOrigin { rowBounds = it },
          selected = selectedRowId != null && entry.id == selectedRowId,
          onClick = handleOpen,
          contextActions = {
            val customEvent = customEventsById[entry.id]
            buildList {
              add(
                FluidContextAction(
                  label = "Dettagli",
                  icon = categoryIcon(entry.category),
                  onClick = handleOpen,
                ),
              )
              if (customEvent != null) {
                // Un evento scritto da te si cambia per intero, tipo compreso: «Cambia tipo…» qui
                // sarebbe una modifica a meta'.
                add(FluidContextAction(label = "Modifica", icon = FluidIcons.Edit, onClick = { startEditing(customEvent) }))
              } else {
                add(FluidContextAction(label = "Cambia tipo…", icon = FluidIcons.EditCalendar, onClick = { changeCategory(entry) }))
              }
              add(
                FluidContextAction(
                  label = "Condividi",
                  icon = FluidIcons.Share,
                  onClick = { allowLeaving(); shareEntry(context, entry) },
                ),
              )
              if (customEvent != null) {
                add(FluidContextAction(label = "Elimina", icon = FluidIcons.Delete, onClick = { askDelete(customEvent) }))
              }
            }
          },
        )
      }
    }
  }

  Box(modifier = modifier.fillMaxSize()) {
    HomeworkInkProbe { homeworkInk = it }
    CompositionLocalProvider(LocalAgendaInks provides inks) {
      BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // La settimana sulle ore si offre solo quando ogni giorno ha una colonna leggibile, di piu' col
        // testo grande; ruotando o stringendo la finestra si torna al calendario senza perdere la scelta.
        val weekCapable = agendaWeekFits(maxWidth, LocalDensity.current.fontScale)
        val chosenView = chosenViewName?.let(AgendaView::valueOf)
          ?: if (state.weekMode) AgendaView.Week else AgendaView.Upcoming
        val view = if (chosenView == AgendaView.Week && !weekCapable) AgendaView.Calendar else chosenView
        val views = remember(weekCapable) {
          listOfNotNull(AgendaView.Upcoming, AgendaView.Calendar, AgendaView.Week.takeIf { weekCapable })
        }
        val selectView: (AgendaView) -> Unit = { next ->
          if (next != view) {
            chosenViewName = next.name
            // Si ricorda solo la settimana, l'unica scelta che dipende dallo schermo.
            if ((next == AgendaView.Week) != state.weekMode) viewModel.setWeekMode(next == AgendaView.Week)
          }
        }
        FluidListDetailScaffold(
          ambient = FeatureIdentity.Agenda.ambient(),
          // Su tablet (>= 840 dp) sia «Prossimi» (flusso + dettaglio/ripasso) sia «Calendario»
          // (mese + giorno) lavorano a due pannelli; solo «Settimana» prende tutta la larghezza.
          sizes = if (view != AgendaView.Week) AgendaPaneSizes else AgendaFullWidthSizes,
          list = { twoPane ->
            // La striscia della settimana su un telefono, il mese intero accanto al giorno su un tablet.
            val calendarState = rememberFluidCalendarState(YearMonth.from(selectedDate), collapsed = !twoPane)
            val marks = remember { FluidCalendarMarks() }
            val markMap = remember(entriesByDate, inks) { agendaCalendarMarks(entriesByDate, inks) }
            LaunchedEffect(markMap) {
              marks.clear()
              markMap.forEach { (date, mark) -> marks[date] = mark }
            }
            LaunchedEffect(twoPane) {
              if (twoPane && calendarState.isWeekStrip) calendarState.expand()
            }
            // «Oggi», una data arrivata da fuori, la prossima verifica: il calendario raggiunge il giorno.
            // Un fotogramma d'attesa perche' il calendario abbia gia' ricevuto la scelta nuova: e' su
            // quella che la striscia sceglie la sua settimana.
            LaunchedEffect(calendarState, calendarJump) {
              withFrameNanos { }
              calendarState.showMonth(YearMonth.from(LocalDate.parse(selectedDateText)))
            }
            FluidScreen(
              title = "Agenda",
              contentMaxWidth = if (view == AgendaView.Week) FluidColumnsDefaults.WideContentMaxWidth else FluidScreenDefaults.ContentMaxWidth,
              ambient = FeatureIdentity.Agenda.ambient(),
              // Con l'agenda ferma «Aggiornato adesso» parlerebbe delle altre sezioni.
              subtitle = state.syncStatus.lastSyncLabel().takeIf { stuckSince == null },
              titleFacets = titleFacets,
              toolbar = {
                sync(status = state.syncStatus.toFluid(), onRetry = viewModel::refresh)
                primary(
                  AgendaAddActionId,
                  FluidIcons.Add,
                  "Nuovo evento",
                  onClick = {
                    viewModel.resetEventSaveState()
                    editingEventId = null
                    showDialog = true
                  },
                )
                button("refresh", FluidIcons.Refresh, "Aggiorna", onClick = viewModel::refresh)
              },
              isRefreshing = state.isRefreshing,
              onRefresh = viewModel::refresh,
              itemSpacing = 12.dp,
            ) {
              // Whatever the sync could not deliver, said where the missing data would have been.
              if (state.syncStatus.noticeMessage() != null) {
                item {
                  FluidSyncNotice(status = state.syncStatus.toFluid(), onRetry = viewModel::refresh)
                }
              }
              stuckSince?.let { since ->
                item(key = "agenda:stuck") { FluidSectionFootnote(stuckSectionNote("Agenda aggiornata", since)) }
              }
              nextAssessment?.let { assessment ->
                item(key = "agenda:next-assessment") {
                  NextAssessmentBand(
                    assessment = assessment,
                    onOpen = {
                      // Il tocco apre la verifica, non solo il suo giorno: e' quello che si vuole leggere.
                      entries.firstOrNull { it.id == assessment.id }?.let { entry ->
                        selectedDateText = assessment.date.toString()
                        calendarJump++
                        if (twoPane && view == AgendaView.Upcoming) {
                          upcomingSelectedId = entry.id
                        } else {
                          openEntry(entry, null, twoPane)
                        }
                      }
                    },
                  )
                }
              }
              item(key = "agenda:controls") {
                AgendaControls(
                  views = views,
                  view = view,
                  onView = selectView,
                  filter = filter,
                  assessmentCount = assessmentCount,
                  onFilter = { filterName = it.name },
                  calendarExpanded = !calendarState.isWeekStrip,
                  onToggleCalendar = {
                    scope.launch { if (calendarState.isWeekStrip) calendarState.expand() else calendarState.collapse() }
                  },
                  showToday = calendarTodayOffered(
                    selected = selectedDate,
                    today = today,
                    shownMonth = calendarState.month,
                    weekStrip = calendarState.isWeekStrip,
                  ),
                  onToday = goToToday,
                )
              }
              when (view) {
                AgendaView.Upcoming -> {
                  if (upcomingGroups.isEmpty()) {
                    item(key = "agenda:upcoming-empty") {
                      FluidEmptyState(
                        title = "Niente in arrivo",
                        detail = agendaEmptyDetail(filter, "nei prossimi $AgendaUpcomingDays giorni"),
                      )
                    }
                  }
                  upcomingGroups.forEach { group ->
                    item(key = "agenda:day:${group.date}") {
                      FluidSectionHeader(agendaDayGroupTitle(group.date, today))
                    }
                    dayEntries(
                      group.items,
                      twoPane,
                      "agenda:rows:${group.date}",
                      if (twoPane) activeUpcomingEntry?.id else null,
                      if (twoPane) { entry, _ -> upcomingSelectedId = entry.id } else null,
                    )
                  }
                }
                AgendaView.Week -> {
                  item(key = "agenda:week-header") {
                    PeriodNavigator(
                      label = weekLabel(weekDays.first(), weekDays.last(), today),
                      previousLabel = "Settimana precedente",
                      nextLabel = "Settimana successiva",
                      isCurrent = today in weekDays,
                      onPrevious = { selectedDateText = selectedDate.minusWeeks(1).toString() },
                      onNext = { selectedDateText = selectedDate.plusWeeks(1).toString() },
                      onToday = goToToday,
                      modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    )
                  }
                  item(key = "agenda:week-grid") {
                    // Raccolto qui e non in cima: il flusso e il calendario non pagano l'orario.
                    val timetable by viewModel.timetable.collectAsStateWithLifecycle()
                    val calendar by viewModel.schoolCalendar.collectAsStateWithLifecycle()
                    WeekAgendaGrid(
                      days = weekDays,
                      entriesByDate = entriesByDate,
                      timetable = timetable,
                      calendar = calendar,
                      onOpen = { entry, origin ->
                        detailOrigin = origin
                        selectedEntry = entry
                      },
                    )
                  }
                }
                AgendaView.Calendar -> {
                  item(key = "agenda:calendar") {
                    FluidCalendar(
                      selection = FluidDateSelection.Single(selectedDate),
                      onSelectionChange = { picked ->
                        (picked as? FluidDateSelection.Single)?.date?.let { selectedDateText = it.toString() }
                      },
                      state = calendarState,
                      marks = marks,
                      today = today,
                    )
                  }
                  if (!twoPane) {
                    item(key = "agenda:day-header") {
                      FluidSectionHeader(agendaDayGroupTitle(selectedDate, today))
                    }
                    dayEntries(selectedDayEntries, false, "agenda:rows:selected", null, null)
                  }
                }
              }
            }
          },
          detail = {
            if (view == AgendaView.Upcoming) {
              FluidDetailContent(
                item = activeUpcomingEntry,
                key = { it?.id },
              ) { entry ->
                PublishAriaPage(
                  remember(entry, selectedEntry) {
                    if (selectedEntry == null) entry?.toAgendaAriaPage() else null
                  },
                )
                if (entry == null) {
                  FluidScreen(
                    title = "Dettaglio",
                    ambient = FeatureIdentity.Agenda.ambient(),
                    itemSpacing = 12.dp,
                  ) {
                    item {
                      FluidEmptyState(
                        title = "Nessun impegno in arrivo",
                        detail = agendaEmptyDetail(filter, "nei prossimi $AgendaUpcomingDays giorni"),
                      )
                    }
                  }
                } else {
                  val customEvent = customEventsById[entry.id]
                  val review = rememberAssessmentReview(entry, viewModel)
                  val openAria = LocalAriaOpener.current
                  FluidScreen(
                    title = entry.title.ifBlank { "Dettaglio agenda" },
                    subtitle = entry.eventDateLabel(),
                    ambient = FeatureIdentity.Agenda.ambient(),
                    itemSpacing = 16.dp,
                    toolbar = {
                      agendaDetailActions(
                        onShare = { allowLeaving(); shareEntry(context, entry) },
                        onEdit = customEvent?.let { event -> { startEditing(event) } },
                        onDelete = customEvent?.let { event -> { askDelete(event) } },
                      )
                    },
                  ) {
                    agendaDetailItems(
                      entry = entry,
                      review = review,
                      onChangeCategory = { changeCategory(entry) },
                      onOpenAria = openAria,
                    )
                  }
                }
              }
            } else {
              FluidDetailContent(
                item = selectedDate,
                order = { it.toEpochDay().toInt() },
              ) { date ->
                val dayItems = entriesByDate[date].orEmpty()
                FluidScreen(
                  title = formatPaneDayHeader(date),
                  subtitle = when (dayItems.size) {
                    0 -> "Nessun impegno"
                    1 -> "Un impegno"
                    else -> "${dayItems.size} impegni"
                  },
                  ambient = FeatureIdentity.Agenda.ambient(),
                  itemSpacing = 12.dp,
                ) {
                  // Il giorno che questa pagina ha ricevuto, non quello scelto adesso: durante il passaggio
                  // fra due giorni ciascuna pagina tiene i propri impegni.
                  dayEntries(dayItems, true, null, null, null)
                }
              }
            }
          },
        )
      }
    }

    // Portali, non sheet: dichiarati sempre e visibili a comando, cosi' l'uscita non si smonta
    // insieme alla condizione che li mostrava.
    // Con `item` e non con `visible`: il portale tiene l'ultimo valore per l'animazione di chiusura.
    FluidGlassModalPortal(
      item = if (showDialog) EventFormRequest(selectedDate, editingEvent) else null,
      onDismissRequest = {
        if (saveState !is FluidActionState.Working) showDialog = false
      },
      // Il modulo nuovo nasce dal tasto +; quello di modifica dal centro, come il dettaglio da cui
      // lo si e' aperto.
      source = if (editingEvent == null) addSource else null,
      paneTitle = if (editingEvent == null) "Nuovo evento" else "Modifica evento",
    ) { request ->
      AddEventContent(
        initialDate = request.date,
        editing = request.editing,
        subjects = subjects,
        saveState = saveState,
        saveModifier = Modifier.fluidSweepOrigin(key = saveButtonKey),
        onDismiss = { showDialog = false },
        onEdit = viewModel::clearEventSaveFailure,
        onSave = { title, description, subject, eventDate, time, category ->
          saveOrigin = sweepController?.resolveButtonOrigin(saveButtonKey)
          viewModel.saveCustomEvent(title, description, subject, eventDate, time, category, request.editing)
        },
      )
    }

    deletingEvent?.let { event ->
      FluidAlert(
        onDismissRequest = { deletingEvent = null },
        title = "Eliminare l'evento?",
        message = "«${event.title.ifBlank { "Evento personale" }}» sparira' dalla tua agenda.",
        actions = listOf(
          FluidAlertAction("Annulla", { deletingEvent = null }),
          FluidAlertAction(
            "Elimina",
            {
              viewModel.deleteCustomEvent(event.id)
              if (selectedEntry?.id == event.id) selectedEntry = null
              deletingEvent = null
            },
            FluidAlertAction.Emphasis.Destructive,
          ),
        ),
      )
    }

    FluidGlassModalPortal(
      item = categoryEntry,
      onDismissRequest = { categoryEntry = null },
      paneTitle = "Cambia tipo",
    ) { entry ->
      CategoryPickerContent(
        current = entry.category,
        onSelect = { category ->
          if (category != entry.category) viewModel.setCategory(entry.id, category)
          categoryEntry = null
        },
      )
    }

    PublishAriaPage(
      remember(selectedEntry) {
        selectedEntry?.toAgendaAriaPage()
      },
    )

    FluidGlassModalPortal(
      item = selectedEntry,
      onDismissRequest = { selectedEntry = null },
      origin = { detailOrigin },
      paneTitle = "Dettaglio agenda",
      footer = {
        val openAria = LocalAriaOpener.current
        if (openAria != null) {
          FluidButton(
            text = "Chiedi ad Aria",
            onClick = openAria,
            style = FluidButtonStyle.Tinted,
            fillWidth = true,
            leading = { FluidIcon(FluidIcons.AutoAwesome, contentDescription = null) },
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
          )
        }
      },
    ) { entry ->
      val customEvent = customEventsById[entry.id]
      AgendaDetailContent(
        entry = entry,
        review = rememberAssessmentReview(entry, viewModel),
        onChangeCategory = { changeCategory(entry) },
        onShare = { allowLeaving(); shareEntry(context, entry) },
        onEdit = customEvent?.let { event -> { startEditing(event) } },
        onDelete = customEvent?.let { event -> { askDelete(event) } },
      )
    }

    if (rootConfirmation == null) {
      FluidFullScreenConfirmation(
        visible = saveState == FluidActionState.Succeeded && !showDialog && modalHost?.isOnScreen != true,
        title = "Evento salvato",
        preset = FluidConfirmationPreset.Saved,
        sweepOrigin = saveOrigin,
        onDismiss = viewModel::dismissEventSaved,
      )
    }
  }
}

/**
 * La prossima verifica in una fascia sola: quando, la materia e il titolo, leggibili e mai in
 * maiuscolo. Rossa perche' e' la stessa famiglia del segno delle verifiche nel calendario; toccata,
 * apre la verifica.
 */
@Composable
private fun NextAssessmentBand(
  assessment: UpcomingAssessment,
  onOpen: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val subject = assessment.subject?.takeIf(String::isNotBlank)?.asReadableSubject()
  val title = assessment.title.takeIf(String::isNotBlank)?.asReadableSubject()
  FluidVividCard(
    colors = dangerVividColors(),
    onClick = onOpen,
    modifier = modifier.fillMaxWidth(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FluidIcon(FluidIcons.PriorityHigh, contentDescription = null)
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = listOfNotNull("Verifica ${upcomingAssessmentWhen(assessment.daysAway)}", subject ?: title)
            .joinToString(" · "),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (subject != null && title != null && !title.equals(subject, ignoreCase = true)) {
          Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            color = LocalContentColor.current.copy(alpha = 0.82f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      FluidIcon(FluidIcons.ChevronRight, contentDescription = null)
    }
  }
}

/**
 * La testata compatta dell'agenda: la vista (Prossimi, Calendario, Settimana quando c'e' posto) e i
 * filtri per genere. Nel calendario, accanto, il tasto che apre o chiude il mese: il nome del mese lo
 * dice una volta sola la testata del calendario, subito sotto. «Oggi» nasce da quel tasto quando si
 * guarda altrove e ci rientra quando si torna a oggi.
 */
@Composable
private fun AgendaControls(
  views: List<AgendaView>,
  view: AgendaView,
  onView: (AgendaView) -> Unit,
  filter: AgendaFilter,
  assessmentCount: Int,
  onFilter: (AgendaFilter) -> Unit,
  calendarExpanded: Boolean,
  onToggleCalendar: () -> Unit,
  showToday: Boolean,
  onToday: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val viewFilters = remember(views) { views.map { FluidFilter(it.name, agendaViewLabel(it)) } }
  val categoryFilters = remember(assessmentCount) {
    AgendaFilter.entries.map { FluidFilter(it.name, agendaFilterLabel(it, assessmentCount)) }
  }
  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FluidFilterChips(
        filters = viewFilters,
        selection = FluidFilterSelection.of(view.name),
        onChange = { selection -> selection.selected.firstOrNull()?.let { onView(AgendaView.valueOf(it)) } },
        mode = FluidFilterMode.Single,
        modifier = Modifier.weight(1f),
        label = "Vista",
      )
      // La fila c'e' sempre, anche vuota: cosi' il tasto del mese si forma nel vetro invece di comparire.
      MorphActionRow(gap = 8.dp) {
        if (view == AgendaView.Calendar) {
          if (showToday) {
            FluidGlassButton(
              text = "Oggi",
              onClick = onToday,
              modifier = Modifier.morphId("calendar-today"),
              maxLines = 1,
            )
          }
          FluidGlassIconButton(onClick = onToggleCalendar, modifier = Modifier.morphId("calendar-size")) {
            FluidIcon(
              if (calendarExpanded) FluidIcons.ExpandLess else FluidIcons.ExpandMore,
              contentDescription = if (calendarExpanded) "Mostra solo la settimana" else "Mostra il mese intero",
            )
          }
        }
      }
    }
    FluidFilterChips(
      filters = categoryFilters,
      selection = FluidFilterSelection.of(filter.name),
      onChange = { selection -> selection.selected.firstOrNull()?.let { onFilter(AgendaFilter.valueOf(it)) } },
      mode = FluidFilterMode.Single,
      modifier = Modifier.fillMaxWidth(),
      label = "Genere",
    )
  }
}

private fun agendaViewLabel(view: AgendaView): String = when (view) {
  AgendaView.Upcoming -> "Prossimi"
  AgendaView.Calendar -> "Calendario"
  AgendaView.Week -> "Settimana"
}

/** «Non ci sono verifiche nei prossimi 14 giorni.»: il vuoto detto col filtro che lo ha prodotto. */
private fun agendaEmptyDetail(filter: AgendaFilter, where: String): String = when (filter) {
  AgendaFilter.All -> "Non ci sono compiti, verifiche o eventi $where."
  AgendaFilter.Assessments -> "Non ci sono verifiche $where."
  AgendaFilter.Homework -> "Non ci sono compiti $where."
  AgendaFilter.Events -> "Non ci sono eventi $where."
}

/** «Oggi · lunedì 8 dicembre», «Domani · …», o solo il giorno; con l'anno quando non e' questo. */
private fun agendaDayGroupTitle(date: LocalDate, today: LocalDate): String {
  val formatter = if (date.year == today.year) paneDayFormatter else eventDateFormatter
  val day = date.format(formatter)
  return agendaRelativeDay(date, today)?.let { "$it · $day" } ?: day.replaceFirstChar { it.uppercase() }
}

/** Le materie dello studente, una volta ciascuna e scritte da persona («Storia», non «STORIA»). */
private fun agendaSubjects(raw: List<String>): List<String> =
  raw.mapNotNull { it.trim().takeIf(String::isNotEmpty) }
    .distinctBy { SubjectKeys.keyOf(it) ?: it }
    .sortedWith(String.CASE_INSENSITIVE_ORDER)

/** Il ripasso della verifica aperta: lezioni e voti si raccolgono solo per una verifica. */
@Composable
private fun rememberAssessmentReview(entry: AgendaEntry, viewModel: AgendaViewModel): AssessmentReview? {
  if (entry.category != AgendaCategory.ASSESSMENT) return null
  val sources by viewModel.reviewSources.collectAsStateWithLifecycle()
  return remember(entry, sources) {
    assessmentReview(entry.category, entry.subject, entry.title, entry.date, sources)
  }
}

// --- I colori dei generi ---------------------------------------------------------------------------

/** Un colore per genere, lo stesso nelle righe, nei segni del calendario e nella settimana. */
@Immutable
private data class AgendaInks(val assessment: Color, val homework: Color, val event: Color, val neutral: Color)

private val LocalAgendaInks = staticCompositionLocalOf<AgendaInks?> { null }

/**
 * Verifica nel rosso dell'errore, evento nell'accento, compito nell'arancio del tono `Warning`
 * dell'engine. L'arancio non e' un ruolo del tema: lo si legge dalla piastrella dell'engine
 * ([HomeworkInkProbe]) invece di riscriverlo a mano; finche' non e' arrivato vale il terziario.
 */
@Composable
private fun agendaCategoryInks(homework: Color?): AgendaInks {
  val scheme = MaterialTheme.colorScheme
  return remember(scheme, homework) {
    AgendaInks(
      assessment = scheme.error,
      homework = homework ?: scheme.tertiary,
      event = scheme.primary,
      neutral = scheme.outline,
    )
  }
}

/** Legge l'inchiostro del tono `Warning` da una piastrella dell'engine larga zero: non si vede e non occupa spazio. */
@Composable
private fun HomeworkInkProbe(onInk: (Color) -> Unit) {
  FluidToneTile(tone = FluidTone.Warning, size = 0.dp) {
    val ink = LocalContentColor.current
    SideEffect { onInk(ink) }
  }
}

private fun AgendaInks.of(category: AgendaCategory): Color = when (category) {
  AgendaCategory.ASSESSMENT -> assessment
  AgendaCategory.HOMEWORK -> homework
  AgendaCategory.EVENT, AgendaCategory.CUSTOM -> event
  AgendaCategory.LESSON -> neutral
}

/**
 * I segni del calendario: quanti impegni ha il giorno, nel colore del genere piu' urgente (una
 * verifica vince su un compito, un compito su un evento). Il calendario dell'engine disegna un
 * colore per giorno; quali generi ci sono lo dice TalkBack («1 verifica, 2 compiti») e lo mostra la
 * lista sotto.
 */
private fun agendaCalendarMarks(
  entriesByDate: Map<LocalDate, List<AgendaEntry>>,
  inks: AgendaInks,
): Map<LocalDate, FluidCalendarMark> = entriesByDate.mapNotNull { (date, dayEntries) ->
  val commitments = dayEntries.filter { it.category != AgendaCategory.LESSON }
  if (commitments.isEmpty()) return@mapNotNull null
  val lead = AgendaCategoryPriority.firstOrNull { category -> commitments.any { it.category.agendaFamily() == category } }
    ?: AgendaCategory.EVENT
  date to FluidCalendarMark(
    count = commitments.size,
    color = inks.of(lead),
    description = agendaMarkDescription(commitments.map { it.category }),
  )
}.toMap()

/** Verifica, compito, evento: l'ordine in cui un genere vince il colore di un giorno. */
private val AgendaCategoryPriority = listOf(AgendaCategory.ASSESSMENT, AgendaCategory.HOMEWORK, AgendaCategory.EVENT)

/** Gli eventi personali contano come eventi. */
private fun AgendaCategory.agendaFamily(): AgendaCategory = if (this == AgendaCategory.CUSTOM) AgendaCategory.EVENT else this

/** «1 verifica, 2 compiti»: quello che il segno non sa dire coi colori, detto a TalkBack. */
internal fun agendaMarkDescription(categories: List<AgendaCategory>): String {
  val families = categories.filter { it != AgendaCategory.LESSON }.map { it.agendaFamily() }
  return buildList {
    families.count { it == AgendaCategory.ASSESSMENT }.takeIf { it > 0 }?.let { add(if (it == 1) "1 verifica" else "$it verifiche") }
    families.count { it == AgendaCategory.HOMEWORK }.takeIf { it > 0 }?.let { add(if (it == 1) "1 compito" else "$it compiti") }
    families.count { it == AgendaCategory.EVENT }.takeIf { it > 0 }?.let { add(if (it == 1) "1 evento" else "$it eventi") }
  }.joinToString(", ")
}

/**
 * La settimana sulle ore, una colonna per giorno, con le lezioni dell'orario sotto e gli impegni
 * sopra.
 *
 * E' la vista che su un tablet il mese non sa dare: il mese dice *quando* c'e' qualcosa (i segni
 * nelle celle), la settimana dice *cosa* e *a che ora* — la verifica di storia sta sull'ora di storia
 * del martedi', col colore della materia dietro. Quello che non ha un'ora ne' una lezione a cui
 * agganciarsi sta nella fascia in cima al suo giorno. Le colonne vuote restano: una settimana e'
 * sette giorni anche quando la domenica non ha niente, e toglierle spostava i giorni sotto l'occhio.
 */
@Composable
private fun WeekAgendaGrid(
  days: List<LocalDate>,
  entriesByDate: Map<LocalDate, List<AgendaEntry>>,
  timetable: TimetableTemplate,
  calendar: SchoolCalendar,
  onOpen: (AgendaEntry, Rect?) -> Unit,
  modifier: Modifier = Modifier,
) {
  val today = rememberCurrentDate()
  val nowState = rememberMinuteTicker()
  val layout = remember(days, entriesByDate, timetable, calendar) {
    weekAgendaLayout(days, entriesByDate, timetable.slotsByDay(), calendar)
  }
  val range = remember(layout) { timeGridRange(layout.events.map { it.span }) }
  val shortest = remember(layout) { layout.events.minOfOrNull { it.span.minutes } ?: 60 }
  val minuteHeight = rememberTimeGridMinuteHeight(range, shortest)
  WeekTimeGrid(
    days = days.map { day ->
      TimeGridDay(
        label = "${day.format(weekdayShortFormatter).replaceFirstChar { it.uppercase() }} ${day.dayOfMonth}",
        isToday = day == today,
      )
    },
    events = layout.events,
    range = range,
    minuteHeight = minuteHeight,
    modifier = modifier,
    todayIndex = days.indexOf(today).takeIf { it >= 0 },
    nowMinute = { nowState.value.let { it.hour * 60 + it.minute } },
    allDay = if (layout.allDay.any { it.isNotEmpty() }) {
      { day -> layout.allDay[day].forEach { entry -> AgendaGridChip(entry, compact = true, onOpen = onOpen) } }
    } else {
      null
    },
  ) { event, cell ->
    when (val item = event.value) {
      is AgendaGridItem.Lesson -> SubjectBlock(
        subject = item.band.subject,
        faint = true,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 8.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
      ) {
        Text(
          text = (if (item.band.toConfirm) "forse " else "") + item.band.subject.asReadableSubject(),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      is AgendaGridItem.Entry -> AgendaGridChip(
        entry = item.entry,
        compact = cell.compact,
        onOpen = onOpen,
        modifier = Modifier.fillMaxSize(),
      )
    }
  }
}

private sealed interface AgendaGridItem {
  data class Lesson(val band: LessonBand) : AgendaGridItem
  data class Entry(val entry: AgendaEntry) : AgendaGridItem
}

private class WeekAgendaLayout(
  val events: List<TimeGridEvent<AgendaGridItem>>,
  val allDay: List<List<AgendaEntry>>,
)

private fun weekAgendaLayout(
  days: List<LocalDate>,
  entriesByDate: Map<LocalDate, List<AgendaEntry>>,
  slotsByDay: Map<DayOfWeek, List<TemplateSlot>>,
  calendar: SchoolCalendar,
): WeekAgendaLayout {
  val events = mutableListOf<TimeGridEvent<AgendaGridItem>>()
  val allDay = days.mapIndexed { index, day ->
    val bands = lessonBandsOn(day, slotsByDay, calendar)
    bands.forEach { band ->
      events += TimeGridEvent(
        key = "lesson:$index:${band.span.start}",
        day = index,
        span = band.span,
        layer = TimeGridLayer.Background,
        value = AgendaGridItem.Lesson(band),
      )
    }
    val entries = entriesByDate[day].orEmpty().filter { it.category != AgendaCategory.LESSON }
    val placements = placeAgendaDay(
      entries.map { AgendaPlacementInput(it.id, it.subject, it.teacher, it.time, it.title) },
      bands,
    )
    entries.zip(placements).mapNotNull { (entry, placement) ->
      val span = placement.span ?: return@mapNotNull entry
      events += TimeGridEvent(key = "entry:${entry.id}", day = index, span = span, value = AgendaGridItem.Entry(entry))
      null
    }
  }
  return WeekAgendaLayout(events, allDay)
}

/**
 * Un impegno nella settimana: pieno del colore del suo genere, come il segno nelle celle del mese,
 * perche' sta da solo sopra la lezione. Toccarlo apre il pop-up dalla sua superficie.
 */
@Composable
private fun AgendaGridChip(
  entry: AgendaEntry,
  compact: Boolean,
  onOpen: (AgendaEntry, Rect?) -> Unit,
  modifier: Modifier = Modifier,
) {
  var bounds by remember { mutableStateOf<Rect?>(null) }
  val colors = FluidVividColors.from(categoryMarkColor(entry.category))
  val shape = ContinuousCornerShape(FluidRadius.Control)
  CompositionLocalProvider(LocalContentColor provides colors.content) {
    Column(
      modifier = modifier
        .fillMaxWidth()
        .fluidExpandOrigin { bounds = it }
        .clip(shape)
        .background(colors.start)
        .fluidRowPressable(
          onClick = { onOpen(entry, bounds) },
          shape = shape,
          highlightColor = colors.content.copy(alpha = 0.12f),
        )
        .semantics(mergeDescendants = true) {}
        .padding(horizontal = 8.dp, vertical = 5.dp),
      verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
      val secondary = colors.content.copy(alpha = 0.8f)
      if (!compact) {
        Text(
          text = listOfNotNull(agendaExplicitTime(entry.time), categoryLabel(entry.category))
            .joinToString(" · "),
          style = MaterialTheme.typography.labelSmall,
          color = secondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Text(
        text = entry.title,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        maxLines = if (compact) 1 else 3,
        overflow = TextOverflow.Ellipsis,
      )
      if (!compact) {
        entry.subject?.takeIf { it.isNotBlank() && !entry.title.contains(it, ignoreCase = true) }?.let { subject ->
          Text(
            text = subject.asReadableSubject(),
            style = MaterialTheme.typography.labelSmall,
            color = secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }
  }
}

/** Lo stesso colore dei segni del calendario e delle barre delle righe: un compito e' dello stesso colore ovunque. */
@Composable
private fun categoryMarkColor(category: AgendaCategory): Color =
  (LocalAgendaInks.current ?: agendaCategoryInks(homework = null)).of(category)

/** "21 – 27 settembre", o "28 settembre – 4 ottobre" quando la settimana scavalca il mese. */
private val weekdayShortFormatter = DateTimeFormatter.ofPattern("EEE", italianLocale)

/**
 * Una riga dell'agenda. Il genere non e' piu' scritto: lo dicono la barra di quattro punti a sinistra
 * e la piastrella dell'icona, nello stesso colore (rosso la verifica, arancio il compito, l'accento
 * l'evento), e TalkBack lo legge dall'icona. Restano le parole che il colore non sa dire: l'ora,
 * quando e' vera, e «SVOLTO».
 */
@Composable
private fun AgendaEntryRow(
  entry: AgendaEntry,
  onClick: (() -> Unit)?,
  modifier: Modifier = Modifier,
  selected: Boolean = false,
  contextActions: (() -> List<FluidContextAction>)? = null,
  titleMaxLines: Int = AgendaRowTitleMaxLines,
) {
  val highlight = changeHighlight()
  val latestChange = remember(entry) { entry.changeTimeline().firstOrNull() }
  // Un impegno modificato non ha piu' una pillola che lo dice: lo dicono le parole cambiate,
  // evidenziate nel titolo per tutto il tempo in cui la modifica esiste.
  val title = remember(entry, highlight) {
    latestTitleDiff(entry.title, entry.history)
      ?.let { annotatedChange(it, highlight, showRemoved = false) }
      ?: AnnotatedString(entry.title)
  }
  // La barra prende l'inchiostro della piastrella dell'icona: lo stesso colore, deciso una volta.
  val accent = remember { mutableStateOf(Color.Transparent) }
  FluidListRow(
    title = title,
    subtitle = entry.subject?.takeIf(String::isNotBlank)?.asReadableSubject() ?: entry.subtitle,
    // Solo un'ora vera: «00:00» e' come il registro scrive «tutto il giorno».
    eyebrow = agendaExplicitTime(entry.time),
    // «Aggiunto: …» resta nel dettaglio: in lista era una data in piu' su ogni riga.
    meta = buildList {
      latestChange?.let { add(changeMetaLabel(it) { millis -> millis.toReadableDateTime() }) }
      entry.detail?.takeIf(String::isNotBlank)?.let(::add)
      entry.teacher?.takeIf(String::isNotBlank)?.let(::add)
    }.joinToString(" / ").ifBlank { null },
    tone = categoryTone(entry.category),
    leading = {
      val ink = LocalContentColor.current
      SideEffect { accent.value = ink }
      FluidIcon(categoryIcon(entry.category), contentDescription = categoryLabel(entry.category))
    },
    // Un compito gia' svolto resta in agenda ma non deve sembrare ancora aperto.
    labels = if (entry.done) {
      { FluidStatusBadge(label = "SVOLTO", tone = FluidTone.Neutral) }
    } else {
      null
    },
    titleMaxLines = titleMaxLines,
    selected = selected,
    onClick = onClick,
    contextActions = contextActions,
    modifier = (if (entry.done) modifier.alpha(AgendaDoneAlpha) else modifier).agendaAccentBar { accent.value },
    animatePress = onClick != null,
  )
}

/** La barra del genere, sul bordo d'inizio della riga e lontana dagli angoli del gruppo. */
private fun Modifier.agendaAccentBar(color: () -> Color): Modifier = drawWithContent {
  drawContent()
  val width = AgendaAccentWidth.toPx()
  val inset = AgendaAccentInset.toPx()
  val height = size.height - inset * 2
  val ink = color()
  if (height <= 0f || ink.alpha == 0f) return@drawWithContent
  val start = AgendaAccentStart.toPx()
  val x = if (layoutDirection == LayoutDirection.Rtl) size.width - start - width else start
  drawRoundRect(
    color = ink,
    topLeft = Offset(x, inset),
    size = Size(width, height),
    // Meta' della larghezza: una capsula, non un raggio inventato.
    cornerRadius = CornerRadius(width / 2f, width / 2f),
  )
}

private val AgendaAccentWidth = 4.dp
private val AgendaAccentInset = 12.dp
private val AgendaAccentStart = 4.dp

/**
 * Il genere nella testata del dettaglio, da toccare per cambiarlo: un tocco, senza cercarlo nel menu
 * della pressione lunga.
 */
@Composable
private fun CategoryPill(
  category: AgendaCategory,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  FluidButton(
    text = categoryLabel(category),
    onClick = onClick,
    modifier = modifier,
    style = FluidButtonStyle.Tinted,
    size = FluidButtonSize.Small,
    leading = { FluidIcon(FluidIcons.ExpandMore, contentDescription = null) },
  )
}

/** La scelta del tipo di un impegno del registro: le tre schede, e basta. */
@Composable
private fun CategoryPickerContent(
  current: AgendaCategory,
  onSelect: (AgendaCategory) -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    if (current in UserSelectableAgendaCategories) {
      FluidGlassTabs(
        options = UserSelectableAgendaCategories,
        selected = current,
        onSelect = onSelect,
        icon = { option, _ -> FluidIcon(categoryIcon(option), contentDescription = null) },
        label = ::categoryLabel,
      )
    } else {
      FluidSelect(
        options = UserSelectableAgendaCategories.map { FluidSelectOption(it, categoryLabel(it), icon = categoryIcon(it)) },
        selected = null,
        onSelect = onSelect,
        label = "Tipo",
        placeholder = categoryLabel(current),
        modifier = Modifier.fillMaxWidth(),
      )
    }
  }
}

/**
 * «Ripassa»: nel dettaglio di una verifica, gli ultimi argomenti fatti in classe nella sua materia e
 * la media di adesso. E' la domanda che segue «quando»: cosa devo studiare.
 */
@Composable
private fun AssessmentReviewCard(review: AssessmentReview, modifier: Modifier = Modifier) {
  FluidCard(modifier = modifier, highlighted = true, glass = true) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FluidIcon(FluidIcons.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
      Text(
        text = "Ripassa",
        modifier = Modifier.weight(1f).semantics { heading() },
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
      )
      review.average?.let { average ->
        Text(
          text = "Media",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        GradePill(value = String.format(italianLocale, "%.2f", average), numericValue = average)
      }
    }
    if (review.topics.isEmpty()) {
      Text(
        text = "Nessun argomento registrato${review.subjectLabel?.let { " in ${it.asReadableSubject()}" }.orEmpty()}.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    } else {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        review.topics.forEach { topic ->
          Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
              text = topic.date.format(reviewDateFormatter),
              modifier = Modifier.widthIn(min = 52.dp),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = topic.topic,
              modifier = Modifier.weight(1f),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 3,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }
  }
}

private val reviewDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", italianLocale)

@Composable
private fun AgendaDetailContent(
  entry: AgendaEntry,
  review: AssessmentReview?,
  onChangeCategory: () -> Unit,
  onShare: () -> Unit,
  /** Solo per gli eventi personali: quelli del registro non si modificano da qui. */
  onEdit: (() -> Unit)? = null,
  onDelete: (() -> Unit)? = null,
) {
  Box {
    LazyColumn(
      modifier = Modifier.fillMaxWidth(),
      contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      agendaDetailItems(
        entry = entry,
        review = review,
        onChangeCategory = onChangeCategory,
        onShare = onShare,
        onEdit = onEdit,
        onDelete = onDelete,
      )
      item { Spacer(modifier = Modifier.height(16.dp)) }
    }
  }
}

/**
 * I tasti di un impegno aperto, nella barra in alto: «Condividi» nasce da «Aggiorna» dell'elenco, «Modifica» gli sta
 * accanto solo per gli eventi scritti da te, ed «Elimina» sta nel menu, lontano dal dito di chi vuole condividere.
 */
private fun FluidToolbarScope.agendaDetailActions(
  onShare: () -> Unit,
  onEdit: (() -> Unit)?,
  onDelete: (() -> Unit)?,
) {
  onEdit?.let { button("edit", FluidIcons.Edit, "Modifica", onClick = it) }
  button("share", FluidIcons.Share, "Condividi", onClick = onShare)
  onDelete?.let {
    overflow { button("delete", FluidIcons.Delete, "Elimina", onClick = it, role = FluidButtonRole.Destructive) }
  }
}

private fun LazyListScope.agendaDetailItems(
  entry: AgendaEntry,
  review: AssessmentReview?,
  onChangeCategory: () -> Unit,
  /** Null dove le azioni stanno gia' nella barra in alto; nel pop-up, che non ne ha una, sono tasti in fondo. */
  onShare: (() -> Unit)? = null,
  onEdit: (() -> Unit)? = null,
  onDelete: (() -> Unit)? = null,
  onOpenAria: (() -> Unit)? = null,
) {
  val timeline = entry.changeTimeline()
  // Ogni fatto una volta. Il genere sta nella pillola che lo cambia, la data in «Data evento», la
  // materia nel sottotitolo; e senza materia il sottotitolo diceva "Agenda", cioe' dove si era gia'.
  val headerSubtitle = entry.subject?.takeIf(String::isNotBlank)?.asReadableSubject() ?: entry.subtitle
  item {
    AgendaDetailHeader(entry = entry, subtitle = headerSubtitle, onChangeCategory = onChangeCategory)
  }
  // Cosa e' cambiato, prima di tutto il resto: e' la domanda con cui si apre un impegno che la
  // lista mostra con le parole evidenziate.
  if (timeline.isNotEmpty()) {
    item {
      ChangeTimeline(entries = timeline, detectedAtLabel = { it.toReadableDateTime() })
    }
  }
  item { AgendaDetailFacts(entry, headerSubtitle) }
  review?.takeUnless { it.isEmpty }?.let { item { AssessmentReviewCard(it) } }
  // I dettagli solo quando ci sono: una scheda intera per dire che non c'e' niente da leggere
  // era la cosa piu' grande del pop-up.
  entry.detail?.takeIf { it.isNotBlank() && it != entry.title }?.let { detail ->
    item { FluidListDivider() }
    item { AgendaDetailText(detail) }
  }
  if (onShare == null && onEdit == null && onDelete == null && onOpenAria == null) return
  item {
    Column(
      modifier = Modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      // Niente bottone "Chiudi": il popover si congeda con un tocco fuori o col back.
      if (onEdit != null) {
        FluidButton(
          text = "Modifica",
          onClick = onEdit,
          modifier = Modifier.fillMaxWidth(),
          style = FluidButtonStyle.Tinted,
          leading = { FluidIcon(FluidIcons.Edit, contentDescription = null) },
        )
      }
      if (onShare != null) {
        FluidButton(
          text = "Condividi",
          onClick = onShare,
          modifier = Modifier.fillMaxWidth(),
          style = FluidButtonStyle.Tinted,
        )
      }
      if (onOpenAria != null) {
        FluidButton(
          text = "Chiedi ad Aria",
          onClick = onOpenAria,
          modifier = Modifier.fillMaxWidth(),
          style = FluidButtonStyle.Tinted,
          leading = { FluidIcon(FluidIcons.AutoAwesome, contentDescription = null) },
        )
      }
      if (onDelete != null) {
        FluidButton(
          text = "Elimina",
          onClick = onDelete,
          modifier = Modifier.fillMaxWidth(),
          style = FluidButtonStyle.Plain,
          leading = { FluidIcon(FluidIcons.Delete, contentDescription = null) },
        )
      }
    }
  }
}

private fun AgendaEntry.toAgendaAriaPage(): AriaPublishedPage = AriaPublishedPage(
  title = title.ifBlank { "Dettaglio agenda" },
  kind = "agenda_detail",
  address = null,
  lines = listOfNotNull(
    date?.toString()?.let { "Data: $it" },
    subject?.takeIf(String::isNotBlank)?.let { "Materia: $it" },
    teacher?.takeIf(String::isNotBlank)?.let { "Docente: $it" },
    detail?.takeIf(String::isNotBlank)?.take(1200)
      ?: subtitle.takeIf(String::isNotBlank)?.take(1200),
  ),
  // F8.123: gli impegni scolastici scritti da docenti contengono testo esterno.
  untrusted = category != AgendaCategory.CUSTOM,
)

/** La testata del dettaglio, uguale nel pop-up e nella pagina: il genere da cambiare, poi il titolo. */
@Composable
private fun AgendaDetailHeader(
  entry: AgendaEntry,
  subtitle: String,
  onChangeCategory: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    CategoryPill(category = entry.category, onClick = onChangeCategory)
    FluidListRow(
      title = entry.title,
      subtitle = subtitle,
      tone = categoryTone(entry.category),
      leading = { FluidIcon(categoryIcon(entry.category), contentDescription = null) },
      disclosure = false,
      labels = if (entry.done) {
        { FluidStatusBadge(label = "SVOLTO", tone = FluidTone.Neutral) }
      } else {
        null
      },
      modifier = Modifier.fillMaxWidth(),
    )
  }
}

@Composable
private fun AgendaDetailFacts(entry: AgendaEntry, headerSubtitle: String) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    InfoLine(label = "Data evento", value = entry.eventDateLabel())
    entry.createdAtLabel()?.let { addedAt -> InfoLine(label = "Aggiunto", value = addedAt) }
    entry.subject?.takeIf { it.isNotBlank() && it.asReadableSubject() != headerSubtitle }?.let { subject ->
      InfoLine(label = "Materia", value = subject)
    }
    entry.teacher?.takeIf(String::isNotBlank)?.let { teacher -> InfoLine(label = "Docente", value = teacher) }
  }
}

@Composable
private fun AgendaDetailText(detail: String) {
  FluidCard(highlighted = true, glass = true) {
    Text(
      text = "Dettagli",
      style = MaterialTheme.typography.labelLarge,
      color = MaterialTheme.colorScheme.primary,
      fontWeight = FontWeight.SemiBold,
    )
    Text(
      text = detail,
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

@Composable
private fun InfoLine(
  label: String,
  value: String,
) {
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(
      text = label.uppercase(),
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.primary,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

/**
 * Il modulo dell'evento, compatto: il tipo in cima come schede, il titolo, una riga con data e ora,
 * la materia fra quelle vere dello studente (o «Altra…» quando serve scriverla), i dettagli.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddEventContent(
  subjects: List<String>,
  saveState: FluidActionState,
  saveModifier: Modifier,
  onDismiss: () -> Unit,
  onEdit: () -> Unit,
  onSave: (title: String, description: String, subject: String, date: String, time: String?, category: AgendaCategory) -> Unit,
  // Il giorno scelto nel calendario: chi apre il modulo da un giorno sta aggiungendo qualcosa a
  // quel giorno, non a oggi.
  initialDate: LocalDate = LocalDate.now(),
  /** L'evento personale da modificare: il modulo parte con i suoi valori invece che vuoto. */
  editing: CustomEvent? = null,
) {
  // Chiavi sull'evento: aprire la modifica di un altro evento non deve ritrovare i campi del primo.
  val formKey = editing?.id
  val editingSubject = editing?.subject?.trim().orEmpty()
  val editingListed = remember(formKey, subjects) { subjects.firstOrNull { sameSubject(it, editingSubject) } }
  // «Evento» e' l'evento personale; un evento del registro diventato tuo resta del suo genere.
  val eventCategory = if (editing?.category == AgendaCategory.EVENT) AgendaCategory.EVENT else AgendaCategory.CUSTOM
  val formCategories = remember(eventCategory) { listOf(AgendaCategory.HOMEWORK, AgendaCategory.ASSESSMENT, eventCategory) }
  var title by rememberSaveable(formKey) { mutableStateOf(editing?.title.orEmpty()) }
  var description by rememberSaveable(formKey) { mutableStateOf(editing?.description.orEmpty()) }
  var selectedSubject by rememberSaveable(formKey) { mutableStateOf(editingListed) }
  var otherSubject by rememberSaveable(formKey) {
    mutableStateOf(editingListed == null && (editingSubject.isNotEmpty() || subjects.isEmpty()))
  }
  var subject by rememberSaveable(formKey) { mutableStateOf(editingSubject.takeIf { editingListed == null }.orEmpty()) }
  var category by rememberSaveable(formKey) {
    mutableStateOf(editing?.category?.takeIf { it in formCategories } ?: eventCategory)
  }
  var date by rememberSaveable(formKey) { mutableStateOf(editing?.date ?: initialDate.toString()) }
  var time by rememberSaveable(formKey) { mutableStateOf(agendaExplicitTime(editing?.time).orEmpty()) }
  var showTimePicker by rememberSaveable { mutableStateOf(false) }
  var validationAttempts by rememberSaveable { mutableStateOf(0) }
  val titleError = "Inserisci un titolo.".takeIf { validationAttempts > 0 && title.isBlank() }
  val dateError = "Seleziona una data valida.".takeIf { validationAttempts > 0 && date.toLocalDateOrNull() == null }
  val saving = saveState is FluidActionState.Working

  Box {
    LazyColumn(
      modifier = Modifier.fillMaxWidth(),
      contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item {
        Text(
          text = if (editing == null) "Nuovo evento" else "Modifica evento",
          style = MaterialTheme.typography.titleLarge,
          fontWeight = FontWeight.SemiBold,
        )
      }
      item {
        FluidGlassTabs(
          options = formCategories,
          selected = category,
          onSelect = {
            category = it
            onEdit()
          },
          enabled = !saving,
          icon = { option, _ -> FluidIcon(categoryIcon(option), contentDescription = null) },
          label = ::formCategoryLabel,
        )
      }
      item {
        FluidTextField(
          value = title,
          onValueChange = {
            title = it
            onEdit()
          },
          modifier = Modifier.fillMaxWidth(),
          label = "Titolo",
          placeholder = titlePlaceholder(category),
          enabled = !saving,
          isError = titleError != null,
          errorTrigger = validationAttempts,
          clearDroplet = true,
        )
      }
      item {
        // Data e ora sulla stessa riga, come nella scheda di un evento di Calendario.
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
          itemVerticalAlignment = Alignment.CenterVertically,
        ) {
          FluidDateCapsule(
            selection = FluidDateSelection.Single(date.toLocalDateOrNull()),
            onSelectionChange = { picked ->
              (picked as? FluidDateSelection.Single)?.date?.let {
                date = it.toString()
                onEdit()
              }
            },
            label = "Data",
            text = { picked ->
              (picked as? FluidDateSelection.Single)?.date
                ?.format(formDateFormatter)
                ?.replaceFirstChar { it.uppercase() }
                ?: "Scegli la data"
            },
            closeOnSelection = true,
          )
          FluidButton(
            text = time.ifBlank { "Aggiungi ora" },
            onClick = { showTimePicker = true },
            style = if (time.isBlank()) FluidButtonStyle.Plain else FluidButtonStyle.Tinted,
            size = FluidButtonSize.Small,
            enabled = !saving,
            leading = { FluidIcon(FluidIcons.Schedule, contentDescription = null) },
          )
        }
      }
      item {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Materia",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (subjects.isNotEmpty()) {
            val subjectFilters = remember(subjects) {
              subjects.map { FluidFilter(SubjectChipPrefix + it, it.asReadableSubject()) } +
                // «Altra…» non esce mai dalla fila: e' l'unico modo di scrivere una materia che non c'e'.
                FluidFilter(OtherSubjectChip, "Altra…", priority = FluidToolbarPriority.High)
            }
            FluidFilterChips(
              filters = subjectFilters,
              selection = when {
                otherSubject -> FluidFilterSelection.of(OtherSubjectChip)
                selectedSubject != null -> FluidFilterSelection.of(SubjectChipPrefix + selectedSubject)
                else -> FluidFilterSelection.None
              },
              onChange = { picked ->
                val id = picked.selected.firstOrNull() ?: return@FluidFilterChips
                if (id == OtherSubjectChip) {
                  otherSubject = true
                  selectedSubject = null
                } else {
                  otherSubject = false
                  selectedSubject = id.removePrefix(SubjectChipPrefix)
                }
                onEdit()
              },
              mode = FluidFilterMode.Single,
              modifier = Modifier.fillMaxWidth(),
              label = "Materie",
            )
          }
          if (otherSubject) {
            FluidTextField(
              value = subject,
              onValueChange = {
                subject = it
                onEdit()
              },
              modifier = Modifier.fillMaxWidth(),
              placeholder = "Materia o tag",
              enabled = !saving,
              clearDroplet = true,
            )
          }
        }
      }
      item {
        FluidTextField(
          value = description,
          onValueChange = {
            description = it
            onEdit()
          },
          modifier = Modifier.fillMaxWidth(),
          label = "Dettagli",
          enabled = !saving,
          singleLine = false,
          minLines = 2,
          showClearButton = true,
          clearDroplet = true,
        )
      }
      item {
        val formError = titleError ?: dateError
          ?: "Impossibile salvare l'evento.".takeIf { saveState == FluidActionState.Failed }
        if (formError != null) {
          Text(
            text = formError,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(bottom = 8.dp),
          )
        }
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
          verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        ) {
          FluidButton(
            text = "Annulla",
            onClick = onDismiss,
            style = FluidButtonStyle.Plain,
            enabled = !saving,
          )
          FluidDropletActionButton(
            label = "Salva",
            pendingLabel = "Salvataggio…",
            errorLabel = "Riprova",
            icon = FluidIcons.Save,
            state = saveState,
            modifier = saveModifier,
            style = FluidGlassButtonStyle.Prominent,
            onClick = {
              if (title.isBlank() || date.toLocalDateOrNull() == null) {
                validationAttempts++
              } else {
                val chosenSubject = if (otherSubject) subject else selectedSubject.orEmpty()
                onSave(title, description, chosenSubject, date, time, category)
              }
            },
          )
        }
      }
    }
  }

  if (showTimePicker) {
    // Al passo della ruota, cosi' quello che si conferma e' quello che si vede.
    var picked by remember {
      val start = time.toLocalTimeOrNull() ?: LocalTime.of(14, 30)
      mutableStateOf(start.withMinute(start.minute / FormMinuteStep * FormMinuteStep))
    }
    FluidAlert(
      onDismissRequest = { showTimePicker = false },
      title = "Ora",
      actions = buildList {
        if (time.isNotBlank()) {
          add(
            FluidAlertAction("Rimuovi", {
              time = ""
              onEdit()
              showTimePicker = false
            }),
          )
        }
        add(FluidAlertAction("Annulla", { showTimePicker = false }))
        add(
          FluidAlertAction(
            "Conferma",
            {
              time = String.format(italianLocale, "%02d:%02d", picked.hour, picked.minute)
              onEdit()
              showTimePicker = false
            },
            FluidAlertAction.Emphasis.Preferred,
          ),
        )
      },
      content = {
        FluidTimeWheel(
          time = picked,
          onTimeChange = { picked = it },
          modifier = Modifier.fillMaxWidth(),
          use24Hour = true,
          minuteInterval = FormMinuteStep,
        )
      },
    )
  }
}

private const val SubjectChipPrefix = "s:"
private const val FormMinuteStep = 5
private const val OtherSubjectChip = "other"
private val formDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM", italianLocale)

private fun sameSubject(a: String, b: String): Boolean =
  b.isNotBlank() && (a.equals(b, ignoreCase = true) || (SubjectKeys.keyOf(a) != null && SubjectKeys.keyOf(a) == SubjectKeys.keyOf(b)))

/** Le schede del modulo: l'evento personale si chiama «Evento», come quello del registro. */
private fun formCategoryLabel(category: AgendaCategory): String =
  if (category == AgendaCategory.CUSTOM) "Evento" else categoryLabel(category)

private fun titlePlaceholder(category: AgendaCategory): String = when (category) {
  AgendaCategory.ASSESSMENT -> "Es. Verifica sul capitolo 4"
  AgendaCategory.HOMEWORK -> "Es. Esercizi pag. 112"
  else -> "Es. Uscita al museo"
}

/**
 * Quante righe di titolo una voce d'agenda mostra in lista. Il registro manda a volte un paragrafo
 * intero come titolo di un compito, e la lista diventava una pagina da leggere.
 */
private const val AgendaRowTitleMaxLines = 3

private data class AgendaEntry(
  val id: String,
  val title: String,
  val subtitle: String,
  val detail: String?,
  val subject: String?,
  val teacher: String?,
  val date: LocalDate?,
  val time: String?,
  val category: AgendaCategory,
  val sharePayload: String?,
  val createdAt: String?,
  val history: List<AgendaItemVersion>,
  /** Un compito segnato come svolto: resta visibile, ma attenuato. */
  val done: Boolean = false,
)

/** Cosa apre il modulo evento: il giorno di partenza e, in modifica, l'evento personale. */
private data class EventFormRequest(val date: LocalDate, val editing: CustomEvent?)

/** Quanto si attenua una riga gia' svolta: si legge ancora, ma non chiama piu'. */
private const val AgendaDoneAlpha = 0.6f

/** I tipi che si possono dare a un impegno, nell'ordine delle schede: Compito, Verifica, Evento. */
private val UserSelectableAgendaCategories = listOf(
  AgendaCategory.HOMEWORK,
  AgendaCategory.ASSESSMENT,
  AgendaCategory.EVENT,
)

private fun AgendaUiState.toAgendaEntries(): List<AgendaEntry> = buildList {
  addAll(items.map {
    AgendaEntry(
      id = it.id,
      title = it.title,
      subtitle = it.subtitle,
      detail = it.detail,
      subject = it.subject,
      teacher = it.teacher,
      date = it.date.toLocalDateOrNull(),
      time = it.time,
      category = it.category,
      sharePayload = it.sharePayload,
      createdAt = it.createdAt,
      history = it.history,
      done = it.done,
    )
  })
}.filter { it.date != null }
  .sortedWith(compareBy<AgendaEntry> { it.date }.thenBy(nullsLast()) { agendaExplicitTime(it.time) })

/** Rosso la verifica, arancio il compito, l'accento l'evento: gli stessi colori di barra e segni. */
private fun categoryTone(category: AgendaCategory): FluidTone {
  return when (category) {
    AgendaCategory.HOMEWORK -> FluidTone.Warning
    AgendaCategory.ASSESSMENT -> FluidTone.Danger
    AgendaCategory.LESSON -> FluidTone.Neutral
    AgendaCategory.EVENT,
    AgendaCategory.CUSTOM,
    -> FluidTone.Primary
  }
}

private fun categoryLabel(category: AgendaCategory): String {
  return when (category) {
    AgendaCategory.LESSON -> "Lezione"
    AgendaCategory.HOMEWORK -> "Compito"
    AgendaCategory.ASSESSMENT -> "Verifica"
    AgendaCategory.EVENT -> "Evento"
    AgendaCategory.CUSTOM -> "Evento personale"
  }
}

@Composable
fun AgendaDetailRoute(
  entryId: String,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  viewModel: AgendaViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val saveState by viewModel.eventSaveState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  var editing by rememberSaveable { mutableStateOf(false) }
  var choosingCategory by rememberSaveable { mutableStateOf(false) }
  var confirmDelete by remember { mutableStateOf(false) }
  val entry = remember(state.items, state.customEvents, entryId) {
    state.toAgendaEntries().firstOrNull { it.id == entryId }
  }
  val customEvent = remember(state.customEvents, entryId) { state.customEvents.firstOrNull { it.id == entryId } }
  val subjects = remember(state.items) { agendaSubjects(state.items.mapNotNull { it.subject }) }

  LaunchedEffect(saveState) {
    if (saveState == FluidActionState.Succeeded) {
      editing = false
      viewModel.dismissEventSaved()
    }
  }

  if (entry == null) {
    FluidScreen(
      title = "Dettaglio agenda",
      modifier = modifier,
      onBack = onBack,
    ) {
      item(key = "agenda-detail-missing") {
        FluidEmptyState(
          title = "Voce non disponibile",
          detail = "L'elemento potrebbe essere stato rimosso o non ancora sincronizzato.",
        )
      }
    }
    return
  }

  PublishAriaPage(
    remember(entry) {
      AriaPublishedPage(
        title = entry.title.ifBlank { "Dettaglio agenda" },
        kind = "agenda_detail",
        address = null,
        lines = listOfNotNull(
          entry.date?.toString()?.let { "Data: $it" },
          entry.subject?.takeIf(String::isNotBlank)?.let { "Materia: $it" },
          entry.teacher?.takeIf(String::isNotBlank)?.let { "Docente: $it" },
          entry.detail?.takeIf(String::isNotBlank)?.take(1200)
            ?: entry.subtitle.takeIf(String::isNotBlank)?.take(1200),
        ),
        // F8.123: gli impegni scolastici scritti da docenti contengono testo esterno.
        untrusted = entry.category != AgendaCategory.CUSTOM,
      )
    },
  )

  val review = rememberAssessmentReview(entry, viewModel)
  // Un evento scritto da te si cambia per intero dal modulo; uno del registro cambia solo tipo.
  val changeCategory: () -> Unit = {
    if (customEvent != null) {
      viewModel.resetEventSaveState()
      editing = true
    } else {
      choosingCategory = true
    }
  }

  // Lo stesso ordine del pop-up [AgendaDetailContent], e ogni fatto una volta sola.
  val headerSubtitle = entry.subject?.takeIf(String::isNotBlank)?.asReadableSubject() ?: entry.subtitle
  Box(modifier = modifier.fillMaxSize()) {
    val edit: () -> Unit = {
      viewModel.resetEventSaveState()
      editing = true
    }
    DetailScreen(
      ambient = FeatureIdentity.Agenda.ambient(),
      title = "Dettaglio agenda",
      onBack = onBack,
      toolbar = {
        agendaDetailActions(
          onShare = { allowLeaving(); shareEntry(context, entry) },
          onEdit = edit.takeIf { customEvent != null },
          onDelete = { confirmDelete = true }.takeIf { customEvent != null },
        )
      },
      hero = {
        AgendaDetailHeader(entry = entry, subtitle = headerSubtitle, onChangeCategory = changeCategory)
      },
      secondary = {
        val timeline = remember(entry) { entry.changeTimeline() }
        if (timeline.isNotEmpty()) {
          ChangeTimeline(entries = timeline, detectedAtLabel = { it.toReadableDateTime() })
          FluidListDivider()
        }
        AgendaDetailFacts(entry, headerSubtitle)
        review?.takeUnless { it.isEmpty }?.let { AssessmentReviewCard(it) }
        entry.detail?.takeIf { it.isNotBlank() && it != entry.title }?.let { detail ->
          FluidListDivider()
          AgendaDetailText(detail)
        }
      },
    )

    FluidGlassModalPortal(
      item = if (editing) customEvent else null,
      onDismissRequest = {
        if (saveState !is FluidActionState.Working) editing = false
      },
      paneTitle = "Modifica evento",
    ) { event ->
      AddEventContent(
        editing = event,
        subjects = subjects,
        saveState = saveState,
        saveModifier = Modifier,
        onDismiss = { editing = false },
        onEdit = viewModel::clearEventSaveFailure,
        onSave = { title, description, subject, eventDate, time, category ->
          viewModel.saveCustomEvent(title, description, subject, eventDate, time, category, event)
        },
      )
    }

    FluidGlassModalPortal(
      item = if (choosingCategory && customEvent == null) entry else null,
      onDismissRequest = { choosingCategory = false },
      paneTitle = "Cambia tipo",
    ) { shown ->
      CategoryPickerContent(
        current = shown.category,
        onSelect = { category ->
          if (category != shown.category) viewModel.setCategory(shown.id, category)
          choosingCategory = false
        },
      )
    }
  }

  if (confirmDelete && customEvent != null) {
    FluidAlert(
      onDismissRequest = { confirmDelete = false },
      title = "Eliminare l'evento?",
      message = "«${customEvent.title.ifBlank { "Evento personale" }}» sparira' dalla tua agenda.",
      actions = listOf(
        FluidAlertAction("Annulla", { confirmDelete = false }),
        FluidAlertAction(
          "Elimina",
          {
            confirmDelete = false
            viewModel.deleteCustomEvent(customEvent.id)
            onBack()
          },
          FluidAlertAction.Emphasis.Destructive,
        ),
      ),
    )
  }
}

private fun categoryIcon(category: AgendaCategory): ImageVector {
  return when (category) {
    AgendaCategory.LESSON -> FluidIcons.School
    AgendaCategory.HOMEWORK -> FluidIcons.Checklist
    AgendaCategory.ASSESSMENT -> FluidIcons.PriorityHigh
    AgendaCategory.EVENT -> FluidIcons.Event
    AgendaCategory.CUSTOM -> FluidIcons.EditCalendar
  }
}

private const val AgendaAddActionId = "add"

/** Il flusso e la settimana sono gia' il loro dettaglio: il pannello accanto non c'e'. */
private val AgendaFullWidthSizes = FluidListDetailSizes(detailMin = 100_000.dp)

/**
 * Le misure dell'agenda su uno schermo largo: il calendario e' l'elenco e prende la parte larga, il
 * giorno scelto gli sta accanto. Due pannelli da 840 dp (460 + 380), la stessa soglia del resto
 * dell'app: prima ne servivano 920, e un tablet piccolo in orizzontale restava a una colonna.
 */
private val AgendaPaneSizes = FluidListDetailSizes(
  listMin = 460.dp,
  listMax = 760.dp,
  listFraction = 0.58f,
  detailMin = 380.dp,
)

/** Il giorno come titolo del pannello: senza l'anno quando e' quello in corso, che a 34 punti pesa. */
private fun formatPaneDayHeader(date: LocalDate): String {
  val formatter = if (date.year == LocalDate.now().year) paneDayFormatter else eventDateFormatter
  return date.format(formatter).replaceFirstChar { it.uppercase() }
}

private val paneDayFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", italianLocale)

private fun AgendaEntry.eventDateLabel(): String {
  val resolvedDate = date ?: return listOfNotNull(time).joinToString(" • ")
  return buildList {
    add(resolvedDate.format(eventDateFormatter).replaceFirstChar { it.uppercase() })
    time?.takeIf(String::isNotBlank)?.let(::add)
  }.joinToString(" • ")
}

private fun AgendaEntry.createdAtLabel(): String? {
  val value = createdAt?.trim()?.takeIf { it.isNotBlank() } ?: return null
  return runCatching {
    when {
      value.contains("+") || value.endsWith("Z") -> {
        OffsetDateTime.parse(value).toLocalDateTime().format(createdAtFormatter)
      }
      value.contains("T") -> {
        LocalDateTime.parse(value).format(createdAtFormatter)
      }
      else -> LocalDate.parse(value).format(DateTimeFormatter.ofPattern("d MMM yyyy", italianLocale))
    }
  }.getOrElse { value }
}

/** Le modifiche di questo impegno, dalla piu' recente. */
private fun AgendaEntry.changeTimeline(): List<ChangeEntry> = agendaChangeTimeline(
  current = AgendaItemVersion(
    recordedAtEpochMillis = 0L,
    title = title,
    subtitle = subtitle,
    date = date?.toString().orEmpty(),
    time = time,
    detail = detail,
    subject = subject,
    teacher = teacher,
    category = category,
    sharePayload = sharePayload,
    createdAt = createdAt,
  ),
  newestFirst = history,
)

private fun Long.toReadableDateTime(): String {
  return Instant.ofEpochMilli(this)
    .atZone(ZoneId.systemDefault())
    .toLocalDateTime()
    .format(createdAtFormatter)
}

private fun shareEntry(context: android.content.Context, entry: AgendaEntry) {
  entry.sharePayload?.takeIf { it.isNotBlank() }?.let { payload ->
    val intent = Intent(Intent.ACTION_SEND)
      .setType("text/plain")
      .putExtra(Intent.EXTRA_TEXT, payload)
    context.startActivity(Intent.createChooser(intent, "Condividi evento"))
  }
}

/** Material DatePicker stores calendar dates at midnight UTC, independent of the device's zone. */
internal fun LocalDate.toEpochMillis(): Long {
  return atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
}

internal fun millisToLocalDate(value: Long): LocalDate {
  return java.time.Instant.ofEpochMilli(value)
    .atZone(ZoneOffset.UTC)
    .toLocalDate()
}

internal fun initialAgendaDateToSelect(requestedDate: String?, consumedDate: String?): LocalDate? =
  requestedDate?.takeUnless { it == consumedDate }?.toLocalDateOrNull()

internal fun initialAgendaRequestToOpen(
  requestedAgendaId: String?,
  consumedAgendaId: String?,
  availableItems: List<AgendaItem>,
): String? = requestedAgendaId
  ?.takeIf { it.isNotBlank() && it != consumedAgendaId }
  ?.takeIf { id -> availableItems.any { it.id == id && it.date.toLocalDateOrNull() != null } }

private fun String.toLocalDateOrNull(): LocalDate? {
  return runCatching { LocalDate.parse(this) }.getOrNull()
}

private fun String.toLocalTimeOrNull(): LocalTime? {
  return runCatching { LocalTime.parse(this) }.getOrNull()
}
