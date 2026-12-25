package dev.antigravity.classevivaexpressive.feature.settings

import androidx.compose.ui.graphics.toArgb
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SubjectSwatches
import dev.antigravity.classevivaexpressive.core.domain.model.AuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.FeatureCapability
import dev.antigravity.classevivaexpressive.core.domain.model.FeatureCapabilityMode
import dev.antigravity.classevivaexpressive.core.domain.model.PortalAuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import dev.antigravity.fluidengine.foundation.SyncState
import dev.antigravity.fluidengine.foundation.ThemeMode as EngineThemeMode
import dev.antigravity.fluidengine.revisions.FluidVersionLabels
import dev.antigravity.fluidengine.ui.theme.FluidTone

/**
 * Il valore breve a destra di una voce dell'indice delle Impostazioni: una o due parole e il tono della pillola.
 *
 * L'indice non spiega cosa c'e' dentro una sezione (i sottotitoli lunghi erano un muro di testo): dice solo lo stato
 * che serve per decidere se entrarci.
 */
internal data class SettingsIndexValue(val label: String, val tone: FluidTone = FluidTone.Neutral)

/** Da questa scala del testo di sistema in su i valori accessori vanno sotto il titolo, non accanto. */
internal const val SettingsLargeFontScale = 1.5f

/**
 * Dove sta il valore accessorio di una riga: accanto al titolo (a destra, prima della freccia) o sotto.
 *
 * Al 150% e oltre (lo screenshot `08b_font200_settings`) la pillola a destra prendeva la sua larghezza per prima e
 * lasciava al titolo una colonna di sillabe: sotto, il titolo ha tutta la riga e il valore resta leggibile.
 */
internal enum class SettingsAccessoryPlacement { Trailing, BelowTitle }

internal fun settingsAccessoryPlacement(fontScale: Float): SettingsAccessoryPlacement =
  if (fontScale >= SettingsLargeFontScale) SettingsAccessoryPlacement.BelowTitle else SettingsAccessoryPlacement.Trailing

/**
 * Vero quando i tasti di accesso vanno in evidenza: il registro chiede un nuovo accesso, il portale e' scaduto o
 * l'archivio sicuro del dispositivo non risponde. Con la sessione attiva stanno chiusi in «Aggiorna accesso».
 */
internal fun AuthenticationState.needsReauthentication(): Boolean =
  rest == RestAuthenticationState.REAUTHENTICATION_REQUIRED ||
    rest == RestAuthenticationState.STORAGE_UNAVAILABLE ||
    portal == PortalAuthenticationState.REAUTHENTICATION_REQUIRED

/** Lo stato della sessione del registro come lo dice il pallino della card profilo. */
internal enum class SessionHealth(val label: String, val live: Boolean) {
  Active("Sessione attiva", live = true),
  PortalExpired("Portale da riattivare", live = false),
  Expired("Accesso scaduto", live = false),
  StorageUnavailable("Accesso non leggibile", live = false),
  SignedOut("Non connesso", live = false),
}

internal fun AuthenticationState.sessionHealth(): SessionHealth = when {
  rest == RestAuthenticationState.STORAGE_UNAVAILABLE -> SessionHealth.StorageUnavailable
  rest == RestAuthenticationState.REAUTHENTICATION_REQUIRED -> SessionHealth.Expired
  portal == PortalAuthenticationState.REAUTHENTICATION_REQUIRED -> SessionHealth.PortalExpired
  rest == RestAuthenticationState.READY -> SessionHealth.Active
  else -> SessionHealth.SignedOut
}

/** «4F · 2025/26»: classe e anno, senza separatori orfani quando la classe manca. */
internal fun profileSubtitle(schoolClass: String?, schoolYearLabel: String): String =
  listOfNotNull(schoolClass?.trim()?.takeIf(String::isNotEmpty), schoolYearLabel.trim().takeIf(String::isNotEmpty))
    .joinToString(" · ")

/** Il nome del tema per l'indice: AMOLED vince su «Scuro» quando l'interruttore e' acceso. */
internal fun appearanceIndexValue(themeMode: EngineThemeMode, amoled: Boolean): SettingsIndexValue {
  val label = when {
    themeMode == EngineThemeMode.AMOLED -> "AMOLED"
    amoled && themeMode == EngineThemeMode.DARK -> "AMOLED"
    themeMode == EngineThemeMode.LIGHT -> "Chiaro"
    themeMode == EngineThemeMode.DARK -> "Scuro"
    else -> "Automatico"
  }
  return SettingsIndexValue(label)
}

/**
 * «Attive» o «Disattive»; «Bloccate» quando l'app le vuole ma Android le ferma (il permesso negato o le notifiche
 * dell'app spente nel sistema), che e' l'unico caso in cui conviene entrare subito.
 */
internal fun notificationsIndexValue(
  enabled: Boolean,
  permissionGranted: Boolean,
  systemEnabled: Boolean,
): SettingsIndexValue = when {
  !enabled -> SettingsIndexValue("Disattive", FluidTone.Neutral)
  !permissionGranted || !systemEnabled -> SettingsIndexValue("Bloccate", FluidTone.Warning)
  else -> SettingsIndexValue("Attive", FluidTone.Success)
}

