package dev.antigravity.classevivaexpressive.feature.communications

import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationDetail
import dev.antigravity.classevivaexpressive.core.domain.model.CustomEvent
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/*
 * «Aggiungi all'agenda» da una circolare.
 *
 * La data si cerca nel testo: la prima data non passata che la circolare nomina (prima nel titolo, poi
 * nel corpo), nell'ordine in cui la nomina — «entro il 12/12, uscita il 20/12» mette in agenda il 12,
 * cioe' la cosa da fare per prima. Se non ne nomina nessuna, domani: un promemoria per oggi arriva
 * tardi, e la data si cambia comunque dall'agenda.
 */

/** Che data (e ora) proporre per l'evento, e se la si e' trovata davvero nel testo. */
internal data class AgendaSuggestion(
  val date: LocalDate,
  val time: String?,
  val foundInText: Boolean,
)

private val italianMonths: Map<String, Int> = mapOf(
  "gennaio" to 1, "gen" to 1,
  "febbraio" to 2, "feb" to 2,
  "marzo" to 3, "mar" to 3,
  "aprile" to 4, "apr" to 4,
  "maggio" to 5, "mag" to 5,
  "giugno" to 6, "giu" to 6,
  "luglio" to 7, "lug" to 7,
  "agosto" to 8, "ago" to 8,
  "settembre" to 9, "sett" to 9, "set" to 9,
  "ottobre" to 10, "ott" to 10,
  "novembre" to 11, "nov" to 11,
  "dicembre" to 12, "dic" to 12,
)

private val monthAlternation = italianMonths.keys.sortedByDescending(String::length).joinToString("|")

/** 2026-12-15 */
private val isoDatePattern = Regex("""(?<!\d)(\d{4})-(\d{1,2})-(\d{1,2})(?!\d)""")

/** 15/12/2026, 15/12/26, 15/12 */
private val slashDatePattern = Regex("""(?<![\d/])(\d{1,2})/(\d{1,2})(?:/(\d{4}|\d{2}))?(?![\d/])""")

/** 15.12.2026, 15-12-2026 — l'anno e' obbligatorio: «ore 9.15» non e' il 9 gennaio... ne' il 9 dicembre. */
private val dottedDatePattern = Regex("""(?<!\d)(?<!\d[.\-])(\d{1,2})[.\-](\d{1,2})[.\-](\d{4}|\d{2})(?!\d)(?![.\-]\d)""")

/** 15 dicembre 2026, 1° dic, lunedì 15 dicembre */
private val textualDatePattern = Regex(
  """(?<!\d)(\d{1,2})(?:°|º)?\s+($monthAlternation)\.?(?:\s+(\d{4}))?(?![\p{L}\d])""",
  RegexOption.IGNORE_CASE,
)

/** ore 10:30, alle 9.00, ore 15 */
private val timePattern = Regex(
  """(?:\bore|\balle|\bdalle)\s+(\d{1,2})(?:[:.](\d{2}))?(?!\d)""",
  RegexOption.IGNORE_CASE,
)

/** Una data trovata nel testo, con la posizione in cui compare. */
private data class DateMention(val position: Int, val date: LocalDate)

/**
 * La prima data non passata nominata in [text], nell'ordine del testo; null se non ce n'e'.
 *
 * Una data senza anno («15/12», «3 marzo») si colloca nell'anno che la avvicina di piu' a [today]: a
 * dicembre «10 gennaio» e' il prossimo gennaio, e «3 dicembre» e' quello appena passato (che quindi
 * non vale). Si scartano le date oltre diciotto mesi: e' piu' facile che sia una frazione o un codice.
 */
internal fun extractFutureDate(text: String, today: LocalDate): LocalDate? =
  dateMentions(text, today)
    .firstOrNull { !it.date.isBefore(today) && !it.date.isAfter(today.plusMonths(18)) }
    ?.date

/** L'ora che la circolare nomina («ore 10:30», «alle 9»), in formato HH:mm; null se non ne nomina. */
internal fun extractTime(text: String): String? =
  timePattern.findAll(text).firstNotNullOfOrNull { match ->
    val hour = match.groupValues[1].toIntOrNull() ?: return@firstNotNullOfOrNull null
    val minute = match.groupValues[2].takeIf(String::isNotEmpty)?.toIntOrNull() ?: 0
    if (hour in 0..23 && minute in 0..59) "%02d:%02d".format(hour, minute) else null
  }

