package dev.antigravity.classevivaexpressive.cie

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import dev.antigravity.fluidengine.ui.fluid.FluidStepProgress
import dev.antigravity.fluidengine.ui.fluid.fluidReadingWidth
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Lock
import dev.antigravity.fluidengine.ui.fluid.icons.Shield
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidScreenSurface

/**
 * Quanto si allargano testata e stati locali (errore, CieID mancante): su un tablet restano una colonna di lettura
 * al centro invece di disperdersi su tutta la finestra. La pagina della federazione resta larga quanto lo schermo.
 */
internal val CieReadingMaxWidth = 720.dp

/**
 * La pagina dell'accesso con la CIE: una testata col passo del flusso guidato (Portale · Ministero · CieID), la
 * pagina della federazione sotto, e un velo traslucido con lo spinner mentre una pagina carica o mentre l'accesso
 * si completa, cosi' il testo dell'app non si sovrappone mai all'HTML del portale.
 */
@Composable
internal fun CieLoginScreen(
  provider: String?,
  step: Int,
  ready: Boolean,
  loading: Boolean,
  exchanging: Boolean,
  appMissing: Boolean,
  onClose: () -> Unit,
  onInstallCieId: () -> Unit,
  onRetryCieId: () -> Unit,
  browser: @Composable () -> Unit,
) {
  FluidScreenSurface {
    Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
      CieHeader(provider = provider, step = step, working = !ready || loading || exchanging, onClose = onClose)
      if (appMissing) {
        CieAppMissing(onInstall = onInstallCieId, onRetry = onRetryCieId, modifier = Modifier.weight(1f))
      } else {
        Box(Modifier.weight(1f).fillMaxWidth()) {
          if (ready) browser()
          if (!ready || loading || exchanging) {
            CieLoadingVeil(exchanging = exchanging)
          }
        }
      }
    }
  }
}

@Composable
private fun CieHeader(provider: String?, step: Int, working: Boolean, onClose: () -> Unit) {
  val current = step.coerceIn(0, CieNavigationPolicy.StepLabels.lastIndex)
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .fluidReadingWidth(max = CieReadingMaxWidth)
      .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 10.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text("Accesso con la CIE", style = MaterialTheme.typography.titleMedium)
        // Sotto il titolo solo il portale che sta rispondendo, mai il titolo ripetuto: il lucchetto dice che e'
        // una pagina ufficiale della federazione, non dell'app.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          FluidIcon(
            FluidIcons.Lock,
            contentDescription = null,
            size = 14.dp,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            provider ?: "Connessione a Spaggiari…",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("cie_provider"),
          )
        }
      }
      FluidButton("Chiudi", onClose, style = FluidButtonStyle.Plain)
    }
    FluidStepProgress(
      step = current + 1,
      steps = CieNavigationPolicy.StepLabels.size,
      label = "Passo ${current + 1} di ${CieNavigationPolicy.StepLabels.size}",
      segmented = true,
      pulseCurrent = working,
      labels = CieNavigationPolicy.StepLabels,
      modifier = Modifier.padding(end = 8.dp).testTag("cie_steps"),
    )
  }
}

/**
 * Il velo sopra la pagina mentre carica: una superficie traslucida su tutta l'area della pagina, e al centro una card
 * con lo spinner. Mentre l'accesso si completa assorbe anche i tocchi: la pagina sotto non serve piu'.
 */
@Composable
private fun CieLoadingVeil(exchanging: Boolean) {
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.surface.copy(alpha = if (exchanging) 0.9f else 0.72f))
      .then(
        if (exchanging) {
          Modifier.pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } }
        } else {
          Modifier
        },
      )
      .testTag("cie_loading_veil"),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      modifier = Modifier
        .widthIn(max = 280.dp)
        .background(
          MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
          ContinuousCornerShape(FluidRadius.Card),
        )
        .padding(horizontal = 28.dp, vertical = 22.dp)
        .semantics { liveRegion = LiveRegionMode.Polite },
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      FluidSpinner(size = 28.dp, color = MaterialTheme.colorScheme.primary)
      Text(
        if (exchanging) "Sto completando l’accesso…" else "Caricamento…",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
      )
    }
  }
}

@Composable
private fun CieAppMissing(onInstall: () -> Unit, onRetry: () -> Unit, modifier: Modifier = Modifier) {
  Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .fluidReadingWidth(max = CieReadingMaxWidth)
        .padding(horizontal = 16.dp, vertical = 24.dp)
        .testTag("cie_app_missing"),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      FluidCard {
        FluidEmptyState(
          title = "Serve l’app CieID",
          detail = "Per confermare la tua identità con la Carta d’Identità serve l’app ufficiale CieID. " +
            "Installala, poi torna qui.",
        ) {
          FluidIcon(FluidIcons.Shield, contentDescription = null, size = 48.dp)
        }
      }
      FluidButton(
        "Installa CieID",
        onInstall,
        fillWidth = true,
        style = FluidButtonStyle.Filled,
        modifier = Modifier.testTag("cie_install"),
      )
      FluidButton(
        "Ho già CieID, riprova",
        onRetry,
        fillWidth = true,
        style = FluidButtonStyle.Plain,
        modifier = Modifier.testTag("cie_retry"),
      )
    }
  }
}
