package dev.antigravity.classevivaexpressive.feature.agenda

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.antigravity.classevivaexpressive.core.domain.model.bySubject
import dev.antigravity.classevivaexpressive.core.domain.model.sameSubjectAs
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectKeys
import dev.antigravity.classevivaexpressive.core.domain.model.subjectGradeAverage
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.Locale

/*
 * La logica dell'agenda «striscia + flusso» (Wave 2-C), senza Compose: le viste, i filtri per genere,
 * l'elenco dei prossimi quattordici giorni, l'ora vera di un impegno e il riquadro «Ripassa» di una
 * verifica. Tutto puro, perche' e' qui che stanno le regole che i test devono poter tenere ferme.
 */

/** Le tre viste dell'agenda. La settimana esiste solo quando lo schermo le da' sette colonne leggibili. */
internal enum class AgendaView { Upcoming, Calendar, Week }

/**
 * Se nel calendario serve «Oggi»: quando il giorno scelto o il mese mostrato non sono quelli di oggi.
 *
 * Nella striscia della settimana c'e' sempre: un dito di lato la porta su un'altra settimana dello stesso mese, e il
 * calendario dell'engine non dice quale sta mostrando.
 */
internal fun calendarTodayOffered(
  selected: LocalDate,
  today: LocalDate,
  shownMonth: YearMonth,
  weekStrip: Boolean,
): Boolean = weekStrip || selected != today || shownMonth != YearMonth.from(today)

/** Quanti giorni guarda avanti la vista «Prossimi», oggi compreso. */
internal const val AgendaUpcomingDays = 14L

/**
 * I filtri per genere. «Eventi» tiene insieme gli eventi del registro e quelli scritti da te: per chi
 * guarda l'agenda sono la stessa cosa, qualcosa che succede quel giorno e non si studia.
 */
internal enum class AgendaFilter {
  All,
  Assessments,
  Homework,
  Events,
  ;

  fun matches(category: AgendaCategory): Boolean = when (this) {
    All -> category != AgendaCategory.LESSON
    Assessments -> category == AgendaCategory.ASSESSMENT
    Homework -> category == AgendaCategory.HOMEWORK
    Events -> category == AgendaCategory.EVENT || category == AgendaCategory.CUSTOM
  }
}

/**
 * L'ora di un impegno solo quando e' un'ora vera. Classeviva scrive «00:00» (o «00:00:00») per dire
 * «tutto il giorno», e a volte manda un testo che non e' un orario: in tutti e due i casi la riga non
 * mostra niente, invece di un'ora finta che sembra un appuntamento a mezzanotte.
 */
internal fun agendaExplicitTime(raw: String?): String? {
  val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
  val time = runCatching { LocalTime.parse(text.take(5)) }.getOrNull() ?: return null
  if (time == LocalTime.MIDNIGHT) return null
  return String.format(Locale.ROOT, "%02d:%02d", time.hour, time.minute)
}

/** Un giorno del flusso: la data, detta una volta sola, e i suoi impegni. */
internal data class AgendaDayGroup<T>(val date: LocalDate, val items: List<T>)

/**
 * I prossimi [days] giorni, da [today] compreso, raggruppati per data: ogni giorno compare una volta
 * con i suoi impegni sotto, mai la data ripetuta su ogni riga. Le lezioni non sono impegni e restano
 * fuori; i giorni vuoti non hanno un gruppo. Dentro un giorno prima quello con un'ora vera, in ordine
 * d'ora, poi il resto nell'ordine in cui e' arrivato.
 */
