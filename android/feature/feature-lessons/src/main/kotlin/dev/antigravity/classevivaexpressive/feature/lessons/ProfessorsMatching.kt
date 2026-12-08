package dev.antigravity.classevivaexpressive.feature.lessons

import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingTeacher
import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale

/**
 * Cio' che un docente ha in comune con il resto dell'app: le ultime lezioni firmate, i materiali
 * che ha condiviso in Didattica e — se compare fra i docenti dei colloqui — la sua scheda colloqui.
 *
 * I tre pezzi arrivano da repository diversi, ognuno dei quali scrive il nome a modo suo
 * ("ROSSI MARIO", "Rossi Mario", "Prof.ssa M. Rossi"): l'abbinamento passa sempre da
 * [teacherNamesMatch], mai da un confronto di stringhe.
 */
data class ProfessorLinks(
  val recentLessons: List<ProfessorLessonTopic> = emptyList(),
  val materials: List<MaterialItem> = emptyList(),
  val meetingTeacher: MeetingTeacher? = null,
) {
  companion object {
    val Empty = ProfessorLinks()
  }
}

/** Un argomento svolto dal docente, gia' pronto per la riga. */
data class ProfessorLessonTopic(
  val id: String,
  val date: String,
  val subject: String,
  val topic: String,
)

/** Quante lezioni recenti mostra il dettaglio. */
internal const val ProfessorRecentLessonsLimit = 5

/** Quanti materiali condivisi mostra il dettaglio. */
internal const val ProfessorMaterialsLimit = 6

private val diacritics = Regex("\\p{M}+")
private val nonLetters = Regex("[^a-z0-9]+")

/** I titoli di cortesia che il registro mette davanti al nome e che non identificano nessuno. */
private val honorifics = setOf(
  "prof", "profssa", "professore", "professoressa", "prof.ssa", "dott", "dottssa", "dottore",
  "dottoressa", "doc", "docente", "maestro", "maestra", "sig", "sigra", "ing", "arch",
)

/**
 * Le parole di un nome di docente: minuscole, senza accenti, senza punteggiatura e senza titoli.
 * «Prof.ssa D'Amico M.» → `[d, amico, m]`: l'apostrofo separa, ma separa allo stesso modo anche
 * dall'altra parte, quindi l'abbinamento regge.
 */
internal fun teacherNameTokens(raw: String?): List<String> {
  if (raw.isNullOrBlank()) return emptyList()
  val decomposed = Normalizer.normalize(raw.lowercase(Locale.ITALIAN), Normalizer.Form.NFD)
    .replace(diacritics, "")
  // "prof.ssa" va riconosciuto prima di perdere il punto.
  val withoutDottedTitles = decomposed
    .replace(Regex("\\b(prof|dott|sig)\\.(ssa|ra)\\b"), " ")
  return withoutDottedTitles
    .replace(nonLetters, " ")
    .split(' ')
    .filter { it.isNotBlank() && it !in honorifics }
}

private fun tokenMatches(a: String, b: String): Boolean = when {
  a == b -> true
  a.length == 1 && b.length > 1 -> b.startsWith(a)
  b.length == 1 && a.length > 1 -> a.startsWith(b)
  else -> false
}

/**
 * Vero quando i due nomi indicano lo stesso docente.
 *
 * Regola: ogni parola del nome piu' corto deve trovare una parola diversa nel piu' lungo (uguale,
 * oppure un'iniziale «M» contro «Mario»), e almeno una delle corrispondenze deve essere una parola
 * intera di tre lettere o piu' — due iniziali non bastano a riconoscere nessuno. L'ordine non conta:
 * «Rossi Mario» e «Mario Rossi» sono la stessa persona.
 */
internal fun teacherNamesMatch(a: String?, b: String?): Boolean {
  val left = teacherNameTokens(a)
  val right = teacherNameTokens(b)
  if (left.isEmpty() || right.isEmpty()) return false
  val (short, long) = if (left.size <= right.size) left to right else right to left
  val available = long.toMutableList()
  var strongMatch = false
  for (token in short) {
    val index = available.indexOfFirst { tokenMatches(token, it) }
    if (index < 0) return false
    val other = available.removeAt(index)
    if (token == other && token.length >= 3) strongMatch = true
  }
  return strongMatch
}

