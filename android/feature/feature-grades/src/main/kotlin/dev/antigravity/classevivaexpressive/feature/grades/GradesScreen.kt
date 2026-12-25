package dev.antigravity.classevivaexpressive.feature.grades

import android.net.Uri

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.AriaPublishedPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.DetailScreen
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.GradeCard
import dev.antigravity.classevivaexpressive.core.designsystem.theme.GradeDetailContent
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAriaOpener
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PublishAriaPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.designsystem.theme.asReadableSubject
import dev.antigravity.classevivaexpressive.core.designsystem.theme.gradePaneTint
import dev.antigravity.classevivaexpressive.core.designsystem.theme.lastSyncLabel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.noticeMessage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.stuckSectionNote
import dev.antigravity.classevivaexpressive.core.designsystem.theme.toFluid
import dev.antigravity.classevivaexpressive.core.domain.math.GradeMath
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectGoal
import dev.antigravity.classevivaexpressive.core.domain.model.SyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.averageValue
import dev.antigravity.classevivaexpressive.core.domain.model.effectiveWeight
import dev.antigravity.classevivaexpressive.core.domain.model.latestSyncStatus
import dev.antigravity.classevivaexpressive.core.domain.model.overallGradeAverage
import dev.antigravity.classevivaexpressive.core.domain.model.subjectGradeAverage
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidColumnsDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassTabs
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchBehavior
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.fluidExpandOrigin
import dev.antigravity.fluidengine.ui.fluid.fluidGridItems
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.Calculate
import dev.antigravity.fluidengine.ui.fluid.icons.CheckCircle
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Insights
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.School
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.fluid.icons.Star
import dev.antigravity.fluidengine.ui.fluid.rememberFluidScreenMetrics
import dev.antigravity.fluidengine.ui.theme.FluidEditorialCard
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidSyncNotice
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal const val TAB_RECENT = "Ultimi"
internal const val TAB_SUBJECTS = "Per materia"
internal const val TAB_TREND = "Andamento"
internal val GRADES_TABS = listOf(TAB_RECENT, TAB_SUBJECTS, TAB_TREND)

/** Da questa larghezza di contenuto «Per materia» si apre in due pannelli: lista a sinistra, dettaglio a destra. */
private val TwoPaneMinWidth = 840.dp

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
  /** L'anno scolastico che il registro sta mostrando; null finche' non e' noto. */
  val selectedSchoolYear: SchoolYearRef? = null,
  /** Gli anni fra cui scegliere: lo switch compare solo quando sono piu' di uno. */
  val availableSchoolYears: List<SchoolYearRef> = emptyList(),
)

/**
 * What the docked bar says about this screen once the title has left it.
 *
 * New marks first, then the two numbers a student actually acts on. How many marks exist in total
 * is not one of them, and it used to hold the bar for as long as the average did.
 */
internal fun buildGradesFacets(grades: List<Grade>, seenGradeIds: Set<String>): List<String> = buildList {
  val unseen = grades.count { it.id !in seenGradeIds }
  if (unseen > 0) add(if (unseen == 1) "1 voto nuovo" else "$unseen voti nuovi")
  calculateOverallAverage(grades)?.let { add("Media ${it.format2()}") }
  val insufficient = grades.mapNotNull { it.averageValue() }.count { it < 6.0 }
  if (insufficient > 0) {
    add(if (insufficient == 1) "1 insufficienza" else "$insufficient insufficienze")
  }
}

/** Lo switch dell'anno scolastico si mostra solo se c'e' davvero un altro anno da scegliere. */
internal fun showsSchoolYearSwitch(available: List<SchoolYearRef>): Boolean = available.distinct().size > 1

private data class GradesContentState(
  val grades: List<Grade>,
  val periods: List<Period>,
  val seenGradeIds: Set<String>,
  val subjectGoals: List<SubjectGoal>,
  val selectedSchoolYear: SchoolYearRef? = null,
  val availableSchoolYears: List<SchoolYearRef> = emptyList(),
)

