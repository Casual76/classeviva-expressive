package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.domain.math.GradeMath
import dev.antigravity.classevivaexpressive.core.domain.math.formatAverage
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.Subject
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectGoal
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectKeys
import dev.antigravity.classevivaexpressive.core.domain.model.effectiveWeight
import dev.antigravity.classevivaexpressive.core.domain.model.subjectGradeAverage
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// ─────────────────────────────────────────────────────────────────────────────
// SCHEDA MATERIA — logica pura (Wave 4-B)
//
// La materia e' una chiave di [SubjectKeys] ("matematica", o "x:<nome>" per una materia fuori
// famiglia); dalla Scheda arriva anche il nome grezzo quando la chiave non c'era. Tutto quello che
// segue confronta chiavi, non nomi: "MATEMATICA" nei voti e "Matematica" in agenda sono la stessa.
// ─────────────────────────────────────────────────────────────────────────────

/** La chiave canonica di quello che la rotta ha ricevuto (una chiave o un nome di materia). */
internal fun canonicalSubjectKey(raw: String): String {
  val trimmed = raw.trim()
  if (trimmed.isEmpty()) return trimmed
  if (trimmed.startsWith(SubjectKeys.FallbackPrefix)) return trimmed
  if (SubjectKeys.familyLabel(trimmed) != null) return trimmed
  return SubjectKeys.keyOf(trimmed) ?: trimmed
}

/** Vero se [subject] e' la materia [subjectKey]. */
internal fun matchesSubject(subject: String?, subjectKey: String): Boolean {
  if (subject.isNullOrBlank() || subjectKey.isBlank()) return false
  return SubjectKeys.keyOf(subject) == subjectKey
}

/** Per i testi senza materia (un compito, una verifica): la famiglia nominata nel testo. */
private fun mentionsSubject(text: String?, subjectKey: String): Boolean =
  !subjectKey.startsWith(SubjectKeys.FallbackPrefix) && SubjectKeys.familyIn(text) == subjectKey

internal fun Homework.isOfSubject(subjectKey: String): Boolean =
  if (subject.isNotBlank()) matchesSubject(subject, subjectKey) else mentionsSubject(description, subjectKey)

internal fun AgendaItem.isOfSubject(subjectKey: String): Boolean =
  if (!subject.isNullOrBlank()) matchesSubject(subject, subjectKey) else mentionsSubject("$title $subtitle", subjectKey)

/** Un punto dell'andamento: la media dopo il voto di quel giorno. */
internal data class SubjectTrendPoint(val label: String, val average: Double)

private val trendLabelFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ITALIAN)

/**
 * L'andamento della media, voto dopo voto: la ponderata dei voti fino a quel giorno. E' quella che
 * si legge sulla pagella, non la media dei singoli voti che fa zig-zag.
 */
internal fun runningAverage(grades: List<Grade>): List<SubjectTrendPoint> {
  val sorted = grades.filter { it.numericValue?.isFinite() == true && it.effectiveWeight() > 0.0 }.sortedBy { it.date }
  var sum = 0.0
  var weights = 0.0
  return sorted.map { grade ->
    val weight = grade.effectiveWeight()
    sum += grade.numericValue!! * weight
    weights += weight
    val label = runCatching { LocalDate.parse(grade.date.take(10)).format(trendLabelFormatter) }.getOrDefault(grade.date)
    SubjectTrendPoint(label, sum / weights)
  }
}

/** Il voto del simulatore e cosa fa alla media. */
internal data class SubjectSimulation(val value: Double, val simulatedAverage: Double?, val delta: Double?)

internal fun simulateNextGrade(grades: List<Grade>, value: Double, weight: Double = 1.0): SubjectSimulation {
  val current = subjectGradeAverage(grades)
  val simulated = GradeMath.simulateAverage(grades, listOf(value to weight))
  return SubjectSimulation(value, simulated, if (current != null && simulated != null) simulated - current else null)
}

/** Il voto che serve al prossimo per arrivare all'obiettivo, o null se non si sa. */
internal fun neededForTarget(grades: List<Grade>, target: Double?): Double? =
  target?.let { GradeMath.neededForWeighted(grades, it) }

/** Un voto o un obiettivo com'e' scritto in pagina: «8», «7,5». */
internal fun gradeText(value: Double): String = GradeMath.format(value).replace('.', ',')

/** Il quadrante scrive con la stessa funzione la media e la soglia: i due decimali vanno solo alla media. */
internal fun averageGaugeText(average: Double?): (Float) -> String = { value ->
  when {
    average == null -> "—"
    value == average.toFloat() -> formatAverage(average)
    else -> gradeText(value.toDouble())
  }
}

/** Tutto quello che la Scheda Materia mostra, gia' filtrato e ordinato. */
internal data class SubjectHubSnapshot(
  val subjectKey: String,
  val title: String,
  /** Un nome di materia vero, per colore e icona (la tavolozza vuole un nome, non una chiave). */
  val subjectName: String,
  val grades: List<Grade>,
  val average: Double?,
  val target: Double?,
  val trend: List<SubjectTrendPoint>,
  val nextAssessment: AgendaItem?,
  val openHomework: List<Homework>,
  val recentTopics: List<Lesson>,
  val materials: List<MaterialItem>,
  val teacherNames: List<String>,
) {
  val isEmpty: Boolean
    get() = grades.isEmpty() && openHomework.isEmpty() && recentTopics.isEmpty() && nextAssessment == null
}

