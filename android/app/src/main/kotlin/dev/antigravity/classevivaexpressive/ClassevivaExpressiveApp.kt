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
import dev.antigravity.classevivaexpressive.core.datastore.SessionStore
import dev.antigravity.classevivaexpressive.core.datastore.SettingsStore
import dev.antigravity.classevivaexpressive.feature.widgets.WidgetAppearanceWatcher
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
}

@HiltAndroidApp
open class ClassevivaExpressiveApp : Application(), Configuration.Provider {

  /** Creato solo nel processo principale (mai nel processo isolato PDFium). */
  private val applicationScope by lazy {
    CoroutineScope(SupervisorJob() + Dispatchers.Default)
  }

  private val startupEntryPoint: AppStartupEntryPoint by lazy {
    EntryPointAccessors.fromApplication(this, AppStartupEntryPoint::class.java)
  }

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
    // Pulizia idempotente delle vecchie credenziali BYOK su upgrade (preserva Room per assist_import).
    applicationScope.launch { LegacyByokCleaner.clean(this@ClassevivaExpressiveApp) }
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
