package dev.antigravity.classevivaexpressive.feature.settings

import dev.antigravity.classevivaexpressive.core.domain.model.AuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.FeatureCapability
import dev.antigravity.classevivaexpressive.core.domain.model.FeatureCapabilityMode
import dev.antigravity.classevivaexpressive.core.domain.model.PortalAuthenticationState
import dev.antigravity.classevivaexpressive.core.domain.model.RegistroFeature
import dev.antigravity.classevivaexpressive.core.domain.model.RestAuthenticationState
import dev.antigravity.fluidengine.foundation.SyncState
import dev.antigravity.fluidengine.foundation.ThemeMode
import dev.antigravity.fluidengine.revisions.fluidVersionTime
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSummariesTest {

  // --- Uscita ----------------------------------------------------------------------------------------------------

  @Test
  fun disconnectingSaysWhatStaysAndHowToRemoveIt() {
    val (removed, kept) = DisconnectDeviceMessage.split("\n\n")
    listOf("l’accesso", "i file scaricati", "l’orario personalizzato", "gli eventi", "i colori delle materie", "l’analisi studente", "i «Fatto» dei compiti", "backup")
      .forEach { assertTrue(it, it in removed) }
    listOf("Voti", "obiettivi", "agenda", "comunicazioni", "restano", "cancellando i dati dell’app dalle impostazioni di Android", "disinstallala")
      .forEach { assertTrue(it, it in kept) }
    assertFalse("i dati scaricati non si cancellano tutti", "dati scaricati" in removed)
  }

  // --- Testo grande ---------------------------------------------------------------------------------------------

  @Test
  fun accessoryPlacement_staysTrailingBelowOneAndAHalf() {
    assertEquals(SettingsAccessoryPlacement.Trailing, settingsAccessoryPlacement(1f))
    assertEquals(SettingsAccessoryPlacement.Trailing, settingsAccessoryPlacement(1.3f))
    assertEquals(SettingsAccessoryPlacement.Trailing, settingsAccessoryPlacement(1.49f))
  }

  @Test
  fun accessoryPlacement_goesBelowTheTitleFromOneAndAHalf() {
    assertEquals(SettingsAccessoryPlacement.BelowTitle, settingsAccessoryPlacement(1.5f))
    assertEquals(SettingsAccessoryPlacement.BelowTitle, settingsAccessoryPlacement(2f))
  }

  // --- Accesso: tasti in evidenza o chiusi in «Aggiorna accesso» -----------------------------------------------

  @Test
  fun reauthentication_isHiddenWhileTheSessionIsReady() {
    val ready = AuthenticationState(rest = RestAuthenticationState.READY, portal = PortalAuthenticationState.READY)
    assertFalse(ready.needsReauthentication())
    val readyWithoutPortal = AuthenticationState(rest = RestAuthenticationState.READY, portal = PortalAuthenticationState.UNAVAILABLE)
    assertFalse(readyWithoutPortal.needsReauthentication())
  }

  @Test
  fun reauthentication_isPromotedWhenTheRegistryExpired() {
    assertTrue(AuthenticationState(rest = RestAuthenticationState.REAUTHENTICATION_REQUIRED).needsReauthentication())
  }

  @Test
  fun reauthentication_isPromotedWhenOnlyThePortalExpired() {
    val partial = AuthenticationState(
      rest = RestAuthenticationState.READY,
      portal = PortalAuthenticationState.REAUTHENTICATION_REQUIRED,
    )
    assertTrue(partial.needsReauthentication())
  }

  @Test
  fun reauthentication_isPromotedWhenTheSecureStorageIsUnavailable() {
    assertTrue(AuthenticationState(rest = RestAuthenticationState.STORAGE_UNAVAILABLE).needsReauthentication())
  }

  @Test
  fun sessionHealth_breathesOnlyWhenActive() {
    val active = AuthenticationState(rest = RestAuthenticationState.READY).sessionHealth()
    assertEquals(SessionHealth.Active, active)
    assertTrue(active.live)

    val expired = AuthenticationState(rest = RestAuthenticationState.REAUTHENTICATION_REQUIRED).sessionHealth()
    assertEquals(SessionHealth.Expired, expired)
    assertFalse(expired.live)

    assertEquals(
      SessionHealth.PortalExpired,
      AuthenticationState(rest = RestAuthenticationState.READY, portal = PortalAuthenticationState.REAUTHENTICATION_REQUIRED)
        .sessionHealth(),
    )
    assertEquals(SessionHealth.StorageUnavailable, AuthenticationState(rest = RestAuthenticationState.STORAGE_UNAVAILABLE).sessionHealth())
    assertEquals(SessionHealth.SignedOut, AuthenticationState().sessionHealth())
  }

  @Test
  fun profileSubtitle_joinsClassAndYearWithoutOrphanSeparators() {
    assertEquals("4F · 2025/26", profileSubtitle("4F", "2025/26"))
    assertEquals("2025/26", profileSubtitle("", "2025/26"))
    assertEquals("2025/26", profileSubtitle(null, "2025/26"))
    assertEquals("4F", profileSubtitle(" 4F ", " "))
  }

  // --- Valori compatti dell'indice -----------------------------------------------------------------------------

  @Test
  fun appearanceValue_namesTheThemeAndPrefersAmoledWhenOn() {
    assertEquals("Automatico", appearanceIndexValue(ThemeMode.SYSTEM, amoled = false).label)
    assertEquals("Chiaro", appearanceIndexValue(ThemeMode.LIGHT, amoled = false).label)
    assertEquals("Scuro", appearanceIndexValue(ThemeMode.DARK, amoled = false).label)
    assertEquals("AMOLED", appearanceIndexValue(ThemeMode.DARK, amoled = true).label)
    assertEquals("AMOLED", appearanceIndexValue(ThemeMode.AMOLED, amoled = false).label)
  }

  @Test
  fun notificationsValue_saysActiveOffOrBlocked() {
    assertEquals(
      SettingsIndexValue("Attive", FluidTone.Success),
      notificationsIndexValue(enabled = true, permissionGranted = true, systemEnabled = true),
    )
    assertEquals("Disattive", notificationsIndexValue(enabled = false, permissionGranted = false, systemEnabled = false).label)
    val blocked = notificationsIndexValue(enabled = true, permissionGranted = false, systemEnabled = true)
    assertEquals("Bloccate", blocked.label)
    assertEquals(FluidTone.Warning, blocked.tone)
  }

  @Test
  fun assistantValue_isReadyOrConfigure() {
    assertEquals("Pronta", assistantIndexValue(ready = true).label)
    assertEquals("Configura", assistantIndexValue(ready = false).label)
  }

  @Test
  fun dataValue_conflictsComeFirst() {
    val value = dataIndexValue(conflicts = 2, pending = 5, isSyncing = true, state = SyncState.ERROR, canSyncNow = true)
    assertEquals(SettingsIndexValue("2 conflitti", FluidTone.Warning), value)
    assertEquals("1 conflitto", dataIndexValue(1, 0, false, SyncState.IDLE, true)?.label)
  }

  @Test
  fun dataValue_reportsSyncingErrorsAndPending() {
    assertEquals("In corso", dataIndexValue(0, 0, isSyncing = true, state = SyncState.IDLE, canSyncNow = true)?.label)
    assertEquals("Errore", dataIndexValue(0, 0, false, SyncState.ERROR, canSyncNow = true)?.label)
    assertEquals("Offline", dataIndexValue(0, 3, false, SyncState.OFFLINE, canSyncNow = true)?.label)
    assertEquals("3 in attesa", dataIndexValue(0, 3, false, SyncState.IDLE, canSyncNow = true)?.label)
    assertEquals("Aggiornati", dataIndexValue(0, 0, false, SyncState.IDLE, canSyncNow = true)?.label)
  }

  @Test
  fun dataValue_isSilentWithoutAnAccountToSyncWith() {
    assertNull(dataIndexValue(0, 0, false, SyncState.IDLE, canSyncNow = false))
  }

  @Test
  fun aboutValue_prefersAnAvailableUpdateOverTheVersion() {
    assertEquals(SettingsIndexValue("Aggiornamento", FluidTone.Primary), aboutIndexValue("1.4.0", "1.5.0"))
    assertEquals("v1.4.0", aboutIndexValue("1.4.0", null)?.label)
    assertEquals("v1.4.0", aboutIndexValue(" 1.4.0 ", "")?.label)
    assertEquals("dev", aboutIndexValue("dev", null)?.label)
    assertNull(aboutIndexValue(null, null))
  }

  // --- Stato funzioni del registro -----------------------------------------------------------------------------

  @Test
  fun capabilitySummary_countsActiveAndUnsupported() {
    val capabilities = listOf(
      FeatureCapability(RegistroFeature.GRADES, FeatureCapabilityMode.DIRECT_REST),
      FeatureCapability(RegistroFeature.AGENDA, FeatureCapabilityMode.DIRECT_REST),
      FeatureCapability(RegistroFeature.MATERIALS, FeatureCapabilityMode.DIRECT_PORTAL),
      FeatureCapability(RegistroFeature.NOTICEBOARD_JOIN, FeatureCapabilityMode.GATEWAY),
      FeatureCapability(RegistroFeature.SPORTELLO, FeatureCapabilityMode.UNSUPPORTED),
      FeatureCapability(RegistroFeature.QUESTIONNAIRES, FeatureCapabilityMode.TENANT_OPTIONAL, enabled = false),
    )
    assertEquals("4 attive · 2 non supportate dalla scuola", capabilitySummary(capabilities))
  }

  @Test
  fun capabilitySummary_omitsTheUnsupportedPartWhenEverythingWorks() {
    val capabilities = listOf(FeatureCapability(RegistroFeature.GRADES, FeatureCapabilityMode.DIRECT_REST))
    assertEquals("1 attiva", capabilitySummary(capabilities))
  }

  @Test
  fun capabilitySummary_usesTheSingularForOneUnsupported() {
    val capabilities = listOf(
      FeatureCapability(RegistroFeature.GRADES, FeatureCapabilityMode.DIRECT_REST),
      FeatureCapability(RegistroFeature.GRADES, FeatureCapabilityMode.DIRECT_REST),
      FeatureCapability(RegistroFeature.SPORTELLO, FeatureCapabilityMode.UNSUPPORTED),
    )
    assertEquals("2 attive · 1 non supportata dalla scuola", capabilitySummary(capabilities))
  }

  // --- Diagnostica compatta ------------------------------------------------------------------------------------

  @Test
  fun healthPills_areShortAndNeverShout() {
    val pills = notificationHealthPills(
      notificationsEnabled = true,
      permissionGranted = true,
      systemEnabled = true,
      periodicSyncEnabled = true,
      enabledChannels = 8,
      totalChannels = 8,
    )
    assertEquals(listOf("Permesso ok", "Android ok", "Canali 8/8", "Sync attiva"), pills.map { it.label })
    pills.forEach { pill -> assertFalse(pill.label, pill.label == pill.label.uppercase()) }
    assertFalse(pills.any { it.tone == FluidTone.Warning })
  }

  @Test
  fun healthPills_warnOnlyWhenTheAppWantsNotifications() {
    val wanted = notificationHealthPills(true, permissionGranted = false, systemEnabled = false, periodicSyncEnabled = false, 3, 8)
    assertEquals(2, wanted.count { it.tone == FluidTone.Warning })

    val notWanted = notificationHealthPills(false, permissionGranted = false, systemEnabled = false, periodicSyncEnabled = true, 0, 0)
    assertFalse(notWanted.any { it.tone == FluidTone.Warning })
    assertFalse("nessun canale: niente pillola 0/0", notWanted.any { it.label.startsWith("Canali") })
  }

  // --- Il foglio dei conflitti ------------------------------------------------------------------------------------

  @Test
  fun conflictWithoutADate_saysSoInsteadOf1970() {
    val labels = conflictLabels(canKeepBoth = false)
    val today = LocalDate.of(2026, 12, 25)
    fun time(millis: Long, zone: String) = fluidVersionTime(millis, ZoneId.of(zone), Locale.ITALIAN, today, labels)
    assertEquals("Senza data", time(1L, "Europe/Rome"))
    assertEquals("Senza data", time(1L, "America/New_York"))
    assertEquals("24 nov, 9:10", time(Instant.parse("2026-11-24T08:10:00Z").toEpochMilli(), "Europe/Rome"))
    assertEquals("Scegline una sola", labels.keepAll(2))
    assertEquals("Tieni tutte e due", conflictLabels(canKeepBoth = true).keepAll(2))
  }

  @Test
  fun conflictOnASubjectColor_showsItsName() {
    assertEquals("Blu", swatchLabelOrSame("#2F6FDE"))
    assertEquals("#123456", swatchLabelOrSame("#123456"))
    assertEquals("Ripasso di storia", swatchLabelOrSame("Ripasso di storia"))
  }
}
