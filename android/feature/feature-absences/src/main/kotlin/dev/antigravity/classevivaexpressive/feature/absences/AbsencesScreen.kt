package dev.antigravity.classevivaexpressive.feature.absences

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureHero
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalFluidConfirmationState
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.classevivaexpressive.core.domain.model.AbsencesRepository
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChartEntry
import dev.antigravity.fluidengine.ui.fluid.FluidColumnSection
import dev.antigravity.fluidengine.ui.fluid.FluidColumnsDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationPreset
import dev.antigravity.fluidengine.ui.fluid.FluidDonutChart
import dev.antigravity.fluidengine.ui.fluid.FluidFullScreenConfirmation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassGroup
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidIndeterminateBar
import dev.antigravity.fluidengine.ui.fluid.FluidInputErrorPill
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSelect
import dev.antigravity.fluidengine.ui.fluid.FluidSelectOption
import dev.antigravity.fluidengine.ui.fluid.FluidSweepOrigin
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSweepController
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.FluidDropletActionButton
import dev.antigravity.fluidengine.ui.fluid.fluidColumns
import dev.antigravity.fluidengine.ui.fluid.fluidGlassGroups
import dev.antigravity.fluidengine.ui.fluid.fluidSweepOrigin
import dev.antigravity.fluidengine.ui.fluid.icons.ArrowBack
import dev.antigravity.fluidengine.ui.fluid.icons.ArrowForward
import dev.antigravity.fluidengine.ui.fluid.icons.Checklist
import dev.antigravity.fluidengine.ui.fluid.icons.EventBusy
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.Send
import dev.antigravity.fluidengine.ui.fluid.rememberFluidScreenMetrics
import dev.antigravity.fluidengine.ui.theme.FluidEditorialCard
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private val italianLocale: Locale = Locale.forLanguageTag("it-IT")

data class AbsencesUiState(
  val absences: List<AbsenceRecord> = emptyList(),
  val selectedAbsence: AbsenceRecord? = null,
  val lastMessage: String? = null,
  val isSubmitting: Boolean = false,
  val isRefreshing: Boolean = false,
  val justificationSent: Boolean = false,
  val justificationErrorAbsenceId: String? = null,
)

private data class AbsencesNotice(
  val message: String,
  val justificationSent: Boolean = false,
  val justificationErrorAbsenceId: String? = null,
)

