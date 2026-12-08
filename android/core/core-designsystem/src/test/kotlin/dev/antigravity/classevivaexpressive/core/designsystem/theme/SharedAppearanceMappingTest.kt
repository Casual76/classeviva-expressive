package dev.antigravity.classevivaexpressive.core.designsystem.theme

import dev.antigravity.classevivaexpressive.core.domain.model.AccentMode
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.ThemeMode
import dev.antigravity.fluidengine.foundation.AccentMode as EngineAccentMode
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem
import dev.antigravity.fluidengine.foundation.ThemeMode as EngineThemeMode
import dev.antigravity.fluidengine.storage.EngineAppearanceLayer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedAppearanceMappingTest {

  @Test fun withoutStoreAppSettingsApplyDirectlyWithNullOrigin() {
    val settings = AppSettings(themeMode = ThemeMode.DARK, accentMode = AccentMode.BRAND, amoledEnabled = true)
    assertNull(settings.sharedAppearanceOrigin(null))
    val shown = settings.shownEngineSettings(null)
    assertEquals(EngineThemeMode.DARK, shown.themeMode)
    assertEquals(EngineAccentMode.BRAND, shown.accentMode)
    assertTrue(shown.amoledEnabled)
  }

  @Test fun withStoreSharedLayerAppliesExceptLocalOverridesAndFollowSharedRestoresStore() {
    val shared = EngineAppearanceLayer(
      themeMode = EngineThemeMode.DARK,
      accent = EngineAppearanceLayer.ACCENT_SYSTEM,
      glassPreference = 0.25f,
    )
    val base = AppSettings(themeMode = ThemeMode.LIGHT, accentMode = AccentMode.BRAND, glassPreference = 0.5f)
    val initialShown = base.shownEngineSettings(shared)
    assertEquals(EngineThemeMode.DARK, initialShown.themeMode)
    assertEquals(EngineAccentMode.DYNAMIC, initialShown.accentMode)
    assertEquals(0.25f, initialShown.glassPreference)
    val initialOrigin = base.sharedAppearanceOrigin(shared)!!
    assertEquals(setOf(EngineAppearanceItem.Theme, EngineAppearanceItem.Accent, EngineAppearanceItem.Glass), initialOrigin.shared)
    assertTrue(initialOrigin.local.isEmpty())

    // L'utente cambia solo il tema in Chiaro: diventa eccezione locale Theme, mentre Accent e Glass
    // continuano a seguire Pampa Store senza congelarsi nelle impostazioni dell'app.
    val patch = base.appearancePatchForEngineChange(
      shared = shared,
      nextEngine = initialShown.copy(themeMode = EngineThemeMode.LIGHT),
    )
    val afterChange = base.copy(
      themeMode = patch.themeMode ?: base.themeMode,
      accentMode = patch.accentMode ?: base.accentMode,
      customAccentName = patch.customAccentName ?: base.customAccentName,
      dynamicColorEnabled = patch.dynamicColorEnabled ?: base.dynamicColorEnabled,
      amoledEnabled = patch.amoledEnabled ?: base.amoledEnabled,
      hapticsEnabled = patch.hapticsEnabled ?: base.hapticsEnabled,
      glassPreference = if (patch.updateGlassPreference) patch.glassPreference else base.glassPreference,
      localAppearanceOverrides = patch.localAppearanceOverrides ?: base.localAppearanceOverrides,
    )
    assertEquals(setOf(EngineAppearanceItem.Theme.name), afterChange.localAppearanceOverrides)
    val shownAfterChange = afterChange.shownEngineSettings(shared)
    assertEquals(EngineThemeMode.LIGHT, shownAfterChange.themeMode)
    assertEquals(EngineAccentMode.DYNAMIC, shownAfterChange.accentMode)
    assertEquals(0.25f, shownAfterChange.glassPreference)

    // «Segui Pampa Store» rimuove le eccezioni locali e ripristina il tema condiviso.
    val followed = afterChange.copy(localAppearanceOverrides = afterChange.remainingLocalOverridesAfterFollowShared())
    assertTrue(followed.localAppearanceOverrides.isEmpty())
    assertEquals(EngineThemeMode.DARK, followed.shownEngineSettings(shared).themeMode)
  }

  @Test fun changingGlassPreferenceOnlyMarksGlassAsLocalException() {
    val shared = EngineAppearanceLayer(
      themeMode = EngineThemeMode.DARK,
      accent = EngineAppearanceLayer.ACCENT_SYSTEM,
      glassPreference = 0.25f,
    )
    val base = AppSettings(themeMode = ThemeMode.LIGHT, accentMode = AccentMode.BRAND, glassPreference = 0.5f)
    val initialShown = base.shownEngineSettings(shared)
    val patch = base.appearancePatchForEngineChange(shared, initialShown.copy(glassPreference = 0.8f))
    assertTrue(patch.updateGlassPreference)
    assertEquals(0.8f, patch.glassPreference)
    assertEquals(setOf(EngineAppearanceItem.Glass.name), patch.localAppearanceOverrides)
    // Theme e Accent non devono congelarsi sullo strato condiviso: restano ai valori propri di `base`.
    assertEquals(ThemeMode.LIGHT, patch.themeMode)
    assertEquals(AccentMode.BRAND, patch.accentMode)
  }

  @Test fun changingAccentToPresetMarksAccentOverrideWithoutTouchingThemeOrGlass() {
    val shared = EngineAppearanceLayer(
      themeMode = EngineThemeMode.DARK,
      accent = EngineAppearanceLayer.ACCENT_SYSTEM,
      glassPreference = 0.3f,
    )
    val base = AppSettings(themeMode = ThemeMode.LIGHT, accentMode = AccentMode.BRAND, glassPreference = 0.5f)
    val initialShown = base.shownEngineSettings(shared)
    val patch = base.appearancePatchForEngineChange(
      shared,
      initialShown.copy(
        accentMode = EngineAccentMode.CUSTOM_PRESET,
        customAccentName = "ember",
        dynamicColorEnabled = false,
      ),
    )
    assertEquals(AccentMode.CUSTOM_PRESET, patch.accentMode)
    assertEquals("ember", patch.customAccentName)
    assertEquals(false, patch.dynamicColorEnabled)
    assertEquals(setOf(EngineAppearanceItem.Accent.name), patch.localAppearanceOverrides)
    assertEquals(ThemeMode.LIGHT, patch.themeMode)
    assertEquals(false, patch.updateGlassPreference)
  }

  @Test fun followSharedSubsetClearsOnlyRequestedItemsAndKeepsRemainingLocalOverrides() {
    val settings = AppSettings(
      localAppearanceOverrides = setOf(
        EngineAppearanceItem.Theme.name,
        EngineAppearanceItem.Accent.name,
        EngineAppearanceItem.Glass.name,
      ),
    )
    val remaining = settings.remainingLocalOverridesAfterFollowShared(setOf(EngineAppearanceItem.Theme))
    assertEquals(setOf(EngineAppearanceItem.Accent.name, EngineAppearanceItem.Glass.name), remaining)
  }
}
