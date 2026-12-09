package dev.antigravity.classevivaexpressive.wear.watchapp

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.antigravity.classevivaexpressive.core.data.update.ClassevivaUpdateChannel
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearDelivery
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearVersions
import dev.antigravity.classevivaexpressive.wear.delivery.EngineHttpManifestFetcher
import dev.antigravity.classevivaexpressive.wear.delivery.WatchChannel
import dev.antigravity.classevivaexpressive.wear.delivery.WatchDeliveryPaths
import dev.antigravity.classevivaexpressive.wear.delivery.WatchManifestSource
import dev.antigravity.classevivaexpressive.wear.delivery.adb.WatchAdbConfig
import dev.antigravity.classevivaexpressive.wear.delivery.adb.WatchAdbInstaller
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchDeliveryPhone
import dev.antigravity.classevivaexpressive.wear.delivery.phone.WatchDeliveryPhoneConfig
import dev.antigravity.fluidengine.foundation.UpdateChannel
import dev.antigravity.fluidengine.net.EngineHttp
import javax.inject.Singleton

/**
 * La consegna dell'app orologio, lato Classeviva: i moduli `:wear-delivery*` sono generici, qui si dicono i nomi
 * (indirizzi del Data Layer, capability, manifest, segno dell'APK, attivita' dell'orologio) e il canale.
 */
@Module
@InstallIn(SingletonComponent::class)
object WatchAppModule {
  private const val UserAgent = "ClassevivaExpressiveWatchDelivery"

  @Provides
  @Singleton
  fun provideWatchDeliveryPhone(@ApplicationContext context: Context): WatchDeliveryPhone = WatchDeliveryPhone(
    context = context,
    config = WatchDeliveryPhoneConfig(
      paths = WatchDeliveryPaths.under(SchoolWearDelivery.PathPrefix),
      capability = SchoolWearDelivery.Capability,
      manifest = WatchManifestSource(
        fetcher = EngineHttpManifestFetcher(EngineHttp(userAgent = UserAgent)),
        url = SchoolWearDelivery.ManifestUrl,
        expectedPackage = context.packageName,
        isWatchBuild = SchoolWearVersions::isWatchVersionCode,
      ),
      markerKey = SchoolWearDelivery.WatchApkMarker,
      // Lo stesso canale degli aggiornamenti del telefono.
      channel = { watchChannelOf(ClassevivaUpdateChannel.current) },
      downloadTitle = { release -> "Classeviva per l'orologio ${release.versionName}" },
      userAgent = UserAgent,
    ),
    notifier = PhoneWatchNotifications,
  )

  @Provides
  @Singleton
  fun provideWatchAdbConfig(@ApplicationContext context: Context): WatchAdbConfig = WatchAdbConfig(
    packageName = context.packageName,
    launchActivity = SchoolWearDelivery.WatchActivity,
    hostName = "Classeviva Expressive",
  )

  /**
   * La prima installazione vive nell'app e non nella pagina: chiudendo «Orologio» a meta' l'installazione continua, e
   * tornando la si ritrova dov'era.
   */
  @Provides
  @Singleton
  fun provideWatchAdbInstaller(
    @ApplicationContext context: Context,
    config: WatchAdbConfig,
    delivery: WatchDeliveryPhone,
  ): WatchAdbInstaller = WatchAdbInstaller(context, config) { onProgress -> delivery.firstInstallApk(onProgress) }

  internal fun watchChannelOf(channel: UpdateChannel): WatchChannel =
    if (channel == UpdateChannel.BETA) WatchChannel.Beta else WatchChannel.Stable
}
