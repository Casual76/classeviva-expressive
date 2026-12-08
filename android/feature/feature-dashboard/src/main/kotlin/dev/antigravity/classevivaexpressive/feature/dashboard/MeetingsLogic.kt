package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.domain.model.MeetingBooking
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingSlot
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingTeacher
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectKeys
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// ─────────────────────────────────────────────────────────────────────────────
// COLLOQUI — logica pura (Wave 4-B)
// ─────────────────────────────────────────────────────────────────────────────

private val slotDayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ITALIAN)
private val slotShortDayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ITALIAN)

internal fun MeetingSlot.localDate(): LocalDate? = runCatching { LocalDate.parse(date.trim().take(10)) }.getOrNull()

private fun parseTime(raw: String?): LocalTime? {
  val value = raw?.trim()?.takeIf(String::isNotBlank) ?: return null
  return runCatching { LocalTime.parse(value.take(5)) }.getOrNull()
    ?: runCatching { LocalTime.parse(value.replace('.', ':').take(5)) }.getOrNull()
}

internal fun MeetingSlot.startLocalTime(): LocalTime? = parseTime(startTime)

internal fun MeetingSlot.endLocalTime(): LocalTime? = parseTime(endTime)

/** «Lunedì 5 ottobre»: il giorno per esteso, mai l'ISO del portale. */
internal fun MeetingSlot.dayLabel(): String =
  localDate()?.format(slotDayFormatter)?.replaceFirstChar { it.uppercase() } ?: date

/** «15:00 – 15:10». */
internal fun MeetingSlot.timeLabel(): String = buildString {
  append(startTime.trim())
  endTime?.trim()?.takeIf(String::isNotBlank)?.let { append(" – $it") }
}

/** La pillola di un orario: corta, perche' ne stanno parecchie su una riga. «Lun 5 ott · 15:00». */
internal fun MeetingSlot.pillLabel(): String {
  val day = localDate()?.format(slotShortDayFormatter)?.replaceFirstChar { it.uppercase() }?.replace(".", "")
  return listOfNotNull(day, startTime.trim().takeIf(String::isNotBlank)).joinToString(" · ")
}

/** Il giorno e l'ora in una riga, per i fogli e le conferme. */
internal fun MeetingSlot.meetingSlotLabel(): String =
  listOf(dayLabel(), timeLabel()).filter(String::isNotBlank).joinToString(" · ")

private val slotOrder = compareBy<MeetingSlot>({ it.localDate() ?: LocalDate.MAX }, { it.startLocalTime() ?: LocalTime.MAX })

/** I ricevimenti di un docente, con i suoi orari liberi in ordine. */
internal data class MeetingTeacherGroup(
  val teacherId: String,
  val name: String,
  val subject: String?,
  val slots: List<MeetingSlot>,
)

/**
 * Gli orari liberi divisi per docente: un docente una volta sola, con i suoi orari come pillole,
 * invece di una riga «PRENOTA» per ogni quarto d'ora. Prima chi riceve prima.
 */
internal fun groupSlotsByTeacher(slots: List<MeetingSlot>, teachers: List<MeetingTeacher>): List<MeetingTeacherGroup> {
  val byId = teachers.associateBy { it.id }
  return slots.filter(MeetingSlot::available)
    .groupBy { it.teacherId }
    .map { (teacherId, teacherSlots) ->
      val teacher = byId[teacherId]
      MeetingTeacherGroup(
        teacherId = teacherId,
        name = teacher?.name?.takeIf(String::isNotBlank) ?: "Docente",
        subject = teacher?.subject?.takeIf(String::isNotBlank),
        slots = teacherSlots.sortedWith(slotOrder),
      )
    }
    .sortedWith(compareBy<MeetingTeacherGroup>({ it.slots.firstOrNull()?.localDate() ?: LocalDate.MAX }, { it.name.lowercase() }))
}

/** Lo stato di una prenotazione come lo si legge, con il suo tono. */
internal data class MeetingStatus(val label: String, val tone: FluidTone)

