package dev.antigravity.classevivaexpressive.feature.absences

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.classevivaexpressive.core.data.sync.JustificationUnconfirmedMessage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.stuckSectionNote
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalFluidConfirmationState
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.domain.math.AttendanceBudgetSnapshot
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidCalendar
import dev.antigravity.fluidengine.ui.fluid.FluidCalendarMark
import dev.antigravity.fluidengine.ui.fluid.FluidCalendarMarkStyle
import dev.antigravity.fluidengine.ui.fluid.FluidCalendarMarks
import dev.antigravity.fluidengine.ui.fluid.FluidColumnSection
import dev.antigravity.fluidengine.ui.fluid.FluidColumnsDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationPreset
import dev.antigravity.fluidengine.ui.fluid.FluidDateSelection
import dev.antigravity.fluidengine.ui.fluid.FluidFilter
import dev.antigravity.fluidengine.ui.fluid.FluidFilterChips
import dev.antigravity.fluidengine.ui.fluid.FluidFilterMode
import dev.antigravity.fluidengine.ui.fluid.FluidFilterSelection
import dev.antigravity.fluidengine.ui.fluid.FluidFullScreenConfirmation
import dev.antigravity.fluidengine.ui.fluid.FluidGauge
import dev.antigravity.fluidengine.ui.fluid.FluidGaugeStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGaugeThreshold
import dev.antigravity.fluidengine.ui.fluid.FluidGlassGroup
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPresentation
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidIndeterminateBar
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSegmentedControl
import dev.antigravity.fluidengine.ui.fluid.FluidSwipeAction
import dev.antigravity.fluidengine.ui.fluid.FluidSweepOrigin
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidSweepController
import dev.antigravity.fluidengine.ui.fluid.fluidColumns
import dev.antigravity.fluidengine.ui.fluid.fluidGlassGroups
import dev.antigravity.fluidengine.ui.fluid.fluidSwipeActions
import dev.antigravity.fluidengine.ui.fluid.fluidSweepOrigin
import dev.antigravity.fluidengine.ui.fluid.icons.ArrowBack
import dev.antigravity.fluidengine.ui.fluid.icons.ArrowForward
import dev.antigravity.fluidengine.ui.fluid.icons.EventBusy
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.Send
import dev.antigravity.fluidengine.ui.fluid.rememberFluidCalendarState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidScreenMetrics
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSwipeState
import dev.antigravity.fluidengine.ui.theme.FluidEditorialCard
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.time.YearMonth
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** I tipi di file che un certificato puo' essere: un PDF o una foto. */
private val CertificateMimeTypes = arrayOf("application/pdf", "image/*")

