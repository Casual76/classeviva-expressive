package dev.antigravity.classevivaexpressive.viewer

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SchoolViewerFile
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SchoolViewerRequest
import dev.antigravity.classevivaexpressive.feature.assistant.aria.AriaAttachedFile
import dev.antigravity.classevivaexpressive.feature.assistant.aria.AriaAttachmentNotice
import dev.antigravity.classevivaexpressive.feature.assistant.aria.AriaNavigator
import dev.antigravity.classevivaexpressive.feature.assistant.aria.AriaOverlayHost
import dev.antigravity.classevivaexpressive.feature.assistant.aria.AriaPageContext
import dev.antigravity.classevivaexpressive.feature.assistant.aria.AriaTextExtractionResult
import dev.antigravity.classevivaexpressive.feature.assistant.aria.AriaViewModel
import dev.antigravity.classevivaexpressive.feature.assistant.aria.sniffPhotoMimeFromStream
import dev.antigravity.classevivaexpressive.feature.assistant.aria.stageStreamSnapshot
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileSource
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileTypes
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPage
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPageRange
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaHomeMark
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaUnavailable
import dev.antigravity.fluidengine.aiui.aria.rememberFluidAskAriaState
import dev.antigravity.fluidengine.security.LocalFluidAppLock
import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLabels
import dev.antigravity.fluidengine.ui.fluid.share.FluidOpenResult
import dev.antigravity.fluidengine.ui.fluid.share.FluidOpenWith
import dev.antigravity.fluidengine.ui.fluid.share.rememberFluidNoOtherAppNotice
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidFileViewer
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPagePassword
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageSource
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidPageText
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerContent
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoProvider
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPosition
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerPresentation
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerResumeProvider
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerResumeSlot
import dev.antigravity.fluidengine.viewer.FluidPdfTextSource
import dev.antigravity.fluidengine.viewer.FluidViewerDocument
import dev.antigravity.fluidengine.viewer.FluidViewerFile
import dev.antigravity.fluidengine.viewer.FluidViewerPreset
import dev.antigravity.fluidengine.viewer.FluidViewerText
import dev.antigravity.fluidengine.viewer.FluidViewerTextException
import dev.antigravity.fluidengine.viewer.FluidViewerTextExtractor
import dev.antigravity.fluidengine.viewer.FluidViewerTextFailure
import dev.antigravity.fluidengine.viewer.FluidViewerType
import dev.antigravity.fluidengine.viewer.data.FluidDataFamily
import dev.antigravity.fluidengine.viewer.data.FluidDataText
import dev.antigravity.fluidengine.viewer.data.fluidDataViewerInfo
import dev.antigravity.fluidengine.viewer.fileActions
import dev.antigravity.fluidengine.viewer.office.FluidOfficeText
import dev.antigravity.fluidengine.viewer.office.officeInfo
import dev.antigravity.fluidengine.viewer.rememberFluidViewerFiles
import dev.antigravity.fluidengine.viewer.rememberFluidViewerResume
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal val ViewerAriaTextExtractors: List<FluidViewerTextExtractor> =
  FluidViewerText.builtIn + FluidOfficeText + FluidDataText

private const val LoadingDocumentNotice = "Caricamento del documento…"
private const val LockedPdfNotice = "Sblocca prima il PDF con la password per chiedere ad Aria."

/**
 * Host del visore in-app Fluid Engine 4.0 R35 (`FluidFileViewer` in modalita' foglio):
 * - supporta nativamente PDF in processo isolato (`:engine-viewer-pdf`), Office (`:engine-viewer-office`),
 *   dati/testi/EPUB/EML (`:engine-viewer-data`), immagini e testo di serie (`:engine-viewer`);
 * - espone il pannello «Informazioni» specifico per famiglia (`officeInfo` / `fluidDataViewerInfo`);
 * - conserva posizione e zoom fra riaperture (`FluidViewerResumeProvider`);
 * - monta «Chiedi ad Aria» nella toolbar (`FluidAskAriaHomeMark`) e nello slot `overlay` (`F9.17`),
 *   creando il ViewModel dedicato `viewer-aria` solo quando il visore e' effettivamente aperto.
 */
