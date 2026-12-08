package dev.antigravity.classevivaexpressive.feature.grades

import android.net.Uri

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.AriaPublishedPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureHero
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAriaOpener
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PublishAriaPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.GradeCard
import dev.antigravity.classevivaexpressive.core.designsystem.theme.GradeDetailContent
import dev.antigravity.classevivaexpressive.core.designsystem.theme.GradePill
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.designsystem.theme.countLabel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.gradeBand
import dev.antigravity.classevivaexpressive.core.designsystem.theme.gradePaneTint
import dev.antigravity.classevivaexpressive.core.designsystem.theme.gradeTone
import dev.antigravity.classevivaexpressive.core.designsystem.theme.gradeVividColors
import dev.antigravity.classevivaexpressive.core.designsystem.theme.lastSyncLabel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.noticeMessage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.toFluid
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectGoal
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.effectiveWeight
import dev.antigravity.classevivaexpressive.core.domain.model.overallGradeAverage
import dev.antigravity.classevivaexpressive.core.domain.model.subjectGradeAverage
import dev.antigravity.classevivaexpressive.core.domain.util.parseDecimal
import dev.antigravity.fluidengine.ui.fluid.FluidBarChart
import dev.antigravity.fluidengine.ui.fluid.FluidBarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChartSeries
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidColumnsDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidContainerScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassTabs
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidInputErrorPill
import dev.antigravity.fluidengine.ui.fluid.FluidLineChart
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSelect
import dev.antigravity.fluidengine.ui.fluid.FluidSelectOption
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.FluidTextStyles
import dev.antigravity.fluidengine.ui.fluid.FluidVividCard
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.FluidDropletActionButton
import dev.antigravity.fluidengine.ui.fluid.fluidExpandOrigin
import dev.antigravity.fluidengine.ui.fluid.fluidGlassGroups
import dev.antigravity.fluidengine.ui.fluid.fluidGridItems
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Insights
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.Save
import dev.antigravity.fluidengine.ui.fluid.icons.Settings
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.fluid.icons.Star
import dev.antigravity.fluidengine.ui.fluid.rememberFluidScreenMetrics
import dev.antigravity.fluidengine.ui.theme.FluidEditorialCard
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidMetricTile
import dev.antigravity.fluidengine.ui.theme.FluidSyncNotice
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAB_RECENT = "Ultimi"
private const val TAB_SUBJECTS = "Per materia"
private val italianLocale: Locale = Locale.forLanguageTag("it-IT")
private val gradeChartDateFormatter = DateTimeFormatter.ofPattern("d MMM", italianLocale)
private val historyDateTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", italianLocale)

data class GradesUiState(
  val grades: List<Grade> = emptyList(),
  val periods: List<Period> = emptyList(),
  val seenGradeIds: Set<String> = emptySet(),
  val subjectGoals: List<SubjectGoal> = emptyList(),
  val selectedPeriodCode: String? = null,
  val selectedGradeId: String? = null,
  val isRefreshing: Boolean = false,
  val syncStatus: SyncStatus = SyncStatus(),
)

/** Facts the docked bar cycles through on the grades screen. Empty values are simply not offered. */
/**
 * What the docked bar says about this screen once the title has left it.
 *
 * New marks first, then the two numbers a student actually acts on. How many marks exist in total
 * is not one of them, and it used to hold the bar for as long as the average did.
 */
internal fun buildGradesFacets(grades: List<Grade>, seenGradeIds: Set<String>): List<String> = buildList {
  val unseen = grades.count { it.id !in seenGradeIds }
  if (unseen > 0) add(if (unseen == 1) "1 voto nuovo" else "$unseen voti nuovi")
  val numeric = grades.mapNotNull { it.numericValue }
  calculateOverallAverage(grades)?.let { add("Media ${it.format2()}") }
  val insufficient = numeric.count { it < 6.0 }
  if (insufficient > 0) {
    add(if (insufficient == 1) "1 insufficienza" else "$insufficient insufficienze")
  }
}

private data class GradesContentState(
  val grades: List<Grade>,
  val periods: List<Period>,
  val seenGradeIds: Set<String>,
  val subjectGoals: List<SubjectGoal>,
)

