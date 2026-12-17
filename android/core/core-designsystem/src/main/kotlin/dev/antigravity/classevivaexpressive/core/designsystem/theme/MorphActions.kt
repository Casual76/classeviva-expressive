package dev.antigravity.classevivaexpressive.core.designsystem.theme

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainWidth
import dev.antigravity.fluidengine.ui.fluid.FluidGlassContainer
import dev.antigravity.fluidengine.ui.fluid.FluidGlassNamespace
import dev.antigravity.fluidengine.ui.fluid.FluidMetrics
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.currentCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.fluidGlassId
import dev.antigravity.fluidengine.ui.fluid.rememberEmptyGlassBackdrop
import dev.antigravity.fluidengine.ui.fluid.rememberFluidGlassNamespace

/**
 * Una fila di tasti di vetro che cambia con lo stato, nel corpo di una pagina.
 *
 * In un'app Pampa un tasto contestuale non compare dal niente: **nasce dal vicino** e, quando non serve piu', ci
 * rientra. Lo fa il piano flottante dell'engine, a un patto: i tasti stanno nello stesso contenitore, a distanza di
 * vetro l'uno dall'altro, e ognuno ha un nome. Questa fila li mette nel contenitore e alla distanza giusta; chi la usa
 * da' il nome con [MorphActionScope.morphId] e scrive solo un `if`:
 *
 * ```
 * MorphActionRow {
 *   if (altrove) FluidGlassButton("Oggi", onClick = …, modifier = Modifier.morphId("oggi"))
 *   FluidGlassIconButton(onClick = …, modifier = Modifier.morphId("apri")) { … }
 * }
 * ```
 *
 * Per la barra in alto non serve: li' lo fa gia' `FluidScreen(toolbar = …)`.
 *
 * **La fila sta alla fine della sua riga** e cresce verso l'inizio: il tasto che c'e' sempre si scrive per ultimo. Il
 * viaggio dei vetri si calcola dentro il contenitore, percio' il contenitore comincia dove comincia la riga e non si
 * sposta mai: largo quanto i tasti, si allargava verso l'inizio quando ne nasceva uno, e il vicino che sullo schermo era
 * fermo partiva dal posto del nuovo e tornava indietro sotto il dito. A chi sta accanto la fila prende solo il posto dei
 * tasti ([asWideAsTheButtons]).
 *
 * Il vetro campiona il canvas della pagina e non il suo corpo, che conterrebbe questi stessi tasti.
 */
@Composable
fun MorphActionRow(
  modifier: Modifier = Modifier,
  content: @Composable MorphActionScope.() -> Unit,
) {
  val namespace = rememberFluidGlassNamespace()
  val empty = rememberEmptyGlassBackdrop()
  val backdrop = currentCanvasBackdrop() ?: empty
  CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
    FluidGlassContainer(modifier.asWideAsTheButtons()) {
      Row(
        modifier = Modifier.atTheEndOfTheLine(),
        horizontalArrangement = Arrangement.spacedBy(FluidMetrics.GlassSpacing),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        val scope = remember(this, namespace) { MorphActionScope(this, namespace) }
        scope.content()
      }
    }
  }
}

/**
 * Da fuori la fila e' larga quanto i suoi tasti. Dentro, il contenitore comincia sempre dallo stesso punto dello schermo ed
 * e' largo quanto la riga **piu' i tasti** ([atTheEndOfTheLine]): cio' che avanza dice quanto posto chiedere. Cosi' cambia
 * misura insieme a loro, e chi sta accanto si stringe o si allarga nello stesso fotogramma; largo sempre uguale, il cambio
 * si fermava dentro di lui e un tasto appena nato copriva il vicino.
 */
private fun Modifier.asWideAsTheButtons(): Modifier = layout { measurable, constraints ->
  if (!constraints.hasBoundedWidth) {
    val placeable = measurable.measure(constraints)
    return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
  }
  val line = constraints.maxWidth
  val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = line * 2))
  val buttons = placeable.width - line
  val width = constraints.constrainWidth(buttons)
  layout(width, placeable.height) {
    placeable.place(if (layoutDirection == LayoutDirection.Ltr) width - line else 0, 0)
  }
}

/** I tasti in fondo alla riga, nel contenitore di [asWideAsTheButtons]. */
private fun Modifier.atTheEndOfTheLine(): Modifier = layout { measurable, constraints ->
  if (!constraints.hasBoundedWidth) {
    val placeable = measurable.measure(constraints)
    return@layout layout(placeable.width, placeable.height) { placeable.place(0, 0) }
  }
  val line = constraints.maxWidth / 2
  val row = measurable.measure(constraints.copy(minWidth = 0, maxWidth = line))
  layout(line + row.width, row.height) {
    row.place(if (layoutDirection == LayoutDirection.Ltr) line - row.width else 0, 0)
  }
}

/** Una larghezza letta durante la misura e usata nella stessa misura: non e' uno stato, non ricompone niente. */
internal class MeasuredWidth {
  var px = 0
}

internal fun Modifier.recordWidth(into: MeasuredWidth): Modifier = layout { measurable, constraints ->
  val placeable = measurable.measure(constraints)
  into.px = placeable.width
  layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/** Il posto dei tasti di una [MorphActionRow]. */
@Stable
class MorphActionScope internal constructor(
  row: RowScope,
  private val namespace: FluidGlassNamespace,
) : RowScope by row {
  /** Il nome del tasto: lo stesso nome, prima e dopo un cambio, e' lo stesso vetro. */
  fun Modifier.morphId(id: Any): Modifier = fluidGlassId(id, namespace)
}
