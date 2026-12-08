package dev.antigravity.classevivaexpressive.feature.dashboard

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAriaOpener
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SchoolFileViewerOpener
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SchoolViewerFile
import dev.antigravity.fluidengine.ui.fluid.FluidAsyncImage
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidContextMenuController
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidImagePhase
import dev.antigravity.fluidengine.ui.fluid.fluidPressable
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.MoreHoriz
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// ─────────────────────────────────────────────────────────────────────────────
// APERTURA DEI FILE DELLA SCUOLA
//
// Un file si apre in un tocco nel visore dell'app: niente pagina intermedia che dice "Apri file",
// niente foglio sopra il foglio. Fuori dall'app si va solo per i link veri (un sito, un video).
// ─────────────────────────────────────────────────────────────────────────────

internal fun Context.openUrl(url: String) {
  if (url.isBlank()) return
  runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

internal fun Context.openResource(
  contentUri: String?,
  externalUrl: String?,
  mimeType: String?,
  fileViewer: SchoolFileViewerOpener? = null,
  fileName: String? = null,
  identity: String? = null,
  onExternalLaunch: () -> Unit = {},
): Boolean {
  if (!contentUri.isNullOrBlank()) {
    val uri = runCatching { Uri.parse(contentUri) }.getOrNull() ?: return false
    if (fileViewer != null) {
      val resolvedMime = mimeType?.takeIf(String::isNotBlank)
        ?: runCatching { contentResolver.getType(uri) }.getOrNull()
      val resolvedName = fileName?.takeIf(String::isNotBlank)
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf(String::isNotBlank)
        ?: "Documento"
      fileViewer.open(
        SchoolViewerFile(
          uri = uri,
          name = resolvedName,
          mimeType = resolvedMime,
          identity = identity,
        ),
      )
      return true
    }
    val intent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, mimeType ?: "application/octet-stream")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    onExternalLaunch()
    return runCatching {
      startActivity(intent)
      true
    }.getOrDefault(false)
  }
  if (!externalUrl.isNullOrBlank()) {
    onExternalLaunch()
    return runCatching {
      startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(externalUrl)))
      true
    }.getOrDefault(false)
  }
  return false
}

/**
 * Un file gia' scaricato (percorso assoluto nella cache privata), aperto nel visore dell'app.
 *
 * Passa dal FileProvider dell'app come fanno le comunicazioni: il visore e le app esterne vedono un
 * `content://`, mai un percorso di file.
 */
internal fun Context.openLocalFile(
  path: String,
  name: String,
  mimeType: String?,
  fileViewer: SchoolFileViewerOpener?,
  identity: String?,
  onExternalLaunch: () -> Unit = {},
): Boolean {
  val file = File(path)
  val uri = runCatching { FileProvider.getUriForFile(this, "$packageName.fileprovider", file) }.getOrNull()
    ?: return false
  val mime = mimeType?.takeIf(String::isNotBlank)
    ?: guessMimeType(name)
    ?: runCatching { contentResolver.getType(uri) }.getOrNull()
  return openResource(
    contentUri = uri.toString(),
    externalUrl = null,
    mimeType = mime,
    fileViewer = fileViewer,
    fileName = name,
    identity = identity,
    onExternalLaunch = onExternalLaunch,
  )
}

internal fun Context.shareText(text: String, title: String, onExternalLaunch: () -> Unit = {}) {
  if (text.isBlank()) return
  val send = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_TEXT, text)
  }
  onExternalLaunch()
  try {
    startActivity(Intent.createChooser(send, title))
  } catch (_: ActivityNotFoundException) {
    // Nessuna app per condividere: non c'e' niente da dire di piu' utile del silenzio.
  }
}

/** Condivide un file gia' in cache (un `content://` dell'app) con le altre app. */
internal fun Context.shareContentUri(contentUri: String, mimeType: String?, title: String, onExternalLaunch: () -> Unit = {}) {
  val uri = runCatching { Uri.parse(contentUri) }.getOrNull() ?: return
  val send = Intent(Intent.ACTION_SEND).apply {
    type = mimeType?.takeIf(String::isNotBlank) ?: "application/octet-stream"
    putExtra(Intent.EXTRA_STREAM, uri)
    putExtra(Intent.EXTRA_SUBJECT, title)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  }
  onExternalLaunch()
  try {
    startActivity(Intent.createChooser(send, title))
  } catch (_: ActivityNotFoundException) {
  }
}

internal fun Context.copyToClipboard(label: String, text: String): Boolean {
  val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
  return runCatching {
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    true
  }.getOrDefault(false)
}

