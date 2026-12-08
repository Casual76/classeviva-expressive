package dev.antigravity.classevivaexpressive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidAvatar
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSizing
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButton
import dev.antigravity.fluidengine.ui.fluid.FluidGlassButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidHairline
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidSpinner
import dev.antigravity.fluidengine.ui.fluid.fluidGlass
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Lock
import dev.antigravity.fluidengine.ui.fluid.icons.School

/*
 * I pezzi dell'accesso condivisi dalla pagina di login, dal foglio di re-autenticazione e dalla pagina dell'archivio
 * non disponibile: l'apertura editoriale, il tasto primario a tutta larghezza e il divisore «oppure».
 */

/**
 * L'apertura della pagina d'accesso: un emblema in vetro, il nome dell'app in grande e una micro-pillola che dice
 * come ci si collega. Niente paragrafi: i campi sotto spiegano da soli cosa fare.
 */
@Composable
internal fun LoginEditorialHeader(
  modifier: Modifier = Modifier,
  title: String = "Classeviva Expressive",
  emblem: ImageVector = FluidIcons.School,
  pill: String? = "Connessione diretta",
  detail: String? = null,
) {
  Column(
    modifier = modifier.fillMaxWidth(),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    Box(
      modifier = Modifier
        .size(76.dp)
        .fluidGlass(shape = ContinuousCornerShape(24.dp))
        .clearAndSetSemantics { },
      contentAlignment = Alignment.Center,
    ) {
      FluidIcon(emblem, contentDescription = null, size = 38.dp, tint = MaterialTheme.colorScheme.primary)
    }
    Text(
      text = title,
      style = MaterialTheme.typography.headlineMedium,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.onSurface,
      textAlign = TextAlign.Center,
      modifier = Modifier.semantics { heading() },
    )
    if (detail != null) {
      Text(
        text = detail,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )
    }
    if (pill != null) {
      Row(
        modifier = Modifier
          .fluidGlass()
          .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        FluidIcon(
          FluidIcons.Lock,
          contentDescription = null,
          size = 14.dp,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = pill,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

/**
 * «Accedi»: il tasto primario, in vetro pieno d'accento e a tutta larghezza. Mentre l'accesso e' in corso l'etichetta
 * diventa [pendingLabel] con lo spinner davanti, e il tasto non si puo' ripremere.
 */
@Composable
internal fun LoginPrimaryButton(
  label: String,
  pendingLabel: String,
  busy: Boolean,
  enabled: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  FluidGlassButton(
    text = if (busy) pendingLabel else label,
    onClick = onClick,
    modifier = modifier.fillMaxWidth(),
    enabled = enabled && !busy,
    style = FluidGlassButtonStyle.Prominent,
    sizing = FluidButtonSizing.Flexible,
    maxLines = 1,
    leading = if (busy) {
      { FluidSpinner(size = 18.dp, color = LocalContentColor.current) }
    } else {
      null
    },
  )
}

/** Il divisore discreto fra l'accesso con le credenziali e quello con la CIE. */
@Composable
internal fun LoginOrDivider(modifier: Modifier = Modifier) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .padding(vertical = 2.dp)
      .clearAndSetSemantics { },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    FluidHairline(Modifier.weight(1f))
    Text(
      text = "oppure",
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FluidHairline(Modifier.weight(1f))
  }
}

/**
 * Il profilo in cui si sta rientrando, in testa al foglio di re-autenticazione: l'avatar con le iniziali e il nome
 * utente, cosi' si riconosce subito l'account senza leggere una spiegazione.
 */
@Composable
internal fun ReauthProfileChip(username: String, modifier: Modifier = Modifier) {
  Row(
    modifier = modifier
      .fluidGlass()
      .padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp)
      .semantics(mergeDescendants = true) { contentDescription = "Profilo $username" },
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    FluidAvatar(name = username, size = 32.dp)
    Text(
      text = username,
      style = MaterialTheme.typography.titleSmall,
      fontWeight = FontWeight.SemiBold,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
