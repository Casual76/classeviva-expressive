package dev.antigravity.classevivaexpressive.wear

import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearCodec
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearEvents
import dev.antigravity.classevivaexpressive.core.domain.wear.SchoolWearKeys
import dev.antigravity.classevivaexpressive.core.domain.wear.WearGradeEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearGradesPayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearLessonEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearSchedulePayload
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskEntry
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTaskKind
import dev.antigravity.classevivaexpressive.core.domain.wear.WearTasksPayload
import dev.antigravity.fluidengine.wear.sync.FluidWearDelivery
import dev.antigravity.fluidengine.wear.sync.FluidWearDeliveryState
import dev.antigravity.fluidengine.wear.sync.FluidWearStatus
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
) {
  /** Vero se il telefono non ha ancora pubblicato niente di utile. */
  val isEmpty: Boolean
    get() = lesson == null && average == null && nextUp == null && noticeboard == null &&
      schedule == null && tasks == null && grades == null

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

  /** Gli eventi del polso che riguardano un compito (il `payload` è l'id del compito). */
  val HomeworkEventTypes: Set<String> = setOf(SchoolWearEvents.MarkHomeworkDone, SchoolWearEvents.UndoHomeworkDone)

  const val StaleText: String = "Non aggiornato"
  const val QueuedText: String = "In coda…"

  fun snapshot(statuses: Map<String, FluidWearStatus>): SchoolWearSnapshot {
    val tasksStatus = statuses[SchoolWearKeys.OpenTasks]
    return SchoolWearSnapshot(
      lesson = statuses[SchoolWearKeys.Lesson],
      average = statuses[SchoolWearKeys.Average],
      nextUp = statuses[SchoolWearKeys.NextUp],
      noticeboard = statuses[SchoolWearKeys.Noticeboard],
      schedule = SchoolWearCodec.decodeSchedule(statuses[SchoolWearKeys.TodaySchedule]?.detail),
      tasks = SchoolWearCodec.decodeTasks(tasksStatus?.detail),
      tasksUpdatedAtMillis = tasksStatus?.updatedAtMillis,
      grades = SchoolWearCodec.decodeGrades(statuses[SchoolWearKeys.RecentGrades]?.detail),
    )
  }

  // --- Ricevute dei compiti ---

  /** L'ultimo evento del polso per il compito [homeworkId] (la coda è nell'ordine in cui gli eventi sono stati salvati). */
  fun latestHomeworkDelivery(homeworkId: String, deliveries: List<FluidWearDelivery>): FluidWearDelivery? =
    deliveries.lastOrNull { it.event.type in HomeworkEventTypes && it.event.payload == homeworkId }

  /**
   * Lo stato di consegna dell'ultimo tocco sul compito [homeworkId]: `null` se non è mai stato toccato dal polso,
   * altrimenti «In coda», «Registrato», «Non registrato» o «Scaduto».
   */
  fun homeworkDeliveryState(homeworkId: String, deliveries: List<FluidWearDelivery>): FluidWearDeliveryState? =
    latestHomeworkDelivery(homeworkId, deliveries)?.state

  /**
   * La ricevuta da mostrare sotto il compito. Una «Registrato» sparisce quando il telefono ha già ripubblicato i compiti
   * dopo averla data ([payloadUpdatedAtMillis] più nuovo della chiusura): da lì in poi parla il dato del telefono.
   */
  fun visibleReceipt(delivery: FluidWearDelivery?, payloadUpdatedAtMillis: Long?): FluidWearDeliveryState? {
    delivery ?: return null
    if (delivery.state == FluidWearDeliveryState.Registered && isSuperseded(delivery, payloadUpdatedAtMillis)) return null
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

  private fun isSuperseded(delivery: FluidWearDelivery, payloadUpdatedAtMillis: Long?): Boolean {
    val closedAt = delivery.settledAtMillis ?: return false
    return payloadUpdatedAtMillis != null && payloadUpdatedAtMillis > closedAt
  }

  // --- Lezione ---

  /** L'anello della lezione in corso: dagli orari dell'orario di oggi, o dall'avanzamento della chiave `lezione`. */
  fun lessonRing(snapshot: SchoolWearSnapshot, nowMillis: Long): LessonRing? {
    val start = snapshot.schedule?.currentLessonStartMillis
    val end = snapshot.schedule?.currentLessonEndMillis
    if (start != null && end != null && end > start && nowMillis in start..end) {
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
    if (snapshot.schedule?.lessons?.any { it.live } == true || lessonRing(snapshot, nowMillis)?.running == true) {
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

  fun tasksSubtitle(tasks: WearTasksPayload?, nextUp: FluidWearStatus? = null): String {
    if (tasks == null) {
      return nextUp?.let { listOfNotNull(it.value.takeIf(String::isNotBlank), it.detail).joinToString(" · ") }
        ?.takeIf(String::isNotBlank) ?: "Non ancora sincronizzato"
    }
    val open = tasks.items.filterNot { it.done }
    val homework = open.count { it.kind == WearTaskKind.HOMEWORK }
    val assessments = open.count { it.kind == WearTaskKind.ASSESSMENT }
    val events = open.count { it.kind == WearTaskKind.EVENT }
    val parts = buildList {
      if (homework > 0) add(plural(homework, "compito", "compiti"))
      if (assessments > 0) add(plural(assessments, "verifica", "verifiche"))
      if (events > 0) add(plural(events, "evento", "eventi"))
    }
    return if (parts.isEmpty()) "Niente in scadenza" else parts.joinToString(" · ")
  }

  fun gradesSubtitle(grades: WearGradesPayload?, average: FluidWearStatus? = null): String {
    val avg = formatAverage(grades?.overallAverage) ?: average?.value?.takeIf(String::isNotBlank)
    val count = grades?.grades?.size
    val parts = listOfNotNull(
      avg?.let { "Media $it" },
      count?.takeIf { it > 0 }?.let { plural(it, "voto", "voti") },
    )
    return if (parts.isEmpty()) "Non ancora sincronizzato" else parts.joinToString(" · ")
  }

  fun noticeboardSubtitle(noticeboard: FluidWearStatus, nowMillis: Long): String {
    if (noticeboard.isStale(nowMillis)) return StaleText
    val unread = noticeboard.value.takeIf { it.isNotBlank() && it != "0" && it != "—" }?.let { "$it non lette" }
    return listOfNotNull(unread, noticeboard.detail).joinToString(" · ").ifBlank { "Nessuna novità" }
  }

  // --- Righe delle liste ---

  fun lessonSubtitle(entry: WearLessonEntry): String =
    listOfNotNull("${entry.startTime}–${entry.endTime}", entry.room?.takeIf(String::isNotBlank)).joinToString(" · ")

  fun taskSubtitle(entry: WearTaskEntry, receipt: FluidWearDeliveryState?): String {
    val lead = receiptLabel(receipt) ?: entry.subject?.takeIf(String::isNotBlank) ?: kindLabel(entry.kind)
    return listOfNotNull(lead, entry.dueDate.takeIf(String::isNotBlank)).joinToString(" · ")
  }

  fun gradeSubtitle(entry: WearGradeEntry): String =
    listOfNotNull(entry.date.takeIf(String::isNotBlank), entry.type?.takeIf(String::isNotBlank)).joinToString(" · ")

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

  /** Un voto è sufficiente da 6 in su (stessa soglia di `GradePill` sul telefono); `null` se non è un numero. */
  fun isPassing(entry: WearGradeEntry): Boolean? = entry.numericValue?.let { it >= 6.0 }

  private fun plural(count: Int, one: String, many: String): String = if (count == 1) "1 $one" else "$count $many"

  /** La scala dell'anello quando l'avanzamento arriva già come frazione. */
  private const val RingScale: Long = 1_000L
}
