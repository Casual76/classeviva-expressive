package dev.antigravity.classevivaexpressive.feature.communications

import dev.antigravity.classevivaexpressive.core.designsystem.theme.SchoolFilePicker
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PaintedChips
import dev.antigravity.classevivaexpressive.core.designsystem.theme.listPaneSearchBehavior
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.classevivaexpressive.core.designsystem.theme.AriaPublishedPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAriaOpener
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalFluidConfirmationState
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalSchoolFileViewer
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PublishAriaPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SchoolViewerFile
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.designsystem.theme.lastSyncLabel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.noticeMessage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.stuckSectionNote
import dev.antigravity.classevivaexpressive.core.designsystem.theme.toFluid
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.NoteDetail
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardActionType
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.classevivaexpressive.core.domain.model.UnknownReply
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardReply
import dev.antigravity.classevivaexpressive.core.domain.model.signPending
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import dev.antigravity.fluidengine.ui.fluid.FluidAvatar
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationPreset
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidDetailContent
import dev.antigravity.fluidengine.ui.fluid.FluidDetailPlaceholder
import dev.antigravity.fluidengine.ui.fluid.FluidFileChip
import dev.antigravity.fluidengine.ui.fluid.FluidFileStatus
import dev.antigravity.fluidengine.ui.fluid.FluidFileTile
import dev.antigravity.fluidengine.ui.fluid.FluidFilter
import dev.antigravity.fluidengine.ui.fluid.FluidFilterChips
import dev.antigravity.fluidengine.ui.fluid.FluidFilterMode
import dev.antigravity.fluidengine.ui.fluid.FluidFilterSelection
import dev.antigravity.fluidengine.ui.fluid.FluidFullScreenConfirmation
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroup
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupItem
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonGroupSeparator
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGlassGroupMaxRows
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassTabs
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidInputErrorPill
import dev.antigravity.fluidengine.ui.fluid.FluidListDetailScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidLiveDot
import dev.antigravity.fluidengine.ui.fluid.FluidMotion
import dev.antigravity.fluidengine.ui.fluid.FluidNotification
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSectionIndex
import dev.antigravity.fluidengine.ui.fluid.FluidSectionSelectionMotion
import dev.antigravity.fluidengine.ui.fluid.FluidSwipeAction
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.FluidWebContent
import dev.antigravity.fluidengine.ui.fluid.FluidWebResponse
import dev.antigravity.fluidengine.ui.fluid.FluidWebSizing
import dev.antigravity.fluidengine.ui.fluid.LocalFluidMotionPolicy
import dev.antigravity.fluidengine.ui.fluid.LocalFluidNotificationHostState
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.FluidDropletActionButton
import dev.antigravity.fluidengine.ui.fluid.asContextAction
import dev.antigravity.fluidengine.ui.fluid.fluidExpandOrigin
import dev.antigravity.fluidengine.ui.fluid.fluidGlassGroups
import dev.antigravity.fluidengine.ui.fluid.fluidSweepOrigin
import dev.antigravity.fluidengine.ui.fluid.fluidSwipeActions
import dev.antigravity.fluidengine.ui.fluid.icons.AttachFile
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.Campaign
import dev.antigravity.fluidengine.ui.fluid.icons.Check
import dev.antigravity.fluidengine.ui.fluid.icons.CheckCircle
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.Edit
import dev.antigravity.fluidengine.ui.fluid.icons.Event
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Forum
import dev.antigravity.fluidengine.ui.fluid.icons.Gavel
import dev.antigravity.fluidengine.ui.fluid.icons.MarkEmailRead
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.Send
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.fluid.rememberFluidConfirmationState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSelectionState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidSwipeState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidWebContentState
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidSelectionLabels
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidSelectionLeading
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarPlacement
import dev.antigravity.fluidengine.ui.fluid.toolbar.selectButton
import dev.antigravity.fluidengine.ui.fluid.toolbar.selection
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidSyncNotice
import dev.antigravity.fluidengine.ui.theme.FluidTone
import dev.antigravity.fluidengine.ui.theme.FluidToneTile
import java.net.URI
import kotlinx.coroutines.launch
import org.jsoup.Jsoup
import org.jsoup.safety.Safelist

// Identita' delle schede: sono anche nelle chiavi salvate dei deep link, quindi non cambiano col
// nome mostrato («Circolari»).
private const val TAB_BOARD = "Comunicazioni"
private const val TAB_NOTES = "Note"

/** Le parole della selezione, al femminile: si scelgono circolari. */
private val boardSelectionLabels = FluidSelectionLabels(
  none = "0 selezionate",
  count = { if (it == 1) "1 selezionata" else "$it selezionate" },
  all = "Tutte selezionate",
  allBut = { "Tutte tranne $it" },
  allShort = "Tutte",
  allButShort = { "Tutte −$it" },
  selectAll = "Seleziona tutte",
  deselectAll = "Deseleziona tutte",
)