/** Il tipo di un file dal suo nome: basta all'icona e al visore quando il registro non lo dice. */
internal fun guessMimeType(name: String?): String? {
  val ext = name?.substringAfterLast('.', missingDelimiterValue = "")?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
    ?: return null
  return when (ext) {
    "pdf" -> "application/pdf"
    "doc" -> "application/msword"
    "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    "xls" -> "application/vnd.ms-excel"
    "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    "ppt" -> "application/vnd.ms-powerpoint"
    "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    "odt" -> "application/vnd.oasis.opendocument.text"
    "txt" -> "text/plain"
    "csv" -> "text/csv"
    "rtf" -> "application/rtf"
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "gif" -> "image/gif"
    "webp" -> "image/webp"
    "mp3" -> "audio/mpeg"
    "mp4" -> "video/mp4"
    "zip" -> "application/zip"
    else -> null
  }
}

internal fun String.hasFileExtension(): Boolean {
  val ext = substringAfterLast('.', missingDelimiterValue = "")
  return ext.length in 2..5 && ext.all { it.isLetterOrDigit() }
}

/**
 * «€ 23,50» come lo scrive un italiano, non «23.5». Scritto a mano e non con il formato di valuta
 * del sistema, che a seconda della versione mette il simbolo prima o dopo.
 */
internal fun formatEuro(value: Double): String = "€ " + String.format(Locale.ITALY, "%,.2f", value)

// ─────────────────────────────────────────────────────────────────────────────
// PICCOLI COMPONENTI CONDIVISI
// ─────────────────────────────────────────────────────────────────────────────

/** «Chiedi ad Aria»: c'e' solo dove la shell ha installato l'apertura dell'assistente. */
@Composable
internal fun AskAriaButton(modifier: Modifier = Modifier, text: String = "Chiedi ad Aria") {
  val openAria = LocalAriaOpener.current ?: return
  FluidButton(
    text = text,
    onClick = openAria,
    modifier = modifier,
    style = FluidButtonStyle.Tinted,
    fillWidth = true,
    leading = { FluidIcon(FluidIcons.AutoAwesome, contentDescription = null) },
  )
}

/** Il tasto «…» in coda a una piastrella di file: apre il menu della piastrella stessa. */
@Composable
internal fun FileMenuButton(controller: FluidContextMenuController, label: String) {
  Box(
    modifier = Modifier
      .size(44.dp)
      .fluidPressable(onClick = { controller.open() }, role = Role.Button)
      .semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
  ) {
    FluidIcon(FluidIcons.MoreHoriz, contentDescription = null)
  }
}

// ─────────────────────────────────────────────────────────────────────────────
// COPERTINE DEI LIBRI
//
// Il modulo non dipende da Coil: per qualche copertina basta un caricatore minimo, con una cache
// in memoria, dentro il FluidAsyncImage dell'engine (che sa gia' disegnare attesa ed errore).
// ─────────────────────────────────────────────────────────────────────────────

private object CoverCache {
  val bitmaps = object : LruCache<String, ImageBitmap>(8 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
  }
}

private suspend fun loadCover(url: String): ImageBitmap? = withContext(Dispatchers.IO) {
  CoverCache.bitmaps.get(url)?.let { return@withContext it }
  runCatching {
    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
      connectTimeout = 8_000
      readTimeout = 8_000
      instanceFollowRedirects = true
    }
    try {
      connection.inputStream.use { stream ->
        val options = BitmapFactory.Options().apply { inPreferredConfig = android.graphics.Bitmap.Config.RGB_565 }
        BitmapFactory.decodeStream(stream, null, options)?.asImageBitmap()
      }
    } finally {
      connection.disconnect()
    }
  }.getOrNull()?.also { CoverCache.bitmaps.put(url, it) }
}

/**
 * La copertina di un libro, o [fallback] quando non c'e', non arriva o non e' un'immagine.
 * Solo indirizzi https: una copertina non vale una richiesta in chiaro.
 */
@Composable
internal fun RemoteCover(
  url: String?,
  contentDescription: String?,
  modifier: Modifier,
  shape: Shape,
  fallback: @Composable () -> Unit,
) {
  val safeUrl = url?.trim()?.takeIf { it.startsWith("https://", ignoreCase = true) }
  if (safeUrl == null) {
    fallback()
    return
  }
  var phase by remember(safeUrl) {
    mutableStateOf<FluidImagePhase>(
      CoverCache.bitmaps.get(safeUrl)?.let { FluidImagePhase.Success(it) } ?: FluidImagePhase.Loading,
    )
  }
  LaunchedEffect(safeUrl) {
    if (phase is FluidImagePhase.Success) return@LaunchedEffect
    phase = loadCover(safeUrl)?.let { FluidImagePhase.Success(it) } ?: FluidImagePhase.Failure()
  }
  if (phase is FluidImagePhase.Failure) {
    fallback()
  } else {
    FluidAsyncImage(
      phase = phase,
      contentDescription = contentDescription,
      modifier = modifier,
      shape = shape,
    )
  }
}
