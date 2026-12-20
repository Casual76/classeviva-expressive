package dev.antigravity.classevivaexpressive.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.AppearancePatch
import dev.antigravity.fluidengine.foundation.EngineAppearanceItem
import dev.antigravity.fluidengine.foundation.EngineAppearanceOrigin
import dev.antigravity.fluidengine.foundation.EngineSettings
import dev.antigravity.fluidengine.foundation.FluidLanguage
import dev.antigravity.fluidengine.storage.EngineAppearanceLayer
import dev.antigravity.fluidengine.storage.EngineLocalAppearance
import dev.antigravity.fluidengine.ui.fluid.FluidConfirmationState
import dev.antigravity.fluidengine.ui.fluid.LocalFluidChartLocale
import dev.antigravity.fluidengine.ui.fluid.LocalFluidLanguage
import dev.antigravity.fluidengine.ui.theme.AccentPoles
import dev.antigravity.fluidengine.ui.theme.AccentPreset
import dev.antigravity.fluidengine.ui.theme.FluidTheme
import dev.antigravity.fluidengine.ui.theme.fluidColorScheme
import dev.antigravity.classevivaexpressive.core.domain.model.AccentMode as AppAccentMode
import dev.antigravity.classevivaexpressive.core.domain.model.ThemeMode as AppThemeMode
import dev.antigravity.fluidengine.foundation.AccentMode as EngineAccentMode
import dev.antigravity.fluidengine.foundation.ThemeMode as EngineThemeMode
import java.util.Locale

/**
 * L'ametista di ClasseViva, nelle due versioni che le servono.
 *
 * Da questa coppia l'engine deriva l'intera scala di superfici: cambiare qui cambia l'app in modo
 * coerente. Il nome resta "classeviva" perche' le impostazioni salvano la scelta per nome: e' il
 * marchio che cambia colore, non un preset nuovo.
 *
 * La saturazione sta con gli altri accenti di proposito: la prima ametista era a 0.50 mentre
 * l'indaco sta a 0.60 e il verde a 0.74, ed era l'unico colore della famiglia che sembrava spento.
 *
 * I poli servono perche' un viola sta a un passo dall'ancora storica del secondary (l'indaco iOS):
 * senza, l'anello a sette toni collassa in un viola solo. Con lo zaffiro e il quarzo rosa come
 * parenti, le tre famiglie restano gemme evidentemente imparentate ma distinguibili.
 */