@Composable
fun AbsencesRoute(
  initialAbsenceId: String? = null,
  modifier: Modifier = Modifier,
  onBack: (() -> Unit)? = null,
  viewModel: AbsencesViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val stuckSince by viewModel.stuckSince.collectAsStateWithLifecycle()
  var consumedInitialAbsenceId by rememberSaveable { mutableStateOf<String?>(null) }
  var submitOrigin by remember { mutableStateOf<FluidSweepOrigin?>(null) }
  val sweepController = LocalFluidSweepController.current
  val rootConfirmation = LocalFluidConfirmationState.current
  val submitButtonKey = remember { Any() }
  val modalHost = LocalFluidGlassModalHostState.current
  val context = LocalContext.current.applicationContext
  // Il selettore sta nella pagina, non nel foglio: se il sistema ricrea l'attivita' mentre si sceglie il file, il
  // risultato torna a un launcher che esiste ancora.
  val certificateLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri == null) viewModel.onAttachmentPicked(null)
    else viewModel.onAttachmentPicked { withContext(Dispatchers.IO) { readCertificate(context, uri) } }
  }

  LaunchedEffect(state.justificationSent, rootConfirmation) {
    if (state.justificationSent && rootConfirmation != null) {
      rootConfirmation.show(
        title = state.lastMessage ?: "Giustificazione inviata.",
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
    if (!target.justified && target.canJustify) viewModel.requestJustification(target) else viewModel.openDetail(target)
  }

  val metrics = rememberFluidScreenMetrics()
  val urgent = remember(state.absences) { pendingAbsences(state.absences).isNotEmpty() }

  Box(modifier = modifier.fillMaxSize()) {
    FluidScreen(
      title = "Assenze",
      contentMaxWidth = FluidColumnsDefaults.WideContentMaxWidth,
      metrics = metrics,
      // Rosso sotto la pagina quando c'e' qualcosa da giustificare: l'urgenza e' un fatto della sezione.
      ambient = FeatureIdentity.Attendance.ambient(urgent = urgent),
      onBack = onBack,
      toolbar = {
        button("refresh", FluidIcons.Refresh, "Aggiorna", onClick = viewModel::refresh)
      },
      isRefreshing = state.isRefreshing,
      onRefresh = viewModel::refresh,
      itemSpacing = 18.dp,
    ) {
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
      if (!state.isSubmitting) state.toVerify.forEach { draft ->
        item(key = "absences:verify:${draft.absenceId}") {
          var expanded by remember(draft) { mutableStateOf(false) }
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FluidInlineMessage(
              title = "${absenceLabel(draft.type)} · ${draft.date.toRowDate()}",
              message = JustificationUnconfirmedMessage,
              tone = FluidTone.Warning,
              action = if (expanded) "Chiudi" else "Dettagli",
              onClick = { expanded = !expanded },
            )
            if (expanded) {
              draft.reason?.let { Text(it) }
              FluidButton(
                text = "Scarta giustificazione",
                style = FluidButtonStyle.Plain,
                onClick = { viewModel.discardJustification(draft) },
              )
            }
          }
        }
      }
      stuckSince?.let { since ->
        item(key = "absences:stuck") { FluidSectionFootnote(stuckSectionNote("Assenze aggiornate", since)) }
      }
      state.budget?.let { budget ->
        item(key = "absences:budget") { AttendanceBudgetCard(budget) }
      }
      if (state.absences.isNotEmpty()) {
        item(key = "absences:type-filter") {
          AbsenceTypeChips(
            counts = state.typeCounts,
            selected = state.typeFilter,
            onChange = viewModel::setTypeFilter,
          )
        }
      }
      if (state.isSubmitting) {
        item(key = "absences:submitting") { FluidIndeterminateBar(modifier = Modifier.fillMaxWidth()) }
      }

      val openDetail: (AbsenceRecord) -> Unit = viewModel::openDetail
      val justifyOne: (AbsenceRecord) -> Unit = viewModel::requestJustification
      val columns = metrics.columns(maxColumns = 2)
      if (columns > 1 && state.pending.isNotEmpty()) {
        // Largo: a sinistra cosa fare, a destra cosa e' gia' successo.
        fluidColumns(
          key = "absences:columns",
          columns = columns,
          sections = listOf(
            FluidColumnSection(key = "absences:pending-section") {
              Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                PendingHeader(state.batchJustifiable.size, onJustifyAll = viewModel::requestBatchJustification)
                FluidGlassGroup(state.pending) { absence ->
                  AbsenceRow(absence, onOpen = { openDetail(absence) }, onJustify = { justifyOne(absence) })
                }
              }
            },
            FluidColumnSection(key = "absences:history-section") {
              Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                HistoryHeader(state.viewMode, onViewMode = viewModel::setViewMode)
                if (state.viewMode == AbsencesViewMode.Calendar) {
                  AbsencesCalendarSection(state, onSelect = viewModel::selectCalendarDate, onOpen = openDetail)
                } else if (state.history.isEmpty()) {
                  HistoryEmptyState(filtered = state.typeFilter.isNotEmpty())
                } else {
                  FluidGlassGroup(state.history) { absence ->
                    AbsenceRow(absence, onOpen = { openDetail(absence) }, onJustify = null)
                  }
                }
                if (state.hasPortalOnly) FluidSectionFootnote(PortalOnlyNote)
              }
            },
          ),
        )
      } else {
        // A zero pendenti la sezione «Da giustificare» non c'e' proprio: lo storico sale sotto il cruscotto.
        if (state.pending.isNotEmpty()) {
          item(key = "absences:pending-header") {
            PendingHeader(state.batchJustifiable.size, onJustifyAll = viewModel::requestBatchJustification)
          }
          fluidGlassGroups(state.pending, key = "absences:pending") { absence ->
            AbsenceRow(absence, onOpen = { openDetail(absence) }, onJustify = { justifyOne(absence) })
          }
        }
        item(key = "absences:history-header") {
          HistoryHeader(state.viewMode, onViewMode = viewModel::setViewMode)
        }
        when {
          state.viewMode == AbsencesViewMode.Calendar -> item(key = "absences:calendar") {
            AbsencesCalendarSection(state, onSelect = viewModel::selectCalendarDate, onOpen = openDetail)
          }
          state.history.isEmpty() -> item(key = "absences:history-empty") {
            HistoryEmptyState(filtered = state.typeFilter.isNotEmpty())
          }
          else -> fluidGlassGroups(state.history, key = "absences:history") { absence ->
            AbsenceRow(absence, onOpen = { openDetail(absence) }, onJustify = null)
          }
        }
        if (state.hasPortalOnly) {
          item(key = "absences:portal-note") { FluidSectionFootnote(PortalOnlyNote) }
        }
      }
    }

    // Portali dichiarati sempre, visibili quando c'e' un dato: dentro un `?.let` si smonterebbero alla chiusura e
    // porterebbero via l'animazione d'uscita.
    FluidGlassModalPortal(
      item = state.justification,
      onDismissRequest = { if (!state.isSubmitting) viewModel.dismissJustification() },
      presentation = FluidGlassModalPresentation.Sheet,
      paneTitle = state.justification?.let(::justificationTitle),
    ) { target ->
      val error = state.lastMessage.takeIf {
        state.justificationErrorAbsenceId?.let { id -> id in target.ids } == true
      }
      JustificationSheetContent(
        target = target,
        attachment = state.attachment,
        attachmentError = state.attachmentError,
        isReadingAttachment = state.isReadingAttachment,
        error = error,
        isSubmitting = state.isSubmitting,
        onClearError = viewModel::clearMessage,
        onPickAttachment = {
          if (viewModel.beginAttachmentPick()) certificateLauncher.launch(CertificateMimeTypes)
        },
        onRemoveAttachment = viewModel::removeAttachment,
        onDismiss = viewModel::dismissJustification,
        submitModifier = Modifier.fluidSweepOrigin(key = submitButtonKey),
        onReasonChange = viewModel::updateReason,
        onSubmit = {
          submitOrigin = sweepController?.resolveButtonOrigin(submitButtonKey)
          viewModel.justify()
        },
      )
    }

    FluidGlassModalPortal(
      item = state.detailAbsence,
      onDismissRequest = viewModel::dismissDetail,
      presentation = FluidGlassModalPresentation.Sheet,
      paneTitle = state.detailAbsence?.let(::absenceDetailTitle),
    ) { absence ->
      AbsenceDetailContent(
        absence = absence,
        missed = state.missedDay?.takeIf { it.date == absence.date.take(10) },
        onJustify = if (!absence.justified && absence.canJustify && state.toVerify.none { it.absenceId == absence.id }) {
          { viewModel.requestJustification(absence) }
        } else {
          null
        },
        onClose = viewModel::dismissDetail,
      )
    }

    if (rootConfirmation == null) {
      FluidFullScreenConfirmation(
        visible = state.justificationSent && modalHost?.isOnScreen != true,
        title = state.lastMessage ?: "Giustificazione inviata.",
        preset = FluidConfirmationPreset.Sent,
        sweepOrigin = submitOrigin,
        onDismiss = viewModel::clearMessage,
      )
    }
  }
}