internal fun <T> upcomingAgendaGroups(
  items: List<T>,
  today: LocalDate,
  dateOf: (T) -> LocalDate?,
  categoryOf: (T) -> AgendaCategory,
  timeOf: (T) -> String? = { null },
  filter: AgendaFilter = AgendaFilter.All,
  days: Long = AgendaUpcomingDays,
): List<AgendaDayGroup<T>> {
  val last = today.plusDays(days - 1)
  return items
    .asSequence()
    .filter { filter.matches(categoryOf(it)) }
    .mapNotNull { item -> dateOf(item)?.let { it to item } }
    .filter { (date, _) -> !date.isBefore(today) && !date.isAfter(last) }
    .groupBy({ it.first }, { it.second })
    .toSortedMap()
    .map { (date, dayItems) ->
      AgendaDayGroup(
        date = date,
        items = dayItems.sortedWith(compareBy(nullsLast<String>()) { item: T -> agendaExplicitTime(timeOf(item)) }),
      )
    }
}

/** Quante verifiche ci sono nei prossimi [days] giorni: il numero accanto al filtro «Verifiche». */
internal fun <T> upcomingAssessmentCount(
  items: List<T>,
  today: LocalDate,
  dateOf: (T) -> LocalDate?,
  categoryOf: (T) -> AgendaCategory,
  days: Long = AgendaUpcomingDays,
): Int = upcomingAgendaGroups(items, today, dateOf, categoryOf, filter = AgendaFilter.Assessments, days = days)
  .sumOf { it.items.size }

/** L'etichetta del filtro, col numero delle verifiche quando ce ne sono. */
internal fun agendaFilterLabel(filter: AgendaFilter, assessments: Int): String = when (filter) {
  AgendaFilter.All -> "Tutti"
  AgendaFilter.Assessments -> if (assessments > 0) "Verifiche ($assessments)" else "Verifiche"
  AgendaFilter.Homework -> "Compiti"
  AgendaFilter.Events -> "Eventi"
}

/** «Oggi», «Domani», o niente: il nome che la testata di un giorno porta prima della data. */
internal fun agendaRelativeDay(date: LocalDate, today: LocalDate): String? = when (date) {
  today -> "Oggi"
  today.plusDays(1) -> "Domani"
  else -> null
}

/**
 * Nel pannello destro della vista «Prossimi» su tablet, risolve l'impegno da mostrare:
 * tiene quello selezionato se e' ancora presente nel flusso filtrato, altrimenti il primo in arrivo.
 */
internal fun <T> resolveUpcomingDetailEntry(
  selectedId: String?,
  groups: List<AgendaDayGroup<T>>,
  idOf: (T) -> String,
): T? {
  val flat = groups.flatMap { it.items }
  if (flat.isEmpty()) return null
  return selectedId?.let { id -> flat.firstOrNull { idOf(it) == id } } ?: flat.first()
}

// --- Schermi larghi ------------------------------------------------------------------------------

/** La colonna minima di un giorno nella settimana sulle ore: sotto, le parole si spezzano a meta'. */
internal val AgendaWeekMinColumn: Dp = 112.dp

/** Lo spazio delle ore a sinistra della settimana. */
internal val AgendaWeekGutter: Dp = 56.dp

/**
 * Se la settimana ci sta: sette colonne da [AgendaWeekMinColumn], che crescono col testo grande, piu'
 * la colonna delle ore. A testo normale fa 840 dp, la stessa soglia dei due pannelli; al 130% serve
 * un tablet in orizzontale, e ruotando si torna al mese senza perdere la scelta.
 */
internal fun agendaWeekFits(available: Dp, fontScale: Float): Boolean =
  available >= AgendaWeekGutter + AgendaWeekMinColumn * 7 * fontScale.coerceAtLeast(1f)

// --- «Ripassa» --------------------------------------------------------------------------------------

/** Un argomento svolto in classe, con il giorno in cui e' stato fatto. */
internal data class ReviewTopic(val date: LocalDate, val topic: String)

/** Il riquadro «Ripassa» di una verifica: gli ultimi argomenti della materia e la media di adesso. */
internal data class AssessmentReview(
  val subjectLabel: String?,
  val topics: List<ReviewTopic>,
  val average: Double?,
) {
  val isEmpty: Boolean get() = topics.isEmpty() && average == null
}

