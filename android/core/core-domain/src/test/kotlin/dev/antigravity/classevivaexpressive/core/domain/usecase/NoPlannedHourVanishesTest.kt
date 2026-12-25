package dev.antigravity.classevivaexpressive.core.domain.usecase

import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.classevivaexpressive.core.domain.model.newSlotFingerprint
import dev.antigravity.classevivaexpressive.core.domain.model.overrideFingerprint
import dev.antigravity.classevivaexpressive.core.domain.usecase.PredictiveTimetableUseCase.TimetableSlot
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs
import org.junit.Test

/**
 * Meglio una lezione in piu' che una in meno: un'ora prevista sparisce solo se una riga del registro la copre.
 *
 * Qui si costruiscono migliaia di giornate (campanelle, correzioni a mano, ore gia' firmate, anche piu' d'una per riga)
 * sapendo, per ogni ora, dove il registro la scrive davvero. Quella che nessuno ha ancora firmato deve vedersi, all'ora e
 * con la materia corrette.
 */
class NoPlannedHourVanishesTest {
  private val useCase = PredictiveTimetableUseCase()

  /**
   * Un'ora di lunedi' come la vede lo studente, la posizione (1 = le 8) a cui oggi il registro la scrive, e l'ora che aveva
   * nell'orario ricavato (null se l'ha messa lo studente).
   */
  private class Hour(var slot: TemplateSlot, var position: Int, val learnedAt: String? = null)

  /** Un lunedi' e le correzioni, salvate con le stesse chiavi che usa l'app. Le campanelle vere cominciano alle 8:10. */
  private class Day(subjects: List<String?>, val bell: Int) {
    /** Che cosa ha scritto il registro il lunedi' prima. */
    private val lastWeek = subjects.mapIndexedNotNull { index, subject -> subject?.let { row(index + 1, it).copy(date = "2026-10-05") } }
    val hours = subjects.mapIndexedNotNull { index, subject -> subject?.let { Hour(slot(register(index + 1), it), index + 1, register(index + 1)) } }.toMutableList()
    var template = TimetableTemplate(slots = hours.map { it.slot } + slot("08:00", "Religione").copy(dayOfWeek = 2))
      private set
    /** Le correzioni applicate, come le riceve la Home. */
    val shownTemplate by lazy { template.withOverridesBesideNewLessons(lastWeek) }
    val freePosition: Int get() = (1..12).first { position -> hours.none { it.position == position } }
    val afterAHole: Int get() = hours.maxOf { it.position } + 2

    fun realTime(position: Int): String = clock(8 * 60 + 10 + bell * (position - 1))

    fun correct(hour: Hour, edit: TemplateSlot.() -> TemplateSlot) {
      val edited = hour.slot.edit()
      if (edited == hour.slot) return
      save(template.withOverridesApplied().overrideFingerprint(hour.slot), edited)
      hour.slot = edited
    }

    fun moveTo(hour: Hour, time: String) = correct(hour) { copy(time = time, endTime = clock(minutes(time) + bell)) }

    fun retimeAll() = hours.sortedBy { it.position }.forEach { moveTo(it, realTime(it.position)) }

    fun add(subject: String, position: Int, time: String) {
      val added = slot(time, subject).copy(sampleCount = 0)
      hours += Hour(added, position)
      save(template.withOverridesApplied().newSlotFingerprint(added), added)
    }

    /** Arriva da un altro giorno: la sua chiave non dice niente dell'ora che ha di lunedi'. */
    fun bringFromTuesday(position: Int, time: String) {
      val tuesday = template.slots.first { it.dayOfWeek == 2 }
      val moved = tuesday.copy(dayOfWeek = 1, time = time, endTime = clock(minutes(time) + bell))
      hours += Hour(moved, position)
      save("2:08:00", moved)
    }

