package dev.antigravity.classevivaexpressive.core.designsystem.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import dev.antigravity.fluidengine.ui.fluid.LocalFluidCanvasBackdrop
import dev.antigravity.fluidengine.ui.fluid.LocalGlassBackdrop

/**
 * I `FluidChip` dentro un foglio, dipinti invece che di vetro.
 *
 * Con la R39 un chip di vetro non scelto dentro un foglio puo' restare senza testo: l'inchiostro aspetta un cambio di lato
 * che non arriva, e resta trasparente anche per TalkBack (visto sul Tab S9 in «Imposta obiettivo»). Senza un fondale il
 * chip e' la pastiglia opaca di sempre, che si legge ovunque.
 *
 * Da togliere quando l'engine lo corregge (R40).
 */
@Composable
fun PaintedChips(content: @Composable () -> Unit) = CompositionLocalProvider(
  LocalFluidCanvasBackdrop provides null,
  LocalGlassBackdrop provides null,
  content = content,
)