private const val PortalOnlyNote = "Le registrazioni «Solo portale» si giustificano dal sito della scuola."

// ─── Cruscotto ────────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AttendanceBudgetCard(budget: AttendanceBudgetSnapshot) {
  val limit = budget.estimatedAnnualHoursLimit.toFloat().coerceAtLeast(1f)
  val thresholds = remember(budget) {
    listOf(
      FluidGaugeThreshold(value = budgetWarningHours(budget), label = "Attenzione"),
      FluidGaugeThreshold(value = limit, label = "Limite"),
    )
  }
  FluidEditorialCard(modifier = Modifier.fillMaxWidth()) {
    Column(
      modifier = Modifier.fillMaxWidth(),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FluidGauge(
        value = budget.estimatedHoursMissed.toFloat(),
        range = 0f..limit,
        style = FluidGaugeStyle.Arc,
        label = "ore perse",
        valueText = { it.roundToInt().toString() },
        thresholds = thresholds,
      )
      Text(
        text = budgetHeadline(budget),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        textAlign = TextAlign.Center,
      )
      Text(
        text = "Stima da orario · limite 25%",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        FluidStatusBadge(label = budgetStatusLabel(budget), tone = budgetTone(budget))
        budget.weekdayHotspot?.let { FluidStatusBadge(label = weekdayHotspotLabel(it), tone = FluidTone.Neutral) }
      }
      budgetNote(budget)?.let { note ->
        Text(
          text = note,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
      }
    }
  }
}

