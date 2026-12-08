package dev.antigravity.classevivaexpressive.core.assistant.tools

import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDataPage
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDataQuery
import dev.antigravity.classevivaexpressive.core.domain.usecase.PredictiveTimetableUseCase
import dev.antigravity.fluidengine.ai.tools.ToolCard
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/**
 * Costruttori puri delle 5 schede tipizzate del dominio `school` v1 (F8.124 / F8.124b) esposte a PampAI/Aria.
 *
 * Ogni scheda passa sempre da [ToolCard.validated]: se mancano campi obbligatori o un valore e' fuori
 * regola torna `null`, lasciando il testo dello strumento intatto senza mai rompere il ponte.
 * `open` e' sempre omesso (in v1 e' ammesso solo per `bus/departures`).
 */
object SchoolToolCards {

  private const val DOMAIN = "school"
  private const val VERSION = 1
  private val ControlChars = Regex("[\\p{Cc}\\p{Cf}]")
  private val MultiSpaces = Regex("\\s+")
  private val TimePattern = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")
  private val TimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

  /**
   * Ricava la scheda piu' rappresentativa per una pagina di `registro_dati`.
   * Restituisce `null` se la sezione non ha una vista v1 o se mancano i dati obbligatori.
   */
  fun fromSchoolDataPage(query: SchoolDataQuery, page: SchoolDataPage): ToolCard? = when (page.section) {
    "grades" -> gradesCardFromPage(query, page)
    "agenda" -> agendaCardFromPage(query, page)
    "communications" -> noticeCardFromPage(page)
    else -> null
  }

  /** Scheda `school/grade` v1 da un [Grade] del dominio. */
  fun grade(grade: Grade): ToolCard? {
    val subject = cleanText(grade.subject, 120) ?: return null
    val date = isoDate(grade.date) ?: return null
    val valueLabel = cleanText(grade.valueLabel, 24) ?: return null
    val numeric = grade.numericValue?.takeIf { it.isFinite() && it in 0.0..10.0 }
    val effectiveWeight = GradeWeights.effective(grade)
    val countsInAverage = numeric != null && effectiveWeight > 0.0
    val description = cleanText(grade.description?.takeIf { it.isNotBlank() } ?: grade.notes, 240)
    val kind = gradeKind(grade.type)
    return ToolCard(
      domain = DOMAIN,
      view = "grade",
      version = VERSION,
      fields = buildJsonObject {
        put("subject", subject)
        put("date", date)
        put("valueLabel", valueLabel)
        numeric?.let { put("numericValue", it) }
        description?.let { put("description", it) }
        kind?.let { put("kind", it) }
        put("countsInAverage", countsInAverage)
      },
    ).validated()
  }

  /** Scheda `school/average` v1 per materia o media generale. */
  fun average(
    subject: String,
    average: Double,
    period: String? = null,
    gradesCount: Int? = null,
  ): ToolCard? {
    val cleanSubject = cleanText(subject, 120) ?: return null
    if (!average.isFinite() || average !in 0.0..10.0) return null
    val cleanPeriod = cleanText(period, 60)
    val safeCount = gradesCount?.takeIf { it in 0..20_000 }
    return ToolCard(
      domain = DOMAIN,
      view = "average",
      version = VERSION,
      fields = buildJsonObject {
        put("subject", cleanSubject)
        put("average", average)
        cleanPeriod?.let { put("period", it) }
        safeCount?.let { put("gradesCount", it) }
      },
    ).validated()
  }

  /** Scheda `school/agenda` v1 per una singola data (1..12 voci). */
  fun agenda(date: LocalDate, items: List<AgendaItem>): ToolCard? {
    if (items.isEmpty()) return null
    val iso = isoDate(date.toString()) ?: return null
    val entries = items.take(12).mapNotNull { item ->
      val title = cleanText(item.title.ifBlank { item.subtitle }, 160) ?: return@mapNotNull null
      val kind = agendaKind(item.category)
      val subject = cleanText(item.subject, 120)
      val time = cleanTime(item.time)
      buildJsonObject {
        put("title", title)
        put("kind", kind)
        subject?.let { put("subject", it) }
        time?.let { put("time", it) }
      }
    }
    if (entries.isEmpty()) return null
    return ToolCard(
      domain = DOMAIN,
      view = "agenda",
      version = VERSION,
      fields = buildJsonObject {
        put("date", iso)
        put("items", JsonArray(entries))
      },
    ).validated()
  }