@HiltViewModel
class AbsencesViewModel @Inject constructor(
  private val absencesRepository: AbsencesRepository,
) : ViewModel() {
  private val selectedAbsence = MutableStateFlow<AbsenceRecord?>(null)
  private val notice = MutableStateFlow<AbsencesNotice?>(null)
  private val isSubmitting = MutableStateFlow(false)
  private val isRefreshing = MutableStateFlow(false)

  val state = combine(
    absencesRepository.observeAbsences(),
    selectedAbsence,
    notice,
    isSubmitting,
    isRefreshing,
  ) { absences, selected, notice, submitting, refreshing ->
    AbsencesUiState(
      absences = absences,
      selectedAbsence = selected,
      lastMessage = notice?.message,
      isSubmitting = submitting,
      isRefreshing = refreshing,
      justificationSent = notice?.justificationSent == true,
      justificationErrorAbsenceId = notice?.justificationErrorAbsenceId,
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AbsencesUiState())

  init {
    requestRefresh(force = false, showIndicator = false)
  }

  fun refresh() {
    requestRefresh(force = true, showIndicator = true)
  }

  fun requestJustification(absence: AbsenceRecord) {
    selectedAbsence.value = absence
  }

  fun dismissJustification() {
    val dismissedId = selectedAbsence.value?.id
    selectedAbsence.value = null
    if (dismissedId != null && notice.value?.justificationErrorAbsenceId == dismissedId) {
      notice.value = null
    }
  }

  fun justify(reason: String) {
    val target = selectedAbsence.value ?: return
    if (isSubmitting.value) return
    isSubmitting.value = true
    if (notice.value?.justificationErrorAbsenceId == target.id) notice.value = null
    viewModelScope.launch {
      try {
        absencesRepository.justifyAbsence(target, reason.ifBlank { null })
          .onSuccess {
            if (selectedAbsence.value?.id == target.id) selectedAbsence.value = null
            notice.value = AbsencesNotice("Giustificazione inviata.", justificationSent = true)
          }
          .getOrThrow()
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (failure: Exception) {
        notice.value = AbsencesNotice(
          message = failure.message?.takeIf(String::isNotBlank) ?: "Non sono riuscito a giustificare l'assenza.",
          justificationErrorAbsenceId = target.id,
        )
      } finally {
        isSubmitting.value = false
      }
    }
  }

  fun clearMessage() {
    notice.value = null
  }

  private fun requestRefresh(force: Boolean, showIndicator: Boolean) {
    viewModelScope.launch {
      if (showIndicator) {
        isRefreshing.value = true
      }
      absencesRepository.refreshAbsences(force = force)
        .onFailure { notice.value = AbsencesNotice(it.message ?: "Impossibile aggiornare le assenze.") }
      isRefreshing.value = false
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AbsencesRoute(
  initialAbsenceId: String? = null,
  modifier: Modifier = Modifier,
  onBack: (() -> Unit)? = null,
  viewModel: AbsencesViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val absenceCount = remember(state.absences) { state.absences.count { it.type == AbsenceType.ABSENCE } }
  val lateCount = remember(state.absences) { state.absences.count { it.type == AbsenceType.LATE } }
  val exitCount = remember(state.absences) { state.absences.count { it.type == AbsenceType.EXIT } }
  // Ogni registrazione in un posto solo: quelle da giustificare stanno in «Da giustificare» e non
  // si ripetono nello storico (prima comparivano nella fascia, nella card rossa, nella lista e di
  // nuovo nello storico — quattro volte).
  val pending = remember(state.absences) { pendingAbsences(state.absences) }
  val history = remember(state.absences, pending) { absenceHistory(state.absences, pending) }
  var consumedInitialAbsenceId by rememberSaveable { mutableStateOf<String?>(null) }
  var linkedAbsenceId by rememberSaveable { mutableStateOf<String?>(null) }
  var submitOrigin by remember { mutableStateOf<FluidSweepOrigin?>(null) }
  val sweepController = LocalFluidSweepController.current
  val rootConfirmation = LocalFluidConfirmationState.current
  val submitButtonKey = remember { Any() }
  val modalHost = LocalFluidGlassModalHostState.current

  LaunchedEffect(state.justificationSent, rootConfirmation) {
    if (state.justificationSent && rootConfirmation != null) {
      rootConfirmation.show(
        title = "Giustificazione inviata.",
        preset = FluidConfirmationPreset.Sent,
        sweepOrigin = submitOrigin,
      )
      viewModel.clearMessage()
    }
  }

  LaunchedEffect(initialAbsenceId, state.absences) {
    val target = state.absences.firstOrNull {
      !initialAbsenceId.isNullOrBlank() && it.id == initialAbsenceId && it.id != consumedInitialAbsenceId
    } ?: return@LaunchedEffect
    consumedInitialAbsenceId = target.id
    if (!target.justified && target.canJustify) viewModel.requestJustification(target)
    else linkedAbsenceId = target.id
  }

  val metrics = rememberFluidScreenMetrics()

  Box(modifier = modifier.fillMaxSize()) {
    FluidScreen(
      title = "Assenze",
      contentMaxWidth = FluidColumnsDefaults.WideContentMaxWidth,
      metrics = metrics,
      // Rosso sotto la pagina quando c'e' qualcosa da giustificare, esattamente come l'intestazione:
      // l'urgenza di questa sezione e' un fatto sulla sezione, non una decorazione del riquadro in
      // cima.
      ambient = FeatureIdentity.Attendance.ambient(urgent = pending.isNotEmpty()),
      onBack = onBack,
      toolbar = {
        button("refresh", FluidIcons.Refresh, "Aggiorna", onClick = viewModel::refresh)
      },
      isRefreshing = state.isRefreshing,
      onRefresh = viewModel::refresh,
      itemSpacing = 18.dp,
    ) {
      item {
        FeatureHero(
          identity = FeatureIdentity.Attendance,
          eyebrow = "Presenze",
          value = pending.size.toString(),
          label = "da giustificare",
          icon = if (pending.isEmpty()) FluidIcons.Checklist else FluidIcons.EventBusy,
          // Niente `urgent`: il rosso lo tengono le righe su cui si puo' agire, subito sotto, e il
          // fondale della pagina resta urgente lo stesso — quello e' una velatura, non una superficie.
          urgent = false,
        )
      }
      val inlineRefreshError = state.lastMessage?.takeIf {
        !state.justificationSent && state.justificationErrorAbsenceId == null
      }
      if (inlineRefreshError != null) {
        item(key = "absences:refresh-error") {
          FluidInlineMessage(
            title = "Assenze",
            message = inlineRefreshError,
            tone = FluidTone.Warning,
            onDismiss = viewModel::clearMessage,
          )
        }
      }
      val columns = metrics.columns(maxColumns = 2)
      // Sul telefono quello che aspetta un gesto viene subito dopo la fascia, prima del riepilogo:
      // e' la lista stessa, non una card rossa che la riassume, la cosa da toccare.
      if (columns == 1 && pending.isNotEmpty()) {
        item { FluidSectionHeader("Da giustificare") }
        fluidGlassGroups(pending) { absence ->
          AbsenceRow(
            absence = absence,
            onClick = { viewModel.requestJustification(absence) },
          )
        }
      }
      val total = absenceCount + lateCount + exitCount
      if (total > 0) {
        item(key = "absences:summary") {
          FluidEditorialCard {
            Text("Riepilogo dell'anno", style = MaterialTheme.typography.titleMedium)
            FluidDonutChart(
              entries = listOf(
                FluidChartEntry("Assenze", absenceCount.toFloat(), MaterialTheme.colorScheme.error),
                FluidChartEntry("Ritardi", lateCount.toFloat(), MaterialTheme.colorScheme.primary),
                FluidChartEntry("Uscite", exitCount.toFloat(), MaterialTheme.colorScheme.tertiary),
              ),
              centerValue = total.toString(),
              centerLabel = "Registrazioni",
              groupBelow = 0f,
              contentDescription = "Assenze, ritardi e uscite",
            )
          }
        }
      }
      if (state.isSubmitting) {
        item {
          FluidIndeterminateBar(modifier = Modifier.fillMaxWidth())
        }
      }
      val openDetail: (AbsenceRecord) -> Unit = { absence -> linkedAbsenceId = absence.id }
      if (columns > 1 && pending.isNotEmpty()) {
        // Largo, quello che aspetta un gesto e la cronologia stanno affiancati: a sinistra cosa fare,
        // a destra cosa e' gia' successo.
        fluidColumns(
          key = "absences:columns",
          columns = columns,
          sections = listOf(
            FluidColumnSection(key = "absences:pending-section") {
              AbsencesSection("Da giustificare") {
                FluidGlassGroup(pending) { absence ->
                  AbsenceRow(
                    absence = absence,
                    onClick = { viewModel.requestJustification(absence) },
                  )
                }
              }
            },
            FluidColumnSection(key = "absences:history-section") {
              AbsencesSection("Storico") {
                if (history.isEmpty()) {
                  FluidEmptyState(
                    title = "Nessuna registrazione disponibile",
                    detail = "Quando il registro pubblica assenze, ritardi e uscite, li trovi qui in ordine.",
                  )
                } else {
                  FluidGlassGroup(history) { absence ->
                    AbsenceRow(absence = absence, onClick = { openDetail(absence) })
                  }
                }
              }
            },
          ),
        )
      } else {
        // A zero pendenti la sezione «Da giustificare» non c'e' proprio: lo dice gia' la fascia, e un
        // grande stato vuoto spingeva lo storico sotto la piega.
        item { FluidSectionHeader("Storico") }
        if (history.isEmpty()) {
          item {
            FluidEmptyState(
              title = "Nessuna registrazione disponibile",
              detail = "Quando il registro pubblica assenze, ritardi e uscite, li trovi qui in ordine.",
            )
          }
        } else {
          fluidGlassGroups(history) { absence ->
            AbsenceRow(absence = absence, onClick = { openDetail(absence) })
          }
        }
      }
    }

    FluidAlert(
      item = state.selectedAbsence,
      onDismissRequest = {
        if (!state.isSubmitting) viewModel.dismissJustification()
      },
      title = { "Giustifica ${absenceLabel(it.type).lowercase(italianLocale)}" },
      actions = { emptyList() },
      content = { absence ->
        val reasonError = state.lastMessage.takeIf { state.justificationErrorAbsenceId == absence.id }
        JustificationContent(
          absence = absence,
          error = reasonError,
          isSubmitting = state.isSubmitting,
          onClearError = viewModel::clearMessage,
          onDismiss = viewModel::dismissJustification,
          submitModifier = Modifier.fluidSweepOrigin(key = submitButtonKey),
          onSubmit = { reason ->
            submitOrigin = sweepController?.resolveButtonOrigin(submitButtonKey)
            viewModel.justify(reason)
          },
        )
      },
    )

    state.absences.firstOrNull { it.id == linkedAbsenceId }?.let { absence ->
      FluidAlert(
        onDismissRequest = { linkedAbsenceId = null },
        title = "${absenceLabel(absence.type)} del ${absence.date.toReadableDate()}",
        actions = listOf(FluidAlertAction("Chiudi", { linkedAbsenceId = null }, FluidAlertAction.Emphasis.Preferred)),
        content = {
          Text(
            absenceDetailLines(absence).joinToString("\n"),
            style = MaterialTheme.typography.bodyLarge,
          )
        },
      )
    }

    if (rootConfirmation == null) {
      FluidFullScreenConfirmation(
        visible = state.justificationSent && modalHost?.isOnScreen != true,
        title = "Giustificazione inviata.",
        preset = FluidConfirmationPreset.Sent,
        sweepOrigin = submitOrigin,
        onDismiss = viewModel::clearMessage,
      )
    }
  }
}

private val JustificationReasonPresets = listOf(
  "Malattia",
  "Motivi di famiglia",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JustificationContent(
  absence: AbsenceRecord,
  error: String?,
  isSubmitting: Boolean,
  onClearError: () -> Unit,
  onDismiss: () -> Unit,
  submitModifier: Modifier,
  onSubmit: (String) -> Unit,
) {
  var reason by rememberSaveable(absence.id) { mutableStateOf(absence.justificationReason.orEmpty()) }
  val updateReason: (String) -> Unit = {
    reason = it
    if (error != null) onClearError()
  }

  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      JustificationReasonPresets.forEach { preset ->
        FluidButton(
          text = preset,
          onClick = { updateReason(preset) },
          style = if (reason == preset) FluidButtonStyle.Filled else FluidButtonStyle.Tinted,
          enabled = !isSubmitting,
        )
      }
    }
    FluidTextField(
      value = reason,
      onValueChange = updateReason,
      modifier = Modifier.fillMaxWidth(),
      label = "Motivazione opzionale",
      enabled = !isSubmitting,
      isError = error != null,
      supportingText = error,
      singleLine = false,
      minLines = 3,
      showClearButton = true,
      clearDroplet = true,
      glass = false,
    )
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
      verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
      FluidButton(
        text = "Annulla",
        onClick = onDismiss,
        style = FluidButtonStyle.Plain,
        enabled = !isSubmitting,
      )
      FluidDropletActionButton(
        label = "Invia",
        pendingLabel = "Invio…",
        errorLabel = "Riprova",
        icon = FluidIcons.Send,
        state = when {
          isSubmitting -> FluidActionState.Working()
          error != null -> FluidActionState.Failed
          else -> FluidActionState.Idle
        },
        onClick = { onSubmit(reason) },
        modifier = submitModifier,
        style = FluidGlassButtonStyle.Prominent,
      )
    }
  }

}

@Composable
private fun AbsencesSection(title: String, content: @Composable () -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
    FluidSectionHeader(title)
    content()
  }
}

@Composable
private fun AbsenceRow(
  absence: AbsenceRecord,
  /** Giustifica quelle in sospeso, apre il dettaglio delle altre. */
  onClick: () -> Unit,
) {
  FluidListRow(
    title = absence.date.toReadableDate(),
    subtitle = absenceLabel(absence.type),
    eyebrow = if (absence.justified) "Giustificata" else "Da controllare",
    meta = listOfNotNull(
      absence.hours?.let { hoursLabel(absence.type, it) },
      absence.justificationReason,
      absence.justificationDate?.let { "Giustificata il ${it.toReadableDate()}" },
    ).joinToString(" / ").ifBlank {
      when {
        absence.justified -> "Stato già confermato."
        absence.canJustify -> "Tocca per inviare la giustificazione."
        else -> "La scuola non permette di giustificare dall'app."
      }
    },
    tone = absenceTone(absence),
    leading = {
      FluidIcon(
        imageVector = when (absence.type) {
          AbsenceType.ABSENCE -> FluidIcons.EventBusy
          AbsenceType.LATE -> FluidIcons.ArrowForward
          AbsenceType.EXIT -> FluidIcons.ArrowBack
        },
        contentDescription = null,
      )
    },
    labels = {
      FluidStatusBadge(
        label = badgeLabel(absence.type),
        tone = absenceTone(absence),
      )
    },
    onClick = onClick,
    animatePress = true,
  )
}

/** Quelle che aspettano una giustificazione dall'app, dalla piu' recente. */
internal fun pendingAbsences(absences: List<AbsenceRecord>): List<AbsenceRecord> =
  absences.filter { !it.justified && it.canJustify }.sortedByDescending { it.date }

/** Tutto il resto, dalla piu' recente: lo storico non ripete quello che e' gia' in [pending]. */
internal fun absenceHistory(absences: List<AbsenceRecord>, pending: List<AbsenceRecord>): List<AbsenceRecord> {
  val pendingIds = pending.mapTo(HashSet()) { it.id }
  return absences.filterNot { it.id in pendingIds }.sortedByDescending { it.date }
}

/** Il dettaglio di una registrazione: stato, ora, motivo e quando e' stata giustificata. */
internal fun absenceDetailLines(absence: AbsenceRecord): List<String> = listOfNotNull(
  if (absence.justified) "Giustificata" else "Da controllare",
  absence.hours?.let { hoursLabel(absence.type, it) },
  absence.justificationReason?.takeIf(String::isNotBlank)?.let { "Motivo: $it" },
  absence.justificationDate?.takeIf(String::isNotBlank)?.let { "Giustificata il ${it.toReadableDate()}" },
  if (!absence.justified && !absence.canJustify) "La scuola non permette di giustificare dall’app." else null,
)

internal fun absenceLabel(type: AbsenceType): String {
  return when (type) {
    AbsenceType.ABSENCE -> "Assenza"
    AbsenceType.LATE -> "Ritardo"
    AbsenceType.EXIT -> "Uscita anticipata"
  }
}

internal fun badgeLabel(type: AbsenceType): String {
  return when (type) {
    AbsenceType.ABSENCE -> "A"
    AbsenceType.LATE -> "R"
    AbsenceType.EXIT -> "U"
  }
}

internal fun hoursLabel(type: AbsenceType, hour: Int): String {
  return when (type) {
    // L'ora di lezione, non l'ora dell'orologio: "Ingresso alla 3" si leggeva come le tre.
    AbsenceType.ABSENCE -> "${hour}ª ora"
    AbsenceType.LATE -> "Ingresso alla ${hour}ª ora"
    AbsenceType.EXIT -> "Uscita alla ${hour}ª ora"
  }
}

internal fun absenceTone(absence: AbsenceRecord): FluidTone {
  return when {
    absence.justified -> FluidTone.Neutral
    absence.type == AbsenceType.ABSENCE -> FluidTone.Danger
    else -> FluidTone.Warning
  }
}

private fun String.toReadableDate(): String {
  val parsed = runCatching { LocalDate.parse(this) }.getOrNull() ?: return this
  return parsed.format(DateTimeFormatter.ofPattern("d MMM yyyy", italianLocale))
}