/** La data da proporre: dal titolo, poi dal corpo, altrimenti domani. */
internal fun suggestAgendaDate(title: String, body: String, today: LocalDate): AgendaSuggestion {
  for (source in listOf(title, body)) {
    val date = extractFutureDate(source, today) ?: continue
    return AgendaSuggestion(date = date, time = extractTime(source), foundInText = true)
  }
  return AgendaSuggestion(date = today.plusDays(1), time = null, foundInText = false)
}

/**
 * L'evento personale che ricorda la circolare.
 *
 * L'id e' derivato dalla circolare: toccare due volte «Aggiungi all'agenda» riscrive lo stesso evento
 * invece di crearne un doppione (`addCustomEvent` e' idempotente per id).
 */
internal fun buildAgendaEvent(
  detail: CommunicationDetail,
  suggestion: AgendaSuggestion,
  now: LocalDateTime = LocalDateTime.now(),
): CustomEvent {
  val communication = detail.communication
  val body = renderCommunicationContent(detail.content, communication.title)
    .ifBlank { communication.contentPreview }
  return CustomEvent(
    id = agendaEventId(communication.id),
    title = communication.title.trim().ifBlank { "Circolare" },
    description = buildString {
      communication.sender.trim().takeIf(String::isNotBlank)?.let { append(it) }
      val excerpt = body.trim().take(AGENDA_DESCRIPTION_LIMIT)
      if (excerpt.isNotBlank()) {
        if (isNotEmpty()) append("\n\n")
        append(excerpt)
        if (body.trim().length > AGENDA_DESCRIPTION_LIMIT) append('…')
      }
    },
    subject = communication.category?.trim()?.takeIf(String::isNotBlank) ?: "Circolare",
    date = suggestion.date.toString(),
    time = suggestion.time,
    category = AgendaCategory.CUSTOM,
    createdAt = now.toString().take(16),
  )
}

internal fun agendaEventId(communicationId: String): String = "communication-agenda:$communicationId"

internal fun agendaDateLabel(date: LocalDate): String =
  date.format(DateTimeFormatter.ofPattern("d MMM", italianLocale))

private const val AGENDA_DESCRIPTION_LIMIT = 400

private fun dateMentions(text: String, today: LocalDate): List<DateMention> {
  if (text.isBlank()) return emptyList()
  val mentions = mutableListOf<DateMention>()
  isoDatePattern.findAll(text).forEach { match ->
    val (year, month, day) = match.destructured
    safeDate(year.toInt(), month.toInt(), day.toInt())?.let { mentions += DateMention(match.range.first, it) }
  }
  slashDatePattern.findAll(text).forEach { match ->
    resolve(match.groupValues[1], match.groupValues[2], match.groupValues[3], today)
      ?.let { mentions += DateMention(match.range.first, it) }
  }
  dottedDatePattern.findAll(text).forEach { match ->
    resolve(match.groupValues[1], match.groupValues[2], match.groupValues[3], today)
      ?.let { mentions += DateMention(match.range.first, it) }
  }
  textualDatePattern.findAll(text).forEach { match ->
    val month = italianMonths[match.groupValues[2].lowercase(italianLocale)] ?: return@forEach
    resolve(match.groupValues[1], month.toString(), match.groupValues[3], today)
      ?.let { mentions += DateMention(match.range.first, it) }
  }
  return mentions.sortedBy(DateMention::position)
}

private fun resolve(dayText: String, monthText: String, yearText: String, today: LocalDate): LocalDate? {
  val day = dayText.toIntOrNull() ?: return null
  val month = monthText.toIntOrNull() ?: return null
  if (yearText.isNotEmpty()) {
    val raw = yearText.toIntOrNull() ?: return null
    val year = if (yearText.length == 2) 2000 + raw else raw
    return safeDate(year, month, day)
  }
  // Senza anno: l'occorrenza piu' vicina a oggi fra l'anno scorso, questo e il prossimo.
  return (today.year - 1..today.year + 1)
    .mapNotNull { safeDate(it, month, day) }
    .minByOrNull { abs(it.toEpochDay() - today.toEpochDay()) }
}

private fun safeDate(year: Int, month: Int, day: Int): LocalDate? = try {
  LocalDate.of(year, month, day)
} catch (_: DateTimeException) {
  null
}