/**
 * Le ultime lezioni del docente con un argomento firmato: dalla piu' recente, un argomento ripetuto
 * (la stessa spiegazione su due ore) conta una volta sola.
 */
internal fun recentLessonTopics(
  teacherName: String,
  lessons: List<Lesson>,
  limit: Int = ProfessorRecentLessonsLimit,
): List<ProfessorLessonTopic> = lessons
  .asSequence()
  .filter { it.isSigned && !it.topic.isNullOrBlank() && teacherNamesMatch(teacherName, it.teacher) }
  .sortedWith(compareByDescending<Lesson> { it.date }.thenByDescending { it.time })
  .distinctBy { it.topic!!.trim().lowercase(Locale.ITALIAN) }
  .take(limit)
  .map { lesson ->
    ProfessorLessonTopic(
      id = lesson.id,
      date = lesson.date,
      subject = lesson.subject.trim(),
      topic = lesson.topic!!.trim(),
    )
  }
  .toList()

/** I materiali condivisi dal docente, dal piu' recente. */
internal fun materialsSharedBy(
  teacherName: String,
  materials: List<MaterialItem>,
  limit: Int = ProfessorMaterialsLimit,
): List<MaterialItem> = materials
  .filter { teacherNamesMatch(teacherName, it.teacherName) }
  .sortedByDescending { it.sharedAt }
  .take(limit)

/**
 * Il docente dei colloqui che corrisponde a questo. Se il nome e' ambiguo (due docenti dei colloqui
 * abbinabili, per esempio due «Rossi») non ne sceglie nessuno: un tasto che prenota con la persona
 * sbagliata e' peggio di nessun tasto.
 */
internal fun meetingTeacherFor(
  teacherName: String,
  meetingTeachers: List<MeetingTeacher>,
): MeetingTeacher? {
  val candidates = meetingTeachers.filter { teacherNamesMatch(teacherName, it.name) }
  if (candidates.size <= 1) return candidates.firstOrNull()
  val exact = candidates.filter { teacherNameTokens(it.name).sorted() == teacherNameTokens(teacherName).sorted() }
  return exact.singleOrNull()
}

/** I collegamenti di ogni docente, indicizzati per nome. */
internal fun buildProfessorLinks(
  teacherNames: List<String>,
  lessons: List<Lesson>,
  materials: List<MaterialItem>,
  meetingTeachers: List<MeetingTeacher>,
): Map<String, ProfessorLinks> = teacherNames.associateWith { name ->
  ProfessorLinks(
    recentLessons = recentLessonTopics(name, lessons),
    materials = materialsSharedBy(name, materials),
    meetingTeacher = meetingTeacherFor(name, meetingTeachers),
  )
}

private val shortItalianMonths = listOf(
  "gen", "feb", "mar", "apr", "mag", "giu", "lug", "ago", "set", "ott", "nov", "dic",
)

/** L'etichetta compatta di un giorno: «12 nov». Null se la data non e' una data ISO. */
internal fun absenceChipLabel(isoDate: String): String? {
  val date = runCatching { LocalDate.parse(isoDate.take(10)) }.getOrNull() ?: return null
  return "${date.dayOfMonth} ${shortItalianMonths[date.monthValue - 1]}"
}

/** Le etichette delle assenze probabili, dalla piu' recente, senza date illeggibili. */
internal fun absenceChipLabels(isoDates: List<String>, limit: Int = 10): List<String> = isoDates
  .sortedDescending()
  .mapNotNull(::absenceChipLabel)
  .take(limit)

/** Un numero con una cifra decimale e la virgola italiana: «7,3». */
internal fun italianDecimal(value: Double): String = String.format(Locale.ITALIAN, "%.1f", value)

/** La riga di sintesi sotto il nome nella lista: media e rigore, senza etichette lunghe. */
internal fun professorSummaryMeta(averageGrade: Double?, gradeCount: Int, strictnessScore: Int): String = buildString {
  if (averageGrade != null) append("Media ${italianDecimal(averageGrade)}")
  else if (gradeCount == 0) append("Nessun voto")
  else append(if (gradeCount == 1) "1 voto" else "$gradeCount voti")
  append(" · Rigore $strictnessScore")
}
