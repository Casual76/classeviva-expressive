package dev.antigravity.classevivaexpressive.feature.dashboard

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import dev.antigravity.classevivaexpressive.core.designsystem.theme.DetailScreen
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalDetailPaneClose
import dev.antigravity.classevivaexpressive.core.designsystem.theme.listPaneSearchBehavior
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.AriaPublishedPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ChangeTimeline
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureHero
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalSchoolFileViewer
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PublishAriaPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SubjectSwatchDot
import dev.antigravity.classevivaexpressive.core.designsystem.theme.VividBadge
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.designsystem.theme.annotatedChange
import dev.antigravity.classevivaexpressive.core.designsystem.theme.asReadableSubject
import dev.antigravity.classevivaexpressive.core.designsystem.theme.changeHighlight
import dev.antigravity.classevivaexpressive.core.designsystem.theme.changeMetaLabel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.openClassevivaSite
import dev.antigravity.classevivaexpressive.core.designsystem.theme.paneClose
import dev.antigravity.classevivaexpressive.core.designsystem.theme.subjectIcon
import dev.antigravity.classevivaexpressive.core.designsystem.theme.subjectPalette
import dev.antigravity.classevivaexpressive.core.domain.change.ChangeEntry
import dev.antigravity.classevivaexpressive.core.domain.change.agendaChangeTimeline
import dev.antigravity.classevivaexpressive.core.domain.change.latestTitleDiff
import dev.antigravity.classevivaexpressive.core.domain.change.toAgendaVersion
import dev.antigravity.classevivaexpressive.core.domain.model.AttachmentPayload
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkDetail
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkRepository
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSubmission
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSubmissionReceipt
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidDisclosureGroup
import dev.antigravity.fluidengine.ui.fluid.FluidFileChip
import dev.antigravity.fluidengine.ui.fluid.FluidFileStatus
import dev.antigravity.fluidengine.ui.fluid.FluidFileTile
import dev.antigravity.fluidengine.ui.fluid.FluidFilter
import dev.antigravity.fluidengine.ui.fluid.FluidFilterChips
import dev.antigravity.fluidengine.ui.fluid.FluidFilterMode
import dev.antigravity.fluidengine.ui.fluid.FluidFilterSelection
import dev.antigravity.fluidengine.ui.fluid.FluidGauge
import dev.antigravity.fluidengine.ui.fluid.FluidGaugeStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidIndeterminateBar
import dev.antigravity.fluidengine.ui.fluid.FluidLoadingBlock
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSheetScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidSwipeAction
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.fluidExpandOrigin
import dev.antigravity.fluidengine.ui.fluid.fluidGlassGroups
import dev.antigravity.fluidengine.ui.fluid.fluidSwipeActions
import dev.antigravity.fluidengine.ui.fluid.icons.AttachFile
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.Checklist
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.OpenInNew
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.Send
import dev.antigravity.fluidengine.ui.fluid.icons.Undo
import dev.antigravity.fluidengine.ui.fluid.rememberCurrentDate
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDisclosureState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSwipeState
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ─────────────────────────────────────────────────────────────────────────────
// HOMEWORK (COMPITI) — Wave 4-B, scelta A3
// ─────────────────────────────────────────────────────────────────────────────

/** L'ultimo «Fatto» toccato, per il banner con «Annulla». */
data class HomeworkDoneToggle(
  val homeworkId: String,
  val done: Boolean,
  val sequence: Long,
)

/** A che punto e' l'apertura di un allegato. */
enum class HomeworkAttachmentTransfer { Downloading, Ready, Failed }

data class HomeworkUiState(
  val homeworks: List<Homework> = emptyList(),
  val isRefreshing: Boolean = false,
  val selectedHomework: Homework? = null,
  val selectedDetail: HomeworkDetail? = null,
  val isLoadingDetail: Boolean = false,
  val lastToggle: HomeworkDoneToggle? = null,
  val message: String? = null,
  val attachmentTransfers: Map<String, HomeworkAttachmentTransfer> = emptyMap(),
  val isSubmitting: Boolean = false,
  val submissionReceipt: HomeworkSubmissionReceipt? = null,
  val submissionError: String? = null,
)

private data class HomeworkSelection(
  val homework: Homework? = null,
  val detail: HomeworkDetail? = null,
  val isLoadingDetail: Boolean = false,
)

private data class HomeworkExtras(
  val isRefreshing: Boolean = false,
  val lastToggle: HomeworkDoneToggle? = null,
  val message: String? = null,
  val attachmentTransfers: Map<String, HomeworkAttachmentTransfer> = emptyMap(),
  val isSubmitting: Boolean = false,
  val submissionReceipt: HomeworkSubmissionReceipt? = null,
  val submissionError: String? = null,
)

