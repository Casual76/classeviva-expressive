package dev.antigravity.classevivaexpressive.feature.assistant.aria

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.classevivaexpressive.core.assistant.actions.AppPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsent
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistConsentState
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistEntry
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileSource
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileTypes
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistPage
import dev.antigravity.fluidengine.aiui.aria.FluidAskAria
import dev.antigravity.fluidengine.aiui.aria.FluidAskAriaState
import dev.antigravity.fluidengine.ui.fluid.FluidAlert
import dev.antigravity.fluidengine.ui.fluid.FluidAlertAction
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidCapsuleAction
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHost
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.FluidGlassSheet
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSheetDetent
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.GlassBackdropState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassModalHostState
import dev.antigravity.fluidengine.ui.fluid.icons.AttachFile
import dev.antigravity.fluidengine.ui.fluid.icons.Close
import dev.antigravity.fluidengine.ui.fluid.icons.Description
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Azione di navigazione chiesta da PampAI/Aria tramite il tool federato `cv_apri`. */
fun interface AriaNavigator {
  fun open(page: AppPage, itemId: String?)
}

/**
 * Superficie «Chiedi ad Aria» (Fluid Engine 4.0 R35) montata nell'overlay radice della shell.
 *
 * Gestisce:
 * - [FluidAskAria] collegata a [AriaViewModel] (`AiAssistClient`);
 * - il foglio «Cosa vede Aria» (`FluidGlassSheet` sul root `FluidGlassModalHost`) + allegati file (`ScopeFile`);
 * - i launcher `StartActivityForResult` per il consenso (`AiAssistConsent`) e «Continua in PampAI»;
 * - la riconciliazione robusta di `ariaState.pending` dopo ricomposizione o morte del processo;
 * - la guida all'installazione quando Pampa Store non e' sul telefono (`AiAssistTexts.installHint`);
 * - l'aggiornamento automatico dello stato di PampAI al rientro in primo piano (`ON_RESUME`).
 */
