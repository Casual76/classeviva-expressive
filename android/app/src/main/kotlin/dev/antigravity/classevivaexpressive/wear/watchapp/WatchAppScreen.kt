package dev.antigravity.classevivaexpressive.wear.watchapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidIndeterminateBar
import dev.antigravity.fluidengine.ui.fluid.FluidProgressBar
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidStepProgress
import dev.antigravity.fluidengine.ui.fluid.FluidTextField
import dev.antigravity.fluidengine.ui.fluid.FluidToggleRow
import dev.antigravity.fluidengine.ui.fluid.icons.CloudDownload
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Info
import dev.antigravity.fluidengine.ui.fluid.icons.Schedule
import dev.antigravity.fluidengine.ui.fluid.icons.SystemUpdateAlt
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** La pagina «Orologio» delle Impostazioni, col suo ViewModel. */
@Composable
fun WatchAppRoute(onBack: () -> Unit, viewModel: WatchAppViewModel = hiltViewModel()) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  WatchAppScreen(
    state = state,
    onBack = onBack,
    onRefresh = viewModel::refresh,
    onAction = viewModel::onAction,
    onCancel = viewModel::cancel,
    onAutoUpdate = viewModel::setAutoUpdate,
    onShowFirstInstall = viewModel::showFirstInstall,
    onAddress = viewModel::onAddressChange,
    onCode = viewModel::onCodeChange,
    onConnectPort = viewModel::onConnectPortChange,
    onUseSuggestion = viewModel::useSuggestion,
    onInstall = viewModel::startInstall,
    onResetInstall = viewModel::resetInstall,
  )
}

/**
 * L'app Classeviva sull'orologio: il collegamento, la versione installata e quella disponibile, l'aggiornamento con
 * l'avanzamento e il motivo di un errore, e la prima installazione dal telefono col debug wireless di Wear OS.
 */
@Composable
fun WatchAppScreen(
  state: WatchAppPageState,
  onBack: () -> Unit,
  onRefresh: () -> Unit,
  onAction: (WatchAppAction) -> Unit,
  onCancel: () -> Unit,
  onAutoUpdate: (Boolean) -> Unit,
  onShowFirstInstall: (Boolean) -> Unit,
  onAddress: (String) -> Unit,
  onCode: (String) -> Unit,
  onConnectPort: (String) -> Unit,
  onUseSuggestion: () -> Unit,
  onInstall: () -> Unit,
  onResetInstall: () -> Unit,
) {
  val status = state.status
  FluidScreen(
    title = "Orologio",
    subtitle = "Classeviva su Wear OS",
    ambient = FeatureIdentity.Settings.ambient(),
    onBack = onBack,
    isRefreshing = state.refreshing,
    onRefresh = onRefresh,
  ) {
    item(key = "watch:link") {
      Column {
        FluidSectionHeader(title = "Collegamento")
        FluidListGroup(glass = true) {
          FluidListRow(
            title = status.connection,
            subtitle = "Stato del collegamento",
            tone = status.connectionTone,
            leading = { FluidIcon(FluidIcons.Schedule, contentDescription = null) },
            disclosure = false,
          )
          FluidListDivider()
          FluidListRow(title = "Versione installata", subtitle = status.installedVersion, disclosure = false)
          FluidListDivider()
          FluidListRow(title = "Versione disponibile", subtitle = status.availableVersion, disclosure = false)
        }
      }
    }
    item(key = "watch:update") {
      Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FluidSectionHeader(title = "Aggiornamento")
        FluidListGroup(glass = true) {
          FluidListRow(
            title = status.title,
            subtitle = status.detail.orEmpty(),
            tone = status.tone,
            leading = { FluidIcon(FluidIcons.SystemUpdateAlt, contentDescription = null) },
            disclosure = false,
          )
          if (status.showProgress) {
            val progress = status.progress
            val bar = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
            if (progress != null) FluidProgressBar(progress = { progress }, modifier = bar) else FluidIndeterminateBar(modifier = bar)
          }
        }
        status.failure?.let { reason ->
          FluidInlineMessage(message = reason, title = "Perché", tone = FluidTone.Danger)
        }
        val label = status.actionLabel
        if (status.action != WatchAppAction.None && label != null) {
          FluidButton(
            text = label,
            onClick = { onAction(status.action) },
            style = if (status.action == WatchAppAction.Check) FluidButtonStyle.Tinted else FluidButtonStyle.Filled,
            fillWidth = true,
          )
        }
        if (status.cancellable) {
          FluidButton(text = "Annulla", onClick = onCancel, style = FluidButtonStyle.Plain, fillWidth = true)
        }
        if (state.lastCheckedAtMillis > 0L) {
          FluidSectionFootnote(text = "Ultimo controllo: ${formatTime(state.lastCheckedAtMillis)}.")
        }
      }
    }
    item(key = "watch:auto") {
      FluidListGroup(glass = true) {
        FluidToggleRow(
          title = "Aggiorna l'orologio da solo",
          checked = state.autoUpdate,
          onCheckedChange = onAutoUpdate,
          subtitle = "Scarica le nuove versioni sul Wi-Fi e le manda all'orologio quando è vicino.",
        )
      }
    }
    if (state.firstInstallShown) {
      item(key = "watch:first-install") {
        FirstInstallSection(
          state = state,
          onAddress = onAddress,
          onCode = onCode,
          onConnectPort = onConnectPort,
          onUseSuggestion = onUseSuggestion,
          onInstall = onInstall,
          onReset = onResetInstall,
        )
      }
    } else {
      item(key = "watch:first-install-link") {
        FluidListGroup(glass = true) {
          FluidListRow(
            title = "Installa o reinstalla dal telefono",
            subtitle = "Col debug wireless dell'orologio, senza computer.",
            leading = { FluidIcon(FluidIcons.CloudDownload, contentDescription = null) },
            onClick = { onShowFirstInstall(true) },
          )
        }
      }
    }
  }
}

