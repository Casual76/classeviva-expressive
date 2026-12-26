package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.designsystem.theme.DetailScreen
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalDetailPaneClose
import dev.antigravity.classevivaexpressive.core.designsystem.theme.listPaneSearchBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalSchoolFileViewer
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PublishAriaPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.designsystem.theme.gradeDateLabel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.paneClose
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialAsset
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialsRepository
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidContextAction
import dev.antigravity.fluidengine.ui.fluid.FluidDisclosureGroup
import dev.antigravity.fluidengine.ui.fluid.FluidFileStatus
import dev.antigravity.fluidengine.ui.fluid.FluidFileTile
import dev.antigravity.fluidengine.ui.fluid.FluidFilter
import dev.antigravity.fluidengine.ui.fluid.FluidFilterChips
import dev.antigravity.fluidengine.ui.fluid.FluidFilterMode
import dev.antigravity.fluidengine.ui.fluid.FluidFilterSelection
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidLoadingBlock
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidSheetScaffold
import dev.antigravity.fluidengine.ui.fluid.fluidContextMenuAnchor
import dev.antigravity.fluidengine.ui.fluid.icons.Description
import dev.antigravity.fluidengine.ui.fluid.icons.Download
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Folder
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.icons.Link
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.fluid.icons.Schedule
import dev.antigravity.fluidengine.ui.fluid.icons.Share
import dev.antigravity.fluidengine.ui.fluid.rememberFluidContextMenu
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDisclosureState
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ─────────────────────────────────────────────────────────────────────────────
// MATERIALS (DIDATTICA) — Wave 4-B: cartelle, pillole, apertura in un tocco
// ─────────────────────────────────────────────────────────────────────────────

/** A che punto e' un materiale: la piastrella lo mostra senza aprire niente. */
enum class MaterialTransfer { Downloading, Ready, Failed }

data class MaterialsUiState(
  val items: List<MaterialItem> = emptyList(),
  val initialLoading: Boolean = true,
  val refreshing: Boolean = false,
  val refreshError: String? = null,
  val isStale: Boolean = false,
  val transfers: Map<String, MaterialTransfer> = emptyMap(),
)

private data class MaterialsUiExtras(
  val initialLoading: Boolean = true,
  val refreshing: Boolean = false,
  val refreshError: String? = null,
  val transfers: Map<String, MaterialTransfer> = emptyMap(),
)

@HiltViewModel
class MaterialsViewModel @Inject constructor(
  private val materialsRepository: MaterialsRepository,
) : ViewModel() {
  private val extras = MutableStateFlow(MaterialsUiExtras())
  private var assetRequestJob: Job? = null
  private var assetRequestGeneration: Long = 0L
  private var assetRequestItemId: String? = null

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
      transfers = local.transfers,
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
    clearPendingTransfer()
  }

  fun openAsset(
    item: MaterialItem,
    onAsset: (MaterialAsset) -> Unit,
    onError: (String) -> Unit,
  ) = request(item, materialsRepository::openAsset, onAsset) { error -> onError(error.message ?: "Errore") }

  fun queueDownload(
    item: MaterialItem,
    onSuccess: (MaterialAsset) -> Unit,
    onError: (String) -> Unit,
  ) = request(item, materialsRepository::queueDownload, onSuccess) { error -> onError(error.message ?: "Download non riuscito") }

  /**
   * Una richiesta alla volta: un tocco nuovo annulla quella prima, e una risposta in ritardo non
   * sostituisce mai quella del tocco piu' recente.
   */
  private fun request(
    item: MaterialItem,
    call: suspend (MaterialItem) -> Result<MaterialAsset>,
    onSuccess: (MaterialAsset) -> Unit,
    onFailure: (Throwable) -> Unit,
  ) {
    val generation = ++assetRequestGeneration
    assetRequestJob?.cancel()
    clearPendingTransfer()
    assetRequestItemId = item.id
    setTransfer(item.id, MaterialTransfer.Downloading)
    assetRequestJob = viewModelScope.launch {
      call(item)
        .onSuccess { asset ->
          if (generation == assetRequestGeneration) {
            setTransfer(item.id, MaterialTransfer.Ready)
            assetRequestItemId = null
            onSuccess(asset)
          }
        }
        .onFailure { error ->
          if (error is CancellationException) throw error
          if (generation == assetRequestGeneration) {
            setTransfer(item.id, MaterialTransfer.Failed)
            assetRequestItemId = null
            onFailure(error)
          }
        }
    }
  }

  private fun clearPendingTransfer() {
    val pending = assetRequestItemId ?: return
    assetRequestItemId = null
    extras.update { current ->
      if (current.transfers[pending] == MaterialTransfer.Downloading) current.copy(transfers = current.transfers - pending) else current
    }
  }

  private fun setTransfer(id: String, transfer: MaterialTransfer) {
    extras.update { it.copy(transfers = it.transfers + (id to transfer)) }
  }
}