@HiltViewModel
class HomeworkViewModel @Inject constructor(
  private val homeworkRepository: HomeworkRepository,
) : ViewModel() {
  private val selection = MutableStateFlow(HomeworkSelection())
  private val doneOverrides = MutableStateFlow<Map<String, Boolean>>(emptyMap())
  private val extras = MutableStateFlow(HomeworkExtras())
  private var toggleSequence = 0L
  private var detailJob: Job? = null

  val state = combine(
    // Una sovrascrittura che il registro ha gia' recepito non serve piu': se il docente poi cambia
    // idea, deve vincere lui e non un tocco di ieri.
    homeworkRepository.observeHomeworks().onEach { list -> doneOverrides.update { pruneDoneOverrides(list, it) } },
    selection,
    doneOverrides,
    extras,
  ) { homeworks, sel, overrides, ex ->
    val visible = applyDoneOverrides(homeworks, overrides)
    val selected = sel.homework?.let { chosen -> visible.firstOrNull { it.id == chosen.id } ?: chosen }
    val detail = sel.detail?.let { d ->
      overrides[d.homework.id]?.let { done -> d.copy(homework = d.homework.copy(done = done)) } ?: d
    }
    HomeworkUiState(
      homeworks = visible,
      isRefreshing = ex.isRefreshing,
      selectedHomework = selected,
      selectedDetail = detail,
      isLoadingDetail = sel.isLoadingDetail,
      lastToggle = ex.lastToggle,
      message = ex.message,
      attachmentTransfers = ex.attachmentTransfers,
      isSubmitting = ex.isSubmitting,
      submissionReceipt = ex.submissionReceipt,
      submissionError = ex.submissionError,
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeworkUiState())

  init {
    refresh(force = false, showIndicator = false)
  }

  fun refresh() = refresh(force = true, showIndicator = true)

  fun selectHomework(hw: Homework) {
    selection.value = HomeworkSelection(homework = hw, isLoadingDetail = true)
    extras.update { it.copy(submissionReceipt = null, submissionError = null) }
    detailJob?.cancel()
    detailJob = viewModelScope.launch {
      val result = homeworkRepository.getHomeworkDetail(hw.id)
      selection.update { current ->
        if (current.homework?.id != hw.id) current
        else current.copy(detail = result.getOrNull() ?: current.detail, isLoadingDetail = false)
      }
    }
  }

  fun dismiss() {
    detailJob?.cancel()
    selection.value = HomeworkSelection()
  }

  /**
   * «Fatto» / «Da fare» in un tocco. La riga cambia subito; se il registro rifiuta torna com'era e
   * lo si dice, invece di lasciare una spunta che non esiste.
   */
  fun toggleDone(homework: Homework) = setDone(homework.id, !homework.done, announce = true)

  /** Rimette com'era l'ultimo «Fatto» toccato. */
  fun undoLastToggle() {
    val toggle = extras.value.lastToggle ?: return
    extras.update { it.copy(lastToggle = null) }
    setDone(toggle.homeworkId, !toggle.done, announce = false)
  }

  /** Il banner sparisce da solo: [sequence] evita di chiudere quello di un tocco piu' recente. */
  fun dismissToggle(sequence: Long? = null) {
    extras.update { current ->
      if (sequence == null || current.lastToggle?.sequence == sequence) current.copy(lastToggle = null) else current
    }
  }

  fun clearMessage() {
    extras.update { it.copy(message = null) }
  }

  private fun setDone(homeworkId: String, done: Boolean, announce: Boolean) {
    doneOverrides.update { it + (homeworkId to done) }
    if (announce) {
      val toggle = HomeworkDoneToggle(homeworkId, done, ++toggleSequence)
      extras.update { it.copy(lastToggle = toggle, message = null) }
    }
    viewModelScope.launch {
      try {
        // La spunta e' locale (W4-A): il registro non viene toccato, ma il salvataggio puo' fallire.
        homeworkRepository.setHomeworkDone(homeworkId, done)
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        doneOverrides.update { it - homeworkId }
        extras.update {
          it.copy(
            lastToggle = null,
            message = error.message ?: "Non sono riuscito ad aggiornare il compito. Riprova.",
          )
        }
      }
    }
  }

  /**
   * Scarica (o ritrova in cache) un allegato e passa il percorso locale a [onReady], che lo apre nel
   * visore. Se non si scarica, [onFallback] decide fra browser e download in background.
   */
  fun openAttachment(
    attachment: RemoteAttachment,
    onReady: (String) -> Unit,
    onFallback: (RemoteAttachment) -> Unit,
  ) {
    val key = attachment.transferKey()
    if (extras.value.attachmentTransfers[key] == HomeworkAttachmentTransfer.Downloading) return
    setTransfer(key, HomeworkAttachmentTransfer.Downloading)
    viewModelScope.launch {
      homeworkRepository.resolveAttachmentLocalPath(attachment)
        .onSuccess { path ->
          setTransfer(key, HomeworkAttachmentTransfer.Ready)
          onReady(path)
        }
        .onFailure { error ->
          if (error is CancellationException) throw error
          setTransfer(key, HomeworkAttachmentTransfer.Failed)
          onFallback(attachment)
        }
    }
  }

  /** Il ripiego: il download di sistema, quando il file non si puo' aprire subito. */
  fun queueAttachmentDownload(attachment: RemoteAttachment) {
    viewModelScope.launch {
      homeworkRepository.queueAttachmentDownload(attachment)
        .onSuccess { extras.update { it.copy(message = "Download di «${attachment.name}» avviato.") } }
        .onFailure { error ->
          if (error is CancellationException) throw error
          extras.update { it.copy(message = error.message ?: "Allegato non disponibile.") }
        }
    }
  }

  fun submitHomework(homeworkId: String, text: String, attachments: List<AttachmentPayload>, submitUrl: String? = null) {
    if (extras.value.isSubmitting) return
    extras.update { it.copy(isSubmitting = true, submissionError = null, submissionReceipt = null) }
    viewModelScope.launch {
      try {
        homeworkRepository.submitHomework(
          HomeworkSubmission(
            homeworkId = homeworkId,
            text = text.trim().takeIf(String::isNotBlank),
            attachments = attachments,
            submitUrl = submitUrl,
          ),
        )
          .onSuccess { receipt -> extras.update { it.copy(submissionReceipt = receipt) } }
          .onFailure { error ->
            if (error is CancellationException) throw error
            extras.update { it.copy(submissionError = error.message ?: "Consegna non riuscita.") }
          }
      } finally {
        extras.update { it.copy(isSubmitting = false) }
      }
    }
  }

  fun reportSiteOpenFailure() {
    extras.update { it.copy(message = "Impossibile aprire ClasseViva.") }
  }

  fun reportSubmissionError(message: String) {
    extras.update { it.copy(submissionError = message) }
  }

  fun clearSubmission() {
    extras.update { it.copy(submissionReceipt = null, submissionError = null) }
  }

  private fun setTransfer(key: String, transfer: HomeworkAttachmentTransfer) {
    extras.update { it.copy(attachmentTransfers = it.attachmentTransfers + (key to transfer)) }
  }

  private fun refresh(force: Boolean, showIndicator: Boolean) = viewModelScope.launch {
    if (showIndicator) extras.update { it.copy(isRefreshing = true) }
    homeworkRepository.refreshHomeworks(force)
    extras.update { it.copy(isRefreshing = false) }
  }
}

private val DoneGreen = Color(0xFF34C759)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeworkRoute(
  initialHomeworkId: String? = null,
  onBack: (() -> Unit)? = null,
  onOpenHomework: ((String) -> Unit)? = null,
  /**
   * L'elemento mostrato nel pannello accanto, su uno schermo largo: la sua riga si accende e le
   * frecce spariscono, perche' toccare una riga li' sceglie cosa mostrare invece di aprire.
   */
  selectedId: String? = null,
  inPane: Boolean = false,
  viewModel: HomeworkViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()

  // Il rettangolo di cio' che si e' toccato: la finestra ci nasce sopra e ci ritorna.
  var homeworkOrigin by remember { mutableStateOf<Rect?>(null) }
  val today = rememberCurrentDate()
  var query by rememberSaveable { mutableStateOf("") }
  var filterId by rememberSaveable { mutableStateOf(HomeworkFilterTodo) }
  val subjectChips = remember(state.homeworks) { homeworkSubjectChips(state.homeworks) }
  // Una materia finita (tutto fatto) perde la sua pillola: il filtro torna su «Da fare».
  val effectiveFilter = if (filterId.startsWith(HomeworkFilterSubjectPrefix) && subjectChips.none { it.id == filterId }) {
    HomeworkFilterTodo
  } else {
    filterId
  }
  val visible = remember(state.homeworks, effectiveFilter, query) { filterHomework(state.homeworks, effectiveFilter, query) }
  val groups = remember(visible, today) { groupHomeworkByDue(visible, today) }
  val counts = remember(state.homeworks, today) { homeworkHeroCounts(state.homeworks, today) }
  val overdue = groups.firstOrNull { it.first == HomeworkBucket.Overdue }?.second.orEmpty()
  val pendingGroups = groups.filter { it.first != HomeworkBucket.Overdue }

  LaunchedEffect(initialHomeworkId, state.homeworks) {
    if (!initialHomeworkId.isNullOrBlank() && state.selectedHomework?.id != initialHomeworkId) {
      state.homeworks.firstOrNull { it.id == initialHomeworkId }?.let(viewModel::selectHomework)
    }
  }
  state.lastToggle?.let { toggle ->
    LaunchedEffect(toggle.sequence) {
      delay(4_000)
      viewModel.dismissToggle(toggle.sequence)
    }
  }

  PublishAriaPage(
    remember(counts, state.homeworks, today) {
      val nextUp = state.homeworks
        .filter { !it.done && homeworkDue(it.dueDate, today) != HomeworkDue.Overdue }
        .sortedBy { it.dueDate.ifBlank { "9999" } }
        .take(8)
      AriaPublishedPage(
        title = "Compiti",
        kind = "homework_list",
        lines = listOf(
          "Da fare: ${counts.active} (di cui ${counts.dueTomorrow} per domani)",
          "Fatti: ${counts.done} di ${counts.inTime}",
        ) + nextUp.map { hw ->
          "${hw.subject.asReadableSubject()} · ${hw.dueDate} · ${hw.description.take(160)}"
        },
        untrusted = true,
        suggestions = listOf("Cosa devo fare per domani?", "Organizzami la settimana"),
      )
    },
  )

  val openRow: (Homework) -> Unit = { item ->
    if (onOpenHomework != null) onOpenHomework(item.id) else viewModel.selectHomework(item)
  }

  FluidScreen(
    title = "Compiti",
    ambient = FeatureIdentity.Homework.ambient(),
    onBack = onBack,
    toolbar = {
      button("refresh", FluidIcons.Refresh, "Aggiorna", viewModel::refresh)
    },
    search = FluidSearchSpec(
      query = query,
      onQueryChange = { query = it },
      placement = FluidSearchPlacement.TopBar,
      // Nel pannello stretto la lente: il campo aperto lasciava un vuoto per il titolo agganciato.
      behavior = listPaneSearchBehavior(inPane, query),
      prompt = "Cerca compiti",
    ),
    isRefreshing = state.isRefreshing,
    onRefresh = viewModel::refresh,
    itemSpacing = 12.dp,
  ) {
    item(key = "homework:hero") {
      FeatureHero(
        identity = FeatureIdentity.Homework,
        eyebrow = "Compiti",
        value = counts.active.toString(),
        label = if (counts.active == 0) "tutto fatto" else "da fare",
        icon = FluidIcons.Checklist,
        trailing = {
          Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (counts.dueTomorrow > 0) VividBadge("${counts.dueTomorrow} PER DOMANI")
            if (counts.inTime > 0) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FluidGauge(
                  value = counts.done.toFloat(),
                  range = 0f..counts.inTime.toFloat(),
                  style = FluidGaugeStyle.Ring,
                  color = LocalContentColor.current,
                  size = 26.dp,
                )
                Text(
                  text = "${counts.done} di ${counts.inTime} fatti",
                  style = MaterialTheme.typography.labelMedium,
                  color = LocalContentColor.current,
                )
              }
            }
          }
        },
      )
    }
    if (state.homeworks.isNotEmpty()) {
      item(key = "homework:filter") {
        val filters = listOf(
          FluidFilter(HomeworkFilterTodo, "Da fare"),
          FluidFilter(HomeworkFilterAll, "Tutti"),
        ) + subjectChips.map { FluidFilter(it.id, it.label, icon = subjectIcon(it.subject)) }
        FluidFilterChips(
          filters = filters,
          selection = FluidFilterSelection(setOf(effectiveFilter)),
          onChange = { selection -> selection.selected.firstOrNull()?.let { filterId = it } },
          mode = FluidFilterMode.Single,
          modifier = Modifier.fillMaxWidth(),
          label = "Filtra compiti",
        )
      }
    }
    state.lastToggle?.let { toggle ->
      item(key = "homework:toggle") {
        FluidInlineMessage(
          message = if (toggle.done) "Segnato come fatto." else "Rimesso tra i compiti da fare.",
          tone = FluidTone.Success,
          onDismiss = { viewModel.dismissToggle(toggle.sequence) },
          onClick = viewModel::undoLastToggle,
          action = "Annulla",
        )
      }
    }
    state.message?.let { message ->
      item(key = "homework:message") {
        FluidInlineMessage(message = message, tone = FluidTone.Warning, onDismiss = viewModel::clearMessage)
      }
    }
    when {
      state.homeworks.isEmpty() && state.isRefreshing -> item { FluidLoadingBlock() }
      state.homeworks.isEmpty() -> item {
        FluidEmptyState(title = "Nessun compito", detail = "Non ci sono compiti assegnati al momento.")
      }
      visible.isEmpty() -> item {
        if (effectiveFilter == HomeworkFilterTodo && query.isBlank()) {
          FluidEmptyState("Niente da fare", "Hai svolto tutto quello che era assegnato.")
        } else {
          FluidEmptyState("Nessun compito corrispondente", "Prova con una materia o un docente.")
        }
      }
      else -> {
        pendingGroups.forEach { (bucket, items) ->
          item(key = "homework:header:${bucket.name}") { FluidSectionHeader(bucket.title) }
          fluidGlassGroups(items, key = "homework:group:${bucket.name}") { item ->
            HomeworkListRow(
              item = item,
              today = today,
              selected = inPane && item.id == selectedId,
              inPane = inPane,
              onOrigin = { homeworkOrigin = it },
              onClick = { openRow(item) },
              onToggle = { viewModel.toggleDone(item) },
            )
          }
        }
        if (overdue.isNotEmpty()) {
          item(key = "homework:overdue") {
            FluidDisclosureGroup(
              title = "Scaduti (${overdue.size})",
              state = rememberFluidDisclosureState(initiallyExpanded = false),
            ) {
              FluidListGroup {
                overdue.forEachIndexed { index, item ->
                  if (index > 0) FluidListDivider()
                  HomeworkListRow(
                    item = item,
                    today = today,
                    selected = inPane && item.id == selectedId,
                    inPane = inPane,
                    onOrigin = { homeworkOrigin = it },
                    onClick = { openRow(item) },
                    onToggle = { viewModel.toggleDone(item) },
                  )
                }
              }
            }
          }
        }
      }
    }
    item(key = "homework:aria") { AskAriaButton() }
  }

  FluidGlassModalPortal(
    item = if (onOpenHomework == null) state.selectedHomework else null,
    onDismissRequest = viewModel::dismiss,
    origin = { homeworkOrigin },
    paneTitle = "Dettaglio compito",
  ) { hw ->
    Box {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Text(text = hw.subject.asReadableSubject(), style = MaterialTheme.typography.headlineSmall)
        HomeworkDetailBody(
          homework = hw,
          detail = state.selectedDetail?.takeIf { it.homework.id == hw.id },
          state = state,
          viewModel = viewModel,
          showDescription = true,
        )
      }
    }
  }
}

