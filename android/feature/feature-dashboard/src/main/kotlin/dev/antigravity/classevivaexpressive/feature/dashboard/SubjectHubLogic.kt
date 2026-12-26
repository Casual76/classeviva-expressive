package dev.antigravity.classevivaexpressive.feature.dashboard

import dev.antigravity.classevivaexpressive.core.domain.math.GradeMath
import dev.antigravity.classevivaexpressive.core.domain.math.formatAverage
import dev.antigravity.classevivaexpressive.core.domain.model.sameSubjectAs
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaCategory
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.Subject
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectGoal
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectKeys
import dev.antigravity.classevivaexpressive.core.domain.model.effectiveWeight
import dev.antigravity.classevivaexpressive.core.domain.model.filterGradesByPeriod
import dev.antigravity.classevivaexpressive.core.domain.model.selectCurrentPeriodCode
import dev.antigravity.classevivaexpressive.core.domain.model.subjectGradeAverage
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// ─────────────────────────────────────────────────────────────────────────────
// SCHEDA MATERIA — logica pura (Wave 4-B)
//
// Il colore e gli argomenti seguono la famiglia. I voti, gli obiettivi e i docenti seguono il nome intero.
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
  target?.let { GradeMath.neededForWeighted(grades, it) }?.let(GradeMath::suggestedMinimum)

/** Un voto o un obiettivo com'e' scritto in pagina: «8», «7,5». */
internal fun gradeText(value: Double): String = GradeMath.format(value).replace('.', ',')

/** L'obiettivo della materia, con la media dei voti di cui parla. */
internal data class SubjectHubGoal(
  val target: Double,
  /** Il periodo dell'obiettivo, col nome del registro; null se vale per tutto l'anno. */
  val periodLabel: String?,
  val average: Double?,
  /** Il voto che serve al prossimo, o null se non ci sono ancora voti che fanno media. */
  val needed: Double?,
)

/**
 * L'obiettivo che vale oggi: come in Voti, quello del periodo in corso o, se manca, quello senza periodo. Uno di un
 * periodo diverso non conta. Ognuno si confronta con la media dei suoi voti: del periodo, o di tutto l'anno.
 */
internal fun currentGoal(
  goals: List<SubjectGoal>,
  grades: List<Grade>,
  periods: List<Period>,
  today: LocalDate,
): SubjectHubGoal? {
  val currentCode = selectCurrentPeriodCode(periods, null, today)
    ?.takeIf { code -> code.isNotBlank() && periods.count { it.code == code } == 1 }
  val goal = goals.firstOrNull { it.periodCode == currentCode }
    ?: goals.firstOrNull { it.periodCode == null }
    ?: return null
  // Una famiglia può comprendere materie distinte, con obiettivi distinti.
  if (grades.any { !it.subject.sameSubjectAs(goal.subject) }) return null
  val period = periods.firstOrNull { it.code == goal.periodCode }
  val measured = filterGradesByPeriod(grades, periods, period?.code)
  return SubjectHubGoal(
    target = goal.targetAverage,
    periodLabel = period?.let { it.label.ifBlank { it.description } },
    average = subjectGradeAverage(measured),
    needed = neededForTarget(measured, goal.targetAverage),
  )
}

/**
 * La riga sotto il quadrante. Il quadrante e' la media dell'anno: un obiettivo di periodo dice quale periodo e con
 * che media, «Media 2° PERIODO 6,50 · per il 7 serve almeno 7,5».
 */
internal fun goalLabel(goal: SubjectHubGoal): String? {
  val target = gradeText(goal.target)
  if (goal.average == null || goal.needed == null) {
    return goal.periodLabel?.let { "$it · obiettivo $target, ancora senza media" }
  }
  val state = when {
    goal.average >= goal.target - 1e-9 -> "obiettivo $target raggiunto"
    goal.needed > 10.0 + 1e-9 -> "per il $target non basta un voto solo"
    else -> "per il $target serve almeno ${gradeText(goal.needed.coerceAtLeast(1.0))}"
  }
  return goal.periodLabel?.let { "Media $it ${formatAverage(goal.average)} · $state" }
    ?: state.replaceFirstChar { it.uppercase() }
}

