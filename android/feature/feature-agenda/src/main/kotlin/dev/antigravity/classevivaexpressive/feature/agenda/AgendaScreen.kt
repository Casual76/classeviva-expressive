package dev.antigravity.classevivaexpressive.feature.agenda

import android.content.Intent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ChangeTimeline
import dev.antigravity.classevivaexpressive.core.designsystem.theme.AriaPublishedPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureHero
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAriaOpener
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
import dev.antigravity.classevivaexpressive.core.designsystem.theme.timeGridRange
import dev.antigravity.classevivaexpressive.core.designsystem.theme.toFluid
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
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.ViewPreferencesRepository
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidColumnsDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationPreset
import dev.antigravity.fluidengine.ui.fluid.FluidContainerScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidDetailContent
import dev.antigravity.fluidengine.ui.fluid.FluidFullScreenConfirmation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroup
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupItem
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupSeparator
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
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
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSelect
import dev.antigravity.fluidengine.ui.fluid.FluidSelectOption
import dev.antigravity.fluidengine.ui.fluid.FluidSweepOrigin
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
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
import dev.antigravity.fluidengine.ui.fluid.icons.ChevronLeft
import dev.antigravity.fluidengine.ui.fluid.icons.ChevronRight
import dev.antigravity.fluidengine.ui.fluid.icons.EditCalendar
import dev.antigravity.fluidengine.ui.fluid.icons.Event
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.PriorityHigh
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.Save
import dev.antigravity.fluidengine.ui.fluid.icons.School
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.fluid.rememberCurrentDate
import dev.antigravity.fluidengine.ui.fluid.rememberFluidToolbarTransitionSource
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidSyncNotice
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private val italianLocale: Locale = Locale.forLanguageTag("it-IT")
private val calendarHeaderFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", italianLocale)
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
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AgendaUiState())

  /**
   * L'orario della settimana, sotto gli impegni nella vista Settimana. Raccolto solo dalla
   * settimana: il mese e il dettaglio di un impegno non lo pagano.
   */
  val timetable: StateFlow<TimetableTemplate> = lessonsRepository.observeTimetableTemplate()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TimetableTemplate())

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgendaRoute(
  initialAgendaId: String? = null,
  initialDate: String? = null,
  onOpenEntry: ((String) -> Unit)? = null,
  modifier: Modifier = Modifier,
  viewModel: AgendaViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  var showDialog by rememberSaveable { mutableStateOf(false) }
  val saveState by viewModel.eventSaveState.collectAsStateWithLifecycle()
  var saveOrigin by remember { mutableStateOf<FluidSweepOrigin?>(null) }
  val sweepController = LocalFluidSweepController.current
  val rootConfirmation = LocalFluidConfirmationState.current
  val saveButtonKey = remember { Any() }
  val modalHost = LocalFluidGlassModalHostState.current
  var selectedEntry by remember { mutableStateOf<AgendaEntry?>(null) }
  var categoryEntry by remember { mutableStateOf<AgendaEntry?>(null) }
  // L'evento personale che il modulo sta modificando; null quando il modulo ne crea uno nuovo.
  var editingEventId by rememberSaveable { mutableStateOf<String?>(null) }
  var deletingEvent by remember { mutableStateOf<CustomEvent?>(null) }
  var detailOrigin by remember { mutableStateOf<Rect?>(null) }
  val addSource = rememberFluidToolbarTransitionSource(AgendaAddActionId)
  val initialDateValue = remember(initialDate) {
    initialDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now()
  }
  var selectedMonthText by rememberSaveable(initialDateValue) { mutableStateOf(YearMonth.from(initialDateValue).toString()) }
  var selectedDateText by rememberSaveable(initialDateValue) { mutableStateOf(initialDateValue.toString()) }
  var consumedInitialDate by rememberSaveable { mutableStateOf<String?>(null) }
  var consumedInitialAgendaId by rememberSaveable { mutableStateOf<String?>(null) }

  val selectedMonth = remember(selectedMonthText) { YearMonth.parse(selectedMonthText) }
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
  val subjects = remember(entries) {
    entries.mapNotNull { it.subject?.trim()?.takeIf(String::isNotEmpty) }
      .distinct()
      .sortedWith(String.CASE_INSENSITIVE_ORDER)
  }

  val entriesByDate = remember(entries) {
    entries.mapNotNull { entry -> entry.date?.let { it to entry } }
      .groupBy({ it.first }, { it.second })
  }
  val monthEntriesByDate = remember(entriesByDate, selectedMonth) {
    entriesByDate.filterKeys { YearMonth.from(it) == selectedMonth }
  }
  val monthCommitments = remember(monthEntriesByDate) {
    monthEntriesByDate.values.sumOf { day -> day.count { it.category != AgendaCategory.LESSON } }
  }
  // La settimana, su uno schermo largo abbastanza da darle sette colonne leggibili. La scelta si
  // salva e torna alla prossima apertura; quella appena fatta vale subito, senza aspettare il disco.
  var weekModeOverride by rememberSaveable { mutableStateOf<Boolean?>(null) }
  val weekMode = weekModeOverride ?: state.weekMode
  val weekDays = remember(selectedDate) {
    val monday = selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    (0L..6L).map(monday::plusDays)
  }
  val weekCommitments = remember(entriesByDate, weekDays) {
    weekDays.sumOf { day -> entriesByDate[day].orEmpty().count { it.category != AgendaCategory.LESSON } }
  }
  val selectedDayEntries = remember(entriesByDate, selectedDate) {
    entriesByDate[selectedDate].orEmpty()
      .filter { it.category != AgendaCategory.LESSON }
  }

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
      selectedMonthText = YearMonth.from(date).toString()
      selectedDateText = date.toString()
    }
    if (initialAgendaRequestToOpen(initialAgendaId, consumedInitialAgendaId, state.items) != null) {
      entries.firstOrNull { it.id == initialAgendaId }?.let { entry ->
        consumedInitialAgendaId = initialAgendaId
        entry.date?.let {
          selectedMonthText = YearMonth.from(it).toString()
          selectedDateText = it.toString()
        }
        selectedEntry = entry
      }
    }
  }

  val facetToday = rememberCurrentDate()
  val goToToday: () -> Unit = {
    selectedMonthText = YearMonth.from(facetToday).toString()
    selectedDateText = facetToday.toString()
  }
  val titleFacets = remember(state.items, facetToday) {
    buildAgendaFacets(state.items, facetToday)
  }
  val nextAssessment = remember(state.items, facetToday) {
    upcomingAssessment(state.items, facetToday)
  }

  // Gli impegni del giorno scelto: sotto il calendario su un telefono, nel pannello accanto su
  // uno schermo largo. Scritti una volta sola, cosi' le due pagine non possono divergere.
  // `inPane`: accanto al calendario un impegno si apre come pop-up dalla sua riga invece di
  // spingere una pagina intera — la pagina, larga quanto il tablet, avrebbe coperto il calendario
  // da cui lo si era scelto.
  val dayEntries: LazyListScope.(List<AgendaEntry>, Boolean) -> Unit = { dayList, inPane ->
    if (dayList.isEmpty()) {
      item {
        FluidEmptyState(
          title = "Nulla di pianificato",
          detail = "Non ci sono compiti, verifiche o eventi per questa data.",
        )
      }
    } else {
      fluidGlassGroups(dayList) { entry ->
        var rowBounds by remember { mutableStateOf<Rect?>(null) }
        AgendaEntryRow(
          entry = entry,
          modifier = Modifier.fluidExpandOrigin { rowBounds = it },
          onClick = {
            detailOrigin = rowBounds
            if (onOpenEntry != null && !inPane) onOpenEntry(entry.id) else selectedEntry = entry
          },
          // Era un onLongClick che condivideva e basta, senza dirlo: la stessa pressione ora
          // apre un menu che dice cosa sa fare.
          onLongClick = null,
          contextActions = {
            val customEvent = customEventsById[entry.id]
            buildList {
              add(
                FluidContextAction(
                  label = "Dettagli",
                  icon = categoryIcon(entry.category),
                  onClick = {
                    detailOrigin = rowBounds
                    if (onOpenEntry != null && !inPane) onOpenEntry(entry.id) else selectedEntry = entry
                  },
                ),
              )
              if (customEvent != null) {
                // Un evento scritto da te si cambia per intero, tipo compreso: «Cambia tipo…» qui
                // sarebbe una modifica a meta'.
                add(FluidContextAction(label = "Modifica", icon = FluidIcons.Edit, onClick = { startEditing(customEvent) }))
              } else {
                add(
                  FluidContextAction(
                    label = "Cambia tipo…",
                    icon = FluidIcons.EditCalendar,
                    onClick = { categoryEntry = entry },
                  ),
                )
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

  // Su uno schermo largo il mese sta a sinistra, largo, e il giorno scelto accanto: e' il contrario
  // di un elenco+dettaglio qualunque, perche' qui la cosa che vuole spazio e' il calendario, e il
  // giorno e' una colonna di impegni.
  Box(modifier = modifier.fillMaxSize()) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
      // Sette colonne strette spezzano le parole a meta' ("Romantici-smo"): la settimana si offre solo
      // quando ogni giorno ha una colonna da ~130 dp, di piu' col testo grande, e ruotando o stringendo
      // la finestra si torna al mese senza perdere la scelta. Un tablet in verticale resta sul mese.
      val weekCapable = maxWidth >= AgendaWeekMinWidth * LocalDensity.current.fontScale
      val showWeek = weekMode && weekCapable
      FluidListDetailScaffold(
        ambient = FeatureIdentity.Agenda.ambient(),
        // La settimana e' gia' il dettaglio di sette giorni: prende tutta la larghezza, senza il
        // pannello accanto. Lo stesso elenco, spostato e non ricomposto, quindi niente salti.
        sizes = if (showWeek) AgendaWeekSizes else AgendaPaneSizes,
        list = { twoPane ->
          FluidScreen(
            title = "Agenda",
            contentMaxWidth = if (showWeek) FluidColumnsDefaults.WideContentMaxWidth else FluidScreenDefaults.ContentMaxWidth,
            ambient = FeatureIdentity.Agenda.ambient(),
            subtitle = state.syncStatus.lastSyncLabel(),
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
            // Whatever the sync could not deliver, said where the missing data would have been. Reserved
            // only when there is something to say, so an ordinary page keeps its first item at the top.
            if (state.syncStatus.noticeMessage() != null) {
              item {
                FluidSyncNotice(status = state.syncStatus.toFluid(), onRetry = viewModel::refresh)
              }
            }
            // Il primo fatto della pagina quando c'e', e assente quando non c'e' niente da dire. Rosso
            // perche' e' la stessa famiglia del tono delle verifiche e del segno che portano nel calendario.
            val heroBand: @Composable () -> Unit = {
              FeatureHero(
                identity = FeatureIdentity.Agenda,
                // Le date della settimana le dice gia' la testata con le frecce, subito sotto.
                eyebrow = if (showWeek) {
                  if (facetToday in weekDays) "Questa settimana" else "Settimana"
                } else {
                  selectedMonth.format(calendarHeaderFormatter).replaceFirstChar { it.uppercase() }
                },
                // Accanto c'e' gia' il giorno con i suoi impegni contati nella testata: la fascia allora
                // conta il mese, che e' la cosa che il calendario sotto mostra.
                value = when {
                  showWeek -> weekCommitments
                  twoPane -> monthCommitments
                  else -> selectedDayEntries.size
                }.toString(),
                label = when {
                  showWeek -> if (weekCommitments == 1) "impegno nella settimana" else "impegni nella settimana"
                  twoPane -> if (monthCommitments == 1) "impegno nel mese" else "impegni nel mese"
                  selectedDayEntries.size == 1 -> "impegno nel giorno"
                  else -> "impegni nel giorno"
                },
                icon = FluidIcons.CalendarMonth,
              )
            }
            val assessmentCard: (@Composable () -> Unit)? = nextAssessment?.let { assessment ->
              {
                FluidVividCard(
                  colors = dangerVividColors(),
                  onClick = { selectedDateText = assessment.date.toString() },
                ) {
                  Text(
                    text = "PROSSIMA VERIFICA",
                    style = FluidTextStyles.uppercaseCaption,
                    color = LocalContentColor.current.copy(alpha = 0.75f),
                  )
                  Spacer(modifier = Modifier.height(4.dp))
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Bottom,
                  ) {
                    Text(
                      text = upcomingAssessmentWhen(assessment.daysAway),
                      style = MaterialTheme.typography.headlineSmall,
                      fontWeight = FontWeight.Bold,
                    )
                    Text(
                      text = assessment.subject ?: assessment.title,
                      modifier = Modifier
                        .weight(1f)
                        .padding(bottom = 3.dp),
                      style = MaterialTheme.typography.titleMedium,
                      fontWeight = FontWeight.SemiBold,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  if (assessment.subject != null && assessment.title.isNotBlank()) {
                    Text(
                      text = assessment.title,
                      style = MaterialTheme.typography.bodySmall,
                      color = LocalContentColor.current.copy(alpha = 0.78f),
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
              }
            }
            if ((twoPane || showWeek) && assessmentCard != null) {
              // Accanto al calendario la colonna e' larga il doppio di un telefono: la fascia e la prossima
              // verifica stanno sulla stessa riga, e il mese intero entra senza scorrere.
              item(key = "agenda:header-row") {
                Row(
                  modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  Box(modifier = Modifier.weight(1f).fillMaxHeight()) { heroBand() }
                  Box(modifier = Modifier.weight(1f).fillMaxHeight()) { assessmentCard() }
                }
              }
            } else {
              item { heroBand() }
              if (assessmentCard != null) {
                item(key = "agenda:next-assessment") { assessmentCard() }
              }
            }
            if (weekCapable) {
              item(key = "agenda:mode") {
                Box(modifier = Modifier.widthIn(max = 360.dp)) {
                  FluidGlassTabs(
                    options = listOf(AgendaModeMonth, AgendaModeWeek),
                    selected = if (showWeek) AgendaModeWeek else AgendaModeMonth,
                    onSelect = {
                      val week = it == AgendaModeWeek
                      weekModeOverride = week
                      viewModel.setWeekMode(week)
                    },
                    label = { it },
                  )
                }
              }
            }
            if (showWeek) {
              item(key = "agenda:week-header") {
                PeriodHeader(
                  label = weekRangeLabel(weekDays.first(), weekDays.last()),
                  previousLabel = "Settimana precedente",
                  nextLabel = "Settimana successiva",
                  onToday = goToToday,
                  onPrevious = {
                    val previous = selectedDate.minusWeeks(1)
                    selectedDateText = previous.toString()
                    selectedMonthText = YearMonth.from(previous).toString()
                  },
                  onNext = {
                    val next = selectedDate.plusWeeks(1)
                    selectedDateText = next.toString()
                    selectedMonthText = YearMonth.from(next).toString()
                  },
                )
              }
              item(key = "agenda:week-grid") {
                // Raccolto qui e non in cima: il mese e il dettaglio di un impegno non pagano l'orario.
                val timetable by viewModel.timetable.collectAsStateWithLifecycle()
                WeekAgendaGrid(
                  days = weekDays,
                  entriesByDate = entriesByDate,
                  timetable = timetable,
                  onOpen = { entry, origin ->
                    detailOrigin = origin
                    selectedEntry = entry
                  },
                )
              }
            } else {
              item {
                MonthHeader(
                  month = selectedMonth,
                  onToday = goToToday,
                  onPrevious = {
                    val previous = selectedMonth.minusMonths(1)
                    selectedMonthText = previous.toString()
                    selectedDateText = previous.atDay(selectedDate.dayOfMonth.coerceAtMost(previous.lengthOfMonth())).toString()
                  },
                  onNext = {
                    val next = selectedMonth.plusMonths(1)
                    selectedMonthText = next.toString()
                    selectedDateText = next.atDay(selectedDate.dayOfMonth.coerceAtMost(next.lengthOfMonth())).toString()
                  },
                )
              }
              item {
                MonthGrid(
                  month = selectedMonth,
                  entriesByDate = monthEntriesByDate,
                  selectedDate = selectedDate,
                  onSelectDate = { selectedDateText = it.toString() },
                )
              }
              if (!twoPane) {
                item { Spacer(modifier = Modifier.height(8.dp)) }
                item { FluidSectionHeader(formatDayHeader(selectedDate)) }
              }

              if (!twoPane) dayEntries(selectedDayEntries, false)
            }
          }
        },
        detail = {
          FluidDetailContent(
            item = selectedDate,
            order = { it.toEpochDay().toInt() },
          ) { date ->
            val dayItems = entriesByDate[date].orEmpty().filter { it.category != AgendaCategory.LESSON }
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
              dayEntries(dayItems, true)
            }
          }
        },
      )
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
      paneTitle = "Cambia tipo evento",
    ) { entry ->
      val selectCategory: (AgendaCategory) -> Unit = { category ->
        if (category != entry.category) {
          viewModel.setCategory(entry.id, category)
          categoryEntry = null
        }
      }
      Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (entry.category in UserSelectableAgendaCategories) {
          Text("Tipo attuale: ${categoryLabel(entry.category)}", style = MaterialTheme.typography.labelLarge)
          FluidGlassTabs(
            options = UserSelectableAgendaCategories,
            selected = entry.category,
            onSelect = selectCategory,
            label = ::categoryLabel,
          )
        } else {
          FluidSelect(
            options = UserSelectableAgendaCategories.map {
              FluidSelectOption(it, categoryLabel(it), "Usa questo tipo per l'evento", categoryIcon(it))
            },
            selected = null,
            onSelect = selectCategory,
            label = "Tipo evento",
            placeholder = categoryLabel(entry.category),
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }
    }

    PublishAriaPage(
      remember(selectedEntry) {
        selectedEntry?.let { entry ->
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
        }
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

@Composable
private fun MonthHeader(
  month: YearMonth,
  onToday: () -> Unit,
  onPrevious: () -> Unit,
  onNext: () -> Unit,
  modifier: Modifier = Modifier,
) {
  PeriodHeader(
    label = month.format(calendarHeaderFormatter).replaceFirstChar { it.uppercase() },
    previousLabel = "Mese precedente",
    nextLabel = "Mese successivo",
    onToday = onToday,
    onPrevious = onPrevious,
    onNext = onNext,
    modifier = modifier,
  )
}

/** I controlli del calendario si dispongono sotto la data quando manca spazio. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeriodHeader(
  label: String,
  previousLabel: String,
  nextLabel: String,
  onToday: () -> Unit,
  onPrevious: () -> Unit,
  onNext: () -> Unit,
  modifier: Modifier = Modifier,
) {
  FlowRow(
    modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
    verticalArrangement = Arrangement.spacedBy(8.dp),
    itemVerticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.titleMedium,
      color = MaterialTheme.colorScheme.onBackground,
      fontWeight = FontWeight.SemiBold,
    )
    FluidGlassButtonGroup {
      FluidGlassButtonGroupItem(FluidIcons.ChevronLeft, previousLabel, onClick = onPrevious)
      FluidGlassButtonGroupSeparator()
      FluidGlassButtonGroupItem("Oggi", onClick = onToday)
      FluidGlassButtonGroupSeparator()
      FluidGlassButtonGroupItem(FluidIcons.ChevronRight, nextLabel, onClick = onNext)
    }
  }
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
  onOpen: (AgendaEntry, Rect?) -> Unit,
  modifier: Modifier = Modifier,
) {
  val today = rememberCurrentDate()
  val nowState = rememberMinuteTicker()
  val layout = remember(days, entriesByDate, timetable) {
    weekAgendaLayout(days, entriesByDate, timetable.slotsByDay())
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
          text = item.band.subject.asReadableSubject(),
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
): WeekAgendaLayout {
  val events = mutableListOf<TimeGridEvent<AgendaGridItem>>()
  val allDay = days.mapIndexed { index, day ->
    val bands = lessonBands(slotsByDay[day.dayOfWeek].orEmpty())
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
          text = listOfNotNull(entry.time?.takeIf { it.isNotBlank() && it != "00:00" }, categoryLabel(entry.category))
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

/** Lo stesso colore dei segni nelle celle del mese, cosi' un compito e' dello stesso colore ovunque. */
@Composable
private fun categoryMarkColor(category: AgendaCategory): Color = when (category) {
  AgendaCategory.EVENT, AgendaCategory.CUSTOM -> MaterialTheme.colorScheme.tertiary
  AgendaCategory.HOMEWORK -> MaterialTheme.colorScheme.secondary
  AgendaCategory.ASSESSMENT -> MaterialTheme.colorScheme.error
  AgendaCategory.LESSON -> MaterialTheme.colorScheme.outline
}

/** "21 – 27 settembre", o "28 settembre – 4 ottobre" quando la settimana scavalca il mese. */
private fun weekRangeLabel(start: LocalDate, end: LocalDate): String =
  if (start.month == end.month) {
    "${start.dayOfMonth} – ${end.format(dayMonthFormatter)}"
  } else {
    "${start.format(dayMonthFormatter)} – ${end.format(dayMonthFormatter)}"
  }

private val dayMonthFormatter = DateTimeFormatter.ofPattern("d MMMM", italianLocale)
private val weekdayShortFormatter = DateTimeFormatter.ofPattern("EEE", italianLocale)

@Composable
private fun MonthGrid(
  month: YearMonth,
  entriesByDate: Map<LocalDate, List<AgendaEntry>>,
  selectedDate: LocalDate,
  onSelectDate: (LocalDate) -> Unit,
  modifier: Modifier = Modifier,
) {
  val cells = remember(month) { buildCalendarCells(month) }
  val today = rememberCurrentDate()
  val weekdayLabels = listOf("Lun", "Mar", "Mer", "Gio", "Ven", "Sab", "Dom")

  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
      weekdayLabels.forEach { label ->
        Text(
          text = label,
          modifier = Modifier.weight(1f),
          style = MaterialTheme.typography.labelSmall,
          textAlign = TextAlign.Center,
          color = if (label == "Dom") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    cells.chunked(7).forEach { week ->
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        week.forEach { day ->
          CalendarDayCell(
            date = day,
            inMonth = day.month == month.month,
            isToday = day == today,
            selected = day == selectedDate,
            entries = entriesByDate[day].orEmpty(),
            onClick = { onSelectDate(day) },
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

@Composable
private fun CalendarDayCell(
  date: LocalDate,
  inMonth: Boolean,
  isToday: Boolean,
  selected: Boolean,
  entries: List<AgendaEntry>,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isSunday = date.dayOfWeek == DayOfWeek.SUNDAY
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()
  val targetContainerColor = when {
    selected -> MaterialTheme.colorScheme.primary
    isPressed -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f)
    isToday -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    else -> Color.Transparent
  }
  val containerColor by animateColorAsState(
    targetValue = targetContainerColor,
    animationSpec = FluidMotion.color(120),
    label = "calendarDayPressColor",
  )
  val textColor = when {
    selected -> MaterialTheme.colorScheme.onPrimary
    isSunday -> MaterialTheme.colorScheme.primary
    !inMonth -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
    else -> MaterialTheme.colorScheme.onBackground
  }

  Column(
    modifier = modifier
      .height(60.dp)
      .clickable(
        interactionSource = interactionSource,
        indication = null,
        onClick = onClick,
      ),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(3.dp),
  ) {
    Box(
      modifier = Modifier
        .size(32.dp)
        .background(
          color = containerColor,
          shape = ContinuousCornerShape(FluidRadius.Small),
        ),
      contentAlignment = Alignment.Center,
    ) {
      Text(
        text = date.dayOfMonth.toString(),
        color = textColor,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = if (selected || isToday) FontWeight.Bold else FontWeight.Normal,
      )
    }
    Row(
      modifier = Modifier.height(8.dp),
      horizontalArrangement = Arrangement.spacedBy(3.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      val categories = entries.map { it.category }.distinct()
      // Dalla palette, non da due esadecimali. Il verde 2E8B57 e l'arancio FF9800 erano gli unici
      // colori dell'app che non sapevano niente ne' del tema scuro, ne' di Material You, ne'
      // dell'accento scelto in impostazioni: tre puntini che restavano identici mentre tutto il
      // resto della pagina cambiava.
      if (categories.contains(AgendaCategory.EVENT) || categories.contains(AgendaCategory.CUSTOM)) {
        CalendarMark(color = MaterialTheme.colorScheme.tertiary)
      }
      if (categories.contains(AgendaCategory.HOMEWORK)) {
        CalendarMark(color = MaterialTheme.colorScheme.secondary)
      }
      if (categories.contains(AgendaCategory.ASSESSMENT)) {
        CalendarMark(color = MaterialTheme.colorScheme.error)
      }
    }
  }
}

/**
 * Il segno di una famiglia di impegni in una cella del calendario.
 *
 * Una capsula e non un puntino: a cinque dp di diametro i tre colori erano distinguibili solo
 * sapendo gia' quali cercare, ed erano l'indicatore piu' piccolo dell'app a portare
 * l'informazione piu' densa. Con il doppio di superficie la differenza fra il compito e la
 * verifica si vede senza avvicinare lo schermo.
 *
 * Il raggio viene clampato a meta' del lato corto, quindi da `FluidRadius.Small` su un box alto
 * quattro esce una capsula esatta: nessuna forma inventata e nessun `CircleShape` a mano.
 */
@Composable
private fun CalendarMark(color: Color) {
  Box(
    modifier = Modifier
      .size(width = 10.dp, height = 4.dp)
      .background(color = color, shape = ContinuousCornerShape(FluidRadius.Small)),
  )
}

@Composable
private fun AgendaEntryRow(
  entry: AgendaEntry,
  onClick: (() -> Unit)?,
  onLongClick: (() -> Unit)?,
  modifier: Modifier = Modifier,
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
  FluidListRow(
    title = title,
    subtitle = entry.subject ?: entry.subtitle,
    // L'ora, quando c'e'. Il genere lo dice gia' l'etichetta accanto: senza ora l'occhiello
    // ripeteva «Compito» due volte sulla stessa riga.
    eyebrow = entry.time?.takeIf(String::isNotBlank),
    // «Aggiunto: …» resta nel dettaglio: in lista era una data in piu' su ogni riga.
    meta = buildList {
      latestChange?.let { add(changeMetaLabel(it) { millis -> millis.toReadableDateTime() }) }
      entry.detail?.takeIf(String::isNotBlank)?.let(::add)
      entry.teacher?.takeIf(String::isNotBlank)?.let(::add)
    }.joinToString(" / ").ifBlank { null },
    tone = categoryTone(entry.category),
    leading = { FluidIcon(categoryIcon(entry.category), contentDescription = null) },
    // Un'etichetta e non un badge: accanto al titolo quando c'e' posto, sotto quando ruberebbe la
    // riga. Nel badge, con la freccia, lasciava al titolo una colonna di sillabe.
    labels = {
      FluidStatusBadge(
        label = categoryLabel(entry.category),
        tone = if (entry.done) FluidTone.Neutral else categoryTone(entry.category),
      )
      // Un compito gia' svolto resta in agenda ma non deve sembrare ancora aperto.
      if (entry.done) FluidStatusBadge(label = "SVOLTO", tone = FluidTone.Neutral)
    },
    titleMaxLines = titleMaxLines,
    onClick = onClick,
    onLongClick = onLongClick,
    contextActions = contextActions,
    modifier = if (entry.done) modifier.alpha(AgendaDoneAlpha) else modifier,
    animatePress = onClick != null || onLongClick != null,
  )
}

@Composable
private fun AgendaDetailContent(
  entry: AgendaEntry,
  onShare: () -> Unit,
  /** Solo per gli eventi personali: quelli del registro non si modificano da qui. */
  onEdit: (() -> Unit)? = null,
  onDelete: (() -> Unit)? = null,
) {
  val timeline = remember(entry) { entry.changeTimeline() }

  Box {
    LazyColumn(
      modifier = Modifier.fillMaxWidth(),
      contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      // Ogni fatto una volta. Il genere stava nell'occhiello e di nuovo nel badge, la data sotto il
      // titolo e di nuovo in "Data evento", la materia nel sottotitolo e di nuovo in "Materia"; e
      // senza materia il sottotitolo diceva "Agenda", cioe' dove si era gia'.
      val headerSubtitle = entry.subject?.takeIf(String::isNotBlank) ?: entry.subtitle
      item {
        FluidListRow(
          title = entry.title,
          subtitle = headerSubtitle,
          eyebrow = categoryLabel(entry.category),
          tone = categoryTone(entry.category),
          disclosure = false,
        )
      }
      // Cosa e' cambiato, prima di tutto il resto: e' la domanda con cui si apre un impegno che la
      // lista mostra con le parole evidenziate. Stava in fondo, dietro un tasto, sotto «Condividi».
      if (timeline.isNotEmpty()) {
        item {
          ChangeTimeline(entries = timeline, detectedAtLabel = { it.toReadableDateTime() })
        }
      }
      item {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          InfoLine(label = "Data evento", value = entry.eventDateLabel())
          entry.createdAtLabel()?.let { addedAt ->
            InfoLine(label = "Aggiunto", value = addedAt)
          }
          entry.subject?.takeIf { it.isNotBlank() && it != headerSubtitle }?.let { subject ->
            InfoLine(label = "Materia", value = subject)
          }
          entry.teacher?.takeIf(String::isNotBlank)?.let { teacher ->
            InfoLine(label = "Docente", value = teacher)
          }
        }
      }
      // I dettagli solo quando ci sono: una scheda intera per dire che non c'e' niente da leggere
      // era la cosa piu' grande del pop-up.
      entry.detail?.takeIf { it.isNotBlank() && it != entry.title }?.let { detail ->
        item { FluidListDivider() }
        item {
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
      }
      item {
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          // Niente bottone "Chiudi": il popover si congeda con un tocco fuori o col back, e un
          // bottone che duplica il gesto occupava meta' della riga delle azioni.
          if (onEdit != null) {
            FluidButton(
              text = "Modifica",
              onClick = onEdit,
              modifier = Modifier.fillMaxWidth(),
              style = FluidButtonStyle.Tinted,
              leading = { FluidIcon(FluidIcons.Edit, contentDescription = null) },
            )
          }
          FluidButton(
            text = "Condividi",
            onClick = onShare,
            modifier = Modifier.fillMaxWidth(),
            style = FluidButtonStyle.Tinted,
          )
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
      item { Spacer(modifier = Modifier.height(16.dp)) }
    }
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

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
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
  var title by rememberSaveable(formKey) { mutableStateOf(editing?.title.orEmpty()) }
  var description by rememberSaveable(formKey) { mutableStateOf(editing?.description.orEmpty()) }
  var subject by rememberSaveable(formKey) {
    mutableStateOf(editingSubject.takeUnless { it in subjects }.orEmpty())
  }
  var selectedSubject by rememberSaveable(formKey) {
    mutableStateOf<String?>(editingSubject.takeIf { it.isNotEmpty() && it in subjects })
  }
  var category by rememberSaveable(formKey) { mutableStateOf(editing?.category ?: AgendaCategory.CUSTOM) }
  var date by rememberSaveable(formKey) { mutableStateOf(editing?.date ?: initialDate.toString()) }
  var time by rememberSaveable(formKey) { mutableStateOf(editing?.time.orEmpty()) }
  var showDatePicker by rememberSaveable { mutableStateOf(false) }
  var showTimePicker by rememberSaveable { mutableStateOf(false) }
  var validationAttempts by rememberSaveable { mutableStateOf(0) }
  val titleError = "Inserisci un titolo.".takeIf { validationAttempts > 0 && title.isBlank() }
  val dateError = "Seleziona una data valida.".takeIf { validationAttempts > 0 && date.toLocalDateOrNull() == null }
  val saving = saveState is FluidActionState.Working

  Box {
    LazyColumn(
      modifier = Modifier.fillMaxWidth(),
      contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      item {
        Text(
          text = if (editing == null) "Nuovo evento" else "Modifica evento",
          style = MaterialTheme.typography.headlineSmall,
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
          enabled = !saving,
          isError = titleError != null,
          errorTrigger = validationAttempts,
          clearDroplet = true,
        )
      }
      item {
        FluidSelect(
          options = (listOf(AgendaCategory.CUSTOM) + UserSelectableAgendaCategories).map {
            FluidSelectOption(it, categoryLabel(it), icon = categoryIcon(it))
          },
          selected = category,
          onSelect = {
            category = it
            onEdit()
          },
          label = "Tipo evento",
          modifier = Modifier.fillMaxWidth(),
          enabled = !saving,
        )
      }
      if (subjects.isNotEmpty()) {
        item {
          FluidSelect(
            options = listOf(FluidSelectOption<String?>(null, "Materia o tag personalizzato")) +
              subjects.map { FluidSelectOption<String?>(it, it) },
            selected = selectedSubject,
            onSelect = {
              selectedSubject = it
              onEdit()
            },
            label = "Materia",
            placeholder = "Materia o tag personalizzato",
            modifier = Modifier.fillMaxWidth(),
            enabled = !saving,
          )
        }
      }
      if (selectedSubject == null) {
        item {
          FluidTextField(
            value = subject,
            onValueChange = {
              subject = it
              onEdit()
            },
            modifier = Modifier.fillMaxWidth(),
            label = "Materia o tag",
            enabled = !saving,
            clearDroplet = true,
          )
        }
      }
      item {
        FluidListRow(
          title = "Data",
          subtitle = date.toLocalDateOrNull()
            ?.format(eventDateFormatter)
            ?.replaceFirstChar { it.uppercase() }
            ?: date,
          tone = FluidTone.Primary,
          onClick = if (saving) null else ({ showDatePicker = true }),
          animatePress = !saving,
        )
      }
      item {
        FluidListRow(
          title = "Ora",
          subtitle = if (time.isBlank()) "Opzionale" else time,
          tone = FluidTone.Info,
          onClick = if (saving) null else ({ showTimePicker = true }),
          animatePress = !saving,
        )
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
          minLines = 3,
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
                onSave(title, description, selectedSubject ?: subject, date, time, category)
              }
            },
          )
        }
      }
    }
  }

  if (showDatePicker) {
    val datePickerState = rememberDatePickerState(
      initialSelectedDateMillis = date.toLocalDateOrNull()?.toEpochMillis(),
    )
    DatePickerDialog(
      onDismissRequest = { showDatePicker = false },
      confirmButton = {
        FluidButton(
          text = "Seleziona",
          onClick = {
            datePickerState.selectedDateMillis?.let { millis ->
              date = millisToLocalDate(millis).toString()
              onEdit()
            }
            showDatePicker = false
          },
          style = FluidButtonStyle.Plain,
        )
      },
      dismissButton = {
        FluidButton(
          text = "Annulla",
          onClick = { showDatePicker = false },
          style = FluidButtonStyle.Plain,
        )
      },
    ) {
      DatePicker(state = datePickerState)
    }
  }

  if (showTimePicker) {
    val initialTime = time.toLocalTimeOrNull() ?: LocalTime.of(14, 30)
    val timePickerState = rememberTimePickerState(
      initialHour = initialTime.hour,
      initialMinute = initialTime.minute,
      is24Hour = true,
    )
    FluidAlert(
      onDismissRequest = { showTimePicker = false },
      title = "Seleziona orario",
      actions = listOf(
        FluidAlertAction("Rimuovi", {
                time = ""
                onEdit()
                showTimePicker = false
              }),
        FluidAlertAction("Annulla", { showTimePicker = false }),
        FluidAlertAction("Conferma", {
            time = String.format(italianLocale, "%02d:%02d", timePickerState.hour, timePickerState.minute)
            onEdit()
            showTimePicker = false
          }, FluidAlertAction.Emphasis.Preferred),
      ),
      content = { TimePicker(state = timePickerState) },
    )
  }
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

private val UserSelectableAgendaCategories = listOf(
  AgendaCategory.ASSESSMENT,
  AgendaCategory.HOMEWORK,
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
  .sortedWith(compareBy<AgendaEntry> { it.date }.thenBy { it.time ?: "" })

private fun buildCalendarCells(month: YearMonth): List<LocalDate> {
  val firstDay = month.atDay(1)
  val leading = (firstDay.dayOfWeek.value + 6) % 7
  val start = firstDay.minusDays(leading.toLong())
  return (0 until 42).map { start.plusDays(it.toLong()) }
}

private fun categoryTone(category: AgendaCategory): FluidTone {
  return when (category) {
    AgendaCategory.HOMEWORK -> FluidTone.Warning
    AgendaCategory.ASSESSMENT -> FluidTone.Danger
    AgendaCategory.LESSON -> FluidTone.Neutral
    AgendaCategory.EVENT,
    AgendaCategory.CUSTOM,
    -> FluidTone.Success
  }
}

private fun categoryLabel(category: AgendaCategory): String {
  return when (category) {
    AgendaCategory.LESSON -> "Lezione"
    AgendaCategory.HOMEWORK -> "Compito"
    AgendaCategory.ASSESSMENT -> "Verifica"
    AgendaCategory.EVENT -> "Evento"
    AgendaCategory.CUSTOM -> "Personalizzato"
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
  var confirmDelete by remember { mutableStateOf(false) }
  val entry = remember(state.items, state.customEvents, entryId) {
    state.toAgendaEntries().firstOrNull { it.id == entryId }
  }
  val customEvent = remember(state.customEvents, entryId) { state.customEvents.firstOrNull { it.id == entryId } }
  val subjects = remember(state.items) {
    state.items.mapNotNull { it.subject?.trim()?.takeIf(String::isNotEmpty) }
      .distinct()
      .sortedWith(String.CASE_INSENSITIVE_ORDER)
  }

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

  // Lo stesso ordine del pop-up [AgendaDetailContent], e ogni fatto una volta sola: la testata
  // diceva materia, docente e dettagli, e sotto li ripetevano le righe e una scheda «Dettagli» che,
  // vuota, annunciava «Nessuna descrizione completa disponibile».
  val headerSubtitle = entry.subject?.takeIf(String::isNotBlank) ?: entry.subtitle
  Box(modifier = modifier.fillMaxSize()) {
    FluidContainerScaffold(
      ambient = FeatureIdentity.Agenda.ambient(),
      title = "Dettaglio agenda",
      onBack = onBack,
      hero = {
        FluidListRow(
          title = entry.title,
          subtitle = headerSubtitle,
          eyebrow = categoryLabel(entry.category),
          tone = categoryTone(entry.category),
          disclosure = false,
          labels = if (entry.done) {
            { FluidStatusBadge(label = "SVOLTO", tone = FluidTone.Neutral) }
          } else {
            null
          },
          modifier = Modifier.fillMaxWidth(),
        )
      },
      secondary = {
        val timeline = remember(entry) { entry.changeTimeline() }
        if (timeline.isNotEmpty()) {
          ChangeTimeline(entries = timeline, detectedAtLabel = { it.toReadableDateTime() })
          FluidListDivider()
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          InfoLine(label = "Data evento", value = entry.eventDateLabel())
          entry.createdAtLabel()?.let { InfoLine(label = "Aggiunto", value = it) }
          entry.subject?.takeIf { it.isNotBlank() && it != headerSubtitle }?.let { InfoLine(label = "Materia", value = it) }
          entry.teacher?.takeIf(String::isNotBlank)?.let { InfoLine(label = "Docente", value = it) }
        }
        entry.detail?.takeIf { it.isNotBlank() && it != entry.title }?.let { detail ->
          FluidListDivider()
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
            )
          }
        }
        if (customEvent != null) {
          FluidButton(
            text = "Modifica",
            onClick = {
              viewModel.resetEventSaveState()
              editing = true
            },
            style = FluidButtonStyle.Tinted,
            fillWidth = true,
            leading = { FluidIcon(FluidIcons.Edit, contentDescription = null) },
          )
        }
        FluidButton(
          text = "Condividi",
          onClick = { allowLeaving(); shareEntry(context, entry) },
          style = FluidButtonStyle.Tinted,
          fillWidth = true,
        )
        if (customEvent != null) {
          FluidButton(
            text = "Elimina",
            onClick = { confirmDelete = true },
            style = FluidButtonStyle.Plain,
            fillWidth = true,
            leading = { FluidIcon(FluidIcons.Delete, contentDescription = null) },
          )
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

/**
 * Le misure dell'agenda su uno schermo largo: il calendario e' l'elenco, e prende la parte larga.
 * Un mese su sette colonne da cinquanta punti e' un francobollo; da cento e' un calendario.
 */
private const val AgendaAddActionId = "add"
private const val AgendaModeMonth = "Mese"
private const val AgendaModeWeek = "Settimana"
private val AgendaWeekMinWidth = 940.dp

/** In settimana il pannello accanto non c'e': un dettaglio che non entra mai. */
private val AgendaWeekSizes = FluidListDetailSizes(detailMin = 100_000.dp)

private val AgendaPaneSizes = FluidListDetailSizes(
  listMin = 520.dp,
  listMax = 760.dp,
  listFraction = 0.58f,
  detailMin = 400.dp,
)

/** Il giorno come titolo del pannello: senza l'anno quando e' quello in corso, che a 34 punti pesa. */
private fun formatPaneDayHeader(date: LocalDate): String {
  val formatter = if (date.year == LocalDate.now().year) paneDayFormatter else eventDateFormatter
  return date.format(formatter).replaceFirstChar { it.uppercase() }
}

private val paneDayFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", italianLocale)

private fun formatDayHeader(date: LocalDate): String {
  return date.format(eventDateFormatter).replaceFirstChar { it.uppercase() }
}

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