@Composable
private fun FirstInstallSection(
  state: WatchAppPageState,
  onAddress: (String) -> Unit,
  onCode: (String) -> Unit,
  onConnectPort: (String) -> Unit,
  onUseSuggestion: () -> Unit,
  onInstall: () -> Unit,
  onReset: () -> Unit,
) {
  val install = state.install
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    FluidSectionHeader(title = "Prima installazione", detail = "Dal telefono, col debug wireless")
    FluidInlineMessage(
      title = "Sull'orologio",
      message = "Impostazioni › Sistema › Informazioni › Versioni: tocca sette volte «Numero build». Poi Opzioni " +
        "sviluppatore › Debug wireless (con l'orologio sulla stessa rete Wi-Fi del telefono) › Accoppia nuovo " +
        "dispositivo. Scrivi qui indirizzo e codice che compaiono.",
      tone = FluidTone.Info,
      leading = { FluidIcon(FluidIcons.Info, contentDescription = null) },
    )
    when {
      install == null -> {
        // L'orologio trovato sulla rete si propone: lo si usa solo se la persona conferma che e' il suo.
        state.suggestion?.let { address ->
          FluidInlineMessage(
            title = "Orologio trovato sulla rete",
            message = address,
            tone = FluidTone.Primary,
            action = "Usa questo indirizzo",
            onClick = onUseSuggestion,
          )
        }
        // Indirizzi e porte si leggono sempre da sinistra a destra, anche con una lingua che scrive al contrario.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
          FluidTextField(
            value = state.form.address,
            onValueChange = onAddress,
            label = "Indirizzo e porta",
            placeholder = "192.168.1.40:37145",
            supportingText = "Sotto «Accoppia nuovo dispositivo», sull'orologio.",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
          )
        }
        FluidTextField(
          value = state.form.code,
          onValueChange = onCode,
          label = "Codice di abbinamento",
          placeholder = "123456",
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          modifier = Modifier.fillMaxWidth(),
        )
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
          FluidTextField(
            value = state.form.connectPort,
            onValueChange = onConnectPort,
            label = "Porta di connessione (facoltativa)",
            placeholder = "La porta sotto «Debug wireless»",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
          )
        }
        FluidButton(text = "Installa sull'orologio", onClick = onInstall, enabled = state.canStartInstall, fillWidth = true)
      }
      install.done -> {
        FluidInlineMessage(message = install.detail.orEmpty(), title = install.title, tone = FluidTone.Success)
        FluidButton(text = "Fatto", onClick = onReset, style = FluidButtonStyle.Tinted, fillWidth = true)
      }
      install.failed -> {
        FluidInlineMessage(message = install.detail.orEmpty(), title = install.title, tone = FluidTone.Danger)
        FluidButton(text = "Riprova", onClick = onReset, fillWidth = true)
      }
      else -> {
        FluidStepProgress(
          step = install.step,
          steps = install.steps,
          label = install.title,
          detail = install.detail,
          modifier = Modifier.fillMaxWidth(),
        )
        install.progress?.let { progress -> FluidProgressBar(progress = { progress }, modifier = Modifier.fillMaxWidth()) }
      }
    }
    FluidSectionFootnote(
      text = "Il telefono si abbina all'orologio solo con il codice che l'orologio mostra. Se non funziona, dal " +
        "computer c'è lo script android/tools/install-wear.ps1 del repository.",
    )
  }
}

private fun formatTime(millis: Long): String =
  SimpleDateFormat("d MMMM, HH:mm", Locale.ITALIAN).format(Date(millis))