internal fun assistantIndexValue(ready: Boolean): SettingsIndexValue =
  if (ready) SettingsIndexValue("Pronta", FluidTone.Success) else SettingsIndexValue("Configura", FluidTone.Neutral)

/**
 * Lo stato della sincronizzazione dei dati personali in una parola. I conflitti vengono prima di tutto: sono l'unica
 * cosa che chiede una scelta. Null quando non c'e' niente da dire (nessun Account Pampa collegato e niente in coda).
 */
internal fun dataIndexValue(
  conflicts: Int,
  pending: Int,
  isSyncing: Boolean,
  state: SyncState,
  canSyncNow: Boolean,
): SettingsIndexValue? = when {
  conflicts > 0 -> SettingsIndexValue(countWord(conflicts, "conflitto", "conflitti"), FluidTone.Warning)
  isSyncing || state == SyncState.SYNCING -> SettingsIndexValue("In corso", FluidTone.Info)
  state == SyncState.ERROR -> SettingsIndexValue("Errore", FluidTone.Warning)
  state == SyncState.OFFLINE -> SettingsIndexValue("Offline", FluidTone.Neutral)
  pending > 0 -> SettingsIndexValue("$pending in attesa", FluidTone.Info)
  canSyncNow -> SettingsIndexValue("Aggiornati", FluidTone.Success)
  else -> null
}

/** «Aggiornamento» quando ce n'e' uno da installare, altrimenti la versione installata. */
internal fun aboutIndexValue(currentVersion: String?, availableVersion: String?): SettingsIndexValue? = when {
  !availableVersion.isNullOrBlank() -> SettingsIndexValue("Aggiornamento", FluidTone.Primary)
  !currentVersion.isNullOrBlank() -> SettingsIndexValue(
    currentVersion.trim().let { if (it.firstOrNull()?.isDigit() == true) "v$it" else it },
  )
  else -> null
}

/** Una funzione del registro che la scuola non offre: spenta, o senza nessuna strada per arrivarci. */
internal fun FeatureCapability.isUnsupported(): Boolean = !enabled || mode == FeatureCapabilityMode.UNSUPPORTED

/** Il riepilogo della sezione richiudibile «Stato funzioni del registro»: «18 attive · 5 non supportate dalla scuola». */
internal fun capabilitySummary(capabilities: List<FeatureCapability>): String {
  val unsupported = capabilities.count { it.isUnsupported() }
  val active = capabilities.size - unsupported
  val activeText = if (active == 1) "1 attiva" else "$active attive"
  return if (unsupported == 0) {
    activeText
  } else {
    val unsupportedText = if (unsupported == 1) "1 non supportata" else "$unsupported non supportate"
    "$activeText · $unsupportedText dalla scuola"
  }
}

/**
 * Il riepilogo di una riga della diagnostica delle notifiche: niente MAIUSCOLE, niente quattro righe che ripetono le
 * pillole. Ogni voce e' una pillola corta; tono di avviso solo dove c'e' qualcosa da sistemare.
 */
internal fun notificationHealthPills(
  notificationsEnabled: Boolean,
  permissionGranted: Boolean,
  systemEnabled: Boolean,
  periodicSyncEnabled: Boolean,
  enabledChannels: Int,
  totalChannels: Int,
): List<SettingsIndexValue> = buildList {
  add(
    if (permissionGranted) SettingsIndexValue("Permesso ok", FluidTone.Success)
    else SettingsIndexValue("Permesso negato", if (notificationsEnabled) FluidTone.Warning else FluidTone.Neutral),
  )
  add(
    if (systemEnabled) SettingsIndexValue("Android ok", FluidTone.Success)
    else SettingsIndexValue("Bloccate da Android", if (notificationsEnabled) FluidTone.Warning else FluidTone.Neutral),
  )
  if (totalChannels > 0) {
    add(
      SettingsIndexValue(
        "Canali $enabledChannels/$totalChannels",
        if (enabledChannels == totalChannels) FluidTone.Neutral else FluidTone.Info,
      ),
    )
  }
  add(
    if (periodicSyncEnabled) SettingsIndexValue("Sync attiva", FluidTone.Neutral)
    else SettingsIndexValue("Sync spenta", FluidTone.Info),
  )
}

private fun countWord(count: Int, singular: String, plural: String): String =
  "$count " + if (count == 1) singular else plural

/**
 * Le parole del foglio dei conflitti. Il foglio scrive sempre una data: un dato che non ne ha una uscirebbe come
 * «1 gen 1970». Dove due versioni non possono stare insieme ([canKeepBoth] falso) il tasto lo dice.
 */
internal fun conflictLabels(canKeepBoth: Boolean): FluidVersionLabels {
  val labels = FluidVersionLabels(
    onDay = { day, time -> if (day.contains("1970") || day.contains("1969")) "Senza data" else "$day, $time" },
  )
  return if (canKeepBoth) labels else labels.copy(keepAll = { "Scegline una sola" })
}

/** Il nome del colore, per la versione di un colore materia («#2F6FDE» diventa «Blu»); ogni altro testo resta com'e'. */
internal fun swatchLabelOrSame(text: String): String =
  SubjectSwatches.firstOrNull { "#%06X".format(it.color.toArgb() and 0xFFFFFF) == text }?.label ?: text