/** Lo stesso obiettivo per Aria: ogni numero dice di che voti parla. */
internal fun goalAriaLines(goal: SubjectHubGoal): List<String> {
  val span = goal.periodLabel ?: "tutto l'anno"
  return listOfNotNull(
    "Obiettivo ($span): ${GradeMath.format(goal.target)}",
    goal.periodLabel?.let { "Media ($span): ${goal.average?.let(GradeMath::format) ?: "nessun voto che fa media"}" },
    when {
      goal.average == null || goal.needed == null -> null
      goal.average >= goal.target - 1e-9 -> "Obiettivo raggiunto"
      goal.needed > 10.0 + 1e-9 -> "Non basta un voto solo"
      else -> "Per l'obiettivo serve al prossimo voto: ${GradeMath.format(goal.needed.coerceAtLeast(1.0))}"
    },
  )
}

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
  val choices: List<String>,
  val title: String,
  /** Un nome di materia vero, per colore e icona (la tavolozza vuole un nome, non una chiave). */
  val subjectName: String,
  val grades: List<Grade>,
  val average: Double?,
  val goal: SubjectHubGoal?,
  val trend: List<SubjectTrendPoint>,
  val nextAssessment: AgendaItem?,
  val openHomework: List<Homework>,
  val recentTopics: List<Lesson>,
  val materials: List<MaterialItem>,
  val teacherNames: List<String>,
) {
  val isEmpty: Boolean
    get() = choices.isEmpty() && grades.isEmpty() && openHomework.isEmpty() && recentTopics.isEmpty() && nextAssessment == null

  /** La soglia del quadrante «Media annua»: solo un obiettivo che vale per tutto l'anno. */
  val yearTarget: Double?
    get() = goal?.takeIf { it.periodLabel == null }?.target
}

/**
 * Le materie della famiglia che sono di sicuro altre, non [name] scritta in un altro modo: il registro puo' chiamarla
 * «CHIMICA» nei voti e «SCIENZE INTEGRATE (CHIMICA)» nelle lezioni. E' un'altra se ha voti suoi, o se sta con [name]
 * nell'elenco delle materie. Se [name] non ha voti e in quell'elenco non c'e', e' lei il nome diverso. Nel dubbio il
 * docente resta: uno di troppo si riconosce, uno che manca no.
 */
private fun otherSubjects(name: String, grades: List<String>, registry: List<String>): Set<String> {
  val listed = registry.any { it.sameSubjectAs(name) }
  if (!listed && registry.isNotEmpty() && grades.none { it.sameSubjectAs(name) }) return emptySet()
  return (grades + if (listed) registry else emptyList())
    .filterNot { it.sameSubjectAs(name) }.mapTo(mutableSetOf(), SubjectKeys::exactKey)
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
  periods: List<Period>,
  today: LocalDate,
): SubjectHubSnapshot {
  val requested = subjectKey.trim().removePrefix(SubjectKeys.FallbackPrefix)
  val key = canonicalSubjectKey(requested)
  val subjectLessons = lessons.filter { matchesSubject(it.subject, key) }
  val registrySubjects = subjects.filter { matchesSubject(it.description, key) }
  val family = SubjectKeys.familyLabel(subjectKey.trim())
  val names = (registrySubjects.map { it.description } + grades.map { it.subject } +
    goals.map { it.subject } + subjectLessons.map { it.subject })
    .filter { matchesSubject(it, key) }.distinctBy(SubjectKeys::exactKey)
  val choices = when {
    family != null -> names.takeIf { it.size > 1 }.orEmpty()
    grades.any { it.subject.sameSubjectAs(requested) } -> emptyList()
    // Da Docenti può arrivare il nome della lezione. Anche un solo candidato può essere un'altra materia.
    else -> grades.map { it.subject }.filter { matchesSubject(it, key) }.distinctBy(SubjectKeys::exactKey)
  }
  val rawName = if (family != null) names.singleOrNull() ?: family
    else names.firstOrNull { it.sameSubjectAs(requested) } ?: requested
  val subjectGrades = grades.filter { choices.isEmpty() && it.subject.sameSubjectAs(rawName) }
  val title = rawName.trim().lowercase(Locale.ITALIAN).replaceFirstChar { it.uppercase() }

  // I docenti: quelli del registro per prima, poi chi firma piu' lezioni, poi chi mette i voti. Non quelli di un'altra
  // materia della famiglia; finche' dalla famiglia c'e' da scegliere, di tutte.
  val others = if (family != null && choices.isNotEmpty()) emptySet() else otherSubjects(
    rawName,
    grades = grades.map { it.subject }.filter { matchesSubject(it, key) },
    registry = registrySubjects.map { it.description },
  )
  val teacherNames = (
    registrySubjects.filter { SubjectKeys.exactKey(it.description) !in others }.flatMap { it.teachers } +
      subjectLessons.filter { SubjectKeys.exactKey(it.subject) !in others }
        .mapNotNull { it.teacher?.takeIf(String::isNotBlank) }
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

  return SubjectHubSnapshot(
    subjectKey = subjectKey,
    choices = choices,
    title = title,
    subjectName = rawName,
    grades = subjectGrades.sortedByDescending { it.date },
    average = subjectGradeAverage(subjectGrades),
    goal = currentGoal(goals.filter { choices.isEmpty() && it.subject.sameSubjectAs(rawName) }, subjectGrades, periods, today),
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
