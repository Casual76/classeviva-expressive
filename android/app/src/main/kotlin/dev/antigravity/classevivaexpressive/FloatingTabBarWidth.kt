package dev.antigravity.classevivaexpressive

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isFinite
import dev.antigravity.fluidengine.ui.fluid.FluidColumnsDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidFloatingTabBarDefaults
import dev.antigravity.fluidengine.ui.fluid.FluidScreenDefaults
import dev.antigravity.fluidengine.ui.fluid.fluidContentColumns
import dev.antigravity.fluidengine.ui.fluid.fluidScreenPadding

/** Il tetto della barra delle schede, margini compresi, quando nessuna colonna la limita. */
internal val TabBarMaxWidth: Dp = 500.dp

/**
 * Quanto puo' essere largo, margini compresi, il riquadro in cui sta la barra delle schede centrata in basso.
 *
 * Sul tablet in orizzontale le pagine a colonne (la Home) usano la griglia larga dell'engine: tre colonne da 360 dp in
 * [FluidColumnsDefaults.WideContentMaxWidth]. La barra aperta, cinque schede da 88 dp, era larga 448 dp: centrata,
 * sporgeva di 24 dp oltre la colonna di mezzo e copriva il bordo delle colonne ai lati (il bordo destro della card
 * «Prossima scadenza», collaudo Tab S9). Con tre colonne la barra si stringe alla colonna di mezzo, che e' centrata come
 * lei: il vetro sta tutto sopra una colonna, come sul telefono, e le schede si stringono come su un telefono (~72 dp).
 * Con una o due colonne (telefono, tablet in verticale, testo grande) non c'e' un bordo di colonna sotto la barra, o
 * c'e' lo spazio fra le due proprio nel mezzo, e il tetto resta [TabBarMaxWidth].
 */
internal fun floatingTabBarMaxWidth(windowWidth: Dp, fontScale: Float): Dp {
  if (!windowWidth.isFinite || windowWidth <= 0.dp) return TabBarMaxWidth
  val padding = fluidScreenPadding(windowWidth, FluidScreenDefaults.HorizontalPadding, FluidColumnsDefaults.WideContentMaxWidth)
  val content = windowWidth - padding * 2
  val spacing = FluidColumnsDefaults.Spacing
  val columns = fluidContentColumns(content, FluidColumnsDefaults.MinColumn * fontScale.coerceAtLeast(1f), spacing)
  if (columns < 3) return TabBarMaxWidth
  val middle = (content - spacing * (columns - 1)) / columns
  return minOf(TabBarMaxWidth, middle + FluidFloatingTabBarDefaults.HorizontalMargin * 2)
}