@Composable
fun SchoolFileViewerHost(
  request: SchoolViewerRequest?,
  onDismissRequest: () -> Unit,
  navigator: AriaNavigator,
  ownerStudentId: String? = null,
  isOwnerSessionActive: (String?) -> Boolean = { true },
) {
  if (request == null) return
  key(request, ownerStudentId) {
    SchoolFileViewerSheetContent(
      request = request,
      onDismissRequest = onDismissRequest,
      navigator = navigator,
      ownerStudentId = ownerStudentId,
      isOwnerSessionActive = isOwnerSessionActive,
    )
  }
}

@Composable
private fun SchoolFileViewerSheetContent(
  request: SchoolViewerRequest,
  onDismissRequest: () -> Unit,
  navigator: AriaNavigator,
  ownerStudentId: String?,
  isOwnerSessionActive: (String?) -> Boolean,
  viewerAriaViewModel: AriaViewModel = hiltViewModel(key = "viewer-aria"),
) {
  val context = LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  val appLock = LocalFluidAppLock.current
  val noOtherAppNotice = rememberFluidNoOtherAppNotice(LocalFluidLabels.current.viewer.frame.noOtherApp)
  val appContext = remember(context) { context.applicationContext }
  val viewerFiles = remember(request.files) {
    request.files.map { file ->
      FluidViewerFile(
        uri = file.uri,
        name = file.name,
        mimeType = file.mimeType,
        sizeBytes = file.sizeBytes,
        revision = file.revision,
      )
    }
  }
  val files = rememberFluidViewerFiles(viewerFiles)
  val resume = rememberFluidViewerResume(files)
  var currentIndex by rememberSaveable(request) { mutableIntStateOf(request.coercedInitialIndex) }
  val safeIndex = currentIndex.coerceIn(0, request.files.lastIndex)

  val viewerAriaState = rememberFluidAskAriaState()
  val viewerStatus by viewerAriaViewModel.status.collectAsStateWithLifecycle()
  val viewerTurn by viewerAriaViewModel.turn.collectAsStateWithLifecycle()
  val viewerAttachedFile by viewerAriaViewModel.attachedFile.collectAsStateWithLifecycle()
  val viewerAttachmentNotice by viewerAriaViewModel.attachmentNotice.collectAsStateWithLifecycle()
  val viewerUnavailable = remember(viewerStatus) { viewerAriaViewModel.unavailableFor(viewerStatus) }

  val activeFile = request.files[safeIndex]
  val activeFileKey = activeFile.identity ?: "viewer:${activeFile.uri}"
  val activeDoc = files.document(safeIndex)
  val pageSource = (activeDoc?.content as? FluidViewerContent.Pages)?.source
  val isPasswordLocked = (pageSource as? FluidPagePassword)?.locked == true
  val livePageCount = pageSource?.takeIf { !isPasswordLocked && it.countFinal && it.count > 0 }?.count
  val documentFailure = activeDoc?.failure

  // Ricorda se questo file e' stato protetto da password almeno una volta in questa sessione del visore:
  // in quel caso PampAI non puo' leggere il PDF cifrato in forma `Original` e Aria usa solo testo
  // estratto dal documento aperto sbloccato (`forceTextOnly = true`).
  var wasUnlockedByPassword by rememberSaveable(activeFileKey) { mutableStateOf(false) }
  // Ricorda se il documento e' gia' stato aperto e sbloccato prima di una eventuale ricreazione Activity:
  // se dopo rotazione PDFium lo riapre bloccato, preserva risposta/streaming/consenso in corso invece di azzerarli.
  var hadUnlockedDocument by rememberSaveable(activeFileKey) { mutableStateOf(false) }
  if (isPasswordLocked && !wasUnlockedByPassword) {
    wasUnlockedByPassword = true
  }

  val isDocumentLoading = activeDoc == null
  // Durante una ricreazione dell'Activity (rotazione/tema), `rememberFluidViewerFiles` riapre brevemente
  // il documento mentre `viewerAriaViewModel` ha gia' l'allegato e il turno/consenso in corso per lo
  // stesso file: non considerare "in caricamento" cio' che e' gia' agganciato per quello stesso file.
  val waitingInitialDocumentLoad = isDocumentLoading && viewerAttachedFile?.identity != activeFileKey

  val effectiveViewerUnavailable = remember(
    viewerUnavailable,
    waitingInitialDocumentLoad,
    documentFailure,
    isPasswordLocked,
    viewerAttachmentNotice,
    viewerTurn != null,
  ) {
    when {
      viewerUnavailable != null -> viewerUnavailable
      // Se esiste gia' una risposta/turno visibile (es. PDF protetto richiuso dopo rotazione),
      // NON passare `unavailable != null` a `FluidAskAriaHomeMark` (altrimenti `unavailableIs`
      // chiude la superficie e rende inaccessibile la risposta finche' il PDF non viene risbloccato).
      viewerTurn != null -> null
      waitingInitialDocumentLoad -> FluidAskAriaUnavailable(note = LoadingDocumentNotice)
      documentFailure != null -> FluidAskAriaUnavailable(
        note = documentFailure.notice?.takeIf(String::isNotBlank) ?: "Impossibile leggere questo file.",
      )
      isPasswordLocked -> FluidAskAriaUnavailable(note = LockedPdfNotice)
      viewerAttachmentNotice != null -> {
        val notice = viewerAttachmentNotice!!
        FluidAskAriaUnavailable(
          note = notice.message,
          actionLabel = notice.actionLabel,
          onAction = notice.action?.let { action -> { viewerAriaViewModel.triggerUnavailableAction(action) } },
        )
      }
      else -> null
    }
  }

  var lastAttachedKey by rememberSaveable(request) { mutableStateOf<String?>(null) }

  DisposableEffect(viewerAriaViewModel, context) {
    onDispose {
      if (shouldPreserveViewerAriaOnDispose(context.findActivity()?.isChangingConfigurations == true)) {
        // Durante la ricreazione Activity di un PDF sbloccato con password (`forceTextOnly`), il vecchio
        // `FluidPdfDocument` sta per essere chiuso da `rememberFluidViewerFiles`: scollega subito
        // l'allegato stantio (preservando turno e consenso pendente) cosi' un `onConsentResult` precoce
        // non puo' mai leggere il documento chiuso prima che PDFium segnali il nuovo stato bloccato.
        if (viewerAriaViewModel.attachedFile.value?.forceTextOnly == true) {
          viewerAriaViewModel.detachFilePreservingSession(AriaAttachmentNotice(message = LockedPdfNotice))
        }
      } else {
        viewerAriaViewModel.closeOrNewChat()
        viewerAriaViewModel.clearAttachedFile()
      }
    }
  }

  LaunchedEffect(effectiveViewerUnavailable != null, viewerTurn == null) {
    if (effectiveViewerUnavailable != null && viewerTurn == null && viewerAriaState.isOpen) {
      viewerAriaState.close()
    }
  }

  LaunchedEffect(
    activeFile,
    activeFileKey,
    activeDoc,
    livePageCount,
    isPasswordLocked,
    wasUnlockedByPassword,
    documentFailure,
    viewerStatus,
  ) {
    if (lastAttachedKey != null && lastAttachedKey != activeFileKey) {
      viewerAriaViewModel.closeOrNewChat()
      viewerAriaViewModel.clearAttachedFile()
      viewerAriaState.close()
      viewerAriaState.draft = ""
    }
    lastAttachedKey = activeFileKey

    if (activeDoc == null) {
      // Non allegare mai un file finche' il visore/PDFium non lo ha aperto (evita che un PDF protetto
      // da password parta verso PampAI prima che PDFium segnali `locked = true`).
      // Se pero' il documento era gia' stato aperto/sbloccato prima di una ricreazione Activity
      // (es. PDF protetto scollegato in `onDispose` durante la rotazione), NON chiamare
      // `rejectAttachedFile`: preserva risposta e consenso pendente finche' il file non si riapre.
      if (hadUnlockedDocument) {
        if (viewerAriaViewModel.attachedFile.value?.identity != activeFileKey) {
          viewerAriaViewModel.detachFilePreservingSession(
            AriaAttachmentNotice(
              message = if (wasUnlockedByPassword) LockedPdfNotice else LoadingDocumentNotice,
            ),
          )
        }
      } else if (viewerAriaViewModel.attachedFile.value?.identity != activeFileKey) {
        viewerAriaViewModel.rejectAttachedFile(AriaAttachmentNotice(message = LoadingDocumentNotice))
      }
      return@LaunchedEffect
    }

    if (documentFailure != null) {
      viewerAriaViewModel.rejectAttachedFile(
        AriaAttachmentNotice(
          message = documentFailure.notice?.takeIf(String::isNotBlank) ?: "Impossibile leggere questo file.",
        ),
      )
      return@LaunchedEffect
    }

    if (isPasswordLocked) {
      if (hadUnlockedDocument) {
        // Ricreazione Activity con PDF protetto gia' sbloccato in precedenza: scollega il file per
        // impedire nuovi invii ma preserva eventuale risposta gia' visibile o consenso pendente.
        viewerAriaViewModel.detachFilePreservingSession(AriaAttachmentNotice(message = LockedPdfNotice))
      } else {
        viewerAriaViewModel.rejectAttachedFile(AriaAttachmentNotice(message = LockedPdfNotice))
      }
      return@LaunchedEffect
    }

    hadUnlockedDocument = true

    // Cattura `activeDoc` sul thread principale (mai accedere a `FluidViewerFiles` da `ioDispatcher`).
    val capturedDocument: FluidViewerDocument = activeDoc
    val isImagePreset = capturedDocument.type.preset == FluidViewerPreset.Image
    val (providerMime, sniffedPhotoMime) = withContext(Dispatchers.IO) {
      val provider = runCatching { appContext.contentResolver.getType(activeFile.uri) }.getOrNull()
      val sniffed = if (isImagePreset) {
        sniffPhotoMimeFromStream { appContext.contentResolver.openInputStream(activeFile.uri) }
      } else {
        null
      }
      provider to sniffed
    }
    val attached = buildViewerAriaAttachedFile(
      appContext = appContext,
      file = activeFile,
      pageCount = livePageCount,
      forceTextOnly = wasUnlockedByPassword,
      capturedOpenDocument = capturedDocument,
      providerMime = providerMime,
      sniffedPhotoMime = sniffedPhotoMime,
    )
    viewerAriaViewModel.attachFile(attached)
  }

  // Il tipo riconosciuto dal visore; finche' il file non e' aperto, quello che dicono MIME ed estensione.
  val activeKind = activeDoc?.type?.kind ?: FluidFileKind.from(activeFile.mimeType, activeFile.name)
  val fileCount = request.files.size
  // Cambiando allegato (scorrendo fra i file) cambiano titolo, righe e spunti: la chiave e' il file attivo.
  val viewerPageContext = remember(activeFile, activeKind, livePageCount, safeIndex, fileCount) {
    AriaPageContext(
      page = AiAssistPage(
        title = readableViewerTitle(activeFile.name),
        kind = "viewer_file",
        lines = viewerAriaContextLines(
          fileName = activeFile.name,
          kind = activeKind,
          pageCount = livePageCount,
          position = safeIndex,
          total = fileCount,
        ),
      ),
      untrusted = true,
      suggestions = viewerAriaSuggestions(activeFile.name, activeFile.identity, activeKind),
    )
  }

  val ariaToolbarLabel = remember(effectiveViewerUnavailable) {
    if (effectiveViewerUnavailable != null) {
      "Chiedi ad Aria: ${effectiveViewerUnavailable.note}"
    } else {
      "Chiedi ad Aria"
    }
  }

  val guardedResume = remember(resume, ownerStudentId, isOwnerSessionActive) {
    wrapResumeProviderWithGuard(resume) { isOwnerSessionActive(ownerStudentId) }
  }

  FluidViewerResumeProvider(guardedResume) {
    FluidViewerInfoProvider(
      // La barra mostra il nome leggibile; il pannello «Informazioni» conserva quello originale completo.
      info = { index -> files.document(index)?.let(::resolveViewerDocumentInfo)?.let(::withReadableViewerTitle) },
    ) {
      FluidFileViewer(
        count = files.count,
        initial = request.coercedInitialIndex,
        content = files::content,
        onPageChange = { page -> currentIndex = page },
        fileActions = { index ->
          files.fileActions(index)?.let { actions ->
            val targetFile = request.files.getOrNull(index)
            // Avvolge solo le azioni che lasciano subito l'app (`share`, `openWith`, `print`, `more`):
            // - per `openWith`, verifica prima che esista almeno un'altra app compatibile (evita di
            //   concedere `allowLeaving()` se `FluidOpenWith` mostra solo l'avviso in-app) e revoca
            //   il permesso se l'avvio fallisce;
            // - NON concede `allowLeaving()` all'apertura del foglio interno `FluidShareSheet`
            //   (`shareItem` / `shareItemAtTap`), cosi' premere Home con il foglio aperto non aggira `FluidAppLock`.
            actions.copy(
              share = actions.share?.let { action -> { allowLeaving(); action() } },
              openWith = actions.openWith?.let { originalOpenWith ->
                if (targetFile != null) {
                  {
                    val hasTarget = FluidOpenWith.chooserIntent(
                      context,
                      FluidOpenWith.viewIntent(targetFile.uri, targetFile.mimeType, targetFile.name),
                      targetFile.name,
                    ) != null
                    if (hasTarget) allowLeaving()
                    val result = FluidOpenWith.openWith(
                      context = context,
                      uri = targetFile.uri,
                      mimeType = targetFile.mimeType,
                      title = targetFile.name,
                      onNoOtherApp = { noOtherAppNotice(targetFile.name) },
                    )
                    if (result != FluidOpenResult.Opened && result != FluidOpenResult.Chooser) {
                      appLock?.cancelLeaving()
                    }
                  }
                } else {
                  originalOpenWith
                }
              },
              print = actions.print?.let { action -> { allowLeaving(); action() } },
              more = actions.more.map { infoAction ->
                infoAction.copy(onClick = { allowLeaving(); infoAction.onClick() })
              },
            )
          }
        },
        onDismissRequest = {
          viewerAriaViewModel.closeOrNewChat()
          viewerAriaViewModel.clearAttachedFile()
          viewerAriaState.close()
          viewerAriaState.draft = ""
          onDismissRequest()
        },
        presentation = FluidViewerPresentation.Sheet,
        toolbar = {
          item(
            id = "aria",
            label = ariaToolbarLabel,
            onClick = { viewerAriaState.onHome() },
          ) {
            FluidAskAriaHomeMark(
              state = viewerAriaState,
              announce = false,
              unavailable = effectiveViewerUnavailable,
            )
          }
        },
        overlay = { backdrop ->
          AriaOverlayHost(
            ariaState = viewerAriaState,
            viewModel = viewerAriaViewModel,
            pageContext = viewerPageContext,
            backdrop = backdrop,
            navigator = navigator,
            sheetModalHostState = LocalFluidGlassModalHostState.current,
            fixedAttachmentMode = true,
            handleNavigation = false,
          )
        },
      )
    }
  }
}