private val boardFilterIds = listOf(FILTER_ALL, FILTER_UNREAD, FILTER_TODO, FILTER_ATTACHMENTS)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommunicationsRoute(
  initialTab: String = "board",
  initialCommunicationPubId: String? = null,
  initialCommunicationEvtCode: String? = null,
  initialNoteId: String? = null,
  initialNoteCategoryCode: String? = null,
  modifier: Modifier = Modifier,
  onBack: (() -> Unit)? = null,
  viewModel: CommunicationsViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val communicationsStuckSince by viewModel.stuckSince.collectAsStateWithLifecycle()
  val context = androidx.compose.ui.platform.LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  var selectedTab by rememberSaveable { mutableStateOf(tabFromRoute(initialTab)) }
  var selectedFilter by rememberSaveable { mutableStateOf(FILTER_ALL) }
  var noteFilter by rememberSaveable { mutableStateOf(NOTE_FILTER_ALL) }
  var boardQuery by rememberSaveable { mutableStateOf("") }
  var noteQuery by rememberSaveable { mutableStateOf("") }
  var selecting by rememberSaveable { mutableStateOf(false) }
  val selection = rememberFluidSelectionState<String>()
  val rootConfirmation = LocalFluidConfirmationState.current
  val localConfirmation = rememberFluidConfirmationState()
  val confirmation = rootConfirmation ?: localConfirmation
  val onSent: (String) -> Unit = { message ->
    confirmation.show(title = message, preset = FluidConfirmationPreset.Sent)
  }
  fun stopSelecting() {
    selecting = false
    selection.clear()
  }
  // Il rettangolo della riga toccata, in coordinate radice: e' da li' che il pop-up si espande.
  // Un deep link non passa da nessuna riga e lo lascia null, e il modale apre dal centro.
  var detailOrigin by remember { mutableStateOf<Rect?>(null) }
  val notificationHostState = LocalFluidNotificationHostState.current
  val launchRequest = remember(
    initialTab,
    initialCommunicationPubId,
    initialCommunicationEvtCode,
    initialNoteId,
    initialNoteCategoryCode,
  ) {
    communicationsLaunchRequest(
      initialTab = initialTab,
      communicationPubId = initialCommunicationPubId,
      communicationEvtCode = initialCommunicationEvtCode,
      noteId = initialNoteId,
      noteCategoryCode = initialNoteCategoryCode,
    )
  }
  var launchRequestConsumed by rememberSaveable(launchRequest.stableKey) { mutableStateOf(false) }

  LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
    viewModel.cancelPendingListDetail()
  }

  // Route and deep-link arguments are launch intents, not durable UI state. Persisting the consumed
  // bit prevents an already-dismissed detail from reopening after configuration/process restore.
  LaunchedEffect(launchRequest.stableKey, launchRequestConsumed) {
    if (launchRequestConsumed) return@LaunchedEffect
    if (selectedTab != launchRequest.tab) viewModel.dismissDetail()
    selectedTab = launchRequest.tab
    stopSelecting()
    when (launchRequest) {
      is CommunicationsLaunchRequest.Communication -> {
        viewModel.openCommunication(launchRequest.pubId, launchRequest.evtCode)
      }
      is CommunicationsLaunchRequest.Note -> {
        viewModel.openNote(launchRequest.id, launchRequest.categoryCode)
      }
      is CommunicationsLaunchRequest.Tab -> Unit
    }
    launchRequestConsumed = true
  }

  LaunchedEffect(state.lastMessage) {
    val feedback = state.lastMessage
    if (feedback != null) {
      if (feedback.text.isNotBlank() && !(confirmation.visible && feedback.text == confirmation.title)) {
        notificationHostState?.show(
          FluidNotification(
            id = "communications:${feedback.kind}:${feedback.text.hashCode()}",
            title = when (feedback.kind) {
              CommunicationsMessageKind.Error -> "Problema con la bacheca"
              CommunicationsMessageKind.Success -> "Bacheca aggiornata"
              CommunicationsMessageKind.Info -> "Bacheca"
            },
            message = feedback.text,
            tone = feedback.kind.toFluidNotificationTone(),
            durationMillis = if (feedback.kind == CommunicationsMessageKind.Error) 7_000L else 4_500L,
          ),
        )
      }
      viewModel.clearMessage()
    }
  }

  val schoolFileViewer = LocalSchoolFileViewer.current
  LaunchedEffect(state.pendingOpenAttachment, schoolFileViewer) {
    val pending = state.pendingOpenAttachment ?: return@LaunchedEffect
    if (schoolFileViewer != null) {
      schoolFileViewer.open(
        SchoolViewerFile(
          uri = pending.uri,
          name = pending.fileName,
          mimeType = pending.mimeType,
          sizeBytes = pending.sizeBytes,
          identity = pending.identity,
          revision = pending.revision,
        ),
      )
      viewModel.clearPendingUri()
      return@LaunchedEffect
    }
    val uri = pending.uri
    val resolvedType = pending.mimeType
      ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()
      ?: "*/*"
    val intent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, resolvedType)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    allowLeaving()
    runCatching {
      context.startActivity(intent)
    }.recoverCatching {
      context.startActivity(Intent.createChooser(intent, "Apri allegato"))
    }.onSuccess {
      viewModel.clearPendingUri()
    }.onFailure { error ->
      viewModel.reportAttachmentOpenFailure(error)
    }
  }

  SchoolFilePicker(viewModel.uploadChoice.value?.first, arrayOf("*/*"), "allegato", viewModel::upload)

  PublishAriaPage(
    remember(state.selectedCommunication, state.selectedNote) {
      val comm = state.selectedCommunication
      val note = state.selectedNote
      when {
        comm != null -> AriaPublishedPage(
          title = comm.communication.title,
          kind = "communication_detail",
          address = "classevivaexpressive://open/communications?tab=board&pubId=${Uri.encode(comm.communication.pubId)}&evtCode=${Uri.encode(comm.communication.evtCode)}",
          lines = listOfNotNull(
            comm.communication.date.takeIf(String::isNotBlank)?.let { "Data: $it" },
            comm.communication.sender.takeIf(String::isNotBlank)?.let { "Mittente: $it" },
            comm.content.takeIf(String::isNotBlank)?.take(1200)
              ?: comm.communication.contentPreview.takeIf(String::isNotBlank)?.take(1200),
          ),
          untrusted = true,
        )
        note != null -> AriaPublishedPage(
          title = note.note.title.ifBlank { note.note.categoryLabel },
          kind = "note_detail",
          address = "classevivaexpressive://open/notes?noteId=${Uri.encode(note.note.id)}&categoryCode=${Uri.encode(note.note.categoryCode)}",
          lines = listOfNotNull(
            note.note.date.takeIf(String::isNotBlank)?.let { "Data: $it" },
            note.note.author.takeIf(String::isNotBlank)?.let { "Docente: $it" },
            note.content.takeIf(String::isNotBlank)?.take(1200)
              ?: note.note.contentPreview.takeIf(String::isNotBlank)?.take(1200),
          ),
          untrusted = true,
        )
        else -> null
      }
    },
  )

  val filteredCommunications = remember(state.communications, selectedFilter, boardQuery) {
    state.communications.filter { communication ->
      matchesBoardFilter(communication, selectedFilter) && matchesArchiveSearch(
        boardQuery, communication.title, communication.contentPreview, communication.sender, communication.category,
      )
    }
  }
  val noteSummaryCounts = remember(state.notes) { noteSummary(state.notes) }
  val noteOptions = remember(noteSummaryCounts) { noteFilterOptions(noteSummaryCounts) }
  // Una pillola che si spegne (l'ultima nota grave letta... o tolta) non lascia un filtro invisibile acceso.
  val activeNoteFilter = noteFilter.takeIf { id -> noteOptions.any { it.first == id } } ?: NOTE_FILTER_ALL
  val filteredNotes = remember(state.notes, activeNoteFilter, noteQuery) {
    state.notes.filter { note ->
      matchesNoteFilter(note, activeNoteFilter) && matchesArchiveSearch(
        noteQuery, note.title, note.contentPreview, note.author, note.categoryLabel,
      )
    }
  }
  val boardCounts = remember(state.communications) { boardFilterCounts(state.communications) }
  val commonSender = remember(state.communications) { dominantSender(state.communications) }
  val visibleUnreadIds = remember(filteredCommunications) {
    filteredCommunications.filterNot(Communication::read).mapTo(mutableSetOf(), Communication::id)
  }
  val chosenIds = selection.chosenAmong(visibleUnreadIds)
  LaunchedEffect(visibleUnreadIds, selection.mode) {
    if (selection.settleOn(visibleUnreadIds)) stopSelecting()
  }
  val totalUnreadCount = boardCounts.unread
  val boardSections = remember(filteredCommunications) {
    archiveMonthSections(filteredCommunications, Communication::date)
  }
  val noteSections = remember(filteredNotes) {
    archiveMonthSections(filteredNotes, Note::date)
  }
  // Vale per le circolari: le note sono un'altra sezione del registro.
  val stuckSince = communicationsStuckSince.takeIf { selectedTab == TAB_BOARD }
  val includeSyncNotice = state.syncStatus.noticeMessage() != null || stuckSince != null
  val includeNoteSummary = state.notes.isNotEmpty()
  val listState = rememberLazyListState()
  val listScope = rememberCoroutineScope()
  val railSettleOffsetPx = with(LocalDensity.current) { 10.dp.roundToPx() }
  val sectionAnchors = remember(selectedTab, boardSections, noteSections, includeSyncNotice, includeNoteSummary, selectedFilter) {
    if (selectedTab == TAB_BOARD) {
      communicationSectionAnchors(
        sections = boardSections,
        includeUnreadAnchor = selectedFilter == FILTER_ALL,
        groupSize = FluidGlassGroupMaxRows,
        includeSyncNotice = includeSyncNotice,
      )
    } else {
      noteSectionAnchors(
        sections = noteSections,
        groupSize = FluidGlassGroupMaxRows,
        includeSyncNotice = includeSyncNotice,
        includeSummaryRow = includeNoteSummary,
      )
    }
  }
  val activeSectionKey by remember(listState, sectionAnchors) {
    derivedStateOf {
      sectionAnchors.lastOrNull { it.itemIndex <= listState.firstVisibleItemIndex }?.key
        ?: sectionAnchors.firstOrNull()?.key
    }
  }

  val titleFacets = remember(state.communications, state.notes) {
    buildCommunicationsFacets(state.communications, state.notes)
  }

  // Su uno schermo largo la circolare si legge accanto all'elenco invece che in un pop-up sopra:
  // lo decide lo scaffold misurando, e lo sa anche il resto della pagina — le righe mostrano quale
  // e' aperta, e i pop-up restano spenti finche' c'e' un pannello a fare il loro lavoro.
  // Salvato, non solo ricordato: tornando alla pagina il primo fotogramma sa gia' se c'e' il pannello,
  // e una cosa gia' scelta non passa per il pop-up del telefono prima di finire accanto.
  var twoPane by rememberSaveable { mutableStateOf(false) }
  var confirmFile by remember(state.selectedCommunication) { mutableStateOf<CommunicationDetail?>(null) }
  val onUpload: (CommunicationDetail) -> Unit = { current ->
    if (current.verifyFile) confirmFile = current else viewModel.beginUpload(current)
  }
  confirmFile?.let { current ->
    FluidAlert(
      onDismissRequest = { confirmFile = null }, title = "Scegliere di nuovo il file?",
      message = "Il primo file potrebbe essere arrivato. Se lo invii di nuovo, la scuola potrebbe riceverlo due volte.",
      actions = listOf(
        FluidAlertAction("Annulla", { confirmFile = null }),
        FluidAlertAction("Scegli file", {
          confirmFile = null
          viewModel.beginUpload(current.copy(fileConfirmed = true))
        }),
      ),
    )
  }
  // Su due pannelli indietro chiude prima la circolare aperta accanto, come sul telefono chiude il
  // pop-up: solo dall'elenco si esce dalla bacheca.
  BackHandler(
    enabled = twoPane && (state.selectedCommunication != null || state.selectedNote != null),
    onBack = viewModel::dismissDetail,
  )
  Box(modifier = modifier.fillMaxSize()) {
    FluidListDetailScaffold(
      ambient = FeatureIdentity.Communications.ambient(),
      modifier = Modifier.fillMaxSize(),
      list = { isTwoPane ->
        if (twoPane != isTwoPane) twoPane = isTwoPane
        FluidScreen(
          modifier = Modifier.fillMaxWidth(),
          title = "Bacheca",
          ambient = FeatureIdentity.Communications.ambient(),
          // Con la bacheca ferma «Aggiornato adesso» parlerebbe delle altre sezioni.
          subtitle = state.syncStatus.lastSyncLabel().takeIf { stuckSince == null },
          titleFacets = titleFacets,
          onBack = onBack,
          toolbar = {
            // «Seleziona» e «Fine» sono lo stesso vetro, e la barra delle schede diventa la capsula dell'azione:
            // niente compare dal niente. Uscire con indietro lo fa gia' la selezione.
            if (selecting) {
              selection(
                state = selection,
                count = chosenIds.size,
                onSelectAll = if (visibleUnreadIds.isEmpty()) null else ({ selection.selectAllOf(visibleUnreadIds) }),
                onDone = ::stopSelecting,
                labels = boardSelectionLabels,
              ) {
                button(
                  id = "mark-selection-read",
                  icon = FluidIcons.MarkEmailRead,
                  label = "Segna lette",
                  onClick = { viewModel.markSelectedAsRead(chosenIds) },
                  placement = FluidToolbarPlacement.BottomBar,
                  enabled = chosenIds.isNotEmpty() && !state.isSubmittingAction,
                  caption = "Segna lette",
                )
              }
            } else {
              sync(status = state.syncStatus.toFluid(), onRetry = viewModel::refresh)
              button("refresh", FluidIcons.Refresh, "Aggiorna", viewModel::refresh)
              // «Segna tutte lette» era un chip solitario sopra l'elenco, una riga intera per un gesto che
              // serve di rado: ora e' un'icona accanto a «Seleziona», e solo quando c'e' qualcosa da segnare.
              if (selectedTab == TAB_BOARD && totalUnreadCount > 0) {
                button(
                  id = "mark-all-read",
                  icon = FluidIcons.MarkEmailRead,
                  label = "Segna tutte lette",
                  onClick = viewModel::markAllAsRead,
                  enabled = !state.isSubmittingAction,
                )
                selectButton(
                  onClick = {
                    viewModel.dismissDetail()
                    selecting = true
                  },
                  // Senza, la parola segue la lingua del telefono: l'app e' in italiano.
                  label = boardSelectionLabels.select,
                  enabled = !state.isSubmittingAction,
                )
              }
            }
          },
          search = FluidSearchSpec(
            query = if (selectedTab == TAB_BOARD) boardQuery else noteQuery,
            onQueryChange = { if (selectedTab == TAB_BOARD) boardQuery = it else noteQuery = it },
            placement = FluidSearchPlacement.TopBar,
            // Nel pannello stretto accanto alla circolare la lente: il campo aperto lasciava un vuoto per il titolo
            // agganciato prima del pallino della sincronizzazione.
            behavior = listPaneSearchBehavior(isTwoPane, if (selectedTab == TAB_BOARD) boardQuery else noteQuery),
            prompt = if (selectedTab == TAB_BOARD) "Cerca circolari" else "Cerca note",
          ),
          isRefreshing = state.isRefreshing,
          onRefresh = viewModel::refresh,
          itemSpacing = 14.dp,
          listState = listState,
          overlay = { backdrop ->
            FluidSectionIndex(
              sections = sectionAnchors,
              activeSectionKey = activeSectionKey,
              visible = sectionAnchors.size >= 3 &&
                (listState.canScrollBackward || listState.canScrollForward),
              backdrop = backdrop,
              modifier = Modifier.align(Alignment.CenterEnd),
              onSelectSection = { anchor, motion ->
                listScope.launch {
                  listState.stopScroll()
                  val currentIndex = listState.firstVisibleItemIndex
                  val nearby = kotlin.math.abs(anchor.itemIndex - currentIndex) <= 8
                  if (motion == FluidSectionSelectionMotion.Animated && nearby) {
                    listState.animateScrollToItem(anchor.itemIndex)
                  } else {
                    listState.scrollToItem(anchor.itemIndex, railSettleOffsetPx)
                    if (motion == FluidSectionSelectionMotion.Animated) {
                      listState.animateScrollToItem(anchor.itemIndex)
                    }
                  }
                }
              },
            )
          },
        ) {
          // Whatever the sync could not deliver, said where the missing data would have been. Reserved
          // only when there is something to say, so an ordinary page keeps its first item at the top.
          if (includeSyncNotice) {
            // Una voce sola, perche' l'indice dei mesi conta le voci che lo precedono.
            item {
              Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                FluidSyncNotice(status = state.syncStatus.toFluid(), onRetry = viewModel::refresh)
                stuckSince?.let { FluidSectionFootnote(stuckSectionNote("Bacheca aggiornata", it)) }
              }
            }
          }
          // Una sola barra di schede in cima. Il vecchio «Centro messaggi» (un banner alto con il numero
          // delle non lette, anche quando era zero) e la seconda barra di filtri impilata sotto spingevano
          // la prima circolare a meta' schermo: il conteggio ora sta nella scheda e nelle pillole.
          item(key = "communications:tabs") {
            FluidGlassTabs(
              label = { tabLabel(it, totalUnreadCount, noteSummaryCounts.unread) },
              options = listOf(TAB_BOARD, TAB_NOTES),
              selected = selectedTab,
              onSelect = {
                if (selectedTab != it) {
                  stopSelecting()
                  // La circolare aperta accanto non resta sotto la scheda Note (ne' la nota sotto
                  // Circolari): il pannello, e quello che Aria legge, seguono la scheda.
                  viewModel.dismissDetail()
                }
                selectedTab = it
              },
            )
          }
          if (selectedTab == TAB_BOARD) {
            item(key = "board:filters") {
              FluidFilterChips(
                filters = boardFilterIds.map { id ->
                  FluidFilter(
                    id = id,
                    label = boardFilterLabel(id, boardCounts),
                    icon = if (id == FILTER_ATTACHMENTS) FluidIcons.AttachFile else null,
                  )
                },
                selection = FluidFilterSelection.of(selectedFilter),
                onChange = { selection -> selectedFilter = selection.selected.firstOrNull() ?: FILTER_ALL },
                mode = FluidFilterMode.Single,
                label = "Filtri",
                modifier = Modifier.fillMaxWidth(),
              )
            }
            if (filteredCommunications.isEmpty()) {
              item(key = "board:empty") {
                CompactEmptyLine(
                  when {
                    boardQuery.isNotBlank() -> "Nessun risultato"
                    selectedFilter == FILTER_UNREAD -> "Tutto letto"
                    selectedFilter == FILTER_TODO -> "Niente da fare"
                    selectedFilter == FILTER_ATTACHMENTS -> "Nessun allegato"
                    else -> "Nessuna circolare"
                  },
                )
              }
            } else {
              boardSections.forEach { section ->
                item(
                  key = "communication-month:${section.key}",
                  contentType = "archive-month-header",
                ) {
                  FluidSectionHeader(section.label)
                }
                // Un mese e' un pannello, non venti pannelli: il vetro va sul contenitore, e il gruppo e'
                // un item solo con il mese intero dentro.
                fluidGlassGroups(
                  items = section.items,
                  key = "communication-month-group:${section.key}",
                ) { communication ->
                  CommunicationRow(
                    communication = communication,
                    commonSender = commonSender,
                    selecting = selecting,
                    checked = communication.id in chosenIds,
                    isSubmitting = state.isSubmittingAction,
                    shownAside = twoPane && state.selectedCommunication?.communication?.id == communication.id,
                    twoPane = twoPane,
                    attachmentTransfers = state.attachmentTransfers,
                    onToggle = { selection.toggle(communication.id) },
                    onOpen = { bounds ->
                      detailOrigin = bounds
                      viewModel.openCommunication(communication.pubId, communication.evtCode)
                    },
                    onAcknowledge = {
                      detailOrigin = null
                      viewModel.acknowledgeFromList(communication.pubId, communication.evtCode, onSent)
                    },
                    onMarkRead = { viewModel.markCommunicationRead(communication.id) },
                    onShare = { allowLeaving(); shareCommunication(context, communication) },
                    onOpenAttachment = { attachment -> viewModel.openAttachment(attachment, context) },
                  )
                }
              }
            }
          } else {
            if (includeNoteSummary) {
              // Il riepilogo delle note e' anche il loro filtro: quante sono, quante nuove, quante gravi.
              item(key = "notes:summary") {
                FluidFilterChips(
                  filters = noteOptions.map { (id, label) -> FluidFilter(id = id, label = label) },
                  selection = FluidFilterSelection.of(activeNoteFilter),
                  onChange = { selection -> noteFilter = selection.selected.firstOrNull() ?: NOTE_FILTER_ALL },
                  mode = FluidFilterMode.Single,
                  label = "Filtri",
                  modifier = Modifier.fillMaxWidth(),
                )
              }
            }
            if (filteredNotes.isEmpty()) {
              item(key = "notes:empty") {
                CompactEmptyLine(
                  when {
                    noteQuery.isNotBlank() -> "Nessun risultato"
                    activeNoteFilter == NOTE_FILTER_UNREAD -> "Tutto letto"
                    else -> "Nessuna nota"
                  },
                )
              }
            } else {
              noteSections.forEach { section ->
                item(
                  key = "note-month:${section.key}",
                  contentType = "archive-month-header",
                ) {
                  FluidSectionHeader(section.label)
                }
                fluidGlassGroups(
                  items = section.items,
                  key = "note-month-group:${section.key}",
                ) { note ->
                  NoteRow(
                    note = note,
                    shownAside = twoPane && state.selectedNote?.note?.id == note.id,
                    twoPane = twoPane,
                    onOpen = { bounds ->
                      detailOrigin = bounds
                      viewModel.openNote(note.id, note.categoryCode)
                    },
                    onShare = { allowLeaving(); shareNote(context, note) },
                  )
                }
              }
            }
          }
        }
      },
      detail = {
        CommunicationsDetailPane(
          state = state,
          order = { item ->
            when (item) {
              is CommunicationsPaneItem.Board ->
                filteredCommunications.indexOfFirst { it.id == item.detail.communication.id }
              is CommunicationsPaneItem.NoteItem ->
                filteredNotes.indexOfFirst { it.id == item.detail.note.id }
              null -> null
            }?.takeIf { it >= 0 }
          },
          viewModel = viewModel,
          context = context,
          onUpload = onUpload,
          onSent = onSent,
        )
      },
    )

    // Il portale conserva il dettaglio durante l'animazione di uscita e si disegna sull'host radice sopra la tab bar.
    FluidGlassModalPortal(
      item = state.selectedCommunication.takeIf { !twoPane },
      onDismissRequest = viewModel::dismissDetail,
      origin = { detailOrigin },
      paneTitle = "Dettaglio comunicazione",
      footer = { AskAriaFooter() },
    ) { detail ->
      CommunicationDetailContent(
        detail = detail,
        state = state,
        viewModel = viewModel,
        context = context,
        onUpload = onUpload,
        onSent = onSent,
      )
    }

    FluidGlassModalPortal(
      item = state.selectedNote.takeIf { !twoPane },
      onDismissRequest = viewModel::dismissDetail,
      origin = { detailOrigin },
      paneTitle = "Dettaglio nota",
      footer = { AskAriaFooter() },
    ) { noteDetail ->
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        NoteDetailHeader(note = noteDetail.note)
        Text(noteDetail.content, style = MaterialTheme.typography.bodyLarge)
      }
    }

    if (rootConfirmation == null) {
      FluidFullScreenConfirmation(state = localConfirmation)
    }
  }
}