@Composable
private fun AbsenceTypeChips(
  counts: Map<AbsenceType, Int>,
  selected: Set<AbsenceType>,
  onChange: (Set<AbsenceType>) -> Unit,
) {
  val filters = remember(counts, selected) {
    AbsenceType.entries.map { type ->
      val count = counts[type] ?: 0
      FluidFilter(id = type.name, label = typeChipLabel(type, count), enabled = count > 0 || type in selected)
    }
  }
  FluidFilterChips(
    filters = filters,
    selection = FluidFilterSelection(selected.mapTo(LinkedHashSet()) { it.name }),
    onChange = { picked -> onChange(typesFromFilterIds(picked.selected)) },
    mode = FluidFilterMode.Multiple,
    modifier = Modifier.fillMaxWidth(),
    label = "Tipo",
  )
}

// ─── Sezioni ──────────────────────────────────────────────────────────────

@Composable
private fun PendingHeader(batchCount: Int, onJustifyAll: () -> Unit) {
  Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    FluidSectionHeader("Da giustificare", modifier = Modifier.weight(1f))
    if (batchCount >= 2) {
      FluidButton(
        text = "Giustifica tutte ($batchCount)",
        onClick = onJustifyAll,
        style = FluidButtonStyle.Tinted,
        size = FluidButtonSize.Small,
      )
    }
  }
}

@Composable
private fun HistoryHeader(mode: AbsencesViewMode, onViewMode: (AbsencesViewMode) -> Unit) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    FluidSectionHeader("Storico")
    FluidSegmentedControl(
      options = AbsencesViewMode.entries.toList(),
      selected = mode,
      onSelect = onViewMode,
      modifier = Modifier.fillMaxWidth(),
      label = { it.label },
    )
  }
}

@Composable
private fun HistoryEmptyState(filtered: Boolean) {
  FluidEmptyState(
    title = if (filtered) "Nessuna registrazione di questo tipo" else "Nessuna registrazione disponibile",
    detail = if (filtered) {
      "Togli il filtro per vedere tutto lo storico."
    } else {
      "Quando il registro pubblica assenze, ritardi e uscite, li trovi qui in ordine."
    },
  )
}

