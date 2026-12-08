package dev.antigravity.classevivaexpressive.viewer

import dev.antigravity.fluidengine.ui.fluid.FluidFileKind
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfo
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoRow
import dev.antigravity.fluidengine.ui.fluid.viewer.FluidViewerInfoSection
import java.util.Locale

/*
 * Come il visore presenta un file della scuola: il titolo leggibile nella barra, i suggerimenti di Aria per il
 * tipo di file e le righe di contesto che Aria riceve. Tutto puro, per poterlo provare senza Compose.
 */

/** Estensioni che un portale scolastico raddoppia («verbale.pdf.pdf», «firmato.pdf.p7m»): si tolgono anche loro. */
private val KnownFileExtensions = setOf(
  "pdf", "p7m", "doc", "docx", "odt", "rtf", "txt", "md", "xls", "xlsx", "ods", "csv", "tsv", "ppt", "pptx", "odp",
  "jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "avif", "bmp", "tif", "tiff", "zip", "epub", "eml", "html",
  "htm", "json", "xml", "ics", "vcf",
)

/** Un codice in testa al nome che non dice niente a chi legge: un UUID o un hash esadecimale lungo. */
private val OpaquePrefix = Regex(
  "^(?:[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}|[0-9a-f]{16,})[ _.-]+",
  RegexOption.IGNORE_CASE,
)

/** I trattini di un nome «a slug»; quelli fra due cifre (una data, «2026-01-15») restano. */
private val SlugHyphens = Regex("(?<!\\d)-+|-+(?!\\d)")
private val Blanks = Regex("\\s+")

/**
 * L'estensione come la toglie il titolo del visore dell'engine: dopo l'ultimo punto (non in testa ne' in coda), al
 * piu' dieci caratteri e senza spazi. Null se il nome non ne ha.
 */
internal fun viewerFileExtension(name: String): String? {
  val dot = name.lastIndexOf('.')
  if (dot <= 0 || dot == name.length - 1) return null
  return name.substring(dot + 1).takeIf { ext -> ext.length <= 10 && ext.none(Char::isWhitespace) }
}

/**
 * Il nome di un file reso leggibile per la barra del visore: `2026_CIRC_142_assemblea_istituto.pdf` diventa
 * «2026 CIRC 142 assemblea istituto».
 *
 * - toglie l'estensione e, se ce n'e' una seconda nota, anche quella (`verbale.pdf.pdf`, `pagella.pdf.p7m`);
 * - toglie un codice opaco in testa (UUID o hash esadecimale lungo), mai numeri brevi come un anno o un protocollo;
 * - trasforma `_`, `+` e `%20` in spazi, e i trattini di un nome senza spazi («verbale-consiglio-classe»), lasciando
 *   quelli fra due cifre;
 * - maiuscola sulla prima lettera, se e' minuscola.
 *
 * Se non resta niente di leggibile torna il nome com'era: il nome originale completo resta comunque nei dettagli.
 */
internal fun readableViewerTitle(rawTitle: String): String {
  val original = rawTitle.trim()
  if (original.isEmpty()) return rawTitle
  var stem = viewerFileExtension(original)?.let { original.dropLast(it.length + 1) } ?: original
  viewerFileExtension(stem)?.takeIf { it.lowercase(Locale.ROOT) in KnownFileExtensions }?.let { stem = stem.dropLast(it.length + 1) }
  stem = stem.replace(OpaquePrefix, "")
  val slug = stem.none(Char::isWhitespace) && !stem.contains("%20")
  stem = stem.replace("%20", " ").replace('_', ' ').replace('+', ' ')
  if (slug) stem = stem.replace(SlugHyphens, " ")
  stem = stem.replace(Blanks, " ").trim(' ', '-')
  if (stem.isEmpty()) return original
  return stem.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ITALIAN) else it.toString() }
}

/**
 * Il nome da dare al visore perche' la sua barra mostri [readableViewerTitle]: l'engine toglie l'estensione dal nome
 * che riceve, quindi la si rimette in coda (e cosi' «Stampa» e il pannello restano sul tipo giusto).
 */
internal fun viewerTitleFileName(rawName: String): String {
  val readable = readableViewerTitle(rawName)
  val extension = viewerFileExtension(rawName.trim())
  return if (extension != null) "$readable.$extension" else readable
}

/** Etichetta e righe della sezione che conserva il nome originale del file nel pannello «Informazioni». */
internal const val ViewerOriginalFileSectionTitle = "File originale"
internal const val ViewerOriginalFileRowLabel = "Nome file"

/**
 * Le informazioni di un file con il titolo leggibile nella barra. Il titolo del pannello resta il nome originale
 * (lo fissa [FluidViewerInfo] quando nasce), e una sezione in fondo lo ripete per intero, da copiare.
 */
