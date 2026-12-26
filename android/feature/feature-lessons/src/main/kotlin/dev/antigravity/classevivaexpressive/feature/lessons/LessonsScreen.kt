package dev.antigravity.classevivaexpressive.feature.lessons

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.AriaPublishedPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.MinuteSpan
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PeriodNavigator
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PublishAriaPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SubjectBlock
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SubjectRowIcon
import dev.antigravity.classevivaexpressive.core.designsystem.theme.TimeGridCell
import dev.antigravity.classevivaexpressive.core.designsystem.theme.TimeGridDay
import dev.antigravity.classevivaexpressive.core.designsystem.theme.TimeGridEvent
import dev.antigravity.classevivaexpressive.core.designsystem.theme.WeekTimeGrid
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.designsystem.theme.asReadableSubject
import dev.antigravity.classevivaexpressive.core.designsystem.theme.countLabel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.rememberMinuteTicker
import dev.antigravity.classevivaexpressive.core.designsystem.theme.rememberTimeGridMinuteHeight
import dev.antigravity.classevivaexpressive.core.designsystem.theme.subjectPalette
import dev.antigravity.classevivaexpressive.core.designsystem.theme.timeGridRange
import dev.antigravity.classevivaexpressive.core.designsystem.theme.weekLabel
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolCalendar
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDay
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearSelectionPolicy
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.overrideFingerprint
import dev.antigravity.classevivaexpressive.core.domain.model.slotFingerprint
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidColumnsDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassTabs
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidInputErrorPill
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDot
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidProgressBar
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSelect
import dev.antigravity.fluidengine.ui.fluid.FluidSelectOption
import dev.antigravity.fluidengine.ui.fluid.FluidSwipeAction
import dev.antigravity.fluidengine.ui.fluid.FluidSwipeActionsContainer
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import dev.antigravity.fluidengine.ui.fluid.FluidVividCard
import dev.antigravity.fluidengine.ui.fluid.GlassDefaults
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.FluidDropletActionButton
import dev.antigravity.fluidengine.ui.fluid.fluidAccessibilityActions
import dev.antigravity.fluidengine.ui.fluid.fluidExpandOrigin
import dev.antigravity.fluidengine.ui.fluid.fluidGlassGroups
import dev.antigravity.fluidengine.ui.fluid.fluidSwipeActions
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.CheckCircle
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.Save
import dev.antigravity.fluidengine.ui.fluid.rememberCurrentDate
import dev.antigravity.fluidengine.ui.fluid.rememberFluidScreenMetrics
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSwipeState
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAB_TIMETABLE = "Orario"
private const val TAB_HISTORY = "Lezioni svolte"
private val lessonTabs = listOf(TAB_TIMETABLE, TAB_HISTORY)
private val italianLocale: Locale = Locale.forLanguageTag("it-IT")
private val weekdayShortFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d", italianLocale)
private val weekdayLongFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", italianLocale)
private val searchDayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", italianLocale)
private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

private enum class LessonsContentType {
  Message,
  ModeSelector,
  LiveCard,
  DaySelector,
  WeekNavigator,
  SectionHeader,
  EmptyDay,
  Timeline,
  Hint,
  TimetableRow,
}

data class LessonsUiState(
  val lessons: List<Lesson> = emptyList(),
  val timetableTemplate: TimetableTemplate = TimetableTemplate(),
  val lastMessage: String? = null,
  val isRefreshing: Boolean = false,
  /** Lo slot aperto nel foglio unico: dettagli, aula, conferma. */
  val inspectingSlot: TemplateSlot? = null,
  /** Lo slot aperto nella modifica di orario e materia. */
  val editingSlot: TemplateSlot? = null,
  val slotSaveState: FluidActionState = FluidActionState.Idle,
)

private data class DayOption(
  val key: String,
  val label: String,
)

private sealed interface SlotAction {
  val template: TimetableTemplate
  data class Inspecting(val slot: TemplateSlot, override val template: TimetableTemplate) : SlotAction
  data class Editing(val slot: TemplateSlot, override val template: TimetableTemplate) : SlotAction
}