/** Le tre cose che si fanno con un materiale, uguali nella lista e nel dettaglio. */
private class MaterialActions(
  val open: (MaterialItem) -> Unit,
  val saveOffline: (MaterialItem) -> Unit,
  val share: (MaterialItem) -> Unit,
)

@Composable
private fun rememberMaterialActions(
  viewModel: MaterialsViewModel,
  onPreview: (MaterialItem, String) -> Unit,
  onMessage: (String?, Boolean) -> Unit,
): MaterialActions {
  val context = LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  val schoolFileViewer = LocalSchoolFileViewer.current
  fun openAsset(item: MaterialItem, asset: MaterialAsset): Boolean {
    asset.textPreview?.let {
      onPreview(item, it)
      return true
    }
    return context.openResource(
      contentUri = asset.contentUri,
      externalUrl = asset.externalUrl,
      mimeType = asset.mimeType,
      fileViewer = schoolFileViewer,
      fileName = asset.fileName?.takeIf(String::isNotBlank) ?: item.title,
      identity = "material:${asset.id}",
      onExternalLaunch = allowLeaving,
    )
  }
  return MaterialActions(
    open = { item ->
      onMessage(null, false)
      viewModel.openAsset(
        item = item,
        onAsset = { asset ->
          if (!openAsset(item, asset)) onMessage("Nessun contenuto o link disponibile per questo materiale.", true)
        },
        onError = { onMessage(it, true) },
      )
    },
    saveOffline = { item ->
      onMessage(null, false)
      viewModel.queueDownload(
        item = item,
        onSuccess = { onMessage("«${item.title}» disponibile offline.", false) },
        onError = { onMessage(it, true) },
      )
    },
    share = { item ->
      onMessage(null, false)
      val action: (MaterialItem, (MaterialAsset) -> Unit, (String) -> Unit) -> Unit =
        if (item.isLinkMaterial()) viewModel::openAsset else viewModel::queueDownload
      action(
        item,
        { asset ->
          val content = asset.contentUri
          val link = asset.externalUrl
          when {
            !content.isNullOrBlank() -> context.shareContentUri(content, asset.mimeType, item.title, allowLeaving)
            !link.isNullOrBlank() -> context.shareText("${item.title}\n$link", "Condividi", allowLeaving)
            else -> onMessage("Questo materiale non si può condividere.", true)
          }
        },
        { onMessage(it, true) },
      )
    },
  )
}

private fun MaterialTransfer?.fileStatus(item: MaterialItem): FluidFileStatus = when (this) {
  MaterialTransfer.Downloading -> FluidFileStatus.Transferring()
  MaterialTransfer.Ready -> FluidFileStatus.Ready
  MaterialTransfer.Failed -> FluidFileStatus.Failed
  null -> if (item.isLinkMaterial()) FluidFileStatus.Ready else FluidFileStatus.Remote
}

