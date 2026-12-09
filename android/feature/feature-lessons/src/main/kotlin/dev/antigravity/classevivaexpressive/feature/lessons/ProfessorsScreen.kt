package dev.antigravity.classevivaexpressive.feature.lessons

import dev.antigravity.classevivaexpressive.core.designsystem.theme.listPaneSearchBehavior
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.AriaPublishedPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAriaOpener
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalSchoolFileViewer
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PublishAriaPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SchoolFileViewerOpener
import dev.antigravity.classevivaexpressive.core.designsystem.theme.SchoolViewerFile
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.designsystem.theme.asReadableSubject
import dev.antigravity.classevivaexpressive.core.designsystem.theme.countLabel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.nearDayLabel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.subjectPalette
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityStatus
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialAsset
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.ProfessorStats
import dev.antigravity.classevivaexpressive.core.domain.model.Subject
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectKeys
import dev.antigravity.fluidengine.ui.fluid.FluidAvatar
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChip
import dev.antigravity.fluidengine.ui.fluid.FluidDisclosureGroup
import dev.antigravity.fluidengine.ui.fluid.FluidGauge
import dev.antigravity.fluidengine.ui.fluid.FluidGaugeStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGaugeThreshold
import dev.antigravity.fluidengine.ui.fluid.FluidGlassModalPortal
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidLoadingBlock
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSearchPlacement
import dev.antigravity.fluidengine.ui.fluid.FluidSearchSpec
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.fluidExpandOrigin
import dev.antigravity.fluidengine.ui.fluid.fluidGlassGroups
import dev.antigravity.fluidengine.ui.fluid.icons.AutoAwesome
import dev.antigravity.fluidengine.ui.fluid.icons.Description
import dev.antigravity.fluidengine.ui.fluid.icons.Event
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Link
import dev.antigravity.fluidengine.ui.fluid.icons.Refresh
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProfessorsUiState(
  val professors: List<ProfessorStats> = emptyList(),
  val isRefreshing: Boolean = false,
  val selectedProfessor: ProfessorStats? = null,
  /** Lezioni, materiali e colloqui di ogni docente, per nome ([ProfessorStats.teacherName]). */
  val links: Map<String, ProfessorLinks> = emptyMap(),
) {
  fun linksFor(teacherName: String): ProfessorLinks = links[teacherName] ?: ProfessorLinks.Empty
}

/** Statistiche e collegamenti calcolati insieme, dagli stessi dati. */
private data class ProfessorsContent(
  val professors: List<ProfessorStats> = emptyList(),
  val links: Map<String, ProfessorLinks> = emptyMap(),
)

/**
 * Una sorgente accessoria (materiali, colloqui): parte vuota e resta vuota se fallisce, cosi' non
 * trattiene mai l'elenco dei docenti, che dipende solo da lezioni e voti.
 */
private fun <T> Flow<List<T>>.optionalSource(): Flow<List<T>> =
  catch { emit(emptyList()) }.onStart { emit(emptyList()) }

@HiltViewModel
class ProfessorsViewModel @Inject constructor(
  private val lessonsRepository: LessonsRepository,
  private val gradesRepository: GradesRepository,
  private val materialsRepository: MaterialsRepository,
  private val meetingsRepository: MeetingsRepository,
) : ViewModel() {
  private val isRefreshing = MutableStateFlow(false)
  private val selectedProfessor = MutableStateFlow<ProfessorStats?>(null)
  private var materialJob: Job? = null

  private val content: Flow<ProfessorsContent> = combine(
    lessonsRepository.observeLessons(),
    gradesRepository.observeGrades(),
    gradesRepository.observeSubjects(),
    materialsRepository.observeMaterials().optionalSource(),
    meetingsRepository.observeMeetingTeachers().optionalSource(),
  ) { lessons, grades, subjects, materials, meetingTeachers ->
    val professors = computeProfessorStats(lessons, grades, subjects)
    ProfessorsContent(
      professors = professors,
      links = buildProfessorLinks(professors.map { it.teacherName }, lessons, materials, meetingTeachers),
    )
  }

  val state = combine(
    content,
    isRefreshing,
    selectedProfessor,
  ) { content, refreshing, selected ->
    ProfessorsUiState(
      professors = content.professors,
      isRefreshing = refreshing,
      selectedProfessor = selected,
      links = content.links,
    )
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfessorsUiState())

  fun selectProfessor(prof: ProfessorStats) {
    selectedProfessor.value = prof
  }

  fun dismissProfessor() {
    selectedProfessor.value = null
  }

  fun refresh() {
    if (isRefreshing.value) return
    viewModelScope.launch {
      isRefreshing.value = true
      try {
        lessonsRepository.refreshLessons(force = true)
        gradesRepository.refreshGrades(force = true)
        // Accessori: non bloccano l'indicatore e un errore non tocca la pagina.
        launch { quietly { materialsRepository.refreshMaterials(force = false) } }
        launch { quietly { meetingsRepository.refreshMeetings(force = false) } }
      } finally {
        isRefreshing.value = false
      }
    }
  }

  /** Apre un materiale condiviso dal docente; una richiesta nuova annulla quella ancora in corso. */
  fun openMaterial(
    item: MaterialItem,
    onAsset: (MaterialAsset) -> Unit,
    onError: (String) -> Unit,
  ) {
    materialJob?.cancel()
    materialJob = viewModelScope.launch {
      materialsRepository.openAsset(item)
        .onSuccess(onAsset)
        .onFailure { error ->
          if (error is CancellationException) throw error
          onError(error.message ?: "Apertura del materiale non riuscita")
        }
    }
  }

  private suspend fun quietly(block: suspend () -> Unit) {
    try {
      block()
    } catch (error: CancellationException) {
      throw error
    } catch (ignored: Exception) {
      // Una sorgente accessoria che non risponde lascia la sezione vuota.
    }
  }
}

