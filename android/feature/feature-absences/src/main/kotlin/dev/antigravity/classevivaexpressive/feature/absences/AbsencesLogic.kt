package dev.antigravity.classevivaexpressive.feature.absences

import dev.antigravity.classevivaexpressive.core.domain.math.AttendanceBudgetSnapshot
import dev.antigravity.classevivaexpressive.core.domain.math.AttendanceWarningRatio
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceCheck
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.classevivaexpressive.core.domain.model.AttachmentPayload
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.io.IOException
import java.io.InputStream
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Base64
import java.util.Locale
import kotlin.math.roundToInt

internal val italianLocale: Locale = Locale.forLanguageTag("it-IT")

/** Come si consulta lo storico. */
enum class AbsencesViewMode(val label: String) {
  Rows("Elenco"),
  Calendar("Calendario"),
}

/** Le assenze a cui si sta scrivendo la giustificazione: una, o tutte quelle giustificabili insieme. */
data class JustificationTarget(
  val absences: List<AbsenceRecord>,
  val reason: String = absences.singleOrNull()?.justificationReason.orEmpty(),
  val site: String? = null,
) {
  val blocked get() = absences.any { it.blocked }
  val isBatch: Boolean get() = absences.size > 1
  val ids: Set<String> get() = absences.mapTo(LinkedHashSet()) { it.id }
}

/** Il certificato scelto dall'utente, gia' letto e sotto il limite. */
class PickedAttachment(
  val fileName: String,
  val mimeType: String?,
  val bytes: ByteArray,
) {
  val sizeBytes: Int get() = bytes.size

  fun toPayload(): AttachmentPayload = AttachmentPayload(
    fileName = fileName,
    mimeType = mimeType,
    base64Content = Base64.getEncoder().encodeToString(bytes),
  )
}

/** Il limite di un allegato: un certificato e' una foto o un PDF di una pagina, 5 MB bastano e avanzano. */
internal const val MaxAttachmentBytes: Int = 5 * 1024 * 1024

internal class AttachmentTooLargeException : IOException("Il file supera i 5 MB: scegline uno più leggero.")

/**
 * Legge al piu' [limit] byte: un file piu' grande si ferma al primo byte di troppo invece di finire tutto in memoria.
 */
internal fun readBounded(input: InputStream, limit: Int = MaxAttachmentBytes): ByteArray {
  val out = java.io.ByteArrayOutputStream()
  val buffer = ByteArray(16 * 1024)
  var total = 0
  while (true) {
    val read = input.read(buffer)
    if (read < 0) break
    total += read
    if (total > limit) throw AttachmentTooLargeException()
    out.write(buffer, 0, read)
  }
  return out.toByteArray()
}

internal fun attachmentSizeLabel(bytes: Int): String = when {
  bytes >= 1024 * 1024 -> String.format(italianLocale, "%.1f MB", bytes / (1024.0 * 1024.0))
  bytes >= 1024 -> "${(bytes / 1024.0).roundToInt()} KB"
  else -> "$bytes B"
}

// ─── Liste ─────────────────────────────────────────────────────────────────

internal val AbsenceRecord.blocked get() = check == AbsenceCheck.UNKNOWN || check == AbsenceCheck.SENDING
internal fun AbsenceRecord.sameRow(other: AbsenceRecord) =
  id == other.id && date == other.date && type == other.type && source == other.source

/** Quelle che aspettano una giustificazione dall'app, dalla piu' recente. */
internal fun pendingAbsences(absences: List<AbsenceRecord>): List<AbsenceRecord> =
  absences.filter { !it.justified && it.canJustify }.sortedByDescending { it.date }

/** Tutto il resto, dalla piu' recente: lo storico non ripete quello che e' gia' in [pending]. */
internal fun absenceHistory(absences: List<AbsenceRecord>, pending: List<AbsenceRecord>): List<AbsenceRecord> {
  val pendingIds = pending.mapTo(HashSet()) { it.id }
  return absences.filterNot { it.id in pendingIds }.sortedByDescending { it.date }
}

/** Il filtro per tipo delle pillole: nessun tipo scelto vuol dire tutti. */
internal fun filterByType(absences: List<AbsenceRecord>, types: Set<AbsenceType>): List<AbsenceRecord> =
  if (types.isEmpty()) absences else absences.filter { it.type in types }

