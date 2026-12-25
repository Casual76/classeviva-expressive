package dev.antigravity.classevivaexpressive.feature.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.AriaPublishedPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.GradePill
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PublishAriaPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.designsystem.theme.asReadableSubject
import dev.antigravity.classevivaexpressive.core.designsystem.theme.gradeVividColors
import dev.antigravity.classevivaexpressive.core.domain.math.GradeMath
import dev.antigravity.classevivaexpressive.core.domain.math.formatAverage
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StatsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StatsSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectSummary
import dev.antigravity.classevivaexpressive.core.domain.model.averageValue
import dev.antigravity.fluidengine.ui.fluid.FluidBarChart
import dev.antigravity.fluidengine.ui.fluid.FluidBarGroup
import dev.antigravity.fluidengine.ui.fluid.FluidChartEntry
import dev.antigravity.fluidengine.ui.fluid.FluidChartSeries
import dev.antigravity.fluidengine.ui.fluid.FluidDonutChart
import dev.antigravity.fluidengine.ui.fluid.FluidGauge
import dev.antigravity.fluidengine.ui.fluid.FluidGaugeStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGaugeThreshold
import dev.antigravity.fluidengine.ui.fluid.FluidLineChart
import dev.antigravity.fluidengine.ui.fluid.FluidLoadingBlock
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ─────────────────────────────────────────────────────────────────────────────
// ANDAMENTO — Wave 4-B: la casa di StatsRepository e del punteggio studente
// ─────────────────────────────────────────────────────────────────────────────

data class AnalyticsUiState(
  val loading: Boolean = true,
  val isRefreshing: Boolean = false,
  val stats: StatsSnapshot = StatsSnapshot(),
  val grades: List<Grade> = emptyList(),
  val studentScore: StudentScoreSnapshot? = null,
)

@HiltViewModel
class AnalyticsViewModel @Inject constructor(
  private val statsRepository: StatsRepository,
  studentScoreRepository: StudentScoreRepository,
  gradesRepository: GradesRepository,
) : ViewModel() {
  private val refreshing = MutableStateFlow(false)

  val state: StateFlow<AnalyticsUiState> = combine(
    statsRepository.observeStats(),
    gradesRepository.observeGrades(),
    studentScoreRepository.observeCurrentScore(),
    refreshing,
  ) { stats, grades, score, isRefreshing ->
    AnalyticsUiState(loading = false, isRefreshing = isRefreshing, stats = stats, grades = grades, studentScore = score)
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AnalyticsUiState())

  init {
    viewModelScope.launch { runCatching { statsRepository.refreshStats(force = false) } }
  }

  fun refresh() {
    viewModelScope.launch {
      refreshing.update { true }
      runCatching { statsRepository.refreshStats(force = true) }
      refreshing.update { false }
    }
  }
}

