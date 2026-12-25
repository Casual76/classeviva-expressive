package dev.antigravity.classevivaexpressive.wear

import dev.antigravity.classevivaexpressive.core.domain.model.toJustifyLabel
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearCodec
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearEvents
import dev.antigravity.classevivaexpressive.core.domain.wear.WearGradeEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearGradesPayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearLessonEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearNoticeboardPayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearSchedulePayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearScope
import dev.antigravity.classevivaexpressive.core.domain.wear.WearSyncPayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskKind
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTasksPayload
import dev.antigravity.fluidengine.wear.sync.FluidWearDelivery
import dev.antigravity.fluidengine.wear.sync.FluidWearDeliveryState
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Tutto quello che il telefono ha pubblicato, letto una volta: le quattro chiavi sintetiche così come sono e le tre
 * ricche già decodificate. Un payload vuoto o rotto diventa `null`, mai un'eccezione.
 */
data class SchoolWearSnapshot(
  val lesson: FluidWearStatus? = null,
  val average: FluidWearStatus? = null,
  val nextUp: FluidWearStatus? = null,
  val noticeboard: FluidWearStatus? = null,
  val schedule: WearSchedulePayload? = null,
  val tasks: WearTasksPayload? = null,
  /** Quando il telefono ha pubblicato [tasks] (il suo orologio): serve a capire se una ricevuta è già superata. */
  val tasksUpdatedAtMillis: Long? = null,
  val grades: WearGradesPayload? = null,
  val signedOut: Boolean = false,
  val showGrades: Boolean = true,
  val requests: WearNoticeboardPayload? = null,
  val toJustify: Int? = null,
  val todayHomework: Int? = null,
  val openTasksCount: Int? = null,
  val updatedAtMillis: Long? = null,
  val nextBoundaryMillis: Long? = null,
  val scheduleStale: Boolean = false,
  val sync: WearSyncPayload? = null,
) {
  /** Vero se il telefono non ha ancora pubblicato niente di utile. */
  val isEmpty: Boolean
    get() = lesson == null && average == null && nextUp == null && noticeboard == null &&
      schedule == null && tasks == null && grades == null && !scheduleStale && requests == null && toJustify == null

  companion object {
    val Empty: SchoolWearSnapshot = SchoolWearSnapshot()
  }
}

/** L'anello sul bordo per la lezione in corso: che avanza col tempo ([startMillis]) o fermo a [fixedPositionMs]. */
data class LessonRing(
  val durationMs: Long,
  val startMillis: Long?,
  val fixedPositionMs: Long = 0L,
) {
  val running: Boolean get() = startMillis != null

  fun positionAt(nowMillis: Long): Long =
    startMillis?.let { (nowMillis - it).coerceIn(0L, durationMs) } ?: fixedPositionMs.coerceIn(0L, durationMs)
}

/**
 * La logica dell'orologio senza Android: dagli stati del ponte a ciò che le schermate scrivono. Ogni funzione è pura e
 * provata su JVM (`WearStateMapperTest`).
 */
object WearStateMapper {

  /** Gli eventi del polso che riguardano un compito. */
  val HomeworkEventTypes: Set<String> = setOf(SchoolWearEvents.MarkHomeworkDone, SchoolWearEvents.UndoHomeworkDone)

  const val StaleText: String = "Non aggiornato"
  const val QueuedText: String = "In coda…"

  fun snapshot(statuses: Map<String, FluidWearStatus>, now: Long = System.currentTimeMillis()): SchoolWearSnapshot =
    WatchSnapshotDecoder().snapshot(statuses, now)

  fun updatedLabel(
    snapshot: SchoolWearSnapshot, zone: ZoneId = ZoneId.systemDefault(), now: Long = System.currentTimeMillis(),
  ): String? {
    val update = snapshot.updatedAtMillis?.let { Instant.ofEpochMilli(it).atZone(zone) } ?: return null
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    val day = when (update.toLocalDate()) {
      today -> ""
      today.minusDays(1) -> " ieri"
      else -> " il " + update.format(shortDate).replace(".", "")
    }
    return "Aggiornato$day alle ${update.format(ClockFormat)}"
  }

  private val ClockFormat = DateTimeFormatter.ofPattern("HH:mm", Locale.ITALIAN)