@Composable
fun BoxScope.AriaOverlayHost(
  ariaState: FluidAskAriaState,
  viewModel: AriaViewModel,
  pageContext: AriaPageContext,
  backdrop: GlassBackdropState,
  navigator: AriaNavigator,
  sheetModalHostState: FluidGlassModalHostState? = null,
  fixedAttachmentMode: Boolean = false,
  handleNavigation: Boolean = true,
) {
  val context = LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val status by viewModel.status.collectAsStateWithLifecycle()
  val turn by viewModel.turn.collectAsStateWithLifecycle()
  val includePage by viewModel.includePage.collectAsStateWithLifecycle()
  val attachedFile by viewModel.attachedFile.collectAsStateWithLifecycle()
  val isPreparingAttachment by viewModel.isPreparingAttachment.collectAsStateWithLifecycle()
  val attachmentNotice by viewModel.attachmentNotice.collectAsStateWithLifecycle()
  val canContinue by viewModel.canContinueInPampai.collectAsStateWithLifecycle()
  val needsUpdateAction by viewModel.needsUpdateActionForError.collectAsStateWithLifecycle()
  val pendingConsentLaunch by viewModel.pendingConsentLaunch.collectAsStateWithLifecycle()
  val pendingRelease by viewModel.pendingRelease.collectAsStateWithLifecycle()
  val activeRequestId by viewModel.activeRequestId.collectAsStateWithLifecycle()
  val sessionResetCounter by viewModel.sessionResetCounter.collectAsStateWithLifecycle()
  val navigation by viewModel.navigation.collectAsStateWithLifecycle()

  var showWhatAriaSees by remember { mutableStateOf(false) }
  var installHintMessage by remember { mutableStateOf<String?>(null) }
  var launchedConsentRequestId by rememberSaveable { mutableStateOf<String?>(null) }

  // Aggiorna lo stato di PampAI quando l'utente rientra da Pampa Store o dalle impostazioni di PampAI.
  DisposableEffect(lifecycleOwner, viewModel) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        viewModel.refreshStatus()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val consentLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.StartActivityForResult(),
  ) { result ->
    val requestId = launchedConsentRequestId
    launchedConsentRequestId = null
    if (requestId != null) {
      viewModel.onConsentResult(requestId, AiAssistConsent.resultOf(result.resultCode, result.data))
    }
  }

  val openChatLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.StartActivityForResult(),
  ) {
    viewModel.refreshStatus()
  }

  val documentPickerLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      val appContext = context.applicationContext
      viewModel.prepareAttachment { resolveAttachedFile(appContext, uri) }
    }
  }

  // Transizione di consenso state-backed: non si perde tra composizioni o cambi di configurazione.
  LaunchedEffect(pendingConsentLaunch) {
    val launch = pendingConsentLaunch ?: return@LaunchedEffect
    launchedConsentRequestId = launch.requestId
    viewModel.consumeConsentLaunch(launch.requestId)
    allowLeaving()
    val started = runCatching { consentLauncher.launch(launch.intent) }.isSuccess
    if (!started) {
      launchedConsentRequestId = null
      viewModel.onConsentResult(launch.requestId, null)
    }
  }

  // Riconciliazione di `ariaState.pending`: gestisce sia gli sblocchi espliciti dal ViewModel sia
  // il ripristino orfano dopo morte del processo (`FluidAskAriaState.Saver`).
  LaunchedEffect(ariaState.pending?.id, activeRequestId, pendingRelease) {
    reconcilePendingAriaState(
      ariaState = ariaState,
      activeRequestId = activeRequestId,
      pendingRelease = pendingRelease,
      onReleaseConsumed = viewModel::consumeReleaseRequest,
    )
  }

  // Cambio studente o logout: chiude e azzera subito la superficie della sessione precedente.
  var seenSessionReset by remember { mutableStateOf(sessionResetCounter) }
  LaunchedEffect(sessionResetCounter) {
    if (sessionResetCounter != seenSessionReset) {
      seenSessionReset = sessionResetCounter
      showWhatAriaSees = false
      installHintMessage = null
      ariaState.close()
      ariaState.draft = ""
    }
  }

  LaunchedEffect(viewModel, context) {
    viewModel.effects.collect { effect ->
      when (effect) {
        is AriaUiEffect.OpenExternalIntent -> {
          allowLeaving()
          runCatching { context.startActivity(effect.intent) }
        }
        is AriaUiEffect.OpenChatForResult -> {
          allowLeaving()
          runCatching { openChatLauncher.launch(effect.intent) }
        }
        is AriaUiEffect.ShowInstallHint -> {
          installHintMessage = effect.message
        }
      }
    }
  }

  LaunchedEffect(navigation, handleNavigation) {
    if (!handleNavigation) return@LaunchedEffect
    val request = navigation ?: return@LaunchedEffect
    viewModel.consumeNavigation()
    ariaState.onPageInteraction()
    navigator.open(request.page, request.itemId)
  }

  FluidAskAria(
    state = ariaState,
    turn = turn,
    backdrop = backdrop,
    onSend = { request ->
      viewModel.ask(
        request = request,
        pageContext = if (fixedAttachmentMode) null else pageContext,
        requireAttachment = fixedAttachmentMode,
      )
    },
    onStop = { viewModel.stop() },
    onRetry = { viewModel.retry() },
    onClose = { viewModel.closeOrNewChat(preserveAttachmentNotice = fixedAttachmentMode) },
    onNewChat = { viewModel.closeOrNewChat(preserveAttachmentNotice = fixedAttachmentMode) },
    suggestions = pageContext.suggestions,
    onAdd = { showWhatAriaSees = true },
    tray = when {
      isPreparingAttachment -> {
        {
          Row(
            modifier = Modifier
              .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f),
                shape = RoundedCornerShape(999.dp),
              )
              .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            FluidIcon(FluidIcons.Description, contentDescription = null)
            Text(
              text = "Preparazione allegato…",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            FluidCapsuleAction(
              icon = FluidIcons.Close,
              contentDescription = "Annulla allegato",
              onClick = viewModel::clearAttachedFile,
              size = 28.dp,
            )
          }
        }
      }
      attachedFile != null -> {
        val file = attachedFile!!
        {
          Row(
            modifier = Modifier
              .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f),
                shape = RoundedCornerShape(999.dp),
              )
              .padding(
                start = 10.dp,
                end = if (fixedAttachmentMode) 10.dp else 4.dp,
                top = 4.dp,
                bottom = 4.dp,
              ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            FluidIcon(FluidIcons.Description, contentDescription = null)
            Text(
              text = file.name,
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (!fixedAttachmentMode) {
              FluidCapsuleAction(
                icon = FluidIcons.Close,
                contentDescription = "Rimuovi allegato",
                onClick = viewModel::clearAttachedFile,
                size = 28.dp,
              )
            }
          }
        }
      }
      attachmentNotice != null -> {
        {
          Row(
            modifier = Modifier
              .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
                shape = RoundedCornerShape(999.dp),
              )
              .padding(
                start = 10.dp,
                end = if (fixedAttachmentMode) 10.dp else 4.dp,
                top = 4.dp,
                bottom = 4.dp,
              ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            FluidIcon(FluidIcons.Description, contentDescription = null)
            Text(
              text = if (fixedAttachmentMode) "File non disponibile per Aria" else "Allegato non caricato",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.error,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (!fixedAttachmentMode) {
              FluidCapsuleAction(
                icon = FluidIcons.Close,
                contentDescription = "Ignora avviso allegato",
                onClick = viewModel::clearAttachmentNotice,
                size = 28.dp,
              )
            }
          }
        }
      }
      else -> null
    },
    details = if (needsUpdateAction) {
      {
        FluidButton(
          text = "Aggiorna PampAI",
          onClick = { viewModel.triggerUnavailableAction(AiAssistEntry.ActionUpdate) },
          style = FluidButtonStyle.Tinted,
          size = FluidButtonSize.Small,
        )
      }
    } else {
      null
    },
    onCopy = {
      val text = turn?.answer?.takeIf(String::isNotBlank) ?: return@FluidAskAria
      val clipboard = context.getSystemService(ClipboardManager::class.java)
      clipboard?.setPrimaryClip(ClipData.newPlainText("Risposta di Aria", text))
    },
    onContinue = if (canContinue) {
      { viewModel.continueInPampai() }
    } else {
      null
    },
  )

  // Host dedicato per i fogli e gli avvisi di Aria («Cosa vede Aria» e «Installa o aggiorna PampAI»):
  // se passato dal chiamante (`MainApp`) viene montato sopra il contenitore oscurato per TalkBack;
  // altrimenti resta incapsulato qui.
  val localModalHostState = rememberFluidGlassModalHostState()
  val ariaModalHostState = sheetModalHostState ?: localModalHostState
  CompositionLocalProvider(LocalFluidGlassModalHostState provides ariaModalHostState) {
    FluidGlassSheet(
      visible = showWhatAriaSees,
      onDismissRequest = { showWhatAriaSees = false },
      detents = setOf(FluidSheetDetent.Medium),
      paneTitle = "Cosa vede Aria",
    ) {
      val pageConsentDenied = status?.pageConsent == AiAssistConsentState.Denied
      val currentFile = attachedFile
      val currentNotice = attachmentNotice
      val hasAttachmentOrNotice = currentFile != null || isPreparingAttachment || currentNotice != null
      val effectiveIncludePage = includePage && !pageConsentDenied && !hasAttachmentOrNotice
      Column(
        modifier = Modifier
          .then(
            if (installHintMessage != null) {
              Modifier.clearAndSetSemantics { hideFromAccessibility() }
            } else {
              Modifier
            },
          )
          .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = "Cosa vede Aria",
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        FluidListGroup {
          if (!fixedAttachmentMode) {
            val page = pageContext.page
            val maxFormatted = String.format(Locale.ITALY, "%,d", AiAssistPage.MaxTotalChars)
            val scopeNote = when {
              currentNotice != null -> "Allegato non caricato: ignora l'avviso per inviare la pagina"
              hasAttachmentOrNotice -> "Con un file allegato la pagina non viene inviata"
              pageConsentDenied -> "Hai negato l'invio della pagina in PampAI"
              pageContext.untrusted -> "${page.length} caratteri su $maxFormatted · solo lettura del registro"
              else -> "${page.length} caratteri su $maxFormatted: passa solo con la domanda"
            }
            FluidToggleRow(
              title = "La pagina «${page.title}»",
              checked = effectiveIncludePage,
              onCheckedChange = viewModel::setIncludePage,
              subtitle = scopeNote,
              enabled = !pageConsentDenied && !hasAttachmentOrNotice,
            )
            FluidListDivider()
          }
          when {
            isPreparingAttachment -> {
              FluidListRow(
                title = "Preparazione allegato…",
                subtitle = if (fixedAttachmentMode) "Attendi un istante…" else "Attendi un istante · tocca per annullare",
                leading = { FluidIcon(FluidIcons.Description, contentDescription = null) },
                onClick = if (fixedAttachmentMode) null else viewModel::clearAttachedFile,
              )
            }
            currentFile != null -> {
              FluidListRow(
                title = currentFile.name,
                subtitle = if (fixedAttachmentMode) {
                  "File aperto nel visore · inviato ad Aria con la domanda"
                } else {
                  "Allegato pronto per la domanda · tocca per rimuovere"
                },
                leading = { FluidIcon(FluidIcons.Description, contentDescription = null) },
                onClick = if (fixedAttachmentMode) null else viewModel::clearAttachedFile,
              )
            }
            fixedAttachmentMode -> {
              FluidListRow(
                title = pageContext.page.title,
                subtitle = "File aperto nel visore",
                leading = { FluidIcon(FluidIcons.Description, contentDescription = null) },
              )
            }
            else -> {
              FluidListRow(
                title = "Allega un file…",
                subtitle = "PDF, immagini o testo inviati ad Aria in modo sicuro",
                leading = { FluidIcon(FluidIcons.AttachFile, contentDescription = null) },
                onClick = {
                  allowLeaving()
                  runCatching { documentPickerLauncher.launch(arrayOf("*/*")) }
                },
              )
            }
          }
        }
        currentNotice?.let { notice ->
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FluidInlineMessage(
              message = notice.message,
              tone = FluidTone.Warning,
            )
            val action = notice.action
            val actionLabel = notice.actionLabel
            if (action != null && actionLabel != null) {
              FluidButton(
                text = actionLabel,
                onClick = { viewModel.triggerUnavailableAction(action) },
                style = FluidButtonStyle.Tinted,
                size = FluidButtonSize.Small,
                fillWidth = true,
              )
            }
            if (!fixedAttachmentMode) {
              FluidButton(
                text = "Continua senza allegato",
                onClick = viewModel::clearAttachmentNotice,
                style = FluidButtonStyle.Plain,
                size = FluidButtonSize.Small,
                fillWidth = true,
              )
            }
          }
        }
        val outline = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
        Text(
          text = when {
            isPreparingAttachment -> "Preparazione dell'allegato in corso: la pagina non parte."
            currentNotice != null && fixedAttachmentMode -> "Questo file non può essere letto da Aria con la configurazione attuale di PampAI."
            currentNotice != null -> "L'allegato non è stato caricato: rimuovi l'avviso per inviare una domanda sulla pagina."
            currentFile != null -> "Con un file allegato la pagina non parte: Aria riceve solo la domanda e «${currentFile.name}»."
            fixedAttachmentMode -> "Aria riceve solo la domanda e il file aperto nel visore."
            pageConsentDenied -> "La pagina non parte: hai negato il permesso in PampAI."
            effectiveIncludePage -> pageContext.page.preview()
            else -> "La pagina non parte: Aria riceve solo la domanda."
          },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, outline, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        )
        FluidSectionFootnote(
          if ((pageContext.untrusted && effectiveIncludePage) || currentFile != null) {
            "Contiene testo o file esterni: Aria può leggere il registro, ma non esegue azioni. Le chiavi e i modelli restano in PampAI."
          } else {
            "Aria non vede il resto dell'app. Le chiavi e i modelli restano in PampAI."
          },
        )
        FluidButton(
          text = "Fatto",
          onClick = { showWhatAriaSees = false },
          enabled = !isPreparingAttachment,
          style = FluidButtonStyle.Tinted,
          fillWidth = true,
        )
      }
    }

    installHintMessage?.let { hint ->
      FluidAlert(
        onDismissRequest = { installHintMessage = null },
        title = "Installa o aggiorna PampAI",
        message = hint,
        actions = listOf(
          FluidAlertAction("OK", { installHintMessage = null }),
        ),
      )
    }
  }

  if (sheetModalHostState == null) {
    FluidGlassModalHost(
      state = localModalHostState,
      backdrop = backdrop,
    )
  }
}

