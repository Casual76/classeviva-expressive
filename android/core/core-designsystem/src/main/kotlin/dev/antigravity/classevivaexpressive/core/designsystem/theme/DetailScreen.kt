package dev.antigravity.classevivaexpressive.core.designsystem.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import dev.antigravity.fluidengine.ui.fluid.FluidAmbient
import dev.antigravity.fluidengine.ui.fluid.FluidRadius
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.currentCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.fluidClip
import dev.antigravity.fluidengine.ui.fluid.toolbar.FluidToolbarScope
import dev.antigravity.fluidengine.ui.glass.backdrop.isRenderEffectSupported
import dev.antigravity.fluidengine.ui.theme.FluidListGroup

/**
 * Come si chiude il dettaglio mostrato nel pannello accanto all'elenco, su uno schermo largo. Li' non c'e' un tasto
 * indietro: la «X» la mette la pagina stessa nella sua barra, accanto ai suoi tasti, e non la disegna nessuno sopra.
 */
@Immutable
class DetailPaneClose(val label: String, val onClose: () -> Unit)

/** Null quando il dettaglio e' una pagina intera, che ha il suo tasto indietro. */
val LocalDetailPaneClose = compositionLocalOf<DetailPaneClose?> { null }

/** La «X» del pannello, dove sul telefono sta il tasto indietro; niente se la pagina e' intera. */
fun FluidToolbarScope.paneClose(pane: DetailPaneClose?) {
  if (pane == null) return
  close(onClick = pane.onClose, label = pane.label)
}

/**
 * La pagina di un elemento aperto da un elenco, con i suoi tasti nella barra in alto.
 *
 * Le azioni di contorno (condividi, modifica) stanno in [toolbar] e non in fondo alla pagina: aprendo il dettaglio
 * **nascono dai tasti dell'elenco**, che la barra si porta da una pagina all'altra, e tornando indietro ci rientrano.
 * Nel corpo resta solo l'azione principale.
 *
 * E' `FluidContainerScaffold` dell'engine con la barra dichiarata: quello non la accetta ancora. Quando lo fara', questo
 * file diventa una chiamata a lui.
 */
@Composable
fun DetailScreen(
  title: String,
  onBack: (() -> Unit)?,
  modifier: Modifier = Modifier,
  ambient: FluidAmbient? = null,
  toolbar: (FluidToolbarScope.() -> Unit)? = null,
  hero: @Composable ColumnScope.() -> Unit,
  secondary: @Composable ColumnScope.() -> Unit = {},
) {
  val pane = LocalDetailPaneClose.current
  FluidScreen(
    title = title,
    modifier = modifier,
    onBack = onBack,
    ambient = ambient,
    toolbar = {
      toolbar?.invoke(this)
      paneClose(pane)
    },
  ) {
    item(key = "container-detail") {
      val body: @Composable ColumnScope.() -> Unit = {
        hero()
        secondary()
      }
      if (currentCanvasBackdrop() != null && isRenderEffectSupported()) {
        FluidListGroup(glass = true) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            content = body,
          )
        }
      } else {
        val shape = ContinuousCornerShape(FluidRadius.Group)
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, shape)
            .fluidClip(shape)
            .padding(20.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp),
          content = body,
        )
      }
    }
  }
}