@Composable
private fun AskAriaFooter() {
  val openAria = LocalAriaOpener.current ?: return
  FluidButton(
    text = "Chiedi ad Aria",
    onClick = openAria,
    style = FluidButtonStyle.Tinted,
    fillWidth = true,
    leading = { FluidIcon(FluidIcons.AutoAwesome, contentDescription = null) },
    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
  )
}

/** Uno stato vuoto di una riga: dice cosa manca, non come funziona la bacheca. */
@Composable
private fun CompactEmptyLine(text: String) {
  Text(
    text = text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = TextAlign.Center,
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 24.dp),
  )
}

/** Il nome della scheda, col numero delle non lette quando ce ne sono. */
internal fun tabLabel(tab: String, unreadCommunications: Int, unreadNotes: Int): String = when (tab) {
  TAB_NOTES -> if (unreadNotes > 0) "Note ($unreadNotes)" else "Note"
  else -> if (unreadCommunications > 0) "Circolari ($unreadCommunications)" else "Circolari"
}

/** Un titolo di riga: in grassetto finche' non e' letto, normale dopo (come in una casella di posta). */
private fun rowTitle(text: String, unread: Boolean): AnnotatedString =
  if (unread) {
    AnnotatedString(text)
  } else {
    AnnotatedString(text, spanStyle = SpanStyle(fontWeight = FontWeight.Normal))
  }

