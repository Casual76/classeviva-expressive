package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.designsystem.theme.DetailScreen
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalDetailPaneClose
import dev.antigravity.classevivaexpressive.core.designsystem.theme.listPaneSearchBehavior
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import dev.antigravity.classevivaexpressive.core.designsystem.theme.GradeBand
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalSchoolFileViewer
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PublishAriaPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.VividBadge
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.designsystem.theme.gradeVividColors
import dev.antigravity.classevivaexpressive.core.designsystem.theme.paneClose
import dev.antigravity.classevivaexpressive.core.designsystem.theme.subjectPalette
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentAsset
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentItem
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Schoolbook
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolbookCourse
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidDetailPlaceholder
import dev.antigravity.fluidengine.ui.fluid.FluidFileStatus
import dev.antigravity.fluidengine.ui.fluid.FluidFileTile
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidGlassTabs
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidSheetScaffold
import dev.antigravity.fluidengine.ui.fluid.FluidVividCard
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.fluidGlassGroups
import dev.antigravity.fluidengine.ui.fluid.icons.CheckCircle
import dev.antigravity.fluidengine.ui.fluid.icons.ContentCopy
import dev.antigravity.fluidengine.ui.fluid.icons.Description
import dev.antigravity.fluidengine.ui.fluid.icons.Download
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.icons.MenuBook
import dev.antigravity.fluidengine.ui.fluid.icons.OpenInNew
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.School
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidLoading
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ─────────────────────────────────────────────────────────────────────────────
// DOCUMENTS (DOCUMENTI, PAGELLE E LIBRI) — Wave 4-B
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
  /** Il documento che si sta aprendo con un tocco diretto: la sua piastrella mostra l'attesa. */
  val openingDocumentId: String? = null,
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
  val openingDocumentId: String? = null,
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
  private var directOpenJob: Job? = null
  private var openDocumentGeneration: Long = 0L
  private var directOpenGeneration: Long = 0L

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
      openingDocumentId = ex.openingDocumentId,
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

  /**
   * L'apertura in un tocco: niente selezione, niente foglio. Il documento arriva a [onAsset], che lo
   * apre nel visore; un tocco su un altro documento annulla questo.
   */
  fun openDirect(doc: DocumentItem, onAsset: (DocumentAsset) -> Unit) {
    val generation = ++directOpenGeneration
    directOpenJob?.cancel()
    extras.update { it.copy(openingDocumentId = doc.id, lastError = null) }
    directOpenJob = viewModelScope.launch {
      documentsRepository.openDocument(doc)
        .onSuccess { asset -> if (generation == directOpenGeneration) onAsset(asset) }
        .onFailure { e ->
          if (e is CancellationException) throw e
          if (generation == directOpenGeneration) {
            extras.update { it.copy(lastError = e.message ?: "Non riesco ad aprire «${doc.title}».") }
          }
        }
      if (generation == directOpenGeneration) extras.update { it.copy(openingDocumentId = null) }
    }
  }

  fun cancelDirectOpen() {
    ++directOpenGeneration
    directOpenJob?.cancel()
    directOpenJob = null
    extras.update { it.copy(openingDocumentId = null) }
  }

  fun clearError() {
    extras.update { it.copy(lastError = null, downloadMessage = null) }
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

/** Apre un documento gia' scaricato nel visore, o il suo link fuori dall'app. */
@Composable
private fun rememberDocumentLauncher(): (DocumentItem, DocumentAsset) -> Boolean {
  val context = LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  val schoolFileViewer = LocalSchoolFileViewer.current
  return { doc, asset ->
    context.openResource(
      contentUri = asset.contentUri,
      externalUrl = asset.externalUrl,
      mimeType = asset.mimeType,
      fileViewer = schoolFileViewer,
      fileName = asset.fileName?.takeIf(String::isNotBlank) ?: doc.title,
      identity = "document:${asset.id}",
      onExternalLaunch = allowLeaving,
    )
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
  val (reports, otherDocuments) = remember(visibleDocuments) { splitReports(visibleDocuments) }
  val visibleCourses = remember(state.schoolbookCourses, query) {
    state.schoolbookCourses.mapNotNull { course ->
      val books = course.books.filter { book ->
        matchesSearch(query, course.title, book.title, book.author, book.subject, book.publisher, book.isbn)
      }
      course.copy(books = books).takeIf { books.isNotEmpty() || query.isBlank() }
    }
  }
  val bookSummary = remember(state.schoolbookCourses) { schoolbookSummary(state.schoolbookCourses) }
  val selectedRefreshError = if (selectedTab == "Documenti") state.documentsRefreshError else state.schoolbooksRefreshError
  val selectedContentIsStale = if (selectedTab == "Documenti") state.documentsAreStale else state.schoolbooksAreStale
  val context = LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  val openInViewer = rememberDocumentLauncher()
  var selectedBook by remember { mutableStateOf<Schoolbook?>(null) }
  var detailDocument by remember { mutableStateOf<DocumentItem?>(null) }

  DisposableEffect(viewModel) {
    onDispose { viewModel.cancelDirectOpen() }
  }

  // Telefono: un tocco apre il documento nel visore. Tablet: lo sceglie per il pannello accanto.
  val onTap: (DocumentItem) -> Unit = { doc ->
    viewModel.reopenPaneDocument()
    if (inPane && onOpenDocument != null) {
      onOpenDocument(doc.id)
    } else {
      viewModel.openDirect(doc) { asset -> openInViewer(doc, asset) }
    }
  }
  val onDetails: (DocumentItem) -> Unit = { doc ->
    viewModel.reopenPaneDocument()
    if (onOpenDocument != null) onOpenDocument(doc.id) else detailDocument = doc
  }
  val onShare: (DocumentItem) -> Unit = { doc ->
    viewModel.openDirect(doc) { asset ->
      val content = asset.contentUri
      val link = asset.externalUrl
      when {
        !content.isNullOrBlank() -> context.shareContentUri(content, asset.mimeType, doc.title, allowLeaving)
        !link.isNullOrBlank() -> context.shareText("${doc.title}\n$link", "Condividi", allowLeaving)
      }
    }
  }

  PublishAriaPage(
    remember(state.documents, bookSummary) {
      AriaPublishedPage(
        title = "Documenti e libri",
        kind = "documents_list",
        lines = state.documents.take(12).map { "${it.documentBadgeLabel()}: ${it.title}" } +
          listOf("Libri: ${bookSummary.total} adottati, ${bookSummary.label()}"),
        untrusted = true,
        suggestions = listOf("Quanto spendo per i libri?", "Riassumimi la pagella"),
      )
    },
  )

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
      behavior = listPaneSearchBehavior(inPane, query),
      prompt = "Cerca documenti e libri",
    ),
    isRefreshing = state.refreshing,
    onRefresh = viewModel::refresh,
    itemSpacing = 12.dp,
  ) {
    item(key = "documents:hero") {
      FeatureHero(
        identity = FeatureIdentity.Documents,
        eyebrow = "Archivio scolastico",
        // La fascia conta quello che la scheda sotto mostra.
        value = (if (selectedTab == "Libri") bookSummary.total else state.documents.size).toString(),
        label = when {
          selectedTab == "Libri" -> if (bookSummary.total == 1) "libro adottato" else "libri adottati"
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
    item(key = "documents:tabs") {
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
      state.lastError?.takeIf { state.selectedDocument == null }?.let { error ->
        item(key = "documents:error") {
          FluidInlineMessage(message = error, tone = FluidTone.Warning, onDismiss = viewModel::clearError)
        }
      }
      if (state.documents.isEmpty() && !state.initialLoading && state.documentsRefreshError == null) {
        item {
          FluidEmptyState(title = "Nessun documento", detail = "Non ci sono ancora documenti disponibili.")
        }
      } else if (state.documents.isNotEmpty() && visibleDocuments.isEmpty()) {
        item { FluidEmptyState("Nessun documento corrispondente", "Prova con un altro titolo.") }
      } else {
        reports.forEach { report ->
          item(key = "documents:report:${report.id}") {
            ReportCard(
              report = report,
              opening = state.openingDocumentId == report.id,
              selected = inPane && report.id == selectedId && report.id != closedPaneDocumentId,
              onOpen = { onTap(report) },
              onConfirm = report.confirmLink()?.let { link ->
                {
                  allowLeaving()
                  context.openUrl(link)
                }
              },
            )
          }
        }
        if (otherDocuments.isNotEmpty()) {
          if (reports.isNotEmpty()) item(key = "documents:others-header") { FluidSectionHeader("Altri documenti") }
          otherDocuments.forEach { doc ->
            item(key = "documents:doc:${doc.id}") {
              DocumentFileTile(
                doc = doc,
                opening = state.openingDocumentId == doc.id,
                onOpen = { onTap(doc) },
                onDetails = { onDetails(doc) },
                onShare = { onShare(doc) },
              )
            }
          }
        }
      }
    } else {
      if (state.schoolbookCourses.isEmpty() && !state.initialLoading && state.schoolbooksRefreshError == null) {
        item {
          FluidEmptyState(title = "Nessun libro", detail = "Non ci sono libri scolastici disponibili per quest'anno.")
        }
      } else if (state.schoolbookCourses.isNotEmpty() && visibleCourses.isEmpty()) {
        item { FluidEmptyState("Nessun libro corrispondente", "Prova con un titolo, una materia o un ISBN.") }
      } else {
        if (bookSummary.total > 0) {
          item(key = "books:summary") {
            FluidInlineMessage(
              message = bookSummary.label(),
              title = if (bookSummary.toBuy > 0) "Da comprare" else "Libri",
              tone = if (bookSummary.toBuy > 0) FluidTone.Warning else FluidTone.Success,
              leading = { FluidIcon(FluidIcons.MenuBook, contentDescription = null) },
            )
          }
        }
        visibleCourses.forEach { course ->
          if (course.books.isEmpty()) return@forEach
          item(key = "books:header:${course.id}") { FluidSectionHeader(course.title) }
          fluidGlassGroups(course.books, key = "books:group:${course.id}") { book ->
            SchoolbookRow(book = book, onClick = { selectedBook = book })
          }
        }
      }
    }
  }

  FluidGlassModalPortal(
    item = selectedBook,
    onDismissRequest = { selectedBook = null },
    paneTitle = "Dettaglio libro",
  ) { book ->
    SchoolbookSheet(book = book)
  }
  // Solo senza una pagina di dettaglio (l'app la da' sempre): un foglio, mai due.
  FluidGlassModalPortal(
    item = detailDocument,
    onDismissRequest = { detailDocument = null },
    paneTitle = "Dettaglio documento",
  ) { doc ->
    FluidSheetScaffold(
      title = doc.title,
      message = doc.detail.takeIf(String::isNotBlank),
      actions = {
        FluidButton(
          text = "Apri",
          onClick = { viewModel.openDirect(doc) { asset -> openInViewer(doc, asset) } },
          style = FluidButtonStyle.Filled,
          loading = state.openingDocumentId == doc.id,
          fillWidth = true,
          leading = { FluidIcon(FluidIcons.OpenInNew, contentDescription = null) },
        )
        FluidButton(
          text = "Condividi",
          onClick = { onShare(doc) },
          style = FluidButtonStyle.Plain,
          fillWidth = true,
          leading = { FluidIcon(FluidIcons.Share, contentDescription = null) },
        )
      },
    )
  }
}

/** La pagella: una superficie piena in testa, che si apre in un tocco. */
@Composable
private fun ReportCard(
  report: DocumentItem,
  opening: Boolean,
  selected: Boolean,
  onOpen: () -> Unit,
  onConfirm: (() -> Unit)?,
) {
  FluidVividCard(
    colors = gradeVividColors(if (selected) GradeBand.Lode else GradeBand.Eccellente),
    onClick = onOpen,
  ) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      FluidIcon(FluidIcons.School, contentDescription = null, tint = LocalContentColor.current)
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        VividBadge("PAGELLA")
        Text(report.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = LocalContentColor.current)
        report.detail.takeIf(String::isNotBlank)?.let {
          Text(it, style = MaterialTheme.typography.bodySmall, color = LocalContentColor.current, maxLines = 2)
        }
      }
      if (opening) FluidLoading()
    }
    if (onConfirm != null) {
      FluidButton(
        text = "Presa visione",
        onClick = onConfirm,
        style = FluidButtonStyle.Tinted,
        size = FluidButtonSize.Small,
        leading = { FluidIcon(FluidIcons.CheckCircle, contentDescription = null) },
        modifier = Modifier.padding(top = 10.dp),
      )
    }
  }
}