  /** Indicizza la coda una volta per modifica, indipendentemente dal numero di righe visibili. */
  fun homeworkDeliveries(deliveries: List<FluidWearDelivery>, scope: WearScope?): Map<String, FluidWearDelivery> =
    buildMap {
      for (delivery in deliveries) {
        val event = delivery.event
        if (event.type !in HomeworkEventTypes) continue
        if (scope == null) {
          put(event.payload, delivery)
        } else {
          val change = SchoolWearCodec.decodeChange(event.payload) ?: continue
          if (change.scope == scope) put(change.homeworkId, delivery)
        }
      }
    }

  fun latestHomeworkDelivery(
    homeworkId: String, deliveries: List<FluidWearDelivery>, scope: WearScope? = null,
  ): FluidWearDelivery? = homeworkDeliveries(deliveries, scope)[homeworkId]

  /**
   * Lo stato di consegna dell'ultimo tocco sul compito [homeworkId]: `null` se non è mai stato toccato dal polso,
   * altrimenti «In coda», «Registrato», «Non registrato» o «Scaduto».
   */
  fun homeworkDeliveryState(homeworkId: String, deliveries: List<FluidWearDelivery>): FluidWearDeliveryState? =
    latestHomeworkDelivery(homeworkId, deliveries)?.state

  /**
   * Le ricevute chiuse spariscono quando il telefono ha già ripubblicato i compiti
   * dopo la chiusura. Da lì in poi vale il dato del telefono.
   */
  fun visibleReceipt(delivery: FluidWearDelivery?, payloadUpdatedAtMillis: Long?): FluidWearDeliveryState? {
    delivery ?: return null
    if (delivery.state != FluidWearDeliveryState.Queued && isSuperseded(delivery, payloadUpdatedAtMillis)) return null
    return delivery.state
  }

  /**
   * Se il compito è fatto, contando anche il tocco al polso non ancora confermato: un tocco «In coda» o appena
   * «Registrato» vince sul dato del telefono finché il telefono non lo ripubblica; uno rifiutato o scaduto no.
   */
  fun isHomeworkDone(entry: WearTaskEntry, delivery: FluidWearDelivery?, payloadUpdatedAtMillis: Long?): Boolean {
    delivery ?: return entry.done
    val wantsDone = delivery.event.type == SchoolWearEvents.MarkHomeworkDone
    return when (delivery.state) {
      FluidWearDeliveryState.Queued -> wantsDone
      FluidWearDeliveryState.Registered -> if (isSuperseded(delivery, payloadUpdatedAtMillis)) entry.done else wantsDone
      FluidWearDeliveryState.Refused, FluidWearDeliveryState.Expired -> entry.done
    }
  }

  /** L'evento da accodare toccando un compito che ora è [currentlyDone]. */
  fun toggleEventType(currentlyDone: Boolean): String =
    if (currentlyDone) SchoolWearEvents.UndoHomeworkDone else SchoolWearEvents.MarkHomeworkDone

  /** La parola della ricevuta, come la legge il polso. */
  fun receiptLabel(state: FluidWearDeliveryState?): String? = when (state) {
    null -> null
    FluidWearDeliveryState.Queued -> QueuedText
    else -> state.label
  }

  /** L'avviso appena toccato un compito. */
  fun enqueuedToast(markedDone: Boolean): String = if (markedDone) "Segnato come fatto" else "Segnato da fare"

  /** L'avviso quando la ricevuta del telefono chiude un tocco; `null` finché è in coda. */
  fun settledToast(delivery: FluidWearDelivery): String? = when (delivery.state) {
    FluidWearDeliveryState.Queued -> null
    FluidWearDeliveryState.Registered -> "Registrato sul telefono"
    FluidWearDeliveryState.Refused -> "Non registrato dal telefono"
    FluidWearDeliveryState.Expired -> "Richiesta scaduta"
  }

  const val ScopeChanged = "Invio interrotto. Account o anno cambiato"

  fun refreshLabel(delivery: FluidWearDelivery, sync: WearSyncPayload?, statuses: Map<String, FluidWearStatus>): String {
    if (sync?.requestId == delivery.event.id) {
      if (sync.signedOut) return "Accedi nell’app sul telefono"
      if (sync.versions.isNotEmpty() && sync.versions.all { (key, time) ->
          (statuses[key]?.updatedAtMillis ?: Long.MIN_VALUE) >= time
        }) return "Dati aggiornati"
    }
    return when (delivery.state) {
      FluidWearDeliveryState.Queued -> "Richiesta in coda"
      FluidWearDeliveryState.Registered -> "Richiesta ricevuta dal telefono"
      FluidWearDeliveryState.Refused -> "Aggiornamento non riuscito"
      FluidWearDeliveryState.Expired -> "Richiesta scaduta"
    }
  }