  /** Scheda `school/timetable` v1 per una singola data (1..10 lezioni ordinate per ora crescente). */
  fun timetable(date: LocalDate, slots: List<PredictiveTimetableUseCase.TimetableSlot>): ToolCard? {
    if (slots.isEmpty()) return null
    val iso = isoDate(date.toString()) ?: return null
    val sorted = slots.sortedBy { it.time }.take(10)
    val lessons = sorted.mapNotNull { slot ->
      val time = cleanTime(slot.time.format(TimeFormatter)) ?: return@mapNotNull null
      val subject = cleanText(slot.subject, 120) ?: return@mapNotNull null
      val teacher = cleanText(slot.teacher, 120)
      val room = cleanText(slot.room, 80)
      buildJsonObject {
        put("time", time)
        put("subject", subject)
        teacher?.let { put("teacher", it) }
        room?.let { put("room", it) }
        put("planned", slot.isPredicted)
      }
    }
    if (lessons.isEmpty()) return null
    return ToolCard(
      domain = DOMAIN,
      view = "timetable",
      version = VERSION,
      fields = buildJsonObject {
        put("date", iso)
        put("lessons", JsonArray(lessons))
      },
    ).validated()
  }

  /** Scheda `school/notice` v1 da una [Communication] del dominio. */
  fun notice(communication: Communication): ToolCard? {
    val title = cleanText(communication.title, 240) ?: return null
    val date = isoDate(communication.date) ?: return null
    val sender = cleanText(communication.sender, 120)
    val hasAttachment = communication.allAttachments().isNotEmpty()
    return ToolCard(
      domain = DOMAIN,
      view = "notice",
      version = VERSION,
      fields = buildJsonObject {
        put("title", title)
        put("date", date)
        sender?.let { put("sender", it) }
        put("hasAttachment", hasAttachment)
        put("read", communication.read)
      },
    ).validated()
  }

  // ---- Builders da righe JSON di `registro_dati` ----------------------------------------------------

  private fun gradesCardFromPage(query: SchoolDataQuery, page: SchoolDataPage): ToolCard? {
    if (page.records.isEmpty()) return null
    if (page.records.size == 1 && page.total == 1) {
      gradeFromJson(page.records.single())?.let { return it }
    }
    val weighted = page.aggregate.doubleOrNull("weightedAverage") ?: return null
    val numericCount = page.aggregate.intOrNull("numericCount")
    // L'aggregato copre tutte le righe corrispondenti, non solo la pagina corrente: dedurre materia
    // o periodo dalle righe della pagina e' lecito solo quando la pagina contiene l'intero insieme.
    val coversAllMatched = page.nextCursor == null && page.records.size == page.total
    val inferredSubject = if (coversAllMatched) {
      page.records.mapNotNull { it.strOrNull("subject")?.let { s -> cleanText(s, 120) } }.distinct().singleOrNull()
    } else {
      null
    }
    val subject = cleanText(query.subject, 120)
      ?: inferredSubject
      ?: "Media generale"
    val inferredPeriod = if (coversAllMatched) {
      page.records.mapNotNull {
        (it.strOrNull("period") ?: it.strOrNull("periodCode"))?.let { p -> cleanText(p, 60) }
      }.distinct().singleOrNull()
    } else {
      null
    }
    val period = cleanText(query.period, 60) ?: inferredPeriod
    return average(subject = subject, average = weighted, period = period, gradesCount = numericCount)
  }

  private fun gradeFromJson(row: JsonObject): ToolCard? {
    val subject = cleanText(row.strOrNull("subject"), 120) ?: return null
    val date = isoDate(row.strOrNull("date")) ?: return null
    val valueLabel = cleanText(row.strOrNull("valueLabel"), 24) ?: return null
    val numeric = row.doubleOrNull("numericValue")?.takeIf { it.isFinite() && it in 0.0..10.0 }
    val rawWeight = row.doubleOrNull("weight") ?: 1.0
    val effectiveWeight = when {
      rawWeight <= 0.0 -> 0.0
      rawWeight > 5.0 -> rawWeight / 100.0
      else -> rawWeight
    }
    val countsInAverage = numeric != null && effectiveWeight > 0.0
    val description = cleanText(row.strOrNull("description")?.takeIf { it.isNotBlank() } ?: row.strOrNull("notes"), 240)
    val kind = gradeKind(row.strOrNull("type"))
    return ToolCard(
      domain = DOMAIN,
      view = "grade",
      version = VERSION,
      fields = buildJsonObject {
        put("subject", subject)
        put("date", date)
        put("valueLabel", valueLabel)
        numeric?.let { put("numericValue", it) }
        description?.let { put("description", it) }
        kind?.let { put("kind", it) }
        put("countsInAverage", countsInAverage)
      },
    ).validated()
  }