@Composable
fun AnalyticsRoute(
  onBack: () -> Unit,
  onOpenSubject: (String) -> Unit = {},
  onOpenStudentScore: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val viewModel: AnalyticsViewModel = hiltViewModel()
  val state by viewModel.state.collectAsStateWithLifecycle()
  val stats = state.stats
  val bands = remember(state.grades) { gradeBandCounts(state.grades) }
  val ranking = remember(stats.subjectSummaries) { subjectRanking(stats.subjectSummaries) }
  val workload = remember(stats.workloadBreakdown) { workloadEntries(stats.workloadBreakdown) }
  val trend = remember(stats.gradeTrend) { stats.gradeTrend.filter { it.value.isFinite() } }

  PublishAriaPage(
    remember(stats, bands, state.studentScore) {
      AriaPublishedPage(
        title = "Andamento",
        kind = "analytics",
        lines = listOfNotNull(
          stats.overallAverage?.let { "Media generale: ${GradeMath.format(it)}" },
          state.studentScore?.let { "Punteggio studente: ${it.score.roundToInt()}/100" },
          bands.takeIf { it.isNotEmpty() }?.joinToString(prefix = "Voti per fascia: ") { (band, count) -> "${band.legendLabel()} $count" },
          ranking.best.takeIf { it.isNotEmpty() }?.joinToString(prefix = "Migliori: ") { "${it.subject} ${GradeMath.format(it.average)}" },
          ranking.toRecover.takeIf { it.isNotEmpty() }?.joinToString(prefix = "Da recuperare: ") { "${it.subject} ${GradeMath.format(it.average)}" },
          workload.takeIf { it.isNotEmpty() }?.joinToString(prefix = "Carico: ") { (type, count) -> "$type $count" },
        ),
        suggestions = listOf("Dove sto perdendo punti?", "Fammi un piano per recuperare"),
      )
    },
  )

  FluidScreen(
    title = "Andamento",
    modifier = modifier,
    ambient = FeatureIdentity.Grades.ambient(),
    onBack = onBack,
    toolbar = {
      button("refresh", FluidIcons.Refresh, "Aggiorna", viewModel::refresh)
    },
    isRefreshing = state.isRefreshing,
    onRefresh = viewModel::refresh,
    itemSpacing = 12.dp,
  ) {
    if (state.loading) {
      item(key = "analytics:loading") { FluidLoadingBlock() }
      return@FluidScreen
    }
    item(key = "analytics:overview") {
      OverviewCard(
        average = stats.overallAverage,
        gradeCount = state.grades.count { it.averageValue() != null },
        score = state.studentScore,
        onOpenStudentScore = onOpenStudentScore,
      )
    }

    if (bands.isNotEmpty()) {
      item(key = "analytics:bands-header") { FluidSectionHeader("Distribuzione voti") }
      item(key = "analytics:bands") {
        val entries = bands.map { (band, count) ->
          FluidChartEntry(label = band.legendLabel(), value = count.toFloat(), color = gradeVividColors(band).start)
        }
        var selected by remember { mutableStateOf<Int?>(null) }
        FluidCard(modifier = Modifier.fillMaxWidth(), glass = true) {
          FluidDonutChart(
            entries = entries,
            centerValue = bands.sumOf { it.second }.toString(),
            centerLabel = "voti",
            valueText = { slice -> slice.value.roundToInt().toString() },
            selectedIndex = selected,
            onSelectedChange = { selected = it },
            contentDescription = "Distribuzione dei voti per fascia",
          )
        }
      }
    }

    if (trend.size >= 2) {
      item(key = "analytics:trend-header") { FluidSectionHeader("Media nel tempo") }
      item(key = "analytics:trend") {
        FluidCard(modifier = Modifier.fillMaxWidth(), glass = true) {
          FluidLineChart(
            series = listOf(FluidChartSeries("Media", MaterialTheme.colorScheme.primary)),
            points = listOf(trend.map { it.value.toFloat() }),
            xLabels = trend.map { it.label },
            fill = true,
            startAtZero = false,
            valueText = { gradeText(it.toDouble()) },
            contentDescription = "Andamento della media nel tempo",
            deltaText = { from, to ->
              val delta = to - from
              (if (delta >= 0) "+" else "") + gradeText(delta.toDouble())
            },
          )
        }
      }
    }

    if (ranking.best.isNotEmpty()) {
      item(key = "analytics:best-header") { FluidSectionHeader("Le migliori") }
      item(key = "analytics:best") {
        SubjectRankingGroup(ranking.best, onOpenSubject)
      }
    }
    if (ranking.toRecover.isNotEmpty()) {
      item(key = "analytics:recover-header") { FluidSectionHeader("Da recuperare") }
      item(key = "analytics:recover") {
        SubjectRankingGroup(ranking.toRecover, onOpenSubject)
      }
    }

    if (workload.isNotEmpty()) {
      item(key = "analytics:workload-header") { FluidSectionHeader("Carico per tipo") }
      item(key = "analytics:workload") {
        FluidCard(modifier = Modifier.fillMaxWidth(), glass = true) {
          FluidBarChart(
            groups = workload.map { (type, count) -> FluidBarGroup(type, listOf(count.toFloat())) },
            series = listOf(FluidChartSeries("Voci", MaterialTheme.colorScheme.secondary)),
            horizontal = true,
            valueText = { it.roundToInt().toString() },
            contentDescription = "Carico di lavoro per tipo",
          )
        }
      }
    }

    if (bands.isEmpty() && trend.size < 2 && ranking.best.isEmpty() && ranking.toRecover.isEmpty() && workload.isEmpty()) {
      item(key = "analytics:empty") {
        FluidEmptyState(
          title = "Ancora pochi dati",
          detail = "L'andamento si disegna man mano che arrivano voti e impegni.",
        )
      }
    }
    item(key = "analytics:aria") { AskAriaButton() }
  }
}

@Composable
private fun OverviewCard(
  average: Double?,
  gradeCount: Int,
  score: StudentScoreSnapshot?,
  onOpenStudentScore: () -> Unit,
) {
  Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
    FluidCard(modifier = Modifier.weight(1f), glass = true) {
      Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        FluidGauge(
          value = (average ?: 0.0).toFloat().coerceIn(0f, 10f),
          range = 0f..10f,
          style = FluidGaugeStyle.Arc,
          label = "Media generale",
          valueText = remember(average) { averageGaugeText(average) },
          minLabel = "0",
          maxLabel = "10",
          thresholds = listOf(FluidGaugeThreshold(6f, "6", MaterialTheme.colorScheme.outline)),
          size = 130.dp,
        )
        Text(
          text = if (gradeCount == 1) "1 voto" else "$gradeCount voti",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    if (score != null) {
      // Il punteggio studente in anteprima: un tocco e si apre la sua pagina.
      FluidCard(modifier = Modifier.weight(1f), glass = true, onClick = onOpenStudentScore) {
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
          FluidGauge(
            value = score.score.toFloat().coerceIn(0f, 100f),
            range = 0f..100f,
            style = FluidGaugeStyle.Ring,
            valueText = { it.roundToInt().toString() },
            size = 96.dp,
          )
          Text("Punteggio studente", style = MaterialTheme.typography.labelLarge)
          Text(
            text = studentScoreQuality(score.score),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
          )
        }
      }
    }
  }
}

@Composable
private fun SubjectRankingGroup(subjects: List<SubjectSummary>, onOpenSubject: (String) -> Unit) {
  FluidListGroup(glass = true) {
    subjects.forEachIndexed { index, summary ->
      if (index > 0) FluidListDivider()
      FluidListRow(
        title = summary.subject.asReadableSubject(),
        subtitle = listOfNotNull(
          summary.teacherLabel.takeIf(String::isNotBlank),
          if (summary.count == 1) "1 voto" else "${summary.count} voti",
        ).joinToString(" · "),
        leading = { GradePill(value = summary.average?.let(::formatAverage) ?: "—", numericValue = summary.average) },
        leadingTile = false,
        onClick = { onOpenSubject(summary.hubKey()) },
      )
    }
  }
}
