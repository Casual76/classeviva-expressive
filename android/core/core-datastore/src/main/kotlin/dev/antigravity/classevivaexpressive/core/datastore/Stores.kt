package dev.antigravity.classevivaexpressive.core.datastore

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.antigravity.classevivaexpressive.core.domain.model.AccentMode
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaViewMode
import dev.antigravity.classevivaexpressive.core.domain.model.ViewPreferencesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.AppSettings
import dev.antigravity.classevivaexpressive.core.domain.model.NotificationPreferences
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearFallbackEvent
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearSelectionPolicy
import dev.antigravity.classevivaexpressive.core.domain.model.ThemeMode
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.LocalDate
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val SettingsThemeModeKey = stringPreferencesKey("theme_mode")
private val SettingsAccentModeKey = stringPreferencesKey("accent_mode")
private val SettingsCustomAccentKey = stringPreferencesKey("custom_accent")
private val SettingsDynamicColorKey = booleanPreferencesKey("dynamic_color")
private val SettingsAmoledKey = booleanPreferencesKey("amoled")
private val SettingsHapticsKey = booleanPreferencesKey("haptics")
private val SettingsGlassPreferenceKey = floatPreferencesKey("glass_preference")
private val SettingsNotificationsEnabledKey = booleanPreferencesKey("notifications")
private val SettingsNotificationsHomeworkKey = booleanPreferencesKey("notifications_homework")
private val SettingsNotificationsCommunicationsKey = booleanPreferencesKey("notifications_communications")
private val SettingsNotificationsAbsencesKey = booleanPreferencesKey("notifications_absences")
private val SettingsNotificationsGradesKey = booleanPreferencesKey("notifications_grades")
private val SettingsNotificationsAgendaKey = booleanPreferencesKey("notifications_agenda")
private val SettingsNotificationsNotesKey = booleanPreferencesKey("notifications_notes")
private val SettingsNotificationsTestKey = booleanPreferencesKey("notifications_test")
private val SettingsNotificationsLiveTimetableKey = booleanPreferencesKey("notifications_live_timetable")
private val SettingsPeriodicSyncKey = booleanPreferencesKey("periodic_sync")
private val SettingsNetworkConfigKey = stringPreferencesKey("network_config")
private val SettingsIgnoredStableUpdateVersionKey = stringPreferencesKey("ignored_stable_update_version")
private val SettingsSubjectColorsKey = stringPreferencesKey("subject_colors")
private val SettingsLocalAppearanceOverridesKey = stringPreferencesKey("local_appearance_overrides")
private val SelectedSchoolYearKey = stringPreferencesKey("selected_school_year")
private val SchoolYearFallbackEventsKey = stringPreferencesKey("school_year_fallback_events")
private val TimetableTemplatesKey = stringPreferencesKey("timetable_templates")
private val TimetableMovesFoldedKey = booleanPreferencesKey("timetable_moves_folded")
private val AgendaViewModeKey = stringPreferencesKey("agenda_view_mode")

private const val TimetableFileName = "classeviva_timetable.preferences_pb"

/**
 * Un archivio delle preferenze. Un file rovinato riparte dai valori predefiniti: senza, ogni lettura fallirebbe a ogni
 * avvio, per sempre. Con [keepDamaged] il file rovinato non si butta: resta accanto ([damagedCopyOf]).
 */
private fun openPreferences(context: Context, name: String, keepDamaged: Boolean = false): DataStore<Preferences> =
  PreferenceDataStoreFactory.create(
    corruptionHandler = ReplaceFileCorruptionHandler { error ->
      // Spostare, e non copiare, riesce anche a telefono pieno.
      val kept = keepDamaged && runCatching {
        val damaged = context.preferencesDataStoreFile(name).toPath()
        Files.move(damaged, damagedCopyOf(context, name).toPath(), StandardCopyOption.REPLACE_EXISTING)
      }.isSuccess
      // Solo il nome dell'archivio e il tipo di errore: mai quello che c'era scritto.
      runCatching {
        Log.w("Preferenze", "$name rovinato (${error.cause?.javaClass?.simpleName}): valori predefiniti, copia $kept")
      }
      emptyPreferences()
    },
    produceFile = { context.preferencesDataStoreFile(name) },
  )

private fun damagedCopyOf(context: Context, name: String): File =
  File(context.preferencesDataStoreFile(name).path + ".rovinato")

