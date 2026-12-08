package dev.antigravity.classevivaexpressive.feature.assistant.aria

import androidx.compose.ui.graphics.vector.ImageVector
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileCapabilities
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileForm
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileInfo
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFilePlan
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileTypes
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistStatus
import dev.antigravity.fluidengine.aiui.chat.FluidAssistFileFacts
import dev.antigravity.fluidengine.ui.fluid.icons.Description
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Image
import dev.antigravity.fluidengine.ui.fluid.icons.PictureAsPdf
import java.util.Locale

/**
 * Il piano del file per lo stato attuale di PampAI: le capacita' annunciate (mai scritte a mano), con la
 * sola forma testo quando l'allegato la impone ([AriaAttachedFile.forceTextOnly]). `null` se PampAI non
 * ha ancora detto niente dei file.
 */
internal fun ariaFilePlan(file: AriaAttachedFile, status: AiAssistStatus?): AiAssistFilePlan? {
  val caps = status?.files ?: return null
  val effective = if (file.forceTextOnly) caps.copy(original = AiAssistFileCapabilities.Original(types = emptyList())) else caps
  return effective.plan(
    AiAssistFileInfo(
      name = file.name,
      type = file.mimeType,
      size = file.sizeBytes,
      pageCount = file.pageCount,
    ),
  )
}

/**
 * W5-B · I fatti di «Cosa vede Aria» per [FluidAssistFileDisclosure][dev.antigravity.fluidengine.aiui.chat.FluidAssistFileDisclosure]:
 * nome, peso, forma (così com'è o testo), pagine e costo, presi dal piano di PampAI quando c'e'.
 */
internal fun ariaFileFacts(file: AriaAttachedFile, status: AiAssistStatus?): FluidAssistFileFacts {
  val plan = ariaFilePlan(file, status)
  val photo = AiAssistFileTypes.isPhoto(file.mimeType)
  val pdf = AiAssistFileTypes.isPdf(file.mimeType)
  val original = when (plan?.form) {
    AiAssistFileForm.Original -> true
    AiAssistFileForm.Text -> false
    // Senza piano: una foto va com'e', il resto come testo (la forma piu' prudente da promettere).
    else -> photo && !file.forceTextOnly
  }
  val pageCount = plan?.pages?.of ?: file.pageCount
  val pages = plan?.pages?.takeIf { it.valid && pageCount != null }?.let { it.from..it.to }
  return FluidAssistFileFacts(
    name = file.name,
    sizeBytes = plan?.size ?: file.sizeBytes,
    original = original,
    photo = photo,
    pdf = pdf,
    pages = pages,
    pageCount = if (pages != null) pageCount else null,
    textChars = plan?.textChars,
    cost = plan?.cost,
    keepDays = plan?.keepDays ?: AiAssistFileCapabilities.DefaultKeepDays,
  )
}

/**
 * W5-B · L'etichetta compatta del chip dell'allegato nel composer: il nome leggibile e, se noti, le pagine
 * e il peso («Verifica.pdf · 3 pag. · 1,8 MB»). Il nome resta in testa: e' quello che si tronca per primo.
 */
internal fun ariaAttachmentChipLabel(file: AriaAttachedFile): String = buildList {
  add(file.name.trim().ifEmpty { "File" })
  file.pageCount?.takeIf { it > 0 }?.let { add(if (it == 1) "1 pag." else "$it pag.") }
  file.sizeBytes?.takeIf { it >= 0 }?.let { add(ariaFileWeight(it)) }
}.joinToString(" · ")

/** Il peso a parole, all'italiana: «1,8 MB», «300 KB», «512 B» (un MB e' 1024 × 1024 byte). */
internal fun ariaFileWeight(bytes: Long): String {
  fun fmt(value: Double, unit: String): String {
    val rounded = Math.round(value * 10.0) / 10.0
    val text = if (rounded == Math.floor(rounded)) rounded.toLong().toString() else String.format(Locale.ITALY, "%.1f", rounded)
    return "$text $unit"
  }
  return when {
    bytes >= 1024L * 1024L -> fmt(bytes / (1024.0 * 1024.0), "MB")
    bytes >= 1024L -> fmt(bytes / 1024.0, "KB")
    else -> "$bytes B"
  }
}

/** L'icona del tipo di file per il chip: PDF, foto, o documento generico. */
internal fun ariaAttachmentIcon(mimeType: String): ImageVector = when {
  AiAssistFileTypes.isPdf(mimeType) -> FluidIcons.PictureAsPdf
  AiAssistFileTypes.isPhoto(mimeType) -> FluidIcons.Image
  else -> FluidIcons.Description
}
