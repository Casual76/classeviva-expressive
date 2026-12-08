package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.designsystem.theme.gradeDateLabel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ChangeTimeline
import dev.antigravity.classevivaexpressive.core.designsystem.theme.annotatedChange
import dev.antigravity.classevivaexpressive.core.designsystem.theme.asReadableSubject
import dev.antigravity.classevivaexpressive.core.designsystem.theme.changeHighlight
import dev.antigravity.classevivaexpressive.core.designsystem.theme.changeMetaLabel
import dev.antigravity.classevivaexpressive.core.domain.change.ChangeEntry
import dev.antigravity.classevivaexpressive.core.domain.change.agendaChangeTimeline
import dev.antigravity.classevivaexpressive.core.domain.change.latestTitleDiff
import dev.antigravity.classevivaexpressive.core.domain.change.toAgendaVersion
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import dev.antigravity.classevivaexpressive.core.designsystem.theme.AriaPublishedPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureHero
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PublishAriaPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalFluidConfirmationState
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalSchoolFileViewer
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SchoolFileViewerOpener
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SchoolViewerFile
import dev.antigravity.classevivaexpressive.core.designsystem.theme.VividBadge
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.fluidengine.ui.fluid.fluidGlassGroups
import dev.antigravity.fluidengine.ui.fluid.FluidSheetScaffold
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentAsset
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityStatus
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentKind
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkDetail
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkRepository
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialAsset
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingBooking
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingSlot
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingTeacher
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolbookCourse
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreComparison
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreSnapshot
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidContainerScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidIndeterminateBar
import dev.antigravity.fluidengine.ui.fluid.FluidLoadingBlock
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.FluidCheckbox
import dev.antigravity.fluidengine.ui.fluid.FluidGlassBadge
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidSelect
import dev.antigravity.fluidengine.ui.fluid.FluidSelectOption
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationPreset
import dev.antigravity.fluidengine.ui.fluid.FluidFullScreenConfirmation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.fluidSweepOrigin
import dev.antigravity.fluidengine.ui.fluid.rememberFluidConfirmationState
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.FluidDropletActionButton
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Checklist
import dev.antigravity.fluidengine.ui.fluid.icons.Download
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.Group
import dev.antigravity.fluidengine.ui.fluid.icons.Insights
import dev.antigravity.fluidengine.ui.fluid.icons.Link
import dev.antigravity.fluidengine.ui.fluid.icons.MenuBook
import dev.antigravity.fluidengine.ui.fluid.FluidDetailPlaceholder
import dev.antigravity.fluidengine.ui.fluid.icons.OpenInNew
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.fluidExpandOrigin
import dev.antigravity.fluidengine.ui.fluid.rememberCurrentDate
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidLoading
import dev.antigravity.fluidengine.ui.theme.FluidMetricTile
import dev.antigravity.fluidengine.ui.fluid.FluidGlassTabs
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone

// ─────────────────────────────────────────────────────────────────────────────
// MATERIALS
// ─────────────────────────────────────────────────────────────────────────────

data class MaterialsUiState(
  val items: List<MaterialItem> = emptyList(),
  val initialLoading: Boolean = true,
  val refreshing: Boolean = false,
  val refreshError: String? = null,
  val isStale: Boolean = false,
)

/**
 * Il tono di un materiale dice cosa succede toccandolo, non "e' un materiale".
 *
 * Era `Info` fisso su ogni riga: un colore che non distingue niente e' decorazione, e in una lista
 * raggruppata e' rumore che compete con i toni che invece qualcosa la dicono.
 */
internal fun MaterialItem.materialTone(): FluidTone = when {
  capabilityState.status == CapabilityStatus.UNAVAILABLE -> FluidTone.Warning
  isLinkMaterial() -> FluidTone.Info
  else -> FluidTone.Neutral
}

internal fun MaterialItem.materialBadgeLabel(): String = when {
  capabilityState.status == CapabilityStatus.UNAVAILABLE -> "NON DISPONIBILE"
  isLinkMaterial() -> "LINK"
  else -> "FILE"
}

/** Quanto manca alla consegna di un compito. */
internal enum class HomeworkDue { Overdue, Today, Tomorrow, Soon, Later, Unknown }

internal fun homeworkDue(dueDate: String?, today: LocalDate): HomeworkDue {
  val due = dueDate?.takeIf(String::isNotBlank)
    ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    ?: return HomeworkDue.Unknown
  val days = java.time.temporal.ChronoUnit.DAYS.between(today, due)
  return when {
    days < 0L -> HomeworkDue.Overdue
    days == 0L -> HomeworkDue.Today
    days == 1L -> HomeworkDue.Tomorrow
    days <= 7L -> HomeworkDue.Soon
    else -> HomeworkDue.Later
  }
}

/**
 * Un compito scaduto non e' piu' un'urgenza, e' storia: il giallo va a quello che si puo' ancora
 * fare in tempo. Prima erano tutti `Warning`, cioe' nessuno lo era davvero.
 */
internal fun HomeworkDue.tone(): FluidTone = when (this) {
  HomeworkDue.Today, HomeworkDue.Tomorrow -> FluidTone.Warning
  HomeworkDue.Soon -> FluidTone.Info
  HomeworkDue.Overdue, HomeworkDue.Later, HomeworkDue.Unknown -> FluidTone.Neutral
}

internal fun HomeworkDue.badgeLabel(dueDate: String?, today: LocalDate): String = when (this) {
  HomeworkDue.Overdue -> "SCADUTO"
  HomeworkDue.Today -> "OGGI"
  HomeworkDue.Tomorrow -> "DOMANI"
  HomeworkDue.Soon -> {
    val due = dueDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val days = due?.let { java.time.temporal.ChronoUnit.DAYS.between(today, it) }
    if (days != null) "FRA $days GG" else "COMPITO"
  }
  HomeworkDue.Later, HomeworkDue.Unknown -> "COMPITO"
}

/**
 * Una pagella e' un esito, un documento e' un documento: e' l'unica distinzione che c'e'.
 *
 * Niente ramo sulla capability, a differenza dei materiali: `DocumentItem.capabilityState` ha come
 * default `UNAVAILABLE` e il parser non lo valorizza mai, quindi guardarlo qui marcherebbe come
 * "non disponibile" ogni singolo documento. Per i materiali invece lo stato e' un parametro
 * obbligatorio del modello, quindi li' vuol dire davvero qualcosa.
 */
internal fun DocumentItem.documentTone(): FluidTone =
  if (kind == DocumentKind.SCHOOL_REPORT) FluidTone.Success else FluidTone.Neutral

internal fun DocumentItem.documentBadgeLabel(): String =
  if (kind == DocumentKind.SCHOOL_REPORT) "PAGELLA" else "DOCUMENTO"

private fun matchesSearch(query: String, vararg fields: String?): Boolean =
  query.isBlank() || fields.any { it?.contains(query.trim(), ignoreCase = true) == true }

private fun MaterialItem.matchesSearch(query: String): Boolean =
  matchesSearch(query, title, teacherName, folderName)

internal fun MaterialItem.isLinkMaterial(): Boolean = objectType.equals("link", ignoreCase = true)

private data class MaterialsUiExtras(
  val initialLoading: Boolean = true,
  val refreshing: Boolean = false,
  val refreshError: String? = null,
)