  private fun isSuperseded(delivery: FluidWearDelivery, payloadUpdatedAtMillis: Long?): Boolean {
    val closedAt = delivery.settledAtMillis ?: return false
    return payloadUpdatedAtMillis != null && payloadUpdatedAtMillis > closedAt
  }

  // --- Lezione ---

  /** L'anello della lezione in corso: dagli orari dell'orario di oggi, o dall'avanzamento della chiave `lezione`. */
  fun lessonRing(snapshot: SchoolWearSnapshot, nowMillis: Long): LessonRing? {
    if (snapshot.staleSchedule(nowMillis)) return null
    val start = snapshot.schedule?.currentLessonStartMillis
    val end = snapshot.schedule?.currentLessonEndMillis
    if (start != null && end != null && end > start && nowMillis in start until end) {
      return LessonRing(durationMs = end - start, startMillis = start)
    }
    val lesson = snapshot.lesson ?: return null
    if (lesson.isStale(nowMillis)) return null
    val progress = lesson.progress?.coerceIn(0f, 1f) ?: return null
    return LessonRing(durationMs = RingScale, startMillis = null, fixedPositionMs = (progress * RingScale).toLong())
  }

  /** L'avanzamento 0..1 della lezione in corso, o `null`. */
  fun lessonProgress(snapshot: SchoolWearSnapshot, nowMillis: Long): Float? =
    lessonRing(snapshot, nowMillis)?.let { it.positionAt(nowMillis).toFloat() / it.durationMs }

  /** «Adesso» se c'è una lezione in corso, altrimenti «Prossima». */
  fun lessonHeading(snapshot: SchoolWearSnapshot, nowMillis: Long): String =
    if (lessonRing(snapshot, nowMillis)?.running == true) {
      "Adesso"
    } else {
      "Prossima"
    }

  /** La riga sotto uno stato: il suo dettaglio, o «Non aggiornato» quando è vecchio. */
  fun statusDetail(status: FluidWearStatus?, nowMillis: Long): String? {
    status ?: return null
    return if (status.isStale(nowMillis)) StaleText else status.detail
  }

  // --- Righe della Home ---

  fun scheduleSubtitle(schedule: WearSchedulePayload?): String {
    schedule ?: return "Non ancora sincronizzato"
    schedule.lessons.firstOrNull { it.live }?.let { return "Ora: ${it.subject}" }
    val count = schedule.lessons.size
    return if (count == 0) "Nessuna lezione" else plural(count, "lezione", "lezioni")
  }

  fun tasksSubtitle(tasks: WearTasksPayload?, nextUp: FluidWearStatus? = null, count: Int? = null): String {
    if (tasks == null) {
      return nextUp?.let { listOfNotNull(dueValue(it.value).takeIf(String::isNotBlank), it.detail).joinToString(" · ") }
        ?.takeIf(String::isNotBlank) ?: "Non ancora sincronizzato"
    }
    val open = tasks.items.filterNot { it.done }
    val totals = tasks.counts.takeIf { it.isNotEmpty() }
    if (totals == null && count != null && count > open.size) return "$count in scadenza"
    val homework = totals?.sumOf { it.homework } ?: open.count { it.kind == WearTaskKind.HOMEWORK }
    val assessments = totals?.sumOf { it.assessments } ?: open.count { it.kind == WearTaskKind.ASSESSMENT }
    val events = totals?.sumOf { it.events } ?: open.count { it.kind == WearTaskKind.EVENT }
    val parts = buildList {
      if (homework > 0) add(plural(homework, "compito", "compiti"))
      if (assessments > 0) add(plural(assessments, "verifica", "verifiche"))
      if (events > 0) add(plural(events, "evento", "eventi"))
    }
    return if (parts.isEmpty()) "Niente in scadenza" else parts.joinToString(" · ")
  }

  fun gradesSubtitle(grades: WearGradesPayload?, average: FluidWearStatus? = null): String {
    val avg = formatAverage(grades?.overallAverage) ?: average?.value?.takeIf { it.isNotBlank() && it != "—" }
    val count = grades?.grades?.size
    val parts = listOfNotNull(
      avg?.let { "Media $it" },
      count?.takeIf { it > 0 }?.let { plural(it, "voto", "voti") },
    )
    return when {
      parts.isNotEmpty() -> parts.joinToString(" · ")
      grades != null -> "Nessun voto"
      else -> "Non ancora sincronizzato"
    }
  }