/**
 * Una circolare nell'elenco, letta come una mail: data (e mittente, se distingue), titolo, due righe
 * di anteprima. Il pallino primario dice «non letta»; il badge ambra solo cosa la circolare chiede di
 * fare; la pillola graffetta apre subito il primo allegato. Scorrendo a destra si segna letta (o si
 * firma, se la circolare chiede una firma ancora aperta), a sinistra si condivide.
 */
@Composable
private fun CommunicationRow(
  communication: Communication,
  commonSender: String?,
  selecting: Boolean,
  checked: Boolean,
  isSubmitting: Boolean,
  shownAside: Boolean,
  twoPane: Boolean,
  attachmentTransfers: Map<String, AttachmentTransfer>,
  onToggle: () -> Unit,
  onOpen: (Rect?) -> Unit,
  onAcknowledge: () -> Unit,
  onMarkRead: () -> Unit,
  onShare: () -> Unit,
  onOpenAttachment: (RemoteAttachment) -> Unit,
) {
  var rowBounds by remember { mutableStateOf<Rect?>(null) }
  val attachments = remember(communication) { communication.allAttachments() }
  val openable = remember(attachments) { attachments.filter { it.isOpenable() } }
  val actionLabel = communicationBadgeLabel(communication)
  val unread = !communication.read
  val scheme = MaterialTheme.colorScheme
  val startAction = when {
    selecting -> null
    // Firmare e' una risposta alla scuola, non una conferma di lettura: lo scorrimento la offre
    // finche' la firma e' aperta, anche a circolare letta (stessa regola del badge).
    communication.signPending() -> FluidSwipeAction(
      label = "Firma",
      icon = FluidIcons.Edit,
      color = scheme.tertiary,
      onAction = onAcknowledge,
    )
    unread -> FluidSwipeAction(
      label = "Segna letta",
      icon = FluidIcons.MarkEmailRead,
      color = scheme.primary,
      onAction = onMarkRead,
    )
    else -> null
  }
  val endAction = if (selecting) null else FluidSwipeAction(
    label = "Condividi",
    icon = FluidIcons.Share,
    color = scheme.secondary,
    onAction = onShare,
  )
  val swipeState = rememberFluidSwipeState()
  val firstOpenable = openable.firstOrNull()
  val firstDownloading = firstOpenable?.let { attachmentTransfers[it.transferKey()] } == AttachmentTransfer.Downloading
  val selectable = selecting && unread

  FluidListRow(
    // La riga smette di disegnarsi mentre il suo dettaglio e' aperto: il pannello che ne esce e'
    // vetro, e la riga si vedeva attraverso.
    modifier = Modifier
      .fluidExpandOrigin { rowBounds = it }
      .fluidSwipeActions(
        state = swipeState,
        startAction = startAction,
        endAction = endAction,
        enabled = !selecting,
      ),
    title = rowTitle(communication.title, unread),
    subtitle = communication.contentPreview.trim(),
    subtitleMaxLines = 2,
    titleMaxLines = 2,
    eyebrow = communicationEyebrow(communication, commonSender).takeIf(String::isNotBlank),
    tone = communicationTone(communication),
    leading = {
      FluidSelectionLeading(selecting = selectable, selected = checked) {
        FluidToneTile(communicationTone(communication)) {
          FluidIcon(FluidIcons.Campaign, contentDescription = null)
        }
      }
    },
    labels = if (unread || actionLabel != null || attachments.isNotEmpty()) {
      {
        if (unread) {
          FluidLiveDot(size = 8.dp, pulsing = false, contentDescription = "Non letta")
        }
        actionLabel?.let { FluidStatusBadge(label = it, tone = FluidTone.Warning) }
        if (attachments.isNotEmpty()) {
          val pillTarget = firstOpenable ?: attachments.first()
          FluidFileChip(
            name = if (firstDownloading) "Apro…" else attachmentPillLabel(attachments),
            mimeType = attachmentMimeType(pillTarget),
            onClick = {
              when {
                selectable && !isSubmitting -> onToggle()
                selecting -> Unit
                firstOpenable != null -> onOpenAttachment(firstOpenable)
                else -> onOpen(rowBounds)
              }
            },
          )
        }
      }
    } else {
      null
    },
    onClick = if (selecting) {
      if (!selectable || isSubmitting) null else onToggle
    } else {
      { onOpen(rowBounds) }
    },
    selected = if (selecting) checked else shownAside,
    disclosure = !twoPane && !selecting,
    leadingTile = false,
    // La pressione lunga dice cosa sa fare. In testa le stesse azioni dello scorrimento, con lo stesso
    // nome e la stessa icona (due strade per lo stesso verbo); poi aprire e gli allegati, uno per voce.
    contextActions = if (selecting) null else ({
      buildList {
        startAction?.let { add(it.asContextAction()) }
        endAction?.let { add(it.asContextAction()) }
        add(
          FluidContextAction(
            label = "Apri",
            icon = FluidIcons.Campaign,
            startsSection = true,
            onClick = { onOpen(rowBounds) },
          ),
        )
        openable.take(4).forEach { attachment ->
          add(
            FluidContextAction(
              label = if (openable.size == 1) "Apri allegato" else "Apri ${attachment.name.ifBlank { "allegato" }}",
              icon = FluidIcons.AttachFile,
              onClick = { onOpenAttachment(attachment) },
            ),
          )
        }
      }
    }),
    animatePress = true,
  )
}