@Composable
private fun HomeworkListRow(
  item: Homework,
  today: LocalDate,
  selected: Boolean,
  inPane: Boolean,
  onOrigin: (Rect?) -> Unit,
  onClick: () -> Unit,
  onToggle: () -> Unit,
) {
  var rowBounds by remember { mutableStateOf<Rect?>(null) }
  val swipeState = rememberFluidSwipeState()
  val scheme = MaterialTheme.colorScheme
  val palette = subjectPalette()
  val key = item.subjectKey()
  val swatch = key?.let(palette::baseForKey) ?: scheme.outline
  // Destra = «Fatto» (o «Da fare» su uno gia' fatto): il gesto c'e' anche fra le azioni di
  // accessibilita' della riga, non solo sotto il dito.
  val swipe = FluidSwipeAction(
    label = if (item.done) "Da fare" else "Fatto",
    icon = if (item.done) FluidIcons.Undo else FluidIcons.Check,
    color = if (item.done) scheme.secondary else DoneGreen,
    onAction = onToggle,
  )
  FluidListRow(
    modifier = Modifier
      .fluidExpandOrigin { rowBounds = it }
      .fluidSwipeActions(state = swipeState, startAction = swipe),
    // Il testo e' il titolo e la materia sta sotto: e' il testo che cambia, ed e' li' che le parole
    // nuove si evidenziano.
    title = item.highlightedDescription(),
    subtitle = item.homeworkSubtitle(),
    meta = item.homeworkListMeta(today),
    tone = homeworkDue(item.dueDate, today).tone(),
    titleMaxLines = 3,
    leading = { SubjectSwatchDot(color = swatch, size = 12.dp) },
    leadingTile = false,
    onClick = {
      onOrigin(rowBounds)
      onClick()
    },
    selected = selected,
    disclosure = !inPane,
    labels = { HomeworkLabels(item, today) },
  )
}