internal const val SubjectHubTopics = 5
internal const val SubjectHubMaterials = 6

internal fun buildSubjectHub(
  subjectKey: String,
  grades: List<Grade>,
  lessons: List<Lesson>,
  homeworks: List<Homework>,
  agenda: List<AgendaItem>,
  materials: List<MaterialItem>,
  subjects: List<Subject>,
  goals: List<SubjectGoal>,
  today: LocalDate,
): SubjectHubSnapshot {
  val key = canonicalSubjectKey(subjectKey)
  val subjectGrades = grades.filter { matchesSubject(it.subject, key) }
  val subjectLessons = lessons.filter { matchesSubject(it.subject, key) }
  val registrySubjects = subjects.filter { matchesSubject(it.description, key) }
  val rawName = registrySubjects.firstOrNull()?.description
    ?: subjectGrades.firstOrNull()?.subject
    ?: subjectLessons.firstOrNull()?.subject
    ?: key.removePrefix(SubjectKeys.FallbackPrefix)
  val title = SubjectKeys.familyLabel(key)
    ?: rawName.trim().lowercase(Locale.ITALIAN).replaceFirstChar { it.uppercase() }

  // I docenti: quelli del registro per prima, poi chi firma piu' lezioni, poi chi mette i voti.
  val teacherNames = (
    registrySubjects.flatMap { it.teachers } +
      subjectLessons.mapNotNull { it.teacher?.takeIf(String::isNotBlank) }
        .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key } +
      subjectGrades.mapNotNull { it.teacher?.takeIf(String::isNotBlank) }
    )
    .map(String::trim)
    .filter(String::isNotBlank)
    .distinctBy(::normalizePersonName)

  val todayIso = today.toString()
  val nextAssessment = agenda
    .filter { it.category == AgendaCategory.ASSESSMENT && it.date.take(10) >= todayIso && it.isOfSubject(key) }
    .minByOrNull { it.date.take(10) + (it.time ?: "") }

  val openHomework = homeworks
    .filter { !it.done && it.isOfSubject(key) }
    .sortedBy { it.dueDate.ifBlank { "9999" } }

  val recentTopics = subjectLessons
    .filter { !it.topic.isNullOrBlank() }
    .sortedWith(compareByDescending<Lesson> { it.date }.thenByDescending { it.time })
    .distinctBy { it.topic!!.trim().lowercase(Locale.ITALIAN) }
    .take(SubjectHubTopics)

  val normalizedTeachers = teacherNames.map(::normalizePersonName).toSet()
  val subjectMaterials = materials
    .filter { item ->
      normalizePersonName(item.teacherName) in normalizedTeachers ||
        SubjectKeys.familyIn(item.folderName) == key
    }
    .sortedByDescending { it.sharedAt }
    .take(SubjectHubMaterials)

  val target = goals.filter { matchesSubject(it.subject, key) }
    .let { list -> list.firstOrNull { it.periodCode == null } ?: list.firstOrNull() }
    ?.targetAverage

  return SubjectHubSnapshot(
    subjectKey = key,
    title = title,
    subjectName = rawName,
    grades = subjectGrades.sortedByDescending { it.date },
    average = subjectGradeAverage(subjectGrades),
    target = target,
    trend = runningAverage(subjectGrades),
    nextAssessment = nextAssessment,
    openHomework = openHomework,
    recentTopics = recentTopics,
    materials = subjectMaterials,
    teacherNames = teacherNames,
  )
}

/** «Mer 12 nov»: una data corta per le righe della Scheda. */
internal fun compactDateLabel(raw: String?): String {
  val value = raw?.trim()?.takeIf(String::isNotBlank) ?: return ""
  return runCatching {
    LocalDate.parse(value.take(10)).format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.ITALIAN))
      .replace(".", "")
      .replaceFirstChar { it.uppercase() }
  }.getOrDefault(value)
}

/** «fra 3 giorni», «domani», «oggi»: quanto manca a una verifica. */
internal fun daysUntilLabel(raw: String?, today: LocalDate): String? {
  val date = raw?.let { runCatching { LocalDate.parse(it.trim().take(10)) }.getOrNull() } ?: return null
  val days = java.time.temporal.ChronoUnit.DAYS.between(today, date)
  return when {
    days < 0 -> null
    days == 0L -> "oggi"
    days == 1L -> "domani"
    else -> "fra $days giorni"
  }
}

/** Un nome di persona senza maiuscole, accenti, titoli e punteggiatura. */
internal fun normalizePersonName(raw: String): String =
  SubjectKeys.normalize(raw).split(' ').filter { it.isNotBlank() && it !in PersonTitles }.joinToString(" ")

private val PersonTitles = setOf("prof", "prof.", "profssa", "professore", "professoressa", "dott", "dr", "ssa")
