package dev.antigravity.classevivaexpressive.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.antigravity.classevivaexpressive.core.domain.model.AuthMethod
import dev.antigravity.classevivaexpressive.core.domain.model.AuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.PortalAuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidDisclosureGroup
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Key
import dev.antigravity.fluidengine.ui.fluid.rememberFluidDisclosureState
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidTone

/**
 * I tasti per rifare l'accesso al registro.
 *
 * Con la sessione attiva non sono l'azione per cui si apre l'Account: stanno chiusi in «Aggiorna accesso», dove li
 * trova chi li cerca. Tornano in evidenza, con la spiegazione sopra, solo quando servono davvero
 * ([AuthenticationState.needsReauthentication]): accesso scaduto, portale da riattivare, archivio non leggibile.
 */
@Composable
internal fun AccountAccessActions(
  method: AuthMethod,
  authentication: AuthenticationState,
  busy: Boolean,
  onCredentials: () -> Unit,
  onCie: () -> Unit,
) {
  val restExpired = authentication.rest == RestAuthenticationState.REAUTHENTICATION_REQUIRED
  val portalExpired = authentication.portal == PortalAuthenticationState.REAUTHENTICATION_REQUIRED
  val storageUnavailable = authentication.rest == RestAuthenticationState.STORAGE_UNAVAILABLE
  val buttons: @Composable () -> Unit = {
    FluidButton("Accedi con le credenziali", onCredentials, style = FluidButtonStyle.Tinted, fillWidth = true,
      enabled = !busy && !storageUnavailable, modifier = Modifier.testTag("account_credentials"))
    FluidButton("Entra con la CIE", onCie, style = FluidButtonStyle.Tinted, fillWidth = true,
      enabled = !busy && !storageUnavailable, modifier = Modifier.testTag("account_cie"))
    if (busy) Text("Accesso in corso…", style = MaterialTheme.typography.bodySmall)
  }
  if (authentication.needsReauthentication()) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
      FluidListGroup(glass = true) {
        FluidListRow(
          title = if (method == AuthMethod.CIE) "Accesso con la CIE" else "Accesso con credenziali",
          subtitle = when {
            storageUnavailable -> "Impossibile leggere o salvare l’accesso sul dispositivo. I dati già scaricati restano disponibili offline."
            restExpired -> "Accedi di nuovo per riprendere gli aggiornamenti. I dati salvati restano disponibili offline."
            else -> "Il registro è attivo. Per le funzioni del portale serve un nuovo accesso con la CIE."
          },
          tone = FluidTone.Warning,
          disclosure = false,
        )
      }
      buttons()
    }
  } else {
    FluidDisclosureGroup(
      title = "Aggiorna accesso",
      state = rememberFluidDisclosureState(initiallyExpanded = false),
      summary = if (method == AuthMethod.CIE) "CIE" else "Credenziali",
      leading = { FluidIcon(FluidIcons.Key, contentDescription = null) },
      modifier = Modifier.testTag("account_refresh_access"),
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          "Puoi aggiornare l’accesso senza disconnettere il profilo studente.",
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        buttons()
      }
    }
  }
}

/** Chi installa dà all'app la password o la CIE: deve poter leggere qui che non è l'app di Spaggiari. */
@Composable
internal fun UnofficialAppNotice() {
  FluidListGroup(glass = true) {
    FluidListRow(
      title = "App non ufficiale",
      subtitle = "Non è fatta né approvata dal Gruppo Spaggiari, che gestisce ClasseViva. Fa fede il registro della scuola.",
      disclosure = false,
    )
  }
}

/** Public so the actual contribution row can also be rendered in app instrumentation tests. */
@Composable
fun CieContributionCredit() {
  FluidListGroup(glass = true) {
    FluidListRow(
      title = "Leone",
      subtitle = "Metodo [omissis] nella fossa dei leoni: è entrato fra le API di Spaggiari ed è uscito con il token.",
      eyebrow = "Accesso CIE",
      disclosure = false,
    )
  }
}
