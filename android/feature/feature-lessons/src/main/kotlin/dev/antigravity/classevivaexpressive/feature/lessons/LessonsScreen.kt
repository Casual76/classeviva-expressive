package dev.antigravity.classevivaexpressive.feature.lessons

import dev.antigravity.classevivaexpressive.core.designsystem.theme.countLabel
import androidx.compose.foundation.background
import dev.antigravity.fluidengine.ui.fluid.FluidColumnsDefaults
import dev.antigravity.fluidengine.ui.fluid.rememberFluidScreenMetrics
import dev.antigravity.fluidengine.ui.fluid.fluidRowPressable
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.AriaPublishedPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureHero
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PublishAriaPage
import dev.antigravity.fluidengine.ui.fluid.fluidGlassGroups
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.designsystem.theme.rememberMinuteTicker
import dev.antigravity.classevivaexpressive.core.designsystem.theme.MinuteSpan
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SubjectBlock
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SubjectRowIcon
import dev.antigravity.classevivaexpressive.core.designsystem.theme.subjectPalette
import dev.antigravity.classevivaexpressive.core.designsystem.theme.TimeGridCell
import dev.antigravity.classevivaexpressive.core.designsystem.theme.TimeGridDay
import dev.antigravity.classevivaexpressive.core.designsystem.theme.TimeGridEvent
import dev.antigravity.classevivaexpressive.core.designsystem.theme.WeekTimeGrid
import dev.antigravity.classevivaexpressive.core.designsystem.theme.asReadableSubject
import dev.antigravity.classevivaexpressive.core.designsystem.theme.rememberTimeGridMinuteHeight
import dev.antigravity.classevivaexpressive.core.designsystem.theme.timeGridRange
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.slotFingerprint
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlin.math.abs
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassIconButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.fluidExpandOrigin
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidInputErrorPill
import dev.antigravity.fluidengine.ui.fluid.FluidSelect
import dev.antigravity.fluidengine.ui.fluid.FluidSelectOption
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.FluidDropletActionButton
import dev.antigravity.fluidengine.ui.fluid.icons.Save
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.ChevronLeft
import dev.antigravity.fluidengine.ui.fluid.icons.ChevronRight
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.History
import dev.antigravity.fluidengine.ui.fluid.icons.MenuBook
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.School
import dev.antigravity.fluidengine.ui.fluid.rememberCurrentDate
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import dev.antigravity.fluidengine.ui.fluid.FluidVividCard
import dev.antigravity.fluidengine.ui.fluid.currentCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberEmptyGlassBackdrop
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.fluid.FluidGlassTabs
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone

private const val TAB_TIMETABLE = "Orario"
private const val TAB_HISTORY = "Lezioni svolte"
private val lessonTabs = listOf(TAB_TIMETABLE, TAB_HISTORY)
private val italianLocale: Locale = Locale.forLanguageTag("it-IT")
private val weekdayShortFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d", italianLocale)
private val weekdayLongFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", italianLocale)
private val searchDayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", italianLocale)
private val weekHeaderFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", italianLocale)
private val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

private enum class LessonsContentType {
  Message,
  ModeSelector,
  Hero,
  DaySelector,
  Instruction,
  WeekNavigator,
  SectionHeader,
  EmptyDay,
  TimetableRow,
  HistoryRow,
}

data class LessonsUiState(
  val lessons: List<Lesson> = emptyList(),
  val timetableTemplate: TimetableTemplate = TimetableTemplate(),
  val totalTeachersCount: Int = 0,
  val lastMessage: String? = null,
  val isRefreshing: Boolean = false,
  val editingSlot: TemplateSlot? = null,
  val confirmingSlot: TemplateSlot? = null,
  val settingRoomSlot: TemplateSlot? = null,
  val slotSaveState: FluidActionState = FluidActionState.Idle,
)

private data class DayOption(
  val key: String,
  val label: String,
)

private sealed interface SlotAction {
  data class Editing(val slot: TemplateSlot) : SlotAction
  data class Confirming(val slot: TemplateSlot) : SlotAction
  data class SettingRoom(val slot: TemplateSlot) : SlotAction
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
    val teachers = lessons.mapNotNull { it.teacher?.takeIf(String::isNotBlank) }.distinct().size

    LessonsUiState(
      lessons = lessons.sortedBy { "${it.date}-${it.time}" },
      timetableTemplate = timetableTemplate,
      totalTeachersCount = teachers,
      lastMessage = message,
      isRefreshing = refreshing,
      editingSlot = (action as? SlotAction.Editing)?.slot,
      confirmingSlot = (action as? SlotAction.Confirming)?.slot,
      settingRoomSlot = (action as? SlotAction.SettingRoom)?.slot,
      slotSaveState = saveState,
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LessonsUiState())

