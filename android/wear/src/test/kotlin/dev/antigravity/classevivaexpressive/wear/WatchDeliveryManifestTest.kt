package dev.antigravity.classevivaexpressive.wear

import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearDelivery
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearVersions
import dev.antigravity.classevivaexpressive.wear.delivery.WatchDeliveryPaths
import dev.antigravity.classevivaexpressive.wear.delivery.watch.WatchInstallConfirmationActivity
import dev.antigravity.classevivaexpressive.wear.delivery.watch.WatchInstallResultReceiver
import dev.antigravity.classevivaexpressive.wear.delivery.watch.WatchInstallerHost
import dev.antigravity.classevivaexpressive.wear.delivery.watch.WatchPackageReplacedReceiver
import dev.antigravity.classevivaexpressive.wear.delivery.watch.WatchUpdateActionReceiver
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.w3c.dom.Element

/**
 * Il manifest dell'orologio dice al telefono le stesse cose che il telefono cerca: il segno dell'APK (senza, la verifica
 * rifiuta ogni aggiornamento), la capability, l'Application che tiene l'installatore e i componenti dell'installazione.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WatchDeliveryManifestTest {
  private val context = ApplicationProvider.getApplicationContext<android.app.Application>()

  @Test
  fun `l'APK dell'orologio porta il suo segno`() {
    @Suppress("DEPRECATION")
    val info = context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
    assertTrue(info.metaData.getBoolean(SchoolWearDelivery.WatchApkMarker, false))
  }

  @Test
  fun `il manifest unito rispetta il contratto Pampa Store v1 e mantiene la consegna attuale`() {
    @Suppress("DEPRECATION")
    val info = context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
    assertTrue(info.metaData.getBoolean("com.pampa.store.WEAR_APK"))
    assertTrue(info.metaData.getBoolean(SchoolWearDelivery.WatchApkMarker))
    assertEquals(33, info.minSdkVersion)
    assertEquals(36, info.targetSdkVersion)
    @Suppress("DEPRECATION")
    val permissions = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
    assertTrue(android.Manifest.permission.REQUEST_INSTALL_PACKAGES in permissions.requestedPermissions.orEmpty())
  }

  @Test
  fun `la capability e' quella che il telefono cerca`() {
    val id = context.resources.getIdentifier("android_wear_capabilities", "array", context.packageName)
    val capabilities = context.resources.getStringArray(id).toList()
    assertEquals(listOf(SchoolWearDelivery.Capability), capabilities)
  }

  @Test
  fun `l'Application tiene l'installatore`() {
    assertTrue(context is WatchInstallerHost)
    assertTrue(context is ClassevivaWearApp)
  }

  @Test
  fun `i componenti dell'installazione ci sono e non sono esportati`() {
    val pm = context.packageManager
    listOf(WatchInstallResultReceiver::class.java, WatchUpdateActionReceiver::class.java, WatchPackageReplacedReceiver::class.java)
      .forEach { receiver ->
        @Suppress("DEPRECATION")
        val info = pm.getReceiverInfo(ComponentName(context, receiver), 0)
        assertFalse("${receiver.simpleName} non va esportato", info.exported)
      }
    @Suppress("DEPRECATION")
    val activity = pm.getActivityInfo(ComponentName(context, WatchInstallConfirmationActivity::class.java), 0)
    assertFalse(activity.exported)
  }

  @Test
  fun `i filtri del servizio portano messaggi e canale sotto il prefisso della consegna`() {
    val filters = ManifestFilters.of(File("src/main/AndroidManifest.xml"), service = ".WatchWearListenerService")
    val delivery = filters.filter { it.pathPrefixes.contains(SchoolWearDelivery.PathPrefix) }
    assertTrue("nessun filtro per ${SchoolWearDelivery.PathPrefix}: $filters", delivery.isNotEmpty())
    val actions = delivery.flatMap { it.actions }.toSet()
    assertTrue(actions.contains("com.google.android.gms.wearable.MESSAGE_RECEIVED"))
    assertTrue(actions.contains("com.google.android.gms.wearable.CHANNEL_EVENT"))
    // E tutti gli indirizzi della consegna ci cadono dentro.
    assertTrue(WatchDeliveryPaths.under(SchoolWearDelivery.PathPrefix).all.all { it.startsWith(SchoolWearDelivery.PathPrefix + "/") })
  }

  @Test
  fun `il versionCode dell'orologio e' quello del telefono piu' 50`() {
    assertTrue(BuildConfig.VERSION_CODE.toString(), SchoolWearVersions.isWatchVersionCode(BuildConfig.VERSION_CODE.toLong()))
    assertEquals(SchoolWearVersions.watchCodeFor(requireNotNull(System.getProperty("phone.versionCode")).toLong()), BuildConfig.VERSION_CODE.toLong())
    assertEquals(System.getProperty("phone.versionName"), BuildConfig.VERSION_NAME)
  }
}

/** I filtri di un servizio del manifest, letti dal file vero. */
internal data class ManifestFilter(val actions: List<String>, val pathPrefixes: List<String>)

internal object ManifestFilters {
  private const val Android = "http://schemas.android.com/apk/res/android"

  fun of(manifest: File, service: String): List<ManifestFilter> {
    val document = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(manifest)
    val services = document.getElementsByTagName("service")
    val result = mutableListOf<ManifestFilter>()
    for (i in 0 until services.length) {
      val element = services.item(i) as Element
      if (element.getAttributeNS(Android, "name") != service) continue
      val filters = element.getElementsByTagName("intent-filter")
      for (j in 0 until filters.length) {
        val filter = filters.item(j) as Element
        result += ManifestFilter(
          actions = filter.children("action").map { it.getAttributeNS(Android, "name") },
          pathPrefixes = filter.children("data").map { it.getAttributeNS(Android, "pathPrefix") },
        )
      }
    }
    return result
  }

  private fun Element.children(tag: String): List<Element> {
    val nodes = getElementsByTagName(tag)
    return (0 until nodes.length).map { nodes.item(it) as Element }
  }
}