    /** Dopo le correzioni arriva l'orario definitivo: le stesse materie, ognuna all'ora di un'altra. */
    fun changeTimetable() {
      val learned = template.slots.filter { it.dayOfWeek == 1 }
      val changed = learned.mapIndexed { index, slot -> learned[(index + 1) % learned.size].copy(time = slot.time, endTime = slot.endTime) }
      template = template.copy(slots = changed + template.slots.filter { it.dayOfWeek == 2 })
      hours.replaceAll { hour ->
        val now = changed.first { it.time == register(hour.position) }
        if (now.subject == hour.slot.subject) hour else Hour(now, hour.position, hour.learnedAt)
      }
    }

    private fun save(key: String, edited: TemplateSlot) {
      template = template.copy(manualOverrides = template.manualOverrides + (key to edited))
    }
  }

  private val days = listOf(
    listOf("Latino", "Arte", "Fisica", "Storia", "Inglese", "Greco"),
    // La stessa materia due volte, e in ore di fila.
    listOf("Latino", "Latino", "Arte", "Latino"),
    // Un'ora buca, e due materie dello stesso docente vicine.
    listOf("Matematica", "Fisica", null, "Matematica", "Fisica", "Fisica"),
  )

  private val corrections: Map<String, Day.() -> Unit> = mapOf(
    "nessuna" to {},
    "conferma" to { hours.forEach { hour -> correct(hour) { copy(confirmed = true) } } },
    "aula e materia" to {
      correct(hours[0]) { copy(room = "12") }
      correct(hours[2]) { copy(subject = "Greco") }
    },
    "ore vere" to { retimeAll() },
    "solo la prima ora" to { moveTo(hours[0], realTime(1)) },
    "ore vere, ma solo dell'ultima" to { moveTo(hours.last(), realTime(hours.last().position)) },
    "tutto confermato, e poi l'orario definitivo" to {
      hours.forEach { hour -> correct(hour) { copy(confirmed = true) } }
      changeTimetable()
    },
    "ore vere, e poi l'orario definitivo" to {
      retimeAll()
      changeTimetable()
    },
    "tutte un'ora dopo" to { hours.sortedByDescending { it.position }.forEach { moveTo(it, register(it.position + 1)) } },
    "un'ora spostata nel posto libero" to { move(hours[1], freePosition, register(freePosition)) },
    "ore vere, e un'ora spostata nel posto libero" to {
      retimeAll()
      move(hours[1], freePosition, realTime(freePosition))
    },
    "ore vere, e l'ultima in un posto piu' in la'" to {
      retimeAll()
      move(hours.last(), hours.last().position + 1, realTime(hours.last().position + 1))
    },
    "due ore scambiate" to { swap(hours[1], hours[2]) },
    "ore vere, e due ore scambiate" to {
      retimeAll()
      swap(hours[1], hours[2])
    },
    "spostato solo l'inizio" to { hours[1].let { move(it, freePosition, register(freePosition), end = it.slot.endTime) } },
    "una a martedi'" to {
      correct(hours[1]) { copy(dayOfWeek = 2, time = "14:00") }
      hours.removeAt(1)
    },
    "una da martedi'" to { bringFromTuesday(freePosition, register(freePosition)) },
    "ore vere, e una da martedi'" to {
      retimeAll()
      bringFromTuesday(afterAHole, realTime(afterAHole))
    },
    "un'ora aggiunta" to { add("Musica", freePosition, register(freePosition)) },
    "ore vere, e un'ora aggiunta" to {
      retimeAll()
      add("Latino", afterAHole, realTime(afterAHole))
    },
  )

  private fun Day.move(hour: Hour, position: Int, time: String, end: String? = clock(minutes(time) + bell)) {
    correct(hour) { copy(time = time, endTime = end) }
    hour.position = position
  }

  /** Come si fa nell'app, che non lascia mettere due lezioni alla stessa ora: una passa per un'ora libera. */
  private fun Day.swap(first: Hour, second: Hour) {
    val (time, position) = first.slot.time to first.position
    val (otherTime, otherPosition) = second.slot.time to second.position
    moveTo(first, "20:00")
    move(second, position, time)
    move(first, otherPosition, otherTime)
  }