// ─── Algoritmo principale ────────────────────────────────────────────────────

private fun computeProfessorStats(
  lessons: List<Lesson>,
  grades: List<Grade>,
  subjects: List<Subject>,
): List<ProfessorStats> {

  // Giorni scolastici effettivi: se nessuna lezione ha un docente, quel giorno
  // viene trattato come chiusura e non pesa sulle presenze attese.
  val openSchoolDates = lessons
    .groupBy { it.date }
    .filterValues { dayLessons -> dayLessons.any { it.isSigned && !it.teacher.isNullOrBlank() } }
    .keys
    .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
    .distinct()

  // Professori "ufficiali" dalla lista materie Classeviva (esclude supplenti)
  val officialTeachers: Set<String> = subjects
    .flatMap { it.teachers }
    .map { it.trim() }
    .filter { it.isNotBlank() }
    .toSet()
  val officialNormalized: Set<String> = officialTeachers.map { it.lowercase() }.toSet()

  // Tutti i teacher presenti nelle lezioni e voti
  val fromLessons = lessons.mapNotNull { lesson ->
    lesson.teacher?.trim()?.takeIf { lesson.isSigned && it.isNotBlank() }
  }.distinct()
  val fromGrades = grades.mapNotNull { it.teacher?.trim()?.takeIf { t -> t.isNotBlank() } }.distinct()
  val candidates = (fromLessons + fromGrades).distinct()

  // Filtro: mantieni solo i prof ufficiali (o, se la lista materie non è ancora caricata,
  // solo chi ha insegnato in ≥ 4 settimane distinte — esclude quasi tutti i supplenti)
  val ourTeachers = candidates.filter { teacher ->
    if (officialNormalized.isNotEmpty()) {
      teacher.lowercase() in officialNormalized
    } else {
      val teacherDates = lessons
        .filter { it.isSigned && it.teacher?.trim() == teacher }
        .mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }
      val distinctWeeks = teacherDates
        .map { it.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
        .distinct().size
      distinctWeeks >= 4
    }
  }.sorted()

  return ourTeachers.map { teacher ->
    buildProfessorStats(teacher, lessons, grades, openSchoolDates)
  }
}