internal fun shouldPreserveViewerAriaOnDispose(isChangingConfigurations: Boolean): Boolean = isChangingConfigurations

internal fun wrapResumeProviderWithGuard(
  delegate: (Int) -> FluidViewerResumeSlot?,
  allowWrites: () -> Boolean,
): (Int) -> FluidViewerResumeSlot? = { index ->
  delegate(index)?.let { slot ->
    object : FluidViewerResumeSlot by slot {
      override fun save(position: FluidViewerPosition) {
        if (allowWrites()) slot.save(position)
      }
    }
  }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}

/**
 * Sceglie il pannello «Informazioni» specifico per famiglia (Office, PDF, Data) oppure il profilo base.
 */
internal fun resolveViewerDocumentInfo(document: FluidViewerDocument): FluidViewerInfo = when {
  document.type.family == "office" -> document.officeInfo()
  document.type.family == FluidDataFamily.Id ||
    document.type.family == "pdf" ||
    document.details.isNotEmpty() -> fluidDataViewerInfo(document)
  else -> FluidViewerInfo(document.file.info)
}

internal fun isGenericMime(mime: String?): Boolean {
  val normalized = mime?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
  return normalized.isBlank() ||
    normalized == "application/octet-stream" ||
    normalized == "binary/octet-stream" ||
    normalized == "*/*"
}