@HiltViewModel
class MaterialsViewModel @Inject constructor(
  private val materialsRepository: MaterialsRepository,
) : ViewModel() {
  private val extras = MutableStateFlow(MaterialsUiExtras())
  private var assetRequestJob: Job? = null
  private var assetRequestGeneration: Long = 0L

  val state = combine(
    materialsRepository.observeMaterials(),
    materialsRepository.observeMaterialsRefreshMetadata(),
    extras,
  ) { items, metadata, local ->
    MaterialsUiState(
      items = items,
      initialLoading = local.initialLoading,
      refreshing = local.refreshing,
      refreshError = local.refreshError ?: metadata.refreshError,
      isStale = metadata.isStale || ((local.refreshError ?: metadata.refreshError) != null && items.isNotEmpty()),
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MaterialsUiState())

  init {
    refresh(force = false, showIndicator = false)
  }

  fun refresh() {
    refresh(force = true, showIndicator = true)
  }

  private fun refresh(force: Boolean, showIndicator: Boolean) {
    viewModelScope.launch {
      if (showIndicator) {
        extras.update { it.copy(refreshing = true, refreshError = null) }
      }
      materialsRepository.refreshMaterials(force = force)
        .onFailure { error -> extras.update { it.copy(refreshError = error.message ?: "Aggiornamento didattica non riuscito") } }
      extras.update { it.copy(initialLoading = false, refreshing = false) }
    }
  }

  fun cancelPendingAssetOpen() {
    ++assetRequestGeneration
    assetRequestJob?.cancel()
    assetRequestJob = null
  }

  fun openAsset(
    item: MaterialItem,
    onAsset: (MaterialAsset) -> Unit,
    onError: (String) -> Unit,
  ) {
    val generation = ++assetRequestGeneration
    assetRequestJob?.cancel()
    assetRequestJob = viewModelScope.launch {
      materialsRepository.openAsset(item)
        .onSuccess { asset ->
          if (generation == assetRequestGeneration) onAsset(asset)
        }
        .onFailure { error ->
          if (error is CancellationException) throw error
          if (generation == assetRequestGeneration) onError(error.message ?: "Errore")
        }
    }
  }

  fun queueDownload(
    item: MaterialItem,
    onSuccess: (MaterialAsset) -> Unit,
    onError: (String) -> Unit,
  ) {
    val generation = ++assetRequestGeneration
    assetRequestJob?.cancel()
    assetRequestJob = viewModelScope.launch {
      materialsRepository.queueDownload(item)
        .onSuccess { asset ->
          if (generation == assetRequestGeneration) onSuccess(asset)
        }
        .onFailure { error ->
          if (error is CancellationException) throw error
          if (generation == assetRequestGeneration) onError(error.message ?: "Download non riuscito")
        }
    }
  }
}

data class MeetingsUiState(
  val teachers: List<MeetingTeacher> = emptyList(),
  val slots: List<MeetingSlot> = emptyList(),
  val bookings: List<MeetingBooking> = emptyList(),
  val isRefreshing: Boolean = false,
  val selectedBooking: MeetingBooking? = null,
  val selectedSlot: MeetingSlot? = null,
  val lastMessage: String? = null,
  val isBooking: Boolean = false,
  val bookingError: String? = null,
)

private data class MeetingsUiExtras(
  val isRefreshing: Boolean = false,
  val selectedBooking: MeetingBooking? = null,
  val selectedSlot: MeetingSlot? = null,
  val lastMessage: String? = null,
  val isBooking: Boolean = false,
  val bookingError: String? = null,
)

@HiltViewModel
class MeetingsViewModel @Inject constructor(
  private val meetingsRepository: MeetingsRepository,
) : ViewModel() {
  private val extras = MutableStateFlow(MeetingsUiExtras())

  val state = combine(
    meetingsRepository.observeMeetingTeachers(),
    meetingsRepository.observeMeetingSlots(),
    meetingsRepository.observeMeetingBookings(),
    extras,
  ) { teachers, slots, bookings, ex ->
    MeetingsUiState(
      teachers = teachers,
      slots = slots,
      bookings = bookings,
      isRefreshing = ex.isRefreshing,
      selectedBooking = ex.selectedBooking,
      selectedSlot = ex.selectedSlot,
      lastMessage = ex.lastMessage,
      isBooking = ex.isBooking,
      bookingError = ex.bookingError,
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MeetingsUiState())

  init {
    refresh(force = false, showIndicator = false)
  }

  fun refresh() = refresh(force = true, showIndicator = true)

  fun selectBooking(booking: MeetingBooking) {
    extras.update { it.copy(selectedBooking = booking, selectedSlot = null, lastMessage = null) }
  }

  fun selectSlot(slot: MeetingSlot) {
    extras.update { it.copy(selectedSlot = slot, selectedBooking = null, lastMessage = null, bookingError = null) }
  }

  fun dismissSelection() {
    extras.update { it.copy(selectedBooking = null, selectedSlot = null, bookingError = null) }
  }

  fun clearMessage() {
    extras.update { it.copy(lastMessage = null) }
  }

  fun portalUrl(): String = meetingsRepository.getPortalMeetingsUrl()

  fun bookSelectedSlot() = bookSelectedSlot(onBooked = {})

  internal fun bookSelectedSlot(onBooked: (MeetingBooking) -> Unit) {
    val slot = extras.value.selectedSlot ?: return
    if (extras.value.isBooking) return
    extras.update { it.copy(isBooking = true, bookingError = null, lastMessage = null) }
    viewModelScope.launch {
      try {
        meetingsRepository.bookMeeting(slot)
          .onSuccess { booking ->
            extras.update {
              if (it.selectedSlot == slot) {
                it.copy(selectedSlot = null, selectedBooking = booking, lastMessage = "Colloquio prenotato.")
              } else {
                it.copy(lastMessage = "Colloquio prenotato.")
              }
            }
            onBooked(booking)
          }
          .onFailure { error ->
            if (error is CancellationException) throw error
            val message = error.message ?: "Prenotazione colloquio non riuscita."
            extras.update { current ->
              current.copy(
                lastMessage = message,
                bookingError = message.takeIf { current.selectedSlot == slot },
              )
            }
          }
      } finally {
        extras.update { it.copy(isBooking = false) }
      }
    }
  }

  fun cancelSelectedBooking() {
    val booking = state.value.selectedBooking ?: return
    viewModelScope.launch {
      meetingsRepository.cancelMeeting(booking)
        .onSuccess {
          extras.update {
            it.copy(
              selectedBooking = null,
              lastMessage = "Prenotazione annullata.",
            )
          }
        }
        .onFailure { error ->
          extras.update { it.copy(lastMessage = error.message ?: "Annullamento colloquio non riuscito.") }
        }
    }
  }

  fun joinSelectedBooking(onUrl: (String) -> Unit) {
    val booking = state.value.selectedBooking ?: return
    viewModelScope.launch {
      meetingsRepository.joinMeeting(booking)
        .onSuccess { link ->
          onUrl(link.url)
          extras.update { it.copy(lastMessage = "Link colloquio aperto.") }
        }
        .onFailure { error ->
          val directUrl = booking.slot.joinUrl
          if (!directUrl.isNullOrBlank()) {
            onUrl(directUrl)
          } else {
            extras.update { it.copy(lastMessage = error.message ?: "Link colloquio non disponibile.") }
          }
        }
    }
  }

  private fun refresh(force: Boolean, showIndicator: Boolean) = viewModelScope.launch {
    if (showIndicator) extras.update { it.copy(isRefreshing = true) }
    meetingsRepository.refreshMeetings(force)
      .onFailure { error -> extras.update { it.copy(lastMessage = error.message ?: "Aggiornamento colloqui non riuscito.") } }
    extras.update { it.copy(isRefreshing = false) }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeetingsRoute(
  onBack: (() -> Unit)? = null,
  viewModel: MeetingsViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  val teachersById = remember(state.teachers) { state.teachers.associateBy { it.id } }
  var teacherId by rememberSaveable { mutableStateOf("") }
  val availableSlots = remember(state.slots) { state.slots.filter(MeetingSlot::available) }
  val teacherOptions = remember(availableSlots, teachersById) {
    listOf(FluidSelectOption("", "Tutti i docenti")) +
      availableSlots.map(MeetingSlot::teacherId).distinct()
        .map { id ->
          val teacher = teachersById[id]
          FluidSelectOption(id, teacher?.name ?: "Docente", supportingText = teacher?.subject)
        }
        .sortedBy { it.label.lowercase() }
  }
  val selectedTeacher = teacherId.takeIf { id ->
    teacherOptions.size > 3 && teacherOptions.any { it.value == id }
  }.orEmpty()
  val visibleSlots = remember(availableSlots, selectedTeacher) {
    availableSlots.filter { selectedTeacher.isEmpty() || it.teacherId == selectedTeacher }
  }
  val rootConfirmation = LocalFluidConfirmationState.current
  val localConfirmation = rememberFluidConfirmationState()
  val confirmation = rootConfirmation ?: localConfirmation

  // Il rettangolo di cio' che si e' toccato: la finestra ci nasce sopra e ci ritorna.
  // Senza origine Fluid-physics non ha un viaggio da fare e il pannello arriva dal centro.
  var meetingOrigin by remember { mutableStateOf<Rect?>(null) }

  Box(modifier = Modifier.fillMaxSize()) {
    FluidScreen(
      title = "Colloqui",
      ambient = FeatureIdentity.Meetings.ambient(),
      onBack = onBack,
      toolbar = {
        button("refresh", FluidIcons.Refresh, "Aggiorna", viewModel::refresh)
      },
      isRefreshing = state.isRefreshing,
      onRefresh = viewModel::refresh,
      itemSpacing = 12.dp,
    ) {
          item {
            FeatureHero(
              identity = FeatureIdentity.Meetings,
              eyebrow = "Colloqui",
              value = availableSlots.size.toString(),
              label = "disponibilità",
              icon = FluidIcons.Group,
              trailing = {
                if (state.bookings.isNotEmpty()) {
                  VividBadge(if (state.bookings.size == 1) "1 PRENOTATO" else "${state.bookings.size} PRENOTATI")
                }
              },
            )
          }
          state.lastMessage?.let { message ->
            item {
              FluidInlineMessage(
                message = message,
                title = "Colloqui",
                onDismiss = viewModel::clearMessage,
              )
            }
          }

          if (state.bookings.isNotEmpty()) {
            item { FluidSectionHeader("Prenotati") }
            fluidGlassGroups(state.bookings) { booking ->
              var rowBounds by remember { mutableStateOf<Rect?>(null) }
              FluidListRow(
                modifier = Modifier.fluidExpandOrigin { rowBounds = it },
                title = booking.teacher.name,
                subtitle = booking.slot.meetingSlotLabel(),
                eyebrow = booking.teacher.subject ?: "Colloquio",
                meta = booking.bookingPosition?.let { "Posizione: $it" },
                tone = FluidTone.Success,
                onClick = { meetingOrigin = rowBounds; viewModel.selectBooking(booking) },
                labels = { FluidStatusBadge("PRENOTATO", tone = FluidTone.Success) },
                animatePress = true,
              )
            }
          }

          if (availableSlots.isNotEmpty()) {
            item { FluidSectionHeader("Disponibili") }
            if (teacherOptions.size > 3) {
              item(key = "meetings:teacher") {
                FluidSelect(
                  options = teacherOptions,
                  selected = selectedTeacher,
                  onSelect = { teacherId = it },
                  label = "Docente",
                  modifier = Modifier.fillMaxWidth(),
                )
              }
            }
            fluidGlassGroups(visibleSlots) { slot ->
              var rowBounds by remember { mutableStateOf<Rect?>(null) }
              val teacher = teachersById[slot.teacherId]
              FluidListRow(
                modifier = Modifier.fluidExpandOrigin { rowBounds = it },
                title = teacher?.name ?: "Docente",
                subtitle = slot.meetingSlotLabel(),
                eyebrow = teacher?.subject ?: "Disponibile",
                meta = slot.location,
                tone = FluidTone.Info,
                onClick = { meetingOrigin = rowBounds; viewModel.selectSlot(slot) },
                labels = { FluidStatusBadge("PRENOTA", tone = FluidTone.Info) },
                animatePress = true,
              )
            }
          }

          if (state.bookings.isEmpty() && availableSlots.isEmpty() && !state.isRefreshing) {
            item {
              FluidEmptyState(
                title = "Nessun colloquio disponibile",
                detail = "Quando i docenti aprono i ricevimenti li trovi qui, insieme ai colloqui che hai prenotato.",
              )
            }
            item {
              FluidButton(
                text = "Apri portale colloqui",
                onClick = { allowLeaving(); context.openUrl(viewModel.portalUrl()) },
                style = FluidButtonStyle.Tinted,
                fillWidth = true,
                leading = { FluidIcon(FluidIcons.OpenInNew, contentDescription = null) },
              )
            }
          }
        }

      // Portali, non sheet: dichiarati sempre, cosi' la chiusura resta un'animazione e non uno smontaggio.
      FluidGlassModalPortal(
        item = state.selectedBooking,
        onDismissRequest = viewModel::dismissSelection,
        origin = { meetingOrigin },
        paneTitle = "Prenotazione colloquio",
      ) { booking ->
        // I tasti stanno sotto il corpo e non scorrono con lui: con il testo grande l'ultimo non finisce sotto il bordo.
        FluidSheetScaffold(
          title = booking.teacher.name,
          message = listOfNotNull(
            booking.slot.meetingSlotLabel(),
            booking.bookingPosition?.let { "Posizione: $it" },
          ).joinToString("\n"),
          actions = {
            FluidButton(
              text = "Partecipa",
              onClick = { viewModel.joinSelectedBooking(context::openUrl) },
              style = FluidButtonStyle.Filled,
              fillWidth = true,
              leading = { FluidIcon(FluidIcons.OpenInNew, contentDescription = null) },
            )
            FluidButton(
              text = "Annulla prenotazione",
              onClick = viewModel::cancelSelectedBooking,
              style = FluidButtonStyle.Tinted,
              fillWidth = true,
            )
            FluidButton(
              text = "Apri portale",
              onClick = { allowLeaving(); context.openUrl(viewModel.portalUrl()) },
              style = FluidButtonStyle.Plain,
              fillWidth = true,
            )
          },
        )
      }

      FluidGlassModalPortal(
        item = state.selectedSlot,
        onDismissRequest = viewModel::dismissSelection,
        origin = { meetingOrigin },
        paneTitle = "Disponibilità colloquio",
      ) { slot ->
        val teacher = teachersById[slot.teacherId]
        FluidSheetScaffold(
          title = teacher?.name ?: "Docente",
          message = listOfNotNull(slot.meetingSlotLabel(), slot.location?.takeIf(String::isNotBlank)).joinToString("\n"),
          actions = {
            state.bookingError?.let { bookingError ->
              FluidInlineMessage(message = bookingError, tone = FluidTone.Danger)
            }
            FluidDropletActionButton(
              label = "Prenota colloquio",
              pendingLabel = "Prenotazione…",
              state = if (state.isBooking) FluidActionState.Working() else FluidActionState.Idle,
              onClick = {
                viewModel.bookSelectedSlot { booking ->
                  confirmation.show(
                    title = "Colloquio prenotato.",
                    subtitle = booking.slot.meetingSlotLabel(),
                    preset = FluidConfirmationPreset.Saved,
                  )
                }
              },
              icon = FluidIcons.Check,
              modifier = Modifier.fillMaxWidth().fluidSweepOrigin(),
              style = FluidGlassButtonStyle.Filled(MaterialTheme.colorScheme.primary),
            )
            FluidButton(
              text = "Apri portale",
              onClick = { allowLeaving(); context.openUrl(viewModel.portalUrl()) },
              style = FluidButtonStyle.Plain,
              fillWidth = true,
            )
          },
        )
      }
      if (rootConfirmation == null) {
        FluidFullScreenConfirmation(state = localConfirmation)
      }
  }

}

private fun MeetingSlot.meetingSlotLabel(): String {
  return listOfNotNull(
    // Il giorno detto per esteso: dal portale arriva in ISO, e "2026-10-05" in mezzo a una riga
    // italiana era l'unica data grezza della pagina.
    date.takeIf(String::isNotBlank)?.let { raw ->
      runCatching {
        java.time.LocalDate.parse(raw.take(10))
          .format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale.ITALIAN))
          .replaceFirstChar { it.uppercase() }
      }.getOrDefault(raw)
    },
    buildString {
      append(startTime)
      endTime?.takeIf(String::isNotBlank)?.let { append(" - $it") }
    }.takeIf(String::isNotBlank),
  ).joinToString(" · ")
}

private fun Context.openUrl(url: String) {
  if (url.isBlank()) return
  startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
}

private fun Context.openResource(
  contentUri: String?,
  externalUrl: String?,
  mimeType: String?,
  fileViewer: SchoolFileViewerOpener? = null,
  fileName: String? = null,
  identity: String? = null,
  onExternalLaunch: () -> Unit = {},
): Boolean {
  if (!contentUri.isNullOrBlank()) {
    val uri = runCatching { Uri.parse(contentUri) }.getOrNull() ?: return false
    if (fileViewer != null) {
      val resolvedMime = mimeType?.takeIf(String::isNotBlank)
        ?: runCatching { contentResolver.getType(uri) }.getOrNull()
      val resolvedName = fileName?.takeIf(String::isNotBlank)
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf(String::isNotBlank)
        ?: "Documento"
      fileViewer.open(
        SchoolViewerFile(
          uri = uri,
          name = resolvedName,
          mimeType = resolvedMime,
          identity = identity,
        ),
      )
      return true
    }
    val intent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, mimeType ?: "application/octet-stream")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    onExternalLaunch()
    return runCatching {
      startActivity(intent)
      true
    }.getOrDefault(false)
  }
  if (!externalUrl.isNullOrBlank()) {
    onExternalLaunch()
    return runCatching {
      startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(externalUrl)))
      true
    }.getOrDefault(false)
  }
  return false
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaterialsRoute(
  onBack: (() -> Unit)? = null,
  onOpenMaterial: ((String) -> Unit)? = null,
  /**
   * L'elemento mostrato nel pannello accanto, su uno schermo largo: la sua riga si accende e le
   * frecce spariscono, perche' toccare una riga li' sceglie cosa mostrare invece di aprire.
   */
  selectedId: String? = null,
  inPane: Boolean = false,
  viewModel: MaterialsViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val items = state.items
  var query by rememberSaveable { mutableStateOf("") }
  var teacherId by rememberSaveable { mutableStateOf("") }
  val teachers = remember(items) {
    listOf(FluidSelectOption("", "Tutti i docenti")) +
      items.distinctBy { it.teacherId }.filter { it.teacherId.isNotBlank() }
        .sortedBy { it.teacherName.lowercase() }
        .map { FluidSelectOption(it.teacherId, it.teacherName.ifBlank { "Docente" }) }
  }
  val selectedTeacher = teacherId.takeIf { id -> teachers.size > 2 && teachers.any { it.value == id } }.orEmpty()
  val visibleItems = remember(items, query, selectedTeacher) {
    items.filter { (selectedTeacher.isEmpty() || it.teacherId == selectedTeacher) && it.matchesSearch(query) }
  }
  var selectedItem by remember { mutableStateOf<MaterialItem?>(null) }
  var assetPreviewText by remember { mutableStateOf<String?>(null) }
  var assetErrorMessage by rememberSaveable { mutableStateOf<String?>(null) }
  // Non salvato con `rememberSaveable`: `DisposableEffect.onDispose` annulla il download su rotazione,
  // quindi la composizione ricreata deve ripartire con i comandi abilitati (`isDownloading = false`).
  var isDownloading by remember { mutableStateOf(false) }
  var downloadMessage by rememberSaveable { mutableStateOf<String?>(null) }
  val context = LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  val schoolFileViewer = LocalSchoolFileViewer.current

  // Il rettangolo di cio' che si e' toccato: la finestra ci nasce sopra e ci ritorna.
  // Senza origine Fluid-physics non ha un viaggio da fare e il pannello arriva dal centro.
  var materialOrigin by remember { mutableStateOf<Rect?>(null) }

  DisposableEffect(viewModel) {
    onDispose { viewModel.cancelPendingAssetOpen() }
  }

  FluidScreen(
    title = "Didattica",
    ambient = FeatureIdentity.Materials.ambient(),
    onBack = onBack,
    toolbar = {
      button("refresh", FluidIcons.Refresh, "Aggiorna", viewModel::refresh)
    },
    search = FluidSearchSpec(
      query = query,
      onQueryChange = { query = it },
      placement = FluidSearchPlacement.TopBar,
      prompt = "Cerca materiali",
    ),
    isRefreshing = state.refreshing,
    onRefresh = viewModel::refresh,
    itemSpacing = 12.dp,
  ) {
    item {
      FeatureHero(
        identity = FeatureIdentity.Materials,
        eyebrow = "Didattica",
        value = items.size.toString(),
        label = if (items.size == 1) "contenuto" else "contenuti",
        icon = FluidIcons.Folder,
      )
    }
    if (teachers.size > 3) {
      item(key = "materials:filter") {
        FluidSelect(
          options = teachers,
          selected = selectedTeacher,
          onSelect = { teacherId = it },
          label = "Docente",
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }
    // Loading, error and empty all live inside the scroll rather than replacing it, so the title
    // stays put and pull-to-refresh keeps working while the screen has nothing to show.
    when {
      state.initialLoading && items.isEmpty() -> item { FluidLoadingBlock() }

      items.isEmpty() && state.refreshError != null -> item {
        FluidInlineMessage(
          title = "Didattica non disponibile",
          message = state.refreshError.orEmpty(),
          tone = FluidTone.Warning,
        )
      }

      items.isEmpty() -> item {
        FluidEmptyState(
          title = "Nessun materiale",
          detail = "Non ci sono ancora file o link condivisi dai tuoi professori.",
        )
      }

      else -> {
        if (state.isStale && state.refreshError != null) {
          item {
            FluidInlineMessage(
              title = "Contenuti non aggiornati",
              message = "Mostro l'ultima copia disponibile. ${state.refreshError}",
              tone = FluidTone.Warning,
            )
          }
        }
        if (visibleItems.isEmpty()) {
          item { FluidEmptyState("Nessun materiale corrispondente", "Prova con un titolo, un docente o una cartella.") }
        }
        fluidGlassGroups(visibleItems) { item ->
          var rowBounds by remember { mutableStateOf<Rect?>(null) }
          FluidListRow(
            modifier = Modifier.fluidExpandOrigin { rowBounds = it },
            title = item.title,
            subtitle = item.teacherName,
            eyebrow = item.folderName,
            meta = item.sharedAt.takeIf(String::isNotBlank)?.let { "Condiviso il ${gradeDateLabel(it.take(10))}" },
            tone = item.materialTone(),
            onClick = {
              viewModel.cancelPendingAssetOpen()
              materialOrigin = rowBounds
              if (onOpenMaterial != null) onOpenMaterial(item.id) else selectedItem = item
            },
            selected = inPane && item.id == selectedId,
            disclosure = !inPane,
            labels = {
              FluidStatusBadge(item.materialBadgeLabel(), tone = item.materialTone())
            },
          )
        }
      }
    }
  }

  FluidGlassModalPortal(
    item = selectedItem,
    onDismissRequest = {
      viewModel.cancelPendingAssetOpen()
      selectedItem = null
      assetPreviewText = null
      assetErrorMessage = null
      isDownloading = false
      downloadMessage = null
    },
    origin = { materialOrigin },
    paneTitle = "Dettaglio materiale",
  ) { item ->
    Box {
      Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Text(text = item.title, style = MaterialTheme.typography.headlineSmall)
        Text(
          text = "Condiviso da ${item.teacherName} in ${item.folderName}",
          style = MaterialTheme.typography.bodyMedium,
        )
        assetPreviewText?.let {
          Text(text = it, style = MaterialTheme.typography.bodySmall)
        }
        downloadMessage?.let {
          Text(text = it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        assetErrorMessage?.let {
          Text(text = it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        FluidButton(
          text = if (item.isLinkMaterial()) "Vai al link" else "Apri file",
          onClick = {
            isDownloading = false
            assetErrorMessage = null
            viewModel.openAsset(
              item = item,
              onAsset = { asset ->
                assetPreviewText = asset.textPreview
                if (
                  asset.textPreview == null &&
                  !context.openResource(
                    contentUri = asset.contentUri,
                    externalUrl = asset.externalUrl,
                    mimeType = asset.mimeType,
                    fileViewer = schoolFileViewer,
                    fileName = asset.fileName?.takeIf(String::isNotBlank) ?: item.title,
                    identity = "material:${asset.id}",
                    onExternalLaunch = allowLeaving,
                  )
                ) {
                  assetErrorMessage = "Nessun contenuto o link disponibile per questo materiale."
                }
              },
              onError = { error -> assetErrorMessage = error },
            )
          },
          style = FluidButtonStyle.Filled,
          enabled = !isDownloading,
          fillWidth = true,
          leading = { FluidIcon(if (item.isLinkMaterial()) FluidIcons.Link else FluidIcons.Download, contentDescription = null) },
        )
        if (!item.isLinkMaterial()) {
          FluidButton(
            text = if (isDownloading) "Download in corso" else "Salva per uso offline",
            onClick = {
              isDownloading = true
              downloadMessage = null
              viewModel.queueDownload(
                item = item,
                onSuccess = { asset ->
                  isDownloading = false
                  downloadMessage = "File disponibile offline."
                  context.openResource(
                    contentUri = asset.contentUri,
                    externalUrl = asset.externalUrl,
                    mimeType = asset.mimeType,
                    fileViewer = schoolFileViewer,
                    fileName = asset.fileName?.takeIf(String::isNotBlank) ?: item.title,
                    identity = "material:${asset.id}",
                    onExternalLaunch = allowLeaving,
                  )
                },
                onError = { error ->
                  isDownloading = false
                  downloadMessage = error
                },
              )
            },
            style = FluidButtonStyle.Tinted,
            enabled = !isDownloading,
            loading = isDownloading,
            fillWidth = true,
            leading = { FluidIcon(FluidIcons.Download, contentDescription = null) },
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaterialDetailRoute(
  itemId: String,
  onBack: (() -> Unit)?,
  modifier: Modifier = Modifier,
  viewModel: MaterialsViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val item = remember(state.items, itemId) { state.items.firstOrNull { it.id == itemId } }
  val context = LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  val schoolFileViewer = LocalSchoolFileViewer.current
  var showActions by rememberSaveable(itemId) { mutableStateOf(false) }
  var assetPreviewText by remember { mutableStateOf<String?>(null) }
  var assetErrorMessage by rememberSaveable { mutableStateOf<String?>(null) }
  // Non salvato con `rememberSaveable`: `DisposableEffect.onDispose` annulla il download su rotazione,
  // quindi la composizione ricreata deve ripartire con i comandi abilitati (`isDownloading = false`).
  var isDownloading by remember { mutableStateOf(false) }
  var downloadMessage by rememberSaveable { mutableStateOf<String?>(null) }

  // Il tasto che apre il foglio azioni e' l'ancora: e' lui che diventa il pannello.
  // Un'azione che nasce da un tasto e cresce dal centro dello schermo perde il nesso fra i due.
  var actionsOrigin by remember { mutableStateOf<Rect?>(null) }

  DisposableEffect(viewModel, itemId) {
    onDispose { viewModel.cancelPendingAssetOpen() }
  }

  if (item == null) {
    FluidScreen(title = "Dettaglio materiale", ambient = FeatureIdentity.Materials.ambient(), modifier = modifier, onBack = onBack) {
      item(key = "material-detail-missing") {
        FluidEmptyState(
          title = "Materiale non disponibile",
          detail = "Il contenuto potrebbe essere stato rimosso o non ancora sincronizzato.",
        )
      }
    }
    return
  }

  PublishAriaPage(
    remember(item) {
      AriaPublishedPage(
        title = item.title,
        kind = "material_detail",
        address = null,
        lines = listOfNotNull(
          item.teacherName.takeIf(String::isNotBlank)?.let { "Docente: $it" },
          item.folderName.takeIf(String::isNotBlank)?.let { "Cartella: $it" },
          item.sharedAt.takeIf(String::isNotBlank)?.let { "Condiviso il ${it.take(10)}" },
        ),
        untrusted = true,
      )
    },
  )

  FluidContainerScaffold(
    ambient = FeatureIdentity.Materials.ambient(),
    title = "Dettaglio materiale",
    modifier = modifier,
    onBack = onBack,
    hero = {
      FluidListRow(
        title = item.title,
        subtitle = item.teacherName,
        eyebrow = item.folderName,
        meta = item.sharedAt.takeIf(String::isNotBlank)?.let { "Condiviso il ${gradeDateLabel(it.take(10))}" },
        tone = item.materialTone(),
        labels = { FluidStatusBadge(item.materialBadgeLabel(), tone = item.materialTone()) },
        animatePress = false,
      )
    },
    secondary = {
      Text(
        text = "Condiviso da ${item.teacherName} in ${item.folderName}",
        style = MaterialTheme.typography.bodyMedium,
      )
      FluidButton(
        text = if (item.isLinkMaterial()) "Apri risorsa" else "Apri o scarica",
        onClick = { showActions = true },
        modifier = Modifier.fluidExpandOrigin { actionsOrigin = it },
        style = FluidButtonStyle.Tinted,
        fillWidth = true,
      )
    },
  )

  // Con `item` e non con `visible`: il portale tiene l'ultimo valore per l'animazione di chiusura.
  FluidGlassModalPortal(
    item = item.takeIf { showActions },
    onDismissRequest = {
      viewModel.cancelPendingAssetOpen()
      isDownloading = false
      showActions = false
    },
    origin = { actionsOrigin },
    paneTitle = "Azioni materiale",
  ) { _ ->
    Box {
      Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Text(text = item.title, style = MaterialTheme.typography.headlineSmall)
        assetPreviewText?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        downloadMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        assetErrorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        FluidButton(
          text = if (item.isLinkMaterial()) "Vai al link" else "Apri file",
          onClick = {
            isDownloading = false
            assetErrorMessage = null
            viewModel.openAsset(
              item,
              onAsset = { asset ->
                assetPreviewText = asset.textPreview
                if (
                  asset.textPreview == null &&
                  !context.openResource(
                    contentUri = asset.contentUri,
                    externalUrl = asset.externalUrl,
                    mimeType = asset.mimeType,
                    fileViewer = schoolFileViewer,
                    fileName = asset.fileName?.takeIf(String::isNotBlank) ?: item.title,
                    identity = "material:${asset.id}",
                    onExternalLaunch = allowLeaving,
                  )
                ) {
                  assetErrorMessage = "Nessun contenuto o link disponibile per questo materiale."
                }
              },
              onError = { assetErrorMessage = it },
            )
          },
          style = FluidButtonStyle.Filled,
          enabled = !isDownloading,
          fillWidth = true,
          leading = { FluidIcon(if (item.isLinkMaterial()) FluidIcons.Link else FluidIcons.Download, null) },
        )
        if (!item.isLinkMaterial()) {
          FluidButton(
            text = if (isDownloading) "Download in corso" else "Salva per uso offline",
            onClick = {
              isDownloading = true
              downloadMessage = null
              viewModel.queueDownload(
                item,
                onSuccess = { asset ->
                  isDownloading = false
                  downloadMessage = "File disponibile offline."
                  context.openResource(
                    contentUri = asset.contentUri,
                    externalUrl = asset.externalUrl,
                    mimeType = asset.mimeType,
                    fileViewer = schoolFileViewer,
                    fileName = asset.fileName?.takeIf(String::isNotBlank) ?: item.title,
                    identity = "material:${asset.id}",
                    onExternalLaunch = allowLeaving,
                  )
                },
                onError = {
                  isDownloading = false
                  assetErrorMessage = it
                },
              )
            },
            style = FluidButtonStyle.Tinted,
            enabled = !isDownloading,
            loading = isDownloading,
            fillWidth = true,
            leading = { FluidIcon(FluidIcons.Download, null) },
          )
        }
      }
    }
  }
}

// ─────────────────────────────────────────────────────────────────────────────
// HOMEWORK (COMPITI)
// ─────────────────────────────────────────────────────────────────────────────

data class HomeworkUiState(
  val homeworks: List<Homework> = emptyList(),
  val isRefreshing: Boolean = false,
  val selectedHomework: Homework? = null,
  val selectedDetail: HomeworkDetail? = null,
  val isLoadingDetail: Boolean = false,
)

@HiltViewModel
class HomeworkViewModel @Inject constructor(
  private val homeworkRepository: HomeworkRepository,
) : ViewModel() {
  private val isRefreshing = MutableStateFlow(false)
  private val selectedHomework = MutableStateFlow<Homework?>(null)
  private val selectedDetail = MutableStateFlow<HomeworkDetail?>(null)
  private val isLoadingDetail = MutableStateFlow(false)

  val state = combine(
    homeworkRepository.observeHomeworks(),
    isRefreshing,
    selectedHomework,
    selectedDetail,
    isLoadingDetail,
  ) { homeworks, refreshing, selected, detail, loadingDetail ->
    HomeworkUiState(homeworks, refreshing, selected, detail, loadingDetail)
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeworkUiState())

  init {
    refresh(force = false, showIndicator = false)
  }

  fun refresh() = refresh(force = true, showIndicator = true)

  fun selectHomework(hw: Homework) {
    selectedHomework.value = hw
    selectedDetail.value = null
    viewModelScope.launch {
      isLoadingDetail.value = true
      homeworkRepository.getHomeworkDetail(hw.id).onSuccess { selectedDetail.value = it }
      isLoadingDetail.value = false
    }
  }

  fun dismiss() {
    selectedHomework.value = null
    selectedDetail.value = null
  }

  private fun refresh(force: Boolean, showIndicator: Boolean) = viewModelScope.launch {
    if (showIndicator) isRefreshing.value = true
    homeworkRepository.refreshHomeworks(force)
    isRefreshing.value = false
  }
}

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
  // Senza origine Fluid-physics non ha un viaggio da fare e il pannello arriva dal centro.
  var homeworkOrigin by remember { mutableStateOf<Rect?>(null) }
  val homeworkToday = rememberCurrentDate()
  var query by rememberSaveable { mutableStateOf("") }
  var onlyIncomplete by rememberSaveable { mutableStateOf(false) }
  val visibleHomeworks = remember(state.homeworks, query, onlyIncomplete) {
    state.homeworks.filter { homework ->
      (!onlyIncomplete || !homework.done) && matchesSearch(
        query, homework.subject, homework.description, homework.teacher, homework.notes,
      )
    }
  }

  LaunchedEffect(initialHomeworkId, state.homeworks) {
    if (!initialHomeworkId.isNullOrBlank() && state.selectedHomework?.id != initialHomeworkId) {
      state.homeworks.firstOrNull { it.id == initialHomeworkId }?.let(viewModel::selectHomework)
    }
  }

  val homeworkRow: @Composable (Homework) -> Unit = { item ->
    var rowBounds by remember { mutableStateOf<Rect?>(null) }
    FluidListRow(
      modifier = Modifier.fluidExpandOrigin { rowBounds = it },
      // Il testo e' il titolo e la materia sta sotto, come in agenda: e' il testo che cambia, ed e'
      // li' che le parole nuove si evidenziano.
      title = item.highlightedDescription(),
      subtitle = item.homeworkSubtitle(),
      meta = item.homeworkMeta(),
      tone = homeworkDue(item.dueDate, homeworkToday).tone(),
      titleMaxLines = 3,
      onClick = {
        homeworkOrigin = rowBounds
        if (onOpenHomework != null) onOpenHomework(item.id) else viewModel.selectHomework(item)
      },
      selected = inPane && item.id == selectedId,
      disclosure = !inPane,
      labels = { HomeworkLabels(item, homeworkToday) },
    )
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
      prompt = "Cerca compiti",
    ),
    isRefreshing = state.isRefreshing,
    onRefresh = viewModel::refresh,
    itemSpacing = 12.dp,
  ) {
    item {
      FeatureHero(
        identity = FeatureIdentity.Homework,
        eyebrow = "Compiti",
        value = state.homeworks.size.toString(),
        label = if (state.homeworks.size == 1) "attività assegnata" else "attività assegnate",
        icon = FluidIcons.Checklist,
      )
    }
    if (state.homeworks.isNotEmpty() || onlyIncomplete) {
      item(key = "homework:filter") {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          FluidCheckbox(
            checked = onlyIncomplete,
            onCheckedChange = { onlyIncomplete = it },
            label = "Mostra solo i compiti da svolgere",
            modifier = Modifier.weight(1f),
          )
          if (state.homeworks.any(Homework::done)) {
            val incomplete = state.homeworks.count { !it.done }
            FluidGlassBadge(
              text = incomplete.toString(),
              contentDescription = "$incomplete da svolgere",
            )
          }
        }
      }
    }
    if (state.homeworks.isEmpty()) {
      if (state.isRefreshing) {
        item { FluidLoadingBlock() }
      } else {
        item {
          FluidEmptyState(
            title = "Nessun compito",
            detail = "Non ci sono compiti assegnati al momento.",
          )
        }
      }
    } else if (visibleHomeworks.isEmpty()) {
      item {
        if (onlyIncomplete && query.isBlank()) {
          FluidEmptyState("Nessun compito da completare", "Tutti i compiti assegnati risultano già svolti.")
        } else {
          FluidEmptyState("Nessun compito corrispondente", "Prova con una materia o un docente.")
        }
      }
    } else {
      // Prima quello che c'e' ancora da fare, dalla consegna piu' vicina; poi lo scaduto, dal piu'
      // recente. In ordine di data semplice la pagina si apriva sul compito piu' vecchio dell'anno.
      val (pending, overdue) = visibleHomeworks.partition {
        homeworkDue(it.dueDate, homeworkToday) != HomeworkDue.Overdue
      }
      if (pending.isNotEmpty()) {
        item(key = "homework:pending-header") { FluidSectionHeader("Da consegnare") }
        fluidGlassGroups(pending.sortedBy { it.dueDate.ifBlank { "9999" } }, key = "homework:pending") { item ->
          homeworkRow(item)
        }
      }
      if (overdue.isNotEmpty()) {
        item(key = "homework:overdue-header") { FluidSectionHeader("Scaduti") }
        fluidGlassGroups(overdue.sortedByDescending { it.dueDate }, key = "homework:overdue") { item ->
          homeworkRow(item)
        }
      }
    }
  }

  FluidGlassModalPortal(
    item = if (onOpenHomework == null) state.selectedHomework else null,
    onDismissRequest = viewModel::dismiss,
    origin = { homeworkOrigin },
    paneTitle = "Dettaglio compito",
  ) { hw ->
    Box {
      Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Text(text = hw.subject.asReadableSubject(), style = MaterialTheme.typography.headlineSmall)
        if (state.isLoadingDetail) {
          FluidIndeterminateBar(modifier = Modifier.fillMaxWidth())
        }
        val timeline = remember(hw) { hw.changeTimeline() }
        if (timeline.isNotEmpty()) {
          ChangeTimeline(entries = timeline, detectedAtLabel = ::homeworkDetectedAtLabel)
        }
        state.selectedDetail?.let { detail ->
          Text(text = detail.fullText, style = MaterialTheme.typography.bodyMedium)
          detail.assignedDate?.let {
            Text(
              text = "Assegnato: ${it.homeworkCreatedAtLabel()}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          (detail.teacher ?: hw.teacher)?.let {
            Text(
              text = "Docente: $it",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        } ?: run {
          if (!state.isLoadingDetail) {
            Text(text = hw.description, style = MaterialTheme.typography.bodyMedium)
            hw.notes?.let {
              Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
        if (hw.dueDate.isNotBlank()) {
          Text(
            text = "Scadenza: ${hw.dueDate.homeworkDueLabel()}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        HomeworkLinks(hw)
      }
    }
  }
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

  LaunchedEffect(homeworkId, homework) {
    if (homework != null && state.selectedHomework?.id != homeworkId) viewModel.selectHomework(homework)
  }
  DisposableEffect(viewModel, homeworkId) {
    onDispose { viewModel.dismiss() }
  }

  if (homework == null) {
    FluidScreen(title = "Dettaglio compito", ambient = FeatureIdentity.Homework.ambient(), modifier = modifier, onBack = onBack) {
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
  PublishAriaPage(
    remember(homework, detail) {
      val body = detail?.fullText?.takeIf(String::isNotBlank) ?: homework.description
      AriaPublishedPage(
        title = homework.subject.ifBlank { "Dettaglio compito" },
        kind = "homework_detail",
        address = "classevivaexpressive://open/homework?homeworkId=${Uri.encode(homework.id)}",
        lines = listOfNotNull(
          homework.dueDate.takeIf(String::isNotBlank)?.let { "Scadenza: $it" },
          (detail?.teacher ?: homework.teacher)?.takeIf(String::isNotBlank)?.let { "Docente: $it" },
          body.takeIf(String::isNotBlank)?.take(1200),
        ),
        untrusted = true,
      )
    },
  )
  FluidContainerScaffold(
    ambient = FeatureIdentity.Homework.ambient(),
    title = "Dettaglio compito",
    modifier = modifier,
    onBack = onBack,
    hero = {
      FluidListRow(
        title = homework.highlightedDescription(),
        subtitle = homework.homeworkSubtitle(),
        // Le date stanno una volta sola, sotto, per esteso: nella testata ripetevano la riga
        // "Assegnato / Scadenza" che il corpo scrive subito dopo.
        meta = null,
        tone = homeworkDue(homework.dueDate, LocalDate.now()).tone(),
        labels = { HomeworkLabels(homework, LocalDate.now()) },
        animatePress = false,
      )
    },
    secondary = {
      if (state.isLoadingDetail) FluidIndeterminateBar(Modifier.fillMaxWidth())
      val timeline = remember(homework) { homework.changeTimeline() }
      if (timeline.isNotEmpty()) {
        ChangeTimeline(entries = timeline, detectedAtLabel = ::homeworkDetectedAtLabel)
      }
      val body = detail?.fullText?.takeIf(String::isNotBlank) ?: homework.description
      // La testata mostra gia' la consegna come titolo: ripeterla identica subito sotto era
      // leggere due volte la stessa frase.
      if (body.trim() != homework.description.trim()) {
        Text(
          text = body,
          style = MaterialTheme.typography.bodyLarge,
        )
      }
      (detail?.assignedDate ?: homework.assignedDate)?.let { Text("Assegnato: ${it.homeworkCreatedAtLabel()}") }
      (detail?.teacher ?: homework.teacher)?.takeIf(String::isNotBlank)?.let { Text("Docente: $it") }
      homework.notes?.takeIf(String::isNotBlank)?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
      homework.dueDate.takeIf(String::isNotBlank)?.let { Text("Scadenza: ${it.homeworkDueLabel()}") }
      HomeworkLinks(homework)
    },
  )
}

// ─────────────────────────────────────────────────────────────────────────────
// MEETINGS (COLLOQUI)
// ─────────────────────────────────────────────────────────────────────────────

private val homeworkCreatedAtFormatter: DateTimeFormatter =
  DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ITALIAN)

private fun Homework.homeworkMeta(): String? {
  return buildList {
    // Assegnato e' una data della sezione Compiti; per quelli dell'agenda resta l'ora in cui sono
    // comparsi, che e' quanto di piu' vicino si sa.
    assignedDate?.homeworkDueLabel()?.let { add("Assegnato: $it") } ?: addedAtLabel()?.let { add("Aggiunto: $it") }
    changeTimeline().firstOrNull()?.let { add(changeMetaLabel(it, ::homeworkDetectedAtLabel)) }
    dueDate.takeIf(String::isNotBlank)?.let { add("Scadenza: ${it.homeworkDueLabel()}") }
  }.joinToString(" / ").ifBlank { null }
}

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

/** I link e i file che il docente ha allegato. I link si aprono; i file del portale si nominano. */
@Composable
private fun HomeworkLinks(homework: Homework) {
  if (homework.attachments.isEmpty()) return
  val uriHandler = LocalUriHandler.current
  homework.attachments.forEach { attachment ->
    val url = attachment.url
    if (url != null && !attachment.portalOnly) {
      FluidButton(
        text = attachment.name,
        onClick = { runCatching { uriHandler.openUri(url) } },
        style = FluidButtonStyle.Tinted,
        fillWidth = true,
      )
    } else {
      Text(
        text = "Allegato sul portale: ${attachment.name}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

private fun homeworkDetectedAtLabel(millis: Long): String =
  Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDateTime().format(homeworkCreatedAtFormatter)

/**
 * La scadenza, scritta come le altre date della riga.
 *
 * Era l'unica in ISO grezzo (`Scadenza: 2026-03-14`) in mezzo a campi gia' in italiano.
 */
private fun String.homeworkDueLabel(): String =
  runCatching { LocalDate.parse(this).format(homeworkDueFormatter) }.getOrDefault(this)

private val homeworkDueFormatter: DateTimeFormatter =
  DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ITALIAN)

private fun Homework.addedAtLabel(): String? = createdAt
  ?.trim()
  ?.takeIf(String::isNotBlank)
  ?.homeworkCreatedAtLabel()

private fun String.homeworkCreatedAtLabel(): String {
  val value = trim().takeIf { it.isNotBlank() } ?: return this
  return runCatching {
    OffsetDateTime.parse(value).toLocalDateTime().format(homeworkCreatedAtFormatter)
  }.recoverCatching {
    LocalDateTime.parse(value).format(homeworkCreatedAtFormatter)
  }.getOrDefault(value)
}

// ─────────────────────────────────────────────────────────────────────────────
// DOCUMENTS (DOCUMENTI E LIBRI)
// ─────────────────────────────────────────────────────────────────────────────

data class DocumentsUiState(
  val documents: List<DocumentItem> = emptyList(),
  val schoolbookCourses: List<SchoolbookCourse> = emptyList(),
  val initialLoading: Boolean = true,
  val refreshing: Boolean = false,
  val documentsRefreshError: String? = null,
  val schoolbooksRefreshError: String? = null,
  val documentsAreStale: Boolean = false,
  val schoolbooksAreStale: Boolean = false,
  val refreshError: String? = null,
  val isStale: Boolean = false,
  val selectedDocument: DocumentItem? = null,
  val selectedAsset: DocumentAsset? = null,
  val isOpeningDocument: Boolean = false,
  val isDownloadingDocument: Boolean = false,
  val downloadMessage: String? = null,
  val lastError: String? = null,
)

private data class DocumentsUiExtras(
  val initialLoading: Boolean = true,
  val refreshing: Boolean = false,
  val refreshError: String? = null,
  val selectedDocument: DocumentItem? = null,
  val selectedAsset: DocumentAsset? = null,
  val isOpeningDocument: Boolean = false,
  val isDownloadingDocument: Boolean = false,
  val downloadMessage: String? = null,
  val lastError: String? = null,
)

@HiltViewModel
class DocumentsViewModel @Inject constructor(
  private val documentsRepository: DocumentsRepository,
) : ViewModel() {
  private val extras = MutableStateFlow(DocumentsUiExtras())
  private val closedPaneDocument = MutableStateFlow<String?>(null)

  /**
   * Il documento che il pannello accanto ha chiuso passando alla scheda Libri. La scelta del
   * pannello la tiene l'app; qui si ricorda solo che quella scelta non va piu' mostrata, finche'
   * non se ne tocca un'altra (o la stessa).
   */
  internal val closedPaneDocumentId: StateFlow<String?> = closedPaneDocument.asStateFlow()

  private var openDocumentJob: Job? = null
  private var downloadDocumentJob: Job? = null
  private var openDocumentGeneration: Long = 0L

  val state = combine(
    documentsRepository.observeDocuments(),
    documentsRepository.observeSchoolbooks(),
    documentsRepository.observeDocumentsRefreshMetadata(),
    documentsRepository.observeSchoolbooksRefreshMetadata(),
    extras,
  ) { docs, books, documentsMetadata, schoolbooksMetadata, ex ->
    val documentsError = ex.refreshError ?: documentsMetadata.refreshError
    val schoolbooksError = ex.refreshError ?: schoolbooksMetadata.refreshError
    val documentsStale = documentsMetadata.isStale || (documentsError != null && docs.isNotEmpty())
    val schoolbooksStale = schoolbooksMetadata.isStale || (schoolbooksError != null && books.isNotEmpty())
    DocumentsUiState(
      documents = docs,
      schoolbookCourses = books,
      initialLoading = ex.initialLoading,
      refreshing = ex.refreshing,
      documentsRefreshError = documentsError,
      schoolbooksRefreshError = schoolbooksError,
      documentsAreStale = documentsStale,
      schoolbooksAreStale = schoolbooksStale,
      refreshError = documentsError ?: schoolbooksError,
      isStale = documentsStale || schoolbooksStale,
      selectedDocument = ex.selectedDocument,
      selectedAsset = ex.selectedAsset,
      isOpeningDocument = ex.isOpeningDocument,
      isDownloadingDocument = ex.isDownloadingDocument,
      downloadMessage = ex.downloadMessage,
      lastError = ex.lastError,
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DocumentsUiState())

  init {
    refresh(force = false, showIndicator = false)
  }

  fun refresh() = refresh(force = true, showIndicator = true)

  fun openDocument(doc: DocumentItem) {
    val generation = ++openDocumentGeneration
    openDocumentJob?.cancel()
    downloadDocumentJob?.cancel()
    downloadDocumentJob = null
    extras.update {
      it.copy(
        selectedDocument = doc,
        selectedAsset = null,
        lastError = null,
        isDownloadingDocument = false,
        downloadMessage = null,
      )
    }
    openDocumentJob = viewModelScope.launch {
      extras.update { it.copy(isOpeningDocument = true) }
      documentsRepository.openDocument(doc)
        .onSuccess { asset ->
          if (generation == openDocumentGeneration) {
            extras.update { it.copy(selectedAsset = asset) }
          }
        }
        .onFailure { e ->
          if (e is CancellationException) throw e
          if (generation == openDocumentGeneration) {
            extras.update { it.copy(lastError = e.message ?: "Errore apertura documento") }
          }
        }
      if (generation == openDocumentGeneration) {
        extras.update { it.copy(isOpeningDocument = false) }
      }
    }
  }

  /** Chiude [documentId] nel pannello accanto: cambiando scheda non deve restare aperto. */
  fun closePaneDocument(documentId: String) {
    closedPaneDocument.value = documentId
    dismissDocument()
  }

  /** Un nuovo tocco su un documento riapre il pannello. */
  fun reopenPaneDocument() {
    closedPaneDocument.value = null
  }

  fun dismissDocument() {
    ++openDocumentGeneration
    openDocumentJob?.cancel()
    openDocumentJob = null
    downloadDocumentJob?.cancel()
    downloadDocumentJob = null
    extras.update {
      it.copy(
        selectedDocument = null,
        selectedAsset = null,
        lastError = null,
        isOpeningDocument = false,
        isDownloadingDocument = false,
        downloadMessage = null,
      )
    }
  }

  fun queueDownload(doc: DocumentItem) {
    val generation = openDocumentGeneration
    downloadDocumentJob?.cancel()
    downloadDocumentJob = viewModelScope.launch {
      extras.update { it.copy(isDownloadingDocument = true, downloadMessage = null, lastError = null) }
      documentsRepository.queueDownload(doc)
        .onSuccess { asset ->
          if (generation == openDocumentGeneration) {
            extras.update { it.copy(selectedAsset = asset, downloadMessage = "Documento disponibile offline.") }
          }
        }
        .onFailure { error ->
          if (error is CancellationException) throw error
          if (generation == openDocumentGeneration) {
            extras.update { it.copy(lastError = error.message ?: "Download documento non riuscito") }
          }
        }
      if (generation == openDocumentGeneration) {
        extras.update { it.copy(isDownloadingDocument = false) }
      }
    }
  }

  private fun refresh(force: Boolean, showIndicator: Boolean) = viewModelScope.launch {
    if (showIndicator) extras.update { it.copy(refreshing = true, refreshError = null) }
    documentsRepository.refreshDocuments(force)
      .onFailure { error -> extras.update { it.copy(refreshError = error.message ?: "Aggiornamento documenti non riuscito") } }
    extras.update { it.copy(initialLoading = false, refreshing = false) }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentsRoute(
  onBack: (() -> Unit)? = null,
  onOpenDocument: ((String) -> Unit)? = null,
  /**
   * L'elemento mostrato nel pannello accanto, su uno schermo largo: la sua riga si accende e le
   * frecce spariscono, perche' toccare una riga li' sceglie cosa mostrare invece di aprire.
   */
  selectedId: String? = null,
  inPane: Boolean = false,
  viewModel: DocumentsViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val closedPaneDocumentId by viewModel.closedPaneDocumentId.collectAsStateWithLifecycle()
  var selectedTab by rememberSaveable { mutableStateOf("Documenti") }
  var query by rememberSaveable { mutableStateOf("") }
  val visibleDocuments = remember(state.documents, query) {
    state.documents.filter { matchesSearch(query, it.title, it.detail) }
  }
  val visibleCourses = remember(state.schoolbookCourses, query) {
    state.schoolbookCourses.mapNotNull { course ->
      val books = course.books.filter { book ->
        matchesSearch(query, course.title, book.title, book.author, book.subject, book.publisher, book.isbn)
      }
      course.copy(books = books).takeIf { books.isNotEmpty() || query.isBlank() }
    }
  }
  val bookCount = remember(state.schoolbookCourses) { state.schoolbookCourses.sumOf { it.books.size } }
  val selectedRefreshError = if (selectedTab == "Documenti") {
    state.documentsRefreshError
  } else {
    state.schoolbooksRefreshError
  }
  val selectedContentIsStale = if (selectedTab == "Documenti") {
    state.documentsAreStale
  } else {
    state.schoolbooksAreStale
  }
  val context = LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  val schoolFileViewer = LocalSchoolFileViewer.current

  // Il rettangolo di cio' che si e' toccato: la finestra ci nasce sopra e ci ritorna.
  // Senza origine Fluid-physics non ha un viaggio da fare e il pannello arriva dal centro.
  var documentOrigin by remember { mutableStateOf<Rect?>(null) }

  FluidScreen(
    title = "Documenti e libri",
    ambient = FeatureIdentity.Documents.ambient(),
    onBack = onBack,
    toolbar = {
      button("refresh", FluidIcons.Refresh, "Aggiorna", viewModel::refresh)
    },
    search = FluidSearchSpec(
      query = query,
      onQueryChange = { query = it },
      placement = FluidSearchPlacement.TopBar,
      prompt = "Cerca documenti e libri",
    ),
    isRefreshing = state.refreshing,
    onRefresh = viewModel::refresh,
    itemSpacing = 12.dp,
  ) {
    item {
      FeatureHero(
        identity = FeatureIdentity.Documents,
        eyebrow = "Archivio scolastico",
        // La fascia conta quello che la scheda sotto mostra: sui libri diceva "0 documenti", e il
        // numero dei corsi stava in un'etichetta sopra il disegno della fascia.
        value = (if (selectedTab == "Libri") bookCount else state.documents.size).toString(),
        label = when {
          selectedTab == "Libri" -> if (bookCount == 1) "libro adottato" else "libri adottati"
          state.documents.size == 1 -> "documento"
          else -> "documenti"
        },
        icon = FluidIcons.MenuBook,
      )
    }
    if (state.initialLoading && state.documents.isEmpty() && state.schoolbookCourses.isEmpty()) {
      item {
        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
          FluidLoading()
        }
      }
    }
    item {
      FluidGlassTabs(
        label = { it },
        options = listOf("Documenti", "Libri"),
        selected = selectedTab,
        onSelect = { tab ->
          // Su un tablet il documento aperto accanto non resta sotto la scheda Libri.
          if (tab != selectedTab && inPane && selectedId != null) viewModel.closePaneDocument(selectedId)
          selectedTab = tab
        },
      )
    }

    if (selectedContentIsStale && selectedRefreshError != null) {
      item {
        FluidInlineMessage(
          title = if (selectedTab == "Documenti") "Documenti non aggiornati" else "Libri non aggiornati",
          message = "Mostro l'ultima copia disponibile. $selectedRefreshError",
          tone = FluidTone.Warning,
        )
      }
    } else if (selectedRefreshError != null) {
      item {
        FluidInlineMessage(
          title = if (selectedTab == "Documenti") "Documenti non disponibili" else "Libri non disponibili",
          message = selectedRefreshError,
          tone = FluidTone.Warning,
        )
      }
    }

    if (selectedTab == "Documenti") {
      if (state.documents.isEmpty() && !state.initialLoading && state.documentsRefreshError == null) {
        item {
          FluidEmptyState(
            title = "Nessun documento",
            detail = "Non ci sono ancora documenti disponibili.",
          )
        }
      } else if (state.documents.isNotEmpty() && visibleDocuments.isEmpty()) {
        item { FluidEmptyState("Nessun documento corrispondente", "Prova con un altro titolo.") }
      } else {
        fluidGlassGroups(visibleDocuments) { doc ->
          var rowBounds by remember { mutableStateOf<Rect?>(null) }
          FluidListRow(
            modifier = Modifier.fluidExpandOrigin { rowBounds = it },
            title = doc.title,
            subtitle = doc.detail,
            tone = doc.documentTone(),
            onClick = {
              documentOrigin = rowBounds
              viewModel.reopenPaneDocument()
              if (onOpenDocument != null) onOpenDocument(doc.id) else viewModel.openDocument(doc)
            },
            selected = inPane && doc.id == selectedId && doc.id != closedPaneDocumentId,
            disclosure = !inPane,
            labels = { FluidStatusBadge(doc.documentBadgeLabel(), tone = doc.documentTone()) },
            animatePress = true,
          )
        }
      }
    } else {
      if (state.schoolbookCourses.isEmpty() && !state.initialLoading && state.schoolbooksRefreshError == null) {
        item {
          FluidEmptyState(
            title = "Nessun libro",
            detail = "Non ci sono libri scolastici disponibili per quest'anno.",
          )
        }
      } else if (state.schoolbookCourses.isNotEmpty() && visibleCourses.isEmpty()) {
        item { FluidEmptyState("Nessun libro corrispondente", "Prova con un titolo, una materia o un ISBN.") }
      } else {
        visibleCourses.forEach { course ->
          item(key = "header_${course.id}") {
            FluidSectionHeader(course.title)
          }
          fluidGlassGroups(course.books) { book ->
            val bookTone = when {
              book.alreadyOwned -> FluidTone.Success
              book.toBuy -> FluidTone.Warning
              else -> FluidTone.Neutral
            }
            val bookBadge = when {
              book.alreadyOwned -> "POSSEDUTO"
              book.toBuy -> "DA ACQUISTARE"
              else -> "INFO"
            }
            FluidListRow(
              title = book.title,
              subtitle = book.author ?: "—",
              eyebrow = book.subject,
              meta = "ISBN: ${book.isbn}",
              tone = bookTone,
              labels = { FluidStatusBadge(bookBadge, tone = bookTone) },
            )
          }
        }
      }
    }
  }

  FluidGlassModalPortal(
    item = if (onOpenDocument == null) state.selectedDocument else null,
    onDismissRequest = viewModel::dismissDocument,
    origin = { documentOrigin },
    paneTitle = "Dettaglio documento",
  ) { doc ->
    Box {
      Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Text(text = doc.title, style = MaterialTheme.typography.headlineSmall)
        if (doc.detail.isNotBlank()) {
          Text(text = doc.detail, style = MaterialTheme.typography.bodyMedium)
        }

        when {
          state.isOpeningDocument -> {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
              FluidLoading()
            }
          }
          state.selectedAsset != null -> {
            val asset = state.selectedAsset!!
            asset.textPreview?.let {
              Text(text = it, style = MaterialTheme.typography.bodySmall)
            }
            if (!asset.contentUri.isNullOrBlank() || !asset.externalUrl.isNullOrBlank()) {
              FluidButton(
                text = "Apri documento",
                onClick = {
                  context.openResource(
                    contentUri = asset.contentUri,
                    externalUrl = asset.externalUrl,
                    mimeType = asset.mimeType,
                    fileViewer = schoolFileViewer,
                    fileName = asset.fileName?.takeIf(String::isNotBlank) ?: doc.title,
                    identity = "document:${asset.id}",
                    onExternalLaunch = allowLeaving,
                  )
                },
                style = FluidButtonStyle.Filled,
                fillWidth = true,
                leading = { FluidIcon(FluidIcons.OpenInNew, contentDescription = null) },
              )
            }
            if (asset.fileName != null) {
              FluidButton(
                text = if (state.isDownloadingDocument) "Download in corso" else "Salva per uso offline",
                onClick = { viewModel.queueDownload(doc) },
                style = FluidButtonStyle.Tinted,
                enabled = !state.isDownloadingDocument,
                loading = state.isDownloadingDocument,
                fillWidth = true,
                leading = { FluidIcon(FluidIcons.Download, contentDescription = null) },
              )
            }
            state.downloadMessage?.let { message ->
              Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
            }
            state.lastError?.let { error ->
              Text(error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
          }
          state.lastError != null -> {
            val errorMsg = state.lastError!!
            Text(
              text = errorMsg,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.error,
            )
            FluidButton(
              text = "Riprova",
              onClick = { viewModel.openDocument(doc) },
              style = FluidButtonStyle.Filled,
              fillWidth = true,
            )
          }
          else -> {
            FluidButton(
              text = "Apri",
              onClick = { viewModel.openDocument(doc) },
              style = FluidButtonStyle.Filled,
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
fun DocumentDetailRoute(
  documentId: String,
  onBack: (() -> Unit)?,
  modifier: Modifier = Modifier,
  viewModel: DocumentsViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val closedPaneDocumentId by viewModel.closedPaneDocumentId.collectAsStateWithLifecycle()
  // Nel pannello accanto (senza indietro) un documento chiuso cambiando scheda lascia il posto
  // all'invito a sceglierne uno, come a pannello vuoto.
  if (onBack == null && closedPaneDocumentId == documentId) {
    FluidDetailPlaceholder(
      title = "Nessun documento aperto",
      message = "Scegli una pagella o un documento dall'elenco per vederlo qui.",
      icon = FluidIcons.MenuBook,
      modifier = modifier,
    )
    return
  }
  val document = remember(state.documents, documentId) {
    state.documents.firstOrNull { it.id == documentId }
  }
  val context = LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  val schoolFileViewer = LocalSchoolFileViewer.current
  var showActions by rememberSaveable(documentId) { mutableStateOf(false) }

  // Il tasto che apre il foglio azioni e' l'ancora: e' lui che diventa il pannello.
  // Un'azione che nasce da un tasto e cresce dal centro dello schermo perde il nesso fra i due.
  var actionsOrigin by remember { mutableStateOf<Rect?>(null) }

  DisposableEffect(viewModel, documentId) {
    onDispose { viewModel.dismissDocument() }
  }

  if (document == null) {
    FluidScreen(title = "Dettaglio documento", ambient = FeatureIdentity.Documents.ambient(), modifier = modifier, onBack = onBack) {
      item(key = "document-detail-missing") {
        FluidEmptyState(
          title = "Documento non disponibile",
          detail = "Il documento potrebbe essere stato rimosso o non ancora sincronizzato.",
        )
      }
    }
    return
  }

  PublishAriaPage(
    remember(document) {
      AriaPublishedPage(
        title = document.title,
        kind = "document_detail",
        address = null,
        lines = listOfNotNull(
          document.detail.takeIf(String::isNotBlank)?.take(1200),
        ),
        untrusted = true,
      )
    },
  )

  FluidContainerScaffold(
    ambient = FeatureIdentity.Documents.ambient(),
    title = "Dettaglio documento",
    modifier = modifier,
    onBack = onBack,
    hero = {
      FluidListRow(
        title = document.title,
        subtitle = document.detail,
        tone = document.documentTone(),
        labels = { FluidStatusBadge(document.documentBadgeLabel(), tone = document.documentTone()) },
        animatePress = false,
      )
    },
    secondary = {
      if (document.detail.isNotBlank()) Text(document.detail, style = MaterialTheme.typography.bodyLarge)
      FluidButton(
        text = "Apri o scarica",
        onClick = {
          showActions = true
          if (state.selectedDocument?.id != documentId) viewModel.openDocument(document)
        },
        modifier = Modifier.fluidExpandOrigin { actionsOrigin = it },
        style = FluidButtonStyle.Tinted,
        fillWidth = true,
      )
    },
  )

  FluidGlassModalPortal(
    item = document.takeIf { showActions },
    onDismissRequest = {
      showActions = false
      viewModel.dismissDocument()
    },
    origin = { actionsOrigin },
    paneTitle = "Azioni documento",
  ) { _ ->
    Box {
      Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Text(document.title, style = MaterialTheme.typography.headlineSmall)
        when {
          state.isOpeningDocument -> FluidLoading()
          state.selectedAsset != null -> {
            val asset = state.selectedAsset
            asset?.textPreview?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            if (asset != null && (!asset.contentUri.isNullOrBlank() || !asset.externalUrl.isNullOrBlank())) {
              FluidButton(
                text = "Apri documento",
                onClick = {
                  context.openResource(
                    contentUri = asset.contentUri,
                    externalUrl = asset.externalUrl,
                    mimeType = asset.mimeType,
                    fileViewer = schoolFileViewer,
                    fileName = asset.fileName?.takeIf(String::isNotBlank) ?: document.title,
                    identity = "document:${asset.id}",
                    onExternalLaunch = allowLeaving,
                  )
                },
                style = FluidButtonStyle.Filled,
                fillWidth = true,
                leading = { FluidIcon(FluidIcons.OpenInNew, null) },
              )
            }
            if (asset?.fileName != null) {
              FluidButton(
                text = if (state.isDownloadingDocument) "Download in corso" else "Salva per uso offline",
                onClick = { viewModel.queueDownload(document) },
                style = FluidButtonStyle.Tinted,
                enabled = !state.isDownloadingDocument,
                loading = state.isDownloadingDocument,
                fillWidth = true,
                leading = { FluidIcon(FluidIcons.Download, null) },
              )
            }
          }
          state.lastError != null -> {
            Text(state.lastError.orEmpty(), color = MaterialTheme.colorScheme.error)
            FluidButton(
              text = "Riprova",
              onClick = { viewModel.openDocument(document) },
              style = FluidButtonStyle.Filled,
              fillWidth = true,
            )
          }
        }
        state.downloadMessage?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
      }
    }
  }
}

// ─────────────────────────────────────────────────────────────────────────────
// STUDENT SCORE (MEDIA STUDENTE)
// ─────────────────────────────────────────────────────────────────────────────

data class StudentScoreUiState(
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
    StudentScoreUiState(score, snapshots, ex.isRefreshing, ex.importResult, ex.lastMessage, ex.isExporting)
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

internal const val ClipboardEmptyMessage = "Gli appunti sono vuoti: copia prima un punteggio esportato."
internal const val ClipboardInvalidMessage = "Gli appunti non contengono un punteggio esportato valido."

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

  LaunchedEffect(initialImportPayload) {
    if (!initialImportPayload.isNullOrBlank()) {
      viewModel.importPayload(initialImportPayload)
    }
  }

  FluidScreen(
    title = "Media studente",
    ambient = FeatureIdentity.StudentScore.ambient(),
    onBack = onBack,
    toolbar = {
      button("refresh", FluidIcons.Refresh, "Aggiorna", viewModel::refresh)
    },
    isRefreshing = state.isRefreshing,
    onRefresh = viewModel::refresh,
    itemSpacing = 12.dp,
  ) {
    state.currentScore?.let { score ->
      item {
        FeatureHero(
          identity = FeatureIdentity.StudentScore,
          eyebrow = score.label,
          value = score.score.roundToInt().toString(),
          label = "su 100",
          icon = FluidIcons.Insights,
        )
      }
      if (score.components.isNotEmpty()) {
        item { FluidSectionHeader("Componenti") }
        items(score.components, key = { it.title }) { component ->
          FluidMetricTile(
            label = component.title,
            value = "%.1f / %.0f".format(component.value, component.maxValue),
            detail = "Peso ${(component.weight * 100).roundToInt()}%",
            glass = true,
          )
        }
      }
    } ?: item {
      FluidEmptyState(
        title = "Punteggio non disponibile",
        detail = "Il punteggio verrà calcolato dopo il primo aggiornamento dei dati.",
      )
    }

    item { FluidSectionHeader("Azioni") }
    item {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FluidButton(
          text = if (state.isExporting) "Esportando..." else "Esporta punteggio",
          onClick = {
            viewModel.exportPayload { payload ->
              val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, payload)
              }
              allowLeaving()
              context.startActivity(Intent.createChooser(sendIntent, "Condividi punteggio"))
            }
          },
          modifier = Modifier.fillMaxWidth(),
          style = FluidButtonStyle.Filled,
          enabled = state.currentScore != null && !state.isExporting,
          fillWidth = true,
          leading = { FluidIcon(FluidIcons.Share, contentDescription = null) },
        )
        FluidButton(
          text = "Importa dagli appunti",
          onClick = {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clip = clipboard?.primaryClip
            val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString().orEmpty()
            if (text.isNotBlank()) {
              viewModel.importPayload(text, fromClipboard = true)
            } else {
              viewModel.reportEmptyClipboard()
            }
          },
          style = FluidButtonStyle.Tinted,
          fillWidth = true,
        )
      }
    }
    // Subito sotto i tasti, non in fondo alla pagina dopo lo storico: e' la risposta al tocco.
    state.lastMessage?.let { msg ->
      item(key = "student-score:message") {
        FluidInlineMessage(
          message = msg,
          title = "Media studente",
          tone = FluidTone.Warning,
          onDismiss = viewModel::clearMessage,
        )
      }
    }

    if (state.snapshots.size > 1) {
      item { FluidSectionHeader("Storico") }
      fluidGlassGroups(state.snapshots.sortedByDescending { it.computedAtEpochMillis }) { snap ->
        val dateLabel = try {
          val instant = Instant.ofEpochMilli(snap.computedAtEpochMillis)
          DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
            .withZone(ZoneId.systemDefault())
            .format(instant)
        } catch (_: Exception) {
          "—"
        }
        FluidListRow(
          title = "${snap.score.roundToInt()}/100",
          subtitle = snap.label,
          meta = dateLabel,
          tone = FluidTone.Neutral,
        )
      }
    }

  }

  FluidGlassModalPortal(
    item = state.importResult,
    onDismissRequest = viewModel::dismissImport,
    paneTitle = "Confronto punteggio",
  ) { comparison ->
    Box {
      Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Text("Confronto punteggio", style = MaterialTheme.typography.headlineSmall)
        FluidMetricTile(
          label = "Punteggio corrente",
          value = "${comparison.current.score.roundToInt()}/100",
          detail = comparison.current.label,
          tone = FluidTone.Info,
          glass = true,
        )
        FluidMetricTile(
          label = "Punteggio importato",
          value = "${comparison.imported.score.roundToInt()}/100",
          detail = comparison.imported.label,
          tone = FluidTone.Neutral,
          glass = true,
        )
        val diffTone = when {
          comparison.difference > 0 -> FluidTone.Success
          comparison.difference < 0 -> FluidTone.Danger
          else -> FluidTone.Neutral
        }
        FluidMetricTile(
          label = "Differenza",
          value = "${if (comparison.difference >= 0) "+" else ""}${"%.1f".format(comparison.difference)}",
          detail = if (comparison.difference > 0) "In miglioramento" else if (comparison.difference < 0) "In peggioramento" else "Invariato",
          tone = diffTone,
          glass = true,
        )
      }
    }
  }
}
