package dev.antigravity.classevivaexpressive.wear

import android.app.Application
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearDelivery
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearVersions
import dev.antigravity.classevivaexpressive.wear.delivery.EngineHttpManifestFetcher
import dev.antigravity.classevivaexpressive.wear.delivery.WatchDeliveryPaths
import dev.antigravity.classevivaexpressive.wear.delivery.WatchManifestSource
import dev.antigravity.classevivaexpressive.wear.delivery.watch.WatchInstallerConfig
import dev.antigravity.classevivaexpressive.wear.delivery.watch.WatchInstallerHost
import dev.antigravity.classevivaexpressive.wear.delivery.watch.WatchSelfInstaller
import dev.antigravity.classevivaexpressive.wear.delivery.watch.WatchSelfUpdateWorker
import dev.antigravity.fluidengine.net.EngineHttp

/**
 * L'Application dell'orologio: tiene l'installatore degli aggiornamenti (`:wear-delivery`), che il servizio del Data
 * Layer, i ricevitori di PackageInstaller e il lavoro dell'aggiornamento da solo chiedono qui.
 *
 * Le parti di Classeviva sono solo i nomi: il prefisso dei messaggi, il segno dell'APK dell'orologio e il manifest.
 */
class ClassevivaWearApp : Application(), WatchInstallerHost {

  override val watchInstaller: WatchSelfInstaller by lazy {
    WatchSelfInstaller(
      context = this,
      config = WatchInstallerConfig(
        paths = WatchDeliveryPaths.under(SchoolWearDelivery.PathPrefix),
        markerKey = SchoolWearDelivery.WatchApkMarker,
        manifest = WatchManifestSource(
          fetcher = EngineHttpManifestFetcher(EngineHttp(userAgent = UserAgent)),
          url = SchoolWearDelivery.ManifestUrl,
          expectedPackage = packageName,
          isWatchBuild = SchoolWearVersions::isWatchVersionCode,
        ),
        userAgent = UserAgent,
      ),
      notifier = WatchUpdateNotifications,
    )
  }

  override fun onCreate() {
    super.onCreate()
    // Il telefono assente da una settimana: l'orologio guarda da solo, in carica e sul Wi-Fi (il lavoro decide).
    WatchSelfUpdateWorker.schedule(this)
  }

  private companion object {
    const val UserAgent = "ClassevivaExpressiveWear"
  }
}