/**
 * Risolve il MIME effettivo per Aria privilegiando il tipo realmente decodificato dal visore
 * ([detectedType], che segue precedenza engine estensione/firma > MIME dichiarato) e verificando
 * la coerenza col preset rilevato: cosi' un `.pdf` o `.jpg` servito erroneamente come `text/plain`
 * o `application/octet-stream` o `application/x-pdf` non viene mai passato ad Aria come testo.
 */
internal fun resolveViewerEffectiveMime(
  declaredMime: String?,
  detectedType: FluidViewerType?,
  providerMime: String?,
  fileName: String,
  sniffedPhotoMime: String? = null,
): String {
  if (detectedType?.executable == true) return "application/octet-stream"

  val familyMime = canonicalMimeForViewerFamily(detectedType?.family, detectedType?.familyType)
  if (familyMime != null) return familyMime

  val preset = detectedType?.preset
  if (preset == FluidViewerPreset.Pages && detectedType.family == null) return "application/pdf"

  fun acceptCandidate(raw: String?): String? {
    val normalized = raw?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
    if (isGenericMime(normalized)) return null
    val canonical = normalizeKnownMimeAlias(normalized!!)
    return canonical.takeIf { mimeMatchesViewerPreset(it, preset) }
  }

  // Firma reale dai primi byte per immagini decodificate dal visore (es. PNG salvato come `foto.gif`):
  // precede estensione e MIME dichiarato cosi' `attachFile` accetta subito il formato reale.
  val sniffedPhoto = if (preset == FluidViewerPreset.Image || preset == null || preset == FluidViewerPreset.Unknown) {
    acceptCandidate(sniffedPhotoMime)
  } else {
    null
  }
  if (sniffedPhoto != null) return sniffedPhoto

  val guessed = acceptCandidate(guessMimeFromFileName(fileName))
  val detectedMime = acceptCandidate(detectedType?.mimeType)
  val declared = acceptCandidate(declaredMime)
  val provider = acceptCandidate(providerMime)

  // Coerente con `FluidViewerType` (estensione > MIME dichiarato): per tipi nativi (es. `.jpg`
  // dichiarato erroneamente `image/png` o `text/plain`) privilegia estensione/provider coerenti col
  // preset prima del MIME dichiarato, evitando rifiuti di PampAI sulla firma dei byte.
  return guessed ?: provider ?: detectedMime ?: declared ?: "application/octet-stream"
}