private fun buildProfessorStats(
  teacher: String,
  allLessons: List<Lesson>,
  allGrades: List<Grade>,
  allDatasetDates: List<LocalDate>,
): ProfessorStats {
  val teacherLessons = allLessons.filter { it.isSigned && it.teacher?.trim() == teacher }
  val teacherGrades = allGrades.filter { it.teacher?.trim() == teacher }

  val subjectsFromLessons = teacherLessons.map { it.subject.trim() }.distinct()
  val subjectsFromGrades = teacherGrades.map { it.subject.trim() }.distinct()
  val allSubjects = (subjectsFromLessons + subjectsFromGrades).distinct()

  // ── Presenza (algoritmo smart multi-materia) ────────────────────────────
  // Per professori con più materie (es. Matematica+Fisica oppure
  // Storia+Filosofia+Fisica), consideriamo presente anche quando
  // le materie vengono invertite di ordine rispetto al solito.
  val teacherSubjectsLower = allSubjects.map { it.lowercase() }.toSet()

  // Tutte le date in cui il prof ha firmato qualsiasi materia
  val lessonDates = teacherLessons
    .mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }

  // Se il prof ha più materie, cerchiamo anche le date dove un'altra lezione
  // nella stessa materia è firmata da un nome simile (varianti del nome)
  val teacherNameLower = teacher.lowercase()
  val teacherSurname = teacher.split(" ").firstOrNull()?.lowercase().orEmpty()

  // Date in cui QUALSIASI delle materie del prof è stata tenuta
  // da qualcuno con lo stesso cognome (gestisce varianti di nome)
  val subjectDates = if (allSubjects.size > 1) {
    allLessons
      .filter { lesson ->
        val subj = lesson.subject.trim().lowercase()
        val lessonTeacher = lesson.teacher?.trim()?.lowercase().orEmpty()
        lesson.isSigned && subj in teacherSubjectsLower && (
          lessonTeacher == teacherNameLower ||
          lessonTeacher.startsWith(teacherSurname)
        )
      }
      .mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }
  } else {
    lessonDates
  }

  val allTeacherDates = (lessonDates + subjectDates).distinct()

  val lessonDatesByWeekday = allTeacherDates.groupBy { it.dayOfWeek }
  val datasetDatesByWeekday = allDatasetDates.groupBy { it.dayOfWeek }

  // Giorni tipici: giorni della settimana in cui il prof ha insegnato
  // in almeno il 25% delle volte che quel giorno era presente nel dataset.
  val typicalDays: Set<DayOfWeek> = lessonDatesByWeekday.filter { (day, dates) ->
    val totalOccurrences = datasetDatesByWeekday[day]?.size ?: 0
    totalOccurrences > 0 && (dates.size.toFloat() / totalOccurrences) >= 0.25f
  }.keys

  val expectedDays: Int
  val actualDays: Int
  val absenceDays: List<String>

  val distinctLessonDates = allTeacherDates.distinct()

  if (typicalDays.isEmpty()) {
    val teacherWeeks = allTeacherDates
      .map { it.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
      .distinct().size
    val totalWeeks = allDatasetDates
      .map { it.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
      .distinct().size
    expectedDays = totalWeeks
    actualDays = teacherWeeks
    absenceDays = emptyList()
  } else {
    expectedDays = allDatasetDates.count { it.dayOfWeek in typicalDays }
    actualDays = distinctLessonDates.count { it.dayOfWeek in typicalDays }
    absenceDays = allDatasetDates
      .filter { date -> date.dayOfWeek in typicalDays && distinctLessonDates.none { it == date } }
      .map { it.toString() }
      .sorted()
  }

  val presenceRate = if (expectedDays == 0) 0f
  else (actualDays.toFloat() / expectedDays).coerceIn(0f, 1f)

  // ── Voti & Indice di rigore ─────────────────────────────────────────────
  val gradeCount = teacherGrades.size
  val averageGrade = teacherGrades
    .mapNotNull { it.numericValue }
    .takeIf { it.isNotEmpty() }
    ?.average()
  val mostFrequentType = teacherGrades
    .map { it.type }
    .takeIf { it.isNotEmpty() }
    ?.groupingBy { it }
    ?.eachCount()
    ?.maxByOrNull { it.value }
    ?.key

  val lessonCount = teacherLessons.size.coerceAtLeast(1)
  val evaluationDensity = gradeCount.toFloat() / lessonCount.toFloat()
  val writtenTypes = setOf("scritto", "compito in classe", "verifica", "test", "written")
  val writtenCount = teacherGrades.count { it.type.lowercase() in writtenTypes }
  val writtenExamRatio = if (gradeCount > 0) writtenCount.toFloat() / gradeCount.toFloat() else 0f
  val avgGradeWeight = teacherGrades
    .mapNotNull { it.weight }
    .takeIf { it.isNotEmpty() }
    ?.average()?.toFloat() ?: 1f
  val topicCoverageRate = teacherLessons
    .count { !it.topic.isNullOrBlank() }
    .toFloat() / lessonCount.toFloat()

  // Punteggio di rigore multi-fattore
  val densityScore = (evaluationDensity * 30f).coerceIn(0f, 30f)
  val writtenScore = (writtenExamRatio * 25f).coerceIn(0f, 25f)
  val weightScore = ((avgGradeWeight - 0.5f) * 20f).coerceIn(0f, 20f)
  val topicScore = (topicCoverageRate * 25f).coerceIn(0f, 25f)

  val strictnessScore = (densityScore + writtenScore + weightScore + topicScore).toInt().coerceIn(0, 100)
  val strictnessLabel = when {
    strictnessScore >= 75 -> "Molto esigente"
    strictnessScore >= 55 -> "Esigente"
    strictnessScore >= 35 -> "Equilibrato"
    else -> "Morbido"
  }

  // ── Profilo (curiosita') ─────────────────────────────────────────────────
  val teacherWeeks = distinctLessonDates
    .map { it.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }
    .distinct()
    .sorted()
  
  var maxStreak = 0
  var currentStreak = 0
  var lastWeek: LocalDate? = null
  for (week in teacherWeeks) {
    if (lastWeek == null || week == lastWeek.plusWeeks(1)) {
      currentStreak++
    } else {
      currentStreak = 1
    }
    maxStreak = maxOf(maxStreak, currentStreak)
    lastWeek = week
  }

  val favoriteDay = lessonDates
    .groupBy { it.dayOfWeek }
    .maxByOrNull { it.value.size }
    ?.key?.value

  // Ratio di materie diverse insegnate nello stesso giorno (subject swap)
  val subjectSwapDays = distinctLessonDates.count { date ->
    val daySubjects = teacherLessons
      .filter { it.date == date.toString() }
      .map { it.subject.trim().lowercase() }
      .distinct()
    daySubjects.size > 1
  }
  val swapRate = if (distinctLessonDates.isNotEmpty())
    subjectSwapDays.toFloat() / distinctLessonDates.size.toFloat() else 0f

  // Prima ora più frequente
  val favoriteHour = teacherLessons
    .mapNotNull { lesson ->
      runCatching { java.time.LocalTime.parse(lesson.time) }.getOrNull()?.hour
    }
    .takeIf { it.isNotEmpty() }
    ?.groupingBy { it }
    ?.eachCount()
    ?.maxByOrNull { it.value }
    ?.key

  // Frequenza argomenti ripetuti (pigrizia didattica?)
  val topicRepeatRate = teacherLessons
    .mapNotNull { it.topic?.trim()?.lowercase()?.takeIf(String::isNotBlank) }
    .takeIf { it.isNotEmpty() }
    ?.let { topics ->
      val unique = topics.distinct().size
      1f - (unique.toFloat() / topics.size.toFloat())
    } ?: 0f

  // Un soprannome sobrio, senza emoji: il profilo e' una curiosita', non un verdetto.
  val funNickname = when {
    presenceRate < 0.5f -> "Il Fantasma"
    presenceRate < 0.65f -> "L'Ombra"
    strictnessScore > 85 -> "L'Inflessibile"
    strictnessScore > 75 -> "Il Rigoroso"
    evaluationDensity > 1.0f -> "Pioggia di voti"
    evaluationDensity > 0.6f -> "Il Maratoneta dei voti"
    topicCoverageRate > 0.95f && topicRepeatRate < 0.1f -> "Il Perfezionista"
    topicCoverageRate > 0.90f -> "Il Metodico"
    swapRate > 0.5f -> "Il Giocoliere delle materie"
    allSubjects.size > 2 -> "Il Tuttofare"
    allSubjects.size > 1 -> "Il Trasformista"
    maxStreak > 12 -> "Presenza costante"
    maxStreak > 8 -> "L'Inamovibile"
    topicRepeatRate > 0.4f -> "Il Ripasso continuo"
    favoriteHour != null && favoriteHour >= 11 -> "Il Tardo mattino"
    favoriteHour != null && favoriteHour <= 8 -> "Il Mattiniero"
    presenceRate > 0.95f -> "Il Puntuale"
    else -> "Il Pilastro"
  }

  return ProfessorStats(
    teacherName = teacher,
    subjects = allSubjects,
    expectedDays = expectedDays,
    actualDays = actualDays,
    presenceRate = presenceRate,
    absenceDays = absenceDays.takeLast(10),
    gradeCount = gradeCount,
    averageGrade = averageGrade,
    mostFrequentGradeType = mostFrequentType,
    strictnessScore = strictnessScore,
    strictnessLabel = strictnessLabel,
    evaluationDensity = evaluationDensity,
    writtenExamRatio = writtenExamRatio,
    avgGradeWeight = avgGradeWeight,
    topicCoverageRate = topicCoverageRate,
    longestPresenceStreakWeeks = maxStreak,
    favoriteDayOfWeek = favoriteDay,
    funNickname = funNickname,
  )
}

private fun DayOfWeek.italianName(): String = when (this) {
  DayOfWeek.MONDAY -> "lunedì"
  DayOfWeek.TUESDAY -> "martedì"
  DayOfWeek.WEDNESDAY -> "mercoledì"
  DayOfWeek.THURSDAY -> "giovedì"
  DayOfWeek.FRIDAY -> "venerdì"
  DayOfWeek.SATURDAY -> "sabato"
  DayOfWeek.SUNDAY -> "domenica"
}

/** Le frasi del profilo: fatti, non battute. Vuota quando non c'e' niente da dire. */
internal fun professorProfileFacts(prof: ProfessorStats): List<String> = listOfNotNull(
  prof.longestPresenceStreakWeeks.takeIf { it > 1 }?.let {
    "Presente per ${countLabel(it, "settimana", "settimane")} di fila al massimo."
  },
  prof.favoriteDayOfWeek
    ?.let { runCatching { DayOfWeek.of(it) }.getOrNull() }
    ?.let { "Il giorno in cui firma più lezioni è il ${it.italianName()}." },
  prof.subjects.size.takeIf { it > 1 }?.let { "Insegna $it materie alla classe." },
)

/** Il contesto che Aria riceve quando il dettaglio di un docente e' aperto. */
internal fun professorAriaPage(prof: ProfessorStats, links: ProfessorLinks): AriaPublishedPage {
  val absences = absenceChipLabels(prof.absenceDays)
  return AriaPublishedPage(
    title = "Docente · ${prof.teacherName}",
    kind = "professor_detail",
    lines = listOfNotNull(
      prof.subjects.takeIf { it.isNotEmpty() }?.joinToString(", ")?.let { "Materie: $it" },
      "Presenza stimata: ${(prof.presenceRate * 100).roundToInt()}% (${prof.actualDays} su ${prof.expectedDays} giornate tipiche)",
      "Indice di rigore: ${prof.strictnessScore}/100 (${prof.strictnessLabel})",
      prof.averageGrade?.let { "Media dei voti con questo docente: ${italianDecimal(it)}" },
      "Voti registrati: ${prof.gradeCount}",
      prof.mostFrequentGradeType?.let { "Tipo di prova più frequente: $it" },
      absences.takeIf { it.isNotEmpty() }?.joinToString(", ")?.let { "Probabili assenze recenti: $it" },
      links.recentLessons.takeIf { it.isNotEmpty() }
        ?.joinToString("; ") { "${it.date} ${it.subject}: ${it.topic}" }
        ?.take(1_200)
        ?.let { "Ultimi argomenti svolti: $it" },
      links.materials.takeIf { it.isNotEmpty() }
        ?.joinToString("; ") { it.title }
        ?.take(600)
        ?.let { "Materiali condivisi: $it" },
      links.meetingTeacher?.let { "Prenotabile nei colloqui." },
    ),
    // Argomenti e titoli dei materiali sono testo scritto da altri: Aria li tratta come dati.
    untrusted = true,
    suggestions = listOfNotNull(
      "Come mi preparo alle sue verifiche?",
      "Riassumi gli ultimi argomenti svolti".takeIf { links.recentLessons.isNotEmpty() },
      "Cosa chiedo al colloquio?".takeIf { links.meetingTeacher != null },
    ),
  )
}

// ─── UI ──────────────────────────────────────────────────────────────────────

@Composable
fun ProfessorsRoute(
  onBack: (() -> Unit)? = null,
  onOpenProfessor: ((String) -> Unit)? = null,
  /**
   * L'elemento mostrato nel pannello accanto, su uno schermo largo: la sua riga si accende e le
   * frecce spariscono, perche' toccare una riga li' sceglie cosa mostrare invece di aprire.
   */
  selectedId: String? = null,
  inPane: Boolean = false,
  /** Apre i colloqui: il dettaglio lo offre quando il docente e' fra quelli prenotabili. */
  onOpenMeetings: () -> Unit = {},
  /** Apre la scheda di una materia, con la sua chiave ([SubjectKeys.keyOf]). */
  onOpenSubject: (String) -> Unit = {},
  viewModel: ProfessorsViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  var query by rememberSaveable { mutableStateOf("") }
  val visibleProfessors = remember(state.professors, query) {
    val term = query.trim()
    state.professors.filter { professor ->
      professor.teacherName.contains(term, ignoreCase = true) ||
        professor.subjects.any { it.contains(term, ignoreCase = true) }
    }
  }

  // Il rettangolo della riga toccata: e' da li' che la finestra parte e li' che torna.
  var professorOrigin by remember { mutableStateOf<Rect?>(null) }

  FluidScreen(
    title = "Docenti",
    ambient = FeatureIdentity.People.ambient(),
    onBack = onBack,
    toolbar = {
      button("refresh", FluidIcons.Refresh, "Aggiorna", viewModel::refresh)
    },
    search = FluidSearchSpec(
      query = query,
      onQueryChange = { query = it },
      placement = FluidSearchPlacement.TopBar,
      behavior = listPaneSearchBehavior(inPane, query),
      prompt = "Cerca docenti o materie",
    ),
    isRefreshing = state.isRefreshing,
    onRefresh = viewModel::refresh,
    itemSpacing = 12.dp,
  ) {
    if (state.professors.isEmpty()) {
      item {
        if (state.isRefreshing) {
          FluidLoadingBlock()
        } else {
          FluidEmptyState(
            title = "Nessun docente rilevato",
            detail = "Le statistiche appariranno dopo che lezioni e voti saranno sincronizzati.",
          )
        }
      }
    } else {
      if (visibleProfessors.isEmpty()) {
        item { FluidEmptyState("Nessun docente corrispondente", "Prova con un altro nome o materia.") }
      }
      fluidGlassGroups(visibleProfessors) { prof ->
        var rowBounds by remember { mutableStateOf<Rect?>(null) }
        ProfessorRow(
          prof = prof,
          modifier = Modifier.fluidExpandOrigin { rowBounds = it },
          selected = inPane && prof.teacherName == selectedId,
          disclosure = !inPane,
          onClick = {
            professorOrigin = rowBounds
            if (onOpenProfessor != null) onOpenProfessor(prof.teacherName) else viewModel.selectProfessor(prof)
          },
        )
      }
    }
  }

  // Portale, non sheet: dichiarato sempre, cosi' l'uscita non si smonta insieme alla selezione.
  FluidGlassModalPortal(
    item = if (onOpenProfessor == null) state.selectedProfessor else null,
    onDismissRequest = viewModel::dismissProfessor,
    origin = { professorOrigin },
    paneTitle = "Dettaglio docente",
  ) { prof ->
    val opener = rememberProfessorMaterialOpener(viewModel)
    LazyColumn(
      modifier = Modifier.fillMaxWidth(),
      contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
    ) {
      item(key = "professor-detail:${prof.teacherName}") {
        ProfessorDetailBody(
          prof = prof,
          links = state.linksFor(prof.teacherName),
          onOpenSubject = onOpenSubject,
          onOpenMeetings = onOpenMeetings,
          onOpenMaterial = opener::open,
          materialMessage = opener.message,
        )
      }
    }
  }
}

@Composable
fun ProfessorDetailRoute(
  teacherName: String,
  onBack: (() -> Unit)?,
  modifier: Modifier = Modifier,
  /** Apre i colloqui: il dettaglio lo offre quando il docente e' fra quelli prenotabili. */
  onOpenMeetings: () -> Unit = {},
  /** Apre la scheda di una materia, con la sua chiave ([SubjectKeys.keyOf]). */
  onOpenSubject: (String) -> Unit = {},
  viewModel: ProfessorsViewModel = hiltViewModel(),
) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val professor = state.professors.firstOrNull { it.teacherName == teacherName }
  val opener = rememberProfessorMaterialOpener(viewModel)

  FluidScreen(
    title = "Dettaglio docente",
    ambient = FeatureIdentity.People.ambient(),
    modifier = modifier,
    onBack = onBack,
  ) {
    if (professor == null) {
      item(key = "professor-detail-missing") {
        FluidEmptyState(
          title = "Docente non disponibile",
          detail = "Il profilo potrebbe non essere ancora stato ricostruito dai dati sincronizzati.",
        )
      }
    } else {
      item(key = "professor-detail:${professor.teacherName}") {
        ProfessorDetailBody(
          prof = professor,
          links = state.linksFor(professor.teacherName),
          onOpenSubject = onOpenSubject,
          onOpenMeetings = onOpenMeetings,
          onOpenMaterial = opener::open,
          materialMessage = opener.message,
        )
      }
    }
  }
}

