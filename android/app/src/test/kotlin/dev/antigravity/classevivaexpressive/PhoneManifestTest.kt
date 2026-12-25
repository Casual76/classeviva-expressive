package dev.antigravity.classevivaexpressive

import android.content.pm.PackageManager
import android.os.Bundle
import dev.antigravity.classevivaexpressive.wear.NoWatchTransport
import dev.antigravity.classevivaexpressive.wear.SchoolWearModule
import dev.antigravity.classevivaexpressive.wear.watchapp.WatchAppDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Il manifest del telefono come esce dall'unione con quelli delle librerie: quello che si legge nel sorgente non basta,
 * perche' una libreria puo' aggiungere un permesso senza che nessuno lo abbia chiesto.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PhoneManifestTest {
  private val app = RuntimeEnvironment.getApplication()
  private val info = app.packageManager.getPackageInfo(
    app.packageName,
    PackageManager.GET_PERMISSIONS or PackageManager.GET_META_DATA or PackageManager.GET_CONFIGURATIONS,
  )

  @Test fun noLibraryBringsPhoneOrStoragePermissions() {
    val requested = info.requestedPermissions.orEmpty().toSet()
    assertTrue("il manifest unito non si legge", "android.permission.INTERNET" in requested)
    val unwanted = setOf(
      "android.permission.READ_PHONE_STATE",
      "android.permission.READ_EXTERNAL_STORAGE",
      "android.permission.WRITE_EXTERNAL_STORAGE",
    )
    assertEquals(emptySet<String>(), requested intersect unwanted)
  }

  /** Queste prove girano sulla copia di prova: accanto all'app vera si deve riconoscere dal nome. */
  @Test fun theTestCopyHasItsOwnName() {
    assertEquals("Classeviva Expressive prova", app.applicationInfo.loadLabel(app.packageManager).toString())
  }

  /** Finche' l'app per l'orologio non esce il telefono non la cerca, non l'ascolta e non la nomina: Play services non c'e'. */
  @Test fun withTheWatchBridgeOffNothingAsksForPlayServices() {
    assumeFalse(BuildConfig.WATCH_BRIDGE)
    val services = app.packageManager.getPackageInfo(app.packageName, PackageManager.GET_SERVICES).services.orEmpty().map { it.name }
    assertTrue("il manifest unito non si legge", services.isNotEmpty())
    assertEquals(emptyList<String>(), services.filter { "wear" in it.lowercase() || "gms" in it })
    assertTrue(SchoolWearModule.provideWearStatusTransport(app) === NoWatchTransport)
    assertFalse(WatchAppDestination.Available)
  }

  /** Pampa Store rifiuta un APK del telefono che porta uno dei segni dell'orologio, anche messo a `false`. */
  @Test fun thePhoneNeverLooksLikeTheWatchApp() {
    val marks = setOf("com.pampa.store.WEAR_APK", "com.google.android.wearable.standalone")
    val metaData = info.applicationInfo?.metaData ?: Bundle.EMPTY
    assertEquals(emptySet<String>(), metaData.keySet() intersect marks)
    assertTrue(info.reqFeatures.orEmpty().none { it.name == "android.hardware.type.watch" })
  }
}