/** Quante registrazioni per tipo: i numeri sulle pillole. */
internal fun typeCounts(absences: List<AbsenceRecord>): Map<AbsenceType, Int> =
  AbsenceType.entries.associateWith { type -> absences.count { it.type == type } }

/** L'etichetta di una pillola: «Assenze 3», «Ritardi 1», «Uscite 0». */
internal fun typeChipLabel(type: AbsenceType, count: Int): String = when (type) {
  AbsenceType.ABSENCE -> "Assenze $count"
  AbsenceType.LATE -> "Ritardi $count"
  AbsenceType.EXIT -> "Uscite $count"
}

/** Dagli id delle pillole ai tipi; un id sconosciuto si ignora. */
internal fun typesFromFilterIds(ids: Set<String>): Set<AbsenceType> =
  ids.mapNotNullTo(LinkedHashSet()) { id -> AbsenceType.entries.firstOrNull { it.name == id } }

/** La riga dice il motivo solo quando c'e': nessuna frase di riempimento ripetuta su ogni riga. */
internal fun absenceRowMeta(absence: AbsenceRecord): String? =
  absence.justificationReason?.trim()?.takeIf { absence.justified && it.isNotEmpty() }

/** Le registrazioni di un giorno, nell'ordine dello storico. */
internal fun absencesOn(date: String, absences: List<AbsenceRecord>): List<AbsenceRecord> =
  absences.filter { it.date.take(10) == date.take(10) }

// ─── Calendario ────────────────────────────────────────────────────────────

/** Cosa e' successo in un giorno del calendario. */
data class AbsenceCalendarDay(
  val date: LocalDate,
  val absences: Int,
  val lates: Int,
  val exits: Int,
) {
  val count: Int get() = absences + lates + exits

  /** Il colore del segno: l'assenza vince sull'uscita, l'uscita sul ritardo. */
  val dominant: AbsenceType
    get() = when {
      absences > 0 -> AbsenceType.ABSENCE
      exits > 0 -> AbsenceType.EXIT
      else -> AbsenceType.LATE
    }

  /** Per TalkBack: «1 assenza, 1 ritardo». */
  val description: String
    get() = listOfNotNull(
      absences.takeIf { it > 0 }?.let { if (it == 1) "1 assenza" else "$it assenze" },
      lates.takeIf { it > 0 }?.let { if (it == 1) "1 ritardo" else "$it ritardi" },
      exits.takeIf { it > 0 }?.let { if (it == 1) "1 uscita" else "$it uscite" },
    ).joinToString(", ")
}

/** I segni del calendario, un giorno per data; le date illeggibili restano fuori. */
internal fun absenceCalendarDays(absences: List<AbsenceRecord>): Map<LocalDate, AbsenceCalendarDay> =
  absences
    .mapNotNull { record -> parseDate(record.date)?.let { it to record.type } }
    .groupBy({ it.first }, { it.second })
    .mapValues { (date, types) ->
      AbsenceCalendarDay(
        date = date,
        absences = types.count { it == AbsenceType.ABSENCE },
        lates = types.count { it == AbsenceType.LATE },
        exits = types.count { it == AbsenceType.EXIT },
      )
    }

// ─── «Cosa ho perso» ───────────────────────────────────────────────────────

/** Una lezione persa: la materia e l'argomento, se il docente l'ha scritto. */
data class MissedLesson(
  val subject: String,
  val topic: String?,
  val time: String,
)

/** Quello che e' successo in classe il giorno di un'assenza, dai dati gia' in cache. */
data class MissedDay(
  val date: String,
  val lessons: List<MissedLesson> = emptyList(),
  val homeworks: List<Homework> = emptyList(),
  val materials: List<MaterialItem> = emptyList(),
) {
  val isEmpty: Boolean get() = lessons.isEmpty() && homeworks.isEmpty() && materials.isEmpty()
}

/**
 * Lezioni, compiti assegnati e materiali condivisi in [date]. Due ore della stessa materia con lo stesso argomento
 * sono una riga sola: «Matematica — Derivate» due volte non dice niente di piu'.
 */
