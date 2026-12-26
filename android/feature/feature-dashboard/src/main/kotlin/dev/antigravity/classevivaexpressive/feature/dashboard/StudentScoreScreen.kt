package dev.antigravity.classevivaexpressive.feature.dashboard

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.AriaPublishedPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PublishAriaPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreComparison
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.studentScoreQuality
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChartSeries
import dev.antigravity.fluidengine.ui.fluid.FluidDisclosureGroup
import dev.antigravity.fluidengine.ui.fluid.FluidGauge
import dev.antigravity.fluidengine.ui.fluid.FluidGaugeStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidLineChart
import dev.antigravity.fluidengine.ui.fluid.FluidLoadingBlock
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSheetScaffold
import dev.antigravity.fluidengine.ui.fluid.icons.ContentCopy
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDisclosureState
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidMetricTile
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ─────────────────────────────────────────────────────────────────────────────
// PUNTEGGIO — Wave 4-B: arco, anelli, storico come grafico
// ─────────────────────────────────────────────────────────────────────────────

data class StudentScoreUiState(
  val loading: Boolean = true,
  val currentScore: StudentScoreSnapshot? = null,
  val snapshots: List<StudentScoreSnapshot> = emptyList(),
  val isRefreshing: Boolean = false,
  val importResult: StudentScoreComparison? = null,
  val lastMessage: String? = null,
  val isExporting: Boolean = false,
)

private data class ScoreUiExtras(
  val isRefreshing: Boolean = false,
  val importResult: StudentScoreComparison? = null,
  val lastMessage: String? = null,
  val isExporting: Boolean = false,
)

@HiltViewModel
class StudentScoreViewModel @Inject constructor(
  private val studentScoreRepository: StudentScoreRepository,
) : ViewModel() {
  private val extras = MutableStateFlow(ScoreUiExtras())

  val state = combine(
    studentScoreRepository.observeCurrentScore(),
    studentScoreRepository.observeSnapshots(),
    extras,
  ) { score, snapshots, ex ->
    StudentScoreUiState(false, score, snapshots, ex.isRefreshing, ex.importResult, ex.lastMessage, ex.isExporting)
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StudentScoreUiState())

  init {
    viewModelScope.launch { studentScoreRepository.refreshStudentScore(force = false) }
  }

  fun refresh() = viewModelScope.launch {
    extras.update { it.copy(isRefreshing = true) }
    studentScoreRepository.refreshStudentScore(force = true)
    extras.update { it.copy(isRefreshing = false) }
  }

  /**
   * Importa un punteggio esportato. Dagli appunti un errore si dice in parole sue: il messaggio
   * tecnico del parser non spiegava che negli appunti c'era semplicemente altro.
   */
  fun importPayload(payload: String, fromClipboard: Boolean = false) = viewModelScope.launch {
    studentScoreRepository.importPayload(payload)
      .onSuccess { comparison -> extras.update { it.copy(importResult = comparison, lastMessage = null) } }
      .onFailure { e ->
        val message = if (fromClipboard) ClipboardInvalidMessage else e.message ?: "Dati non validi"
        extras.update { it.copy(lastMessage = message) }
      }
  }

  /** Gli appunti vuoti, o senza testo: lo si dice invece di non fare niente. */
  fun reportEmptyClipboard() {
    extras.update { it.copy(lastMessage = ClipboardEmptyMessage) }
  }

  fun exportPayload(onPayload: (String) -> Unit) = viewModelScope.launch {
    extras.update { it.copy(isExporting = true) }
    studentScoreRepository.exportCurrentPayload()
      .onSuccess { onPayload(it) }
      .onFailure { e -> extras.update { it.copy(lastMessage = e.message ?: "Esportazione non riuscita") } }
    extras.update { it.copy(isExporting = false) }
  }

  fun dismissImport() { extras.update { it.copy(importResult = null) } }
  fun clearMessage() { extras.update { it.copy(lastMessage = null) } }
}

/** Sta sotto l'arco e nello stato vuoto: il numero e' dell'app, e chi lo legge deve saperlo. */
internal const val StudentScoreAbout = "Lo calcola l'app da media, assenze, ritardi, uscite e voti dal 7 in su: non è un dato del registro."