/**
 * Riconcilia `FluidAskAriaState.pending` con lo stato del ViewModel:
 * applica gli sblocchi espliciti (`pendingRelease`) e libera eventuali `pending` orfani ripristinati
 * dal `Saver` dopo morte del processo.
 */
internal fun reconcilePendingAriaState(
  ariaState: FluidAskAriaState,
  activeRequestId: String?,
  pendingRelease: PendingAriaRelease?,
  onReleaseConsumed: (String) -> Unit,
) {
  if (pendingRelease != null) {
    ariaState.release(pendingRelease.requestId, restoreDraft = pendingRelease.restoreDraft)
    onReleaseConsumed(pendingRelease.requestId)
    return
  }
  val waiting = ariaState.pending ?: return
  if (activeRequestId != waiting.id) {
    ariaState.release(waiting.id, restoreDraft = true)
  }
}

private const val MAX_STAGE_SNAPSHOT_BYTES: Long = 64L * 1024L * 1024L
private const val STALE_STAGE_MAX_AGE_MS: Long = 60L * 60L * 1000L

private class RefCountedStagedFile(private val file: File) {
  private val refs = AtomicInteger(1)

  private fun retain(): Boolean {
    while (true) {
      val current = refs.get()
      if (current <= 0) return false
      if (refs.compareAndSet(current, current + 1)) return true
    }
  }