@Composable
fun HomeworkDetailRoute(
  homeworkId: String,
  onBack: (() -> Unit)?,
  modifier: Modifier = Modifier,
  viewModel: HomeworkViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val homework = remember(state.homeworks, homeworkId) {
    state.homeworks.firstOrNull { it.id == homeworkId }
  }

  LaunchedEffect(homeworkId, homework?.id) {
    if (homework != null && state.selectedHomework?.id != homeworkId) viewModel.selectHomework(homework)
  }
  DisposableEffect(viewModel, homeworkId) {
    onDispose { viewModel.dismiss() }
  }

  if (homework == null) {
    val pane = LocalDetailPaneClose.current
    FluidScreen(
      title = "Dettaglio compito",
      ambient = FeatureIdentity.Homework.ambient(),
      modifier = modifier,
      onBack = onBack,
      toolbar = { paneClose(pane) },
    ) {
      item(key = "homework-detail-missing") {
        FluidEmptyState(
          title = "Compito non disponibile",
          detail = "Il compito potrebbe essere stato rimosso o non ancora sincronizzato.",
        )
      }
    }
    return
  }

  val detail = state.selectedDetail?.takeIf { it.homework.id == homeworkId }
  val today = rememberCurrentDate()
  PublishAriaPage(
    remember(homework, detail) {
      val body = detail?.fullText?.takeIf(String::isNotBlank) ?: homework.description
      AriaPublishedPage(
        title = homework.subject.ifBlank { "Dettaglio compito" },
        kind = "homework_detail",
        address = "classevivaexpressive://open/homework?homeworkId=${Uri.encode(homework.id)}",
        lines = listOfNotNull(
          homework.dueDate.takeIf(String::isNotBlank)?.let { "Scadenza: $it" },
          if (homework.done) "Stato: fatto" else "Stato: da fare",
          (detail?.teacher ?: homework.teacher)?.takeIf(String::isNotBlank)?.let { "Docente: $it" },
          homework.attachments.takeIf { it.isNotEmpty() }?.let { list -> "Allegati: ${list.joinToString { it.name }}" },
          body.takeIf(String::isNotBlank)?.take(1200),
        ),
        untrusted = true,
        suggestions = listOf("Spiegami questo compito", "Fammi un piano per farlo"),
      )
    },
  )
  DetailScreen(
    ambient = FeatureIdentity.Homework.ambient(),
    title = "Dettaglio compito",
    modifier = modifier,
    onBack = onBack,
    hero = {
      FluidListRow(
        title = homework.highlightedDescription(),
        subtitle = homework.homeworkSubtitle(),
        // Le date stanno una volta sola, sotto, per esteso.
        meta = null,
        tone = homeworkDue(homework.dueDate, today).tone(),
        labels = { HomeworkLabels(homework, today) },
        animatePress = false,
      )
    },
    secondary = {
      HomeworkDetailBody(
        homework = homework,
        detail = detail,
        state = state,
        viewModel = viewModel,
        // La testata mostra gia' la consegna come titolo.
        showDescription = false,
      )
    },
  )
}

