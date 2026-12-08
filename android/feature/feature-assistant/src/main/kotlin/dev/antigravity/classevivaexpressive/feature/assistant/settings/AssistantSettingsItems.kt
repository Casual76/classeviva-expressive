package dev.antigravity.classevivaexpressive.feature.assistant.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalFluidConfirmationState
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationPreset
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidSectionFootnote
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.action.FluidActionState
import dev.antigravity.fluidengine.ui.fluid.action.FluidDropletActionButton
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.CloudUpload
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.OpenInNew
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone

/**
 * Impostazioni -> Aria (Solo Aria via PampAI, F9.11 + F8.148).
 *
 * Nessuna chiave API locale, nessun selettore di modelli BYOK: mostra lo stato di Aria tramite
 * PampAI, l'azione contestuale («Apri PampAI» / «Installa PampAI» / «Aggiorna PampAI») e, quando
 * esistono conversazioni del vecchio assistente locale in Room, il trasferimento sicuro verso
 * PampAI tramite `assist_import`.
 */
fun LazyListScope.assistantSettingsItems(
  viewModel: AssistantSettingsViewModel,
  state: AssistantSettingsUiState,
) {
  item(key = "aria:status_header") {
    FluidSectionHeader(title = "Aria tramite PampAI")
  }

  item(key = "aria:status_group") {
    val entry = state.entry
    val primaryLabel = when {
      entry.enabled -> "Apri PampAI"
      else -> entry.actionLabel
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
      FluidListGroup(glass = true) {
        FluidListRow(
          title = when {
            state.status == null -> "Controllo PampAI…"
            entry.enabled -> "Aria è pronta"
            else -> "Aria non è disponibile"
          },
          subtitle = when {
            state.status == null -> "Verifico il collegamento sul dispositivo."
            entry.enabled -> "Le domande e gli strumenti del registro passano da PampAI. Chiavi, modelli e cronologia restano in PampAI."
            else -> entry.note ?: "Apri PampAI per completare la configurazione."
          },
          leading = { FluidIcon(FluidIcons.AutoAwesome, contentDescription = null) },
          badge = {
            if (state.status != null) {
              FluidStatusBadge(
                label = if (entry.enabled) "Pronta" else "Non pronta",
                tone = if (entry.enabled) FluidTone.Success else FluidTone.Warning,
              )
            }
          },
        )
        FluidListDivider()
        FluidListRow(
          title = "Aggiorna stato",
          subtitle = if (state.checking) "Verifica in corso…" else "Controlla se PampAI è installata e pronta.",
          leading = { FluidIcon(FluidIcons.Refresh, contentDescription = null) },
          onClick = if (state.checking) null else viewModel::refreshStatus,
        )
      }

      if (primaryLabel != null) {
        FluidButton(
          text = primaryLabel,
          onClick = viewModel::openPrimaryPampaiAction,
          style = if (entry.enabled) FluidButtonStyle.Tinted else FluidButtonStyle.Filled,
          fillWidth = true,
          leading = { FluidIcon(FluidIcons.OpenInNew, contentDescription = null) },
        )
      }

      state.installHint?.let { hint ->
        FluidInlineMessage(
          message = hint,
          tone = FluidTone.Info,
        )
      }

      FluidSectionFootnote(
        "Aria è l'assistente delle app Pampa e vive in PampAI. ClasseViva Expressive espone i dati del registro a PampAI solo sul dispositivo, con verifica crittografica della firma.",
      )
    }
  }

  if (state.legacyConversationsCount > 0 || state.migrationFeedback != null) {
    item(key = "aria:migration_header") {
      FluidSectionHeader(title = "Chat precedenti")
    }
    item(key = "aria:migration_card") {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.legacyConversationsCount > 0) {
          val count = state.legacyConversationsCount
          FluidListGroup(glass = true) {
            FluidListRow(
              title = if (count == 1) "1 conversazione locale da trasferire" else "$count conversazioni locali da trasferire",
              subtitle = "Trasferiscile in PampAI per ritrovarle nella sezione «Dalle app». Ogni chat locale viene rimossa solo dopo la conferma di PampAI.",
              leading = { FluidIcon(FluidIcons.CloudUpload, contentDescription = null) },
            )
          }
          val isWorking = state.migrationActionState is FluidActionState.Working
          val canTrigger = isWorking || (state.legacyConversationsCount > 0 && state.canOpenPampai)
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = 2.dp),
            contentAlignment = Alignment.Center,
          ) {
            FluidDropletActionButton(
              label = "Trasferisci in PampAI",
              pendingLabel = "Trasferisco…",
              state = state.migrationActionState,
              onClick = viewModel::migrateLegacyChats,
              enabled = canTrigger,
              style = FluidGlassButtonStyle.Prominent,
            )
          }
        }
        state.migrationFeedback?.let { message ->
          FluidInlineMessage(
            message = message,
            tone = if (state.migrationFeedbackIsError) FluidTone.Warning else FluidTone.Success,
          )
        }
      }
    }
  }
}

@Composable
fun AriaSettingsSideEffects(viewModel: AssistantSettingsViewModel) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val rootConfirmation = LocalFluidConfirmationState.current
  val allowLeaving = LocalAllowAppLeaving.current

  DisposableEffect(lifecycleOwner, viewModel) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        viewModel.refreshStatus()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(viewModel, context, rootConfirmation) {
    viewModel.effects.collect { effect ->
      when (effect) {
        is AssistantSettingsEffect.OpenExternalIntent -> {
          allowLeaving()
          runCatching { context.startActivity(effect.intent) }
        }
        is AssistantSettingsEffect.MigrationConfirmed -> {
          rootConfirmation?.show(
            title = effect.title,
            subtitle = effect.subtitle,
            preset = FluidConfirmationPreset.Saved,
          )
        }
      }
    }
  }
}