  /** Che cosa scrive il registro per un'ora firmata. */
  private val signatures: Map<String, (Hour, List<Hour>) -> List<Lesson>> = mapOf(
    "la sua materia, scritta un po' diversa" to { hour, _ -> listOf(row(hour.position, " ${hour.slot.subject.uppercase()} ")) },
    "supplenza" to { hour, _ -> listOf(row(hour.position, "Supplenza")) },
    "il docente di un'altra ora" to { hour, all -> listOf(row(hour.position, all[(all.indexOf(hour) + 1) % all.size].slot.subject)) },
    "un docente anche per l'ora dopo" to { hour, all -> listOf(row(hour.position, all[all.indexOf(hour) / 2 * 2].slot.subject)) },
    "compresenza" to { hour, _ -> listOf(row(hour.position, hour.slot.subject), row(hour.position, "Sostegno")) },
  )

  @Test
  fun everyHourNobodySignedIsStillShown() = onEveryDay { day, pending, rows ->
    val shown = day.shownWith(rows)
    val missing = pending.filterNot { hour ->
      // Ancora da fare; oppure a quell'ora il registro scrive gia' proprio quella materia.
      shown.any { it.isPredicted && it.shows(hour.slot) } || rows.any { hour.slot.time in it.hours() && it.subject.isSameSubject(hour.slot) } ||
        day.canTakeForSigned(hour, rows)
    }
    when {
      missing.isNotEmpty() -> "manca ${missing.map { "${it.slot.time} ${it.slot.subject}" }}, si vede ${shown.label()}"
      shown.count { !it.isPredicted } != rows.size -> "manca una riga del registro, si vede ${shown.label()}"
      shown.any { it.endTime!! <= it.time } -> "un'ora finisce prima di cominciare: ${shown.map { "${it.time}-${it.endTime}" }}"
      else -> null
    }
  }

  /**
   * Il contrario: la stessa lezione, firmata dal suo docente, non si vede due volte. Resta doppia solo un'ora messa in un
   * altro posto con l'ora vera delle campanelle (il registro ne scrive una diversa, e non si puo' dire che sia lei), o la
   * correzione di un orario che non c'e' piu'.
   */
  @Test
  fun aLessonSignedByItsTeacherIsShownOnce() =
    onEveryDay(corrections.keys.filterNot { it.startsWith("ore vere, ") || "definitivo" in it }, signatures.keys.take(1)) { day, pending, rows ->
      day.shownWith(rows).takeIf { it.size > pending.size + rows.size }?.let { "di troppo, si vede ${it.label()}" }
    }

  /** Per chi non ha corretto niente non cambia niente: la riga nasconde l'ora che comincia con lei. */
  @Test
  fun withoutCorrectionsTheDayIsTheOneOfBefore() = onEveryDay(listOf("nessuna"), longestRow = 1) { day, pending, rows ->
    val before = (rows.map { "${it.time} ${it.subject}" } + pending.map { "${it.slot.time} ${it.slot.subject}" }).sortedBy { it.take(5) }
    day.shownWith(rows).label().takeIf { it != before }?.let { "si vede $it invece di $before" }
  }

  /** Prova ogni giornata, con ogni gruppo di ore gia' firmate, a una, due o tre per riga; [problem] dice che cosa non va, o null. */
  private fun onEveryDay(
    corrections: Collection<String> = this.corrections.keys,
    signatures: Collection<String> = this.signatures.keys,
    longestRow: Int = 3,
    problem: (day: Day, pending: List<Hour>, rows: List<Lesson>) -> String?,
  ) {
    for (subjects in days) for (correction in corrections) for (bell in if ("ore vere" in correction) listOf(45, 50, 55, 60) else listOf(60)) {
      val day = Day(subjects, bell).apply(this.corrections.getValue(correction))
      // Anche con una riga in piu', dove non era prevista nessuna lezione: di nessuno, o di un docente che ha un'altra ora.
      for (signature in signatures) for (signed in 0 until (1 shl day.hours.size)) for (extra in listOf(null, "Recupero", day.hours[1].slot.subject)) {
        val (done, pending) = day.hours.partition { signed shr day.hours.indexOf(it) and 1 == 1 }
        val single = done.flatMap { this.signatures.getValue(signature)(it, day.hours) } +
          listOfNotNull(extra?.let { row(day.freePosition, it) })
        for (rows in (1..longestRow).map { single.signedTogether(it) }.distinct()) problem(day, pending, rows)?.let {
          val label = rows.map { row -> "${row.time} ${row.subject} ${row.durationMinutes}'" }
          throw AssertionError("$subjects, campanelle da $bell, corretto «$correction», firmate $label: $it")
        }
      }
    }
  }