/** Una nota nell'elenco: chi l'ha scritta (avatar), quando, l'oggetto e la gravita' solo se pesa. */
@Composable
private fun NoteRow(
  note: Note,
  shownAside: Boolean,
  twoPane: Boolean,
  onOpen: (Rect?) -> Unit,
  onShare: () -> Unit,
) {
  var rowBounds by remember { mutableStateOf<Rect?>(null) }
  val unread = !note.read
  val severity = noteTone(note)
  FluidListRow(
    modifier = Modifier.fluidExpandOrigin { rowBounds = it },
    title = rowTitle(note.title.ifBlank { note.categoryLabel.ifBlank { "Nota" } }, unread),
    subtitle = note.contentPreview.trim(),
    subtitleMaxLines = 2,
    titleMaxLines = 2,
    eyebrow = listOfNotNull(
      note.date.toReadableDate().takeIf(String::isNotBlank),
      note.author.trim().takeIf(String::isNotBlank),
    ).joinToString(" · ").takeIf(String::isNotBlank),
    tone = if (severity == FluidTone.Neutral && unread) FluidTone.Primary else severity,
    leading = {
      FluidAvatar(name = note.author, size = 40.dp)
    },
    leadingTile = false,
    labels = if (unread || severity != FluidTone.Neutral) {
      {
        if (unread) FluidLiveDot(size = 8.dp, pulsing = false, contentDescription = "Non letta")
        if (severity != FluidTone.Neutral) FluidStatusBadge(label = noteSeverityLabel(note), tone = severity)
      }
    } else {
      null
    },
    onClick = { onOpen(rowBounds) },
    selected = shownAside,
    disclosure = !twoPane,
    contextActions = {
      listOf(
        FluidContextAction(
          label = "Apri",
          icon = FluidIcons.Gavel,
          onClick = { onOpen(rowBounds) },
        ),
        FluidContextAction(
          label = "Condividi",
          icon = FluidIcons.Share,
          onClick = onShare,
        ),
      )
    },
    animatePress = true,
  )
}

/**
 * Il dettaglio di una circolare, nell'ordine in cui serve: chi e quando, cosa ti chiede (con il tasto
 * subito a portata), gli allegati, poi il testo e — solo se richiesta — la risposta.
 *
 * Prima il banner delle azioni e gli allegati stavano in fondo, dopo tre schermate di testo: la cosa
 * da fare era l'ultima che si vedeva. Le euristiche ([shouldShowAcknowledgeAction] e sorelle) sono le
 * stesse; e' cambiato solo dove si mostra il loro risultato.
 */
@Composable
private fun CommunicationDetailContent(
  detail: CommunicationDetail,
  state: CommunicationsUiState,
  viewModel: CommunicationsViewModel,
  context: Context,
  onUpload: (CommunicationDetail) -> Unit,
  onSent: (String) -> Unit,
  // Dentro il pannello di dettaglio scorre la pagina che lo contiene, con i suoi margini: il corpo
  // non deve scorrere per conto suo ne' aggiungerne altri.
  inPane: Boolean = false,
) {
  val communication = detail.communication
  val isSubmittingAction = state.isSubmittingAction
  // La bozza vive nel ViewModel, per circolare: il passaggio fra pop-up e pannello non la perde piu'.
  val replyDraft = detail.replyText ?: state.replyDrafts[communication.id].orEmpty()
  var replyError by remember(communication.id, detail.replyText) { mutableStateOf<String?>(null) }
  val pendingAnswer = state.pendingAnswerFor(communication.id)
  val replying = pendingAnswer?.type == NoticeboardActionType.REPLY
  val allowLeaving = LocalAllowAppLeaving.current
  val attachments = remember(communication) { communication.allAttachments() }
  val canReply = shouldShowReplyComposer(detail)
  val verifyReply = !replying && detail.replyText == null && (detail.verifyReply || communication.id in state.repliesToVerify)
  val showSign = shouldShowAcknowledgeAction(detail)
  val showJoin = shouldShowJoinAction(detail)
  val showUpload = shouldShowUploadAction(detail)
  @Composable fun SiteButton(url: String, label: String) {
    FluidButton(text = label, style = FluidButtonStyle.Tinted, fillWidth = true, onClick = {
      allowLeaving()
      runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url).normalizeScheme())) }
        .onFailure { viewModel.reportPortalOpenFailure() }
    })
  }
  val awaitingReply = canReply && detail.replyText == null
  val bannerLabel = detailActionLabel(detail)

  Column(
    modifier = if (inPane) {
      Modifier.fillMaxWidth()
    } else {
      Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 24.dp, vertical = 20.dp)
    },
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    CommunicationDetailHeader(communication = communication, inPane = inPane)

    if (bannerLabel != null) {
      CommunicationActionBanner(
        label = bannerLabel,
        detail = detail,
        showSign = showSign,
        showJoin = showJoin,
        showUpload = showUpload,
        awaitingReply = awaitingReply,
        // Finche' la lettura vera non arriva la risposta salvata su ClasseViva non si sa: si aspetta.
        isSubmitting = isSubmittingAction || state.isLoadingDetail,
        pendingAnswer = pendingAnswer,
        inPane = inPane,
        onSign = { accept ->
          if (!isSubmittingAction && !state.isLoadingDetail) {
            viewModel.acknowledge(detail, accept, onSent)
          }
        },
        onJoin = { accept ->
          if (!isSubmittingAction && !state.isLoadingDetail) {
            viewModel.join(detail, accept, onSent)
          }
        },
        onUpload = { onUpload(detail) },
      )
    }

    detail.fileCheck?.let { FluidInlineMessage(message = it.message, tone = FluidTone.Warning) }
    detail.siteActions[NoticeboardActionType.UPLOAD]?.let { SiteButton(it, "Completa sul sito") }
    portalAnswerUrl(detail)?.let { SiteButton(it, "Apri nel registro") }

    if (attachments.isNotEmpty()) {
      CommunicationAttachmentStrip(
        attachments = attachments,
        transfers = state.attachmentTransfers,
        inPane = inPane,
        onOpen = { viewModel.openAttachment(it, context) },
      )
    }

    CommunicationQuickActions(
      communication = communication,
      agenda = state.agendaShortcuts[communication.id],
      isSubmitting = isSubmittingAction,
      inPane = inPane,
      onShare = { allowLeaving(); shareCommunication(context, communication) },
      onMarkRead = { viewModel.markCommunicationRead(communication.id) },
      onAddToAgenda = { viewModel.addToAgenda(detail) },
    )

    CommunicationBody(detail, context)

    if (verifyReply || canReply || replying || replyDraft.isNotEmpty()) {
      FluidSectionHeader("Risposta")
      if (verifyReply) {
        FluidInlineMessage(message = detail.replyCheck?.message ?: UnknownReply, tone = FluidTone.Warning, action = "Rileggi",
          onClick = { viewModel.openCommunication(communication.pubId, communication.evtCode) })
        SiteButton(registerPage(detail.portalDetailUrl) ?: "https://web.spaggiari.eu/sif/app/default/bacheca_personale.php", "Apri il sito")
      }
      detail.siteActions[NoticeboardActionType.REPLY]?.let { SiteButton(it, "Completa sul sito") }
      FluidTextField(
        value = replyDraft,
        onValueChange = {
          viewModel.updateReplyDraft(detail, it)
          replyError = null
        },
        modifier = Modifier.fillMaxWidth(),
        label = if (detail.replyText != null) "Risposta sul registro" else "Scrivi una risposta",
        readOnly = detail.replyText != null || verifyReply,
        enabled = !isSubmittingAction,
        singleLine = false,
        minLines = 3,
        clearDroplet = true,
        glass = inPane,
        isError = replyError != null,
        supportingText = if (inPane) null else replyError,
      )
      if (inPane) {
        FluidInputErrorPill(message = replyError)
      }
      state.replyDrafts[communication.id]?.takeIf { detail.replyText != null && it.isNotBlank() }?.let { written ->
        SelectionContainer {
          FluidInlineMessage(
            message = written, title = "Quello che avevi scritto", tone = FluidTone.Neutral,
            onDismiss = { viewModel.discardDraft(communication.id) },
          )
        }
      }
      FluidDropletActionButton(
        label = if (detail.replyText != null) "Risposta sul registro" else "Invia risposta",
        pendingLabel = "Invio…",
        state = if (replying) {
          FluidActionState.Working()
        } else {
          FluidActionState.Idle
        },
        onClick = {
          if (replyDraft.isBlank()) {
            replyError = "Scrivi una risposta prima di inviarla."
          } else {
            viewModel.reply(detail, replyDraft, onSent)
          }
        },
        icon = FluidIcons.Send,
        enabled = replying || (canReply && !verifyReply && detail.replyText == null && !state.isLoadingDetail && !isSubmittingAction),
        modifier = Modifier.fillMaxWidth().fluidSweepOrigin(),
        style = FluidGlassButtonStyle.Filled(
          MaterialTheme.colorScheme.secondaryContainer,
          MaterialTheme.colorScheme.onSecondaryContainer,
        ),
      )
    }
    // Niente pulsante "Chiudi": un pop-up che tiene la pagina visibile dietro di se' si chiude
    // come ci si aspetta — toccando la pagina, o con back.
  }
}

