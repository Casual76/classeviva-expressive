package dev.antigravity.classevivaexpressive.wear.delivery

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.io.File

/**
 * Android che legge un APK su disco, e l'app che chiede chi e' (versione e firma).
 *
 * [markerKey] e' il nome del meta-data booleano che solo l'app orologio ha nel suo manifest: telefono e orologio hanno
 * lo stesso applicationId e la stessa firma, e senza il segno un APK del telefono passerebbe per quello dell'orologio.
 */
public class AndroidApkInspector(context: Context, private val markerKey: String) : WatchApkIdentity {
  private val appContext = context.applicationContext
  private val packageManager: PackageManager get() = appContext.packageManager

  /** Quello che Android legge di [file], o `null` se non e' un APK che sa leggere. */
  override fun inspect(file: File): ApkFacts? = try {
    @Suppress("DEPRECATION")
    val info = packageManager.getPackageArchiveInfo(file.absolutePath, signatureFlags or PackageManager.GET_META_DATA)
    info?.let { archive ->
      ApkFacts(
        packageName = archive.packageName,
        versionName = archive.versionName,
        versionCode = PackageInfoCompat.getLongVersionCode(archive),
        signerDigests = signers(archive),
        watchBuild = archive.applicationInfo?.metaData?.getBoolean(markerKey, false) == true,
      )
    }
  } catch (_: Exception) {
    null
  }

  /** Le impronte dei certificati di questa app: la firma che ogni APK dell'orologio deve avere. */
  override fun ownSigners(): Set<String> = try {
    @Suppress("DEPRECATION")
    signers(packageManager.getPackageInfo(appContext.packageName, signatureFlags))
  } catch (_: Exception) {
    emptySet()
  }

  /** Il versionCode di questa app com'e' installata. */
  override fun ownVersionCode(): Long = try {
    PackageInfoCompat.getLongVersionCode(packageManager.getPackageInfo(appContext.packageName, 0))
  } catch (_: Exception) {
    0L
  }

  /** Il nome della versione di questa app com'e' installata. */
  override fun ownVersionName(): String = try {
    packageManager.getPackageInfo(appContext.packageName, 0).versionName.orEmpty()
  } catch (_: Exception) {
    ""
  }

  @Suppress("DEPRECATION")
  private val signatureFlags: Int
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

  @Suppress("DEPRECATION")
  private fun signers(info: PackageInfo): Set<String> {
    val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      info.signingInfo?.apkContentsSigners
    } else {
      info.signatures
    }
    return signatures.orEmpty().mapTo(mutableSetOf()) { Sha256.of(it.toByteArray()) }
  }
}
