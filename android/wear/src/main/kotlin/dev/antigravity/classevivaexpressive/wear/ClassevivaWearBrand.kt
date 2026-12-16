package dev.antigravity.classevivaexpressive.wear

import androidx.compose.ui.graphics.Color
import dev.antigravity.fluidengine.ui.theme.AccentPoles
import dev.antigravity.fluidengine.ui.theme.AccentPreset

/**
 * Il marchio di Classeviva al polso: lo stesso `BrandAccent` di `core-designsystem/AppTheme.kt` (Ametista
 * `#9D4EDD` / `#C77DFF`, con lo zaffiro e il quarzo rosa come poli), ricopiato qui perché `:wear` non dipende dal
 * design system del telefono (porterebbe Material 3 telefonico e mezzo grafo dell'app su un orologio).
 *
 * Se il marchio del telefono cambia, va cambiato anche qui: Tile, complicazioni e app devono avere lo stesso accento.
 */
val ClassevivaWearBrand: AccentPreset = AccentPreset(
  name = "classeviva",
  label = "Ametista",
  light = Color(0xFF9D4EDD),
  dark = Color(0xFFC77DFF),
  poles = AccentPoles(
    secondaryLight = Color(0xFF007AFF),
    secondaryDark = Color(0xFF0A84FF),
    tertiaryLight = Color(0xFFFF2D55),
    tertiaryDark = Color(0xFFFF375F),
    secondaryBlend = 0.45f,
    tertiaryBlend = 0.40f,
  ),
)

internal fun gradeColor(value: Double?): Color = when {
  value == null || !value.isFinite() -> Color.LightGray
  value >= 6 -> Color(0xFF76E6A0)
  value >= 5 -> Color(0xFFFFB45C)
  else -> Color(0xFFFF8585)
}