/** La piastrella di un materiale: tocco = apri, «…» = dettagli, offline, condividi. */
@Composable
private fun MaterialFileTile(
  item: MaterialItem,
  transfer: MaterialTransfer?,
  onOpen: () -> Unit,
  onDetails: () -> Unit,
  onSave: () -> Unit,
  onShare: () -> Unit,
) {
  val menu = rememberFluidContextMenu(
    actions = {
      buildList {
        add(FluidContextAction(label = "Dettagli", icon = FluidIcons.Info, onClick = onDetails))
        if (!item.isLinkMaterial()) add(FluidContextAction(label = "Salva offline", icon = FluidIcons.Download, onClick = onSave))
        add(FluidContextAction(label = "Condividi", icon = FluidIcons.Share, onClick = onShare))
      }
    },
  )
  FluidFileTile(
    name = item.title,
    onClick = onOpen,
    modifier = Modifier.fillMaxWidth().fluidContextMenuAnchor(menu),
    mimeType = item.guessedMimeType(),
    status = transfer.fileStatus(item),
    onRetry = if (transfer == MaterialTransfer.Failed) onOpen else null,
    trailingMenu = { FileMenuButton(menu, "Azioni per ${item.title}") },
  )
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
  var selectedFilters by rememberSaveable { mutableStateOf(listOf<String>()) }
  val teacherFilters = remember(items) { materialTeacherFilters(items) }
  val activeFilters = remember(selectedFilters, teacherFilters) {
    selectedFilters.filter { id ->
      !id.startsWith(MaterialFilterTeacherPrefix) || teacherFilters.any { it.first == id }
    }.toSet()
  }
  val visibleItems = remember(items, activeFilters, query) { filterMaterials(items, activeFilters, query) }
  val showRecent = MaterialFilterRecent in activeFilters
  val folders = remember(visibleItems) { groupMaterialsByFolder(visibleItems) }
  val recent = remember(visibleItems) { recentMaterials(visibleItems) }
  var message by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
  var previewItem by remember { mutableStateOf<Pair<MaterialItem, String>?>(null) }
  var detailItem by remember { mutableStateOf<MaterialItem?>(null) }

  DisposableEffect(viewModel) {
    onDispose { viewModel.cancelPendingAssetOpen() }
  }

  val actions = rememberMaterialActions(
    viewModel = viewModel,
    onPreview = { item, text -> previewItem = item to text },
    onMessage = { text, isError -> message = text?.let { it to isError } },
  )
  // Su un telefono il tocco apre subito il file; su un tablet sceglie cosa mostrare nel pannello.
  val onTap: (MaterialItem) -> Unit = { item ->
    if (inPane && onOpenMaterial != null) onOpenMaterial(item.id) else actions.open(item)
  }
  val onDetails: (MaterialItem) -> Unit = { item ->
    viewModel.cancelPendingAssetOpen()
    if (onOpenMaterial != null) onOpenMaterial(item.id) else detailItem = item
  }

  PublishAriaPage(
    remember(items) {
      AriaPublishedPage(
        title = "Didattica",
        kind = "materials_list",
        lines = recentMaterials(items, 10).map { "${it.title} · ${it.teacherName} · ${it.folderName} · ${it.sharedAt.take(10)}" },
        untrusted = true,
        suggestions = listOf("Cosa hanno caricato di nuovo i prof?"),
      )
    },
  )

  val tile: @Composable (MaterialItem) -> Unit = { item ->
    MaterialFileTile(
      item = item,
      transfer = state.transfers[item.id],
      onOpen = { onTap(item) },
      onDetails = { onDetails(item) },
      onSave = { actions.saveOffline(item) },
      onShare = { actions.share(item) },
    )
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
      behavior = listPaneSearchBehavior(inPane, query),
      prompt = "Cerca materiali",
    ),
    isRefreshing = state.refreshing,
    onRefresh = viewModel::refresh,
    itemSpacing = 12.dp,
  ) {
    item(key = "materials:hero") {
      FeatureHero(
        identity = FeatureIdentity.Materials,
        eyebrow = "Didattica",
        value = items.size.toString(),
        label = if (items.size == 1) "contenuto" else "contenuti",
        icon = FluidIcons.Folder,
      )
    }
    if (items.isNotEmpty()) {
      item(key = "materials:filter") {
        val filters = listOf(
          FluidFilter(MaterialFilterRecent, "Recenti", icon = FluidIcons.Schedule),
          FluidFilter(MaterialFilterFile, "File", icon = FluidIcons.Description),
          FluidFilter(MaterialFilterLink, "Link", icon = FluidIcons.Link),
        ) + teacherFilters.map { (id, label) -> FluidFilter(id, label) }
        FluidFilterChips(
          filters = filters,
          selection = FluidFilterSelection(activeFilters),
          onChange = { selection -> selectedFilters = selection.selected.toList() },
          mode = FluidFilterMode.Multiple,
          modifier = Modifier.fillMaxWidth(),
          label = "Filtra didattica",
        )
      }
    }
    message?.let { (text, isError) ->
      item(key = "materials:message") {
        FluidInlineMessage(
          message = text,
          tone = if (isError) FluidTone.Warning else FluidTone.Success,
          onDismiss = { message = null },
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
        when {
          visibleItems.isEmpty() -> item {
            FluidEmptyState("Nessun materiale corrispondente", "Prova con un titolo, un docente o una cartella.")
          }
          showRecent -> {
            recent.forEach { material ->
              item(key = "materials:recent:${material.id}") { tile(material) }
            }
          }
          else -> {
            folders.forEachIndexed { index, folder ->
              item(key = "materials:folder:${folder.id}") {
                FluidDisclosureGroup(
                  title = folder.name,
                  summary = listOf(
                    if (folder.items.size == 1) "1 file" else "${folder.items.size} file",
                    folder.teacherName,
                  ).filter(String::isNotBlank).joinToString(" · "),
                  leading = { FluidIcon(FluidIcons.Folder, contentDescription = null) },
                  // La cartella piu' recente e' aperta: e' quasi sempre quella che si cerca.
                  state = rememberFluidDisclosureState(initiallyExpanded = index == 0 || folders.size <= 2),
                ) {
                  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    folder.items.forEach { material -> tile(material) }
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  // Un solo foglio, e solo quando serve davvero: il testo di un materiale testuale, o i dettagli
  // quando l'app non ha una pagina di dettaglio da aprire.
  FluidGlassModalPortal(
    item = previewItem,
    onDismissRequest = { previewItem = null },
    paneTitle = "Anteprima materiale",
  ) { (item, text) ->
    FluidSheetScaffold(title = item.title, message = item.teacherName.takeIf(String::isNotBlank), insetBottom = false) {
      Text(text = text, style = MaterialTheme.typography.bodyMedium)
    }
  }
  FluidGlassModalPortal(
    item = detailItem,
    onDismissRequest = { detailItem = null },
    paneTitle = "Dettaglio materiale",
  ) { item ->
    FluidSheetScaffold(
      title = item.title,
      insetBottom = false,
      message = item.materialFacts(),
      actions = {
        MaterialDirectActions(
          item = item,
          transfer = state.transfers[item.id],
          actions = actions,
          share = true,
        )
      },
    )
  }
}

/** Chi, dove e quando, in una riga sola: era scritto due volte nel vecchio dettaglio. */
private fun MaterialItem.materialFacts(): String = listOfNotNull(
  teacherName.takeIf(String::isNotBlank),
  folderName.takeIf(String::isNotBlank),
  sharedAt.takeIf(String::isNotBlank)?.let { "condiviso il ${gradeDateLabel(it.take(10))}" },
).joinToString(" · ")

@Composable
private fun MaterialDirectActions(
  item: MaterialItem,
  transfer: MaterialTransfer?,
  actions: MaterialActions,
  /** Nel foglio, che non ha una barra in alto, «Condividi» sta qui; nella pagina sta nella barra. */
  share: Boolean = false,
) {
  val busy = transfer == MaterialTransfer.Downloading
  FluidButton(
    text = if (item.isLinkMaterial()) "Apri link" else "Apri",
    onClick = { actions.open(item) },
    style = FluidButtonStyle.Filled,
    enabled = !busy,
    loading = busy,
    fillWidth = true,
    leading = { FluidIcon(if (item.isLinkMaterial()) FluidIcons.Link else FluidIcons.Description, contentDescription = null) },
  )
  if (!item.isLinkMaterial()) {
    FluidButton(
      text = "Salva offline",
      onClick = { actions.saveOffline(item) },
      style = FluidButtonStyle.Tinted,
      enabled = !busy,
      fillWidth = true,
      leading = { FluidIcon(FluidIcons.Download, contentDescription = null) },
    )
  }
  if (share) {
    FluidButton(
      text = "Condividi",
      onClick = { actions.share(item) },
      style = FluidButtonStyle.Plain,
      enabled = !busy,
      fillWidth = true,
      leading = { FluidIcon(FluidIcons.Share, contentDescription = null) },
    )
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
  var message by remember(itemId) { mutableStateOf<Pair<String, Boolean>?>(null) }
  var previewText by remember(itemId) { mutableStateOf<String?>(null) }

  DisposableEffect(viewModel, itemId) {
    onDispose { viewModel.cancelPendingAssetOpen() }
  }

  val actions = rememberMaterialActions(
    viewModel = viewModel,
    onPreview = { _, text -> previewText = text },
    onMessage = { text, isError -> message = text?.let { it to isError } },
  )

  if (item == null) {
    val pane = LocalDetailPaneClose.current
    FluidScreen(
      title = "Dettaglio materiale",
      ambient = FeatureIdentity.Materials.ambient(),
      modifier = modifier,
      onBack = onBack,
      toolbar = { paneClose(pane) },
    ) {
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
          if (item.isLinkMaterial()) "Tipo: link" else "Tipo: file",
        ),
        untrusted = true,
        suggestions = listOf("Di cosa parla questo materiale?"),
      )
    },
  )

  // Tutto qui, senza un foglio sopra la pagina: info una volta sola, poi le azioni.
  val busy = state.transfers[item.id] == MaterialTransfer.Downloading
  DetailScreen(
    ambient = FeatureIdentity.Materials.ambient(),
    title = "Dettaglio materiale",
    modifier = modifier,
    onBack = onBack,
    toolbar = {
      button("share", FluidIcons.Share, "Condividi", onClick = { actions.share(item) }, enabled = !busy)
    },
    hero = {
      FluidListRow(
        title = item.title,
        subtitle = item.materialFacts(),
        tone = item.materialTone(),
        labels = { FluidStatusBadge(item.materialBadgeLabel(), tone = item.materialTone()) },
        animatePress = false,
        disclosure = false,
      )
    },
    secondary = {
      MaterialDirectActions(item = item, transfer = state.transfers[item.id], actions = actions)
      message?.let { (text, isError) ->
        FluidInlineMessage(
          message = text,
          tone = if (isError) FluidTone.Warning else FluidTone.Success,
          onDismiss = { message = null },
        )
      }
      previewText?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
      AskAriaButton()
    },
  )
}
