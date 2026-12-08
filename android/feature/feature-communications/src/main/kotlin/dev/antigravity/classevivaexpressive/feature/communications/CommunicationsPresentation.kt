package dev.antigravity.classevivaexpressive.feature.communications

import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.Note
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardActionType
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/*
 * Wave 3-A — "Action & Attachment First".
 *
 * Tutto cio' che la bacheca decide *sui dati* — quale filtro tiene una riga, che etichetta merita, se il
 * mittente aggiunge qualcosa — sta qui, fuori dai composable, perche' si possa provare senza uno schermo.
 */

internal val italianLocale: Locale = Locale.forLanguageTag("it-IT")

// Identita' stabili dei filtri: sono anche le chiavi salvate in rememberSaveable. L'etichetta visibile
// (con il contatore) si calcola a parte.
internal const val FILTER_ALL = "Tutte"
internal const val FILTER_UNREAD = "Non lette"

/** Le circolari che chiedono qualcosa: firmare, rispondere, aderire, caricare un file. */
internal const val FILTER_TODO = "Da fare"

/** Le circolari con almeno un allegato. */
internal const val FILTER_ATTACHMENTS = "Allegati"

internal const val NOTE_FILTER_ALL = "Tutte"
internal const val NOTE_FILTER_UNREAD = "Non lette"
internal const val NOTE_FILTER_SEVERE = "Gravi"
internal const val NOTE_FILTER_WARNING = "Attenzione"

// ─── Allegati ────────────────────────────────────────────────────────────────

/**
 * Tutti gli allegati di una circolare, una volta sola.
 *
 * Il registro li consegna in due liste: quelli della bacheca (con l'azione eventualmente associata) e
 * quelli generici. Si preferiscono i primi, i secondi completano senza duplicare lo stesso id.
 */
internal fun Communication.allAttachments(): List<RemoteAttachment> {
  val fromBoard = noticeboardAttachments.map { attachment ->
    RemoteAttachment(
      id = attachment.id,
      name = attachment.name,
      url = attachment.url,
      mimeType = attachment.mimeType,
      portalOnly = attachment.portalOnly,
    )
  }
  val known = fromBoard.mapTo(mutableSetOf()) { it.transferKey() }
  return fromBoard + attachments.filter { it.transferKey() !in known }
}

internal fun Communication.hasAttachments(): Boolean =
  attachments.isNotEmpty() || noticeboardAttachments.isNotEmpty()

internal fun RemoteAttachment.isOpenable(): Boolean = !url.isNullOrBlank()

/** La chiave con cui si segue il trasferimento di un allegato: l'id, o in mancanza l'URL o il nome. */
internal fun RemoteAttachment.transferKey(): String =
  id.ifBlank { url?.takeIf(String::isNotBlank) ?: name }

/**
 * Quello che dice la pillola graffetta nella riga: il tipo del file quando e' uno solo («PDF»), il
 * conteggio quando sono piu' («2 allegati»). Il nome intero sta nel dettaglio.
 */
internal fun attachmentPillLabel(attachments: List<RemoteAttachment>): String = when {
  attachments.isEmpty() -> ""
  attachments.size == 1 -> attachments.first().let { attachment ->
    attachmentExtension(attachment.name)?.uppercase(italianLocale)
      ?: mimeExtension(attachment.mimeType)?.uppercase(italianLocale)
      ?: "Allegato"
  }
  else -> "${attachments.size} allegati"
}

/** Il tipo MIME dichiarato, o quello che si deduce dall'estensione: decide il simbolo del file. */
internal fun attachmentMimeType(attachment: RemoteAttachment): String? =
  attachment.mimeType?.takeIf(String::isNotBlank)
    ?: when (attachmentExtension(attachment.name)) {
      "pdf" -> "application/pdf"
      "doc" -> "application/msword"
      "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
      "xls" -> "application/vnd.ms-excel"
      "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
      "ppt" -> "application/vnd.ms-powerpoint"
      "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
      "jpg", "jpeg" -> "image/jpeg"
      "png" -> "image/png"
      "zip" -> "application/zip"
      "txt" -> "text/plain"
      else -> null
    }

private fun attachmentExtension(name: String): String? =
  name.substringAfterLast('.', missingDelimiterValue = "")
    .trim()
    .lowercase(Locale.ROOT)
    .takeIf { it.isNotEmpty() && it.length <= 5 && it.all(Char::isLetterOrDigit) }