/**
 * Il corpo del dettaglio, uguale nella pagina e nel pannello: «Fatto», testo, date, allegati che si
 * aprono nel visore, consegna quando c'è dove mandarla (altrimenti ClasseViva), Aria.
 */
@Composable
private fun HomeworkDetailBody(
  homework: Homework,
  detail: HomeworkDetail?,
  state: HomeworkUiState,
  viewModel: HomeworkViewModel,
  showDescription: Boolean,
) {
  val context = LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  val schoolFileViewer = LocalSchoolFileViewer.current
  var showSubmit by rememberSaveable(homework.id) { mutableStateOf(false) }
  var submitOrigin by remember { mutableStateOf<Rect?>(null) }

  FluidButton(
    text = if (homework.done) "Segna come da fare" else "Segna come fatto",
    onClick = { viewModel.toggleDone(homework) },
    style = if (homework.done) FluidButtonStyle.Tinted else FluidButtonStyle.Filled,
    fillWidth = true,
    leading = { FluidIcon(if (homework.done) FluidIcons.Undo else FluidIcons.Check, contentDescription = null) },
  )
  if (state.isLoadingDetail) FluidIndeterminateBar(Modifier.fillMaxWidth())
  val timeline = remember(homework) { homework.changeTimeline() }
  if (timeline.isNotEmpty()) {
    ChangeTimeline(entries = timeline, detectedAtLabel = ::homeworkDetectedAtLabel)
  }
  val body = detail?.fullText?.takeIf(String::isNotBlank) ?: homework.description
  if (showDescription || body.trim() != homework.description.trim()) {
    Text(text = body, style = MaterialTheme.typography.bodyLarge)
  }
  val facts = listOfNotNull(
    (detail?.assignedDate ?: homework.assignedDate)?.let { "Assegnato: ${it.homeworkCreatedAtLabel()}" },
    homework.dueDate.takeIf(String::isNotBlank)?.let { "Scadenza: ${it.homeworkDueLabel()}" },
    (detail?.teacher ?: homework.teacher)?.takeIf(String::isNotBlank)?.let { "Docente: $it" },
  )
  if (facts.isNotEmpty()) {
    Text(
      text = facts.joinToString("\n"),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
  homework.notes?.takeIf(String::isNotBlank)?.let {
    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }

  if (homework.attachments.isNotEmpty()) {
    FluidSectionHeader("Allegati")
    homework.attachments.forEach { attachment ->
      val transfer = state.attachmentTransfers[attachment.transferKey()]
      val open: () -> Unit = {
        if (attachment.isExternalLink()) {
          allowLeaving()
          context.openUrl(attachment.url.orEmpty())
        } else {
          viewModel.openAttachment(
            attachment = attachment,
            onReady = { path ->
              context.openLocalFile(
                path = path,
                name = attachment.name,
                mimeType = attachment.mimeType,
                fileViewer = schoolFileViewer,
                identity = "homework:${homework.id}:${attachment.transferKey()}",
                onExternalLaunch = allowLeaving,
              )
            },
            onFallback = { failed ->
              val link = failed.url
              if (!link.isNullOrBlank() && !failed.portalOnly) {
                allowLeaving()
                context.openUrl(link)
              } else {
                viewModel.queueAttachmentDownload(failed)
              }
            },
          )
        }
      }
      if (attachment.isExternalLink()) {
        FluidFileChip(name = attachment.name, onClick = open, mimeType = "text/uri-list")
      } else {
        FluidFileTile(
          name = attachment.name,
          onClick = open,
          mimeType = attachment.mimeType ?: guessMimeType(attachment.name),
          status = when (transfer) {
            HomeworkAttachmentTransfer.Downloading -> FluidFileStatus.Transferring()
            HomeworkAttachmentTransfer.Ready -> FluidFileStatus.Ready
            HomeworkAttachmentTransfer.Failed -> FluidFileStatus.Failed
            null -> FluidFileStatus.Remote
          },
          onRetry = if (transfer == HomeworkAttachmentTransfer.Failed) open else null,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
  }
  state.message?.let { message ->
    FluidInlineMessage(message = message, tone = FluidTone.Info, onDismiss = viewModel::clearMessage)
  }

  when (detail.submitMode()) {
    HomeworkSubmitMode.InApp -> FluidButton(
      text = "Consegna",
      onClick = {
        viewModel.clearSubmission()
        showSubmit = true
      },
      modifier = Modifier.fluidExpandOrigin { submitOrigin = it },
      style = FluidButtonStyle.Filled,
      fillWidth = true,
      leading = { FluidIcon(FluidIcons.Send, contentDescription = null) },
    )
    HomeworkSubmitMode.Portal -> {
      FluidButton(
        text = "Apri ClasseViva",
        onClick = {
          val link = detail?.portalSubmitUrl()
          if (link != null) {
            allowLeaving()
            context.openUrl(link)
          } else if (!context.openClassevivaSite(allowLeaving)) {
            viewModel.reportSiteOpenFailure()
          }
        },
        style = FluidButtonStyle.Tinted,
        fillWidth = true,
        leading = { FluidIcon(FluidIcons.OpenInNew, contentDescription = null) },
      )
      Text(
        text = "Se il docente chiede una consegna, si fa sul sito.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    HomeworkSubmitMode.None -> Unit
  }
  AskAriaButton()

  FluidGlassModalPortal(
    item = homework.takeIf { showSubmit },
    onDismissRequest = {
      showSubmit = false
      viewModel.clearSubmission()
    },
    origin = { submitOrigin },
    paneTitle = "Consegna compito",
  ) { hw ->
    HomeworkSubmitSheet(
      homework = hw,
      state = state,
      onSubmit = { text, attachments -> viewModel.submitHomework(hw.id, text, attachments, detail?.submitUrl) },
      onError = viewModel::reportSubmissionError,
      onClose = {
        showSubmit = false
        viewModel.clearSubmission()
      },
    )
  }
}

/** Un allegato scelto per la consegna, gia' letto e codificato. */
private data class PickedAttachment(val payload: AttachmentPayload, val sizeBytes: Long?)

private sealed interface PickResult {
  data class Picked(val attachment: PickedAttachment) : PickResult
  data object TooLarge : PickResult
  data object Unreadable : PickResult
}

private fun Context.readPickedAttachment(uri: Uri): PickResult {
  var name = "allegato"
  var size: Long? = null
  runCatching {
    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) {
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (nameIndex >= 0) cursor.getString(nameIndex)?.takeIf(String::isNotBlank)?.let { name = it }
        if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
      }
    }
  }
  if (submissionAttachmentTooLarge(size)) return PickResult.TooLarge
  val bytes = runCatching {
    contentResolver.openInputStream(uri)?.use { stream ->
      // Letto a pezzi con un tetto: un fornitore che non dichiara la dimensione non deve poter
      // riempire la memoria.
      val buffer = java.io.ByteArrayOutputStream()
      val chunk = ByteArray(64 * 1024)
      var total = 0L
      while (true) {
        val read = stream.read(chunk)
        if (read < 0) break
        total += read
        if (total > HomeworkSubmissionMaxBytes) return PickResult.TooLarge
        buffer.write(chunk, 0, read)
      }
      buffer.toByteArray()
    }
  }.getOrNull() ?: return PickResult.Unreadable
  val mime = runCatching { contentResolver.getType(uri) }.getOrNull() ?: guessMimeType(name)
  return PickResult.Picked(
    PickedAttachment(
      payload = AttachmentPayload(fileName = name, mimeType = mime, base64Content = Base64.getEncoder().encodeToString(bytes)),
      sizeBytes = bytes.size.toLong(),
    ),
  )
}

@Composable
private fun HomeworkSubmitSheet(
  homework: Homework,
  state: HomeworkUiState,
  onSubmit: (String, List<AttachmentPayload>) -> Unit,
  onError: (String) -> Unit,
  onClose: () -> Unit,
) {
  val context = LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  val scope = rememberCoroutineScope()
  var text by rememberSaveable(homework.id) { mutableStateOf("") }
  var picked by remember(homework.id) { mutableStateOf<PickedAttachment?>(null) }
  var reading by remember { mutableStateOf(false) }
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
    if (uri == null) return@rememberLauncherForActivityResult
    reading = true
    scope.launch {
      val result = withContext(Dispatchers.IO) { context.readPickedAttachment(uri) }
      reading = false
      when (result) {
        is PickResult.Picked -> picked = result.attachment
        PickResult.TooLarge -> onError("L'allegato supera i 5 MB: scegline uno più leggero.")
        PickResult.Unreadable -> onError("Non riesco a leggere il file scelto.")
      }
    }
  }
  val receipt = state.submissionReceipt

  FluidSheetScaffold(
    title = if (receipt != null) "Compito consegnato" else "Consegna compito",
    message = homework.subject.asReadableSubject().takeIf(String::isNotBlank),
    tone = if (receipt != null) FluidTone.Success else FluidTone.Primary,
    actions = {
      if (receipt != null) {
        FluidButton(text = "Fatto", onClick = onClose, style = FluidButtonStyle.Filled, fillWidth = true)
      } else {
        FluidButton(
          text = if (state.isSubmitting) "Consegna in corso…" else "Consegna",
          onClick = { onSubmit(text, listOfNotNull(picked?.payload)) },
          style = FluidButtonStyle.Filled,
          enabled = !state.isSubmitting && !reading && (text.isNotBlank() || picked != null),
          loading = state.isSubmitting,
          fillWidth = true,
          leading = { FluidIcon(FluidIcons.Send, contentDescription = null) },
        )
        FluidButton(text = "Annulla", onClick = onClose, style = FluidButtonStyle.Plain, fillWidth = true)
      }
    },
  ) {
    if (receipt != null) {
      Text(
        text = listOfNotNull(
          "Stato: ${receipt.state}",
          receipt.submittedAt?.let { "Inviato: ${it.homeworkCreatedAtLabel()}" },
          receipt.remoteReference?.let { "Riferimento: $it" },
          receipt.message,
        ).joinToString("\n"),
        style = MaterialTheme.typography.bodyMedium,
      )
    } else {
      FluidTextField(
        value = text,
        onValueChange = { text = it },
        label = "Testo della consegna",
        placeholder = "Scrivi qui la risposta o una nota per il docente",
        singleLine = false,
        minLines = 3,
        maxLines = 8,
        modifier = Modifier.fillMaxWidth(),
      )
      val attachment = picked
      if (attachment != null) {
        FluidFileTile(
          name = attachment.payload.fileName,
          onClick = {},
          mimeType = attachment.payload.mimeType,
          sizeBytes = attachment.sizeBytes,
          onRemove = { picked = null },
          modifier = Modifier.fillMaxWidth(),
        )
      } else {
        FluidButton(
          text = if (reading) "Lettura file…" else "Allega un file (max 5 MB)",
          onClick = {
            allowLeaving()
            picker.launch(arrayOf("*/*"))
          },
          style = FluidButtonStyle.Tinted,
          enabled = !reading && !state.isSubmitting,
          loading = reading,
          fillWidth = true,
          leading = { FluidIcon(FluidIcons.AttachFile, contentDescription = null) },
        )
      }
      state.submissionError?.let { FluidInlineMessage(message = it, tone = FluidTone.Danger) }
    }
  }
}

// ─────────────────────────────────────────────────────────────────────────────
// Testi e date dei compiti
// ─────────────────────────────────────────────────────────────────────────────

private val homeworkCreatedAtFormatter: DateTimeFormatter =
  DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ITALIAN)

/**
 * La riga sotto il compito, nella lista: l'ultima modifica e, fuori dalle fasce "Oggi" e "Domani"
 * che lo dicono gia', il giorno di consegna. «Assegnato» sta nel dettaglio: nella lista era la data
 * meno utile e la piu' lunga.
 */
private fun Homework.homeworkListMeta(today: LocalDate): String? = buildList {
  changeTimeline().firstOrNull()?.let { add(changeMetaLabel(it, ::homeworkDetectedAtLabel)) }
  when (homeworkBucket(dueDate, today)) {
    HomeworkBucket.ThisWeek, HomeworkBucket.Later, HomeworkBucket.Overdue ->
      dueDate.takeIf(String::isNotBlank)?.let { add("Consegna ${it.homeworkDueLabel()}") }
    HomeworkBucket.Today, HomeworkBucket.Tomorrow -> Unit
  }
}.joinToString(" · ").ifBlank { null }

/** La materia e il docente, sotto il testo del compito. */
private fun Homework.homeworkSubtitle(): String =
  listOfNotNull(subject.takeIf(String::isNotBlank)?.asReadableSubject(), teacher?.takeIf(String::isNotBlank))
    .joinToString(" · ")

/** Il testo del compito, con evidenziate le parole cambiate dall'ultima versione. */
@Composable
private fun Homework.highlightedDescription(): AnnotatedString {
  val highlight = changeHighlight()
  return remember(this, highlight) {
    latestTitleDiff(description, history)
      ?.let { annotatedChange(it, highlight, showRemoved = false) }
      ?: AnnotatedString(description)
  }
}

/** Le modifiche di questo compito, dalla piu' recente. */
private fun Homework.changeTimeline(): List<ChangeEntry> = agendaChangeTimeline(toAgendaVersion(), history)

@Composable
private fun HomeworkLabels(homework: Homework, today: LocalDate) {
  val due = homeworkDue(homework.dueDate, today)
  // Svolto vale piu' della scadenza: un compito fatto non e' piu' "per domani".
  if (homework.done) {
    FluidStatusBadge("SVOLTO", tone = FluidTone.Success)
  } else {
    FluidStatusBadge(due.badgeLabel(homework.dueDate, today), tone = due.tone())
  }
}

private fun homeworkDetectedAtLabel(millis: Long): String =
  Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime().format(homeworkCreatedAtFormatter)

/** La scadenza, scritta come le altre date della riga. */
internal fun String.homeworkDueLabel(): String =
  runCatching { LocalDate.parse(take(10)).format(homeworkDueFormatter) }.getOrDefault(this)

private val homeworkDueFormatter: DateTimeFormatter =
  DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ITALIAN)

private fun String.homeworkCreatedAtLabel(): String {
  val value = trim().takeIf { it.isNotBlank() } ?: return this
  return runCatching {
    OffsetDateTime.parse(value).toLocalDateTime().format(homeworkCreatedAtFormatter)
  }.recoverCatching {
    LocalDateTime.parse(value).format(homeworkCreatedAtFormatter)
  }.recoverCatching {
    LocalDate.parse(value.take(10)).format(homeworkDueFormatter)
  }.getOrDefault(value)
}