/** Le preferenze di vista, in un file loro: vedi [ViewPreferencesRepository]. */
@Singleton
class ViewPreferencesStore internal constructor(
  private val dataStore: DataStore<Preferences>,
) : ViewPreferencesRepository {
  constructor(@ApplicationContext context: Context) : this(
    dataStore = openPreferences(context, "classeviva_view.preferences_pb"),
  )

  override fun observeAgendaViewMode(): Flow<AgendaViewMode> = dataStore.data
    .map { prefs ->
      prefs[AgendaViewModeKey]
        ?.let { stored -> runCatching { AgendaViewMode.valueOf(stored) }.getOrNull() }
        ?: AgendaViewMode.MONTH
    }
    .distinctUntilChanged()

  override suspend fun setAgendaViewMode(mode: AgendaViewMode) {
    dataStore.edit { prefs -> prefs[AgendaViewModeKey] = mode.name }
  }
}

@Singleton
class SettingsStore internal constructor(
  private val dataStore: DataStore<Preferences>,
) {
  constructor(@ApplicationContext context: Context) : this(
    dataStore = openPreferences(context, "classeviva_settings.preferences_pb"),
  )

  private val json = Json { ignoreUnknownKeys = true }

  val settings: Flow<AppSettings> = dataStore.data.map(::decodeSettings)

  suspend fun update(transform: (AppSettings) -> AppSettings) {
    dataStore.edit { prefs ->
      // Decode and transform inside DataStore's serialized edit transaction. Computing `next`
      // before entering edit allowed two unrelated rapid changes to overwrite one another.
      prefs.replaceWith(transform(decodeSettings(prefs)))
    }
  }

  private fun decodeSettings(prefs: Preferences): AppSettings {
    val networkConfig = prefs[SettingsNetworkConfigKey]?.let {
      runCatching {
        json.decodeFromString<dev.antigravity.classevivaexpressive.core.domain.model.NetworkConfig>(it)
      }.getOrNull()
    } ?: dev.antigravity.classevivaexpressive.core.domain.model.NetworkConfig()

    return AppSettings(
      themeMode = prefs[SettingsThemeModeKey]
        ?.let { stored -> runCatching { ThemeMode.valueOf(stored) }.getOrNull() }
        ?: ThemeMode.SYSTEM,
      accentMode = prefs[SettingsAccentModeKey]
        ?.let { stored -> runCatching { AccentMode.valueOf(stored) }.getOrNull() }
        ?: AccentMode.BRAND,
      customAccentName = prefs[SettingsCustomAccentKey] ?: "expressive",
      dynamicColorEnabled = prefs[SettingsDynamicColorKey] ?: true,
      amoledEnabled = prefs[SettingsAmoledKey] ?: false,
      hapticsEnabled = prefs[SettingsHapticsKey] ?: true,
      glassPreference = prefs[SettingsGlassPreferenceKey],
      notificationPreferences = NotificationPreferences(
        enabled = prefs[SettingsNotificationsEnabledKey] ?: true,
        homework = prefs[SettingsNotificationsHomeworkKey] ?: true,
        communications = prefs[SettingsNotificationsCommunicationsKey] ?: true,
        absences = prefs[SettingsNotificationsAbsencesKey] ?: true,
        grades = prefs[SettingsNotificationsGradesKey] ?: true,
        agenda = prefs[SettingsNotificationsAgendaKey] ?: true,
        notes = prefs[SettingsNotificationsNotesKey] ?: true,
        test = prefs[SettingsNotificationsTestKey] ?: true,
        liveTimetable = prefs[SettingsNotificationsLiveTimetableKey] ?: true,
      ),
      periodicSyncEnabled = prefs[SettingsPeriodicSyncKey] ?: true,
      networkConfig = networkConfig,
      ignoredStableUpdateVersion = prefs[SettingsIgnoredStableUpdateVersionKey] ?: "",
      subjectColors = prefs[SettingsSubjectColorsKey]
        ?.let { stored -> runCatching { json.decodeFromString<Map<String, Int>>(stored) }.getOrNull() }
        ?: emptyMap(),
      localAppearanceOverrides = prefs[SettingsLocalAppearanceOverridesKey]
        ?.let { stored -> runCatching { json.decodeFromString<Set<String>>(stored) }.getOrNull() }
        ?: emptySet(),
    )
  }

  private fun MutablePreferences.replaceWith(next: AppSettings) {
    this[SettingsThemeModeKey] = next.themeMode.name
    this[SettingsAccentModeKey] = next.accentMode.name
    this[SettingsCustomAccentKey] = next.customAccentName
    this[SettingsDynamicColorKey] = next.dynamicColorEnabled
    this[SettingsAmoledKey] = next.amoledEnabled
    this[SettingsHapticsKey] = next.hapticsEnabled
    val glassPreference = next.glassPreference
    if (glassPreference == null) {
      remove(SettingsGlassPreferenceKey)
    } else {
      this[SettingsGlassPreferenceKey] = glassPreference
    }
    this[SettingsNotificationsEnabledKey] = next.notificationPreferences.enabled
    this[SettingsNotificationsHomeworkKey] = next.notificationPreferences.homework
    this[SettingsNotificationsCommunicationsKey] = next.notificationPreferences.communications
    this[SettingsNotificationsAbsencesKey] = next.notificationPreferences.absences
    this[SettingsNotificationsGradesKey] = next.notificationPreferences.grades
    this[SettingsNotificationsAgendaKey] = next.notificationPreferences.agenda
    this[SettingsNotificationsNotesKey] = next.notificationPreferences.notes
    this[SettingsNotificationsTestKey] = next.notificationPreferences.test
    this[SettingsNotificationsLiveTimetableKey] = next.notificationPreferences.liveTimetable
    this[SettingsPeriodicSyncKey] = next.periodicSyncEnabled
    this[SettingsNetworkConfigKey] = json.encodeToString(next.networkConfig)
    this[SettingsIgnoredStableUpdateVersionKey] = next.ignoredStableUpdateVersion
    // Nessuna scelta, nessuna chiave: chi non ha mai toccato un colore ha il file di prima.
    if (next.subjectColors.isEmpty()) {
      remove(SettingsSubjectColorsKey)
    } else {
      this[SettingsSubjectColorsKey] = json.encodeToString(next.subjectColors)
    }
    if (next.localAppearanceOverrides.isEmpty()) {
      remove(SettingsLocalAppearanceOverridesKey)
    } else {
      this[SettingsLocalAppearanceOverridesKey] = json.encodeToString(next.localAppearanceOverrides)
    }
  }

  suspend fun readSettings(): AppSettings = settings.first()

  suspend fun writeSettings(settings: AppSettings) {
    update { settings }
  }
}