private fun mimeMatchesViewerPreset(mime: String, preset: FluidViewerPreset?): Boolean = when (preset) {
  null, FluidViewerPreset.Unknown, FluidViewerPreset.Custom, FluidViewerPreset.Grid -> true
  FluidViewerPreset.Image -> mime.startsWith("image/")
  FluidViewerPreset.Video -> mime.startsWith("video/")
  FluidViewerPreset.Audio -> mime.startsWith("audio/")
  FluidViewerPreset.Pages -> AiAssistFileTypes.isPdf(mime)
  FluidViewerPreset.Text -> AiAssistFileTypes.isTextFamily(mime)
  else -> true
}

internal fun normalizeKnownMimeAlias(mime: String): String = when (mime) {
  "application/x-pdf",
  "application/acrobat",
  "applications/vnd.pdf",
  "text/pdf",
  "text/x-pdf",
  -> "application/pdf"
  "text/x-markdown" -> "text/markdown"
  "application/csv",
  "text/comma-separated-values",
  -> "text/csv"
  "text/rtf" -> "application/rtf"
  "text/xml" -> "application/xml"
  "text/json" -> "application/json"
  else -> mime
}

private fun canonicalMimeForViewerFamily(family: String?, familyType: String?): String? {
  val cleanFamily = family?.lowercase(Locale.ROOT)
  val cleanType = familyType?.lowercase(Locale.ROOT)
  if (cleanFamily == "pdf") return "application/pdf"
  return when (cleanType) {
    "pdf" -> "application/pdf"
    "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    "odt" -> "application/vnd.oasis.opendocument.text"
    "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
    "odp" -> "application/vnd.oasis.opendocument.presentation"
    "rtf" -> "application/rtf"
    "md", "markdown" -> "text/markdown"
    "html", "htm", "xhtml" -> "text/html"
    "csv" -> "text/csv"
    "tsv" -> "text/tab-separated-values"
    "json", "jsonc", "ndjson" -> "application/json"
    "xml", "plist" -> "application/xml"
    "epub" -> "application/epub+zip"
    "eml" -> "message/rfc822"
    "ics" -> "text/calendar"
    "vcf" -> "text/vcard"
    else -> null
  }
}

