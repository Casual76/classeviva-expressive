package dev.antigravity.classevivaexpressive

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.components.SingletonComponent
import dev.antigravity.classevivaexpressive.core.assistant.pampai.LegacyByokCleaner
import dev.antigravity.classevivaexpressive.core.data.notifications.FluidNotifyQuarantineScope
import dev.antigravity.classevivaexpressive.core.data.notifications.disabledChannelIdsFor
import dev.antigravity.classevivaexpressive.core.data.notifications.installSchoolNotifications
import dev.antigravity.classevivaexpressive.core.data.sync.UserLocalSyncController
import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import dev.antigravity.classevivaexpressive.core.datastore.SettingsStore
import dev.antigravity.classevivaexpressive.feature.widgets.WidgetAppearanceWatcher
import dev.antigravity.classevivaexpressive.wear.SchoolWearPublisher
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchDeliveryPhone
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchDeliveryPhoneHost
import dev.antigravity.fluidengine.account.AccountState
import dev.antigravity.fluidengine.account.PampaAccount
import dev.antigravity.fluidengine.diagnostics.FluidReportSections
import dev.antigravity.fluidengine.security.FluidAppLock
import dev.antigravity.fluidengine.sync.FluidSync
import dev.antigravity.fluidengine.sync.FluidSyncHost
import dev.antigravity.fluidengine.vault.FluidVault
import dev.antigravity.fluidengine.vault.VaultLabels
import dev.antigravity.fluidengine.viewer.FluidViewerCopyStrings
import dev.antigravity.fluidengine.viewer.FluidViewerErrorStrings
import dev.antigravity.fluidengine.viewer.FluidViewerRegistry
import dev.antigravity.fluidengine.viewer.data.FluidDataFamily
import dev.antigravity.fluidengine.viewer.data.FluidDataSettings
import dev.antigravity.fluidengine.viewer.data.FluidDataStrings
import dev.antigravity.fluidengine.viewer.office.FluidOfficeStrings
import dev.antigravity.fluidengine.viewer.pdf.FluidPdfIsolation
import dev.antigravity.fluidengine.viewer.pdf.FluidPdfStrings
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * Entry point risolto pigramente **solo** nel processo principale:
 * `@HiltAndroidApp` inietta i campi `@Inject` dentro `super.onCreate()`, cioe' PRIMA che
 * `FluidPdfIsolation.isIsolatedProcess()` possa fermare l'avvio nel processo isolato `:fluid_pdf`
 * (`android:isolatedProcess="true"`). Tenendo zero campi `@Inject` su [ClassevivaExpressiveApp],
 * `super.onCreate()` non istanzia DataStore, Room ne' EncryptedSharedPreferences nel processo PDF.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AppStartupEntryPoint {
  fun workerFactory(): HiltWorkerFactory
  fun widgetAppearanceWatcher(): WidgetAppearanceWatcher
  fun sessionStore(): SessionStore
  fun settingsStore(): SettingsStore
  fun userLocalSyncController(): UserLocalSyncController
  fun schoolWearPublisher(): SchoolWearPublisher
  fun watchDeliveryPhone(): WatchDeliveryPhone
}

@HiltAndroidApp
open class ClassevivaExpressiveApp : Application(), Configuration.Provider, FluidSyncHost, WatchDeliveryPhoneHost {

  /** Creato solo nel processo principale (mai nel processo isolato PDFium). */
  private val applicationScope by lazy {
    CoroutineScope(SupervisorJob() + Dispatchers.Default)
  }

  private val startupEntryPoint: AppStartupEntryPoint by lazy {
    EntryPointAccessors.fromApplication(this, AppStartupEntryPoint::class.java)
  }

  /**
   * Blocco biometrico / PIN opzionale dell'app (`:engine-security` F8.23).
   * Inizializzato pigramente solo nel processo principale (mai in `:fluid_pdf`),
   * con `lockVaultOnLock = true` per chiudere la cache in RAM di `FluidVault` in background.
   */
  val appLock: FluidAppLock by lazy {
    FluidAppLock(
      context = this,
      vault = FluidVault.get(this, labels = VaultLabels()),
      lockVaultOnLock = true,
    )
  }