private data class SchoolYearState(
  val selected: SchoolYearRef? = null,
  val available: List<SchoolYearRef> = emptyList(),
)

@HiltViewModel
class GradesViewModel @Inject constructor(
  private val gradesRepository: GradesRepository,
  private val dashboardRepository: DashboardRepository,
  private val schoolYearRepository: SchoolYearRepository,
) : ViewModel() {
  private val selectedPeriodCode = MutableStateFlow<String?>(null)
  private val selectedGradeId = MutableStateFlow<String?>(null)
  private val isRefreshing = MutableStateFlow(false)
  private val isChangingSchoolYear = MutableStateFlow(false)
  private val goalSave = MutableStateFlow<FluidActionState>(FluidActionState.Idle)
  internal val goalSaveState = goalSave.asStateFlow()

  // L'anno non deve mai trattenere i voti: parte vuoto e, se la sua sorgente si rompe, resta vuoto.
  private val schoolYears = combine(
    schoolYearRepository.observeSelectedSchoolYear(),
    schoolYearRepository.observeAvailableSchoolYears(),
  ) { selected, available -> SchoolYearState(selected, available) }
    .onStart { emit(SchoolYearState()) }
    .catch { emit(SchoolYearState()) }
    .distinctUntilChanged()

  private val contentState = combine(
    gradesRepository.observeGrades(),
    gradesRepository.observePeriods(),
    gradesRepository.observeSeenGradeStates(),
    gradesRepository.observeSubjectGoals(),
    schoolYears,
  ) { grades, periods, seenStates, subjectGoals, years ->
    GradesContentState(
      grades = grades,
      periods = periods,
      seenGradeIds = seenStates.map { it.gradeId }.toSet(),
      subjectGoals = subjectGoals,
      selectedSchoolYear = years.selected,
      availableSchoolYears = years.available,
    )
  }

  val state = combine(
    contentState,
    selectedPeriodCode,
    selectedGradeId,
    isRefreshing,
    dashboardRepository.observeSyncStatus(),
  ) { content, periodCode, gradeId, refreshing, syncStatus ->
    GradesUiState(
      grades = content.grades,
      periods = content.periods,
      seenGradeIds = content.seenGradeIds,
      subjectGoals = content.subjectGoals,
      selectedPeriodCode = periodCode,
      selectedGradeId = gradeId,
      isRefreshing = refreshing,
      syncStatus = syncStatus,
      selectedSchoolYear = content.selectedSchoolYear,
      availableSchoolYears = content.availableSchoolYears,
    )
  }.stateIn(
    viewModelScope,
    SharingStarted.WhileSubscribed(5_000),
    GradesUiState(syncStatus = dashboardRepository.latestSyncStatus()),
  )

  internal val stuckSince = gradesRepository.observeGradesStuckSince()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

  init {
    requestRefresh(force = false, showIndicator = false)
  }

  fun refresh() {
    requestRefresh(force = true, showIndicator = true)
  }

  fun selectPeriod(periodCode: String?) {
    selectedPeriodCode.value = periodCode
  }

  /**
   * Cambia l'anno scolastico da Voti. I periodi di un anno non valgono nell'altro: la scelta del
   * periodo torna automatica, e i voti del nuovo anno si chiedono subito al registro.
   */
  fun selectSchoolYear(year: SchoolYearRef) {
    if (!isChangingSchoolYear.compareAndSet(false, true)) return
    viewModelScope.launch {
      try {
        schoolYearRepository.selectSchoolYear(year)
        selectedPeriodCode.value = null
        selectedGradeId.value = null
        isRefreshing.value = true
        gradesRepository.refreshGrades(force = false)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        // Il registro dira' il suo nella fascia di sincronizzazione; qui resta l'anno di prima.
      } finally {
        isRefreshing.value = false
        isChangingSchoolYear.value = false
      }
    }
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

/** I fatti di contorno di un voto per il suo dettaglio: peso, periodo, impatto sulla media. */
private data class GradeDetailFacts(val weight: String?, val period: String?, val impact: String?)

private fun gradeDetailFacts(
  grade: Grade,
  allGrades: List<Grade>,
  periods: List<Period>,
  fallbackPeriodCode: String?,
): GradeDetailFacts {
  val periodCode = grade.periodCode?.takeIf { code -> periods.any { it.code == code } } ?: fallbackPeriodCode
  val subjectGrades = filterGradesByPeriod(allGrades.filter { it.subject == grade.subject }, periods, periodCode)
    .let { if (it.any { g -> g.id == grade.id }) it else it + grade }
  val periodLabel = periods.firstOrNull { it.code == grade.periodCode }?.let { it.label.ifBlank { it.description } }
    ?: grade.period?.takeIf(String::isNotBlank)
  return GradeDetailFacts(
    weight = gradeWeightLabel(grade),
    period = periodLabel,
    impact = gradeImpactLabel(GradeMath.gradeImpact(subjectGrades, grade)),
  )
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
  val stuckSince by viewModel.stuckSince.collectAsStateWithLifecycle()
  val context = androidx.compose.ui.platform.LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  var selectedTab by rememberSaveable { mutableStateOf(TAB_RECENT) }
  var searchQuery by rememberSaveable { mutableStateOf("") }
  var goalDialogSubject by rememberSaveable { mutableStateOf<String?>(null) }
  val goalSaveState by viewModel.goalSaveState.collectAsStateWithLifecycle()
  var detailSubject by rememberSaveable { mutableStateOf<String?>(null) }
  // Aperto da «Simula voto» nel menu della materia: il simulatore arriva gia' aperto.
  var detailSimulate by rememberSaveable { mutableStateOf(false) }
  // La pillola «a rischio»: «Per materia» mostra solo le materie sotto il 6 finche' non la si toglie.
  var riskOnly by rememberSaveable { mutableStateOf(false) }
  // Il pannello destro del tablet: la materia scelta a sinistra.
  var paneSubject by rememberSaveable { mutableStateOf<String?>(null) }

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

  val riskSubjectsCount = remember(subjectRows) { subjectRows.count { it.atRisk } }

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
  val visibleSubjects = remember(subjectRows, query, riskOnly) {
    subjectRows.filter { row ->
      (query.isEmpty() || row.subject.contains(query, ignoreCase = true) ||
        row.subject.asReadableSubject().contains(query, ignoreCase = true)) &&
        (!riskOnly || row.atRisk)
    }
  }
  val periodUnseen = remember(filteredGrades, state.seenGradeIds) {
    filteredGrades.filterNot { state.seenGradeIds.contains(it.id) }
  }
  val openGrade: (String) -> Unit = { gradeId ->
    if (onOpenGrade != null) onOpenGrade(gradeId) else viewModel.openGrade(gradeId)
  }
  val openGoal: (String) -> Unit = { subject ->
    viewModel.clearGoalSaveFailure()
    goalDialogSubject = subject
  }

  // Le materie a rischio sono finite (cambio periodo, voto nuovo): il filtro non ha piu' niente da
  // mostrare e si toglie da solo, invece di lasciare una scheda vuota.
  LaunchedEffect(riskSubjectsCount) {
    if (riskSubjectsCount == 0) riskOnly = false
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

  val periodLabel = effectivePeriodLabel(state.periods, effectivePeriodCode)
  val showYearSwitch = showsSchoolYearSwitch(state.availableSchoolYears)
  val summaryHeading = "Media · " + listOfNotNull(
    periodLabel,
    state.selectedSchoolYear?.label?.takeIf { showYearSwitch },
  ).joinToString(" ")

  val metrics = rememberFluidScreenMetrics()

  FluidScreen(
    modifier = modifier,
    title = "Voti",
    // Su uno schermo largo i voti stanno in griglia: una colonna di card vivide larga undici
    // centimetri e' una fila di bandiere, due o tre affiancate sono un quadro dell'anno.
    contentMaxWidth = FluidColumnsDefaults.WideContentMaxWidth,
    metrics = metrics,
    ambient = FeatureIdentity.Grades.ambient(),
    // Con i voti fermi «Aggiornato adesso» parlerebbe delle altre sezioni.
    subtitle = state.syncStatus.lastSyncLabel().takeIf { stuckSince == null },
    titleFacets = titleFacets,
    toolbar = {
      // «Segna tutto come già visto» era una pastiglia in mezzo alla lista, fra le schede e il primo
      // voto: un'azione sulla pagina, che sta nella barra della pagina e solo quando serve.
      if (periodUnseen.isNotEmpty()) {
        button(
          "mark-seen",
          FluidIcons.CheckCircle,
          "Segna tutto come già visto",
          onClick = { viewModel.markGradesSeen(periodUnseen.map(Grade::id)) },
          badge = periodUnseen.size,
        )
      }
      if (showYearSwitch) {
        action(
          id = "school-year",
          icon = FluidIcons.School,
          label = "Anno scolastico ${state.selectedSchoolYear?.label.orEmpty()}".trim(),
          menu = {
            state.availableSchoolYears.distinct().sortedByDescending { it.startYear }.map { year ->
              FluidContextAction(
                label = "Anno ${year.label}",
                selected = year == state.selectedSchoolYear,
                onClick = { if (year != state.selectedSchoolYear) viewModel.selectSchoolYear(year) },
              )
            }
          },
        )
      }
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
    itemSpacing = 14.dp,
  ) {
    // Whatever the sync could not deliver, said where the missing data would have been. Reserved
    // only when there is something to say, so an ordinary page keeps its first item at the top.
    if (state.syncStatus.noticeMessage() != null) {
      item {
        FluidSyncNotice(status = state.syncStatus.toFluid(), onRetry = viewModel::refresh)
      }
    }
    stuckSince?.let { since ->
      item(key = "grades:stuck") { FluidSectionFootnote(stuckSectionNote("Voti aggiornati", since)) }
    }
    // Una card sola in cima: media del periodo e contesto. Il grafico e le distribuzioni stanno
    // nella scheda «Andamento», cosi' su «Ultimi» e «Per materia» le card dei voti sono nella prima
    // schermata.
    if (query.isEmpty() && state.grades.isNotEmpty()) {
      item(key = "grades:summary") {
        GradesSummaryStrip(
          periodAverage = periodAverage,
          heading = summaryHeading,
          summaryLine = gradesSummaryLine(overallAverage, filteredGrades.size),
          riskCount = riskSubjectsCount,
          riskActive = riskOnly && selectedTab == TAB_SUBJECTS,
          onRiskClick = {
            if (riskOnly && selectedTab == TAB_SUBJECTS) {
              riskOnly = false
            } else {
              riskOnly = true
              selectedTab = TAB_SUBJECTS
            }
          },
        )
      }
    }

    // Un periodo solo non si sceglie: il selettore era una pastiglia sola, gia' accesa, che
    // ripeteva il nome scritto nella fascia sopra. Compare quando c'e' davvero un'alternativa.
    val choosablePeriods = state.periods.size > 1
    if (metrics.columns() > 1) {
      // Largo, i due selettori stanno su una riga.
      item(key = "grades:selectors") {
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
              options = GRADES_TABS,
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
        item(key = "grades:periods") {
          PeriodSelector(
            periods = state.periods,
            selectedCode = effectivePeriodCode,
            onSelect = viewModel::selectPeriod,
          )
        }
      }
      item(key = "grades:tabs") {
        FluidGlassTabs(
          options = GRADES_TABS,
          selected = selectedTab,
          onSelect = { selectedTab = it },
          label = { it },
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
          // superficie intera lo porta.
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
                (grade.description ?: grade.notes)?.takeIf(String::isNotBlank),
                grade.teacher?.takeIf(String::isNotBlank),
              ).joinToString(" · ").ifBlank { null }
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
        if (riskOnly) {
          item(key = "grades:risk-filter") {
            FluidChip(
              label = "Solo materie a rischio",
              selected = true,
              onClick = { riskOnly = false },
              leading = { FluidIcon(FluidIcons.Close, contentDescription = "Togli il filtro", size = 14.dp) },
            )
          }
        }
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
        } else if (metrics.contentWidth.isSpecified && metrics.contentWidth >= TwoPaneMinWidth) {
          // Tablet: lista a sinistra, dettaglio col simulatore a destra. La materia scelta resta
          // scelta finche' resta in lista; altrimenti il pannello passa alla prima.
          item(key = "grades:subjects-two-pane") {
            val paneRow = visibleSubjects.firstOrNull { it.subject == paneSubject } ?: visibleSubjects.firstOrNull()
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(FluidColumnsDefaults.Spacing),
              verticalAlignment = Alignment.Top,
            ) {
              Column(
                modifier = Modifier.weight(0.42f),
                verticalArrangement = Arrangement.spacedBy(FluidColumnsDefaults.GridSpacing),
              ) {
                visibleSubjects.forEach { row ->
                  SubjectCard(
                    row = row,
                    selected = row.subject == paneRow?.subject,
                    onOpen = { paneSubject = row.subject },
                    onSetGoal = { openGoal(row.subject) },
                    onSimulate = { paneSubject = row.subject },
                  )
                }
              }
              Box(modifier = Modifier.weight(0.58f)) {
                if (paneRow == null) {
                  FluidEmptyState(
                    title = "Scegli una materia",
                    detail = "Toccane una a sinistra per vedere voti, obiettivo e simulatore.",
                  )
                } else {
                  FluidEditorialCard {
                    SubjectDetailBody(
                      subject = paneRow.subject,
                      grades = filteredGrades.filter { it.subject == paneRow.subject },
                      goal = paneRow.goal,
                      onOpenGrade = openGrade,
                      onSetGoal = { openGoal(paneRow.subject) },
                      simulatorInitiallyOpen = true,
                      gradeDateLabel = { it.toReadableDate() },
                    )
                  }
                }
              }
            }
          }
        } else {
          // La media di una materia e' un voto come gli altri: stessa card, stesso colore, stessa
          // scala.
          fluidGridItems(
            items = visibleSubjects,
            columns = metrics.columns(minColumn = FluidColumnsDefaults.MinCard),
            key = SubjectRow::subject,
          ) { row ->
            var rowBounds by remember { mutableStateOf<Rect?>(null) }
            SubjectCard(
              row = row,
              modifier = Modifier.fluidExpandOrigin { rowBounds = it },
              onOpen = { subjectOrigin = rowBounds; detailSimulate = false; detailSubject = row.subject },
              onSetGoal = { openGoal(row.subject) },
              onSimulate = { subjectOrigin = rowBounds; detailSimulate = true; detailSubject = row.subject },
            )
          }
        }
      }

      TAB_TREND -> {
        // I grafici contano solo i voti che fanno media: con soli voti esclusi la scheda resterebbe bianca.
        if (filteredGrades.none { it.averageValue() != null }) {
          item {
            FluidEmptyState(
              title = if (filteredGrades.isEmpty()) "Nessun voto in questo periodo" else "Nessun voto che fa media",
              detail = "L'andamento compare con i primi voti.",
            )
          }
        } else {
          item(key = "grades:trend") { GradeTrendChart(filteredGrades, title = "Andamento del periodo") }
          item(key = "grades:distribution") { GradeDistributionCard(filteredGrades) }
          item(key = "grades:subject-averages") {
            SubjectAveragesChart(subjectRows) { subject ->
              subjectOrigin = null
              detailSimulate = false
              detailSubject = subject
            }
          }
          // L'aria in fondo: la Perla sta nell'angolo in basso a destra, e l'ultima card non deve
          // finirle sotto con la sua scala.
          item(key = "grades:trend-tail") { Spacer(Modifier.height(72.dp)) }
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
    LazyColumn(
      modifier = Modifier.fillMaxWidth(),
      contentPadding = PaddingValues(24.dp),
    ) {
      item(key = "subject-detail:$subject") {
        SubjectDetailBody(
          subject = subject,
          grades = filteredGrades.filter { it.subject == subject },
          goal = subjectRows.firstOrNull { it.subject == subject }?.goal,
          onOpenGrade = openGrade,
          onSetGoal = { openGoal(subject) },
          simulatorInitiallyOpen = detailSimulate,
          gradeDateLabel = { it.toReadableDate() },
        )
      }
      item { Spacer(Modifier.height(32.dp)) }
    }
  }

  FluidGlassModalPortal(
    item = goalDialogSubject,
    onDismissRequest = {
      if (goalSaveState !is FluidActionState.Working) goalDialogSubject = null
    },
    paneTitle = "Obiettivo materia",
  ) { subject ->
    val selectedGoal = goalFor(state.subjectGoals, subject, effectivePeriodCode)

    GoalContent(
      subject = subject,
      grades = filteredGrades.filter { it.subject == subject },
      initialValue = selectedGoal?.targetAverage ?: 6.0,
      hasGoal = selectedGoal != null,
      periodLabel = periodLabel,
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

  val selectedGradeFacts = remember(selectedGrade, state.grades, state.periods, effectivePeriodCode) {
    selectedGrade?.let { gradeDetailFacts(it, state.grades, state.periods, effectivePeriodCode) }
  }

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
    val facts = selectedGradeFacts?.takeIf { selectedGrade?.id == grade.id }
      ?: gradeDetailFacts(grade, state.grades, state.periods, effectivePeriodCode)
    GradeDetailContent(
      grade = grade,
      dateLabel = grade.date.toReadableDate(),
      historyDateLabel = { it.toReadableDateTime() },
      weightLabel = facts.weight,
      periodLabel = facts.period,
      impactLabel = facts.impact,
    )
  }
}

/**
 * Una materia come card colorata della sua fascia: la media, «4 voti · ultimo 7,5», e — se c'e' un
 * obiettivo — la barra sottile verso di lui con una riga sola che dice quanto manca. Il menu della
 * pressione lunga porta le tre cose che si fanno con una materia.
 */
@Composable
private fun SubjectCard(
  row: SubjectRow,
  onOpen: () -> Unit,
  onSetGoal: () -> Unit,
  onSimulate: () -> Unit,
  modifier: Modifier = Modifier,
  selected: Boolean = false,
) {
  val selectionModifier = if (selected) {
    Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, ContinuousCornerShape(FluidRadius.Group))
  } else {
    Modifier
  }
  GradeCard(
    valueLabel = row.average?.format2() ?: "--",
    numericValue = row.average,
    title = row.subject,
    modifier = modifier.then(selectionModifier),
    subtitle = row.detail,
    progress = row.goal?.progress,
    progressLabel = row.goal?.label,
    onClick = onOpen,
    contextActions = {
      listOf(
        FluidContextAction(label = "Dettaglio materia", icon = FluidIcons.Insights, onClick = onOpen),
        FluidContextAction(
          label = if (row.goal != null) "Modifica obiettivo" else "Imposta obiettivo",
          icon = FluidIcons.Star,
          onClick = onSetGoal,
        ),
        FluidContextAction(label = "Simula voto", icon = FluidIcons.Calculate, onClick = onSimulate),
      )
    },
  )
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

  val facts = remember(grade, state.grades, state.periods) {
    gradeDetailFacts(grade, state.grades, state.periods, selectCurrentPeriodCode(state.periods, null))
  }

  DetailScreen(
    ambient = FeatureIdentity.Grades.ambient(),
    title = "Dettaglio voto",
    modifier = modifier,
    onBack = onBack,
    hero = {
      Text(text = grade.subject.asReadableSubject(), style = MaterialTheme.typography.headlineSmall)
      // La cronologia sta dentro il dettaglio, una volta sola: qui c'era un secondo tasto che
      // apriva una seconda copia della stessa storia sotto la prima.
      GradeDetailContent(
        grade = grade,
        dateLabel = grade.date.toReadableDate(),
        historyDateLabel = { it.toReadableDateTime() },
        onTint = false,
        weightLabel = facts.weight,
        periodLabel = facts.period,
        impactLabel = facts.impact,
      )
    },
  )
}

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