  init {
    requestRefresh(force = false, showIndicator = false)
  }

  fun refresh() {
    requestRefresh(force = true, showIndicator = true)
  }

  fun clearMessage() {
    lastMessage.value = null
  }

  fun startEditing(slot: TemplateSlot) {
    if (slotSaveState.value is FluidActionState.Working) return
    slotSaveState.value = FluidActionState.Idle
    slotAction.value = SlotAction.Editing(slot)
  }

  fun dismissEditing() {
    slotAction.value = null
  }

  fun startConfirming(slot: TemplateSlot) {
    if (slotSaveState.value is FluidActionState.Working) return
    slotSaveState.value = FluidActionState.Idle
    slotAction.value = SlotAction.Confirming(slot)
  }

  fun dismissConfirming() {
    slotAction.value = null
  }

  fun saveSlotOverride(original: TemplateSlot, edited: TemplateSlot) {
    saveSlotChange(isReset = false) {
      lessonsRepository.saveSlotOverride(state.value.timetableTemplate.overrideFingerprint(original), edited)
    }
  }

  fun confirmSlot(slot: TemplateSlot) {
    saveSlotOverride(slot, slot.copy(confirmed = true))
  }

  fun startSettingRoom(slot: TemplateSlot) {
    if (slotSaveState.value is FluidActionState.Working || isResettingSlot.value) return
    slotSaveState.value = FluidActionState.Idle
    slotAction.value = SlotAction.SettingRoom(slot)
  }

  fun confirmSlotWithRoom(slot: TemplateSlot, room: String?) {
    saveSlotOverride(slot, slot.copy(confirmed = true, room = room ?: slot.room))
  }

  fun deleteSlotOverride(slot: TemplateSlot) {
    saveSlotChange(isReset = true) {
      lessonsRepository.deleteSlotOverride(state.value.timetableTemplate.overrideFingerprint(slot))
    }
  }