// ─── Lista ───────────────────────────────────────────────────────────────────

@Composable
private fun ProfessorRow(
  prof: ProfessorStats,
  selected: Boolean,
  disclosure: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  FluidListRow(
    modifier = modifier,
    title = prof.teacherName,
    subtitle = prof.subjects.joinToString(", ") { it.asReadableSubject() }.ifBlank { "Materia non specificata" },
    meta = professorSummaryMeta(prof.averageGrade, prof.gradeCount, prof.strictnessScore),
    leading = { ProfessorAvatar(prof, size = 40.dp) },
    leadingTile = false,
    badge = {
      FluidGauge(
        value = prof.presenceRate * 100f,
        range = 0f..100f,
        style = FluidGaugeStyle.Ring,
        label = "Presenza",
        valueText = { "${it.roundToInt()}%" },
        color = presenceColor(prof.presenceRate),
        size = 40.dp,
      )
    },
    onClick = onClick,
    selected = selected,
    disclosure = disclosure,
    animatePress = true,
  )
}

/** Il monogramma del docente, nel colore della sua prima materia. */
@Composable
private fun ProfessorAvatar(prof: ProfessorStats, size: Dp) {
  val palette = subjectPalette()
  val color = prof.subjects.firstOrNull()?.let { palette.fill(it) } ?: Color.Unspecified
  FluidAvatar(
    name = prof.teacherName,
    size = size,
    color = color,
    contentDescription = null,
  )
}