  override val fluidSync: FluidSync
    get() = startupEntryPoint.userLocalSyncController().fluidSync

  /** La consegna dell'app orologio: il lavoro d'invio e il «Riprova» della notifica la chiedono qui. */
  override val watchDeliveryPhone: WatchDeliveryPhone?
    get() = if (BuildConfig.WATCH_BRIDGE) startupEntryPoint.watchDeliveryPhone() else null

  /**
   * Attivo solo sul thread corrente durante l'installazione in quarantena di `FluidNotify` quando
   * il purge su disco fallisce al cold start: devia solo il costruttore di `FluidNotifyStore` su
   * una cartella inesistente senza toccare `noBackupFilesDir` di altri thread o sottosistemi.
   */
  private val quarantineNotifyNoBackupDir = ThreadLocal<Boolean>()

  private val notifyQuarantineScope = object : FluidNotifyQuarantineScope {
    override fun <T> runWithQuarantinedNoBackupDir(block: () -> T): T {
      quarantineNotifyNoBackupDir.set(true)
      return try {
        block()
      } finally {
        quarantineNotifyNoBackupDir.remove()
      }
    }
  }

  override fun getNoBackupFilesDir(): File {
    if (quarantineNotifyNoBackupDir.get() == true) {
      val base = runCatching { super.getNoBackupFilesDir() }.getOrNull()
      return if (base != null) {
        File(base, ".fluid-notify-quarantine-empty")
      } else {
        File("/nonexistent/.fluid-notify-quarantine-empty")
      }
    }
    return super.getNoBackupFilesDir()
  }

  internal open fun isIsolatedProcess(): Boolean = FluidPdfIsolation.isIsolatedProcess()

  override fun onCreate() {
    super.onCreate()
    // Obbligatorio con `:engine-viewer-pdf` (F8.31): `FluidPdfService` gira in `isolatedProcess`,
    // dove file, DataStore, Room e rete sono vietati dal sistema.
    initializeMainProcessIfNeeded()
  }

  internal fun initializeMainProcessIfNeeded(
    onMainProcessStart: () -> Unit = ::startMainProcessServices,
  ): Boolean {
    if (isIsolatedProcess()) return false
    onMainProcessStart()
    return true
  }

  private fun startMainProcessServices() {
    configureItalianViewerDefaults()
    // Registra ActivityLifecycleCallbacks di FluidAppLock prima della prima Activity.
    appLock
    val authSnapshot = startupEntryPoint.sessionStore().captureAuthSnapshot()
    val signedOutOnDisk = authSnapshot.snapshot == null && !authSnapshot.storageUnavailable
    val disabledChannels = runCatching {
      runBlocking {
        disabledChannelIdsFor(startupEntryPoint.settingsStore().readSettings().notificationPreferences)
      }
    }.getOrDefault(emptySet())
    installSchoolNotifications(
      context = this,
      launchActivity = MainActivity::class.java,
      signedOutOnDisk = signedOutOnDisk,
      disabledChannels = disabledChannels,
      quarantineScope = notifyQuarantineScope,
    )
    startupEntryPoint.widgetAppearanceWatcher().start(applicationScope)
    if (BuildConfig.WATCH_BRIDGE) {
      // Ponte Wear OS: pubblica lezione, media, scadenze e bacheca per Tile e complicazioni; ritira
      // tutto all'uscita. Senza Play services o senza orologio non fa niente (errori assorbiti).
      applicationScope.launch(Dispatchers.IO) { startupEntryPoint.schoolWearPublisher().start(applicationScope) }
      // Segue un download dell'orologio finito ad app chiusa e chiede all'orologio la sua versione.
      startupEntryPoint.watchDeliveryPhone().start()
    }
    registerFeedbackDiagnosticsSection()
    // Integrazione Pampa Account (`:engine-account` + `:engine-sync`):
    // - su uscita remota dall'Account Pampa ripulisce il registro locale di sync senza toccare Classeviva;
    // - pianifica il lavoro periodico di sync quando sia l'Account Pampa sia Classeviva sono connessi
    //   (ripristinando il lavoro anche dopo logout + nuovo accesso Classeviva sullo stesso Account Pampa).
    applicationScope.launch {
      runCatching {
        PampaAccount.onWiped(this@ClassevivaExpressiveApp) {
          startupEntryPoint.userLocalSyncController().wipeLocalSyncJournal()
        }
        combine(
          PampaAccount.state(this@ClassevivaExpressiveApp),
          startupEntryPoint.sessionStore().session.map { it?.studentId?.isNotBlank() == true }.distinctUntilChanged(),
        ) { accountState, classevivaSignedIn ->
          accountState to classevivaSignedIn
        }.distinctUntilChanged().collect { (accountState, classevivaSignedIn) ->
          startupEntryPoint.userLocalSyncController().syncPeriodicWorkPolicy(
            accountState = accountState,
            classevivaSignedIn = classevivaSignedIn,
          )
        }
      }
    }
    // Pulizia idempotente delle vecchie credenziali BYOK su upgrade (preserva Room per assist_import).
    applicationScope.launch { LegacyByokCleaner.clean(this@ClassevivaExpressiveApp) }
  }