internal fun buildViewerAriaAttachedFile(
  appContext: Context,
  file: SchoolViewerFile,
  pageCount: Int?,
  forceTextOnly: Boolean = false,
  capturedOpenDocument: FluidViewerDocument?,
  providerMime: String? = runCatching { appContext.contentResolver.getType(file.uri) }.getOrNull(),
  sniffedPhotoMime: String? = null,
): AriaAttachedFile {
  val resolver = appContext.contentResolver
  val resolvedMime = resolveViewerEffectiveMime(
    declaredMime = file.mimeType,
    detectedType = capturedOpenDocument?.type,
    providerMime = providerMime,
    fileName = file.name,
    sniffedPhotoMime = sniffedPhotoMime,
  )
  val stageDir = File(appContext.cacheDir, "aria-stage")
  return AriaAttachedFile(
    name = file.name,
    mimeType = resolvedMime,
    sizeBytes = file.sizeBytes,
    identity = file.identity ?: "viewer:${file.uri}",
    revision = file.revision ?: "pending:$resolvedMime:${file.name}",
    pageCount = pageCount,
    forceTextOnly = forceTextOnly,
    openSource = {
      val pfd = runCatching { resolver.openFileDescriptor(file.uri, "r") }.getOrNull()
      if (pfd != null) {
        AiAssistFileSource.descriptor(pfd)
      } else {
        runCatching { resolver.openInputStream(file.uri) }.getOrNull()?.let { stream ->
          AiAssistFileSource.stream(stream, size = null)
        }
      }
    },
    prepareSnapshot = if (forceTextOnly) {
      null
    } else {
      {
        val ctx = currentCoroutineContext()
        stageStreamSnapshot(
          openStream = { resolver.openInputStream(file.uri) },
          stageDir = stageDir,
          name = file.name,
          mime = resolvedMime,
          onChunk = { ctx.ensureActive() },
        )
      }
    },
    extractText = { openRawSource, stagedFile, maxChars, maxUtf8Bytes, pages ->
      extractViewerFileTextForAria(
        appContext = appContext,
        stagedFile = stagedFile,
        fileName = file.name,
        mimeType = resolvedMime,
        useOpenDocumentForPdf = forceTextOnly,
        openDocument = capturedOpenDocument,
        openRawSource = openRawSource,
        maxChars = maxChars,
        maxUtf8Bytes = maxUtf8Bytes,
        pages = pages,
      )
    },
  )
}

