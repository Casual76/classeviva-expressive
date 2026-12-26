package dev.antigravity.classevivaexpressive.feature.dashboard

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import dev.antigravity.classevivaexpressive.core.designsystem.theme.MinuteSpan
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolCalendar
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolDay
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearSelectionPolicy
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectKeys
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import dev.antigravity.fluidengine.ui.fluid.FluidVividColors
import java.time.LocalDate
import java.time.LocalTime

/**
 * A che punto e' la giornata: la domanda a cui la home risponde prima di tutto.
 *
 * Gli indici puntano dentro la lista delle lezioni di oggi ordinata per ora, quella che la home
 * mostra sotto.
 */
internal sealed interface TodayMoment {
  /** In lezione: quanto manca alla fine (delle ore di fila della stessa materia) e cosa viene dopo. */
  data class Live(val index: Int, val minutesLeft: Int, val next: Int?) : TodayMoment

  /** Fra una lezione e l'altra, o prima della prima. */
  data class Next(val index: Int, val minutesUntil: Int) : TodayMoment

  /**
   * Oggi non c'e' (piu') niente: lo sguardo passa al prossimo giorno di scuola.
   *
   * [firstSubject]/[firstStart] vengono dall'orario tipo; mancano quando l'orario non e' ancora
   * stato ricostruito e il giorno e' stato trovato solo dagli impegni dell'agenda.
   */
  data class Tomorrow(
    val date: LocalDate,
    /** 1 = domani, 3 = lunedi' visto dal venerdi'. */
    val daysAhead: Int,
    val firstSubject: String?,
    /** Minuti dalla mezzanotte. */
    val firstStart: Int?,
    val lessonCount: Int,
    val assessments: Int,
    val homework: Int,
    /** L'orario tipo dice lezione, ma la scuola potrebbe essere chiusa (vacanze senza date certe). */
    val toConfirm: Boolean = false,
  ) : TodayMoment

  data object Over : TodayMoment

  data object Empty : TodayMoment
}

/** La lezione in minuti dalla mezzanotte: la fine scritta dal registro, o l'inizio piu' la durata. */
internal fun Lesson.minuteSpan(): MinuteSpan? {
  val from = parseClockMinutes(time) ?: return null
  val to = endTime?.takeIf(String::isNotBlank)
    ?.let(::parseClockMinutes)
    ?.takeIf { it > from }
    ?: (from + durationMinutes.coerceAtLeast(1))
  return MinuteSpan(from, to)
}

/** "08:00", "8:00", "8.00", "08:00:00" -> minuti dalla mezzanotte; null se non e' un orario. */
internal fun parseClockMinutes(value: String?): Int? {
  val match = ClockPattern.find(value?.trim().orEmpty()) ?: return null
  val hour = match.groupValues[1].toInt()
  val minute = match.groupValues[2].toInt()
  if (hour !in 0..23 || minute !in 0..59) return null
  return hour * 60 + minute
}

private val ClockPattern = Regex("""^(\d{1,2})[:.](\d{2})""")

/** Le lezioni di oggi nell'ordine della giornata. */
internal fun List<Lesson>.inDayOrder(): List<Lesson> = sortedBy { it.minuteSpan()?.start ?: Int.MAX_VALUE }

/**
 * Chiuso all'inizio e aperto alla fine, come la lezione in corso dell'orario: alle nove in punto
 * quella delle otto e' finita e quella delle nove e' cominciata.
 */
internal fun todayMoment(lessons: List<Lesson>, now: LocalTime): TodayMoment {
  if (lessons.isEmpty()) return TodayMoment.Empty
  val minute = now.hour * 60 + now.minute
  val spans = lessons.map { it.minuteSpan() }
  val live = spans.indexOfFirst { it != null && minute >= it.start && minute < it.end }
  if (live >= 0) {
    // Due ore di fila della stessa materia sono una lezione sola per chi aspetta la fine.
    var endIndex = live
    while (endIndex + 1 < lessons.size) {
      val current = spans[endIndex] ?: break
      val following = spans[endIndex + 1] ?: break
      val sameSubject = SubjectKeys.keyOf(lessons[endIndex + 1].subject) == SubjectKeys.keyOf(lessons[live].subject)
      if (!sameSubject || following.start - current.end !in 0..SameLessonGapMinutes) break
      endIndex += 1
    }
    val end = spans[endIndex]!!.end
    val next = spans.indices.firstOrNull { index -> index > endIndex && spans[index] != null }
    return TodayMoment.Live(index = live, minutesLeft = end - minute, next = next)
  }
  val upcoming = spans.indices
    .filter { spans[it] != null && spans[it]!!.start > minute }
    .minByOrNull { spans[it]!!.start }
  return if (upcoming != null) {
    TodayMoment.Next(index = upcoming, minutesUntil = spans[upcoming]!!.start - minute)
  } else {
    TodayMoment.Over
  }
}

/**
 * Il momento della home: quello di oggi finche' oggi ha qualcosa da dire, poi il prossimo giorno di
 * scuola. A giornata finita la domanda non e' piu' «quante lezioni ho fatto» ma «cosa mi aspetta».
 */
internal fun resolveTodayMoment(
  lessons: List<Lesson>,
  now: LocalTime,
  today: LocalDate,
  template: TimetableTemplate,
  upcomingItems: List<AgendaItem>,
  calendar: SchoolCalendar = SchoolCalendar(),
): TodayMoment {
  val moment = todayMoment(lessons, now)
  if (moment != TodayMoment.Over && moment != TodayMoment.Empty) return moment
  return nextSchoolDay(today, template, upcomingItems, calendar) ?: moment
}