internal fun missedOnDay(
  date: String,
  lessons: List<Lesson>,
  homeworks: List<Homework>,
  materials: List<MaterialItem>,
): MissedDay {
  val day = date.take(10)
  val dayLessons = lessons
    .filter { it.date.take(10) == day }
    .sortedBy { it.time }
    .map { MissedLesson(subject = it.subject.trim(), topic = it.topic?.trim()?.takeIf(String::isNotBlank), time = it.time) }
    .distinctBy { it.subject.lowercase(italianLocale) to it.topic?.lowercase(italianLocale) }
  val dayHomeworks = homeworks
    .filter { (it.assignedDate ?: it.createdAt)?.take(10) == day }
    .distinctBy { it.id }
  val dayMaterials = materials
    .filter { it.sharedAt.take(10) == day }
    .distinctBy { it.id }
  return MissedDay(date = day, lessons = dayLessons, homeworks = dayHomeworks, materials = dayMaterials)
}

// ─── Giustificazione multipla ──────────────────────────────────────────────

/** Com'e' andato un invio di piu' giustificazioni, una alla volta. */
data class BatchJustificationOutcome(
  val succeeded: List<AbsenceRecord>,
  val failed: List<Pair<AbsenceRecord, String>>,
) {
  val allSucceeded: Boolean get() = failed.isEmpty()

  /** «3 giustificate», «1 giustificata · 2 non riuscite: …». */
  val summary: String
    get() {
      val ok = succeeded.size
      val ko = failed.size
      val okText = if (ok == 1) "1 giustificata" else "$ok giustificate"
      if (ko == 0) return okText
      val koText = if (ko == 1) "1 non riuscita" else "$ko non riuscite"
      val reason = failed.first().second
      return if (ok == 0) "Nessuna giustificata: $reason" else "$okText · $koText: $reason"
    }
}

/** Le assenze che «Giustifica tutte» invia: compare solo da due in su. */
internal fun justifiableInBatch(pending: List<AbsenceRecord>): List<AbsenceRecord> =
  pending.filter { !it.justified && it.canJustify && !it.blocked }.takeIf { it.size >= 2 }.orEmpty()

internal fun justificationTitle(target: JustificationTarget): String =
  if (target.isBatch) {
    "Giustifica ${target.absences.size} registrazioni"
  } else {
    "Giustifica ${absenceLabel(target.absences.first().type).lowercase(italianLocale)}"
  }

/** «Assenza · Lun 3 nov 2026», o per tante: «3 registrazioni: 3 nov 2026 · 5 nov 2026 · 10 nov 2026». */
internal fun justificationSummary(target: JustificationTarget): String {
  if (!target.isBatch) {
    val absence = target.absences.first()
    return "${absenceKindLabel(absence)} · ${absence.date.toRowDate()}"
  }
  val dates = target.absences.sortedBy { it.date }.joinToString(" · ") { it.date.toReadableDate() }
  return "${target.absences.size} registrazioni: $dates"
}

// ─── Testi ─────────────────────────────────────────────────────────────────

internal val JustificationReasonPresets = listOf(
  "Malattia",
  "Motivi di famiglia",
  "Visita medica",
  "Trasporti",
  "Motivi personali",
)

internal fun absenceLabel(type: AbsenceType): String = when (type) {
  AbsenceType.ABSENCE -> "Assenza"
  AbsenceType.LATE -> "Ritardo"
  AbsenceType.EXIT -> "Uscita anticipata"
}

/** Il tipo leggibile su una riga: «Assenza», «Ritardo · 2ª ora», «Uscita · 4ª ora». */
internal fun absenceKindLabel(absence: AbsenceRecord): String {
  val hour = absence.hours?.takeIf { it > 0 }
  return when (absence.type) {
    AbsenceType.ABSENCE -> "Assenza"
    AbsenceType.LATE -> if (hour != null) "Ritardo · ${hour}ª ora" else "Ritardo"
    AbsenceType.EXIT -> if (hour != null) "Uscita · ${hour}ª ora" else "Uscita"
  }
}

internal fun hoursLabel(type: AbsenceType, hour: Int): String = when (type) {
  AbsenceType.ABSENCE -> if (hour == 1) "1 ora di assenza" else "$hour ore di assenza"
  // L'ora di lezione, non l'ora dell'orologio: "Ingresso alla 3" si leggeva come le tre.
  AbsenceType.LATE -> "Ingresso alla ${hour}ª ora"
  AbsenceType.EXIT -> "Uscita alla ${hour}ª ora"
}