  fun release() {
    if (refs.decrementAndGet() == 0) {
      runCatching { file.delete() }
    }
  }

  fun openSource(sizeBytes: Long): AiAssistFileSource? {
    if (!retain()) return null
    val released = AtomicBoolean(false)
    fun releaseOnce() {
      if (released.compareAndSet(false, true)) release()
    }
    return object : AiAssistFileSource() {
      override val size: Long = sizeBytes
      @Volatile private var openedStream: InputStream? = null

      override fun open(): InputStream {
        val raw = try {
          FileInputStream(file)
        } catch (t: Throwable) {
          releaseOnce()
          throw t
        }
        val wrapped = object : FilterInputStream(raw) {
          override fun close() {
            try {
              super.close()
            } finally {
              releaseOnce()
            }
          }
        }
        openedStream = wrapped
        return wrapped
      }

      override fun close() {
        runCatching { openedStream?.close() }
        releaseOnce()
      }
    }
  }
}

/**
 * Legge lo stream sorgente **una sola volta** scrivendolo in una copia privata immutabile dentro
 * [stageDir] mentre calcola SHA-256 sugli stessi identici byte: cosi' l'impronta `revision` salvata
 * in `AiAssistFileChats` e i byte trasmessi a PampAI coincidono sempre (zero TOCTOU).
 * La copia temporanea viene rimossa automaticamente quando sia `executeFileAsk` sia il trasferimento
 * del ponte hanno rilasciato il proprio riferimento.
 */