  private fun saveSlotChange(isReset: Boolean, change: suspend () -> Unit) {
    if (slotSaveState.value is FluidActionState.Working || isResettingSlot.value) return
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

  fun regenerateTemplate() {
    viewModelScope.launch {
      isRefreshing.value = true
      lessonsRepository.regenerateTimetableTemplate()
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
  val today = rememberCurrentDate()
  var selectedTab by rememberSaveable { mutableStateOf(TAB_TIMETABLE) }
  var selectedTemplateDayKey by rememberSaveable { mutableStateOf<String?>(null) }
  var selectedHistoryDayKey by rememberSaveable { mutableStateOf<String?>(null) }
  var weekOffset by rememberSaveable { mutableIntStateOf(0) }
  var historyQuery by rememberSaveable { mutableStateOf("") }

  // Lo slot toccato: modifica e conferma nascono dalla sua riga, non dal centro dello schermo.
  var slotOrigin by remember { mutableStateOf<Rect?>(null) }
  val templateListState = rememberLazyListState()
  val historyListState = rememberLazyListState()
  val activeListState = if (selectedTab == TAB_TIMETABLE) templateListState else historyListState
  val scope = rememberCoroutineScope()
  val density = LocalDensity.current

  // Un giorno alla volta. La lista mostrava la settimana intera in sei sezioni, e i tasti giorno
  // scrollavano fino alla sezione — con la barra laterale a fare da terza mano. Ora i tasti
  // *scelgono* la giornata visibile, il cambio scivola di lato come ogni altra transizione
  // dell'app, e scroll sincronizzato, ancore e barra laterale non hanno piu' niente da fare.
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

  val templateByDay = remember(state.timetableTemplate) { state.timetableTemplate.slotsByDay() }
  // Lo `State` si passa giu' come lambda e non si legge qui: leggerlo nel corpo della schermata
  // ricomporrebbe tutta la lista una volta al minuto per una card sola.
  val nowState = rememberMinuteTicker()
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
  val weekLessonCount = remember(historySections) { historySections.sumOf { it.lessons.size } }
  // La ricerca guarda tutto l'anno, non la settimana sullo schermo: un argomento si cerca proprio
  // quando non si ricorda quando lo si e' fatto. Prima filtrava giusto e poi mostrava solo i sei
  // giorni visibili, e rispondeva «Nessuna lezione corrispondente» a quasi tutto.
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
          button("regenerate", FluidIcons.AutoAwesome, "Ricalcola orario", viewModel::regenerateTemplate)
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

      item(key = "lessons:hero", contentType = LessonsContentType.Hero) {
        val showingTemplate = selectedTab == TAB_TIMETABLE
        val visibleCount = when {
          showingTemplate -> state.timetableTemplate.slots.size
          searching -> searchResultCount
          else -> weekLessonCount
        }
        FeatureHero(
          identity = FeatureIdentity.Lessons,
          eyebrow = when {
            showingTemplate -> "Settimana ricorrente"
            searching -> "Ricerca nell'anno"
            else -> "Storico selezionato"
          },
          value = visibleCount.toString(),
          label = when {
            showingTemplate -> "slot nell'orario"
            searching -> if (visibleCount == 1) "lezione trovata" else "lezioni trovate"
            visibleCount == 1 -> "lezione in settimana"
            else -> "lezioni in settimana"
          },
          icon = FluidIcons.MenuBook,
        )
      }

      // Fuori dal `when` sulle schede di proposito: "in cosa sono adesso" non dipende da quale
      // scheda stai leggendo, ed e' il fatto che la pagina ti deve nell'istante in cui la apri.
      item(key = "lessons:live", contentType = LessonsContentType.Hero) {
        LiveLessonCard(
          blocksForToday = templateByDay[today.dayOfWeek].orEmpty(),
          now = { nowState.value.toLocalTime() },
        )
      }

      val weekAtOnce = metrics.columns() >= FluidColumnsDefaults.MaxColumns
      when {
        selectedTab == TAB_TIMETABLE && weekAtOnce -> {
          item(key = "lessons:template:week", contentType = LessonsContentType.TimetableRow) {
            WeekTimetableGrid(
              sections = templateSections,
              timetable = state.timetableTemplate,
              today = today.dayOfWeek,
              now = { nowState.value.toLocalTime() },
              onConfirm = { block, bounds -> slotOrigin = bounds; viewModel.startConfirming(block.primary) },
              onEdit = { block, bounds -> slotOrigin = bounds; viewModel.startEditing(block.primary) },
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
            item(
              key = "lessons:template:${section.day}:header",
              contentType = LessonsContentType.SectionHeader,
            ) {
              FluidSectionHeader(
                title = section.day.longLabel(),
                detail = "Orario ricorrente",
                modifier = dayMotionModifier,
              )
            }
            if (section.blocks.isEmpty()) {
              item(
                key = "lessons:template:${section.day}:empty",
                contentType = LessonsContentType.EmptyDay,
              ) {
                TimelineEmptyDay(
                  message = "Nessuno slot stabile per questa giornata.",
                  modifier = dayMotionModifier,
                )
              }
            } else {
              items(
                items = section.blocks,
                key = { block -> "lessons:template:${section.day}:${block.primary.time}:${block.primary.subject}" },
                contentType = { LessonsContentType.TimetableRow },
              ) { block ->
                var blockBounds by remember { mutableStateOf<Rect?>(null) }
                TimetableBlockRow(
                  block = block,
                  timetable = state.timetableTemplate,
                  onConfirm = { slotOrigin = blockBounds; viewModel.startConfirming(block.primary) },
                  onEdit = { slotOrigin = blockBounds; viewModel.startEditing(block.primary) },
                  modifier = dayMotionModifier.fluidExpandOrigin { blockBounds = it },
                )
              }
            }
          }
        }

        searching -> {
          item(key = "lessons:search:header", contentType = LessonsContentType.SectionHeader) {
            FluidSectionHeader(
              title = "Risultati",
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
                  detail = if (section.lessons.size == 1) "1 lezione" else "${section.lessons.size} lezioni",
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
            WeekNavigator(
              weekStart = currentWeekStart,
              weekOffset = weekOffset,
              onPrevious = { changeWeek(weekOffset - 1) },
              onNext = { if (weekOffset < 0) changeWeek(weekOffset + 1) },
              onToday = { changeWeek(0, selectToday = true) },
            )
          }
          item(key = "lessons:history:week-grid", contentType = LessonsContentType.TimetableRow) {
            WeekHistoryGrid(sections = historySections, today = today)
          }
        }

        else -> {
          item(key = "lessons:history:week", contentType = LessonsContentType.WeekNavigator) {
            WeekNavigator(
              weekStart = currentWeekStart,
              weekOffset = weekOffset,
              onPrevious = { changeWeek(weekOffset - 1) },
              onNext = { if (weekOffset < 0) changeWeek(weekOffset + 1) },
              onToday = { changeWeek(0, selectToday = true) },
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
                detail = "Lezioni svolte",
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
  // Portali, non sheet: dichiarati sempre, visibili quando c'e' uno slot selezionato. Un portale
  // dentro un `?.let` si smonterebbe alla chiusura e porterebbe via l'animazione di uscita.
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
      timetable = state.timetableTemplate,
      saveState = state.slotSaveState,
      saveError = state.lastMessage.takeIf { state.slotSaveState == FluidActionState.Failed },
      onDismiss = viewModel::dismissEditing,
      onSave = { edited -> viewModel.saveSlotOverride(slot, edited) },
      onReset = { viewModel.deleteSlotOverride(slot) },
    )
  }

  FluidGlassModalPortal(
    item = state.confirmingSlot ?: state.settingRoomSlot,
    onDismissRequest = viewModel::dismissConfirming,
    origin = { slotOrigin },
    paneTitle = "Conferma slot",
  ) { slot ->
    SlotConfirmationContent(
      slot = slot,
      enteringRoom = state.settingRoomSlot != null,
      saveState = state.slotSaveState,
      saveError = state.lastMessage.takeIf { state.slotSaveState == FluidActionState.Failed },
      onDismiss = viewModel::dismissConfirming,
      onContinue = { viewModel.startSettingRoom(slot) },
      onBack = { viewModel.startConfirming(slot) },
      onSave = { room -> viewModel.confirmSlotWithRoom(slot, room) },
      onRemoveConfirm = { viewModel.deleteSlotOverride(slot) },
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
    eyebrow = "Nessuna attività",
    tone = FluidTone.Neutral,
    modifier = modifier,
  )
}

@Composable
private fun TimetableBlockRow(
  block: SlotBlock,
  timetable: TimetableTemplate,
  onConfirm: () -> Unit,
  onEdit: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val primary = block.primary
  val isOverridden = block.allSlots.any {
    timetable.manualOverrides.containsKey(timetable.overrideFingerprint(it))
  }
  val isConfirmed = block.allSlots.all(TemplateSlot::confirmed)
  val displayRoom = block.allSlots
    .mapNotNull { it.room?.trim()?.takeIf(String::isNotBlank) }
    .firstOrNull()
  val kind = slotKind(block, timetable)
  FluidListRow(
    title = block.displaySubject.asReadableSubject(),
    subtitle = primary.teacher ?: "Docente non specificato",
    eyebrow = block.timeRangeLabel(),
    meta = listOfNotNull(
      displayRoom,
      when {
        isConfirmed -> "Confermato manualmente"
        isOverridden -> "Modificato manualmente"
        block.isMulti -> "Blocco ${block.allSlots.size}h · ${(primary.confidence * 100).toInt()}%"
        else -> "Ricorrenza ${(primary.confidence * 100).toInt()}% · ${countLabel(primary.sampleCount, "settimana", "settimane")}"
      },
    ).joinToString(" / "),
    // La piastrella porta il colore della materia, sul segno; lo stato dello slot lo dice il badge.
    tone = FluidTone.Neutral,
    leading = { SubjectRowIcon(primary.subject) },
    onClick = onConfirm,
    // Era un onLongClick che apriva la modifica senza dirlo. Il menu dice entrambe le cose che
    // questa riga sa fare, e il tap resta la piu' frequente.
    contextActions = {
      listOf(
        FluidContextAction(
          label = "Conferma",
          icon = FluidIcons.School,
          onClick = onConfirm,
        ),
        FluidContextAction(
          label = "Modifica",
          icon = FluidIcons.Edit,
          onClick = onEdit,
        ),
      )
    },
    // Etichetta e colore del badge escono dalla stessa espressione: prima erano due `when` paralleli
    // con soglie diverse (0.8 e 0.6 per il colore, 0.75 per l'etichetta), e a confidenza 0.78 la
    // riga si contraddiceva da sola dicendo "STABILE" in verde su un tono blu.
    labels = { FluidStatusBadge(kind.badgeLabel(block), tone = kind.tone()) },
    animatePress = true,
    modifier = modifier,
  )
}

/**
 * La settimana intera sulle ore: un giorno per colonna, ogni lezione alta quanto dura e piena del
 * colore della sua materia, come l'orario di carta attaccato al diario. Le ore sono a sinistra, la
 * lezione in corso ha un anello e la riga di adesso attraversa la colonna di oggi.
 *
 * I gesti sono gli stessi della riga lunga: tocco per confermare, pressione per modificare, e il
 * blocco toccato e' l'ancora da cui si apre il pannello. Badge e spiegazioni restano nella vista per
 * giorno, dove la riga e' larga quanto la pagina.
 */
@Composable
private fun WeekTimetableGrid(
  sections: List<TimetableDaySection>,
  timetable: TimetableTemplate,
  today: DayOfWeek,
  now: () -> LocalTime,
  onConfirm: (SlotBlock, Rect?) -> Unit,
  onEdit: (SlotBlock, Rect?) -> Unit,
) {
  val events = remember(sections) { timetableGridEvents(sections) }
  val range = remember(events) { timeGridRange(events.map { it.span }) }
  val shortest = remember(events) { events.minOfOrNull { it.span.minutes } ?: 60 }
  val minuteHeight = rememberTimeGridMinuteHeight(range, shortest)
  WeekTimeGrid(
    days = sections.map { TimeGridDay(label = it.day.longLabel(), isToday = it.day == today) },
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
      onConfirm = onConfirm,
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
  onConfirm: (SlotBlock, Rect?) -> Unit,
  onEdit: (SlotBlock, Rect?) -> Unit,
) {
  var bounds by remember { mutableStateOf<Rect?>(null) }
  // Letto dentro il derivato: il minuto che passa ricompone la cella solo quando cambia la risposta.
  val live by remember(block, isToday) { derivedStateOf { isToday && block.contains(now()) } }
  val room = block.allSlots.mapNotNull { it.room?.trim()?.takeIf(String::isNotBlank) }.firstOrNull()
  val kind = slotKind(block, timetable)
  SubjectBlock(
    // Il colore e' della prima materia del blocco, come il titolo: mai del nome unito.
    subject = block.primary.subject,
    modifier = Modifier
      .fillMaxSize()
      .fluidExpandOrigin { bounds = it }
      .semantics(mergeDescendants = true) {},
    live = live,
    onClick = { onConfirm(block, bounds) },
    onLongClick = { onEdit(block, bounds) },
  ) {
    val secondary = LocalContentColor.current.copy(alpha = 0.78f)
    Text(
      text = block.timeRangeLabel(),
      style = MaterialTheme.typography.labelSmall,
      color = secondary,
      maxLines = 1,
    )
    Text(
      text = block.displaySubject.asReadableSubject(),
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.SemiBold,
      maxLines = if (cell.compact) 1 else 3,
      overflow = TextOverflow.Ellipsis,
    )
    if (!cell.compact) {
      Text(
        text = listOfNotNull(room, kind.badgeLabel(block).lowercase().replaceFirstChar(Char::uppercase))
          .joinToString(" · "),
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
 * due schede si leggono allo stesso modo. Ogni cella dice ora, materia e argomento; una lezione
 * senza firma e senza argomento resta velata, perche' e' un buco del registro e non una lezione.
 */
@Composable
private fun WeekHistoryGrid(
  sections: List<HistoryDaySection>,
  today: LocalDate,
) {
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
              val recorded = lesson.isSigned || !lesson.topic.isNullOrBlank()
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .semantics(mergeDescendants = true) {}
                  .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                Text(
                  text = lesson.timeRangeLabel(),
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  text = lesson.subject,
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.SemiBold,
                  color = if (recorded) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = lesson.topic?.takeIf(String::isNotBlank)
                    ?: if (lesson.isSigned) "Argomento non inserito" else "Non firmata",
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

@Composable
private fun HistoryLessonRow(
  lesson: Lesson,
  modifier: Modifier = Modifier,
) {
  FluidListRow(
    title = lesson.subject.asReadableSubject(),
    subtitle = lesson.topic?.takeIf(String::isNotBlank)
      ?: if (lesson.isSigned) "Argomento non inserito" else "Lezione non firmata",
    eyebrow = lesson.timeRangeLabel(),
    meta = listOfNotNull(
      lesson.teacher?.takeIf(String::isNotBlank),
      lesson.room?.takeIf(String::isNotBlank),
    ).joinToString(" / ").ifBlank { null },
    tone = if (lesson.isSigned || !lesson.topic.isNullOrBlank()) {
      FluidTone.Success
    } else {
      FluidTone.Neutral
    },
    leading = { FluidIcon(FluidIcons.History, contentDescription = null) },
    labels = {
      FluidStatusBadge(
        label = if (lesson.isSigned) "FIRMATA" else "NON FIRMATA",
        tone = if (lesson.isSigned) FluidTone.Success else FluidTone.Neutral,
      )
    },
    modifier = modifier,
  )
}

@Composable
private fun WeekNavigator(
  weekStart: LocalDate,
  weekOffset: Int,
  onPrevious: () -> Unit,
  onNext: () -> Unit,
  onToday: () -> Unit,
) {
  // Lenti di vetro, non IconButton Material: sopra il fondale colorato della pagina il cerchio
  // grigio del ripple era l'unico controllo rimasto del vecchio vocabolario. Il fondale campionato
  // e' il canvas ambientale — il corpo conterrebbe queste stesse frecce.
  val emptyBackdrop = rememberEmptyGlassBackdrop()
  val backdrop = currentCanvasBackdrop() ?: emptyBackdrop
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FluidGlassIconButton(onClick = onPrevious, backdrop = backdrop) {
        FluidIcon(
          imageVector = FluidIcons.ChevronLeft,
          contentDescription = "Settimana precedente",
          tint = MaterialTheme.colorScheme.primary,
        )
      }
      Text(
        text = "Settimana del ${weekStart.format(weekHeaderFormatter)}",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
      )
      FluidGlassIconButton(onClick = onNext, backdrop = backdrop, enabled = weekOffset < 0) {
        FluidIcon(
          imageVector = FluidIcons.ChevronRight,
          contentDescription = "Settimana successiva",
          tint = MaterialTheme.colorScheme.primary,
        )
      }
    }
    if (weekOffset != 0) {
      FluidButton(
        text = "Oggi",
        onClick = onToday,
        modifier = Modifier.align(Alignment.End),
        style = FluidButtonStyle.Filled,
      )
    }
  }
}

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

private fun Lesson.timeRangeLabel(): String {
  val start = runCatching { LocalTime.parse(time) }.getOrNull() ?: return time
  val end = endTime
    ?.takeIf(String::isNotBlank)
    ?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
    ?: start.plusMinutes(durationMinutes.toLong())
  return "${start.format(timeFormatter)} - ${end.format(timeFormatter)}"
}

private fun TemplateSlot.timeRangeLabel(): String {
  val start = runCatching { LocalTime.parse(time) }.getOrNull() ?: return time
  val end = endTime
    ?.takeIf(String::isNotBlank)
    ?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
    ?: start.plusMinutes(durationMinutes.toLong())
  return "${start.format(timeFormatter)} - ${end.format(timeFormatter)}"
}

private fun String.toLocalDateOrNull(): LocalDate? {
  return runCatching { LocalDate.parse(this) }.getOrNull()
}

internal data class SlotBlock(
  val primary: TemplateSlot,
  val extra: List<TemplateSlot> = emptyList(),
) {
  val allSlots: List<TemplateSlot> = listOf(primary) + extra
  val isMulti: Boolean get() = extra.isNotEmpty()
  val displaySubject: String = allSlots.map { it.subject }.distinct().joinToString(" / ")

  private fun start(): LocalTime? = runCatching { LocalTime.parse(primary.time) }.getOrNull()

  /** La fine dell'ultimo slot, o l'inizio piu' la somma delle durate: una regola sola per tutti. */
  private fun end(start: LocalTime): LocalTime {
    val lastSlot = extra.lastOrNull() ?: primary
    return lastSlot.endTime
      ?.takeIf(String::isNotBlank)
      ?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
      ?: start.plusMinutes(allSlots.sumOf { it.durationMinutes }.toLong())
  }

  /** Se [time] cade dentro il blocco: e' la lezione in corso. */
  fun contains(time: LocalTime): Boolean {
    val start = start() ?: return false
    return !time.isBefore(start) && time.isBefore(end(start))
  }

  fun timeRangeLabel(): String {
    val start = start() ?: return primary.time
    return "${start.format(timeFormatter)} - ${end(start).format(timeFormatter)}"
  }

  /** Il blocco in minuti dalla mezzanotte, per la settimana sulle ore; null senza un'ora leggibile. */
  fun span(): MinuteSpan? {
    val start = start() ?: return null
    val from = start.toSecondOfDay() / 60
    val to = end(start).toSecondOfDay() / 60
    // Un orario sbagliato che finisce prima di cominciare occupa comunque un'ora, invece di sparire.
    return MinuteSpan(from, if (to > from) to else from + 60)
  }
}

/**
 * La lezione in corso adesso, se ce n'e' una.
 *
 * Il colore e' quello della materia: la card sta da sola in cima alla pagina, e il colore che dice
 * "sei qui" e' lo stesso del blocco che nella settimana dice "storia".
 *
 * [now] e' una lambda e non un valore: il `derivedStateOf` la legge dentro il blocco derivato, e
 * cosi' la card si ricompone solo quando cambia il *risultato*, non a ogni battito del minuto.
 * Passando un valore invece di una lambda il ticker smetterebbe di funzionare in silenzio.
 */
@Composable
private fun LiveLessonCard(
  blocksForToday: List<TemplateSlot>,
  now: () -> LocalTime,
  modifier: Modifier = Modifier,
) {
  val blocks = remember(blocksForToday) { blocksForToday.mergeIntoBlocks() }
  val live by remember(blocks) { derivedStateOf { liveSlot(blocks, now()) } }
  val current = live ?: return

  FluidVividCard(colors = subjectPalette().vivid(current.block.primary.subject), modifier = modifier) {
    Text(
      text = "ADESSO",
      style = FluidTextStyles.uppercaseCaption,
      color = LocalContentColor.current.copy(alpha = 0.75f),
    )
    Spacer(modifier = Modifier.height(4.dp))
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = current.block.displaySubject,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          maxLines = 2,
        )
        Text(
          text = listOfNotNull(
            current.block.timeRangeLabel(),
            current.block.primary.room?.takeIf(String::isNotBlank),
            current.block.primary.teacher?.takeIf(String::isNotBlank),
          ).joinToString(" - "),
          style = MaterialTheme.typography.bodySmall,
          color = LocalContentColor.current.copy(alpha = 0.78f),
          maxLines = 1,
        )
      }
      Text(
        text = if (current.minutesRemaining <= 0L) "sta finendo" else "${current.minutesRemaining}'",
        style = FluidTextStyles.numeric,
        fontWeight = FontWeight.Bold,
        color = LocalContentColor.current,
      )
    }
  }
}

/**
 * Che tipo di riga e' uno slot dell'orario.
 *
 * Da qui vengono sia il tono sia il badge, cosi' non possono dissentire — ed e' l'unico modo di
 * avere una soglia sola invece di due che scivolano una rispetto all'altra.
 */
internal enum class SlotKind { Confirmed, Overridden, Block, Stable, Dynamic }

/** Sopra questa confidenza una ricorrenza si considera stabile. Una soglia, non due. */
internal const val SlotStableConfidence = 0.75f

internal fun TimetableTemplate.overrideFingerprint(slot: TemplateSlot): String =
  manualOverrides.entries.firstOrNull { it.value == slot }?.key ?: slot.slotFingerprint()

internal fun slotKind(block: SlotBlock, timetable: TimetableTemplate): SlotKind {
  val isOverridden = block.allSlots.any { timetable.manualOverrides.containsKey(timetable.overrideFingerprint(it)) }
  return when {
    block.allSlots.all(TemplateSlot::confirmed) -> SlotKind.Confirmed
    isOverridden -> SlotKind.Overridden
    block.isMulti -> SlotKind.Block
    block.primary.confidence >= SlotStableConfidence -> SlotKind.Stable
    else -> SlotKind.Dynamic
  }
}

/**
 * Il tono dice **cos'e'** la riga, non quanto e' sicuro l'algoritmo.
 *
 * Erano sei gradini di fiducia colorati, che dentro una lista raggruppata trasformano un gruppo
 * ordinato in una mappa di calore. La confidenza numerica resta dove e' gia' una parola: nel meta
 * ("Ricorrenza 62% - 8 settimane") e nel badge.
 */
internal fun SlotKind.tone(): FluidTone = when (this) {
  SlotKind.Confirmed -> FluidTone.Success
  SlotKind.Overridden -> FluidTone.Info
  SlotKind.Block, SlotKind.Stable -> FluidTone.Neutral
  SlotKind.Dynamic -> FluidTone.Warning
}

internal fun SlotKind.badgeLabel(block: SlotBlock): String = when (this) {
  SlotKind.Confirmed -> "CONFERMATO"
  SlotKind.Overridden -> "MODIFICATO"
  SlotKind.Block -> "BLOCCO ${block.allSlots.size}H"
  SlotKind.Stable -> "STABILE"
  SlotKind.Dynamic -> "DINAMICO"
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
 * cominciata, all'istante di fine e' gia' finita. Il calcolo della fine e' lo stesso di
 * [SlotBlock.timeRangeLabel] — l'ora dell'ultimo slot, o l'inizio piu' la somma delle durate.
 */
internal fun liveSlot(blocks: List<SlotBlock>, now: LocalTime): LiveSlot? = blocks
  .asSequence()
  .mapNotNull { block ->
    val start = runCatching { LocalTime.parse(block.primary.time) }.getOrNull()
      ?: return@mapNotNull null
    val lastSlot = block.extra.lastOrNull() ?: block.primary
    val end = lastSlot.endTime
      ?.takeIf(String::isNotBlank)
      ?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
      ?: start.plusMinutes(block.allSlots.sumOf { it.durationMinutes }.toLong())
    if (now < start || now >= end) return@mapNotNull null
    LiveSlot(
      block = block,
      start = start,
      end = end,
      minutesRemaining = java.time.temporal.ChronoUnit.MINUTES.between(now, end),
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

private enum class SlotConfirmationStep {
  Review,
  Room,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SlotConfirmationContent(
  slot: TemplateSlot,
  enteringRoom: Boolean,
  saveState: FluidActionState,
  saveError: String?,
  onDismiss: () -> Unit,
  onContinue: () -> Unit,
  onBack: () -> Unit,
  onSave: (String?) -> Unit,
  onRemoveConfirm: () -> Unit,
) {
  var room by rememberSaveable(slot.slotFingerprint()) { mutableStateOf(slot.room.orEmpty()) }
  val step = if (enteringRoom) SlotConfirmationStep.Room else SlotConfirmationStep.Review

  Box {
    AnimatedContent(
      targetState = step,
      transitionSpec = {
        val entering = if (targetState == SlotConfirmationStep.Room) {
          slideInHorizontally(
            initialOffsetX = { width -> width / 3 },
            animationSpec = FluidMotion.standard(),
          ) + fadeIn(FluidMotion.fadeIn(140))
        } else {
          slideInHorizontally(
            initialOffsetX = { width -> -width / 3 },
            animationSpec = FluidMotion.standard(),
          ) + fadeIn(FluidMotion.fadeIn(140))
        }
        val leaving = if (targetState == SlotConfirmationStep.Room) {
          slideOutHorizontally(
            targetOffsetX = { width -> -width / 4 },
            animationSpec = FluidMotion.standard(),
          ) + fadeOut(FluidMotion.fadeOut(110))
        } else {
          slideOutHorizontally(
            targetOffsetX = { width -> width / 4 },
            animationSpec = FluidMotion.standard(),
          ) + fadeOut(FluidMotion.fadeOut(110))
        }
        entering togetherWith leaving using SizeTransform(clip = true)
      },
      label = "slot confirmation step",
    ) { currentStep ->
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 24.dp, vertical = 12.dp)
          .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        when (currentStep) {
          SlotConfirmationStep.Review -> {
            Text(
              text = if (slot.confirmed) "Slot confermato" else "Conferma questo slot",
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.SemiBold,
            )
            FluidListRow(
              title = slot.subject,
              subtitle = slot.teacher ?: "Docente non specificato",
              eyebrow = slot.timeRangeLabel(),
              meta = slot.room?.takeIf(String::isNotBlank),
              tone = if (slot.confirmed) FluidTone.Success else FluidTone.Info,
              leading = { FluidIcon(FluidIcons.School, contentDescription = null) },
              labels = {
                FluidStatusBadge(
                  label = if (slot.confirmed) "CONFERMATO" else "DA VERIFICARE",
                  tone = if (slot.confirmed) FluidTone.Success else FluidTone.Info,
                )
              },
            )
            Text(
              text = if (slot.confirmed) {
                "Puoi rimuovere la conferma e lasciare che l'orario venga rivalutato."
              } else {
                "Conferma materia, docente e fascia oraria; nel passaggio successivo puoi aggiungere l'aula."
              },
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (slot.confirmed) {
              FluidInputErrorPill(message = saveError)
              FluidButton(
                text = "Rimuovi conferma",
                onClick = onRemoveConfirm,
                style = FluidButtonStyle.Tinted,
                fillWidth = true,
              )
            } else {
              FluidButton(
                text = "Continua",
                onClick = onContinue,
                style = FluidButtonStyle.Filled,
                fillWidth = true,
              )
            }
            FluidButton(
              text = "Annulla",
              onClick = onDismiss,
              style = FluidButtonStyle.Plain,
              fillWidth = true,
            )
          }

          SlotConfirmationStep.Room -> {
            Text(
              text = "Aula dello slot",
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.SemiBold,
            )
            Text(
              text = "L'aula è facoltativa: la conferma dell'orario resta valida anche senza inserirla.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FluidTextField(
              value = room,
              onValueChange = { room = it },
              modifier = Modifier.fillMaxWidth(),
              label = "Aula (opzionale)",
              placeholder = "es. P1 Aula 21",
              clearDroplet = true,
              glass = false,
            )
            FluidInputErrorPill(message = saveError)
            FluidDropletActionButton(
              label = "Conferma${room.trim().takeIf(String::isNotBlank)?.let { " · $it" }.orEmpty()}",
              state = saveState,
              onClick = { onSave(room.trim().ifBlank { null }) },
              modifier = Modifier.fillMaxWidth(),
              icon = FluidIcons.Check,
              style = FluidGlassButtonStyle.Filled(MaterialTheme.colorScheme.primary),
            )
            FluidButton(
              text = "Conferma senza aula",
              onClick = { onSave(null) },
              enabled = saveState !is FluidActionState.Working,
              style = FluidButtonStyle.Tinted,
              fillWidth = true,
            )
            FluidButton(
              text = "Indietro",
              onClick = onBack,
              style = FluidButtonStyle.Plain,
              fillWidth = true,
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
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
      Row(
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
