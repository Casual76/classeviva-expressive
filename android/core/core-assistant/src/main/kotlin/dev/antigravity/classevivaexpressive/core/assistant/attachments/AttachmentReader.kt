package dev.antigravity.classevivaexpressive.core.assistant.attachments

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import dev.antigravity.fluidengine.ai.provider.ContentPart
import dev.antigravity.fluidengine.ai.provider.ModelCapabilities
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Cio' che di un allegato arriva al modello, nella forma migliore che il modello regge. */
sealed interface AttachmentContent {
  /** Il documento intero, per un modello (o un provider) che legge i PDF. */
  class Document(val part: ContentPart.Document, val pages: Int, val sizeLabel: String) : AttachmentContent

  /** Il testo estratto sul telefono, per allegati testuali o HTML. */
  class Text(val part: ContentPart.Text, val pages: Int, val truncated: Boolean) : AttachmentContent

  /** Le pagine rasterizzate, per un modello che vede. */
  class Images(val parts: List<ContentPart.Image>, val truncated: Boolean) : AttachmentContent

  class Unreadable(val reason: String) : AttachmentContent
}

/**
 * Legge un allegato scaricato e decide come passarlo tramite il bridge a PampAI/Aria:
 * PDF intero se il modello legge i documenti ed e' entro il tetto, altrimenti pagine rasterizzate
 * con `PdfRenderer` di Android (zero `pdfbox-android`), immagini e testi come sono.
 */
@Singleton
class AttachmentReader @Inject constructor() {

  suspend fun read(path: String, name: String, mime: String?, pages: IntRange?, capabilities: ModelCapabilities): AttachmentContent =
    withContext(Dispatchers.IO) {
      val file = File(path)
      if (!file.exists() || !file.isFile || file.length() <= 0L) {
        return@withContext AttachmentContent.Unreadable("file non trovato")
      }
      when (kindOf(name, mime)) {
        Kind.PDF -> readPdf(file, name, pages, capabilities)
        Kind.IMAGE -> if (capabilities.vision) {
          val bytes = readBoundedBytes(file, MAX_DOCUMENT_BYTES)
            ?: return@withContext AttachmentContent.Unreadable("l'immagine supera il limite per l'invio (${sizeLabel(MAX_DOCUMENT_BYTES)})")
          AttachmentContent.Images(listOf(ContentPart.Image(bytes, mimeOf(name, mime))), truncated = false)
        } else {
          AttachmentContent.Unreadable("e' un'immagine e il modello in uso non vede le immagini")
        }
        Kind.TEXT -> {
          val bytes = readBoundedBytes(file, MAX_TEXT_READ_BYTES)
            ?: return@withContext AttachmentContent.Unreadable("il file di testo supera il limite per la lettura")
          val text = String(bytes, Charsets.UTF_8).let { if (mimeOf(name, mime).contains("html")) stripHtml(it) else it }
          AttachmentContent.Text(ContentPart.Text(text.take(MAX_TEXT_CHARS)), pages = 1, truncated = text.length > MAX_TEXT_CHARS)
        }
        Kind.OTHER -> AttachmentContent.Unreadable("formato non supportato (${mimeOf(name, mime)}): si apre solo dall'app")
      }
    }

  private fun readPdf(file: File, name: String, pages: IntRange?, capabilities: ModelCapabilities): AttachmentContent {
    val fileLength = file.length()
    val pageCount = runCatching { countPages(file) }.getOrDefault(0)
    if (capabilities.documents && pages == null && fileLength in 1L..MAX_DOCUMENT_BYTES.toLong()) {
      val bytes = readBoundedBytes(file, MAX_DOCUMENT_BYTES)
      if (bytes != null) {
        return AttachmentContent.Document(ContentPart.Document(bytes, "application/pdf", name), pageCount, sizeLabel(bytes.size))
      }
    }
    if (capabilities.vision) {
      val images = runCatching { renderPages(file, pages) }.getOrDefault(emptyList())
      if (images.isNotEmpty()) {
        return AttachmentContent.Images(images.map { ContentPart.Image(it, "image/jpeg") }, truncated = pageCount > images.size)
      }
    }
    return AttachmentContent.Unreadable(
      if (pageCount > 0 || fileLength > MAX_DOCUMENT_BYTES) {
        "il PDF supera il limite per l'invio diretto e il modello non legge immagini"
      } else {
        "il PDF non si legge"
      },
    )
  }