/** Sotto il 65% la presenza e' un segnale: l'anello lo dice col colore dell'errore. */
@Composable
private fun presenceColor(rate: Float): Color =
  if (rate < 0.65f) MaterialTheme.colorScheme.error else Color.Unspecified

// ─── Dettaglio (uno solo, per la pagina e per il pannello) ──────────────────

@Stable
private class ProfessorMaterialOpener(
  private val messageState: MutableState<String?>,
  private val onOpen: (MaterialItem) -> Unit,
) {
  /** L'esito dell'ultima apertura quando non e' un file da mostrare: un errore o un testo breve. */
  val message: String? get() = messageState.value

  fun open(item: MaterialItem) {
    messageState.value = null
    onOpen(item)
  }
}

@Composable
private fun rememberProfessorMaterialOpener(viewModel: ProfessorsViewModel): ProfessorMaterialOpener {
  val context = LocalContext.current
  val viewer = LocalSchoolFileViewer.current
  val allowLeaving = LocalAllowAppLeaving.current
  val message = remember { mutableStateOf<String?>(null) }
  return remember(viewModel, context, viewer, allowLeaving) {
    ProfessorMaterialOpener(message) { item ->
      viewModel.openMaterial(
        item = item,
        onAsset = { asset ->
          val preview = asset.textPreview?.takeIf(String::isNotBlank)
          when {
            preview != null -> message.value = preview.take(600)
            !context.openMaterialAsset(asset, item, viewer, allowLeaving) ->
              message.value = "Nessun contenuto o link disponibile per «${item.title}»."
          }
        },
        onError = { error -> message.value = error },
      )
    }
  }
}