fun stageStreamSnapshot(
  openStream: () -> InputStream?,
  stageDir: File,
  name: String,
  mime: String,
  maxStageBytes: Long = MAX_STAGE_SNAPSHOT_BYTES,
  onChunk: () -> Unit = {},
): AriaFileSnapshot? {
  val stream = runCatching { openStream() }.getOrNull() ?: return null
  stageDir.mkdirs()
  val cutoff = System.currentTimeMillis() - STALE_STAGE_MAX_AGE_MS
  runCatching {
    stageDir.listFiles()?.forEach { orphan ->
      if (orphan.isFile && orphan.name.endsWith(".tmp") && orphan.lastModified() in 1L until cutoff) {
        orphan.delete()
      }
    }
  }
  val stagedFile = File(stageDir, "aria-${UUID.randomUUID()}.tmp")
  try {
    val digest = MessageDigest.getInstance("SHA-256")
    val head = ByteArray(16)
    var headLen = 0
    var total = 0L
    var exceeded = false
    stream.use { input ->
      FileOutputStream(stagedFile).use { out ->
        val buf = ByteArray(16 * 1024)
        while (true) {
          onChunk()
          val read = input.read(buf)
          if (read < 0) break
          if (headLen < head.size) {
            val copy = minOf(read, head.size - headLen)
            System.arraycopy(buf, 0, head, headLen, copy)
            headLen += copy
          }
          total += read
          if (total > maxStageBytes) {
            exceeded = true
            break
          }
          digest.update(buf, 0, read)
          out.write(buf, 0, read)
        }
      }
    }
    if (exceeded) {
      runCatching { stagedFile.delete() }
      return AriaFileSnapshot(
        revision = "oversize:${UUID.randomUUID()}:$mime:$name",
        sizeBytes = total,
        openSource = { null },
        exceedsStageLimit = true,
        stageLimitBytes = maxStageBytes,
      )
    }
    val sniffedPhotoMime = sniffSupportedPhotoMime(head, headLen)
    val hex = digest.digest().joinToString("") { "%02x".format(it) }
    val refCounted = RefCountedStagedFile(stagedFile)
    val ownerReleased = AtomicBoolean(false)
    return AriaFileSnapshot(
      revision = "sha256:$hex:$total:$mime:$name",
      sizeBytes = total,
      openSource = { refCounted.openSource(total) },
      release = { if (ownerReleased.compareAndSet(false, true)) refCounted.release() },
      stagedFile = stagedFile,
      sniffedPhotoMime = sniffedPhotoMime,
    )
  } catch (ce: CancellationException) {
    runCatching { stagedFile.delete() }
    throw ce
  } catch (_: Throwable) {
    runCatching { stagedFile.delete() }
    return null
  }
}