private fun mimeExtension(mimeType: String?): String? = when (mimeType?.lowercase(Locale.ROOT)) {
  null, "" -> null
  "application/pdf" -> "pdf"
  "image/jpeg" -> "jpg"
  "image/png" -> "png"
  else -> null
}

// ─── Filtri ──────────────────────────────────────────────────────────────────

/** Il filtro rapido della bacheca: tutte, non lette, da fare, con allegati. */
internal fun matchesBoardFilter(communication: Communication, filter: String): Boolean = when (filter) {
  FILTER_UNREAD -> !communication.read
  FILTER_TODO -> communication.asksSomething()
  FILTER_ATTACHMENTS -> communication.hasAttachments()
  else -> true
}

internal data class BoardFilterCounts(
  val unread: Int,
  val todo: Int,
  val attachments: Int,
)

internal fun boardFilterCounts(communications: List<Communication>): BoardFilterCounts = BoardFilterCounts(
  unread = communications.count { !it.read },
  todo = communications.count { it.asksSomething() },
  attachments = communications.count { it.hasAttachments() },
)

/** L'etichetta di una pillola filtro, col conteggio solo quando dice qualcosa. */
internal fun boardFilterLabel(filter: String, counts: BoardFilterCounts): String = when (filter) {
  FILTER_UNREAD -> withCount(FILTER_UNREAD, counts.unread)
  FILTER_TODO -> withCount(FILTER_TODO, counts.todo)
  else -> filter
}

private fun withCount(label: String, count: Int): String = if (count > 0) "$label ($count)" else label

internal fun matchesNoteFilter(note: Note, filter: String): Boolean = when (filter) {
  NOTE_FILTER_UNREAD -> !note.read
  NOTE_FILTER_SEVERE -> noteTone(note) == FluidTone.Danger
  NOTE_FILTER_WARNING -> noteTone(note) == FluidTone.Warning
  else -> true
}

internal data class NoteSummary(
  val total: Int,
  val unread: Int,
  val severe: Int,
  val warning: Int,
)

internal fun noteSummary(notes: List<Note>): NoteSummary = NoteSummary(
  total = notes.size,
  unread = notes.count { !it.read },
  severe = notes.count { noteTone(it) == FluidTone.Danger },
  warning = notes.count { noteTone(it) == FluidTone.Warning },
)

/**
 * Le pillole del riepilogo note, che sono anche il filtro: una pillola compare solo se il suo conteggio
 * non e' zero (un «Gravi (0)» rassicura, ma occupa la riga).
 */
internal fun noteFilterOptions(summary: NoteSummary): List<Pair<String, String>> = buildList {
  add(NOTE_FILTER_ALL to withCount(NOTE_FILTER_ALL, summary.total))
  if (summary.unread > 0) add(NOTE_FILTER_UNREAD to withCount(NOTE_FILTER_UNREAD, summary.unread))
  if (summary.severe > 0) add(NOTE_FILTER_SEVERE to withCount(NOTE_FILTER_SEVERE, summary.severe))
  if (summary.warning > 0) add(NOTE_FILTER_WARNING to withCount(NOTE_FILTER_WARNING, summary.warning))
}

// ─── Azioni ed etichette ─────────────────────────────────────────────────────

/**
 * Se la circolare chiede qualcosa: firmare, rispondere, aderire, caricare un file.
 *
 * Scaricare un allegato non e' una richiesta: contarlo come azione metteva un badge in arancio su
 * ogni circolare con un PDF, cioe' su quasi tutte, e il badge che deve saltare all'occhio non diceva
 * piu' niente.
 */
internal fun Communication.asksSomething(): Boolean {
  // Una circolare letta ha gia' avuto la sua presa visione: e' la stessa regola del dettaglio
  // (`shouldShowAcknowledgeAction`), che dopo la lettura non offre piu' la conferma.
  val pendingAck = needsAck && !read
  return pendingAck || needsReply || needsJoin || needsFile ||
    actions.any { action ->
      when (action.type) {
        NoticeboardActionType.DOWNLOAD -> false
        NoticeboardActionType.ACKNOWLEDGE -> !read
        else -> true
      }
    }
}

/**
 * Il verbo concreto che la circolare chiede, detto come lo si farebbe: «Da firmare», «Rispondi»,
 * «Aderisci», «Carica file». Null quando non chiede niente: una circolare letta e senza richieste non
 * porta badge (il vecchio «LETTA» ripeteva cio' che il titolo non in grassetto dice gia').
 */