internal class OpenPdfPageTextSource(
  private val pageSource: FluidPageSource,
  private val textSource: FluidPageText,
) : FluidPdfTextSource {
  override val pageCount: Int get() = pageSource.count

  override suspend fun pageText(page: Int): String? {
    val zeroBased = page - 1
    if (zeroBased !in 0 until pageSource.count) return null
    val layout = textSource.pageText(zeroBased)
    return layout.text.takeUnless { layout.isBlank }
  }
}

/**
 * Estrae il testo UTF-8 per Aria (forma `AiAssistFileForm.Text`) da un file aperto nel visore:
 * - per PDF non cifrati con snapshot immutabile ([stagedFile]): estrae direttamente da [stagedFile]
 *   via `FluidViewerText.pdf` (`FluidPdfAriaText` in `:engine-viewer-pdf`), cosi' testo e revisione
 *   SHA-256 della chat provengono sempre dagli **stessi identici byte** (zero TOCTOU anche se la
 *   cache riscrive il file allo stesso percorso);
 * - per PDF protetti da password sbloccati nel visore ([useOpenDocumentForPdf] = true) o test senza
 *   [stagedFile]: legge il documento aperto catturato sul thread principale (`OpenPdfPageTextSource`);
 * - per Office, EPUB, EML, Markdown, HTML, CSV, JSON, XML e testo usa `FluidViewerText.extract`
 *   con `FluidViewerText.builtIn + FluidOfficeText + FluidDataText` sulla copia privata immutabile.
 */