internal fun meetingStatus(raw: String): MeetingStatus {
  val value = raw.trim().lowercase(Locale.ITALIAN)
  return when {
    value.isBlank() -> MeetingStatus("Prenotato", FluidTone.Success)
    "annull" in value || "cancel" in value || "rifiut" in value -> MeetingStatus("Annullato", FluidTone.Danger)
    "attesa" in value || "pending" in value || "wait" in value || "coda" in value -> MeetingStatus("In attesa", FluidTone.Warning)
    "conferm" in value || "confirm" in value || "booked" in value || "prenot" in value -> MeetingStatus("Confermato", FluidTone.Success)
    else -> MeetingStatus(raw.trim().replaceFirstChar { it.uppercase() }, FluidTone.Info)
  }
}

/** Il «pass» di un colloquio prenotato: tutto quello che serve per andarci, in una card. */
internal data class MeetingPass(
  val bookingId: String,
  val teacherName: String,
  val subject: String?,
  val dayLabel: String,
  val timeLabel: String,
  val location: String?,
  val queuePosition: String?,
  val status: MeetingStatus,
  val joinUrl: String?,
  /** Inizio e fine in millisecondi, per il calendario; null se il portale non da' una data leggibile. */
  val startEpochMillis: Long?,
  val endEpochMillis: Long?,
)

/** Senza un'ora di fine il colloquio dura quanto un ricevimento tipico. */
internal const val DefaultMeetingMinutes = 10L

internal fun meetingPass(booking: MeetingBooking, zone: ZoneId = ZoneId.systemDefault()): MeetingPass {
  val slot = booking.slot
  val start = slot.localDate()?.let { day -> slot.startLocalTime()?.let { day.atTime(it).atZone(zone) } }
  val end = start?.let { s ->
    slot.endLocalTime()?.let { s.toLocalDate().atTime(it).atZone(zone) }?.takeIf { it.isAfter(s) }
      ?: s.plusMinutes(DefaultMeetingMinutes)
  }
  return MeetingPass(
    bookingId = booking.id,
    teacherName = booking.teacher.name.ifBlank { "Docente" },
    subject = booking.teacher.subject?.takeIf(String::isNotBlank),
    dayLabel = slot.dayLabel(),
    timeLabel = slot.timeLabel(),
    location = slot.location?.trim()?.takeIf(String::isNotBlank),
    queuePosition = booking.bookingPosition?.trim()?.takeIf(String::isNotBlank),
    status = meetingStatus(booking.status),
    joinUrl = slot.joinUrl?.trim()?.takeIf { it.startsWith("http", ignoreCase = true) },
    startEpochMillis = start?.toInstant()?.toEpochMilli(),
    endEpochMillis = end?.toInstant()?.toEpochMilli(),
  )
}

/** Le prenotazioni dalla piu' vicina. */
internal fun sortedBookings(bookings: List<MeetingBooking>): List<MeetingBooking> =
  bookings.sortedWith(compareBy({ it.slot.localDate() ?: LocalDate.MAX }, { it.slot.startLocalTime() ?: LocalTime.MAX }))

/**
 * Il docente dei colloqui che insegna la materia [subjectKey], o quello che si chiama come uno dei
 * [teacherNames] della materia. Per la Scheda Materia: «Prenota colloquio» solo se c'e' davvero.
 */
internal fun findMeetingTeacher(
  teachers: List<MeetingTeacher>,
  subjectKey: String,
  teacherNames: Collection<String>,
): MeetingTeacher? {
  val wanted = teacherNames.map(::normalizePersonName).filter(String::isNotBlank).toSet()
  return teachers.firstOrNull { normalizePersonName(it.name) in wanted }
    ?: teachers.firstOrNull { teacher -> wanted.any { namesOverlap(it, normalizePersonName(teacher.name)) } }
    ?: teachers.firstOrNull { SubjectKeys.keyOf(it.subject) == subjectKey }
}

/** Un nome di persona senza maiuscole, accenti, titoli e punteggiatura. */
internal fun normalizePersonName(raw: String): String =
  SubjectKeys.normalize(raw).split(' ').filter { it.isNotBlank() && it !in PersonTitles }.joinToString(" ")

private val PersonTitles = setOf("prof", "prof.", "profssa", "professore", "professoressa", "dott", "dr", "ssa")

/** «Rossi Mario» e «Mario Rossi» sono la stessa persona; «Rossi» da solo anche, se e' l'unico cognome. */
private fun namesOverlap(first: String, second: String): Boolean {
  if (first.isBlank() || second.isBlank()) return false
  val a = first.split(' ').toSet()
  val b = second.split(' ').toSet()
  return a == b || (a.size == 1 && a.first() in b) || (b.size == 1 && b.first() in a)
}