@HiltViewModel
class GradesViewModel @Inject constructor(
  private val gradesRepository: GradesRepository,
  private val dashboardRepository: DashboardRepository,
) : ViewModel() {
  private val selectedPeriodCode = MutableStateFlow<String?>(null)
  private val selectedGradeId = MutableStateFlow<String?>(null)
  private val isRefreshing = MutableStateFlow(false)
  private val goalSave = MutableStateFlow<FluidActionState>(FluidActionState.Idle)
  internal val goalSaveState = goalSave.asStateFlow()

  private val contentState = combine(
    gradesRepository.observeGrades(),
    gradesRepository.observePeriods(),
    gradesRepository.observeSeenGradeStates(),
    gradesRepository.observeSubjectGoals(),
  ) { grades, periods, seenStates, subjectGoals ->
    GradesContentState(
      grades = grades,
      periods = periods,
      seenGradeIds = seenStates.map { it.gradeId }.toSet(),
      subjectGoals = subjectGoals,
    )
  }

  val state = combine(
    contentState,
    selectedPeriodCode,
    selectedGradeId,
    isRefreshing,
    dashboardRepository.observeDashboard(),
  ) { content, periodCode, gradeId, refreshing, dashboard ->
    GradesUiState(
      grades = content.grades,
      periods = content.periods,
      seenGradeIds = content.seenGradeIds,
      subjectGoals = content.subjectGoals,
      selectedPeriodCode = periodCode,
      selectedGradeId = gradeId,
      isRefreshing = refreshing,
      syncStatus = dashboard.syncStatus,
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GradesUiState())

  init {
    requestRefresh(force = false, showIndicator = false)
  }

  fun refresh() {
    requestRefresh(force = true, showIndicator = true)
  }

  fun selectPeriod(periodCode: String?) {
    selectedPeriodCode.value = periodCode
  }

  fun openGrade(gradeId: String) {
    selectedGradeId.value = gradeId
    viewModelScope.launch { gradesRepository.markGradeSeen(gradeId) }
  }

  fun markGradesSeen(gradeIds: List<String>) {
    val distinctIds = gradeIds.distinct().filter(String::isNotBlank)
    if (distinctIds.isEmpty()) return
    viewModelScope.launch {
      distinctIds.forEach { gradeId ->
        gradesRepository.markGradeSeen(gradeId)
      }
    }
  }

  fun dismissGrade() {
    selectedGradeId.value = null
  }

  fun saveGoal(subject: String, periodCode: String?, targetAverage: Double) {
    viewModelScope.launch { gradesRepository.saveSubjectGoal(subject, periodCode, targetAverage) }
  }

  internal fun saveGoalWithFeedback(subject: String, periodCode: String?, targetAverage: Double) {
    val previous = goalSave.value
    if (previous is FluidActionState.Working || previous == FluidActionState.Succeeded) return
    if (!goalSave.compareAndSet(previous, FluidActionState.Working())) return
    viewModelScope.launch {
      try {
        gradesRepository.saveSubjectGoal(subject, periodCode, targetAverage)
        goalSave.value = FluidActionState.Succeeded
      } catch (cancelled: CancellationException) {
        goalSave.value = FluidActionState.Idle
        throw cancelled
      } catch (_: Exception) {
        goalSave.value = FluidActionState.Failed
      }
    }
  }

  internal fun clearGoalSaveFailure() {
    goalSave.compareAndSet(FluidActionState.Failed, FluidActionState.Idle)
  }

  internal fun dismissGoalSaved() {
    goalSave.compareAndSet(FluidActionState.Succeeded, FluidActionState.Idle)
  }

  fun clearGoal(subject: String, periodCode: String?) {
    viewModelScope.launch { gradesRepository.removeSubjectGoal(subject, periodCode) }
  }


  private fun requestRefresh(force: Boolean, showIndicator: Boolean) {
    viewModelScope.launch {
      if (showIndicator) {
        isRefreshing.value = true
      }
      gradesRepository.refreshGrades(force = force)
      isRefreshing.value = false
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GradesRoute(
  initialGradeId: String? = null,
  onInitialGradeConsumed: (String) -> Unit = {},
  onOpenGrade: ((String) -> Unit)? = null,
  modifier: Modifier = Modifier,
  viewModel: GradesViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val context = androidx.compose.ui.platform.LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  var selectedTab by rememberSaveable { mutableStateOf(TAB_RECENT) }
  var searchQuery by rememberSaveable { mutableStateOf("") }
  var goalDialogSubject by rememberSaveable { mutableStateOf<String?>(null) }
  val goalSaveState by viewModel.goalSaveState.collectAsStateWithLifecycle()
  var detailSubject by rememberSaveable { mutableStateOf<String?>(null) }

  // Da dove nasce la finestra. Fluid-physics fa viaggiare la silhouette dal rettangolo della riga
  // toccata al pannello: senza questo l'origine e' nulla e il pop-up si apre dal centro, cioe'
  // arriva come una forma nuova invece di essere la riga che si e' trasformata.
  var gradeOrigin by remember { mutableStateOf<Rect?>(null) }
  var subjectOrigin by remember { mutableStateOf<Rect?>(null) }

  val effectivePeriodCode = remember(state.periods, state.selectedPeriodCode, state.grades) {
    if (state.selectedPeriodCode != null) state.selectedPeriodCode else {
      val latestGrade = state.grades.maxByOrNull { it.date }
      latestGrade?.periodCode ?: selectCurrentPeriodCode(state.periods, null)
    }
  }
  
  val filteredGrades = remember(state.grades, state.periods, effectivePeriodCode) {
    filterGradesByPeriod(state.grades, state.periods, effectivePeriodCode)
  }
  
  val overallAverage = remember(state.grades) {
    calculateOverallAverage(state.grades)
  }
  
  val periodAverage = remember(filteredGrades) {
    calculateOverallAverage(filteredGrades)
  }
  
  val subjectRows = remember(filteredGrades, state.subjectGoals, effectivePeriodCode) {
    buildSubjectRows(filteredGrades, state.subjectGoals, effectivePeriodCode)
  }
  
  val riskSubjectsCount = remember(subjectRows) {
    subjectRows.count { it.average != null && it.average < 6.0 }
  }

  val selectedGrade = remember(state.grades, state.selectedGradeId) {
    state.grades.firstOrNull { it.id == state.selectedGradeId }
  }

  val query = searchQuery.trim()
  val recentGrades = remember(filteredGrades, query) {
    filteredGrades.filter { grade ->
      query.isEmpty() || listOfNotNull(
        grade.subject, grade.valueLabel, grade.type, grade.description, grade.notes, grade.teacher,
      ).any { it.contains(query, ignoreCase = true) }
    }.sortedByDescending { it.date }
  }
  val visibleSubjects = remember(subjectRows, query) {
    subjectRows.filter { it.subject.contains(query, ignoreCase = true) }
  }
  val periodUnseen = remember(filteredGrades, state.seenGradeIds) {
    filteredGrades.filterNot { state.seenGradeIds.contains(it.id) }
  }
  val openGrade: (String) -> Unit = { gradeId ->
    if (onOpenGrade != null) onOpenGrade(gradeId) else viewModel.openGrade(gradeId)
  }

  LaunchedEffect(goalSaveState) {
    if (goalSaveState == FluidActionState.Succeeded) {
      goalDialogSubject = null
      viewModel.dismissGoalSaved()
    }
  }

  LaunchedEffect(initialGradeId, state.grades) {
    val gradeId = initialGradeRequestToOpen(
      requestedGradeId = initialGradeId,
      availableGrades = state.grades,
    ) ?: return@LaunchedEffect
    // Route arguments are commands, not persistent selection state. Consume before opening so a
    // saved top-level back-stack entry cannot replay the detail when the user returns to Voti.
    onInitialGradeConsumed(gradeId)
    viewModel.openGrade(gradeId)
  }

  val titleFacets = remember(filteredGrades, state.seenGradeIds) {
    buildGradesFacets(filteredGrades, state.seenGradeIds)
  }

  val metrics = rememberFluidScreenMetrics()

  FluidScreen(
    modifier = modifier,
    title = "Voti",
    // Su uno schermo largo i voti stanno in griglia: una colonna di card vivide larga undici
    // centimetri e' una fila di bandiere, due o tre affiancate sono un quadro dell'anno.
    contentMaxWidth = FluidColumnsDefaults.WideContentMaxWidth,
    metrics = metrics,
    ambient = FeatureIdentity.Grades.ambient(),
    subtitle = state.syncStatus.lastSyncLabel(),
    titleFacets = titleFacets,
    toolbar = {
      sync(status = state.syncStatus.toFluid(), onRetry = viewModel::refresh)
      button("refresh", FluidIcons.Refresh, "Aggiorna", onClick = viewModel::refresh)
    },
    search = if (state.grades.isNotEmpty() || searchQuery.isNotBlank()) {
      FluidSearchSpec.search(
        query = searchQuery,
        onQueryChange = { searchQuery = it },
        prompt = "Cerca voti o materie",
        placement = FluidSearchPlacement.TopBar,
        behavior = FluidSearchBehavior.CollapseToButton,
      )
    } else {
      null
    },
    isRefreshing = state.isRefreshing,
    onRefresh = viewModel::refresh,
    itemSpacing = 18.dp,
  ) {
    // Whatever the sync could not deliver, said where the missing data would have been. Reserved
    // only when there is something to say, so an ordinary page keeps its first item at the top.
    if (state.syncStatus.noticeMessage() != null) {
      item {
        FluidSyncNotice(status = state.syncStatus.toFluid(), onRetry = viewModel::refresh)
      }
    }
    if (query.isEmpty()) {
      item {
        FeatureHero(
          identity = FeatureIdentity.Grades,
          eyebrow = effectivePeriodLabel(state.periods, effectivePeriodCode),
          value = periodAverage?.format2() ?: "--",
          label = "media del periodo",
          icon = FluidIcons.Insights,
        )
      }
      // I fatti secondari del vecchio pannello, come superfici della pagina. Il tono della media
      // annuale dice gia' da solo se l'anno regge; le materie a rischio si accendono solo quando
      // esistono.
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          FluidMetricTile(
            label = "Media annuale",
            value = overallAverage?.format2() ?: "--",
            detail = "tutto l'anno",
            modifier = Modifier.weight(1f),
            tone = gradeTone(overallAverage),
            glass = true,
          )
          FluidMetricTile(
            label = "Valutazioni",
            value = filteredGrades.size.toString(),
            detail = "nel periodo",
            modifier = Modifier.weight(1f),
            glass = true,
          )
          FluidMetricTile(
            label = "A rischio",
            value = riskSubjectsCount.toString(),
            detail = if (riskSubjectsCount == 1) "materia" else "materie",
            modifier = Modifier.weight(1f),
            tone = if (riskSubjectsCount > 0) FluidTone.Warning else FluidTone.Neutral,
            glass = true,
          )
        }
      }

      if (selectedTab == TAB_RECENT && filteredGrades.isNotEmpty()) {
        item(key = "grades:trend") { GradeTrendChart(filteredGrades) }
      }
    }

    // Un periodo solo non si sceglie: il selettore era una pastiglia sola, gia' accesa, che
    // ripeteva il nome scritto nella fascia sopra. Compare quando c'e' davvero un'alternativa.
    val choosablePeriods = state.periods.size > 1
    if (metrics.columns() > 1) {
      // Largo, i due selettori stanno su una riga: stirati da bordo a bordo erano due barre lunghe
      // come la pagina per due o tre parole ciascuna. Con un periodo solo le schede restano a
      // meta' riga, allineate alla colonna di sinistra.
      item {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (choosablePeriods) {
            Box(modifier = Modifier.weight(1f)) {
              PeriodSelector(
                periods = state.periods,
                selectedCode = effectivePeriodCode,
                onSelect = viewModel::selectPeriod,
              )
            }
          }
          Box(modifier = Modifier.weight(1f)) {
            FluidGlassTabs(
              options = listOf(TAB_RECENT, TAB_SUBJECTS),
              selected = selectedTab,
              onSelect = { selectedTab = it },
              label = { it },
            )
          }
          if (!choosablePeriods) Spacer(modifier = Modifier.weight(1f))
        }
      }
    } else {
      if (choosablePeriods) {
        item {
          PeriodSelector(
            periods = state.periods,
            selectedCode = effectivePeriodCode,
            onSelect = viewModel::selectPeriod,
          )
        }
      }

      item {
        FluidGlassTabs(
          options = listOf(TAB_RECENT, TAB_SUBJECTS),
          selected = selectedTab,
          onSelect = { selectedTab = it },
          label = { it },
        )
      }
    }

    if (query.isEmpty() && periodUnseen.isNotEmpty()) {
      item {
        FluidChip(
          label = "Segna tutto come già visto",
          selected = false,
          onClick = { viewModel.markGradesSeen(periodUnseen.map(Grade::id)) },
        )
      }
    }

    when (selectedTab) {
      TAB_RECENT -> {
        if (recentGrades.isEmpty() && query.isNotEmpty()) {
          item { FluidEmptyState(title = "Nessun voto trovato", detail = "Prova con un'altra ricerca.") }
        } else if (filteredGrades.isEmpty()) {
          item {
            FluidEmptyState(
              title = "Nessun voto in questo periodo",
              detail = if (choosablePeriods) {
                "Scegli un altro periodo, o torna quando i docenti avranno registrato i primi voti."
              } else {
                "Compariranno qui appena i docenti li registrano."
              },
            )
          }
        } else {
          // Card separate, non righe in un gruppo: il colore della fascia E' l'informazione, e la
          // superficie intera lo porta. Superfici piccole e opache — il tetto texture che impone
          // fluidGlassGroups alle liste su vetro qui non e' in gioco.
          fluidGridItems(
            items = recentGrades,
            columns = metrics.columns(minColumn = FluidColumnsDefaults.MinCard),
            key = Grade::id,
          ) { grade ->
            var rowBounds by remember { mutableStateOf<Rect?>(null) }
            val unseen = !state.seenGradeIds.contains(grade.id)
            val readableDate = remember(grade.date) { grade.date.toReadableDate() }
            val meta = remember(grade.description, grade.notes, grade.teacher) {
              listOfNotNull(
                grade.description ?: grade.notes,
                grade.teacher,
              ).joinToString(" / ").ifBlank { null }
            }

            GradeCard(
              valueLabel = grade.valueLabel,
              numericValue = grade.numericValue,
              title = grade.subject,
              subtitle = listOf(grade.type.ifBlank { "Valutazione" }, readableDate).joinToString(" · "),
              modifier = Modifier.fluidExpandOrigin { rowBounds = it },
              meta = meta,
              unseen = unseen,
              edited = grade.history.isNotEmpty(),
              onClick = { gradeOrigin = rowBounds; openGrade(grade.id) },
              // Le stesse cose che il tap sa fare, ma dette: una pressione lunga che apre un menu
              // e' un gesto che si scopre, una che fa una cosa sola in silenzio no.
              contextActions = {
                listOf(
                  FluidContextAction(
                    label = "Dettaglio",
                    icon = FluidIcons.Star,
                    onClick = { gradeOrigin = rowBounds; openGrade(grade.id) },
                  ),
                  FluidContextAction(
                    label = "Condividi",
                    icon = FluidIcons.Share,
                    onClick = { allowLeaving(); shareGrade(context, grade) },
                  ),
                )
              },
            )
          }
        }
      }

      TAB_SUBJECTS -> {
        if (visibleSubjects.isEmpty() && query.isNotEmpty()) {
          item { FluidEmptyState(title = "Nessuna materia trovata", detail = "Prova con un'altra ricerca.") }
        } else if (subjectRows.isEmpty()) {
          item {
            // Senza nessun voto il motivo non e' che mancano quelli numerici: non c'e' niente.
            if (filteredGrades.isEmpty()) {
              FluidEmptyState(
                title = "Nessun voto in questo periodo",
                detail = "Le medie per materia compaiono con i primi voti.",
              )
            } else {
              FluidEmptyState(
                title = "Mancano voti numerici",
                detail = "Le medie per materia vengono calcolate solo in presenza di valutazioni con valore decimale.",
              )
            }
          }
        } else {
          // La media di una materia e' un voto come gli altri: stessa card, stesso colore, stessa
          // scala. Erano righe grigie con una pill, cioe' il vecchio vocabolario sopravvissuto in
          // una scheda sola.
          if (query.isEmpty()) {
            item(key = "grades:subject-averages") { SubjectAveragesChart(visibleSubjects) }
          }
          fluidGridItems(
            items = visibleSubjects,
            columns = metrics.columns(minColumn = FluidColumnsDefaults.MinCard),
            key = SubjectRow::subject,
          ) { row ->
            var rowBounds by remember { mutableStateOf<Rect?>(null) }
            GradeCard(
              valueLabel = row.average?.format2() ?: "--",
              numericValue = row.average,
              title = row.subject,
              modifier = Modifier.fluidExpandOrigin { rowBounds = it },
              subtitle = row.detail,
              meta = listOfNotNull(
                row.meta.ifBlank { null },
                row.target?.let { "Obiettivo ${it.format1()}" },
              ).joinToString(" · ").ifBlank { null },
              onClick = { subjectOrigin = rowBounds; detailSubject = row.subject },
              contextActions = {
                listOf(
                  FluidContextAction(
                    label = "Dettaglio materia",
                    icon = FluidIcons.Insights,
                    onClick = { subjectOrigin = rowBounds; detailSubject = row.subject },
                  ),
                )
              },
            )
          }
        }
      }
    }
  }

  // Portali, non sheet: dichiarati sempre, visibili a comando — un portale dentro un `?.let` si
  // smonterebbe alla chiusura e porterebbe via l'animazione di uscita.
  FluidGlassModalPortal(
    item = detailSubject,
    onDismissRequest = { detailSubject = null },
    origin = { subjectOrigin },
    paneTitle = "Dettaglio materia",
  ) { subject ->
    SubjectDetailContent(
      subject = subject,
      grades = filteredGrades.filter { it.subject == subject },
      onOpenGrade = openGrade,
      onSetGoal = {
        viewModel.clearGoalSaveFailure()
        goalDialogSubject = subject
      },
    )
  }

  FluidGlassModalPortal(
    item = goalDialogSubject,
    onDismissRequest = {
      if (goalSaveState !is FluidActionState.Working) goalDialogSubject = null
    },
    paneTitle = "Obiettivo materia",
  ) { subject ->
    val selectedGoal = state.subjectGoals.firstOrNull { it.subject == subject && it.periodCode == effectivePeriodCode }
      ?: state.subjectGoals.firstOrNull { it.subject == subject && it.periodCode == null }

    GoalContent(
      subject = subject,
      initialValue = selectedGoal?.targetAverage ?: 6.0,
      periodLabel = effectivePeriodLabel(state.periods, effectivePeriodCode),
      actionState = goalSaveState,
      onEdit = viewModel::clearGoalSaveFailure,
      onDismiss = { goalDialogSubject = null },
      onClear = {
        viewModel.clearGoal(subject, effectivePeriodCode)
        goalDialogSubject = null
      },
      onSave = { target -> viewModel.saveGoalWithFeedback(subject, effectivePeriodCode, target) },
    )
  }

  PublishAriaPage(
    remember(selectedGrade) {
      selectedGrade?.let { grade ->
        AriaPublishedPage(
          title = "${grade.subject} · ${grade.valueLabel}",
          kind = "grade_detail",
          address = "classevivaexpressive://open/grades?gradeId=${Uri.encode(grade.id)}",
          lines = listOfNotNull(
            grade.date.takeIf(String::isNotBlank)?.let { "Data: $it" },
            grade.type?.takeIf(String::isNotBlank)?.let { "Tipo: $it" },
            grade.description?.takeIf(String::isNotBlank)?.take(800),
            grade.notes?.takeIf(String::isNotBlank)?.take(800),
          ),
          // F8.123: descrizioni e note del voto sono scritte dal docente.
          untrusted = true,
        )
      }
    },
  )

  FluidGlassModalPortal(
    item = selectedGrade,
    onDismissRequest = viewModel::dismissGrade,
    origin = { gradeOrigin },
    paneTitle = "Dettaglio voto",
    paneTint = selectedGrade?.let { gradePaneTint(it) },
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
  ) { grade ->
    GradeDetailContent(
      grade = grade,
      dateLabel = grade.date.toReadableDate(),
      historyDateLabel = { it.toReadableDateTime() },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GradeDetailRoute(
  gradeId: String,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  viewModel: GradesViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val grade = remember(state.grades, gradeId) { state.grades.firstOrNull { it.id == gradeId } }
  LaunchedEffect(gradeId) {
    viewModel.markGradesSeen(listOf(gradeId))
  }

  if (grade == null) {
    FluidScreen(
      title = "Dettaglio voto",
      modifier = modifier,
      onBack = onBack,
    ) {
      item(key = "grade-detail-missing") {
        FluidEmptyState(
          title = "Voto non disponibile",
          detail = "La valutazione potrebbe essere stata rimossa o non ancora sincronizzata.",
        )
      }
    }
    return
  }

  PublishAriaPage(
    remember(grade) {
      AriaPublishedPage(
        title = "${grade.subject} · ${grade.valueLabel}",
        kind = "grade_detail",
        address = "classevivaexpressive://open/grades?gradeId=${Uri.encode(grade.id)}",
        lines = listOfNotNull(
          grade.date.takeIf(String::isNotBlank)?.let { "Data: $it" },
          grade.type?.takeIf(String::isNotBlank)?.let { "Tipo: $it" },
          grade.description?.takeIf(String::isNotBlank)?.take(800),
          grade.notes?.takeIf(String::isNotBlank)?.take(800),
        ),
        untrusted = true,
      )
    },
  )

  FluidContainerScaffold(
    ambient = FeatureIdentity.Grades.ambient(),
    title = "Dettaglio voto",
    modifier = modifier,
    onBack = onBack,
    hero = {
      Text(text = grade.subject, style = MaterialTheme.typography.headlineSmall)
      // La cronologia sta dentro il dettaglio, una volta sola: qui c'era un secondo tasto che
      // apriva una seconda copia della stessa storia sotto la prima.
      GradeDetailContent(
        grade = grade,
        dateLabel = grade.date.toReadableDate(),
        historyDateLabel = { it.toReadableDateTime() },
        onTint = false,
      )
    },
  )
}

@Composable
private fun SubjectDetailContent(
  subject: String,
  grades: List<Grade>,
  onOpenGrade: (String) -> Unit,
  onSetGoal: () -> Unit
) {
  val writtenAvg = calculateSubjectAverage(grades.filter { it.type.contains("scritto", true) || it.type.contains("grafico", true) })
  val oralAvg = calculateSubjectAverage(grades.filter { it.type.contains("orale", true) })
  val practicalAvg = calculateSubjectAverage(grades.filter { it.type.contains("pratico", true) })

  Box {
    LazyColumn(
      modifier = Modifier.fillMaxWidth(),
      contentPadding = PaddingValues(24.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
      item {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
          // Senza peso il titolo si prende tutta la riga: con "SCIENZE NATURALI (BIOLOGIA, CHIMICA
          // E SCIENZE DELLA TERRA)" al tasto dell'obiettivo non restava larghezza e spariva.
          Text(
            text = subject,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          IconButton(onClick = onSetGoal) {
              FluidIcon(FluidIcons.Settings, contentDescription = "Obiettivo")
          }
        }
      }
      // La media della materia sul colore della sua fascia: e' il verdetto della pagina, e sta
      // sopra le medie parziali che lo spiegano.
      val subjectAverage = calculateSubjectAverage(grades)
      val averageBand = gradeBand(subjectAverage)
      if (subjectAverage != null && averageBand != null) {
        item {
          FluidVividCard(colors = gradeVividColors(averageBand)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "MEDIA DELLA MATERIA",
                style = FluidTextStyles.uppercaseCaption,
                color = LocalContentColor.current.copy(alpha = 0.75f),
              )
              Text(
                text = subjectAverage.format2(),
                style = FluidTextStyles.largeNumeric,
              )
            }
          }
        }
      }
      item {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FluidMetricTile(label = "Scritto", value = writtenAvg?.format1() ?: "--", detail = "Media", modifier = Modifier.weight(1f), tone = gradeTone(writtenAvg), glass = true)
          FluidMetricTile(label = "Orale", value = oralAvg?.format1() ?: "--", detail = "Media", modifier = Modifier.weight(1f), tone = gradeTone(oralAvg), glass = true)
          FluidMetricTile(label = "Pratico", value = practicalAvg?.format1() ?: "--", detail = "Media", modifier = Modifier.weight(1f), tone = gradeTone(practicalAvg), glass = true)
        }
      }
      item { GradeTrendChart(grades) }
      item { FluidSectionHeader("Tutti i voti") }
      items(grades.sortedByDescending { it.date }, key = Grade::id) { grade ->
        GradeCard(
          valueLabel = grade.valueLabel,
          numericValue = grade.numericValue,
          title = grade.subject,
          subtitle = listOf(
            grade.type.ifBlank { "Valutazione" },
            grade.date.toReadableDate(),
          ).joinToString(" · "),
          meta = grade.description ?: grade.notes,
          onClick = { onOpenGrade(grade.id) },
        )
      }
      item { Spacer(Modifier.height(32.dp)) }
    }
  }
}

@Composable
private fun GradeTrendChart(grades: List<Grade>) {
  val trend = remember(grades) {
    grades.mapNotNull { grade ->
      val value = grade.numericValue?.takeIf { it in 0.0..10.0 } ?: return@mapNotNull null
      val date = grade.date.toLocalDateOrNull() ?: return@mapNotNull null
      date to value
    }.sortedBy { it.first }.takeLast(15)
  }
  val latest = trend.lastOrNull()?.second ?: return
  FluidEditorialCard {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text("ANDAMENTO", style = FluidTextStyles.uppercaseCaption, color = MaterialTheme.colorScheme.primary)
      Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text("Ultimo:", style = MaterialTheme.typography.labelSmall)
        GradePill(value = latest.format1(), numericValue = latest, glass = false)
      }
    }
    FluidLineChart(
      series = listOf(FluidChartSeries("Voto", MaterialTheme.colorScheme.primary)),
      points = listOf(trend.map { it.second.toFloat() }),
      xLabels = trend.map { it.first.format(gradeChartDateFormatter) },
      startAtZero = false,
      height = 156.dp,
      valueText = { it.toDouble().format1() },
      contentDescription = "Andamento dei voti",
      scrubbing = true,
    )
  }
}