internal suspend fun extractViewerFileTextForAria(
  appContext: Context?,
  stagedFile: File?,
  fileName: String,
  mimeType: String,
  useOpenDocumentForPdf: Boolean = false,
  openDocument: FluidViewerDocument?,
  openRawSource: () -> AiAssistFileSource?,
  maxChars: Int,
  maxUtf8Bytes: Long,
  pages: AiAssistPageRange?,
  extractors: List<FluidViewerTextExtractor> = ViewerAriaTextExtractors,
): AriaTextExtractionResult {
  val extension = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase(Locale.ROOT)
  val isPdf = AiAssistFileTypes.isPdf(mimeType) || extension == "pdf"
  return try {
    val extracted = if (isPdf) {
      val pageRange = pages?.let { it.from..it.to }
      val openPages = (openDocument?.content as? FluidViewerContent.Pages)?.source
      if (openPages is FluidPagePassword && openPages.locked) {
        return AriaTextExtractionResult.Damaged
      }
      if (!useOpenDocumentForPdf && stagedFile != null && appContext != null) {
        FluidViewerText.pdf(
          context = appContext,
          uri = Uri.fromFile(stagedFile),
          pages = pageRange,
          maxChars = maxChars,
          language = "it",
        )
      } else if (openPages != null && openPages is FluidPageText && openPages.count > 0) {
        FluidViewerText.pdf(
          source = OpenPdfPageTextSource(openPages, openPages),
          pages = pageRange,
          maxChars = maxChars,
          language = "it",
        )
      } else {
        return AriaTextExtractionResult.NoText
      }
    } else {
      val rawSource = openRawSource() ?: return AriaTextExtractionResult.Damaged
      try {
        rawSource.open().use { input ->
          FluidViewerText.extract(
            input = input,
            mime = mimeType,
            extension = extension,
            maxChars = maxChars,
            extractors = extractors,
          )
        }
      } finally {
        runCatching { rawSource.close() }
      }
    }

    if (extracted.text.isBlank()) {
      return AriaTextExtractionResult.NoText
    }
    val utf8 = trimUtf8CodePointSafe(extracted.text, maxUtf8Bytes)
    if (utf8.isEmpty()) {
      return AriaTextExtractionResult.TooLarge(maxUtf8Bytes)
    }
    AriaTextExtractionResult.Ready(AiAssistFileSource.bytes(utf8))
  } catch (ce: CancellationException) {
    throw ce
  } catch (e: FluidViewerTextException) {
    when (e.failure) {
      FluidViewerTextFailure.NoText -> AriaTextExtractionResult.NoText
      FluidViewerTextFailure.Damaged -> AriaTextExtractionResult.Damaged
      FluidViewerTextFailure.Unsupported, FluidViewerTextFailure.Sensitive -> AriaTextExtractionResult.Unsupported
    }
  } catch (_: Throwable) {
    AriaTextExtractionResult.Damaged
  }
}

/**
 * Taglia [text] al piu' a [maxBytes] byte UTF-8 senza mai spezzare una sequenza UTF-8 multibyte
 * ne' una coppia surrogata UTF-16.
 */
internal fun trimUtf8CodePointSafe(text: String, maxBytes: Long): ByteArray {
  val limit = maxBytes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt().coerceAtLeast(0)
  val full = text.toByteArray(Charsets.UTF_8)
  if (full.size <= limit) return full
  var bytesUsed = 0
  var charIndex = 0
  while (charIndex < text.length) {
    val cp = text.codePointAt(charIndex)
    val charCount = Character.charCount(cp)
    val utf8Len = when {
      cp <= 0x7F -> 1
      cp <= 0x7FF -> 2
      cp <= 0xFFFF -> 3
      else -> 4
    }
    if (bytesUsed + utf8Len > limit) break
    bytesUsed += utf8Len
    charIndex += charCount
  }
  return text.substring(0, charIndex).toByteArray(Charsets.UTF_8)
}

internal fun guessMimeFromFileName(fileName: String): String {
  val ext = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase(Locale.ROOT)
  return when (ext) {
    "pdf" -> "application/pdf"
    "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    "odt" -> "application/vnd.oasis.opendocument.text"
    "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
    "odp" -> "application/vnd.oasis.opendocument.presentation"
    "rtf" -> "application/rtf"
    "txt" -> "text/plain"
    "md", "markdown" -> "text/markdown"
    "html", "htm" -> "text/html"
    "csv" -> "text/csv"
    "tsv" -> "text/tab-separated-values"
    "json" -> "application/json"
    "xml" -> "application/xml"
    "epub" -> "application/epub+zip"
    "eml" -> "message/rfc822"
    "ics" -> "text/calendar"
    "vcf" -> "text/vcard"
    "png" -> "image/png"
    "jpg", "jpeg" -> "image/jpeg"
    "webp" -> "image/webp"
    "gif" -> "image/gif"
    else -> "application/octet-stream"
  }
}