internal fun communicationActionLabel(communication: Communication): String? {
  if (!communication.asksSomething()) return null
  val types = communication.actions.mapTo(mutableSetOf()) { it.type }
  return when {
    !communication.read && (communication.needsAck || NoticeboardActionType.ACKNOWLEDGE in types) -> "Da firmare"
    communication.needsReply || NoticeboardActionType.REPLY in types -> "Rispondi"
    communication.needsJoin || NoticeboardActionType.JOIN in types -> "Aderisci"
    communication.needsFile || NoticeboardActionType.UPLOAD in types -> "Carica file"
    else -> "Da fare"
  }
}

/** Il badge della riga: solo l'azione concreta richiesta, mai lo stato di lettura. */
internal fun communicationBadgeLabel(communication: Communication): String? =
  communicationActionLabel(communication)

/**
 * Il tono della riga. L'ambra e' riservata a cio' che chiede un gesto; una semplice non letta e' del
 * colore primario (il pallino), non rossa: rosso su ogni circolare nuova voleva dire «errore».
 */
internal fun communicationTone(communication: Communication): FluidTone = when {
  communication.asksSomething() -> FluidTone.Warning
  !communication.read -> FluidTone.Primary
  else -> FluidTone.Neutral
}

// ─── Mittente ────────────────────────────────────────────────────────────────

private val genericSenders = setOf("scuola", "bacheca", "bacheca scuola", "istituto", "segreteria")

/**
 * Il mittente che firma quasi tutta la bacheca (l'istituto): se tre circolari su cinque vengono dallo
 * stesso posto, ripeterlo su ogni riga non distingue niente.
 */
internal fun dominantSender(communications: List<Communication>): String? {
  val senders = communications.map { it.sender.trim() }.filter(String::isNotBlank)
  if (senders.size < 3) return null
  val (top, count) = senders
    .groupingBy { it.lowercase(italianLocale) }
    .eachCount()
    .maxByOrNull { it.value }
    ?.toPair()
    ?: return null
  return if (count * 5 >= senders.size * 3) top else null
}

/** Il mittente da mostrare nella riga, o null quando ripeterebbe la categoria o l'istituto di sempre. */
internal fun distinctiveSender(communication: Communication, dominant: String?): String? {
  val sender = communication.sender.trim().takeIf(String::isNotBlank) ?: return null
  val normalized = sender.lowercase(italianLocale)
  if (dominant != null && normalized == dominant.lowercase(italianLocale)) return null
  if (communication.category?.trim()?.lowercase(italianLocale) == normalized) return null
  if (normalized in genericSenders) return null
  return sender
}

/** La riga sopra il titolo: la data e, se distingue, il mittente. */
internal fun communicationEyebrow(communication: Communication, dominant: String?): String =
  listOfNotNull(
    communication.date.toReadableDate().takeIf(String::isNotBlank),
    distinctiveSender(communication, dominant),
  ).joinToString(" · ")

// ─── Note ────────────────────────────────────────────────────────────────────

/** La gravita' della nota detta a parole, con lo stesso tono di [noteTone]. */
internal fun noteSeverityLabel(note: Note): String = when (noteTone(note)) {
  FluidTone.Danger -> "GRAVE"
  FluidTone.Warning -> "ATTENZIONE"
  else -> "INFORMATIVA"
}

internal fun noteTone(note: Note): FluidTone {
  val normalized = note.severity.uppercase(italianLocale)
  return when {
    normalized.contains("HIGH") || normalized.contains("GRAVE") || normalized.contains("CRIT") -> FluidTone.Danger
    normalized.contains("MED") || normalized.contains("WARN") -> FluidTone.Warning
    else -> FluidTone.Neutral
  }
}

// ─── Date ────────────────────────────────────────────────────────────────────

internal fun String.toReadableDate(): String {
  val parsed = runCatching { LocalDate.parse(trim().take(10)) }.getOrNull() ?: return this
  return parsed.format(DateTimeFormatter.ofPattern("d MMM yyyy", italianLocale))
}

internal fun String.toLongReadableDate(): String {
  val parsed = runCatching { LocalDate.parse(trim().take(10)) }.getOrNull() ?: return this
  return parsed.format(DateTimeFormatter.ofPattern("d MMMM yyyy", italianLocale))
}