/** Le fonti del ripasso: le lezioni con il loro argomento e i voti. */
internal data class AgendaReviewSources(
  val lessons: List<Lesson> = emptyList(),
  val grades: List<Grade> = emptyList(),
)

/** Quanti argomenti mostra il riquadro: abbastanza per ripassare, non tanti da diventare il registro. */
internal const val ReviewTopicLimit = 5

/**
 * La materia di un impegno: quella che il registro dice, o — quando non la dice — quella nominata nel
 * titolo («Verifica di chimica»). Null se non si capisce.
 */
internal fun agendaSubjectKey(subject: String?, title: String?): String? =
  SubjectKeys.keyOf(subject) ?: SubjectKeys.familyIn(title)

/**
 * Gli ultimi argomenti svolti nella materia della verifica, dal piu' recente, fino al giorno della
 * verifica compreso (quello che viene dopo non c'entra). Lo stesso argomento fatto in due ore di fila
 * conta una volta; le ore senza argomento non dicono niente da ripassare e restano fuori.
 */
internal fun relatedLessonTopics(
  subject: String?,
  title: String?,
  assessmentDate: LocalDate?,
  lessons: List<Lesson>,
  limit: Int = ReviewTopicLimit,
): List<ReviewTopic> {
  val key = agendaSubjectKey(subject, title) ?: return emptyList()
  val seen = HashSet<String>()
  return lessons
    .asSequence()
    .filter { SubjectKeys.keyOf(it.subject) == key }
    .mapNotNull { lesson ->
      val topic = lesson.topic?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
      val date = runCatching { LocalDate.parse(lesson.date.take(10)) }.getOrNull() ?: return@mapNotNull null
      if (assessmentDate != null && date.isAfter(assessmentDate)) return@mapNotNull null
      Triple(date, lesson.time, topic)
    }
    .sortedWith(compareByDescending<Triple<LocalDate, String, String>> { it.first }.thenByDescending { it.second })
    .filter { seen.add(SubjectKeys.normalize(it.third)) }
    .take(limit)
    .map { ReviewTopic(it.first, it.third) }
    .toList()
}

/** La media attuale della materia della verifica, o null se la materia non ha voti numerici. */
internal fun relatedSubjectAverage(subject: String?, title: String?, grades: List<Grade>): Double? {
  if (!subject.isNullOrBlank()) return subjectGradeAverage(grades.filter { it.subject.sameSubjectAs(subject) })
  val key = agendaSubjectKey(subject, title) ?: return null
  val only = grades.filter { SubjectKeys.keyOf(it.subject) == key }.bySubject().values.singleOrNull() ?: return null
  return subjectGradeAverage(only)
}

/** Il ripasso di una verifica; null per tutto quello che non e' una verifica. */
internal fun assessmentReview(
  category: AgendaCategory,
  subject: String?,
  title: String?,
  date: LocalDate?,
  sources: AgendaReviewSources,
): AssessmentReview? {
  if (category != AgendaCategory.ASSESSMENT) return null
  // Il titolo da solo può indicare una materia che non ha ancora voti.
  if (subject.isNullOrBlank() && SubjectKeys.familyIn(title) != null) {
    return AssessmentReview(null, relatedLessonTopics(subject, title, date, sources.lessons), null)
  }
  val key = agendaSubjectKey(subject, title) ?: return null
  val label = subject?.takeIf { it.isNotBlank() } ?: (sources.lessons.map { it.subject } + sources.grades.map { it.subject })
    .filter { SubjectKeys.keyOf(it) == key }.distinctBy(SubjectKeys::exactKey).singleOrNull()
  return AssessmentReview(
    subjectLabel = label,
    topics = relatedLessonTopics(subject, title, date, sources.lessons),
    average = label?.let { relatedSubjectAverage(it, title, sources.grades) },
  )
}