@Composable
private fun DocumentFileTile(
  doc: DocumentItem,
  opening: Boolean,
  onOpen: () -> Unit,
  onDetails: () -> Unit,
  onShare: () -> Unit,
) {
  val menu = rememberFluidContextMenu(
    actions = {
      listOf(
        FluidContextAction(label = "Dettagli", icon = FluidIcons.Info, onClick = onDetails),
        FluidContextAction(label = "Condividi", icon = FluidIcons.Share, onClick = onShare),
      )
    },
  )
  FluidFileTile(
    name = doc.title,
    onClick = onOpen,
    modifier = Modifier.fillMaxWidth().fluidContextMenuAnchor(menu),
    mimeType = guessMimeType(doc.title) ?: "application/pdf",
    status = if (opening) FluidFileStatus.Transferring() else FluidFileStatus.Remote,
    trailingMenu = { FileMenuButton(menu, "Azioni per ${doc.title}") },
  )
}

@Composable
private fun SchoolbookCover(book: Schoolbook, width: androidx.compose.ui.unit.Dp) {
  val palette = subjectPalette()
  val shape = ContinuousCornerShape(6.dp)
  val height = width * 1.4f
  RemoteCover(
    url = book.coverUrl,
    contentDescription = "Copertina di ${book.title}",
    modifier = Modifier.size(width, height),
    shape = shape,
    fallback = {
      // Senza copertina, il libro nel colore della sua materia: si riconosce lo stesso a colpo d'occhio.
      Box(
        modifier = Modifier
          .size(width, height)
          .background(palette.fill(book.subject).copy(alpha = 0.35f), shape),
        contentAlignment = Alignment.Center,
      ) {
        FluidIcon(FluidIcons.MenuBook, contentDescription = null, tint = palette.iconTint(book.subject))
      }
    },
  )
}