/** Titolo, poi una riga sola «Mittente · data»; la categoria solo se aggiunge qualcosa. */
@Composable
private fun CommunicationDetailHeader(communication: Communication, inPane: Boolean) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(
      text = communication.title,
      style = MaterialTheme.typography.headlineSmall,
    )
    // Nel pannello il mittente e' gia' la testata della pagina: qui sotto resterebbe due volte.
    val byline = listOfNotNull(
      communication.sender.trim().takeIf { !inPane && it.isNotBlank() },
      communication.date.toLongReadableDate().takeIf(String::isNotBlank),
    ).joinToString(" · ")
    if (byline.isNotBlank()) {
      Text(
        text = byline,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    val category = communication.category?.trim().orEmpty()
    if (!inPane && category.isNotBlank() && !category.equals(communication.sender.trim(), ignoreCase = true)) {
      FluidStatusBadge(label = category, tone = FluidTone.Info)
    }
  }
}

/**
 * Cosa chiede la circolare, con i tasti per farlo, prima del testo.
 *
 * Firma e adesione si accettano o si rifiutano, come su ClasseViva: finche' non c'e' una risposta ci
 * sono i due tasti; data la risposta, la scheda la dice e lascia cambiarla con un tasto solo.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommunicationActionBanner(
  label: String,
  detail: CommunicationDetail,
  showSign: Boolean,
  showJoin: Boolean,
  showUpload: Boolean,
  awaitingReply: Boolean,
  isSubmitting: Boolean,
  pendingAnswer: PendingAnswer?,
  inPane: Boolean,
  onSign: (Boolean) -> Unit,
  onJoin: (Boolean) -> Unit,
  onUpload: () -> Unit,
) {
  val communication = detail.communication
  FluidCard(highlighted = true, glass = inPane, animatePress = false) {
    Column(
      modifier = Modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      // A capo invece che schiacciata: col testo al 200% il badge e la frase non stanno su una riga.
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        FluidStatusBadge(
          label = label,
          tone = if (label == AnsweredLabel) FluidTone.Success else FluidTone.Warning,
        )
        Text(
          text = "Richiesta della scuola",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (showSign) {
        NoticeboardAnswerRequest(
          request = signRequestText(communication.signReply),
          reply = communication.signReply,
          acceptLabel = "Firma",
          declineLabel = "Rifiuta la firma",
          acceptIcon = FluidIcons.Edit,
          isSubmitting = isSubmitting,
          pendingAccept = pendingAnswer?.takeIf { it.type == NoticeboardActionType.ACKNOWLEDGE }?.accept,
          onAnswer = onSign,
        )
      }
      if (showSign && showJoin) FluidListDivider()
      if (showJoin) {
        NoticeboardAnswerRequest(
          request = joinRequestText(communication.joinReply),
          reply = communication.joinReply,
          acceptLabel = "Aderisci",
          declineLabel = "Non aderire",
          acceptIcon = FluidIcons.Check,
          isSubmitting = isSubmitting,
          pendingAccept = pendingAnswer?.takeIf { it.type == NoticeboardActionType.JOIN }?.accept,
          onAnswer = onJoin,
        )
      }
      if (showUpload) {
        val uploading = pendingAnswer?.type == NoticeboardActionType.UPLOAD
        FluidButton(
          text = detail.actions.firstOrNull { it.type == NoticeboardActionType.UPLOAD }?.label ?: "Carica file",
          onClick = onUpload,
          enabled = !isSubmitting || uploading,
          loading = uploading,
          modifier = Modifier.sendingSemantics(uploading),
          style = FluidButtonStyle.Tinted,
          fillWidth = true,
          leading = { FluidIcon(FluidIcons.AttachFile, contentDescription = null) },
        )
      }
      if (awaitingReply) {
        Text(
          text = "La risposta si scrive in fondo alla circolare.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

/**
 * Una richiesta che si accetta o si rifiuta. Senza risposta: il «si'» a goccia e il «no» accanto
 * (uno sotto l'altro, cosi' reggono il testo al 200% e le lingue lunghe). Con la risposta: la frase
 * che la dice e un tasto per cambiarla.
 */
@Composable
private fun NoticeboardAnswerRequest(
  request: String,
  reply: NoticeboardReply?,
  acceptLabel: String,
  declineLabel: String,
  acceptIcon: ImageVector,
  isSubmitting: Boolean,
  pendingAccept: Boolean?,
  onAnswer: (Boolean) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
      text = request,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurface,
    )
    when (reply) {
      NoticeboardReply.YES, NoticeboardReply.NO -> {
        val accept = pendingAccept ?: (reply == NoticeboardReply.NO)
        val working = pendingAccept != null
        FluidButton(
          text = if (working) "Invio…" else if (accept) acceptLabel else declineLabel,
          onClick = { onAnswer(accept) },
          // Il tasto che lavora non si spegne: lo spinner basta a fermare i tocchi.
          enabled = !isSubmitting || working,
          loading = working,
          style = FluidButtonStyle.Tinted,
          fillWidth = true,
          modifier = Modifier.sendingSemantics(working),
        )
      }
      NoticeboardReply.PENDING, null -> {
        FluidDropletActionButton(
          label = acceptLabel,
          pendingLabel = "Invio…",
          state = if (pendingAccept == true) FluidActionState.Working() else FluidActionState.Idle,
          onClick = { onAnswer(true) },
          icon = acceptIcon,
          enabled = !isSubmitting || pendingAccept == true,
          modifier = Modifier.fillMaxWidth().fluidSweepOrigin(),
          style = FluidGlassButtonStyle.Filled(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
          ),
        )
        FluidButton(
          text = if (pendingAccept == false) "Invio…" else declineLabel,
          onClick = { onAnswer(false) },
          enabled = !isSubmitting || pendingAccept == false,
          loading = pendingAccept == false,
          style = FluidButtonStyle.Tinted,
          fillWidth = true,
          leading = { FluidIcon(FluidIcons.Close, contentDescription = null) },
          modifier = Modifier.sendingSemantics(pendingAccept == false),
        )
      }
    }
  }
}

/** Mentre la risposta parte, TalkBack lo dice da solo (il tasto a goccia lo fa gia'). */
private fun Modifier.sendingSemantics(sending: Boolean): Modifier =
  if (!sending) this else semantics {
    liveRegion = LiveRegionMode.Polite
    stateDescription = "Invio in corso"
  }

/** La frase della firma, secondo la risposta. */
internal fun signRequestText(reply: NoticeboardReply?): String = when (reply) {
  NoticeboardReply.YES -> "Hai firmato la circolare."
  NoticeboardReply.NO -> "Hai rifiutato la firma."
  NoticeboardReply.PENDING, null -> "La scuola chiede la tua firma."
}

/** La frase dell'adesione, secondo la risposta. */
internal fun joinRequestText(reply: NoticeboardReply?): String = when (reply) {
  NoticeboardReply.YES -> "Hai aderito."
  NoticeboardReply.NO -> "Hai indicato che non aderisci."
  NoticeboardReply.PENDING, null -> "La scuola chiede se aderisci."
}

/**
 * Gli allegati come tessere di file: tipo, nome e stato sulla tessera stessa. Toccata, la tessera
 * scarica e apre; durante lo scaricamento mostra il progresso, se fallisce offre «Riprova». Niente piu'
 * dialogo che ferma la pagina, niente «Tocca per aprire» sotto ogni riga.
 */
@Composable
private fun CommunicationAttachmentStrip(
  attachments: List<RemoteAttachment>,
  transfers: Map<String, AttachmentTransfer>,
  inPane: Boolean,
  onOpen: (RemoteAttachment) -> Unit,
) {
  FluidListGroup(glass = inPane) {
    attachments.forEachIndexed { index, attachment ->
      if (index > 0) FluidListDivider()
      val status = when (transfers[attachment.transferKey()]) {
        AttachmentTransfer.Downloading -> FluidFileStatus.Transferring()
        AttachmentTransfer.Ready -> FluidFileStatus.Ready
        AttachmentTransfer.Failed -> FluidFileStatus.Failed
        null -> FluidFileStatus.Remote
      }
      FluidFileTile(
        name = attachment.name.ifBlank { "Allegato" },
        mimeType = attachmentMimeType(attachment),
        status = status,
        onClick = { onOpen(attachment) },
        onRetry = { onOpen(attachment) },
        modifier = Modifier.fillMaxWidth(),
      )
    }
  }
}

/** Le voci in fondo a una capsula di vetro che vanno e vengono: la capsula si allarga e si stringe con loro. */
@Composable
private fun GroupReveal(visible: Boolean, content: @Composable RowScope.() -> Unit) {
  val still = LocalFluidMotionPolicy.current.reducedMotion
  AnimatedVisibility(
    visible = visible,
    enter = if (still) EnterTransition.None else
      expandHorizontally(FluidMotion.snappy(), expandFrom = Alignment.Start) + fadeIn(FluidMotion.snappy()),
    exit = if (still) ExitTransition.None else
      shrinkHorizontally(FluidMotion.snappy(), shrinkTowards = Alignment.Start) + fadeOut(FluidMotion.snappy()),
  ) {
    // Anche lo spazio dalla voce di prima sta qui dentro: fuori resterebbe fino alla fine e sparirebbe di colpo.
    Row(
      modifier = Modifier.padding(start = FluidGlassButtonGroupDefaults.ItemSpacing),
      horizontalArrangement = Arrangement.spacedBy(FluidGlassButtonGroupDefaults.ItemSpacing),
      verticalAlignment = Alignment.CenterVertically,
      content = content,
    )
  }
}