val BrandAccent = AccentPreset(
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

/**
 * I preset che il selettore mostra.
 *
 * Gli stessi colori dell'engine, ma con i **nomi storici di ClasseViva**: le impostazioni salvano
 * la scelta per nome e la confrontano con `preset.name`, quindi rinominare "expressive" in "fluid"
 * farebbe apparire nessun preset come selezionato a chiunque abbia gia' scelto il blu.
 *
 * Dalla 4.0 (F8.91d) il preset di famiglia Iris (`#504CC7`/`#8A89E2`) è aggiunto automaticamente
 * dall'engine al selettore e i vecchi nomi salvati (`"ocean"`, `"indaco"`) si risolvono in Iris.
 */
val expressiveAccentPresets: List<AccentPreset> = listOf(
  AccentPreset("expressive", "Blu", Color(0xFF007AFF), Color(0xFF0A84FF)),
  AccentPreset("ember", "Arancio", Color(0xFFFF9500), Color(0xFFFF9F0A)),
  AccentPreset("jade", "Verde", Color(0xFF34C759), Color(0xFF30D158)),
)

fun classevivaBrandAccent(isDark: Boolean): Color = BrandAccent.resolve(isDark)

/**
 * Il tema dell'app, ora costruito sul Fluid Engine.
 *
 * La firma resta identica di proposito: nessuna delle schermate sa che sotto e' cambiato tutto.
 * Quello che c'era qui — la derivazione della palette, la scala delle superfici, le forme, il
 * motion scheme, la gestione delle barre di sistema — era la copia locale di quello che l'engine
 * fa adesso, ed era la copia da cui l'engine e' stato estratto.
 */
@Composable
fun ClassevivaExpressiveTheme(
  settings: AppSettings,
  sharedAppearance: EngineAppearanceLayer? = null,
  content: @Composable () -> Unit,
) {
  val effectiveEngine = remember(settings, sharedAppearance) {
    settings.toEngineLocalAppearance().shown(sharedAppearance)
  }
  FluidTheme(
    settings = effectiveEngine,
    brand = BrandAccent,
    presets = expressiveAccentPresets,
  ) {
    // I colori delle materie seguono il tema e le scelte salvate: risolti una volta qui, letti da
    // ogni schermata senza che nessuna debba sapere dove stanno le impostazioni.
    val scheme = MaterialTheme.colorScheme
    val isDark = isDarkAppearance()
    val subjects = remember(settings.subjectColors, isDark, scheme.surface, scheme.onSurface) {
      SubjectPalette(settings.subjectColors, isDark, scheme.surface, scheme.onSurface)
    }
    // F8.53/F8.119: fissare LocalFluidLanguage su Italian mantiene le risorse Android e i plurali
    // su dispositivi italiani e usa FluidLabels.of(Italian) su dispositivi con altra lingua.
    CompositionLocalProvider(
      LocalSubjectPalette provides subjects,
      LocalFluidLanguage provides FluidLanguage.Italian,
      // I grafici hanno una lingua loro (numeri, e dalla R39 le parole per TalkBack): senza, seguono il telefono.
      LocalFluidChartLocale provides Locale.ITALY,
      LocalSharedAppearanceLayer provides sharedAppearance,
      content = content,
    )
  }
}

/**
 * La palette dell'app, risolta fuori da una composizione.
 *
 * Serve al widget della home: Glance consegna il suo contenuto al launcher, che risolve chiaro e
 * scuro per conto suo al momento di applicarlo, quindi il widget deve costruire entrambi gli schemi
 * in anticipo e non ha un `MaterialTheme` da cui leggerli.
 */
fun classevivaColorScheme(
  settings: AppSettings,
  isDark: Boolean,
  dynamicScheme: ColorScheme? = null,
  sharedAppearance: EngineAppearanceLayer? = null,
): ColorScheme = fluidColorScheme(
  settings = settings.toEngineLocalAppearance().shown(sharedAppearance),
  isDark = isDark,
  brand = BrandAccent,
  presets = expressiveAccentPresets,
  dynamicScheme = dynamicScheme,
)

/**
 * Da impostazioni dell'app a impostazioni dell'engine.
 *
 * Le due strutture si somigliano perche' l'engine e' nato da questa, ma restano separate apposta:
 * `AppSettings` continuera' a crescere di preferenze che a un design system non servono, e questa
 * funzione e' il punto in cui quella crescita si ferma.
 */
fun AppSettings.toEngine(): EngineSettings = EngineSettings(
  themeMode = when (themeMode) {
    AppThemeMode.SYSTEM -> EngineThemeMode.SYSTEM
    AppThemeMode.LIGHT -> EngineThemeMode.LIGHT
    AppThemeMode.DARK -> EngineThemeMode.DARK
    AppThemeMode.AMOLED -> EngineThemeMode.AMOLED
  },
  accentMode = when (accentMode) {
    AppAccentMode.BRAND -> EngineAccentMode.BRAND
    AppAccentMode.DYNAMIC -> EngineAccentMode.DYNAMIC
    AppAccentMode.CUSTOM_PRESET -> EngineAccentMode.CUSTOM_PRESET
  },
  customAccentName = customAccentName,
  dynamicColorEnabled = dynamicColorEnabled,
  amoledEnabled = amoledEnabled,
  hapticsEnabled = hapticsEnabled,
  glassPreference = glassPreference,
)

/** Stato radice per `FluidFullScreenConfirmation`, montato sopra modali e tab bar in `MainApp`. */
val LocalFluidConfirmationState = staticCompositionLocalOf<FluidConfirmationState?> { null }

/**
 * Consente ai moduli feature di avvisare `FluidAppLock.allowLeaving()` prima di aprire Activity
 * esterne (picker di sistema, browser, CIE, condivisione, impostazioni Android) senza dipendere
 * direttamente da `:engine-security`.
 */
val LocalAllowAppLeaving = staticCompositionLocalOf<() -> Unit> { {} }

/** F8.78 · Strato dell'aspetto condiviso di Pampa Store osservato alla radice, o `null` senza Store. */
val LocalSharedAppearanceLayer = staticCompositionLocalOf<EngineAppearanceLayer?> { null }

fun AppSettings.localAppearanceItems(): Set<EngineAppearanceItem> =
  localAppearanceOverrides.mapNotNullTo(mutableSetOf()) { name ->
    EngineAppearanceItem.entries.firstOrNull { it.name == name }
  }

fun AppSettings.toEngineLocalAppearance(): EngineLocalAppearance =
  EngineLocalAppearance(own = toEngine(), local = localAppearanceItems())

fun AppSettings.shownEngineSettings(shared: EngineAppearanceLayer?): EngineSettings =
  toEngineLocalAppearance().shown(shared)

fun AppSettings.sharedAppearanceOrigin(shared: EngineAppearanceLayer?): EngineAppearanceOrigin? =
  toEngineLocalAppearance().origin(shared)

/**
 * F8.78 · Converte una modifica proveniente da `fluidAppearanceSection` in [AppearancePatch],
 * registrando automaticamente come eccezioni locali le sole voci cambiate dall'utente mentre e'
 * presente Pampa Store (`EngineLocalAppearance.change`).
 */
fun AppSettings.appearancePatchForEngineChange(
  shared: EngineAppearanceLayer?,
  nextEngine: EngineSettings,
): AppearancePatch {
  val currentLocal = toEngineLocalAppearance()
  val shown = currentLocal.shown(shared)
  val updated = currentLocal.change(shared = shared, shown = shown, next = nextEngine)
  val own = updated.own
  return AppearancePatch(
    themeMode = when (own.themeMode) {
      EngineThemeMode.SYSTEM -> AppThemeMode.SYSTEM
      EngineThemeMode.LIGHT -> AppThemeMode.LIGHT
      EngineThemeMode.DARK -> AppThemeMode.DARK
      EngineThemeMode.AMOLED -> AppThemeMode.AMOLED
    },
    accentMode = when (own.accentMode) {
      EngineAccentMode.BRAND -> AppAccentMode.BRAND
      EngineAccentMode.DYNAMIC -> AppAccentMode.DYNAMIC
      EngineAccentMode.CUSTOM_PRESET -> AppAccentMode.CUSTOM_PRESET
    },
    customAccentName = own.customAccentName,
    dynamicColorEnabled = own.dynamicColorEnabled,
    amoledEnabled = own.amoledEnabled,
    hapticsEnabled = own.hapticsEnabled,
    glassPreference = own.glassPreference,
    updateGlassPreference = own.glassPreference != glassPreference,
    localAppearanceOverrides = updated.local.mapTo(mutableSetOf()) { it.name },
  )
}

/**
 * F8.78 · Rimuove le eccezioni locali indicate (di serie tutte) per tornare a seguire l'aspetto
 * condiviso di Pampa Store.
 */
fun AppSettings.remainingLocalOverridesAfterFollowShared(
  items: Set<EngineAppearanceItem> = EngineAppearanceItem.entries.toSet(),
): Set<String> = toEngineLocalAppearance().followShared(items).local.mapTo(mutableSetOf()) { it.name }

/** Riporta nelle preferenze dell'app le scelte di aspetto prodotte da `fluidAppearanceSection`. */
fun AppSettings.applyingEngineAppearance(next: EngineSettings): AppSettings = copy(
  themeMode = when (next.themeMode) {
    EngineThemeMode.SYSTEM -> AppThemeMode.SYSTEM
    EngineThemeMode.LIGHT -> AppThemeMode.LIGHT
    EngineThemeMode.DARK -> AppThemeMode.DARK
    EngineThemeMode.AMOLED -> AppThemeMode.AMOLED
  },
  accentMode = when (next.accentMode) {
    EngineAccentMode.BRAND -> AppAccentMode.BRAND
    EngineAccentMode.DYNAMIC -> AppAccentMode.DYNAMIC
    EngineAccentMode.CUSTOM_PRESET -> AppAccentMode.CUSTOM_PRESET
  },
  customAccentName = next.customAccentName,
  dynamicColorEnabled = next.dynamicColorEnabled,
  amoledEnabled = next.amoledEnabled,
  hapticsEnabled = next.hapticsEnabled,
  glassPreference = next.glassPreference ?: glassPreference,
)