/** Lo stato di una registrazione, detto una volta (nel dettaglio), non su ogni riga. */
internal fun absenceStatusLabel(absence: AbsenceRecord): String = when {
  absence.blocked -> "Da verificare"
  absence.justified -> absence.justifiedLabel()
  absence.canJustify -> "Da giustificare"
  else -> "Solo portale"
}

/** Un ritardo e' «giustificato», un'assenza e un'uscita «giustificata». */
private fun AbsenceRecord.justifiedLabel(): String = if (type == AbsenceType.LATE) "Giustificato" else "Giustificata"

internal fun absenceTone(absence: AbsenceRecord): FluidTone = when {
  absence.justified -> FluidTone.Neutral
  absence.type == AbsenceType.ABSENCE -> FluidTone.Danger
  else -> FluidTone.Warning
}

/** Il dettaglio di una registrazione: stato, ora, motivo e quando e' stata giustificata. */
internal fun absenceDetailLines(absence: AbsenceRecord): List<String> = listOfNotNull(
  absenceStatusLabel(absence),
  absence.hours?.takeIf { it > 0 }?.let { hoursLabel(absence.type, it) },
  absence.justificationReason?.takeIf(String::isNotBlank)?.let { "Motivo: $it" },
  absence.justificationDate?.takeIf(String::isNotBlank)?.let { "${absence.justifiedLabel()} il ${it.toReadableDate()}" },
  if (!absence.justified && !absence.canJustify) "Si giustifica dal portale della scuola." else null,
)

/** Il titolo del dettaglio: «Assenza del 17 nov 2026». */
internal fun absenceDetailTitle(absence: AbsenceRecord): String =
  "${absenceLabel(absence.type)} del ${absence.date.toReadableDate()}"

/** «42 / 248 ore»: le ore perse stimate sul limite del 25%. */
internal fun budgetHeadline(budget: AttendanceBudgetSnapshot): String =
  "${budget.estimatedHoursMissed.roundToInt()} / ${budget.estimatedAnnualHoursLimit.roundToInt()} ore"

internal fun budgetStatusLabel(budget: AttendanceBudgetSnapshot): String = when {
  budget.isCritical -> "Oltre il 25% stimato"
  budget.isWarning -> "Da tenere d'occhio"
  else -> "Nella norma"
}

/**
 * La stima usa l'orario tipico e un numero fisso di settimane, e non sa delle deroghe: da quando si avvicina alla soglia
 * lo si dice, perche' un «oltre» non sembri una bocciatura decisa.
 */
internal fun budgetNote(budget: AttendanceBudgetSnapshot): String? =
  "Il conto ufficiale è della scuola, che può concedere deroghe.".takeIf { budget.isWarning || budget.isCritical }

internal fun budgetTone(budget: AttendanceBudgetSnapshot): FluidTone = when {
  budget.isCritical -> FluidTone.Danger
  budget.isWarning -> FluidTone.Warning
  else -> FluidTone.Success
}

/** La soglia d'attenzione in ore: il 15% del monte ore. */
internal fun budgetWarningHours(budget: AttendanceBudgetSnapshot): Float =
  (budget.estimatedAnnualTotalHours * AttendanceWarningRatio).toFloat()

/** «Più frequente: Lunedì», dal giorno ISO della settimana. */
internal fun weekdayHotspotLabel(isoDay: Int): String {
  val name = DayOfWeek.of(isoDay.coerceIn(1, 7)).getDisplayName(TextStyle.FULL, italianLocale)
  return "Più frequente: ${name.replaceFirstChar { it.titlecase(italianLocale) }}"
}

internal fun parseDate(value: String): LocalDate? = runCatching { LocalDate.parse(value.take(10)) }.getOrNull()

/** «3 nov 2026». */
internal fun String.toReadableDate(): String {
  val parsed = parseDate(this) ?: return this
  return parsed.format(DateTimeFormatter.ofPattern("d MMM yyyy", italianLocale))
}

/** «Lun 3 nov 2026»: la data di una riga, col giorno della settimana. */
internal fun String.toRowDate(): String {
  val parsed = parseDate(this) ?: return this
  return parsed.format(DateTimeFormatter.ofPattern("EEE d MMM yyyy", italianLocale))
    .replaceFirstChar { it.titlecase(italianLocale) }
}