/** Condividi, segna letta e «Aggiungi all'agenda», in una fila compatta. */
@Composable
private fun CommunicationQuickActions(
  communication: Communication,
  agenda: AgendaShortcutState?,
  isSubmitting: Boolean,
  inPane: Boolean,
  onShare: () -> Unit,
  onMarkRead: () -> Unit,
  onAddToAgenda: () -> Unit,
) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    FluidGlassButtonGroup(
      label = "Azioni comunicazione",
      style = if (inPane) FluidGlassButtonStyle.Glass else
        FluidGlassButtonStyle.Filled(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        FluidGlassButtonGroupItem(
          icon = FluidIcons.Share,
          contentDescription = "Condividi",
          onClick = onShare,
        )
        // Segnata come letta, la capsula si stringe fino al solo «Condividi»: il vetro e' uno e cambia forma, e
        // «Aggiungi all'agenda» lo segue. Niente tasti che spariscono di colpo.
        GroupReveal(visible = !communication.read) {
          FluidGlassButtonGroupSeparator()
          FluidGlassButtonGroupItem(
            icon = FluidIcons.MarkEmailRead,
            contentDescription = "Segna come letta",
            onClick = onMarkRead,
            enabled = !isSubmitting && !communication.read,
          )
        }
      }
    }
    val added = agenda as? AgendaShortcutState.Added
    PaintedChips {
      FluidChip(
        label = when {
          agenda == AgendaShortcutState.Saving -> "Aggiungo…"
          added != null -> "In agenda · ${agendaDateLabel(added.date)}"
          else -> "Aggiungi all'agenda"
        },
        selected = added != null,
        onClick = onAddToAgenda,
        enabled = agenda != AgendaShortcutState.Saving,
        leading = {
          FluidIcon(
            if (added != null) FluidIcons.CheckCircle else FluidIcons.Event,
            contentDescription = null,
          )
        },
      )
    }
  }
}

/** Quello che il pannello di dettaglio sta mostrando: una circolare o una nota. */
private sealed interface CommunicationsPaneItem {
  val key: String

  data class Board(val detail: CommunicationDetail) : CommunicationsPaneItem {
    override val key: String get() = "board:${detail.communication.id}"
  }

  data class NoteItem(val detail: NoteDetail) : CommunicationsPaneItem {
    override val key: String get() = "note:${detail.note.id}"
  }
}

/**
 * Il pannello destro della bacheca su uno schermo largo: la circolare o la nota scelta, in una
 * pagina vera con la sua barra, oppure l'invito a sceglierne una.
 *
 * Il titolo grande e' il *genere* della cosa, non il suo oggetto: l'oggetto di una circolare e' una
 * frase di due righe, e a 34 punti diventerebbe un titolo troncato. Sta subito sotto, intero, dove
 * si legge.
 */
@Composable
private fun CommunicationsDetailPane(
  state: CommunicationsUiState,
  order: (CommunicationsPaneItem?) -> Int?,
  viewModel: CommunicationsViewModel,
  context: Context,
  onUpload: (CommunicationDetail) -> Unit,
  onSent: (String) -> Unit,
) {
  val item: CommunicationsPaneItem? = state.selectedCommunication?.let(CommunicationsPaneItem::Board)
    ?: state.selectedNote?.let(CommunicationsPaneItem::NoteItem)
  FluidDetailContent(
    item = item,
    key = { it?.key },
    order = order,
  ) { shown ->
    val allowLeaving = LocalAllowAppLeaving.current
    when (shown) {
      null -> FluidDetailPlaceholder(
        title = "Nessuna comunicazione aperta",
        message = "Scegli una circolare o una nota dall'elenco.",
        icon = FluidIcons.Forum,
      )
      is CommunicationsPaneItem.Board -> FluidScreen(
        title = shown.detail.communication.category?.takeIf { it.isNotBlank() } ?: "Circolare",
        subtitle = shown.detail.communication.sender.ifBlank { "Bacheca scuola" },
        ambient = FeatureIdentity.Communications.ambient(),
        toolbar = { close(onClick = viewModel::dismissDetail, label = "Chiudi") },
      ) {
        item(key = shown.key) {
          CommunicationDetailContent(
            detail = shown.detail,
            state = state,
            viewModel = viewModel,
            context = context,
            onUpload = onUpload,
            onSent = onSent,
            inPane = true,
          )
        }
      }
      is CommunicationsPaneItem.NoteItem -> FluidScreen(
        title = "Nota",
        ambient = FeatureIdentity.Communications.ambient(),
        toolbar = {
          button("share-note", FluidIcons.Share, "Condividi", onClick = { allowLeaving(); shareNote(context, shown.detail.note) })
          close(onClick = viewModel::dismissDetail, label = "Chiudi")
        },
      ) {
        item(key = shown.key) {
          Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            NoteDetailHeader(note = shown.detail.note)
            Text(shown.detail.content, style = MaterialTheme.typography.bodyLarge)
          }
        }
      }
    }
  }
}

/**
 * La testata di una nota, uguale nel pop-up e nel pannello: il docente (avatar e nome), la data per
 * esteso e la categoria, la gravita' a parole, poi l'oggetto. Chi e quando sono le prime due cose che
 * si chiedono di una nota.
 */