@Composable
private fun SubjectAveragesChart(subjects: List<SubjectRow>) {
  val groups = remember(subjects) {
    subjects.mapNotNull { row ->
      row.average?.takeIf { it in 0.0..10.0 }?.let { FluidBarGroup(row.subject, listOf(it.toFloat())) }
    }
  }
  if (groups.isEmpty() || groups.all { it.values.single() == 0f }) return
  FluidEditorialCard {
    Text("Medie per materia", style = MaterialTheme.typography.titleMedium)
    FluidBarChart(
      groups = groups,
      series = listOf(FluidChartSeries("Media", MaterialTheme.colorScheme.primary)),
      horizontal = true,
      maxValue = 10f,
      valueText = { it.toDouble().format1() },
      contentDescription = "Medie per materia",
    )
  }
}

@Composable
private fun PeriodSelector(
  periods: List<Period>,
  selectedCode: String?,
  onSelect: (String?) -> Unit,
  modifier: Modifier = Modifier,
) {
  val ordered = remember(periods) { periods.sortedBy { it.order } }
  if (ordered.isEmpty()) return
  val selected = ordered.firstOrNull { it.code == selectedCode }
  if (ordered.size <= 3) {
    FluidGlassTabs(
      options = ordered,
      selected = selected ?: ordered.first(),
      onSelect = { onSelect(it.code) },
      modifier = modifier,
      label = { it.label.ifBlank { it.description } },
    )
  } else {
    FluidSelect(
      options = ordered.map { FluidSelectOption(it.code, it.label.ifBlank { it.description }) },
      selected = selected?.code,
      onSelect = onSelect,
      label = "Periodo",
      placeholder = "Scegli periodo",
      modifier = modifier.fillMaxWidth(),
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GoalContent(
  subject: String,
  initialValue: Double,
  periodLabel: String,
  actionState: FluidActionState,
  onEdit: () -> Unit,
  onDismiss: () -> Unit,
  onClear: () -> Unit,
  onSave: (Double) -> Unit,
) {
  var valueText by rememberSaveable(subject, initialValue) {
    mutableStateOf(initialValue.format1())
  }
  var validationAttempts by rememberSaveable(subject) { mutableStateOf(0) }
  val numeric = valueText.parseDecimal()?.takeIf { it in 1.0..10.0 }
  val working = actionState is FluidActionState.Working || actionState == FluidActionState.Succeeded
  val error = when {
    validationAttempts > 0 && numeric == null -> "Inserisci una media da 1 a 10."
    actionState == FluidActionState.Failed -> "Impossibile salvare l'obiettivo."
    else -> null
  }

  Box {
    Column(
      modifier = Modifier.fillMaxWidth().padding(24.dp).padding(bottom = 32.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Text(text = "Imposta Obiettivo / $subject", style = MaterialTheme.typography.titleLarge)
      Text(text = "Periodo: $periodLabel", style = MaterialTheme.typography.bodyMedium)
      FluidTextField(
        value = valueText,
        onValueChange = {
          valueText = it
          onEdit()
        },
        modifier = Modifier.fillMaxWidth(),
        label = "Media desiderata",
        enabled = !working,
        isError = error != null,
        errorTrigger = validationAttempts,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        clearDroplet = true,
      )
      FluidInputErrorPill(message = error, trigger = validationAttempts)
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
      ) {
        FluidButton(
          text = "Rimuovi",
          onClick = onClear,
          style = FluidButtonStyle.Plain,
          enabled = !working,
        )
        FluidButton(
          text = "Annulla",
          onClick = onDismiss,
          style = FluidButtonStyle.Plain,
          enabled = !working,
        )
        FluidDropletActionButton(
          label = "Salva",
          pendingLabel = "Salvataggio…",
          errorLabel = "Riprova",
          icon = FluidIcons.Save,
          state = actionState,
          style = FluidGlassButtonStyle.Prominent,
          enabled = actionState != FluidActionState.Succeeded,
          onClick = {
            if (numeric == null) validationAttempts++ else onSave(numeric)
          },
        )
      }
    }
  }
}


private data class SubjectRow(
  val subject: String,
  val average: Double?,
  val detail: String,
  val meta: String,
  val target: Double?,
)

internal fun initialGradeRequestToOpen(
  requestedGradeId: String?,
  availableGrades: List<Grade>,
): String? = requestedGradeId
  ?.takeIf(String::isNotBlank)
  ?.takeIf { requested -> availableGrades.any { grade -> grade.id == requested } }

internal fun selectCurrentPeriodCode(
  periods: List<Period>,
  selectedCode: String?,
  today: LocalDate = LocalDate.now(),
): String? {
  if (!selectedCode.isNullOrBlank() && periods.any { it.code == selectedCode }) return selectedCode
  return periods
    .sortedBy { it.order }
    .firstOrNull { period ->
      val start = period.startDate.toLocalDateOrNull()
      val end = period.endDate.toLocalDateOrNull()
      start != null && end != null && !today.isBefore(start) && !today.isAfter(end)
    }?.code
    ?: periods
      .sortedBy { it.order }
      .lastOrNull { period ->
        val start = period.startDate.toLocalDateOrNull()
        start != null && !today.isBefore(start)
      }?.code
    ?: periods.sortedBy { it.order }.firstOrNull()?.code
}

internal fun filterGradesByPeriod(
  grades: List<Grade>,
  periods: List<Period>,
  periodCode: String?,
): List<Grade> {
  if (periodCode.isNullOrBlank()) return grades
  val period = periods.firstOrNull { it.code == periodCode } ?: return grades
  val start = period.startDate.toLocalDateOrNull()
  val end = period.endDate.toLocalDateOrNull()
  return grades.filter { grade ->
    // The register's declared period wins over its registration date. Teachers can publish a
    // first-period mark after the next period has started; it must not count in both periods.
    val declaredPeriod = periods.firstOrNull { it.code == grade.periodCode }
      ?: grade.period?.takeIf(String::isNotBlank)?.let { label ->
        periods.filter {
          label.equals(it.label, ignoreCase = true) || label.equals(it.description, ignoreCase = true)
        }.singleOrNull()
      }
    when {
      declaredPeriod != null -> declaredPeriod.code == periodCode
      start != null && end != null -> {
        val date = grade.date.toLocalDateOrNull()
        date != null && !date.isBefore(start) && !date.isAfter(end)
      }
      else -> false
    }
  }
}

internal fun calculateRequiredGradeMessage(
  grades: List<Grade>,
  targetAverage: Double,
): String {
  val numericGrades = grades.mapNotNull { grade ->
    val value = grade.numericValue?.takeIf(Double::isFinite) ?: return@mapNotNull null
    val weight = grade.effectiveWeight().takeIf { it > 0.0 } ?: return@mapNotNull null
    value to weight
  }
  val currentAverage = numericGrades.takeIf { it.isNotEmpty() }?.let { values ->
    values.sumOf { it.first * it.second } / values.sumOf { it.second }
  }
  val currentWeight = numericGrades.sumOf { it.second }
  val weightedSum = numericGrades.sumOf { it.first * it.second }
  val required = if (currentWeight == 0.0) targetAverage else (targetAverage * (currentWeight + 1.0)) - weightedSum

  return when {
    required > 10.0 -> "Lontano dall'obiettivo"
    required <= 0.0 -> "Obiettivo al sicuro"
    currentAverage != null && currentAverage >= targetAverage -> "Soglia sicura: ${required.coerceAtLeast(1.0).format1()}"
    else -> "Serve almeno ${required.coerceAtLeast(1.0).format1()}"
  }
}

private fun buildSubjectRows(
  grades: List<Grade>,
  subjectGoals: List<SubjectGoal>,
  periodCode: String?,
): List<SubjectRow> {
  return grades.groupBy { it.subject }.map { (subject, items) ->
    val numeric = items.filter { it.numericValue != null }
    val average = calculateSubjectAverage(numeric)
    val goal = subjectGoals.firstOrNull { it.subject == subject && it.periodCode == periodCode }
      ?: subjectGoals.firstOrNull { it.subject == subject && it.periodCode == null }
    val goalMessage = goal?.let { calculateRequiredGradeMessage(numeric, it.targetAverage) }
    SubjectRow(
      subject = subject,
      average = average,
      detail = buildString {
        append(countLabel(items.size, "voto", "voti"))
        goal?.let { append(" / target ${it.targetAverage.format1()}") }
      },
      meta = listOfNotNull(
        numeric.takeLast(2).mapNotNull { it.numericValue?.format1() }.joinToString(" / ").ifBlank { null },
        goalMessage,
      ).joinToString(" / ").ifBlank { "Nessun andamento" },
      target = goal?.targetAverage,
    )
  }.sortedBy { it.subject }
}

internal fun calculateSubjectAverage(grades: List<Grade>): Double? {
  return subjectGradeAverage(grades)
}

internal fun calculateOverallAverage(grades: List<Grade>): Double? {
  return overallGradeAverage(grades)
}

private fun effectivePeriodLabel(periods: List<Period>, periodCode: String?): String {
  return periods.firstOrNull { it.code == periodCode }?.label
    ?: periods.firstOrNull { it.code == periodCode }?.description
    ?: "Corrente"
}

private fun String.toReadableDate(): String {
  val parsed = runCatching { LocalDate.parse(this) }.getOrNull() ?: return this
  return parsed.format(DateTimeFormatter.ofPattern("d MMM yyyy", italianLocale))
}

private fun Long.toReadableDateTime(): String {
  return Instant.ofEpochMilli(this)
    .atZone(ZoneId.systemDefault())
    .toLocalDateTime()
    .format(historyDateTimeFormatter)
}

private fun String.toLocalDateOrNull(): LocalDate? {
  return runCatching { LocalDate.parse(this) }.getOrNull()
}

private fun Double.format1(): String = String.format(italianLocale, "%.1f", this)

private fun Double.format2(): String = String.format(italianLocale, "%.2f", this)

private fun shareGrade(context: android.content.Context, grade: Grade) {
  val text = buildString {
    append("${grade.subject}: ${grade.valueLabel}")
    if (grade.type.isNotBlank()) append(" (${grade.type})")
    append(" — ${grade.date.toReadableDate()}")
    grade.description?.takeIf { it.isNotBlank() }?.let { append("\n").append(it) }
  }
  val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
    this.type = "text/plain"
    putExtra(android.content.Intent.EXTRA_TEXT, text)
  }
  runCatching {
    context.startActivity(android.content.Intent.createChooser(intent, "Condividi voto"))
  }
}