private fun Context.openMaterialAsset(
  asset: MaterialAsset,
  item: MaterialItem,
  viewer: SchoolFileViewerOpener?,
  allowLeaving: () -> Unit,
): Boolean {
  val contentUri = asset.contentUri?.takeIf(String::isNotBlank)
  if (contentUri != null) {
    val uri = runCatching { Uri.parse(contentUri) }.getOrNull() ?: return false
    val mimeType = asset.mimeType?.takeIf(String::isNotBlank)
      ?: runCatching { contentResolver.getType(uri) }.getOrNull()
    if (viewer != null) {
      viewer.open(
        SchoolViewerFile(
          uri = uri,
          name = asset.fileName?.takeIf(String::isNotBlank) ?: item.title,
          mimeType = mimeType,
          identity = "material:${asset.id}",
        ),
      )
      return true
    }
    val intent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, mimeType ?: "application/octet-stream")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    allowLeaving()
    return runCatching { startActivity(intent); true }.getOrDefault(false)
  }
  val externalUrl = asset.externalUrl?.takeIf(String::isNotBlank) ?: return false
  allowLeaving()
  return runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(externalUrl))); true }.getOrDefault(false)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfessorDetailBody(
  prof: ProfessorStats,
  links: ProfessorLinks,
  onOpenSubject: (String) -> Unit,
  onOpenMeetings: () -> Unit,
  onOpenMaterial: (MaterialItem) -> Unit,
  materialMessage: String?,
  modifier: Modifier = Modifier,
) {
  PublishAriaPage(remember(prof, links) { professorAriaPage(prof, links) })
  val openAria = LocalAriaOpener.current
  val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    // ── Persona ──────────────────────────────────────────────────────────
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(16.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      ProfessorAvatar(prof, size = 64.dp)
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(prof.teacherName, style = MaterialTheme.typography.headlineSmall)
        Text(
          text = professorSummaryMeta(prof.averageGrade, prof.gradeCount, prof.strictnessScore),
          style = MaterialTheme.typography.bodyMedium,
          color = secondaryText,
        )
      }
    }
    if (prof.subjects.isNotEmpty()) {
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        prof.subjects.forEach { subject ->
          FluidChip(
            label = subject.asReadableSubject(),
            selected = false,
            onClick = { onOpenSubject(SubjectKeys.keyOf(subject) ?: subject) },
          )
        }
      }
    }

    // ── Presenza e rigore ────────────────────────────────────────────────
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      DetailGauge(
        modifier = Modifier.weight(1f),
        caption = "${prof.actualDays} su ${prof.expectedDays} giornate tipiche",
      ) {
        FluidGauge(
          value = prof.presenceRate * 100f,
          range = 0f..100f,
          label = "Presenza",
          valueText = { "${it.roundToInt()}%" },
          minLabel = "",
          maxLabel = "",
          color = presenceColor(prof.presenceRate),
          size = 120.dp,
        )
      }
      DetailGauge(
        modifier = Modifier.weight(1f),
        caption = prof.strictnessLabel,
      ) {
        FluidGauge(
          value = prof.strictnessScore.toFloat(),
          range = 0f..100f,
          label = "Rigore",
          valueText = { it.roundToInt().toString() },
          minLabel = "",
          maxLabel = "",
          thresholds = remember { listOf(FluidGaugeThreshold(55f), FluidGaugeThreshold(75f)) },
          size = 120.dp,
        )
      }
    }

    // ── Azioni ───────────────────────────────────────────────────────────
    val canBook = links.meetingTeacher != null
    if (canBook || openAria != null) {
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (canBook) {
          FluidButton(
            text = "Prenota colloquio",
            onClick = onOpenMeetings,
            style = FluidButtonStyle.Filled,
            leading = { FluidIcon(FluidIcons.Event, contentDescription = null) },
          )
        }
        if (openAria != null) {
          FluidButton(
            text = "Chiedi ad Aria",
            onClick = openAria,
            style = FluidButtonStyle.Tinted,
            leading = { FluidIcon(FluidIcons.AutoAwesome, contentDescription = null) },
          )
        }
      }
    }

    // ── Assenze probabili ────────────────────────────────────────────────
    val absenceChips = remember(prof.absenceDays) { absenceChipLabels(prof.absenceDays) }
    if (absenceChips.isNotEmpty()) {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FluidSectionHeader("Assenze probabili", detail = "Giorni tipici senza una sua lezione firmata.")
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          absenceChips.forEach { label -> FluidStatusBadge(label, tone = FluidTone.Warning) }
        }
      }
    }

    // ── Ultime lezioni ───────────────────────────────────────────────────
    if (links.recentLessons.isNotEmpty()) {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FluidSectionHeader("Ultime lezioni")
        FluidListGroup(glass = true) {
          links.recentLessons.forEachIndexed { index, lesson ->
            if (index > 0) FluidListDivider()
            FluidListRow(
              title = lesson.topic,
              subtitle = listOf(
                nearDayLabel(lesson.date).replaceFirstChar { it.uppercase() },
                lesson.subject.asReadableSubject(),
              ).filter(String::isNotBlank).joinToString(" · "),
              titleMaxLines = 3,
              disclosure = false,
              animatePress = false,
            )
          }
        }
      }
    }

    // ── Materiali condivisi ──────────────────────────────────────────────
    if (links.materials.isNotEmpty()) {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FluidSectionHeader("Materiali condivisi")
        FluidListGroup(glass = true) {
          links.materials.forEachIndexed { index, material ->
            if (index > 0) FluidListDivider()
            val available = material.capabilityState.status != CapabilityStatus.UNAVAILABLE
            val isLink = material.objectType.equals("link", ignoreCase = true)
            FluidListRow(
              title = material.title.ifBlank { "Materiale senza titolo" },
              subtitle = listOfNotNull(
                material.folderName.takeIf(String::isNotBlank),
                material.sharedAt.takeIf(String::isNotBlank)?.let { nearDayLabel(it.take(10)) },
              ).joinToString(" · "),
              leading = {
                FluidIcon(if (isLink) FluidIcons.Link else FluidIcons.Description, contentDescription = null)
              },
              onClick = if (available) ({ onOpenMaterial(material) }) else null,
              disclosure = available,
              animatePress = available,
            )
          }
        }
        materialMessage?.let {
          Text(it, style = MaterialTheme.typography.bodySmall, color = secondaryText)
        }
      }
    }

    // ── Indicatori dettagliati ───────────────────────────────────────────
    FluidDisclosureGroup(
      title = "Indicatori dettagliati",
      summary = "Rigore ${prof.strictnessScore}/100",
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        IndicatorBar(
          label = "Voti per lezione",
          value = prof.evaluationDensity,
          max = maxOf(1f, prof.evaluationDensity),
          valueText = { italianDecimal(it.toDouble()) },
        )
        IndicatorBar(
          label = "Prove scritte",
          value = prof.writtenExamRatio * 100f,
          max = 100f,
          valueText = { "${it.roundToInt()}%" },
        )
        IndicatorBar(
          label = "Lezioni con argomento firmato",
          value = prof.topicCoverageRate * 100f,
          max = 100f,
          valueText = { "${it.roundToInt()}%" },
        )
        DetailLine("Peso medio dei voti", italianDecimal(prof.avgGradeWeight.toDouble()))
        DetailLine("Voti registrati", prof.gradeCount.toString())
        prof.mostFrequentGradeType?.takeIf(String::isNotBlank)?.let { DetailLine("Tipo di prova più frequente", it) }
      }
    }

    // ── Profilo ──────────────────────────────────────────────────────────
    val facts = remember(prof) { professorProfileFacts(prof) }
    if (prof.funNickname.isNotBlank() || facts.isNotEmpty()) {
      FluidDisclosureGroup(
        title = "Profilo",
        summary = prof.funNickname.takeIf(String::isNotBlank),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (prof.funNickname.isNotBlank()) {
            Text(prof.funNickname, style = MaterialTheme.typography.titleMedium)
          }
          facts.forEach { fact ->
            Text(fact, style = MaterialTheme.typography.bodyMedium, color = secondaryText)
          }
        }
      }
    }
  }
}

@Composable
private fun DetailGauge(
  caption: String,
  modifier: Modifier = Modifier,
  gauge: @Composable () -> Unit,
) {
  Column(
    modifier = modifier,
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    gauge()
    Text(
      text = caption,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun IndicatorBar(
  label: String,
  value: Float,
  max: Float,
  valueText: (Float) -> String,
) {
  FluidGauge(
    value = value,
    range = 0f..max,
    modifier = Modifier.fillMaxWidth(),
    style = FluidGaugeStyle.Capacity,
    label = label,
    valueText = valueText,
    minLabel = "",
    maxLabel = "",
  )
}

@Composable
private fun DetailLine(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = label,
      modifier = Modifier.weight(1f),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(text = value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
  }
}