@Composable
private fun SchoolbookRow(book: Schoolbook, onClick: () -> Unit) {
  val badges = remember(book) { book.badges() }
  val price = book.priceLabel()
  FluidListRow(
    title = book.title,
    subtitle = book.byline().ifBlank { book.subject },
    tone = FluidTone.Neutral,
    leading = { SchoolbookCover(book, 36.dp) },
    leadingTile = false,
    badge = if (price != null) {
      {
        Text(
          text = price,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
    } else {
      null
    },
    labels = if (badges.isNotEmpty()) {
      {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          badges.forEach { FluidStatusBadge(it.label.uppercase(), tone = it.tone) }
        }
      }
    } else {
      null
    },
    onClick = onClick,
  )
}

@Composable
private fun SchoolbookSheet(book: Schoolbook) {
  val context = LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  var copied by remember(book.id) { mutableStateOf(false) }
  FluidSheetScaffold(
    title = book.title,
    message = listOfNotNull(
      book.subtitle?.takeIf(String::isNotBlank),
      book.byline().takeIf(String::isNotBlank),
      book.subject.takeIf(String::isNotBlank),
      book.recommendedFor?.takeIf(String::isNotBlank)?.let { "Consigliato per: $it" },
    ).joinToString("\n"),
    icon = { SchoolbookCover(book, 56.dp) },
    actions = {
      if (book.isbn.isNotBlank()) {
        FluidButton(
          text = if (copied) "ISBN copiato" else "Copia ISBN ${book.isbn}",
          onClick = { copied = context.copyToClipboard("ISBN", book.isbn) },
          style = FluidButtonStyle.Filled,
          fillWidth = true,
          leading = { FluidIcon(FluidIcons.ContentCopy, contentDescription = null) },
        )
      }
      FluidButton(
        text = "Condividi",
        onClick = { context.shareText(book.shareText(), "Condividi libro", allowLeaving) },
        style = FluidButtonStyle.Tinted,
        fillWidth = true,
        leading = { FluidIcon(FluidIcons.Share, contentDescription = null) },
      )
    },
  ) {
    val badges = book.badges()
    if (badges.isNotEmpty() || book.priceLabel() != null) {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        badges.forEach { FluidStatusBadge(it.label.uppercase(), tone = it.tone) }
        book.priceLabel()?.let {
          Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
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
  val openInViewer = rememberDocumentLauncher()

  DisposableEffect(viewModel, documentId) {
    onDispose {
      viewModel.cancelDirectOpen()
      viewModel.dismissDocument()
    }
  }

  if (document == null) {
    val pane = LocalDetailPaneClose.current
    FluidScreen(
      title = "Dettaglio documento",
      ambient = FeatureIdentity.Documents.ambient(),
      modifier = modifier,
      onBack = onBack,
      toolbar = { paneClose(pane) },
    ) {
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
          document.documentBadgeLabel().lowercase().replaceFirstChar { it.uppercase() },
          document.detail.takeIf(String::isNotBlank)?.take(1200),
        ),
        untrusted = true,
        suggestions = listOf("Spiegami questo documento"),
      )
    },
  )

  // Info una volta sola nella testata, le azioni subito sotto: nessun foglio sopra la pagina.
  val share: () -> Unit = {
    viewModel.openDirect(document) { asset ->
      val content = asset.contentUri
      val link = asset.externalUrl
      when {
        !content.isNullOrBlank() -> context.shareContentUri(content, asset.mimeType, document.title, allowLeaving)
        !link.isNullOrBlank() -> context.shareText("${document.title}\n$link", "Condividi", allowLeaving)
      }
    }
  }
  DetailScreen(
    ambient = FeatureIdentity.Documents.ambient(),
    title = "Dettaglio documento",
    modifier = modifier,
    onBack = onBack,
    toolbar = { button("share", FluidIcons.Share, "Condividi", onClick = share) },
    hero = {
      FluidListRow(
        title = document.title,
        subtitle = document.detail,
        tone = document.documentTone(),
        labels = { FluidStatusBadge(document.documentBadgeLabel(), tone = document.documentTone()) },
        animatePress = false,
        disclosure = false,
      )
    },
    secondary = {
      val opening = state.openingDocumentId == document.id
      FluidButton(
        text = "Apri",
        onClick = { viewModel.openDirect(document) { asset -> openInViewer(document, asset) } },
        style = FluidButtonStyle.Filled,
        enabled = !opening,
        loading = opening,
        fillWidth = true,
        leading = { FluidIcon(FluidIcons.OpenInNew, contentDescription = null) },
      )
      FluidButton(
        text = if (state.isDownloadingDocument) "Download in corso" else "Salva offline",
        onClick = { viewModel.queueDownload(document) },
        style = FluidButtonStyle.Tinted,
        enabled = !state.isDownloadingDocument,
        loading = state.isDownloadingDocument,
        fillWidth = true,
        leading = { FluidIcon(FluidIcons.Download, contentDescription = null) },
      )
      document.confirmLink()?.let { link ->
        FluidButton(
          text = "Presa visione sul portale",
          onClick = {
            allowLeaving()
            context.openUrl(link)
          },
          style = FluidButtonStyle.Plain,
          fillWidth = true,
          leading = { FluidIcon(FluidIcons.CheckCircle, contentDescription = null) },
        )
      }
      state.downloadMessage?.let { FluidInlineMessage(message = it, tone = FluidTone.Success, onDismiss = viewModel::clearError) }
      state.lastError?.let { FluidInlineMessage(message = it, tone = FluidTone.Warning, onDismiss = viewModel::clearError) }
      AskAriaButton()
    },
  )
}