internal const val ClipboardEmptyMessage = "Gli appunti sono vuoti: copia prima un punteggio esportato."
internal const val ClipboardInvalidMessage = "Gli appunti non contengono un punteggio esportato valido."

private val snapshotDateFormatter: DateTimeFormatter =
  DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ITALIAN).withZone(ZoneId.systemDefault())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentScoreRoute(
  initialImportPayload: String? = null,
  onBack: (() -> Unit)? = null,
  viewModel: StudentScoreViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  val history = remember(state.snapshots) { scoreHistory(state.snapshots) }

  LaunchedEffect(initialImportPayload) {
    if (!initialImportPayload.isNullOrBlank()) {
      viewModel.importPayload(initialImportPayload)
    }
  }

  PublishAriaPage(
    remember(state.loading, state.currentScore, history) {
      val score = state.currentScore
      AriaPublishedPage(
        title = "Punteggio",
        kind = "student_score",
        lines = listOfNotNull(
          score?.let { "Punteggio: ${it.score.roundToInt()}/100 (${it.label})" }
            ?: "Il punteggio non c'è ancora: arriva con i primi voti".takeUnless { state.loading },
          StudentScoreAbout,
        ) + score?.components.orEmpty().map { "${it.title}: ${"%.1f".format(Locale.ITALIAN, it.value)} su ${"%.0f".format(Locale.ITALIAN, it.maxValue)}" } +
          history.takeLast(6).map { (day, value) -> "Storico $day: ${value.roundToInt()}" },
        suggestions = listOf("Come alzo il punteggio?"),
      )
    },
  )

  val share: () -> Unit = {
    viewModel.exportPayload { payload ->
      val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, payload)
      }
      allowLeaving()
      runCatching { context.startActivity(Intent.createChooser(sendIntent, "Condividi punteggio")) }
    }
  }
  val compare: () -> Unit = {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    val clip = clipboard?.primaryClip
    val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString().orEmpty()
    if (text.isNotBlank()) viewModel.importPayload(text, fromClipboard = true) else viewModel.reportEmptyClipboard()
  }

  FluidScreen(
    title = "Punteggio",
    ambient = FeatureIdentity.StudentScore.ambient(),
    onBack = onBack,
    toolbar = {
      button("refresh", FluidIcons.Refresh, "Aggiorna", viewModel::refresh)
    },
    isRefreshing = state.isRefreshing,
    onRefresh = viewModel::refresh,
    itemSpacing = 12.dp,
  ) {
    val score = state.currentScore
    if (state.loading) {
      item(key = "student-score:loading") { FluidLoadingBlock() }
    } else if (score == null) {
      item(key = "student-score:empty") {
        FluidEmptyState(
          title = "Ancora nessun punteggio",
          detail = "Arriva con i primi voti che fanno media. $StudentScoreAbout",
        )
      }
    } else {
      item(key = "student-score:arc") {
        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
          FluidGauge(
            value = score.score.toFloat().coerceIn(0f, 100f),
            range = 0f..100f,
            style = FluidGaugeStyle.Arc,
            label = score.label,
            valueText = { it.roundToInt().toString() },
            minLabel = "0",
            maxLabel = "100",
            size = 200.dp,
          )
          Text(
            text = StudentScoreAbout,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )
        }
      }
      if (score.components.isNotEmpty()) {
        item(key = "student-score:components") {
          FluidCard(modifier = Modifier.fillMaxWidth(), glass = true, onClick = null) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceEvenly,
              verticalAlignment = Alignment.Top,
            ) {
              score.components.take(4).forEach { component ->
                Column(
                  modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  FluidGauge(
                    value = component.percent(),
                    range = 0f..100f,
                    style = FluidGaugeStyle.Ring,
                    valueText = { it.roundToInt().toString() },
                    size = 64.dp,
                  )
                  Text(component.title, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
                  Text(
                    text = "peso ${(component.weight * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
      }
    }

    // Azioni compatte, una riga: condividere il proprio, confrontarsi con quello di un amico. Senza un
    // punteggio proprio non c'e' niente da condividere ne' da confrontare.
    if (score != null) {
      item(key = "student-score:actions") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FluidButton(
            text = if (state.isExporting) "Esporto…" else "Condividi",
            onClick = share,
            style = FluidButtonStyle.Filled,
            size = FluidButtonSize.Small,
            enabled = !state.isExporting,
            loading = state.isExporting,
            leading = { FluidIcon(FluidIcons.Share, contentDescription = null) },
          )
          FluidButton(
            text = "Confronta",
            onClick = compare,
            style = FluidButtonStyle.Tinted,
            size = FluidButtonSize.Small,
            leading = { FluidIcon(FluidIcons.ContentCopy, contentDescription = null) },
          )
        }
      }
    }
    // Subito sotto i tasti, non in fondo alla pagina dopo lo storico: e' la risposta al tocco.
    state.lastMessage?.let { msg ->
      item(key = "student-score:message") {
        FluidInlineMessage(
          message = msg,
          title = "Punteggio",
          tone = FluidTone.Warning,
          onDismiss = viewModel::clearMessage,
        )
      }
    }

    if (history.size > 1) {
      item(key = "student-score:history-header") { FluidSectionHeader("Storico") }
      item(key = "student-score:history-chart") {
        FluidCard(modifier = Modifier.fillMaxWidth(), glass = true) {
          FluidLineChart(
            series = listOf(FluidChartSeries("Punteggio")),
            points = listOf(history.map { it.second }),
            xLabels = history.map { it.first },
            fill = true,
            startAtZero = false,
            valueText = { it.roundToInt().toString() },
            contentDescription = "Andamento del punteggio",
          )
        }
      }
      item(key = "student-score:history-list") {
        FluidDisclosureGroup(
          title = "Tutti i calcoli",
          summary = "${state.snapshots.size}",
          state = rememberFluidDisclosureState(initiallyExpanded = false),
        ) {
          FluidListGroup {
            state.snapshots.sortedByDescending { it.computedAtEpochMillis }.forEachIndexed { index, snap ->
              if (index > 0) FluidListDivider()
              FluidListRow(
                title = "${snap.score.roundToInt()}/100",
                subtitle = studentScoreQuality(snap.score),
                meta = runCatching { snapshotDateFormatter.format(Instant.ofEpochMilli(snap.computedAtEpochMillis)) }.getOrDefault("—"),
                tone = FluidTone.Neutral,
                disclosure = false,
              )
            }
          }
        }
      }
    }
    item(key = "student-score:aria") { AskAriaButton() }
  }

  FluidGlassModalPortal(
    item = state.importResult,
    onDismissRequest = viewModel::dismissImport,
    paneTitle = "Confronto punteggio",
  ) { comparison ->
    val diffTone = when {
      comparison.difference > 0 -> FluidTone.Success
      comparison.difference < 0 -> FluidTone.Danger
      else -> FluidTone.Neutral
    }
    FluidSheetScaffold(title = "Confronto punteggio", insetBottom = false) {
      Row(horizontalArrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth()) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          FluidGauge(
            value = comparison.current.score.toFloat().coerceIn(0f, 100f),
            range = 0f..100f,
            style = FluidGaugeStyle.Ring,
            valueText = { it.roundToInt().toString() },
            size = 72.dp,
          )
          Text("Il tuo", style = MaterialTheme.typography.labelLarge)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          FluidGauge(
            value = comparison.imported.score.toFloat().coerceIn(0f, 100f),
            range = 0f..100f,
            style = FluidGaugeStyle.Ring,
            valueText = { it.roundToInt().toString() },
            size = 72.dp,
          )
          Text("Importato", style = MaterialTheme.typography.labelLarge)
        }
      }
      Box(modifier = Modifier.padding(top = 12.dp)) {
        FluidMetricTile(
          label = "Differenza",
          value = "${if (comparison.difference >= 0) "+" else ""}${"%.1f".format(Locale.ITALIAN, comparison.difference)}",
          detail = when {
            comparison.difference > 0 -> "Sei avanti"
            comparison.difference < 0 -> "Sei indietro"
            else -> "Pari"
          },
          tone = diffTone,
          glass = true,
        )
      }
    }
  }
}