  private fun agendaCardFromPage(query: SchoolDataQuery, page: SchoolDataPage): ToolCard? {
    if (page.records.isEmpty()) return null
    val dates = page.records.mapNotNull { isoDate(it.strOrNull("date")) }.distinct()
    val targetDate = when {
      dates.size == 1 -> dates.single()
      query.from != null && query.from == query.to -> isoDate(query.from)
      else -> null
    } ?: return null
    val entries = page.records.take(12).mapNotNull { row ->
      val title = cleanText(row.strOrNull("title")?.takeIf { it.isNotBlank() } ?: row.strOrNull("subtitle"), 160)
        ?: return@mapNotNull null
      val kind = agendaKindFromRaw(row.strOrNull("category"))
      val subject = cleanText(row.strOrNull("subject"), 120)
      val time = cleanTime(row.strOrNull("time"))
      buildJsonObject {
        put("title", title)
        put("kind", kind)
        subject?.let { put("subject", it) }
        time?.let { put("time", it) }
      }
    }
    if (entries.isEmpty()) return null
    return ToolCard(
      domain = DOMAIN,
      view = "agenda",
      version = VERSION,
      fields = buildJsonObject {
        put("date", targetDate)
        put("items", JsonArray(entries))
      },
    ).validated()
  }

  private fun noticeCardFromPage(page: SchoolDataPage): ToolCard? {
    if (page.records.size != 1) return null
    val row = page.records.single()
    val title = cleanText(row.strOrNull("title"), 240) ?: return null
    val date = isoDate(row.strOrNull("date")) ?: return null
    val sender = cleanText(row.strOrNull("sender"), 120)
    val attachments = (row["attachments"] as? JsonArray)?.size ?: 0
    val nbAttachments = (row["noticeboardAttachments"] as? JsonArray)?.size ?: 0
    val hasAttachment = attachments + nbAttachments > 0
    val read = (row["read"] as? JsonPrimitive)?.booleanOrNull
    return ToolCard(
      domain = DOMAIN,
      view = "notice",
      version = VERSION,
      fields = buildJsonObject {
        put("title", title)
        put("date", date)
        sender?.let { put("sender", it) }
        put("hasAttachment", hasAttachment)
        read?.let { put("read", it) }
      },
    ).validated()
  }

  // ---- Normalizzazione e mapping stretti ------------------------------------------------------------

  internal fun gradeKind(raw: String?): String? {
    val norm = Text.normalize(raw ?: return null)
    if (norm.isEmpty()) return null
    return when {
      norm.contains("scritt") || norm.contains("written") || norm.contains("test") || norm.contains("compit") -> "written"
      norm.contains("oral") || norm.contains("interrog") -> "oral"
      norm.contains("pratic") || norm.contains("practical") || norm.contains("laborat") || norm.contains("grafic") -> "practical"
      else -> "other"
    }
  }

  internal fun agendaKind(category: AgendaCategory): String = when (category) {
    AgendaCategory.HOMEWORK -> "homework"
    AgendaCategory.ASSESSMENT -> "test"
    AgendaCategory.EVENT, AgendaCategory.CUSTOM -> "event"
    AgendaCategory.LESSON -> "other"
  }

  private fun agendaKindFromRaw(raw: String?): String = when (raw?.trim()?.uppercase(Locale.ROOT)) {
    "HOMEWORK" -> "homework"
    "ASSESSMENT" -> "test"
    "EVENT", "CUSTOM" -> "event"
    else -> "other"
  }

  internal fun cleanText(raw: String?, max: Int): String? {
    val cleaned = raw
      ?.replace(ControlChars, " ")
      ?.replace(MultiSpaces, " ")
      ?.trim()
      ?.takeIf { it.isNotEmpty() }
      ?: return null
    if (cleaned.length <= max) return cleaned
    val clipped = cleaned.take((max - 1).coerceAtLeast(1)).dropLastWhile { it.isHighSurrogate() }.trimEnd()
    return if (clipped.isEmpty()) null else "$clipped…"
  }

  internal fun isoDate(raw: String?): String? {
    val prefix = raw?.trim()?.take(10) ?: return null
    val parsed = runCatching { LocalDate.parse(prefix) }.getOrNull() ?: return null
    if (parsed.year !in 1..9999) return null
    return parsed.toString()
  }

  internal fun cleanTime(raw: String?): String? {
    val trimmed = raw?.trim() ?: return null
    val hhmm = if (trimmed.length >= 5 && trimmed[2] == ':') trimmed.take(5) else trimmed
    return hhmm.takeIf { TimePattern.matches(it) }
  }

  private fun JsonObject.strOrNull(key: String): String? =
    (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

  private fun JsonObject.doubleOrNull(key: String): Double? =
    (get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull

  private fun JsonObject.intOrNull(key: String): Int? =
    (get(key) as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
}
