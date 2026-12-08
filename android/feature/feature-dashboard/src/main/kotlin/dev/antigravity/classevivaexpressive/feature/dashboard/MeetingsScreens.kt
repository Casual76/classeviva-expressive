package dev.antigravity.classevivaexpressive.feature.dashboard

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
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
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalFluidConfirmationState
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PublishAriaPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.VividBadge
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingBooking
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingSlot
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingTeacher
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingsRepository
import dev.antigravity.fluidengine.ui.fluid.FluidAvatar
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationPreset
import dev.antigravity.fluidengine.ui.fluid.FluidFullScreenConfirmation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSheetScaffold
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.FluidDropletActionButton
import dev.antigravity.fluidengine.ui.fluid.fluidExpandOrigin
import dev.antigravity.fluidengine.ui.fluid.fluidSweepOrigin
import dev.antigravity.fluidengine.ui.fluid.icons.CalendarMonth
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Group
import dev.antigravity.fluidengine.ui.fluid.icons.OpenInNew
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.rememberFluidConfirmationState
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ─────────────────────────────────────────────────────────────────────────────
// MEETINGS (COLLOQUI) — Wave 4-B: pass appuntamento, docenti con pillole, due pannelli
// ─────────────────────────────────────────────────────────────────────────────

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

  fun showMessage(message: String) {
    extras.update { it.copy(lastMessage = message) }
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
              // Dopo la prenotazione il foglio si chiude: il pass compare in testa alla pagina.
              if (it.selectedSlot == slot) {
                it.copy(selectedSlot = null, lastMessage = "Colloquio prenotato.")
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
          extras.update { it.copy(selectedBooking = null, lastMessage = "Prenotazione annullata.") }
        }
        .onFailure { error ->
          extras.update { it.copy(lastMessage = error.message ?: "Annullamento colloquio non riuscito.") }
        }
    }
  }

  fun joinSelectedBooking(onUrl: (String) -> Unit) {
    val booking = state.value.selectedBooking ?: return
    joinBooking(booking, onUrl)
  }

  /** «Partecipa» dal pass, senza passare dal foglio della prenotazione. */
  fun joinBooking(booking: MeetingBooking, onUrl: (String) -> Unit) {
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

/** Il colloquio nel calendario del telefono: il foglio di inserimento, gia' compilato. */
private fun Context.addMeetingToCalendar(pass: MeetingPass, onExternalLaunch: () -> Unit): Boolean {
  val start = pass.startEpochMillis ?: return false
  val intent = Intent(Intent.ACTION_INSERT).apply {
    data = CalendarContract.Events.CONTENT_URI
    putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
    pass.endEpochMillis?.let { putExtra(CalendarContract.EXTRA_EVENT_END_TIME, it) }
    putExtra(CalendarContract.Events.TITLE, "Colloquio con ${pass.teacherName}")
    putExtra(
      CalendarContract.Events.DESCRIPTION,
      listOfNotNull(pass.subject, pass.queuePosition?.let { "Posizione: $it" }, pass.joinUrl).joinToString("\n"),
    )
    pass.location?.let { putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
  }
  onExternalLaunch()
  return try {
    startActivity(intent)
    true
  } catch (_: ActivityNotFoundException) {
    false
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
  val groups = remember(state.slots, state.teachers) { groupSlotsByTeacher(state.slots, state.teachers) }
  val passes = remember(state.bookings) { sortedBookings(state.bookings).map { it to meetingPass(it) } }
  val availableCount = groups.sumOf { it.slots.size }
  val rootConfirmation = LocalFluidConfirmationState.current
  val localConfirmation = rememberFluidConfirmationState()
  val confirmation = rootConfirmation ?: localConfirmation

  // Il rettangolo di cio' che si e' toccato: la finestra ci nasce sopra e ci ritorna.
  var meetingOrigin by remember { mutableStateOf<Rect?>(null) }

  PublishAriaPage(
    remember(passes, groups) {
      AriaPublishedPage(
        title = "Colloqui",
        kind = "meetings",
        lines = passes.map { (_, pass) -> "Prenotato: ${pass.teacherName} · ${pass.dayLabel} ${pass.timeLabel} · ${pass.status.label}" } +
          groups.take(10).map { group -> "Disponibile: ${group.name}${group.subject?.let { " ($it)" }.orEmpty()} · ${group.slots.size} orari, il primo ${group.slots.first().meetingSlotLabel()}" },
        untrusted = true,
        suggestions = listOf("Cosa chiedo al colloquio?", "Quale docente conviene vedere?"),
      )
    },
  )

  val onAddToCalendar: (MeetingPass) -> Unit = { pass ->
    if (!context.addMeetingToCalendar(pass, allowLeaving)) {
      viewModel.showMessage("Nessuna app calendario disponibile per salvare il colloquio.")
    }
  }
  val onJoin: (MeetingBooking) -> Unit = { booking ->
    viewModel.joinBooking(booking) { url ->
      allowLeaving()
      context.openUrl(url)
    }
  }

  val bookingsContent: @Composable () -> Unit = {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      FluidSectionHeader("Prenotati")
      passes.forEach { (booking, pass) ->
        var bounds by remember { mutableStateOf<Rect?>(null) }
        MeetingPassCard(
          pass = pass,
          modifier = Modifier.fluidExpandOrigin { bounds = it },
          onOpen = {
            meetingOrigin = bounds
            viewModel.selectBooking(booking)
          },
          onJoin = if (pass.joinUrl != null) ({ onJoin(booking) }) else null,
          onAddToCalendar = if (pass.startEpochMillis != null) ({ onAddToCalendar(pass) }) else null,
        )
      }
    }
  }
  val availableContent: @Composable () -> Unit = {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      FluidSectionHeader("Disponibili")
      groups.forEach { group ->
        MeetingTeacherCard(
          group = group,
          onSlot = { slot, bounds ->
            meetingOrigin = bounds
            viewModel.selectSlot(slot)
          },
        )
      }
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val twoPane = maxWidth >= 840.dp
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
      contentMaxWidth = if (twoPane) 1200.dp else FluidScreenDefaults.ContentMaxWidth,
    ) {
      item(key = "meetings:hero") {
        FeatureHero(
          identity = FeatureIdentity.Meetings,
          eyebrow = "Colloqui",
          value = availableCount.toString(),
          label = if (availableCount == 1) "orario libero" else "orari liberi",
          icon = FluidIcons.Group,
          trailing = {
            if (state.bookings.isNotEmpty()) {
              VividBadge(if (state.bookings.size == 1) "1 PRENOTATO" else "${state.bookings.size} PRENOTATI")
            }
          },
        )
      }
      state.lastMessage?.let { message ->
        item(key = "meetings:message") {
          FluidInlineMessage(message = message, title = "Colloqui", onDismiss = viewModel::clearMessage)
        }
      }
      if (twoPane && (passes.isNotEmpty() || groups.isNotEmpty())) {
        // Tablet: le disponibilita' a sinistra, i pass a destra, uno accanto all'altro.
        item(key = "meetings:two-pane") {
          Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1.2f)) {
              if (groups.isNotEmpty()) availableContent() else FluidEmptyState("Nessun orario libero", "Quando i docenti aprono i ricevimenti li trovi qui.")
            }
            Column(modifier = Modifier.weight(1f)) {
              if (passes.isNotEmpty()) bookingsContent() else FluidEmptyState("Nessuna prenotazione", "Scegli un orario a sinistra per prenotare.")
            }
          }
        }
      } else {
        if (passes.isNotEmpty()) item(key = "meetings:bookings") { bookingsContent() }
        if (groups.isNotEmpty()) item(key = "meetings:available") { availableContent() }
      }

      if (state.bookings.isEmpty() && groups.isEmpty() && !state.isRefreshing) {
        item(key = "meetings:empty") {
          FluidEmptyState(
            title = "Nessun colloquio disponibile",
            detail = "Quando i docenti aprono i ricevimenti li trovi qui, insieme ai colloqui che hai prenotato.",
          )
        }
        item(key = "meetings:portal") {
          FluidButton(
            text = "Apri portale colloqui",
            onClick = { allowLeaving(); context.openUrl(viewModel.portalUrl()) },
            style = FluidButtonStyle.Tinted,
            fillWidth = true,
            leading = { FluidIcon(FluidIcons.OpenInNew, contentDescription = null) },
          )
        }
      }
      item(key = "meetings:aria") { AskAriaButton() }
    }

    // Portali, non sheet: dichiarati sempre, cosi' la chiusura resta un'animazione e non uno smontaggio.
    FluidGlassModalPortal(
      item = state.selectedBooking,
      onDismissRequest = viewModel::dismissSelection,
      origin = { meetingOrigin },
      paneTitle = "Prenotazione colloquio",
    ) { booking ->
      val pass = meetingPass(booking)
      FluidSheetScaffold(
        title = pass.teacherName,
        message = listOfNotNull(
          booking.slot.meetingSlotLabel(),
          pass.location,
          pass.queuePosition?.let { "Posizione in coda: $it" },
        ).joinToString("\n"),
        actions = {
          if (pass.joinUrl != null) {
            FluidButton(
              text = "Partecipa",
              onClick = { onJoin(booking) },
              style = FluidButtonStyle.Filled,
              fillWidth = true,
              leading = { FluidIcon(FluidIcons.OpenInNew, contentDescription = null) },
            )
          }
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
      val teacher = state.teachers.firstOrNull { it.id == slot.teacherId }
      FluidSheetScaffold(
        title = teacher?.name ?: "Docente",
        message = listOfNotNull(slot.meetingSlotLabel(), slot.location?.takeIf(String::isNotBlank)).joinToString("\n"),
        icon = { FluidAvatar(name = teacher?.name ?: "Docente", size = 44.dp) },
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

/**
 * Il pass di un colloquio prenotato: chi, quando, dove sei in coda, e le due cose da fare
 * — entrare e segnarlo in calendario — senza aprire niente prima.
 */
@Composable
private fun MeetingPassCard(
  pass: MeetingPass,
  modifier: Modifier,
  onOpen: () -> Unit,
  onJoin: (() -> Unit)?,
  onAddToCalendar: (() -> Unit)?,
) {
  FluidCard(modifier = modifier.fillMaxWidth(), highlighted = true, glass = true, onClick = onOpen) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      FluidAvatar(name = pass.teacherName, size = 48.dp)
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(pass.teacherName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        pass.subject?.let {
          Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      FluidStatusBadge(pass.status.label.uppercase(), tone = pass.status.tone)
    }
    Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(pass.dayLabel, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
      Text(
        text = listOfNotNull(pass.timeLabel.takeIf(String::isNotBlank), pass.location).joinToString(" · "),
        style = MaterialTheme.typography.bodyLarge,
      )
      pass.queuePosition?.let {
        Text(
          text = "Posizione in coda: $it",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.primary,
        )
      }
    }
    if (onJoin != null || onAddToCalendar != null) {
      Row(modifier = Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onJoin != null) {
          FluidButton(
            text = "Partecipa",
            onClick = onJoin,
            style = FluidButtonStyle.Filled,
            size = FluidButtonSize.Small,
            leading = { FluidIcon(FluidIcons.OpenInNew, contentDescription = null) },
          )
        }
        if (onAddToCalendar != null) {
          FluidButton(
            text = "Aggiungi al calendario",
            onClick = onAddToCalendar,
            style = FluidButtonStyle.Tinted,
            size = FluidButtonSize.Small,
            leading = { FluidIcon(FluidIcons.CalendarMonth, contentDescription = null) },
          )
        }
      }
    }
  }
}

/** Un docente con i suoi orari liberi come pillole: un tocco su un orario e si prenota. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MeetingTeacherCard(
  group: MeetingTeacherGroup,
  onSlot: (MeetingSlot, Rect?) -> Unit,
) {
  FluidCard(modifier = Modifier.fillMaxWidth(), glass = true) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      FluidAvatar(name = group.name, key = group.teacherId, size = 40.dp)
      Column(modifier = Modifier.weight(1f)) {
        Text(group.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        group.subject?.let {
          Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }
    FlowRow(
      modifier = Modifier.padding(top = 10.dp),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      group.slots.forEach { slot ->
        var bounds by remember { mutableStateOf<Rect?>(null) }
        FluidChip(
          label = slot.pillLabel(),
          selected = false,
          onClick = { onSlot(slot, bounds) },
          modifier = Modifier.fluidExpandOrigin { bounds = it },
        )
      }
    }
  }
}
