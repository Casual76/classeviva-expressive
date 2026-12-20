package dev.antigravity.classevivaexpressive.wear

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.material3.*
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.wear.components.FluidWearPill
import dev.antigravity.fluidengine.wear.theme.FluidWearDimens

// Le righe dell'orologio di Classeviva, sopra la lista di `engine-wear`: testi interi, senza parole spezzate.

internal val watchDiameter @Composable get() = LocalConfiguration.current.screenWidthDp.dp

/** Lo spazio che porta l'ultima riga al centro del disco. */
@Composable
internal fun ListEnd() = Spacer(Modifier.height(watchDiameter * .28f))

// Finché la testata è visibile l'anello sostituisce l'indicatore: si copre la sola pista, senza cambiare la misura della
// lista. Con `listState` l'anello dell'engine sparirebbe a ogni scorrimento, qui resta fermo.
internal fun Modifier.roundEdges(hasRing: Boolean = false, clearClock: Boolean = false) = drawWithCache {
  val band = size.height * .13f
  val topBand = maxOf(band, (if (clearClock) 28.dp else 24.dp).toPx() * fontScale)
  val opaque = if (clearClock) .82f else .7f
  val top = Brush.verticalGradient(opaque to Color.Black, 1f to Color.Transparent, endY = topBand)
  val bottom = Brush.verticalGradient(0f to Color.Transparent, .78f to Color.Black, startY = size.height - band)
  val bounds = Size(size.width, band)
  val track = FluidWearDimens.EdgeRingStroke.toPx() * 3
  onDrawWithContent {
    drawContent()
    drawRect(top, size = Size(size.width, topBand))
    drawRect(bottom, topLeft = Offset(0f, size.height - band), size = bounds)
    if (hasRing) drawCircle(Color.Black, radius = (size.minDimension - track) / 2f, style = Stroke(track))
  }
}

// Stringe le righe periferiche senza ridurre il testo della riga centrale.
private fun Modifier.roundRow(scope: TransformingLazyColumnItemScope) = graphicsLayer {
  val progress = with(scope) { scrollProgress }
  if (progress.isSpecified) {
    val top = progress.topOffsetFraction
    val bottom = progress.bottomOffsetFraction
    val height = bottom - top
    val margin = minOf(top - .05f, 1f - bottom)
    if (height < .58f) {
      // La lista applica già una dissolvenza. Attenua ancora solo la parte che esce dal disco.
      alpha = (1f + margin * 3f).coerceIn(.45f, 1f)
      scaleX = .76f + .24f * (margin / .20f).coerceIn(0f, 1f)
      scaleY = scaleX
    }
  }
}

// FluidWearListRow ha titolo e sottotitolo. Qui servono contenuti liberi (orari, voti, ricevute) e testi senza tagli.
@Composable
internal fun TransformingLazyColumnItemScope.SchoolRow(
  modifier: Modifier = Modifier,
  onClick: (() -> Unit)? = null,
  content: @Composable RowScope.() -> Unit,
) {
  Row(
    Modifier.roundRow(this).then(modifier).fillMaxWidth().padding(horizontal = FluidWearDimens.ArcEdgeClearance)
      .semantics(mergeDescendants = true) {}
      .fluidPressable(onClick = onClick, role = Role.Button, grip = FluidPressGrip.YieldsToScroll)
      .heightIn(min = FluidWearDimens.MinTouchTarget)
      .padding(vertical = FluidWearDimens.TimePillPaddingVertical),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(FluidWearDimens.TransportGap),
    content = content,
  )
}

/**
 * Una preferenza dell'orologio: tutta la riga è un interruttore, anche per TalkBack.
 *
 * È lo `SwitchButton` di Wear e non `FluidWearToggleRow`: quella scrive l'etichetta in `titleMedium`, senza modo di
 * cambiarla, e sul disco da 192 dp spezza «Aggiornamenti» a metà parola già col testo normale (`PreferenceRowTest`).
 */
@Composable
internal fun TransformingLazyColumnItemScope.PreferenceRow(
  label: String,
  checked: Boolean,
  onChange: (Boolean) -> Unit,
  detail: String? = null,
) = SwitchButton(
  checked = checked,
  onCheckedChange = onChange,
  modifier = Modifier.roundRow(this).fillMaxWidth().heightIn(min = FluidWearDimens.MinTouchTarget)
    .semantics(mergeDescendants = true) { role = Role.Switch },
  contentPadding = PaddingValues(horizontal = FluidWearDimens.TimePillPaddingHorizontal, vertical = FluidWearDimens.TransportGap),
  secondaryLabel = detail?.let { text -> { PreferenceText(text) } },
) { PreferenceText(label) }

@Composable
private fun PreferenceText(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, maxLines = Int.MAX_VALUE)

@Composable
internal fun TransformingLazyColumnItemScope.GradesSwitch(checked: Boolean, onChange: (Boolean) -> Unit) =
  PreferenceRow("Mostra i voti sull’orologio", checked, onChange)

// La pillola dell'engine, sbiadita solo quando arriva sotto l'ora.
@Composable
internal fun TransformingLazyColumnItemScope.ListPill(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
  FluidWearPill(
    onClick, modifier = Modifier.graphicsLayer {
      val progress = scrollProgress
      if (progress.isSpecified) alpha = (progress.topOffsetFraction / .15f).coerceIn(.45f, 1f)
    },
    label = label, grip = FluidPressGrip.YieldsToScroll, icon = icon,
  )
}

// FluidWearToneTile è quadrata e nei toni del telefono. Questa si allarga per orari e voti, nel colore della sezione.
@Composable
internal fun TonalTile(tint: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  Box(
    modifier.defaultMinSize(FluidWearDimens.RowArtwork, FluidWearDimens.RowArtwork)
      .clip(MaterialTheme.shapes.extraSmall).background(tint.copy(alpha = .18f)),
    contentAlignment = Alignment.Center,
  ) { content() }
}