@HiltViewModel
class LessonsViewModel @Inject constructor(
  private val lessonsRepository: LessonsRepository,
) : ViewModel() {
  private val lastMessage = MutableStateFlow<String?>(null)
  private val isRefreshing = MutableStateFlow(false)
  private val slotAction = MutableStateFlow<SlotAction?>(null)
  private val slotSaveState = MutableStateFlow<FluidActionState>(FluidActionState.Idle)
  private val isResettingSlot = MutableStateFlow(false)

  val state = combine(
    combine(
      lessonsRepository.observeLessons(),
      lessonsRepository.observeTimetableTemplate(),
      ::Pair
    ),
    lastMessage,
    isRefreshing,
    slotAction,
    slotSaveState,
  ) { (lessons, timetableTemplate), message, refreshing, action, saveState ->
    LessonsUiState(
      lessons = lessons,
      timetableTemplate = timetableTemplate,
      lastMessage = message,
      isRefreshing = refreshing,
      inspectingSlot = (action as? SlotAction.Inspecting)?.slot,
      editingSlot = (action as? SlotAction.Editing)?.slot,
      slotSaveState = saveState,
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LessonsUiState())

  /** I giorni di chiusura, gli stessi della Home. Null finche' non si sanno: prima di allora non si annuncia «ADESSO». */
  internal val schoolCalendar: StateFlow<SchoolCalendar?> = lessonsRepository.observeSchoolCalendar()
    .catch { emit(SchoolCalendar()) }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

  init {
    requestRefresh(force = false, showIndicator = false)
  }

  fun refresh() {
    requestRefresh(force = true, showIndicator = true)
  }

  fun clearMessage() {
    lastMessage.value = null
  }

  /** Il tocco su uno slot: un foglio solo, con tutto quello che serve per confermarlo. */
  fun openSlot(slot: TemplateSlot, template: TimetableTemplate = state.value.timetableTemplate) {
    if (slotSaveState.value is FluidActionState.Working) return
    slotSaveState.value = FluidActionState.Idle
    slotAction.value = SlotAction.Inspecting(slot, template)
  }

  fun dismissSlot() {
    slotAction.value = null
  }

  fun startEditing(slot: TemplateSlot, template: TimetableTemplate = actionTemplate()) {
    if (slotSaveState.value is FluidActionState.Working || inspectionChanged()) return
    slotSaveState.value = FluidActionState.Idle
    slotAction.value = SlotAction.Editing(slot, template)
  }

  fun dismissEditing() {
    slotAction.value = null
  }

  // Il foglio rilegge il blocco a ogni aggiornamento. Le chiavi del tocco devono essere ancora le sue.
  private fun inspectionChanged(): Boolean {
    val opened = (slotAction.value as? SlotAction.Inspecting)?.template ?: return false
    val shown = state.value.timetableTemplate
    if (opened.sourceSchoolYear == shown.sourceSchoolYear && opened.manualOverrides == shown.manualOverrides) return false
    lastMessage.value = "L’orario è cambiato. Riapri la lezione e riprova."
    slotSaveState.value = FluidActionState.Failed
    return true
  }

  private fun actionTemplate() = slotAction.value?.template ?: state.value.timetableTemplate

  fun saveSlotOverride(original: TemplateSlot, edited: TemplateSlot) {
    val key = actionTemplate().overrideFingerprint(original)
    saveSlotChange(isReset = false) {
      lessonsRepository.saveSlotOverride(key, edited)
    }
  }

  fun confirmSlot(slot: TemplateSlot) {
    confirmSlots(listOf(slot))
  }

  /**
   * Conferma tutti gli slot di un blocco in un gesto: lo scorrimento a destra sulla riga, senza
   * passare dal foglio. Un blocco di due ore e' due slot, e confermarne uno solo lasciava l'altra
   * ora ancora «da confermare» subito sotto.
   */
  fun confirmSlots(slots: List<TemplateSlot>, template: TimetableTemplate = actionTemplate()) {
    updateSlots(slots, template) { it.copy(confirmed = true) }
  }

  /** Solo un cambio esplicito di aula vale per tutto il blocco (vuota la toglie). */
  fun confirmSlotsWithRoom(slots: List<TemplateSlot>, room: String?) {
    val cleaned = room?.trim()?.takeIf(String::isNotBlank)
    if (cleaned == slots.displayRoom()) return confirmSlots(slots)
    updateSlots(slots) { it.copy(confirmed = true, room = cleaned) }
  }

  fun deleteSlotOverride(slot: TemplateSlot) {
    resetSlots(listOf(slot))
  }

  /** Toglie le modifiche a mano (conferma compresa) da tutti gli slot del blocco. */
  fun resetSlots(slots: List<TemplateSlot>) {
    val template = actionTemplate()
    val keys = slots.map { template.overrideFingerprint(it) }.distinct()
    saveSlotChange(isReset = true) {
      keys.forEach { lessonsRepository.deleteSlotOverride(it) }
    }
  }

  private fun updateSlots(
    slots: List<TemplateSlot>,
    template: TimetableTemplate = actionTemplate(),
    transform: (TemplateSlot) -> TemplateSlot,
  ) {
    val changes = slots.distinct().mapNotNull { original ->
      val edited = transform(original)
      if (edited == original) null else template.overrideFingerprint(original) to edited
    }
    if (changes.isEmpty()) {
      if (slotAction.value is SlotAction.Inspecting) slotAction.value = null
      return
    }
    saveSlotChange(isReset = false) {
      changes.forEach { (key, edited) -> lessonsRepository.saveSlotOverride(key, edited) }
    }
  }

  private fun saveSlotChange(isReset: Boolean, change: suspend () -> Unit) {
    if (slotSaveState.value is FluidActionState.Working || isResettingSlot.value || inspectionChanged()) return
    val currentAction = slotAction.value
    if (isReset) {
      isResettingSlot.value = true
    } else {
      slotSaveState.value = FluidActionState.Working()
    }
    viewModelScope.launch {
      try {
        change()
        lastMessage.value = null
        if (slotAction.value == currentAction) slotAction.value = null
        slotSaveState.value = FluidActionState.Idle
      } catch (cancelled: CancellationException) {
        slotSaveState.value = FluidActionState.Idle
        throw cancelled
      } catch (error: Exception) {
        lastMessage.value = error.message ?: "Impossibile aggiornare l'orario."
        if (!isReset) slotSaveState.value = FluidActionState.Failed
      } finally {
        if (isReset) isResettingSlot.value = false
      }
    }
  }

  fun regenerateTemplate(template: TimetableTemplate) {
    val year = template.sourceSchoolYear ?: return
    viewModelScope.launch {
      isRefreshing.value = true
      lessonsRepository.regenerateTimetableTemplate(year)
        .onSuccess { lastMessage.value = "Orario ricalcolato dal tuo storico." }
        .onFailure { lastMessage.value = it.message ?: "Ricalcolo orario fallito." }
      isRefreshing.value = false
    }
  }

  private fun requestRefresh(force: Boolean, showIndicator: Boolean) {
    viewModelScope.launch {
      if (showIndicator) {
        isRefreshing.value = true
      }
      lessonsRepository.refreshLessons(force = force)
        .onFailure { lastMessage.value = it.message ?: "Impossibile aggiornare l'orario." }
      isRefreshing.value = false
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LessonsRoute(
  modifier: Modifier = Modifier,
  onBack: (() -> Unit)? = null,
  viewModel: LessonsViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val schoolCalendar by viewModel.schoolCalendar.collectAsStateWithLifecycle()
  val today = rememberCurrentDate()
  val schoolDay = remember(schoolCalendar, today) { schoolCalendar?.on(today, today) }
  var selectedTab by rememberSaveable { mutableStateOf(TAB_TIMETABLE) }
  var selectedTemplateDayKey by rememberSaveable { mutableStateOf<String?>(null) }
  var selectedHistoryDayKey by rememberSaveable { mutableStateOf<String?>(null) }
  var weekOffset by rememberSaveable { mutableIntStateOf(0) }
  var historyQuery by rememberSaveable { mutableStateOf("") }

  // Lo slot toccato: foglio e modifica nascono dal suo blocco, non dal centro dello schermo.
  var slotOrigin by remember { mutableStateOf<Rect?>(null) }
  val templateListState = rememberLazyListState()
  val historyListState = rememberLazyListState()
  val activeListState = if (selectedTab == TAB_TIMETABLE) templateListState else historyListState
  val scope = rememberCoroutineScope()
  val density = LocalDensity.current

  // Un giorno alla volta: i tasti *scelgono* la giornata visibile e il cambio scivola di lato come
  // ogni altra transizione dell'app.
  val dayMotion = remember { Animatable(0f) }
  fun slideDay(direction: Float) {
    scope.launch {
      dayMotion.snapTo(direction * with(density) { 28.dp.toPx() })
      dayMotion.animateTo(0f, FluidMotion.standard())
    }
  }
  val dayMotionModifier = Modifier.graphicsLayer {
    translationX = dayMotion.value
    alpha = 1f - (abs(dayMotion.value) / 140.dp.toPx()).coerceIn(0f, 0.16f)
  }

  val displayedTemplate = state.timetableTemplate
  val currentTimetable = displayedTemplate.sourceSchoolYear == SchoolYearSelectionPolicy.current(today)
  val templateByDay = remember(displayedTemplate) { displayedTemplate.slotsByDay() }
  // Lo `State` si passa giu' come lambda e non si legge qui: leggerlo nel corpo della schermata
  // ricomporrebbe tutta la lista una volta al minuto per una card e una riga sole.
  val nowState = rememberMinuteTicker()
  val now: () -> LocalTime = remember(nowState) { { nowState.value.toLocalTime() } }
  val visibleDays = remember { stableSchoolDays() }
  val templateDayOptions = remember(visibleDays) {
    visibleDays.map { day -> DayOption(key = day.name, label = day.shortLabel()) }
  }
  val templateDayLabels = remember(templateDayOptions) { templateDayOptions.map(DayOption::label) }
  val templateSections = remember(visibleDays, templateByDay) {
    buildTimetableDaySections(visibleDays, templateByDay)
  }

  val currentWeekStart = remember(weekOffset, today) { schoolWeekStart(weekOffset, today) }
  val historyDays = remember(currentWeekStart) {
    visibleDays.indices.map { currentWeekStart.plusDays(it.toLong()) }
  }
  val historyDayOptions = remember(historyDays) {
    historyDays.map { date ->
      DayOption(
        key = date.toString(),
        label = date.format(weekdayShortFormatter).replaceFirstChar { it.uppercase() },
      )
    }
  }
  val historyDayLabels = remember(historyDayOptions) { historyDayOptions.map(DayOption::label) }
  val historySections = remember(state.lessons, historyDays) {
    buildHistoryDaySections(historyDays, state.lessons)
  }
  // La ricerca guarda tutto l'anno, non la settimana sullo schermo: un argomento si cerca proprio
  // quando non si ricorda quando lo si e' fatto.
  val searching = selectedTab == TAB_HISTORY && historyQuery.isNotBlank()
  val searchSections = remember(state.lessons, historyQuery) {
    if (historyQuery.isBlank()) emptyList() else searchLessonsByDay(state.lessons, historyQuery)
  }
  val searchResultCount = remember(searchSections) { searchSections.sumOf { it.lessons.size } }

  // A null selection follows today across midnight/resume; only an explicit tap pins a day.
  val effectiveTemplateDayKey = resolveSchoolDayKey(
    templateDayOptions.map(DayOption::key), selectedTemplateDayKey, today.dayOfWeek.name,
  )
  val effectiveHistoryDayKey = resolveSchoolDayKey(
    historyDayOptions.map(DayOption::key), selectedHistoryDayKey, today.toString(),
  )

  fun selectTemplateDay(key: String) {
    if (key == effectiveTemplateDayKey) return
    val from = templateDayOptions.indexOfFirst { it.key == effectiveTemplateDayKey }
    val to = templateDayOptions.indexOfFirst { it.key == key }
    selectedTemplateDayKey = key
    slideDay(if (to >= from) 1f else -1f)
  }

  fun selectHistoryDay(key: String) {
    if (key == effectiveHistoryDayKey) return
    val from = historyDayOptions.indexOfFirst { it.key == effectiveHistoryDayKey }
    val to = historyDayOptions.indexOfFirst { it.key == key }
    selectedHistoryDayKey = key
    slideDay(if (to >= from) 1f else -1f)
  }

  fun changeWeek(targetOffset: Int, selectToday: Boolean = false) {
    if (targetOffset == weekOffset) return
    val selectedDay = effectiveHistoryDayKey?.toLocalDateOrNull()?.dayOfWeek ?: DayOfWeek.MONDAY
    val targetStart = schoolWeekStart(targetOffset, today)
    val dayIndex = visibleDays.indexOf(selectedDay).coerceAtLeast(0)
    selectedHistoryDayKey = if (selectToday) null else targetStart.plusDays(dayIndex.toLong()).toString()
    slideDay(if (targetOffset > weekOffset) 1f else -1f)
    weekOffset = targetOffset
  }

  val templateSection = templateSections.firstOrNull { it.day.name == effectiveTemplateDayKey }
    ?: templateSections.firstOrNull()
  val historySection = historySections.firstOrNull { it.date.toString() == effectiveHistoryDayKey }
    ?: historySections.firstOrNull()

  PublishAriaPage(
    remember(selectedTab, historySection) {
      if (selectedTab != TAB_HISTORY || historySection == null) {
        null
      } else {
        AriaPublishedPage(
          title = "Lezioni del ${historySection.date}",
          kind = "lessons_history",
          address = "classevivaexpressive://open/lessons",
          lines = historySection.lessons.take(10).map { lesson ->
            listOfNotNull(
              lesson.subject.takeIf(String::isNotBlank),
              lesson.teacher?.takeIf(String::isNotBlank),
              lesson.topic?.takeIf(String::isNotBlank)?.take(160),
            ).joinToString(" · ")
          },
          untrusted = true,
        )
      }
    },
  )

  val metrics = rememberFluidScreenMetrics()

  Box(modifier = modifier.fillMaxSize()) {
    FluidScreen(
      modifier = Modifier.fillMaxSize(),
      title = "Orario",
      // Largo abbastanza, l'orario e' una settimana intera sotto gli occhi invece di un giorno alla
      // volta coi tasti: e' la forma che ha sul diario, e quella in cui lo si cerca.
      contentMaxWidth = FluidColumnsDefaults.WideContentMaxWidth,
      metrics = metrics,
      ambient = FeatureIdentity.Lessons.ambient(),
      onBack = onBack,
      toolbar = {
        button("refresh", FluidIcons.Refresh, "Aggiorna", viewModel::refresh)
        overflow {
          button("regenerate", FluidIcons.AutoAwesome, "Ricalcola orario", { viewModel.regenerateTemplate(displayedTemplate) })
        }
      },
      search = if (selectedTab == TAB_HISTORY) {
        FluidSearchSpec(
          query = historyQuery,
          onQueryChange = { historyQuery = it },
          placement = FluidSearchPlacement.TopBar,
          prompt = "Cerca lezioni",
        )
      } else {
        null
      },
      listState = activeListState,
      isRefreshing = state.isRefreshing,
      onRefresh = viewModel::refresh,
      horizontalPadding = 20.dp,
      itemSpacing = 18.dp,
    ) {
      if (!state.lastMessage.isNullOrBlank()) {
        item(key = "lessons:message", contentType = LessonsContentType.Message) {
          FluidInlineMessage(
            message = state.lastMessage.orEmpty(),
            title = "Aggiornamento orario",
            tone = FluidTone.Warning,
            onDismiss = viewModel::clearMessage,
          )
        }
      }

      item(key = "lessons:mode", contentType = LessonsContentType.ModeSelector) {
        FluidGlassTabs(
          label = { it },
          options = lessonTabs,
          selected = selectedTab,
          onSelect = { selectedTab = it },
        )
      }

      // Fuori dal `when` sulle schede di proposito: "in cosa sono adesso" e "cosa viene dopo" non
      // dipendono da quale scheda stai leggendo. Fuori dalla giornata di scuola non occupa spazio.
      if (!searching && currentTimetable) {
        item(key = "lessons:live", contentType = LessonsContentType.LiveCard) {
          LiveLessonCard(
            blocksForToday = templateByDay[today.dayOfWeek].orEmpty(),
            schoolDay = schoolDay,
            now = now,
          )
        }
      }

      val weekAtOnce = metrics.columns() >= FluidColumnsDefaults.MaxColumns
      when {
        selectedTab == TAB_TIMETABLE && weekAtOnce -> {
          item(key = "lessons:template:week", contentType = LessonsContentType.TimetableRow) {
            WeekTimetableGrid(
              sections = templateSections,
              timetable = displayedTemplate,
              today = today.dayOfWeek.takeIf { currentTimetable },
              now = now,
              onOpen = { block, bounds -> slotOrigin = bounds; viewModel.openSlot(block.primary, displayedTemplate) },
              onEdit = { block, bounds -> slotOrigin = bounds; viewModel.startEditing(block.primary, displayedTemplate) },
            )
          }
        }

        selectedTab == TAB_TIMETABLE -> {
          item(key = "lessons:template:selector", contentType = LessonsContentType.DaySelector) {
            FluidGlassTabs(
              label = { it },
              options = templateDayLabels,
              selected = templateDayOptions.firstOrNull { it.key == effectiveTemplateDayKey }?.label
                ?: templateDayOptions.first().label,
              onSelect = { label ->
                templateDayOptions.firstOrNull { it.label == label }?.let { selectTemplateDay(it.key) }
              },
            )
          }
          templateSection?.let { section ->
            if (section.blocks.isEmpty()) {
              item(
                key = "lessons:template:${section.day}:empty",
                contentType = LessonsContentType.EmptyDay,
              ) {
                TimelineEmptyDay(
                  message = "Nessuna lezione ricorrente in questa giornata.",
                  modifier = dayMotionModifier,
                )
              }
            } else {
              // Un elemento solo per la giornata: la rail delle ore, i blocchi alti quanto durano e la
              // riga di adesso hanno bisogno della stessa scala verticale, e una lista di righe
              // separate non ce l'ha.
              item(
                key = "lessons:template:${section.day}:timeline",
                contentType = LessonsContentType.Timeline,
              ) {
                DayTimeline(
                  blocks = section.blocks,
                  timetable = displayedTemplate,
                  isToday = currentTimetable && section.day == today.dayOfWeek && schoolDay != SchoolDay.Closed,
                  now = now,
                  onOpen = { block, bounds -> slotOrigin = bounds; viewModel.openSlot(block.primary, displayedTemplate) },
                  onEdit = { block, bounds -> slotOrigin = bounds; viewModel.startEditing(block.primary, displayedTemplate) },
                  onConfirm = { block -> viewModel.confirmSlots(block.allSlots, displayedTemplate) },
                  modifier = dayMotionModifier,
                )
              }
              if (section.blocks.any { it.needsReview(state.timetableTemplate) }) {
                item(
                  key = "lessons:template:${section.day}:hint",
                  contentType = LessonsContentType.Hint,
                ) {
                  Text(
                    text = "Le ore tratteggiate sono da confermare: scorri verso destra o toccale.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = dayMotionModifier.padding(horizontal = 4.dp),
                  )
                }
              }
            }
          }
        }

        searching -> {
          item(key = "lessons:search:header", contentType = LessonsContentType.SectionHeader) {
            FluidSectionHeader(
              title = "Risultati nell'anno",
              detail = when (searchResultCount) {
                0 -> "Nessuna lezione"
                1 -> "1 lezione"
                else -> "$searchResultCount lezioni"
              },
            )
          }
          if (searchSections.isEmpty()) {
            item(key = "lessons:search:empty", contentType = LessonsContentType.EmptyDay) {
              TimelineEmptyDay("Nessuna lezione dell'anno corrisponde alla ricerca.")
            }
          } else {
            searchSections.forEach { section ->
              item(
                key = "lessons:search:${section.date}:header",
                contentType = LessonsContentType.SectionHeader,
              ) {
                FluidSectionHeader(
                  title = section.date.format(searchDayFormatter).replaceFirstChar(Char::uppercase),
                  detail = countLabel(section.lessons.size, "lezione", "lezioni"),
                )
              }
              fluidGlassGroups(
                items = section.lessons,
                key = "lessons:search:${section.date}:group",
              ) { lesson ->
                HistoryLessonRow(lesson = lesson)
              }
            }
          }
        }

        weekAtOnce -> {
          item(key = "lessons:history:week", contentType = LessonsContentType.WeekNavigator) {
            PeriodNavigator(
              label = weekLabel(historyDays.first(), historyDays.last(), today),
              previousLabel = "Settimana precedente",
              nextLabel = "Settimana successiva",
              isCurrent = weekOffset == 0,
              canGoNext = weekOffset < 0,
              onPrevious = { changeWeek(weekOffset - 1) },
              onNext = { if (weekOffset < 0) changeWeek(weekOffset + 1) },
              onToday = { changeWeek(0, selectToday = true) },
              modifier = Modifier.fillMaxWidth(),
            )
          }
          item(key = "lessons:history:week-grid", contentType = LessonsContentType.TimetableRow) {
            WeekHistoryGrid(sections = historySections, today = today)
          }
        }

        else -> {
          item(key = "lessons:history:week", contentType = LessonsContentType.WeekNavigator) {
            PeriodNavigator(
              label = weekLabel(historyDays.first(), historyDays.last(), today),
              previousLabel = "Settimana precedente",
              nextLabel = "Settimana successiva",
              isCurrent = weekOffset == 0,
              canGoNext = weekOffset < 0,
              onPrevious = { changeWeek(weekOffset - 1) },
              onNext = { if (weekOffset < 0) changeWeek(weekOffset + 1) },
              onToday = { changeWeek(0, selectToday = true) },
              modifier = Modifier.fillMaxWidth(),
            )
          }
          item(key = "lessons:history:selector", contentType = LessonsContentType.DaySelector) {
            FluidGlassTabs(
              label = { it },
              options = historyDayLabels,
              selected = historyDayOptions.firstOrNull { it.key == effectiveHistoryDayKey }?.label
                ?: historyDayOptions.first().label,
              onSelect = { label ->
                historyDayOptions.firstOrNull { it.label == label }?.let { selectHistoryDay(it.key) }
              },
            )
          }
          historySection?.let { section ->
            item(
              key = "lessons:history:${section.date}:header",
              contentType = LessonsContentType.SectionHeader,
            ) {
              FluidSectionHeader(
                title = section.date.format(weekdayLongFormatter)
                  .replaceFirstChar(Char::uppercase),
                detail = section.lessons.takeIf { it.isNotEmpty() }
                  ?.let { countLabel(it.size, "lezione", "lezioni") },
                modifier = dayMotionModifier,
              )
            }
            if (section.lessons.isEmpty()) {
              item(
                key = "lessons:history:${section.date}:empty",
                contentType = LessonsContentType.EmptyDay,
              ) {
                TimelineEmptyDay("Nessuna lezione registrata.", modifier = dayMotionModifier)
              }
            } else {
              fluidGlassGroups(
                items = section.lessons,
                key = "lessons:history:${section.date}:group",
              ) { lesson ->
                HistoryLessonRow(
                  lesson = lesson,
                  modifier = dayMotionModifier,
                )
              }
            }
          }
        }
      }
    }
  }

  val knownSubjects = remember(state.lessons, state.timetableTemplate.slots) {
    (state.lessons.map(Lesson::subject) + state.timetableTemplate.slots.map(TemplateSlot::subject))
      .filter(String::isNotBlank).distinct().sortedBy { it.lowercase(italianLocale) }
  }
  val knownTimes = remember(state.timetableTemplate.slots) {
    state.timetableTemplate.slots.flatMap { listOfNotNull(it.time, it.endTime) }
      .mapNotNull { runCatching { LocalTime.parse(it) }.getOrNull() }
      .distinct().sorted().map { it.format(timeFormatter) }
  }
  // Il blocco intero dello slot toccato, letto dall'orario attuale: il foglio mostra e conferma
  // tutte le ore del blocco, e dopo un aggiornamento mostra i dati nuovi invece di quelli del tocco.
  val inspectedBlock = remember(state.inspectingSlot, templateSections) {
    state.inspectingSlot?.let { slot -> findBlockOf(slot, templateSections) }
  }
  // Portali, non sheet: dichiarati sempre, visibili quando c'e' uno slot selezionato. Un portale
  // dentro un `?.let` si smonterebbe alla chiusura e porterebbe via l'animazione di uscita.
  FluidGlassModalPortal(
    item = inspectedBlock,
    onDismissRequest = viewModel::dismissSlot,
    origin = { slotOrigin },
    paneTitle = "Slot orario",
  ) { block ->
    SlotSheetContent(
      block = block,
      timetable = displayedTemplate,
      saveState = state.slotSaveState,
      saveError = state.lastMessage.takeIf { state.slotSaveState == FluidActionState.Failed },
      onConfirm = { room -> viewModel.confirmSlotsWithRoom(block.allSlots, room) },
      onEdit = { viewModel.startEditing(block.primary) },
      onRemoveConfirm = { viewModel.resetSlots(block.allSlots) },
    )
  }

  FluidGlassModalPortal(
    item = state.editingSlot,
    onDismissRequest = viewModel::dismissEditing,
    origin = { slotOrigin },
    paneTitle = "Modifica slot orario",
  ) { slot ->
    EditSlotContent(
      slot = slot,
      subjects = knownSubjects,
      times = knownTimes,
      timetable = displayedTemplate,
      saveState = state.slotSaveState,
      saveError = state.lastMessage.takeIf { state.slotSaveState == FluidActionState.Failed },
      onDismiss = viewModel::dismissEditing,
      onSave = { edited -> viewModel.saveSlotOverride(slot, edited) },
      onReset = { viewModel.deleteSlotOverride(slot) },
    )
  }
}

internal data class TimetableDaySection(
  val day: DayOfWeek,
  val blocks: List<SlotBlock>,
)

internal data class HistoryDaySection(
  val date: LocalDate,
  val lessons: List<Lesson>,
)

internal fun stableSchoolDays(): List<DayOfWeek> = listOf(
  DayOfWeek.MONDAY,
  DayOfWeek.TUESDAY,
  DayOfWeek.WEDNESDAY,
  DayOfWeek.THURSDAY,
  DayOfWeek.FRIDAY,
  DayOfWeek.SATURDAY,
)

internal fun schoolWeekStart(
  weekOffset: Int,
  today: LocalDate = LocalDate.now(),
): LocalDate = today
  .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
  .plusWeeks(weekOffset.toLong())

internal fun resolveSchoolDayKey(options: List<String>, selectedKey: String?, todayKey: String): String? =
  selectedKey?.takeIf { it in options }
    ?: todayKey.takeIf { it in options }
    ?: options.firstOrNull()

internal fun buildTimetableDaySections(
  visibleDays: List<DayOfWeek>,
  slotsByDay: Map<DayOfWeek, List<TemplateSlot>>,
): List<TimetableDaySection> = visibleDays.map { day ->
  TimetableDaySection(
    day = day,
    blocks = slotsByDay[day].orEmpty().mergeIntoBlocks(),
  )
}

/** Il blocco che contiene [slot], o quello alla stessa ora se nel frattempo e' cambiato, o lo slot da solo se non c'e' piu'. */
internal fun findBlockOf(slot: TemplateSlot, sections: List<TimetableDaySection>): SlotBlock {
  val fingerprint = slot.slotFingerprint()
  val blocks = sections.flatMap { it.blocks }
  // Prima lo slot toccato: alla stessa ora ce ne possono essere due.
  return blocks.firstOrNull { slot in it.allSlots }
    ?: blocks.firstOrNull { block -> block.allSlots.any { it.slotFingerprint() == fingerprint } }
    ?: SlotBlock(slot)
}

/**
 * Le lezioni dell'anno che corrispondono a [query] — nella materia (anche come la mostra l'app),
 * nel docente o nell'argomento — raggruppate per giorno, dal piu' recente. Dentro un giorno in
 * ordine d'ora.
 */
internal fun searchLessonsByDay(
  lessons: List<Lesson>,
  query: String,
): List<HistoryDaySection> {
  val term = query.trim()
  if (term.isEmpty()) return emptyList()
  return lessons
    .asSequence()
    .filter { lesson ->
      lesson.subject.contains(term, ignoreCase = true) ||
        lesson.subject.asReadableSubject().contains(term, ignoreCase = true) ||
        lesson.teacher?.contains(term, ignoreCase = true) == true ||
        lesson.topic?.contains(term, ignoreCase = true) == true
    }
    .mapNotNull { lesson -> lesson.date.toLocalDateOrNull()?.let { it to lesson } }
    .groupBy({ it.first }, { it.second })
    .toSortedMap(compareByDescending<LocalDate> { it })
    .map { (date, dayLessons) -> HistoryDaySection(date = date, lessons = dayLessons.sortedBy { it.time }) }
}

internal fun buildHistoryDaySections(
  days: List<LocalDate>,
  lessons: List<Lesson>,
): List<HistoryDaySection> {
  val byDate = HashMap<LocalDate, MutableList<Lesson>>(days.size)
  days.forEach { date -> byDate[date] = mutableListOf() }
  lessons.forEach { lesson ->
    val date = lesson.date.toLocalDateOrNull() ?: return@forEach
    byDate[date]?.add(lesson)
  }
  return days.map { date ->
    HistoryDaySection(
      date = date,
      lessons = byDate[date].orEmpty().sortedBy { it.time },
    )
  }
}

@Composable
private fun TimelineEmptyDay(
  message: String,
  modifier: Modifier = Modifier,
) {
  FluidListRow(
    title = "Giornata libera",
    subtitle = message,
    tone = FluidTone.Neutral,
    modifier = modifier,
  )
}

/* ---------------------------------------------------------------------------------------------- */
/* Timeline proporzionale della giornata                                                          */
/* ---------------------------------------------------------------------------------------------- */

/** Dove sta un blocco rispetto ad adesso, oggi. */
internal enum class BlockPhase { Past, Live, Upcoming }

/** Un blocco sulla timeline: [top] e [height] in «minuti di disegno», non in minuti dell'orologio. */
internal data class DayTimelineEntry(
  val block: SlotBlock,
  val span: MinuteSpan?,
  val top: Int,
  val height: Int,
) {
  val bottom: Int get() = top + height

  fun phaseAt(time: LocalTime): BlockPhase {
    val span = span ?: return BlockPhase.Upcoming
    val minute = time.hour * 60 + time.minute
    return when {
      minute >= span.end -> BlockPhase.Past
      minute >= span.start -> BlockPhase.Live
      else -> BlockPhase.Upcoming
    }
  }
}

/**
 * La giornata disegnata: ogni blocco alto quanto dura (con un minimo leggibile), le pause vere fra
 * un'ora e l'altra, quelle lunghe accorciate. [offsetOf] porta un minuto dell'orologio sulla stessa
 * scala, per la riga di adesso.
 */
internal class DayTimelineLayout(
  val entries: List<DayTimelineEntry>,
  val totalHeight: Int,
) {
  private val timed = entries.filter { it.span != null }

  /** L'ultima ora con un orario: la sua fine chiude la rail. */
  val lastTimed: DayTimelineEntry? get() = timed.lastOrNull()

  /** Il minuto [minute] in minuti di disegno; null prima della prima ora e dopo l'ultima. */
  fun offsetOf(minute: Int): Float? {
    timed.forEachIndexed { index, entry ->
      val span = entry.span ?: return@forEachIndexed
      if (minute < span.start) {
        if (index == 0) return null
        val previous = timed[index - 1]
        val previousEnd = previous.span?.end ?: return entry.top.toFloat()
        val gap = span.start - previousEnd
        if (gap <= 0) return entry.top.toFloat()
        val fraction = (minute - previousEnd).toFloat() / gap
        return previous.bottom + fraction * (entry.top - previous.bottom)
      }
      if (minute < span.end) {
        return entry.top + (minute - span.start).toFloat() / span.minutes * entry.height
      }
    }
    return null
  }
}

/** Sotto questa altezza un blocco non tiene materia e docente: un'ora corta si allunga fin qui. */
internal const val TimelineMinBlockMinutes = 40

/** Una pausa piu' lunga (il pranzo prima del rientro) si disegna lunga cosi' e non di piu'. */
internal const val TimelineMaxGapMinutes = 30

private const val TimelineUntimedGap = 8

internal fun dayTimelineLayout(
  blocks: List<SlotBlock>,
  minBlockMinutes: Int = TimelineMinBlockMinutes,
  maxGapMinutes: Int = TimelineMaxGapMinutes,
): DayTimelineLayout {
  val timed = blocks.mapNotNull { block -> block.span()?.let { block to it } }.sortedBy { it.second.start }
  val untimed = blocks.filter { it.span() == null }
  val entries = mutableListOf<DayTimelineEntry>()
  var cursor = 0
  var previousEnd: Int? = null
  timed.forEach { (block, span) ->
    previousEnd?.let { end -> cursor += (span.start - end).coerceIn(0, maxGapMinutes) }
    val height = max(span.minutes, minBlockMinutes)
    entries += DayTimelineEntry(block, span, cursor, height)
    cursor += height
    previousEnd = max(previousEnd ?: span.end, span.end)
  }
  untimed.forEach { block ->
    if (entries.isNotEmpty()) cursor += TimelineUntimedGap
    entries += DayTimelineEntry(block, null, cursor, minBlockMinutes)
    cursor += minBlockMinutes
  }
  return DayTimelineLayout(entries, cursor)
}

private val TimelineMinuteHeight = 1.4.dp
private val TimelineRailWidth = 50.dp
private val TimelineBlockGap = 4.dp
private const val PastBlockAlpha = 0.62f
private val railNumeric = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum")

/**
 * La giornata dell'orario come un'agenda: le ore a sinistra, ogni lezione alta quanto dura e con la
 * striscia del colore della sua materia, le ore gia' finite oggi attenuate, quella in corso con
 * l'anello e la riga di adesso che attraversa la giornata.
 *
 * Lo stato di uno slot si dice con due segni e nessuna parola: il bordo tratteggiato ambra per le ore
 * che l'app ha dedotto e vanno confermate, la spunta per quelle confermate. Scorrere a destra conferma
 * subito, toccare apre il foglio unico, tenere premuto apre la modifica.
 */
@Composable
private fun DayTimeline(
  blocks: List<SlotBlock>,
  timetable: TimetableTemplate,
  isToday: Boolean,
  now: () -> LocalTime,
  onOpen: (SlotBlock, Rect?) -> Unit,
  onEdit: (SlotBlock, Rect?) -> Unit,
  onConfirm: (SlotBlock) -> Unit,
  modifier: Modifier = Modifier,
) {
  val layout = remember(blocks) { dayTimelineLayout(blocks) }
  val fontScale = LocalDensity.current.fontScale
  val minute = TimelineMinuteHeight * fontScale.coerceIn(1f, 1.6f)
  val railWidth = TimelineRailWidth * fontScale.coerceIn(1f, 1.4f)
  val scheme = MaterialTheme.colorScheme
  val nowColor = scheme.primary
  val railStyle = MaterialTheme.typography.labelMedium.merge(railNumeric)

  FluidSwipeActionsContainer(modifier = modifier.fillMaxWidth()) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(minute * layout.totalHeight)
        // La riga di adesso si legge al disegno: il minuto che passa ridisegna una linea, non ricompone
        // la giornata.
        .drawWithContent {
          drawContent()
          if (!isToday) return@drawWithContent
          val time = now()
          val y = layout.offsetOf(time.hour * 60 + time.minute) ?: return@drawWithContent
          val yPx = y * minute.toPx()
          val x = railWidth.toPx() - 6.dp.toPx()
          drawLine(nowColor, Offset(x, yPx), Offset(size.width, yPx), strokeWidth = 2.dp.toPx())
          drawCircle(nowColor, radius = 4.dp.toPx(), center = Offset(x, yPx))
        },
    ) {
      layout.entries.forEach { entry ->
        key(entry.block.primary.slotFingerprint()) {
          val phase by remember(entry, isToday) {
            derivedStateOf { if (isToday) entry.phaseAt(now()) else BlockPhase.Upcoming }
          }
          val faded = phase == BlockPhase.Past
          entry.span?.let { span ->
            Text(
              text = span.start.asClockLabel(),
              style = railStyle,
              fontWeight = if (phase == BlockPhase.Live) FontWeight.Bold else FontWeight.Medium,
              color = if (phase == BlockPhase.Live) scheme.primary else scheme.onSurfaceVariant,
              maxLines = 1,
              modifier = Modifier
                .offset(y = minute * entry.top)
                .width(railWidth - 10.dp)
                .graphicsLayer { alpha = if (faded) PastBlockAlpha else 1f },
            )
          }
          TimelineBlock(
            block = entry.block,
            timetable = timetable,
            phase = phase,
            onOpen = { bounds -> onOpen(entry.block, bounds) },
            onEdit = { bounds -> onEdit(entry.block, bounds) },
            onConfirm = { onConfirm(entry.block) },
            modifier = Modifier
              .padding(start = railWidth)
              .offset(y = minute * entry.top)
              .fillMaxWidth()
              .height(minute * entry.height - TimelineBlockGap),
          )
        }
      }
      layout.lastTimed?.let { last ->
        val span = last.span ?: return@let
        Text(
          text = span.end.asClockLabel(),
          style = railStyle,
          color = scheme.onSurfaceVariant.copy(alpha = 0.7f),
          maxLines = 1,
          modifier = Modifier
            .offset(y = minute * last.bottom - TimelineBlockGap - 16.dp)
            .width(railWidth - 10.dp),
        )
      }
    }
  }
}

@Composable
private fun TimelineBlock(
  block: SlotBlock,
  timetable: TimetableTemplate,
  phase: BlockPhase,
  onOpen: (Rect?) -> Unit,
  onEdit: (Rect?) -> Unit,
  onConfirm: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var bounds by remember { mutableStateOf<Rect?>(null) }
  val confirmed = block.isConfirmed
  val review = block.needsReview(timetable)
  val live = phase == BlockPhase.Live
  val swipeState = rememberFluidSwipeState()
  val confirmAction = if (confirmed) {
    null
  } else {
    FluidSwipeAction(
      label = "Conferma",
      icon = FluidIcons.CheckCircle,
      color = SwipeConfirmColor,
      onAction = onConfirm,
    )
  }
  val shape = ContinuousCornerShape(FluidRadius.Control)
  val reviewColor = reviewMarkColor()
  val confirmedColor = confirmedMarkColor()
  val subtitle = listOfNotNull(
    block.primary.teacher?.trim()?.takeIf(String::isNotBlank),
    block.displayRoom(),
  ).joinToString(" · ")

  SubjectBlock(
    subject = block.primary.subject,
    faint = true,
    live = live,
    onClick = { onOpen(bounds) },
    onLongClick = { onEdit(bounds) },
    contentPadding = PaddingValues(start = 14.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
    modifier = modifier
      .graphicsLayer { alpha = if (phase == BlockPhase.Past) PastBlockAlpha else 1f }
      .fluidExpandOrigin { bounds = it }
      .fluidSwipeActions(state = swipeState, startAction = confirmAction, shape = shape)
      // La pressione lunga apre la modifica: per TalkBack e' un'azione con il suo nome.
      .fluidAccessibilityActions(
        listOf(CustomAccessibilityAction("Modifica slot") { onEdit(bounds); true }),
      )
      .then(if (review) Modifier.dashedOutline(reviewColor, FluidRadius.Control) else Modifier)
      .semantics {
        when {
          live -> stateDescription = "In corso"
          confirmed -> stateDescription = "Confermato"
          review -> stateDescription = "Da confermare"
        }
      },
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.Top,
    ) {
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
          text = block.displaySubject.asReadableSubject(),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = if (block.isMulti) 2 else 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotEmpty()) {
          Text(
            text = subtitle,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      when {
        live -> FluidLiveDot(modifier = Modifier.padding(top = 6.dp))
        confirmed -> FluidIcon(
          imageVector = FluidIcons.CheckCircle,
          contentDescription = null,
          tint = confirmedColor,
          size = 16.dp,
          modifier = Modifier.padding(top = 2.dp),
        )
      }
    }
  }
}

/** Un bordo tratteggiato sottile, disegnato sopra il contenuto: il segno di «da confermare». */
private fun Modifier.dashedOutline(color: Color, radius: Dp): Modifier = drawWithContent {
  drawContent()
  val stroke = 1.25.dp.toPx()
  val inset = stroke / 2f
  drawRoundRect(
    color = color,
    topLeft = Offset(inset, inset),
    size = Size(size.width - stroke, size.height - stroke),
    cornerRadius = CornerRadius(radius.toPx() - inset),
    style = Stroke(
      width = stroke,
      pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())),
    ),
  )
}

/** Il verde della capsula di conferma: l'engine sceglie da solo un inchiostro leggibile sopra. */
private val SwipeConfirmColor = Color(0xFF2E7D32)

/** Gli stessi toni Warning/Success dell'engine, per un segno e non per un contenitore. */
@Composable
private fun reviewMarkColor(): Color =
  if (GlassDefaults.isDarkSurface()) Color(0xFFFFB74D) else Color(0xFFB64000)

@Composable
private fun confirmedMarkColor(): Color =
  if (GlassDefaults.isDarkSurface()) Color(0xFF81C784) else Color(0xFF2E7D32)

/**
 * La settimana intera sulle ore: un giorno per colonna, ogni lezione alta quanto dura e piena del
 * colore della sua materia, come l'orario di carta attaccato al diario. Le ore sono a sinistra, la
 * lezione in corso ha un anello e la riga di adesso attraversa la colonna di oggi.
 *
 * I gesti sono quelli della giornata: tocco per il foglio, pressione per modificare, e il blocco
 * toccato e' l'ancora da cui si apre il pannello.
 */
@Composable
private fun WeekTimetableGrid(
  sections: List<TimetableDaySection>,
  timetable: TimetableTemplate,
  today: DayOfWeek?,
  now: () -> LocalTime,
  onOpen: (SlotBlock, Rect?) -> Unit,
  onEdit: (SlotBlock, Rect?) -> Unit,
) {
  val events = remember(sections) { timetableGridEvents(sections) }
  val range = remember(events) { timeGridRange(events.map { it.span }) }
  val shortest = remember(events) { events.minOfOrNull { it.span.minutes } ?: 60 }
  val minuteHeight = rememberTimeGridMinuteHeight(range, shortest)
  WeekTimeGrid(
    days = sections.map {
      TimeGridDay(label = it.day.longLabel(), isToday = it.day == today, eyebrow = it.day.shortLabel())
    },
    events = events,
    range = range,
    minuteHeight = minuteHeight,
    todayIndex = sections.indexOfFirst { it.day == today }.takeIf { it >= 0 },
    nowMinute = { now().let { it.hour * 60 + it.minute } },
  ) { event, cell ->
    WeekTimetableCell(
      block = event.value,
      cell = cell,
      timetable = timetable,
      isToday = sections[event.day].day == today,
      now = now,
      onOpen = onOpen,
      onEdit = onEdit,
    )
  }
}

/** I blocchi della settimana come eventi della griglia: un blocco senza ora leggibile non ha posto. */
internal fun timetableGridEvents(sections: List<TimetableDaySection>): List<TimeGridEvent<SlotBlock>> =
  sections.flatMapIndexed { dayIndex, section ->
    section.blocks.mapNotNull { block ->
      block.span()?.let { span ->
        TimeGridEvent(key = "${section.day}:${block.primary.time}", day = dayIndex, span = span, value = block)
      }
    }
  }

@Composable
private fun WeekTimetableCell(
  block: SlotBlock,
  cell: TimeGridCell,
  timetable: TimetableTemplate,
  isToday: Boolean,
  now: () -> LocalTime,
  onOpen: (SlotBlock, Rect?) -> Unit,
  onEdit: (SlotBlock, Rect?) -> Unit,
) {
  var bounds by remember { mutableStateOf<Rect?>(null) }
  // Letto dentro il derivato: il minuto che passa ricompone la cella solo quando cambia la risposta.
  val live by remember(block, isToday) { derivedStateOf { isToday && block.contains(now()) } }
  val past by remember(block, isToday) {
    derivedStateOf { isToday && block.span()?.let { now().let { t -> t.hour * 60 + t.minute } >= it.end } == true }
  }
  val review = block.needsReview(timetable)
  // Sul pieno della materia il tratteggio prende l'inchiostro della cella: l'ambra li' non si leggerebbe.
  val reviewColor = subjectPalette().vivid(block.primary.subject).content.copy(alpha = 0.75f)
  SubjectBlock(
    // Il colore e' della prima materia del blocco, come il titolo: mai del nome unito.
    subject = block.primary.subject,
    modifier = Modifier
      .fillMaxSize()
      .graphicsLayer { alpha = if (past) PastBlockAlpha else 1f }
      .fluidExpandOrigin { bounds = it }
      .then(if (review) Modifier.dashedOutline(reviewColor, FluidRadius.Control) else Modifier)
      .semantics(mergeDescendants = true) {
        when {
          live -> stateDescription = "In corso"
          block.isConfirmed -> stateDescription = "Confermato"
          review -> stateDescription = "Da confermare"
        }
      },
    live = live,
    onClick = { onOpen(block, bounds) },
    onLongClick = { onEdit(block, bounds) },
  ) {
    val secondary = LocalContentColor.current.copy(alpha = 0.78f)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(
        text = block.timeRangeLabel(),
        style = MaterialTheme.typography.labelSmall,
        color = secondary,
        maxLines = 1,
        modifier = Modifier.weight(1f, fill = false),
      )
      if (block.isConfirmed) {
        FluidIcon(
          imageVector = FluidIcons.CheckCircle,
          contentDescription = null,
          tint = secondary,
          size = 12.dp,
        )
      }
    }
    Text(
      text = block.displaySubject.asReadableSubject(),
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.SemiBold,
      maxLines = if (cell.compact) 1 else 3,
      overflow = TextOverflow.Ellipsis,
    )
    val room = block.displayRoom()
    if (!cell.compact && room != null) {
      Text(
        text = room,
        style = MaterialTheme.typography.labelSmall,
        color = secondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

private val weekGridDayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d", italianLocale)

/**
 * Le lezioni svolte della settimana, un giorno per colonna: la stessa forma dell'orario, cosi' le
 * due schede si leggono allo stesso modo. Ogni cella dice ora, materia e — se c'e' — argomento; una
 * lezione firmata ha la sua spunta, una senza firma e senza argomento resta velata.
 */
@Composable
private fun WeekHistoryGrid(
  sections: List<HistoryDaySection>,
  today: LocalDate,
) {
  val signedColor = confirmedMarkColor()
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    sections.forEach { section ->
      val isToday = section.date == today
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          // Il giorno e il numero bastano: il mese e' quello della settimana, scritto sopra.
          text = section.date.format(weekGridDayFormatter).replaceFirstChar(Char::uppercase),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = if (isToday) FontWeight.Bold else FontWeight.SemiBold,
          color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(horizontal = 4.dp),
        )
        if (section.lessons.isEmpty()) {
          Text(
            text = "Nessuna lezione",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
          )
        } else {
          FluidListGroup(glass = true) {
            section.lessons.forEachIndexed { index, lesson ->
              if (index > 0) FluidListDivider()
              val topic = lesson.topicOrNull()
              val recorded = lesson.isSigned || topic != null
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .semantics(mergeDescendants = true) {
                    if (lesson.isSigned) stateDescription = "Firmata"
                  }
                  .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text(
                    text = lesson.timeRangeLabel(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f, fill = false),
                  )
                  if (lesson.isSigned) {
                    FluidIcon(
                      imageVector = FluidIcons.CheckCircle,
                      contentDescription = null,
                      tint = signedColor,
                      size = 12.dp,
                    )
                  }
                }
                Text(
                  text = lesson.subject.asReadableSubject(),
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                  color = if (recorded) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                if (topic != null) {
                  Text(
                    text = topic,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

/**
 * Una lezione svolta: l'icona e il colore della materia, il nome leggibile, l'argomento se c'e'.
 *
 * Niente frasi di riempimento («Argomento non inserito», «Lezione non firmata») e niente badge in
 * maiuscolo: la firma e' una spunta discreta, e la sua assenza non ha bisogno di essere scritta.
 */
@Composable
private fun HistoryLessonRow(
  lesson: Lesson,
  modifier: Modifier = Modifier,
) {
  val signedColor = confirmedMarkColor()
  FluidListRow(
    title = lesson.subject.asReadableSubject(),
    subtitle = lesson.topicOrNull().orEmpty(),
    eyebrow = lesson.timeRangeLabel(),
    meta = listOfNotNull(
      lesson.teacher?.takeIf(String::isNotBlank),
      lesson.room?.takeIf(String::isNotBlank),
    ).joinToString(" · ").ifBlank { null },
    tone = FluidTone.Neutral,
    leading = { SubjectRowIcon(lesson.subject) },
    labels = if (lesson.isSigned) {
      {
        FluidIcon(
          imageVector = FluidIcons.CheckCircle,
          contentDescription = "Firmata",
          tint = signedColor,
          size = 16.dp,
        )
      }
    } else {
      null
    },
    modifier = modifier,
  )
}

internal fun Lesson.topicOrNull(): String? = topic?.trim()?.takeIf(String::isNotBlank)

private fun DayOfWeek.shortLabel(): String {
  return when (this) {
    DayOfWeek.MONDAY -> "Lun"
    DayOfWeek.TUESDAY -> "Mar"
    DayOfWeek.WEDNESDAY -> "Mer"
    DayOfWeek.THURSDAY -> "Gio"
    DayOfWeek.FRIDAY -> "Ven"
    DayOfWeek.SATURDAY -> "Sab"
    DayOfWeek.SUNDAY -> "Dom"
  }
}

private fun DayOfWeek.longLabel(): String {
  return when (this) {
    DayOfWeek.MONDAY -> "Lunedì"
    DayOfWeek.TUESDAY -> "Martedì"
    DayOfWeek.WEDNESDAY -> "Mercoledì"
    DayOfWeek.THURSDAY -> "Giovedì"
    DayOfWeek.FRIDAY -> "Venerdì"
    DayOfWeek.SATURDAY -> "Sabato"
    DayOfWeek.SUNDAY -> "Domenica"
  }
}

/** Minuti dalla mezzanotte come «08:00». */
internal fun Int.asClockLabel(): String =
  "${(this / 60 % 24).toString().padStart(2, '0')}:${(this % 60).toString().padStart(2, '0')}"

private fun LocalTime.asClockLabel(): String = format(timeFormatter)

private fun Lesson.timeRangeLabel(): String {
  val start = runCatching { LocalTime.parse(time) }.getOrNull() ?: return time
  val end = endTime
    ?.takeIf(String::isNotBlank)
    ?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
    ?: start.plusMinutes(durationMinutes.toLong())
  return "${start.format(timeFormatter)} – ${end.format(timeFormatter)}"
}

private fun String.toLocalDateOrNull(): LocalDate? {
  return runCatching { LocalDate.parse(this) }.getOrNull()
}

private fun List<TemplateSlot>.displayRoom(): String? = firstNotNullOfOrNull { it.room?.trim()?.takeIf(String::isNotBlank) }

internal data class SlotBlock(
  val primary: TemplateSlot,
  val extra: List<TemplateSlot> = emptyList(),
) {
  val allSlots: List<TemplateSlot> = listOf(primary) + extra
  val isMulti: Boolean get() = extra.isNotEmpty()
  val displaySubject: String = allSlots.map { it.subject }.distinct().joinToString(" / ")
  val isConfirmed: Boolean get() = allSlots.all(TemplateSlot::confirmed)

  /** L'aula del blocco: la prima scritta fra i suoi slot. */
  fun displayRoom(): String? = allSlots.displayRoom()

  /**
   * Inizio e fine del blocco: la fine dell'ultimo slot, o l'inizio piu' la somma delle durate. Una
   * regola sola per l'etichetta, la griglia, la timeline e la lezione in corso.
   */
  fun bounds(): Pair<LocalTime, LocalTime>? {
    val start = runCatching { LocalTime.parse(primary.time) }.getOrNull() ?: return null
    val lastSlot = extra.lastOrNull() ?: primary
    val end = lastSlot.endTime
      ?.takeIf(String::isNotBlank)
      ?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
      ?: start.plusMinutes(allSlots.sumOf { it.durationMinutes }.toLong())
    return start to end
  }

  /** Se [time] cade dentro il blocco: e' la lezione in corso. */
  fun contains(time: LocalTime): Boolean {
    val (start, end) = bounds() ?: return false
    return !time.isBefore(start) && time.isBefore(end)
  }

  fun timeRangeLabel(): String {
    val (start, end) = bounds() ?: return primary.time
    return "${start.format(timeFormatter)} – ${end.format(timeFormatter)}"
  }

  /** Il blocco in minuti dalla mezzanotte, per la settimana sulle ore; null senza un'ora leggibile. */
  fun span(): MinuteSpan? {
    val (start, end) = bounds() ?: return null
    val from = start.toSecondOfDay() / 60
    val to = end.toSecondOfDay() / 60
    // Un orario sbagliato che finisce prima di cominciare occupa comunque un'ora, invece di sparire.
    return MinuteSpan(from, if (to > from) to else from + 60)
  }
}

/* ---------------------------------------------------------------------------------------------- */
/* Adesso e prossima                                                                              */
/* ---------------------------------------------------------------------------------------------- */

/** Cosa dire in cima alla pagina, oggi: la lezione in corso o quella che sta per cominciare. */
internal sealed interface DayFocus {
  /** Una lezione in corso, e quella che viene dopo (se oggi ce n'e' un'altra). */
  data class Now(val live: LiveSlot, val next: SlotBlock?, val nextStart: LocalTime?) : DayFocus

  /** Nessuna lezione in corso — ricreazione, buco, prima della prima ora — ma una sta per arrivare. */
  data class Next(val block: SlotBlock, val start: LocalTime, val end: LocalTime, val minutesUntil: Long) : DayFocus
}

/**
 * La lezione in corso con la successiva, oppure la prossima della giornata; null quando oggi non
 * resta niente. Prima la card spariva in ogni ricreazione e prima della prima ora, proprio quando ci
 * si chiede dove andare.
 */
internal fun dayFocus(blocks: List<SlotBlock>, now: LocalTime): DayFocus? {
  val timed = blocks
    .mapNotNull { block -> block.bounds()?.let { (start, end) -> Triple(block, start, end) } }
    .sortedBy { it.second }
  val live = liveSlot(blocks, now)
  if (live != null) {
    val next = timed.firstOrNull { (block, start, _) -> block != live.block && !start.isBefore(live.end) }
    return DayFocus.Now(live = live, next = next?.first, nextStart = next?.second)
  }
  val upcoming = timed.firstOrNull { (_, start, _) -> start.isAfter(now) } ?: return null
  return DayFocus.Next(
    block = upcoming.first,
    start = upcoming.second,
    end = upcoming.third,
    minutesUntil = ChronoUnit.MINUTES.between(now, upcoming.second),
  )
}

/** Quanto della lezione e' gia' passato, fra 0 e 1. */
internal fun lessonProgress(start: LocalTime, end: LocalTime, now: LocalTime): Float {
  val total = ChronoUnit.SECONDS.between(start, end).toFloat()
  if (total <= 0f) return 1f
  return (ChronoUnit.SECONDS.between(start, now) / total).coerceIn(0f, 1f)
}

/** «tra 12 min» finche' e' vicina, «alle 14:10» quando manca piu' di un'ora e mezza. */
internal fun startsInLabel(minutesUntil: Long, start: LocalTime): String = when {
  minutesUntil <= 0L -> "sta iniziando"
  minutesUntil <= 90L -> "tra $minutesUntil min"
  else -> "alle ${start.format(timeFormatter)}"
}

/** «ancora 23 min» mentre scorre, «sta finendo» nell'ultimo minuto. */
internal fun remainingLabel(minutesRemaining: Long): String =
  if (minutesRemaining <= 0L) "sta finendo" else "ancora $minutesRemaining min"

/**
 * In cima alla pagina, oggi: ADESSO con la lezione in corso, o PROSSIMA quando si e' fra due ore.
 *
 * Il colore e' quello della materia: il colore che dice "sei qui" e' lo stesso della striscia che
 * nella giornata dice "storia".
 *
 * [now] e' una lambda e non un valore: il `derivedStateOf` la legge dentro il blocco derivato, e la
 * barra la legge al disegno — cosi' la card si ricompone solo quando cambia il *risultato*.
 *
 * L'orario tipo non sa le date: a scuola chiusa la card non c'e', e se la scuola potrebbe essere chiusa lo dice.
 */
@Composable
internal fun LiveLessonCard(
  blocksForToday: List<TemplateSlot>,
  schoolDay: SchoolDay?,
  now: () -> LocalTime,
  modifier: Modifier = Modifier,
) {
  if (schoolDay == null || schoolDay == SchoolDay.Closed) return
  val toConfirm = schoolDay == SchoolDay.Uncertain
  val blocks = remember(blocksForToday) { blocksForToday.mergeIntoBlocks() }
  val focus by remember(blocks) { derivedStateOf { dayFocus(blocks, now()) } }
  when (val current = focus) {
    null -> Unit
    is DayFocus.Now -> NowLessonCard(current, toConfirm, now, modifier)
    is DayFocus.Next -> NextLessonCard(current, toConfirm, modifier)
  }
}

@Composable
private fun NowLessonCard(
  focus: DayFocus.Now,
  toConfirm: Boolean,
  now: () -> LocalTime,
  modifier: Modifier = Modifier,
) {
  val live = focus.live
  val block = live.block
  FluidVividCard(colors = subjectPalette().vivid(block.primary.subject), modifier = modifier) {
    val content = LocalContentColor.current
    FocusHeader(
      caption = if (toConfirm) "ADESSO · da confermare" else "ADESSO",
      trailing = remainingLabel(live.minutesRemaining),
      liveDot = true,
    )
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = block.displaySubject.asReadableSubject(),
      style = MaterialTheme.typography.titleLarge,
      fontWeight = FontWeight.SemiBold,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text = listOfNotNull(
        block.timeRangeLabel(),
        block.displayRoom(),
        block.primary.teacher?.takeIf(String::isNotBlank),
      ).joinToString(" · "),
      style = MaterialTheme.typography.bodySmall,
      color = content.copy(alpha = 0.8f),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Spacer(modifier = Modifier.height(12.dp))
    FluidProgressBar(
      progress = { lessonProgress(live.start, live.end, now()) },
      color = content,
    )
    val next = focus.next
    val nextStart = focus.nextStart
    if (next != null && nextStart != null) {
      Spacer(modifier = Modifier.height(10.dp))
      Text(
        text = "Poi: ${next.displaySubject.asReadableSubject()} · ${nextStart.format(timeFormatter)}",
        style = MaterialTheme.typography.labelLarge,
        color = content.copy(alpha = 0.85f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun NextLessonCard(
  focus: DayFocus.Next,
  toConfirm: Boolean,
  modifier: Modifier = Modifier,
) {
  val block = focus.block
  FluidVividCard(colors = subjectPalette().vivid(block.primary.subject), modifier = modifier) {
    val content = LocalContentColor.current
    FocusHeader(
      caption = if (toConfirm) "PROSSIMA · da confermare" else "PROSSIMA",
      trailing = startsInLabel(focus.minutesUntil, focus.start),
      liveDot = false,
    )
    Spacer(modifier = Modifier.height(6.dp))
    Text(
      text = block.displaySubject.asReadableSubject(),
      style = MaterialTheme.typography.titleLarge,
      fontWeight = FontWeight.SemiBold,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      text = listOfNotNull(
        block.timeRangeLabel(),
        block.displayRoom(),
        block.primary.teacher?.takeIf(String::isNotBlank),
      ).joinToString(" · "),
      style = MaterialTheme.typography.bodySmall,
      color = content.copy(alpha = 0.8f),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
private fun FocusHeader(caption: String, trailing: String, liveDot: Boolean) {
  val content = LocalContentColor.current
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (liveDot) FluidLiveDot(color = content)
    Text(
      text = caption,
      style = FluidTextStyles.uppercaseCaption,
      color = content.copy(alpha = 0.8f),
      modifier = Modifier.weight(1f),
    )
    Text(
      text = trailing,
      style = MaterialTheme.typography.labelLarge.merge(railNumeric),
      fontWeight = FontWeight.SemiBold,
      color = content,
      maxLines = 1,
    )
  }
}

/* ---------------------------------------------------------------------------------------------- */
/* Stato di uno slot                                                                              */
/* ---------------------------------------------------------------------------------------------- */

/**
 * Che tipo di riga e' uno slot dell'orario. Non si stampa piu' come badge: decide i due soli segni
 * della giornata (il tratteggio e la spunta) e la nota discreta nel foglio.
 */
internal enum class SlotKind { Confirmed, Overridden, Block, Stable, Dynamic }

/** Sopra questa confidenza una ricorrenza si considera stabile. Una soglia, non due. */
internal const val SlotStableConfidence = 0.75f

internal fun TimetableTemplate.isOverridden(block: SlotBlock): Boolean =
  block.allSlots.any { it in manualOverrides.values || it.slotFingerprint() in manualOverrides }

internal fun slotKind(block: SlotBlock, timetable: TimetableTemplate): SlotKind = when {
  block.isConfirmed -> SlotKind.Confirmed
  timetable.isOverridden(block) -> SlotKind.Overridden
  block.isMulti -> SlotKind.Block
  block.primary.confidence >= SlotStableConfidence -> SlotKind.Stable
  else -> SlotKind.Dynamic
}

/**
 * Se lo slot va guardato e confermato: dedotto dall'algoritmo, mai toccato a mano e con una
 * ricorrenza sotto la soglia di stabilita'. Per un blocco conta l'ora meno sicura: un blocco di due
 * ore e' incerto quanto la sua ora piu' incerta.
 */
internal fun SlotBlock.needsReview(timetable: TimetableTemplate): Boolean =
  !isConfirmed &&
    !timetable.isOverridden(this) &&
    allSlots.minOf { it.confidence } < SlotStableConfidence

/**
 * La ricorrenza, detta una volta e solo nel foglio: «Vista in 12 settimane · 83%». Niente per uno
 * slot gia' confermato (lo dice la spunta) o senza storico.
 */
internal fun slotRecurrenceNote(block: SlotBlock, timetable: TimetableTemplate): String? {
  if (block.isConfirmed) return null
  if (timetable.isOverridden(block)) return "Modificato da te"
  val samples = block.allSlots.minOf { it.sampleCount }
  if (samples <= 0) return null
  val confidence = (block.allSlots.minOf { it.confidence } * 100).roundToInt().coerceIn(0, 100)
  return "Vista in ${countLabel(samples, "settimana", "settimane")} · ricorrenza $confidence%"
}

/** La lezione che sta scorrendo adesso, con quanto le manca. */
internal data class LiveSlot(
  val block: SlotBlock,
  val start: LocalTime,
  val end: LocalTime,
  val minutesRemaining: Long,
)

/**
 * Il blocco in corso a quest'ora, o niente.
 *
 * L'intervallo e' chiuso a sinistra e aperto a destra: all'istante d'inizio la lezione e' gia'
 * cominciata, all'istante di fine e' gia' finita. Il calcolo della fine e' [SlotBlock.bounds].
 */
internal fun liveSlot(blocks: List<SlotBlock>, now: LocalTime): LiveSlot? = blocks
  .asSequence()
  .mapNotNull { block ->
    val (start, end) = block.bounds() ?: return@mapNotNull null
    if (now < start || now >= end) return@mapNotNull null
    LiveSlot(
      block = block,
      start = start,
      end = end,
      minutesRemaining = ChronoUnit.MINUTES.between(now, end),
    )
  }
  .firstOrNull()

private fun List<TemplateSlot>.mergeIntoBlocks(): List<SlotBlock> {
  if (isEmpty()) return emptyList()
  val sorted = sortedBy { it.time }
  val blocks = mutableListOf<SlotBlock>()
  var currentPrimary = sorted[0]
  val currentExtra = mutableListOf<TemplateSlot>()

  for (i in 1 until sorted.size) {
    val prev = currentExtra.lastOrNull() ?: currentPrimary
    val next = sorted[i]
    val sameTeacher = !prev.teacher.isNullOrBlank() && prev.teacher == next.teacher
    val consecutive = run {
      val prevEnd = runCatching { LocalTime.parse(prev.endTime ?: prev.time) }.getOrNull()
      val nextStart = runCatching { LocalTime.parse(next.time) }.getOrNull()
      if (prevEnd == null || nextStart == null) return@run false
      java.time.Duration.between(prevEnd, nextStart).toMinutes() in -2..5
    }
    if (sameTeacher && consecutive) {
      currentExtra.add(next)
    } else {
      blocks.add(SlotBlock(currentPrimary, currentExtra.toList()))
      currentPrimary = next
      currentExtra.clear()
    }
  }
  blocks.add(SlotBlock(currentPrimary, currentExtra.toList()))
  return blocks
}

/* ---------------------------------------------------------------------------------------------- */
/* Foglio unico dello slot                                                                        */
/* ---------------------------------------------------------------------------------------------- */

/**
 * Il foglio che si apre toccando uno slot: tutto in una pagina sola, al posto del vecchio percorso
 * in due passi con due paragrafi di spiegazione.
 *
 * Materia e orario in testa, la ricorrenza come nota discreta (e solo qui), l'aula facoltativa, e
 * un'azione primaria: **Conferma** se lo slot non lo e' ancora (o **Salva aula** se lo e' e l'aula
 * e' cambiata). «Modifica slot» porta alla modifica di orario e materia.
 */
@Composable
private fun SlotSheetContent(
  block: SlotBlock,
  timetable: TimetableTemplate,
  saveState: FluidActionState,
  saveError: String?,
  onConfirm: (String?) -> Unit,
  onEdit: () -> Unit,
  onRemoveConfirm: () -> Unit,
) {
  val primary = block.primary
  val confirmed = block.isConfirmed
  val savedRoom = block.displayRoom()
  var typedRoom by rememberSaveable(primary.slotFingerprint()) { mutableStateOf<String?>(null) }
  val room = typedRoom ?: savedRoom.orEmpty()
  val roomValue = room.trim().takeIf(String::isNotBlank)
  val roomChanged = roomValue != savedRoom
  val busy = saveState is FluidActionState.Working
  val note = remember(block, timetable) { slotRecurrenceNote(block, timetable) }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 24.dp, vertical = 12.dp)
      .padding(bottom = 20.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Row(
      horizontalArrangement = Arrangement.spacedBy(14.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      // La piastrella di SubjectRowIcon e' di 32 dp disegnata attorno a un'icona da 19.
      Box(modifier = Modifier.padding(7.dp)) { SubjectRowIcon(primary.subject) }
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = block.displaySubject.asReadableSubject(),
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.SemiBold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${primary.weekday.longLabel()} · ${block.timeRangeLabel()}",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (confirmed) {
        FluidIcon(
          imageVector = FluidIcons.CheckCircle,
          contentDescription = "Confermato",
          tint = confirmedMarkColor(),
          size = 22.dp,
        )
      }
    }
    val details = listOfNotNull(primary.teacher?.takeIf(String::isNotBlank), note)
    if (details.isNotEmpty()) {
      Text(
        text = details.joinToString(" · "),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    FluidTextField(
      value = room,
      onValueChange = { typedRoom = it },
      modifier = Modifier.fillMaxWidth(),
      label = "Aula (opzionale)",
      placeholder = "es. P1 Aula 21",
      clearDroplet = true,
      glass = false,
      enabled = !busy,
    )
    FluidInputErrorPill(message = saveError)
    if (!confirmed || roomChanged) {
      FluidDropletActionButton(
        label = if (confirmed) "Salva aula" else "Conferma",
        state = saveState,
        onClick = { onConfirm(roomValue) },
        modifier = Modifier.fillMaxWidth(),
        icon = FluidIcons.Check,
        style = FluidGlassButtonStyle.Filled(MaterialTheme.colorScheme.primary),
      )
    }
    FluidButton(
      text = "Modifica slot",
      onClick = onEdit,
      enabled = !busy,
      style = FluidButtonStyle.Tinted,
      fillWidth = true,
    )
    if (confirmed) {
      FluidButton(
        text = "Rimuovi conferma",
        onClick = onRemoveConfirm,
        enabled = !busy,
        style = FluidButtonStyle.Plain,
        fillWidth = true,
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun EditSlotContent(
  slot: TemplateSlot,
  subjects: List<String>,
  times: List<String>,
  timetable: TimetableTemplate,
  saveState: FluidActionState,
  saveError: String?,
  onDismiss: () -> Unit,
  onSave: (TemplateSlot) -> Unit,
  onReset: () -> Unit,
) {
  var subject by rememberSaveable(slot.slotFingerprint()) { mutableStateOf(slot.subject) }
  var customSubject by rememberSaveable(slot.slotFingerprint()) { mutableStateOf(false) }
  var day by rememberSaveable(slot.slotFingerprint()) { mutableIntStateOf(slot.dayOfWeek) }
  var validationError by rememberSaveable(slot.slotFingerprint()) { mutableStateOf<String?>(null) }
  val subjectOptions = remember(subjects, slot.subject) {
    (subjects + slot.subject).filter(String::isNotBlank).distinct()
      .map { FluidSelectOption(it, it.asReadableSubject()) } +
      FluidSelectOption("", "Altra materia")
  }
  val busy = saveState is FluidActionState.Working
  var teacher by rememberSaveable(slot.slotFingerprint()) { mutableStateOf(slot.teacher.orEmpty()) }
  var room by rememberSaveable(slot.slotFingerprint()) { mutableStateOf(slot.room.orEmpty()) }
  var startTime by rememberSaveable(slot.slotFingerprint()) { mutableStateOf(slot.time) }
  var endTime by rememberSaveable(slot.slotFingerprint()) { mutableStateOf(slot.endTime.orEmpty()) }
  var editingField by rememberSaveable { mutableStateOf<String?>(null) }

  Box {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 24.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Text("Modifica slot orario", style = MaterialTheme.typography.headlineSmall)
      FluidSelect(
        options = (stableSchoolDays() + slot.weekday).distinct().map { FluidSelectOption(it.value, it.longLabel()) },
        selected = day,
        onSelect = { day = it; validationError = null },
        label = "Giorno",
        modifier = Modifier.fillMaxWidth(),
        enabled = !busy,
      )
      if (subjectOptions.size > 3) {
        FluidSelect(
          options = subjectOptions,
          selected = if (customSubject) "" else subject,
          onSelect = { choice ->
            customSubject = choice.isEmpty()
            subject = choice
            validationError = null
          },
          label = "Materia",
          modifier = Modifier.fillMaxWidth(),
          enabled = !busy,
        )
      }
      if (subjectOptions.size <= 3 || customSubject) {
        FluidTextField(
          value = subject,
          onValueChange = { subject = it; validationError = null },
          modifier = Modifier.fillMaxWidth(),
          label = if (customSubject) "Altra materia" else "Materia",
          clearDroplet = true,
          glass = false,
          enabled = !busy,
          isError = subject.isBlank() && validationError != null,
        )
      }
      FluidTextField(
        value = teacher,
        onValueChange = { teacher = it },
        modifier = Modifier.fillMaxWidth(),
        label = "Docente (opzionale)",
        clearDroplet = true,
        glass = false,
        enabled = !busy,
      )
      FluidTextField(
        value = room,
        onValueChange = { room = it },
        modifier = Modifier.fillMaxWidth(),
        label = "Aula (opzionale)",
        clearDroplet = true,
        glass = false,
        enabled = !busy,
      )
      SlotTimeSelect(
        label = "Ora inizio",
        time = startTime,
        times = times,
        enabled = !busy,
        onSelect = { startTime = it; validationError = null },
        onPickTime = { editingField = "start" },
      )
      SlotTimeSelect(
        label = "Ora fine",
        time = endTime,
        times = times,
        enabled = !busy,
        onSelect = { endTime = it; validationError = null },
        onPickTime = { editingField = "end" },
      )
      FluidInputErrorPill(message = validationError ?: saveError)
      FluidDropletActionButton(
        label = "Salva",
        state = saveState,
        modifier = Modifier.fillMaxWidth(),
        icon = FluidIcons.Save,
        style = FluidGlassButtonStyle.Filled(MaterialTheme.colorScheme.primary),
        onClick = save@{
          if (subject.isBlank()) {
            validationError = "Inserisci una materia."
            return@save
          }
          val time = startTime.ifBlank { slot.time }
          val destination = "$day:$time"
          if (destination != slot.slotFingerprint() && timetable.slots.any { it.slotFingerprint() == destination }) {
            validationError = "C'è già uno slot in questo giorno e a quest'ora."
            return@save
          }
          val resolvedDuration = runCatching {
            val start = LocalTime.parse(time)
            val end = LocalTime.parse(endTime.ifBlank { time })
            java.time.Duration.between(start, end).toMinutes().toInt().coerceAtLeast(slot.durationMinutes)
          }.getOrDefault(slot.durationMinutes)
          onSave(
            slot.copy(
              dayOfWeek = day,
              subject = subject.trim(),
              teacher = teacher.trim().ifBlank { null },
              room = room.trim().ifBlank { null },
              time = time,
              endTime = endTime.ifBlank { null },
              durationMinutes = resolvedDuration,
              confirmed = false,
            ),
          )
        },
      )
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FluidButton(
          text = "Ripristina",
          onClick = onReset,
          enabled = !busy,
          style = FluidButtonStyle.Plain,
        )
        FluidButton(
          text = "Annulla",
          onClick = onDismiss,
          style = FluidButtonStyle.Plain,
        )
      }
    }
  }

  if (editingField != null) {
    val currentValue = if (editingField == "start") startTime else endTime
    val initialTime = runCatching { LocalTime.parse(currentValue) }.getOrElse { LocalTime.of(8, 0) }
    val timePickerState = rememberTimePickerState(
      initialHour = initialTime.hour,
      initialMinute = initialTime.minute,
      is24Hour = true,
    )
    FluidAlert(
      onDismissRequest = { editingField = null },
      title = if (editingField == "start") "Ora inizio" else "Ora fine",
      actions = listOf(
        FluidAlertAction("Annulla", { editingField = null }),
        FluidAlertAction("Imposta", {
            val formatted = "%02d:%02d".format(timePickerState.hour, timePickerState.minute)
            if (editingField == "start") startTime = formatted else endTime = formatted
            editingField = null
            validationError = null
          }, FluidAlertAction.Emphasis.Preferred),
      ),
      content = { TimePicker(state = timePickerState) },
    )
  }
}

@Composable
private fun SlotTimeSelect(
  label: String,
  time: String,
  times: List<String>,
  enabled: Boolean,
  onSelect: (String) -> Unit,
  onPickTime: () -> Unit,
) {
  val options = remember(times, time) {
    (times + time).filter(String::isNotBlank).distinct().sorted()
      .map { FluidSelectOption(it, it) } + FluidSelectOption("", "Altra ora")
  }
  FluidSelect(
    options = options,
    selected = time.takeIf(String::isNotBlank),
    onSelect = { if (it.isEmpty()) onPickTime() else onSelect(it) },
    label = label,
    placeholder = "Non impostata",
    modifier = Modifier.fillMaxWidth(),
    enabled = enabled,
  )
}
