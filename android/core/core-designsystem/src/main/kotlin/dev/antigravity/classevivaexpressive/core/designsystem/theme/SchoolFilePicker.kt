package dev.antigravity.classevivaexpressive.core.designsystem.theme

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import dev.antigravity.classevivaexpressive.core.domain.model.AttachmentPayload
import java.io.IOException
import java.io.InputStream
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MaxBytes = 5 * 1024 * 1024
class AttachmentTooLargeException : IOException("Il file supera i 5 MB. Scegline uno più piccolo.")

class PickedAttachment(val fileName: String, val mimeType: String?, val bytes: ByteArray) {
  val sizeBytes get() = bytes.size
  init {
    if (bytes.isEmpty()) throw IOException("Il file scelto è vuoto.")
    if (bytes.size > MaxBytes) throw AttachmentTooLargeException()
  }
  fun toPayload() = AttachmentPayload(fileName, mimeType, Base64.getEncoder().encodeToString(bytes))
}

fun readBounded(input: InputStream, limit: Int = MaxBytes): ByteArray {
  val out = java.io.ByteArrayOutputStream()
  val buffer = ByteArray(16 * 1024)
  while (true) {
    val n = input.read(buffer, 0, minOf(buffer.size, limit - out.size() + 1))
    if (n < 0) return out.toByteArray()
    if (n == 0) throw IOException("Non riesco a leggere il file scelto.")
    if (out.size() + n > limit) throw AttachmentTooLargeException()
    out.write(buffer, 0, n)
  }
}

/** Ogni apertura ha una registrazione propria, mantenuta alla rotazione. La lettura parte solo se la scelta è ancora valida. */
@Composable
fun SchoolFilePicker(
  id: String?, types: Array<String>, fallback: String, result: (String, (suspend () -> PickedAttachment)?) -> Unit,
) {
  if (id == null) return
  key(id) {
    val resolver = LocalContext.current.applicationContext.contentResolver
    val allowLeaving = LocalAllowAppLeaving.current
    val launched = rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
      if (uri == null) result(id, null) else result(id) {
        withContext(Dispatchers.IO) {
          val columns = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
          val name = resolver.query(uri, columns, null, null, null)?.use {
            if (!it.moveToFirst()) return@use null
            val size = it.getColumnIndex(OpenableColumns.SIZE)
            if (size >= 0 && !it.isNull(size) && it.getLong(size) > MaxBytes) throw AttachmentTooLargeException()
            it.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { index -> index >= 0 }?.let(it::getString)
          }
          val bytes = resolver.openInputStream(uri)?.use { readBounded(it) } ?: throw IOException("Non riesco a leggere il file scelto.")
          PickedAttachment(name?.takeIf(String::isNotBlank) ?: fallback, resolver.getType(uri), bytes)
        }
      }
    }
    LaunchedEffect(id) {
      if (!launched.value) {
        launched.value = true
        allowLeaving()
        try { launcher.launch(types) } catch (_: RuntimeException) { result(id) { throw IOException("Non riesco ad aprire i file.") } }
      }
    }
  }
}