  fun noticeboardSubtitle(
    noticeboard: FluidWearStatus, nowMillis: Long, requests: WearNoticeboardPayload? = null,
  ): String {
    if (noticeboard.isStale(nowMillis)) return StaleText
    if (requests != null) return requestCounts(requests, noticeboard)
    unreadDetail(noticeboard)?.let { return it }
    val unread = noticeboard.value.takeIf { it.isNotBlank() && it != "0" && it != "—" }?.let { if (it == "1") "1 non letta" else "$it non lette" }
    return listOfNotNull(unread, noticeboard.detail).joinToString(" · ").ifBlank { "Nessuna novità" }
  }

  // --- Righe delle liste ---

  /**
   * La riga da cui parte Orario, contando il titolo come riga 0: la lezione in corso o, in un'ora buca, la prossima.
   * Prima della prima lezione si parte dal titolo.
   */
  fun scheduleStart(snapshot: SchoolWearSnapshot): Int {
    val schedule = snapshot.schedule ?: return 0
    val live = schedule.lessons.indexOfFirst { it.live }
    if (live >= 0) return live + 1
    if (schedule.date == null) return 0
    val next = schedule.lessons.indexOfFirst { it.startTime == snapshot.lesson?.value }
    return if (next > 0) next + 1 else 0
  }

  fun lessonSubtitle(entry: WearLessonEntry): String =
    listOfNotNull("${entry.startTime}–${entry.endTime}", entry.room?.takeIf(String::isNotBlank),
      entry.predictionLabel()).joinToString(" · ")

  fun taskSubtitle(entry: WearTaskEntry, receipt: FluidWearDeliveryState?): String {
    val lead = receiptLabel(receipt) ?: entry.subject?.takeIf(String::isNotBlank) ?: kindLabel(entry.kind)
    return listOfNotNull(lead, entry.dueDate.takeIf(String::isNotBlank)?.let { relativeDate(it) }).joinToString(" · ")
  }

  fun gradeSubtitle(entry: WearGradeEntry): String =
    listOfNotNull(entry.date.takeIf(String::isNotBlank)?.let { raw ->
      runCatching { LocalDate.parse(raw.take(10)).format(shortDate).replace(".", "") }.getOrDefault(raw)
    }, entry.type?.takeIf(String::isNotBlank)).joinToString(" · ")