fun sniffSupportedPhotoMime(head: ByteArray, length: Int): String? = when (AiAssistFileTypes.sniff(head, length)) {
  AiAssistFileTypes.Sniffed.Jpeg -> AiAssistFileTypes.Jpeg
  AiAssistFileTypes.Sniffed.Png -> AiAssistFileTypes.Png
  AiAssistFileTypes.Sniffed.Webp -> AiAssistFileTypes.Webp
  AiAssistFileTypes.Sniffed.Heif -> AiAssistFileTypes.Heic
  else -> null
}

fun sniffPhotoMimeFromStream(openStream: () -> InputStream?): String? = runCatching {
  openStream()?.use { input ->
    val head = ByteArray(16)
    var readTotal = 0
    while (readTotal < head.size) {
      val n = input.read(head, readTotal, head.size - readTotal)
      if (n <= 0) break
      readTotal += n
    }
    sniffSupportedPhotoMime(head, readTotal)
  }
}.getOrNull()

private fun resolveAttachedFile(context: Context, uri: Uri): AriaAttachedFile? {
  val appContext = context.applicationContext
  val resolver = appContext.contentResolver
  var displayName: String? = null
  var sizeBytes: Long? = null
  runCatching {
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) {
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
        if (nameIndex >= 0) displayName = cursor.getString(nameIndex)
        if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) sizeBytes = cursor.getLong(sizeIndex)
      }
    }
  }
  val rawMime = resolver.getType(uri)?.takeIf(String::isNotBlank) ?: "application/octet-stream"
  val sniffedPhotoMime = if (
    rawMime.startsWith("image/", ignoreCase = true) ||
    rawMime.equals("application/octet-stream", ignoreCase = true) ||
    rawMime.equals("binary/octet-stream", ignoreCase = true) ||
    rawMime == "*/*"
  ) {
    sniffPhotoMimeFromStream { resolver.openInputStream(uri) }
  } else {
    null
  }
  val mime = sniffedPhotoMime ?: rawMime
  val name = displayName?.takeIf(String::isNotBlank) ?: uri.lastPathSegment ?: "file"
  val identity = "uri:${uri}"
  val stageDir = File(appContext.cacheDir, "aria-stage")
  return AriaAttachedFile(
    name = name,
    mimeType = mime,
    sizeBytes = sizeBytes,
    identity = identity,
    revision = "pending:$mime:$name",
    openSource = {
      val pfd = runCatching { resolver.openFileDescriptor(uri, "r") }.getOrNull()
      if (pfd != null) {
        AiAssistFileSource.descriptor(pfd)
      } else {
        runCatching { resolver.openInputStream(uri) }.getOrNull()?.let { stream ->
          AiAssistFileSource.stream(stream, size = null)
        }
      }
    },
    prepareSnapshot = {
      val ctx = currentCoroutineContext()
      stageStreamSnapshot(
        openStream = { resolver.openInputStream(uri) },
        stageDir = stageDir,
        name = name,
        mime = mime,
        onChunk = { ctx.ensureActive() },
      )
    },
  )
}