  private fun countPages(file: File): Int =
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
      PdfRenderer(descriptor).use { it.pageCount }
    }

  fun renderPages(file: File, pages: IntRange?): List<ByteArray> {
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
      PdfRenderer(descriptor).use { renderer ->
        val total = renderer.pageCount
        if (total <= 0) return emptyList()
        val first = ((pages?.first ?: 1) - 1).coerceIn(0, total - 1)
        val last = minOf(total - 1, (pages?.last?.minus(1) ?: (first + MAX_IMAGE_PAGES - 1)), first + MAX_IMAGE_PAGES - 1)
        return (first..last).map { index ->
          renderer.openPage(index).use { page ->
            val (width, height) = boundedRenderSize(page.width, page.height)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
              bitmap.eraseColor(Color.WHITE)
              page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
              ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                out.toByteArray()
              }
            } finally {
              bitmap.recycle()
            }
          }
        }
      }
    }
  }

  private enum class Kind { PDF, IMAGE, TEXT, OTHER }

  private fun kindOf(name: String, mime: String?): Kind {
    val m = mimeOf(name, mime)
    return when {
      m == "application/pdf" -> Kind.PDF
      m.startsWith("image/") -> Kind.IMAGE
      m.startsWith("text/") -> Kind.TEXT
      else -> Kind.OTHER
    }
  }

  fun mimeOf(name: String, mime: String?): String {
    mime?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() && it != "application/octet-stream" }?.let { return it }
    return when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
      "pdf" -> "application/pdf"
      "jpg", "jpeg" -> "image/jpeg"
      "png" -> "image/png"
      "webp" -> "image/webp"
      "gif" -> "image/gif"
      "txt" -> "text/plain"
      "htm", "html" -> "text/html"
      "csv" -> "text/csv"
      "md" -> "text/markdown"
      "doc" -> "application/msword"
      "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
      "xls" -> "application/vnd.ms-excel"
      "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
      else -> "application/octet-stream"
    }
  }

  private fun stripHtml(html: String): String =
    html.replace(Regex("<(script|style)[^>]*>.*?</\\1>", RegexOption.DOT_MATCHES_ALL), " ")
      .replace(Regex("<br\\s*/?>|</p>|</div>|</li>|</tr>|</h\\d>"), "\n")
      .replace(Regex("<[^>]+>"), " ")
      .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
      .replace(Regex("[ \\t]+"), " ").replace(Regex("\\n\\s*\\n+"), "\n\n").trim()

  private fun sizeLabel(bytes: Int): String = when {
    bytes >= 1_000_000 -> String.format(Locale.ITALIAN, "%.1f MB", bytes / 1_000_000.0)
    else -> "${bytes / 1_000} kB"
  }

  companion object {
    const val MAX_DOCUMENT_BYTES = 6 * 1024 * 1024
    const val MAX_TEXT_READ_BYTES = 2 * 1024 * 1024
    const val MAX_TEXT_CHARS = 12_000
    const val MAX_IMAGE_PAGES = 4
    const val RENDER_WIDTH = 1024
    const val MAX_RENDER_SIDE = 1024
    const val MAX_RENDER_PIXELS = 1024 * 1024
    const val JPEG_QUALITY = 72

    /**
     * Legge un file rispettando rigorosamente [maxBytes] sia prima che durante la lettura,
     * evitando di allocare in RAM file enormi o in crescita. Restituisce `null` se supera il tetto.
     */
    internal fun readBoundedBytes(file: File, maxBytes: Int): ByteArray? {
      if (file.length() > maxBytes.toLong()) return null
      val out = ByteArrayOutputStream(file.length().toInt().coerceIn(0, maxBytes))
      val buffer = ByteArray(16 * 1024)
      var total = 0
      FileInputStream(file).use { input ->
        while (true) {
          val read = input.read(buffer)
          if (read < 0) break
          total += read
          if (total > maxBytes) return null
          out.write(buffer, 0, read)
        }
      }
      return out.toByteArray()
    }

    /** Limita sia il lato lungo ([MAX_RENDER_SIDE]) sia i pixel totali ([MAX_RENDER_PIXELS]). */
    internal fun boundedRenderSize(pageWidth: Int, pageHeight: Int): Pair<Int, Int> {
      val rawW = pageWidth.coerceAtLeast(1)
      val rawH = pageHeight.coerceAtLeast(1)
      val sideScale = MAX_RENDER_SIDE.toFloat() / maxOf(rawW, rawH)
      val pixelScale = sqrt(MAX_RENDER_PIXELS.toDouble() / (rawW.toDouble() * rawH.toDouble())).toFloat()
      val scale = minOf(sideScale, pixelScale)
      val width = (rawW * scale).toInt().coerceIn(1, MAX_RENDER_SIDE)
      val height = (rawH * scale).toInt().coerceIn(1, MAX_RENDER_SIDE)
      return width to height
    }
  }
}