  private fun registerFeedbackDiagnosticsSection() {
    FluidReportSections.add(
      key = "classeviva",
      title = "ClasseViva diagnostics",
      titleItalian = "Diagnostica ClasseViva",
    ) {
      // Esclusivamente metadati tecnici e stati enum — MAI nomi, codici studente, credenziali o token.
      val sessionStore = startupEntryPoint.sessionStore()
      val settings = runCatching { startupEntryPoint.settingsStore().readSettings() }.getOrNull()
      val authState = sessionStore.authenticationState.value
      val session = sessionStore.session.value
      val pampaState = runCatching { PampaAccount.state(this@ClassevivaExpressiveApp).value }.getOrNull()
      val userSyncState = runCatching { startupEntryPoint.userLocalSyncController().uiState.value }.getOrNull()
      val lockSettings = runCatching { appLock.settings.value }.getOrNull()
      buildString {
        appendLine("version=${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}, ${BuildConfig.BUILD_TYPE})")
        appendLine("session_present=${session != null}")
        appendLine("auth_method=${session?.authMethod?.name ?: "NONE"}")
        appendLine("rest_state=${authState.rest.name}")
        appendLine("portal_state=${authState.portal.name}")
        if (settings != null) {
          appendLine("theme=${settings.themeMode.name} accent=${settings.accentMode.name} amoled=${settings.amoledEnabled}")
          appendLine("notifications_enabled=${settings.notificationsEnabled} periodic_sync=${settings.periodicSyncEnabled}")
          appendLine("local_appearance_overrides=${settings.localAppearanceOverrides.size}")
        }
        appendLine(
          "pampa_account=" + when (pampaState) {
            is AccountState.SignedIn -> "SignedIn"
            AccountState.SignedOut -> "SignedOut"
            is AccountState.StoreTooOld -> "StoreTooOld"
            AccountState.NoStore -> "NoStore"
            null -> "Unknown"
          },
        )
        if (userSyncState != null) {
          appendLine(
            "user_sync_state=${userSyncState.status.state.name} pending=${userSyncState.pendingCount} conflicts=${userSyncState.conflicts.size}",
          )
        }
        if (lockSettings != null) {
          appendLine("app_lock_enabled=${lockSettings.enabled} app_lock_pin=${lockSettings.hasPin}")
        }
      }.trimEnd()
    }
  }

  private fun configureItalianViewerDefaults() {
    FluidPdfStrings.current = FluidPdfStrings()
    FluidOfficeStrings.current = FluidOfficeStrings()
    FluidViewerErrorStrings.current = FluidViewerErrorStrings()
    FluidViewerCopyStrings.current = FluidViewerCopyStrings()
    FluidViewerRegistry.install(
      FluidDataFamily(
        FluidDataSettings(
          strings = FluidDataStrings(),
          locale = Locale.ITALY,
        ),
      ),
    )
  }

  override val workManagerConfiguration: Configuration
    get() = Configuration.Builder()
      .setWorkerFactory(startupEntryPoint.workerFactory())
      .build()
}