@Composable
private fun AbsencesCalendarSection(
  state: AbsencesUiState,
  onSelect: (String?) -> Unit,
  onOpen: (AbsenceRecord) -> Unit,
) {
  val scheme = MaterialTheme.colorScheme
  val absenceColor = scheme.error
  val lateColor = scheme.primary
  val exitColor = scheme.tertiary
  val days = state.calendarDays
  val selectedDate = state.selectedCalendarDate?.let(::parseDate)
  val calendarState = rememberFluidCalendarState(
    YearMonth.from(selectedDate ?: days.keys.maxOrNull() ?: java.time.LocalDate.now()),
  )
  val marks = remember { FluidCalendarMarks() }
  LaunchedEffect(days, absenceColor, lateColor, exitColor) {
    marks.clear()
    days.forEach { (date, day) ->
      marks[date] = FluidCalendarMark(
        count = day.count.coerceIn(1, 3),
        style = FluidCalendarMarkStyle.Dots,
        color = when (day.dominant) {
          AbsenceType.ABSENCE -> absenceColor
          AbsenceType.LATE -> lateColor
          AbsenceType.EXIT -> exitColor
        },
        description = day.description,
      )
    }
  }
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    FluidCalendar(
      selection = FluidDateSelection.Single(selectedDate),
      onSelectionChange = { picked -> onSelect((picked as? FluidDateSelection.Single)?.date?.toString()) },
      modifier = Modifier.fillMaxWidth(),
      state = calendarState,
      marks = marks,
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
      FluidStatusBadge(label = "Assenza", color = absenceColor.copy(alpha = 0.18f))
      FluidStatusBadge(label = "Ritardo", color = lateColor.copy(alpha = 0.18f))
      FluidStatusBadge(label = "Uscita", color = exitColor.copy(alpha = 0.18f))
    }
    val dayRows = state.selectedDayAbsences
    val pickedDay = state.selectedCalendarDate
    when {
      pickedDay == null -> FluidSectionFootnote("Tocca un giorno segnato per vedere cosa è successo.")
      dayRows.isEmpty() -> FluidSectionFootnote("Nessuna registrazione il ${pickedDay.toReadableDate()}.")
      else -> FluidGlassGroup(dayRows) { absence ->
        AbsenceRow(absence, onOpen = { onOpen(absence) }, onJustify = null)
      }
    }
  }
}

// ─── Riga ─────────────────────────────────────────────────────────────────

/**
 * Una registrazione: la data, il tipo leggibile e, se si puo', l'azione. Niente lettere in sigla e niente frasi
 * ripetute su ogni riga: lo stato si capisce dal tono e dal tasto, e le spiegazioni stanno una volta in fondo.
 */
@Composable
private fun AbsenceRow(
  absence: AbsenceRecord,
  /** Apre il dettaglio con «Cosa ho perso». */
  onOpen: () -> Unit,
  /** Giustifica: c'e' solo nella sezione «Da giustificare». */
  onJustify: (() -> Unit)?,
) {
  val actionable = onJustify != null && !absence.justified && absence.canJustify
  val portalOnly = !absence.justified && !absence.canJustify
  val swipeState = rememberFluidSwipeState()
  val swipeColor = MaterialTheme.colorScheme.primary
  val swipeAction = if (actionable && onJustify != null) {
    FluidSwipeAction(label = "Giustifica", icon = FluidIcons.Send, color = swipeColor, onAction = onJustify)
  } else {
    null
  }
  FluidListRow(
    title = absence.date.toRowDate(),
    subtitle = absenceKindLabel(absence),
    modifier = Modifier.fluidSwipeActions(state = swipeState, startAction = swipeAction, enabled = swipeAction != null),
    meta = absenceRowMeta(absence),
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
    badge = when {
      actionable && onJustify != null -> {
        {
          FluidButton(
            text = "Giustifica",
            onClick = onJustify,
            style = FluidButtonStyle.Tinted,
            size = FluidButtonSize.Small,
          )
        }
      }
      portalOnly -> {
        { FluidStatusBadge(label = "Solo portale", tone = FluidTone.Neutral) }
      }
      else -> null
    },
    onClick = onOpen,
    disclosure = !actionable,
    animatePress = true,
  )
}
