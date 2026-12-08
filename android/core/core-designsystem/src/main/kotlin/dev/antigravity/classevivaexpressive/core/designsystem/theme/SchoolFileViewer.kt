package dev.antigravity.classevivaexpressive.core.designsystem.theme

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.saveable.Saver

/**
 * Richiesta di apertura di un file locale/privato (`content://` o `file://`) nel visore in-app
 * (Fluid Engine 4.0 R35 `FluidFileViewer` in modalita' foglio + «Chiedi ad Aria» F9.17).
 *
 * Vive in `core-designsystem` per mantenere i moduli feature disaccoppiati da `:engine-viewer*`.
 */
@Immutable
data class SchoolViewerFile(
  val uri: Uri,
  val name: String,
  val mimeType: String? = null,
  val sizeBytes: Long? = null,
  val identity: String? = null,
  val revision: String? = null,
)

@Immutable
data class SchoolViewerRequest(
  val files: List<SchoolViewerFile>,
  val initialIndex: Int = 0,
) {
  init {
    require(files.isNotEmpty()) { "SchoolViewerRequest richiede almeno un file" }
  }

  val coercedInitialIndex: Int get() = initialIndex.coerceIn(0, files.lastIndex)
}

fun interface SchoolFileViewerOpener {
  fun open(files: List<SchoolViewerFile>, initialIndex: Int)

  fun open(file: SchoolViewerFile) = open(listOf(file), 0)
}

val LocalSchoolFileViewer = compositionLocalOf<SchoolFileViewerOpener?> { null }

/**
 * Saver compatibile con `rememberSaveable` per conservare il visore aperto attraverso ricreazioni
 * dell'Activity (rotazione, cambio tema, morte processo — F8.27b / F8.29).
 */
val SchoolViewerRequestSaver: Saver<SchoolViewerRequest?, Any> = Saver(
  save = { request ->
    if (request == null) {
      false
    } else {
      val serializedFiles = ArrayList<ArrayList<Any?>>(request.files.size)
      request.files.forEach { file ->
        serializedFiles.add(
          arrayListOf(
            file.uri.toString(),
            file.name,
            file.mimeType,
            file.sizeBytes,
            file.identity,
            file.revision,
          ),
        )
      }
      arrayListOf<Any>(request.coercedInitialIndex, serializedFiles)
    }
  },
  restore = { saved ->
    val list = saved as? List<*> ?: return@Saver null
    if (list.size < 2) return@Saver null
    val initialIndex = (list[0] as? Int) ?: 0
    val rawFiles = list[1] as? List<*> ?: return@Saver null
    val restored = rawFiles.mapNotNull { entry ->
      val fields = entry as? List<*> ?: return@mapNotNull null
      val uriText = fields.getOrNull(0) as? String ?: return@mapNotNull null
      val name = fields.getOrNull(1) as? String ?: return@mapNotNull null
      val uri = runCatching { Uri.parse(uriText) }.getOrNull() ?: return@mapNotNull null
      SchoolViewerFile(
        uri = uri,
        name = name,
        mimeType = fields.getOrNull(2) as? String,
        sizeBytes = fields.getOrNull(3) as? Long,
        identity = fields.getOrNull(4) as? String,
        revision = fields.getOrNull(5) as? String,
      )
    }
    if (restored.isEmpty()) null else SchoolViewerRequest(restored, initialIndex.coerceIn(0, restored.lastIndex))
  },
)
