package dev.antigravity.classevivaexpressive.wear

import android.content.ComponentName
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
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.*
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import dev.antigravity.fluidengine.ui.fluid.FluidPressGrip
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.wear.components.FluidWearPill
import dev.antigravity.fluidengine.wear.theme.FluidWearDimens

// R39: FluidWearDimens — spazio per il bordo tondo e per centrare l'ultima riga.
internal val watchDiameter @Composable get() = LocalConfiguration.current.screenWidthDp.dp

@Composable
internal fun ListEnd() = Spacer(Modifier.height(watchDiameter * .28f))

// R39: FluidWearList — finché la testata è visibile l'anello sostituisce l'indicatore.
// La R38 tiene lo stato privato. Copriamo la sola pista, senza cambiare la misura della lista.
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

// R39: FluidWearListRow — stringe le righe periferiche senza ridurre il testo della riga centrale.
private fun Modifier.roundRow(scope: TransformingLazyColumnItemScope) = graphicsLayer {
  val progress = with(scope) { scrollProgress }
  if (progress.isSpecified) {
    val top = progress.topOffsetFraction
    val bottom = progress.bottomOffsetFraction
    val height = bottom - top
    val margin = minOf(top - .05f, 1f - bottom)
    if (height < .58f) {
      // R38 applica già una dissolvenza. Attenua ancora solo la parte che esce dal disco.
      alpha = (1f + margin * 3f).coerceIn(.45f, 1f)
      scaleX = .76f + .24f * (margin / .20f).coerceIn(0f, 1f)
      scaleY = scaleX
    }
  }
}

// R39: FluidWearList(initialAnchorItemIndex) — stessa trasformazione dell'engine, solo per l'orario.
@Composable
internal fun PositionedList(count: Int, first: Int, row: @Composable TransformingLazyColumnItemScope.(Int) -> Unit) {
  val state = rememberTransformingLazyColumnState(initialAnchorItemIndex = first)
  val spec = rememberTransformationSpec()
  ScreenScaffold(scrollState = state, modifier = Modifier.background(MaterialTheme.colorScheme.background).roundEdges()) { padding ->
    TransformingLazyColumn(state = state, contentPadding = padding) {
      items(count) { index ->
        Box(Modifier.transformedHeight(this, spec).graphicsLayer {
          with(spec) { applyContainerTransformation(scrollProgress) }
        }) {
          Box(Modifier.graphicsLayer { with(spec) { applyContentTransformation(scrollProgress) } }) { row(index) }
        }
      }
      item { ListEnd() }
    }
  }
}

// R39: FluidWearListRow — testo su più righe e spazio flessibile per orari e voti.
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

// R39: FluidWearToggleRow — lo SwitchButton di Wear espone ruolo, stato e tocco su tutta la riga.
@Composable
internal fun TransformingLazyColumnItemScope.GradesSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
  SwitchButton(
    checked = checked,
    onCheckedChange = onChange,
    modifier = Modifier.roundRow(this).fillMaxWidth().heightIn(min = FluidWearDimens.MinTouchTarget)
      .semantics(mergeDescendants = true) { role = Role.Switch },
    contentPadding = PaddingValues(horizontal = FluidWearDimens.TimePillPaddingHorizontal, vertical = FluidWearDimens.TransportGap),
  ) {
    Text("Mostra i voti sull’orologio", style = MaterialTheme.typography.bodySmall, maxLines = Int.MAX_VALUE)
  }
}

// R39: FluidWearPill — il minimo precede l'altezza interna di 44 dp.
@Composable
internal fun TransformingLazyColumnItemScope.ListPill(label: String, onClick: () -> Unit, icon: @Composable () -> Unit) {
  FluidWearPill(
    onClick, modifier = Modifier.graphicsLayer {
      val progress = scrollProgress
      if (progress.isSpecified) alpha = (progress.topOffsetFraction / .15f).coerceIn(.45f, 1f)
    }.heightIn(min = FluidWearDimens.MinTouchTarget),
    label = label, grip = FluidPressGrip.YieldsToScroll, icon = icon,
  )
}

// R39: FluidWearListRow — tessera tonale. Le parole lunghe usano lo spazio della riga.
@Composable
internal fun TonalTile(tint: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  Box(
    modifier.defaultMinSize(FluidWearDimens.RowArtwork, FluidWearDimens.RowArtwork)
      .clip(MaterialTheme.shapes.extraSmall).background(tint.copy(alpha = .18f)),
    contentAlignment = Alignment.Center,
  ) { content() }
}

// R39: FluidTileAction — in R38 il tasto accetta solo un ComponentName. Gli alias puntano alla stessa attività.
internal fun tileTarget(activity: ComponentName, route: WearRoute) =
  ComponentName(activity.packageName, activity.className + if (route == WearRoute.Schedule) "Schedule" else "Tasks")

internal fun tileRoute(component: ComponentName?): WearRoute? = when (component?.className) {
  MainActivity::class.java.name + "Schedule" -> WearRoute.Schedule
  MainActivity::class.java.name + "Tasks" -> WearRoute.Tasks
  else -> null
}