internal fun withReadableViewerTitle(info: FluidViewerInfo): FluidViewerInfo {
  val original = info.file.name
  val shown = viewerTitleFileName(original)
  if (shown == original) return info
  return info.copy(
    file = info.file.copy(name = shown),
    sections = info.sections + FluidViewerInfoSection(
      title = ViewerOriginalFileSectionTitle,
      rows = listOf(FluidViewerInfoRow(ViewerOriginalFileRowLabel, original)),
    ),
  )
}

/** Che genere di file ha davanti Aria, per scegliere che cosa proporre. */
internal enum class ViewerAriaFileCategory { ReportCard, Image, Spreadsheet, Document }

private val ReportCardWords = listOf("pagella", "scheda", "esito")
private val SpreadsheetExtensions = setOf("xlsx", "xls", "csv", "ods", "tsv")
private val ImageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "avif", "bmp")

/**
 * La categoria di un file del visore. La pagella vince su tutto (anche una pagella fotografata parla di voti): un file
 * della sezione Documenti (identita' `document:*`) o un nome con «pagella», «scheda» o «esito». Poi il tipo che il
 * visore ha riconosciuto ([kind]), con l'estensione come ripiego finche' il file non e' aperto.
 */
internal fun viewerAriaFileCategory(fileName: String, identity: String?, kind: FluidFileKind?): ViewerAriaFileCategory {
  val name = fileName.lowercase(Locale.ITALIAN)
  val extension = viewerFileExtension(fileName.trim())?.lowercase(Locale.ROOT)
  return when {
    identity?.startsWith("document:") == true || ReportCardWords.any { it in name } -> ViewerAriaFileCategory.ReportCard
    kind == FluidFileKind.Image || (kind == null && extension in ImageExtensions) -> ViewerAriaFileCategory.Image
    kind == FluidFileKind.Spreadsheet || extension in SpreadsheetExtensions -> ViewerAriaFileCategory.Spreadsheet
    else -> ViewerAriaFileCategory.Document
  }
}

/** Tre spunti brevi (2–4 parole) per la categoria: stanno in un chip senza andare a capo. */
internal fun viewerAriaSuggestions(category: ViewerAriaFileCategory): List<String> = when (category) {
  ViewerAriaFileCategory.Image -> listOf("Trascrivi testo", "Spiega immagine", "Date o formule")
  ViewerAriaFileCategory.ReportCard -> listOf("Analizza i voti", "Dove migliorare?", "Punti di forza")
  ViewerAriaFileCategory.Spreadsheet -> listOf("Spiega tabella", "Totali e medie", "Punti chiave")
  ViewerAriaFileCategory.Document -> listOf("Riassumi in 3 punti", "Date e scadenze", "Cosa devo fare?")
}

internal fun viewerAriaSuggestions(fileName: String, identity: String?, kind: FluidFileKind?): List<String> =
  viewerAriaSuggestions(viewerAriaFileCategory(fileName, identity, kind))

/** Il tipo di file a parole, per le righe di contesto di Aria. */
internal fun viewerKindLabel(kind: FluidFileKind?, extension: String?): String {
  if (kind == FluidFileKind.Pdf) return "PDF"
  val base = when (kind) {
    FluidFileKind.Pdf -> "PDF" // gia' restituito sopra: il PDF non ripete la sua estensione
    FluidFileKind.Image -> "Immagine"
    FluidFileKind.Document -> "Documento di testo"
    FluidFileKind.Spreadsheet -> "Foglio di calcolo"
    FluidFileKind.Presentation -> "Presentazione"
    FluidFileKind.Text -> "Testo"
    FluidFileKind.Archive -> "Archivio"
    FluidFileKind.Audio -> "Audio"
    FluidFileKind.Video -> "Video"
    FluidFileKind.Executable -> "Eseguibile"
    FluidFileKind.Other, null -> "File"
  }
  return extension?.takeIf(String::isNotBlank)?.let { "$base (${it.uppercase(Locale.ROOT)})" } ?: base
}

/**
 * Le righe di contesto che Aria riceve per il file aperto: il nome originale completo, il tipo, le pagine quando il
 * visore le conosce e, con piu' allegati, quale si sta guardando.
 */
internal fun viewerAriaContextLines(
  fileName: String,
  kind: FluidFileKind?,
  pageCount: Int?,
  position: Int = 0,
  total: Int = 1,
): List<String> = buildList {
  add("Nome file: $fileName")
  add("Tipo: ${viewerKindLabel(kind, viewerFileExtension(fileName.trim()))}")
  pageCount?.takeIf { it > 0 }?.let { add("Pagine: $it") }
  if (total > 1) add("Allegato ${position.coerceIn(0, total - 1) + 1} di $total")
}