@Singleton
class SchoolYearStore internal constructor(
  private val dataStore: DataStore<Preferences>,
  private val todayProvider: () -> LocalDate,
  private val nowEpochMillisProvider: () -> Long,
) : SchoolYearRepository {
  constructor(@ApplicationContext context: Context) : this(
    dataStore = openPreferences(context, "classeviva_school_year.preferences_pb"),
    todayProvider = LocalDate::now,
    nowEpochMillisProvider = System::currentTimeMillis,
  )

  private val json = Json { ignoreUnknownKeys = true }

  /** L'anno scelto l'ultima volta che si e' letto o cambiato, senza aspettare; null finche' nessuno lo ha letto. */
  @Volatile
  var lastSelectedSchoolYear: SchoolYearRef? = null
    private set

  override fun observeSelectedSchoolYear(): Flow<SchoolYearRef> {
    return dataStore.data.map { prefs ->
      selectedSchoolYear(prefs, todayProvider()).also { lastSelectedSchoolYear = it }
    }.distinctUntilChanged()
  }

  override fun observeAvailableSchoolYears(): Flow<List<SchoolYearRef>> = flow {
    // Re-evaluate the date for every collection instead of freezing it for the process lifetime.
    emit(availableYears(todayProvider()))
  }

  override fun observeFallbackEvents(): Flow<SchoolYearFallbackEvent> = flow {
    val emittedIds = mutableSetOf<String>()
    dataStore.data.map(::decodeFallbackEvents).collect { pending ->
      pending.forEach { event ->
        if (emittedIds.add(event.id)) emit(event)
      }
    }
  }

  override suspend fun selectSchoolYear(year: SchoolYearRef) {
    val stored = dataStore.edit { prefs ->
      prefs[SelectedSchoolYearKey] = year.id
    }
    // Come in lettura: un anno non piu' offerto, per esempio da un vecchio backup, vale come quello corrente.
    lastSelectedSchoolYear = selectedSchoolYear(stored, todayProvider())
  }

  override suspend fun selectAutomaticFallback(requested: SchoolYearRef): SchoolYearFallbackEvent? {
    var applied: SchoolYearFallbackEvent? = null
    dataStore.edit { prefs ->
      val today = todayProvider()
      val currentSelection = selectedSchoolYear(prefs, today)
      if (currentSelection.id != requested.id) return@edit

      val fallback = SchoolYearSelectionPolicy.automaticFallback(
        requested = requested,
        available = availableYears(today),
      ) ?: return@edit
      val event = SchoolYearFallbackEvent(
        id = "school-year:${requested.id}:${fallback.id}:${nowEpochMillisProvider()}",
        requested = requested,
        selected = fallback,
      )
      val pending = decodeFallbackEvents(prefs)
      prefs[SelectedSchoolYearKey] = fallback.id
      prefs[SchoolYearFallbackEventsKey] = json.encodeToString((pending + event).takeLast(MaxPendingFallbackEvents))
      applied = event
    }
    applied?.let { lastSelectedSchoolYear = it.selected }
    return applied
  }

  override suspend fun acknowledgeFallbackEvent(id: String) {
    dataStore.edit { prefs ->
      val remaining = decodeFallbackEvents(prefs).filterNot { it.id == id }
      if (remaining.isEmpty()) {
        prefs.remove(SchoolYearFallbackEventsKey)
      } else {
        prefs[SchoolYearFallbackEventsKey] = json.encodeToString(remaining)
      }
    }
  }

  suspend fun selectedSchoolYear(): SchoolYearRef = observeSelectedSchoolYear().first()

  fun currentSchoolYearRef(): SchoolYearRef = SchoolYearSelectionPolicy.current(todayProvider())

  /**
   * The years a student can switch between.
   *
   * The upcoming year is offered only during the summer. From September it becomes the current year,
   * so adding yet another year would expose a school year that is almost twelve months away.
   */
  private fun availableYears(today: LocalDate): List<SchoolYearRef> = SchoolYearSelectionPolicy.available(today)

  private fun selectedSchoolYear(prefs: Preferences, today: LocalDate): SchoolYearRef {
    val current = SchoolYearSelectionPolicy.current(today)
    val selected = prefs[SelectedSchoolYearKey]?.let(::decodeSchoolYearToken) ?: current
    return availableYears(today).firstOrNull { it.id == selected.id } ?: current
  }

  private fun decodeFallbackEvents(prefs: Preferences): List<SchoolYearFallbackEvent> {
    val encoded = prefs[SchoolYearFallbackEventsKey] ?: return emptyList()
    return runCatching { json.decodeFromString<List<SchoolYearFallbackEvent>>(encoded) }.getOrDefault(emptyList())
  }

  private fun decodeSchoolYearToken(value: String): SchoolYearRef? {
    val pieces = value.split("-")
    if (pieces.size != 2) return null
    val start = pieces[0].toIntOrNull() ?: return null
    val end = pieces[1].toIntOrNull() ?: return null
    return SchoolYearRef(startYear = start, endYear = end)
  }

  private companion object {
    const val MaxPendingFallbackEvents = 8
  }
}

