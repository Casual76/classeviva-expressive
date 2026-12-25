package dev.antigravity.classevivaexpressive.wear.watchapp

import dev.antigravity.classevivaexpressive.BuildConfig
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearDelivery
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearVersions
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** Col ponte acceso il telefono riceve davvero i messaggi della consegna; il suo versionCode sta nello schema. */
class WatchDeliveryAppWiringTest {
  private val android = "http://schemas.android.com/apk/res/android"

  @Test
  fun `il servizio del Data Layer riceve i messaggi sotto il prefisso della consegna`() {
    val document = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder()
      .parse(File("src/orologio/AndroidManifest.xml"))
    val services = document.getElementsByTagName("service")
    val prefixes = mutableListOf<Pair<String, String>>()
    for (i in 0 until services.length) {
      val service = services.item(i) as Element
      if (service.getAttributeNS(android, "name") != "dev.antigravity.classevivaexpressive.wear.SchoolWearListenerService") continue
      val filters = service.getElementsByTagName("intent-filter")
      for (j in 0 until filters.length) {
        val filter = filters.item(j) as Element
        val actions = filter.getElementsByTagName("action")
        val data = filter.getElementsByTagName("data")
        for (a in 0 until actions.length) {
          for (d in 0 until data.length) {
            prefixes += (actions.item(a) as Element).getAttributeNS(android, "name") to
              (data.item(d) as Element).getAttributeNS(android, "pathPrefix")
          }
        }
      }
    }
    assertTrue(prefixes.toString(), ("com.google.android.gms.wearable.MESSAGE_RECEIVED" to SchoolWearDelivery.PathPrefix) in prefixes)
  }

  @Test
  fun `il versionCode del telefono sta fra 01 e 49`() {
    assertTrue(BuildConfig.VERSION_CODE.toString(), SchoolWearVersions.isPhoneVersionCode(BuildConfig.VERSION_CODE.toLong()))
  }
}
