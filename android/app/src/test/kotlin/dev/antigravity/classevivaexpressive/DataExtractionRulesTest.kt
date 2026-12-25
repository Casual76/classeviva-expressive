package dev.antigravity.classevivaexpressive

import android.content.res.XmlResourceParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

/**
 * Ne' la copia nel cloud ne' il passaggio diretto a un telefono nuovo portano via i dati scolastici: si legge dal
 * manifest unito e dalle regole compilate.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DataExtractionRulesTest {
  private val app = RuntimeEnvironment.getApplication()

  @Test fun nothingLeavesTheDeviceByCloudBackupOrDeviceTransfer() {
    val (allowBackup, rules) = app.assets.openXmlResourceParser("AndroidManifest.xml").use { manifest ->
      while (manifest.next() != XmlPullParser.START_TAG || manifest.name != "application") Unit
      manifest.getAttributeBooleanValue(Android, "allowBackup", true) to
        manifest.getAttributeResourceValue(Android, "dataExtractionRules", 0)
    }
    assertFalse(allowBackup)
    assertNotEquals("da Android 12 allowBackup non ferma il passaggio a un altro dispositivo", 0, rules)
    val everything = setOf(
      "root", "file", "database", "sharedpref", "external",
      "device_root", "device_file", "device_database", "device_sharedpref",
    )
    assertEquals(
      mapOf("cloud-backup" to everything, "device-transfer" to everything),
      app.resources.getXml(rules).use(::excluded),
    )
  }

  /** I domini esclusi per intero, sezione per sezione. Un <include> riaprirebbe la porta: non ce ne devono essere. */
  private fun excluded(rules: XmlResourceParser): Map<String, Set<String>> {
    val sections = mutableMapOf<String, MutableSet<String>>()
    var section = ""
    while (rules.next() != XmlPullParser.END_DOCUMENT) {
      if (rules.eventType != XmlPullParser.START_TAG) continue
      when (rules.name) {
        "data-extraction-rules" -> Unit
        "cloud-backup", "device-transfer" -> { section = rules.name; sections[section] = mutableSetOf() }
        "exclude" -> if (rules.getAttributeValue(null, "path") == null) {
          sections.getValue(section) += rules.getAttributeValue(null, "domain")
        }
        else -> throw AssertionError("regola inattesa: ${rules.name}")
      }
    }
    return sections
  }

  private companion object {
    const val Android = "http://schemas.android.com/apk/res/android"
  }
}