/**
 * Il prossimo giorno con lezioni dopo [today].
 *
 * Prima l'orario tipo: il primo giorno di scuola aperta che ha almeno un'ora. Senza orario (primo avvio, anno appena
 * cominciato) il primo giorno con una verifica o un compito in agenda, per non lasciare la home muta.
 * Oltre [maxDaysAhead] giorni non si cerca: a quella distanza non e' piu' «domani», e' un'altra
 * settimana (vacanze), e la home torna alla fascia della giornata.
 */
internal fun nextSchoolDay(
  today: LocalDate,
  template: TimetableTemplate,
  upcomingItems: List<AgendaItem>,
  calendar: SchoolCalendar = SchoolCalendar(),
  maxDaysAhead: Int = NextSchoolDayLookahead,
): TodayMoment.Tomorrow? {
  val byDay = if (template.sourceSchoolYear == SchoolYearSelectionPolicy.current(today)) template.slotsByDay() else emptyMap()
  for (offset in 1..maxDaysAhead) {
    val date = today.plusDays(offset.toLong())
    val iso = date.toString()
    val items = upcomingItems.filter { it.date.take(10) == iso && !it.done }
    val assessments = items.count { it.category == AgendaCategory.ASSESSMENT }
    val homework = items.count { it.category == AgendaCategory.HOMEWORK }
    val schoolDay = calendar.on(date, today)
    val slots = if (schoolDay == SchoolDay.Closed) emptyList() else byDay[date.dayOfWeek].orEmpty()
      .sortedBy { parseClockMinutes(it.time) ?: Int.MAX_VALUE }
    if (slots.isNotEmpty()) {
      val first = slots.first()
      return TodayMoment.Tomorrow(
        date = date,
        daysAhead = offset,
        firstSubject = first.subject,
        firstStart = parseClockMinutes(first.time),
        lessonCount = slots.size,
        assessments = assessments,
        homework = homework,
        toConfirm = schoolDay == SchoolDay.Uncertain,
      )
    }
    if (byDay.isEmpty() && assessments + homework > 0) {
      return TodayMoment.Tomorrow(
        date = date,
        daysAhead = offset,
        firstSubject = null,
        firstStart = null,
        lessonCount = 0,
        assessments = assessments,
        homework = homework,
      )
    }
  }
  return null
}

/**
 * Quanto della lezione in corso e' passato, da 0 a 1: dall'inizio della lezione accesa alla fine
 * delle ore di fila della stessa materia, la stessa fine che conta [TodayMoment.Live.minutesLeft].
 */
internal fun liveProgress(lessons: List<Lesson>, live: TodayMoment.Live, now: LocalTime): Float {
  val start = lessons.getOrNull(live.index)?.minuteSpan()?.start ?: return 0f
  val elapsed = now.hour * 60 + now.minute - start
  val total = elapsed + live.minutesLeft
  if (total <= 0) return 0f
  return (elapsed.toFloat() / total).coerceIn(0f, 1f)
}

/** 545 -> "9:05". */
internal fun Int.clockLabel(): String = "%d:%02d".format(this / 60, this % 60)

// ─── Contrasto sulla card vivida ─────────────────────────────────────────────────────────────────

/**
 * L'opacita' del testo secondario sulla card vivida. Alta apposta: a 0,78 un blu medio dava 3,4:1
 * in chiaro e 3,2:1 in scuro. La gerarchia la fanno taglia e peso, non il grigio.
 */
internal const val VividSecondaryAlpha = 0.9f

/** WCAG AA per il testo normale. */
internal const val VividMinContrast = 4.5f

/**
 * La stessa card, con i due estremi del gradiente portati — del minimo che serve — dove anche il
 * testo secondario ([VividSecondaryAlpha]) fa almeno [minContrast]. Un colore che gia' basta resta
 * com'e': la materia si riconosce dal colore, e il colore non va toccato se non serve.
 *
 * Verso il nero quando il testo e' chiaro, verso il bianco quando e' scuro: si allontana il fondo
 * dal testo, non il testo dal fondo, perche' il testo e' gia' all'estremo.
 */
internal fun legibleVividColors(
  colors: FluidVividColors,
  secondaryAlpha: Float = VividSecondaryAlpha,
  minContrast: Float = VividMinContrast,
): FluidVividColors {
  val toward = if (colors.content.luminance() > 0.5f) Color.Black else Color.White
  fun fix(background: Color): Color {
    fun ok(candidate: Color): Boolean =
      vividContrast(colors.content.copy(alpha = secondaryAlpha).compositeOver(candidate), candidate) >= minContrast
    if (ok(background)) return background
    var low = 0f
    var high = 1f
    repeat(16) {
      val mid = (low + high) / 2f
      if (ok(lerp(background, toward, mid))) high = mid else low = mid
    }
    return lerp(background, toward, high)
  }
  return colors.copy(start = fix(colors.start), end = fix(colors.end))
}

/** Rapporto di contrasto WCAG fra due colori opachi. */
internal fun vividContrast(foreground: Color, background: Color): Float {
  val high = maxOf(foreground.luminance(), background.luminance())
  val low = minOf(foreground.luminance(), background.luminance())
  return (high + 0.05f) / (low + 0.05f)
}

private const val SameLessonGapMinutes = 5
private const val NextSchoolDayLookahead = 7