@Serializable
private data class StoredTimetableTemplates(
  val templates: Map<String, TimetableTemplate> = emptyMap(),
)

@Singleton
class TimetableTemplateStore internal constructor(
  private val dataStore: DataStore<Preferences>,
  private val damagedCopy: () -> File? = { null },
) {
  /** Le correzioni all'orario sono scritte a mano e nessuno le puo' riscaricare: un file rovinato si conserva. */
  constructor(@ApplicationContext context: Context) : this(
    openPreferences(context, TimetableFileName, keepDamaged = true),
    { damagedCopyOf(context, TimetableFileName) },
  )

  private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

  /**
   * Gli orari salvati. Quelli scritti dalla 7.17.1 si leggono con le correzioni gia' rimesse in ordine
   * ([TimetableTemplate.withPublishedMovesFolded]). Leggere non scrive mai: a telefono pieno si vede lo stesso. Da qui in
   * poi vale la forma nuova dalla prima scrittura ([change]).
   */
  private fun Preferences.templates(): Map<String, TimetableTemplate> {
    val stored = this[TimetableTemplatesKey]?.let {
      runCatching { json.decodeFromString<StoredTimetableTemplates>(it) }.getOrNull()
    }?.templates.orEmpty()
    return if (this[TimetableMovesFoldedKey] == true) stored else stored.mapValues { it.value.withPublishedMovesFolded() }
  }

  private suspend fun change(update: (Map<String, TimetableTemplate>) -> Map<String, TimetableTemplate>) {
    dataStore.edit { prefs ->
      prefs[TimetableTemplatesKey] = json.encodeToString(StoredTimetableTemplates(templates = update(prefs.templates())))
      prefs[TimetableMovesFoldedKey] = true
    }
  }

  fun observeTemplate(schoolYearId: String): Flow<TimetableTemplate> =
    dataStore.data.map { prefs -> prefs.templates()[schoolYearId] ?: TimetableTemplate() }

  /** Sostituisce solo gli anni importati. Se il vecchio archivio non si legge, lo conserva. */
  suspend fun importTemplates(imported: Map<String, TimetableTemplate>) {
    if (imported.isEmpty()) return
    dataStore.edit { prefs ->
      val previous = prefs[TimetableTemplatesKey]?.let {
        json.decodeFromString<StoredTimetableTemplates>(it).templates
      }.orEmpty()
      val current = if (prefs[TimetableMovesFoldedKey] == true) previous
        else previous.mapValues { it.value.withPublishedMovesFolded() }
      prefs[TimetableTemplatesKey] = json.encodeToString(StoredTimetableTemplates(current + imported))
      prefs[TimetableMovesFoldedKey] = true
    }
  }

  /** Il ricalcolo aggiorna solo le ore apprese. Le correzioni possono essere cambiate nel frattempo. */
  suspend fun writeTemplate(schoolYearId: String, template: TimetableTemplate): TimetableTemplate {
    lateinit var saved: TimetableTemplate
    change { templates ->
      saved = template.copy(manualOverrides = templates[schoolYearId]?.manualOverrides.orEmpty())
      templates + (schoolYearId to saved)
    }
    return saved
  }

  suspend fun writeOverride(schoolYearId: String, fingerprint: String, slot: TemplateSlot) = change { templates ->
    val existing = templates[schoolYearId] ?: TimetableTemplate()
    templates + (schoolYearId to existing.copy(manualOverrides = existing.manualOverrides + (fingerprint to slot)))
  }

  suspend fun deleteOverride(schoolYearId: String, fingerprint: String) = change { templates ->
    val existing = templates[schoolYearId] ?: return@change templates
    templates + (schoolYearId to existing.copy(manualOverrides = existing.manualOverrides - fingerprint))
  }

  suspend fun readAllTemplates(): Map<String, TimetableTemplate> = dataStore.data.first().templates()

  /** Svuotare e' l'uscita dello studente: se ne va anche la copia del file rovinato, che era sua. */
  suspend fun writeAllTemplates(templates: Map<String, TimetableTemplate>) {
    // Prima la copia: a telefono pieno cancellarla riesce, scrivere no.
    val removed = runCatching { if (templates.isEmpty()) damagedCopy()?.let { Files.deleteIfExists(it.toPath()) } }
    try {
      change { templates }
    } finally {
      // La prima edit può aver appena creato la copia durante il recupero del file.
      if (templates.isEmpty()) damagedCopy()?.let { Files.deleteIfExists(it.toPath()) }
    }
    removed.getOrThrow()
  }
}

@Module
@InstallIn(SingletonComponent::class)
object StoresModule {
  @Provides
  @Singleton
  fun provideSettingsStore(@ApplicationContext context: Context): SettingsStore = SettingsStore(context)

  @Provides
  @Singleton
  fun provideSchoolYearStore(@ApplicationContext context: Context): SchoolYearStore = SchoolYearStore(context)

  @Provides
  @Singleton
  fun provideSessionStore(@ApplicationContext context: Context): SessionStore = SessionStore(context)

  @Provides
  @Singleton
  fun provideTimetableTemplateStore(@ApplicationContext context: Context): TimetableTemplateStore =
    TimetableTemplateStore(context)

  @Provides
  @Singleton
  fun provideSessionStorage(sessionStore: SessionStore): SessionStorage = sessionStore

  @Provides
  @Singleton
  fun provideViewPreferencesStore(@ApplicationContext context: Context): ViewPreferencesStore =
    ViewPreferencesStore(context)

  @Provides
  fun provideViewPreferences(store: ViewPreferencesStore): ViewPreferencesRepository = store

}