  /** Le ore di fila della stessa materia in una riga sola, fino a [hours] ore: il registro conta 60 minuti per ognuna. */
  private fun List<Lesson>.signedTogether(hours: Int): List<Lesson> = groupBy { it.subject }.values.flatMap { sameSubject ->
    sameSubject.sortedBy { it.time }.fold(emptyList()) { rows, next ->
      val last = rows.lastOrNull()
      if (last != null && last.durationMinutes < hours * 60 && minutes(last.time) + last.durationMinutes == minutes(next.time)) {
        rows.dropLast(1) + last.copy(durationMinutes = last.durationMinutes + 60)
      } else {
        rows + next
      }
    }
  }

  private fun Day.shownWith(rows: List<Lesson>): List<TimetableSlot> =
    useCase.getScheduleForDate(monday, rows, shownTemplate)

  private fun List<TimetableSlot>.label(): List<String> = map { "${it.time} ${it.subject}" }

  private fun TimetableSlot.shows(slot: TemplateSlot): Boolean =
    isNear(time.toString(), slot.time) && subject.isSameSubject(slot)

  private fun String.isSameSubject(slot: TemplateSlot): Boolean = trim().equals(slot.subject, ignoreCase = true)

  /**
   * Quello che l'app non puo' distinguere, e che c'era gia': una riga scritta dov'era quell'ora. Vale per tutte se l'ora e'
   * rimasta li', solo per la sua materia se si e' spostata senza scavalcarne altre (puo' essere l'orologio, diverso dal registro).
   */
  private fun Day.canTakeForSigned(hour: Hour, rows: List<Lesson>): Boolean {
    val learnedAt = hour.learnedAt ?: return false
    val stayed = isNear(learnedAt, hour.slot.time)
    val inOrder = hours.none { it.learnedAt != null && (it.learnedAt < learnedAt) != (it.slot.time < hour.slot.time) }
    return rows.any { (stayed && it.time == learnedAt) || (inOrder && learnedAt in it.hours() && it.subject.isSameSubject(hour.slot)) }
  }

  /** Quando comincia ogni ora che la riga firma. */
  private fun Lesson.hours(): List<String> = (0 until durationMinutes / 60).map { clock(minutes(time) + it * 60) }

  private companion object {
    val monday: LocalDate = LocalDate.of(2026, 10, 12)

    fun row(position: Int, subject: String) = Lesson(
      id = "$position-$subject",
      subject = subject,
      date = monday.toString(),
      time = register(position),
      durationMinutes = 60,
    )

    /** L'ora scritta dal registro: conosce solo la posizione, e la prima vale sempre le 8. */
    fun register(position: Int): String = clock((7 + position) * 60)

    fun clock(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)

    fun minutes(time: String): Int = LocalTime.parse(time).toSecondOfDay() / 60

    fun isNear(time: String, other: String): Boolean = abs(minutes(time) - minutes(other)) < 10

    fun slot(time: String, subject: String) = TemplateSlot(
      dayOfWeek = 1, time = time, endTime = clock(minutes(time) + 60), durationMinutes = 60, subject = subject, sampleCount = 6,
      // Chi insegna Matematica insegna anche Fisica.
      teacher = if (subject == "Fisica") "Matematica" else subject,
    )
  }
}
