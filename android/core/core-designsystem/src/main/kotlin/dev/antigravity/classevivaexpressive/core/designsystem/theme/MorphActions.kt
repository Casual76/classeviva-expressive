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
    FluidGlassContainer(modifier) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(FluidMetrics.GlassSpacing),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        val scope = remember(this, namespace) { MorphActionScope(this, namespace) }
        scope.content()
      }
    }
  }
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