@Composable
private fun NoteDetailHeader(note: Note) {
  val title = note.title.ifBlank { note.categoryLabel.ifBlank { "Nota" } }
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Row(
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FluidAvatar(name = note.author, size = 44.dp)
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = note.author.trim().ifBlank { "Docente" },
          style = MaterialTheme.typography.titleMedium,
        )
        val byline = listOfNotNull(
          note.date.toLongReadableDate().takeIf(String::isNotBlank),
          note.categoryLabel.trim().takeIf { it.isNotBlank() && !it.equals(title, ignoreCase = true) },
        ).joinToString(" · ")
        if (byline.isNotBlank()) {
          Text(
            text = byline,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
    val tone = noteTone(note)
    FluidStatusBadge(
      label = noteSeverityLabel(note),
      tone = if (tone == FluidTone.Neutral) FluidTone.Info else tone,
    )
    Text(
      text = title,
      style = MaterialTheme.typography.headlineSmall,
    )
  }
}

/**
 * Il nome della richiesta per il banner del dettaglio, deciso con le stesse euristiche dei tasti:
 * se nessun tasto comparirebbe, niente banner.
 */
/** L'etichetta della scheda quando le richieste che si accettano o si rifiutano hanno gia' una risposta. */
internal const val AnsweredLabel = "Risposta data"

private fun NoticeboardReply?.isAnswered() = this == NoticeboardReply.YES || this == NoticeboardReply.NO

internal fun detailActionLabel(detail: CommunicationDetail): String? = when {
  shouldShowAcknowledgeAction(detail) && !detail.communication.signReply.isAnswered() -> "Da firmare"
  shouldShowReplyComposer(detail) && detail.replyText == null -> "Rispondi"
  shouldShowJoinAction(detail) && !detail.communication.joinReply.isAnswered() -> "Adesione"
  shouldShowUploadAction(detail) -> "Carica file"
  shouldShowAcknowledgeAction(detail) || shouldShowJoinAction(detail) -> AnsweredLabel
  else -> null
}

/**
 * La circolare chiede la firma (`needSign`). La scheda resta anche a circolare letta e a firma data:
 * dice la risposta e lascia cambiarla. Prima spariva appena la circolare era letta, e aprirla la
 * segnava letta: la richiesta non si vedeva mai.
 */
internal fun shouldShowAcknowledgeAction(detail: CommunicationDetail): Boolean =
  detail.communication.needsAck

internal fun shouldShowReplyComposer(detail: CommunicationDetail): Boolean {
  if (NoticeboardActionType.REPLY in detail.siteActions) return false
  if (detail.replyText != null) return true
  if (!detail.replyUrl.isNullOrBlank()) return true
  return !detail.portalDetailUrl.isNullOrBlank() && (
    detail.actions.any { it.type == NoticeboardActionType.REPLY } ||
      detail.communication.needsReply ||
      (detectsReplyIntent(detail) && !hasPortalAnswerHint(detail))
    )
}

internal fun shouldShowJoinAction(detail: CommunicationDetail): Boolean = detail.communication.needsJoin

private val registerHosts = setOf("web.spaggiari.eu", "classeviva.it", "www.classeviva.it")
private val signatureHint = Regex("""\b(?:firma(?:re)?|presa (?:di )?visione)\b""")

internal fun portalAnswerUrl(detail: CommunicationDetail) = registerPage(detail.portalDetailUrl)?.takeIf { hasPortalAnswerHint(detail) }

private fun registerPage(url: String?): String? {
  if (url == null) return null
  val uri = runCatching { URI(url) }.getOrNull() ?: return null
  val host = uri.host?.lowercase() ?: return null
  if (!uri.scheme.equals("https", ignoreCase = true) || host !in registerHosts ||
    uri.rawUserInfo != null || (uri.port != -1 && uri.port != 443) || uri.path.isNullOrBlank() || uri.path == "/"
  ) return null
  return url
}

private fun hasPortalAnswerHint(detail: CommunicationDetail): Boolean {
  fun hintsAt(type: NoticeboardActionType) =
    detail.actions.any { it.type == type } || detail.communication.actions.any { it.type == type }
  val joinHint = !detail.communication.needsJoin &&
    (!detail.joinUrl.isNullOrBlank() || hintsAt(NoticeboardActionType.JOIN) || detectsJoinIntent(detail))
  val signHint = !detail.communication.needsAck &&
    (!detail.acknowledgeUrl.isNullOrBlank() || hintsAt(NoticeboardActionType.ACKNOWLEDGE) ||
      signatureHint.containsMatchIn(detailActionHaystack(detail)))
  return joinHint || signHint
}

internal fun shouldShowUploadAction(detail: CommunicationDetail): Boolean {
  if (NoticeboardActionType.UPLOAD in detail.siteActions) return false
  if (!detail.fileUploadUrl.isNullOrBlank()) return true
  return !detail.portalDetailUrl.isNullOrBlank() && (
    detail.actions.any { it.type == NoticeboardActionType.UPLOAD } ||
      detail.communication.needsFile ||
      (detectsUploadIntent(detail) && !hasPortalAnswerHint(detail))
    )
}

private fun detailActionHaystack(detail: CommunicationDetail): String {
  return (detail.communication.title + " " + detail.content + " " +
    (detail.communication.category ?: ""))
    .lowercase(italianLocale)
}

private fun containsActionKeywords(haystack: String, keywords: List<String>): Boolean {
  return keywords.any { haystack.contains(it) }
}

private fun detectsReplyIntent(detail: CommunicationDetail): Boolean {
  val haystack = detailActionHaystack(detail)
  return listOf(
    "rispost",
    "rispond",
    "questionar",
    "feedback",
    "motivazion",
  ).any { haystack.contains(it) }
}

private fun detectsJoinIntent(detail: CommunicationDetail): Boolean {
  return containsActionKeywords(
    detailActionHaystack(detail),
    listOf(
      "adesion",
      "aderisc",
      "partecip",
      "consenso",
      "autorizzazion",
      "prenot",
    ),
  )
}

private fun detectsUploadIntent(detail: CommunicationDetail): Boolean {
  return containsActionKeywords(
    detailActionHaystack(detail),
    listOf(
      "alleg",
      "upload",
      "caric",
      "modul firm",
      "pdf",
      "file",
    ),
  )
}

private fun tabFromRoute(value: String): String = if (value.equals("notes", ignoreCase = true)) TAB_NOTES else TAB_BOARD

internal sealed interface CommunicationsLaunchRequest {
  val tab: String
  val stableKey: String

  data class Tab(override val tab: String) : CommunicationsLaunchRequest {
    override val stableKey: String = "tab:$tab"
  }

  data class Communication(
    val pubId: String,
    val evtCode: String,
  ) : CommunicationsLaunchRequest {
    override val tab: String = TAB_BOARD
    override val stableKey: String = "communication:$pubId:$evtCode"
  }

  data class Note(
    val id: String,
    val categoryCode: String,
  ) : CommunicationsLaunchRequest {
    override val tab: String = TAB_NOTES
    override val stableKey: String = "note:$id:$categoryCode"
  }
}

internal fun communicationsLaunchRequest(
  initialTab: String,
  communicationPubId: String?,
  communicationEvtCode: String?,
  noteId: String?,
  noteCategoryCode: String?,
): CommunicationsLaunchRequest = when {
  !communicationPubId.isNullOrBlank() && !communicationEvtCode.isNullOrBlank() -> {
    CommunicationsLaunchRequest.Communication(communicationPubId, communicationEvtCode)
  }
  !noteId.isNullOrBlank() && !noteCategoryCode.isNullOrBlank() -> {
    CommunicationsLaunchRequest.Note(noteId, noteCategoryCode)
  }
  else -> CommunicationsLaunchRequest.Tab(tabFromRoute(initialTab))
}

private fun matchesArchiveSearch(query: String, vararg fields: String?): Boolean =
  query.isBlank() || fields.any { it?.contains(query.trim(), ignoreCase = true) == true }

private val circularTag = Regex("""</?[A-Za-z][A-Za-z0-9:-]*(?=[\s/>])[^>]*>""")

private val circularHtmlSafelist = Safelist.relaxed()
  .removeTags("img")
  .removeProtocols("a", "href", "ftp", "mailto")

internal fun sanitizedCircularHtml(content: String): String? {
  if (!circularTag.containsMatchIn(content)) return null
  val sanitized = Jsoup.clean(content, circularHtmlSafelist)
  return sanitized.takeIf { Jsoup.parseBodyFragment(it).body().childrenSize() > 0 }
}

@Composable
private fun CommunicationBody(detail: CommunicationDetail, context: Context) {
  val allowLeaving = LocalAllowAppLeaving.current
  val html = remember(detail.content) { sanitizedCircularHtml(detail.content) }
  val rendered = remember(detail.content, detail.communication.title) {
    renderCommunicationContent(detail.content, detail.communication.title)
  }
  val plainBody: @Composable () -> Unit = {
    if (rendered.isBlank()) {
      Text(
        text = "Nessun contenuto fornito dal registro per questa comunicazione.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    } else {
      Text(text = rendered, style = MaterialTheme.typography.bodyLarge)
    }
  }
  if (html != null) {
    FluidWebContent(
      html = html,
      state = rememberFluidWebContentState(),
      modifier = Modifier.fillMaxWidth(),
      sizing = FluidWebSizing.WrapContent(),
      darkening = isDarkAppearance(),
      onRequest = { FluidWebResponse.Block },
      onLinkClick = { link ->
        val uri = Uri.parse(link.url).normalizeScheme()
        if ((uri.scheme == "http" || uri.scheme == "https") && !uri.host.isNullOrBlank()) {
          allowLeaving()
          runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        }
      },
      failure = { plainBody() },
    )
  } else {
    plainBody()
  }
}

@Composable
private fun isDarkAppearance(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

internal fun renderCommunicationContent(rawContent: String?, title: String): String {
  val raw = rawContent?.trim().orEmpty()
  if (raw.isEmpty()) return ""
  // Se sembra HTML, estrai il testo via JSoup preservando i ritorni a capo dei <br> e dei <p>.
  val plain = if (circularTag.containsMatchIn(raw)) {
    runCatching {
      val doc = Jsoup.parse(raw)
      doc.outputSettings().prettyPrint(false)
      val singleBreak = "[[CVEX_BR_1]]"
      val doubleBreak = "[[CVEX_BR_2]]"
      doc.select("br").after(singleBreak)
      doc.select("p, div, li, tr").after(doubleBreak)
      doc.text()
        .replace(doubleBreak, "\n\n")
        .replace(singleBreak, "\n")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
    }.getOrDefault(raw)
  } else {
    raw
  }
  // Strip del titolo duplicato in cima al body (case-insensitive, anche se segue una nuova riga).
  val normalizedTitle = title.trim()
  val withoutDuplicateTitle = if (normalizedTitle.isNotEmpty() && plain.length >= normalizedTitle.length) {
    val head = plain.take(normalizedTitle.length)
    if (head.equals(normalizedTitle, ignoreCase = true)) {
      plain.substring(normalizedTitle.length).trimStart('\n', '\r', ' ', '\t', ':', '-', '·')
    } else {
      plain
    }
  } else {
    plain
  }
  return withoutDuplicateTitle.trim().ifBlank { plain.trim() }
}

private fun shareText(context: Context, title: String, text: String) {
  val intent = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_TEXT, text)
  }
  runCatching { context.startActivity(Intent.createChooser(intent, title)) }
}

private fun shareCommunication(context: Context, communication: Communication) {
  shareText(
    context = context,
    title = "Condividi comunicazione",
    text = buildString {
      append(communication.title)
      if (communication.sender.isNotBlank()) append("\n").append(communication.sender)
      append("\n").append(communication.date.toReadableDate())
      communication.contentPreview.takeIf { it.isNotBlank() }?.let { append("\n\n").append(it) }
    },
  )
}

private fun shareNote(context: Context, note: Note) {
  shareText(
    context = context,
    title = "Condividi nota",
    text = buildString {
      append(note.title.ifBlank { note.categoryLabel })
      append("\n").append(note.date.toReadableDate())
      note.contentPreview.takeIf { it.isNotBlank() }?.let { append("\n\n").append(it) }
    },
  )
}