  private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.ITALIAN)

  fun averageLabel(period: String?) = when (period?.trim()?.lowercase(Locale.ITALIAN)) {
    "anno scolastico" -> "Media annua"
    "primo quadrimestre", "1° quadrimestre" -> "Media · 1° quadr."
    "secondo quadrimestre", "2° quadrimestre" -> "Media · 2° quadr."
    null, "" -> "Media"
    else -> "Media · $period"
  }

  fun taskHeading(entry: WearTaskEntry): String = listOfNotNull(
    entry.dueDate.takeIf(String::isNotBlank)?.let { relativeDate(it) },
    entry.subject?.takeIf(String::isNotBlank) ?: kindLabel(entry.kind),
  ).joinToString(" · ")

  /** Il testo della scadenza. Se il registro lo lascia vuoto resta il tipo, o «Da fare» quando il tipo è già nel titolo. */
  fun taskText(entry: WearTaskEntry): String =
    entry.title.ifBlank { if (entry.subject.isNullOrBlank()) "Da fare" else kindLabel(entry.kind) }

  /** Sulla Tile la materia prende il posto di «Verifica»: lo dice la riga sotto, se il testo non lo dice già da solo. */
  fun tileTaskText(entry: WearTaskEntry): String {
    val text = taskText(entry)
    val told = entry.kind != WearTaskKind.ASSESSMENT || entry.subject.isNullOrBlank() || AssessmentWord.containsMatchIn(text)
    return if (told) text else "${kindLabel(entry.kind)}: $text"
  }

  private val AssessmentWord = Regex("""\b(verific(a|he)|interrogazion[ei])\b""", RegexOption.IGNORE_CASE)

  fun assessmentLabel(entry: WearTaskEntry): String =
    if (entry.title.contains("interrogazion", ignoreCase = true)) "Interrogazione" else "Prossima verifica"

  fun tasksSummary(snapshot: SchoolWearSnapshot, date: LocalDate = LocalDate.now()): String {
    val today = snapshot.todayHomework
    val count = snapshot.openTasksCount
    if (today == null || count == null) return tasksSubtitle(snapshot.tasks, snapshot.nextUp, count)
    if (count == 0) return snapshot.tasks?.let { tasksSubtitle(it) } ?: "Niente in scadenza"
    val due = if (today > 0) "$today per oggi" else {
      val isoDay = date.toString()
      val next = snapshot.tasks?.counts?.asSequence()?.filter { it.homework > 0 && it.date > isoDay }?.minByOrNull { it.date }
      if (next == null) "Nessuno per oggi" else "${next.homework} per ${relativeDate(next.date, date).lowercase(Locale.ITALIAN)}"
    }
    return plural(count, "compito", "compiti") + " da fare\n$due"
  }

  /** Alcune si giustificano solo sul sito: la pagina Assenze del telefono dice quali. */
  fun absenceLabel(count: Int) = toJustifyLabel(count) + "\nApri Assenze sul telefono"

  fun boardSummary(snapshot: SchoolWearSnapshot, now: Long): String {
    val requests = snapshot.requests
    if (requests == null) return snapshot.noticeboard?.let { noticeboardSubtitle(it, now) } ?: FirstRun
    return requestCounts(requests, snapshot.noticeboard?.takeUnless { it.isStale(now) })
  }

  // Anche i telefoni precedenti distinguono note e circolari nella chiave breve.
  // Se le due chiavi non sono ancora allineate, il totale resta generico.
  private fun unreadDetail(board: FluidWearStatus): String? {
    val parts = board.detail?.split(" · ") ?: return null
    if (!parts.all { unreadPart.matches(it) }) return null
    return parts.joinToString("\n") { "$it da leggere" }
  }

  private val unreadPart = Regex("""\d+ (circolare|circolari|nota|note)""")

  private fun requestCounts(requests: WearNoticeboardPayload, board: FluidWearStatus?): String =
    listOfNotNull(
      requests.signatures.takeIf { it > 0 }?.let { "$it da firmare" },
      requests.joins.takeIf { it > 0 }?.let { plural(it, "adesione", "adesioni") },
      requests.unread.takeIf { it > 0 }?.let { total ->
        board?.takeIf { it.value == total.toString() }?.let(::unreadDetail) ?: "$total da leggere"
      },
    ).joinToString("\n").ifBlank { "Tutto letto" }

  fun lessonDetail(entry: WearLessonEntry): String =
    listOfNotNull(
      entry.room?.takeIf(String::isNotBlank)?.let { if (it.first().isDigit()) "Aula $it" else it },
      "fino alle ${entry.endTime.removeSuffix(":00").toIntOrNull() ?: entry.endTime}",
      entry.predictionLabel(),
    ).joinToString(" · ")

  fun kindLabel(kind: WearTaskKind): String = when (kind) {
    WearTaskKind.HOMEWORK -> "Compito"
    WearTaskKind.ASSESSMENT -> "Verifica"
    WearTaskKind.EVENT -> "Evento"
  }

  /** Una media all'italiana, senza zeri inutili: 8.3 → «8,3», 7.856 → «7,86», 8.0 → «8». */
  fun formatAverage(value: Double?): String? {
    value ?: return null
    if (value.isNaN() || value.isInfinite()) return null
    return String.format(Locale.ITALY, "%.2f", value).trimEnd('0').trimEnd(',')
  }

  private fun plural(count: Int, one: String, many: String): String = if (count == 1) "1 $one" else "$count $many"

  /** La scala dell'anello quando l'avanzamento arriva già come frazione. */
  private const val RingScale: Long = 1_000L
}

internal fun SchoolWearSnapshot.staleSchedule(now: Long) =
  scheduleStale || lesson?.isStale(now) == true

/** Il telefono precedente aggiungeva l'ora di fine anche al dettaglio dell'aula. */
internal fun FluidWearStatus.roomDetail() = detail?.split(" · ")
  ?.filterNot { it.equals("fino alle $value", ignoreCase = true) || it == "In corso" }
  ?.joinToString(" · ")?.takeIf(String::isNotBlank)

internal fun SchoolWearSnapshot.lessonTime(): String? {
  val time = lesson?.value?.takeUnless { it.isBlank() || it == "—" } ?: return null
  return if (schedule?.currentLessonEndMillis != null || lesson.progress != null) "Fino alle $time" else "Alle $time"
}

internal fun WearLessonEntry.predictionLabel() = when {
  uncertain -> "Da confermare"
  fromTemplate -> "Orario tipo"
  else -> null
}
