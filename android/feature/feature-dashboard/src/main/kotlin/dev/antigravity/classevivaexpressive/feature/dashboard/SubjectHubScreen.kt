package dev.antigravity.classevivaexpressive.feature.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.designsystem.theme.AriaPublishedPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.FeatureIdentity
import dev.antigravity.classevivaexpressive.core.designsystem.theme.GradePill
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalAllowAppLeaving
import dev.antigravity.classevivaexpressive.core.designsystem.theme.LocalSchoolFileViewer
import dev.antigravity.classevivaexpressive.core.designsystem.theme.PublishAriaPage
import dev.antigravity.classevivaexpressive.core.designsystem.theme.VividBadge
import dev.antigravity.classevivaexpressive.core.designsystem.theme.ambient
import dev.antigravity.classevivaexpressive.core.designsystem.theme.subjectIcon
import dev.antigravity.classevivaexpressive.core.designsystem.theme.subjectPalette
import dev.antigravity.classevivaexpressive.core.domain.math.GradeMath
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaItem
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialAsset
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingTeacher
import dev.antigravity.classevivaexpressive.core.domain.model.MeetingsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Subject
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectGoal
import dev.antigravity.fluidengine.ui.fluid.FluidAvatar
import dev.antigravity.fluidengine.ui.fluid.FluidButton
import dev.antigravity.fluidengine.ui.fluid.FluidButtonSize
import dev.antigravity.fluidengine.ui.fluid.FluidButtonStyle
import dev.antigravity.fluidengine.ui.fluid.FluidChartSeries
import dev.antigravity.fluidengine.ui.fluid.FluidCheckbox
import dev.antigravity.fluidengine.ui.fluid.FluidFileStatus
import dev.antigravity.fluidengine.ui.fluid.FluidFileTile
import dev.antigravity.fluidengine.ui.fluid.FluidGauge
import dev.antigravity.fluidengine.ui.fluid.FluidGaugeStyle
import dev.antigravity.fluidengine.ui.fluid.FluidGaugeThreshold
import dev.antigravity.fluidengine.ui.fluid.FluidIcon
import dev.antigravity.fluidengine.ui.fluid.FluidLineChart
import dev.antigravity.fluidengine.ui.fluid.FluidLoadingBlock
import dev.antigravity.fluidengine.ui.fluid.FluidRulerDial
import dev.antigravity.fluidengine.ui.fluid.FluidScreen
import dev.antigravity.fluidengine.ui.fluid.FluidSectionHeader
import dev.antigravity.fluidengine.ui.fluid.FluidVividCard
import dev.antigravity.fluidengine.ui.fluid.icons.CalendarMonth
import dev.antigravity.fluidengine.ui.fluid.icons.FluidIcons
import dev.antigravity.fluidengine.ui.fluid.icons.Group
import dev.antigravity.fluidengine.ui.fluid.icons.Person
import dev.antigravity.fluidengine.ui.fluid.rememberCurrentDate
import dev.antigravity.fluidengine.ui.theme.FluidCard
import dev.antigravity.fluidengine.ui.theme.FluidEmptyState
import dev.antigravity.fluidengine.ui.theme.FluidInlineMessage
import dev.antigravity.fluidengine.ui.theme.FluidListDivider
import dev.antigravity.fluidengine.ui.theme.FluidListGroup
import dev.antigravity.fluidengine.ui.theme.FluidListRow
import dev.antigravity.fluidengine.ui.theme.FluidStatusBadge
import dev.antigravity.fluidengine.ui.theme.FluidTone
import java.time.LocalDate
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ─────────────────────────────────────────────────────────────────────────────
// SCHEDA MATERIA — Wave 4-B: il centro trasversale dell'app
//
// Una materia vista da tutte le sezioni insieme: media e obiettivo, la prossima verifica, i compiti
// aperti, gli ultimi argomenti, i materiali del docente, il docente. Poco testo: ogni blocco e' una
// cosa da fare o da guardare, e porta alla sua sezione con un tocco.
// ─────────────────────────────────────────────────────────────────────────────

internal data class SubjectHubUiState(
  val loading: Boolean = true,
  val hub: SubjectHubSnapshot? = null,
  val materialTransfers: Map<String, MaterialTransfer> = emptyMap(),
  val message: String? = null,
)

private data class SubjectGradeInputs(val grades: List<Grade>, val subjects: List<Subject>, val goals: List<SubjectGoal>)
private data class SubjectTimeInputs(val lessons: List<Lesson>, val homeworks: List<Homework>, val agenda: List<AgendaItem>)
private data class SubjectPeopleInputs(val materials: List<MaterialItem>, val teachers: List<MeetingTeacher>)
private data class SubjectHubLocal(
  val subjectKey: String? = null,
  val today: LocalDate = LocalDate.now(),
  val doneOverrides: Map<String, Boolean> = emptyMap(),
  val materialTransfers: Map<String, MaterialTransfer> = emptyMap(),
  val message: String? = null,
)

@HiltViewModel
class SubjectHubViewModel @Inject constructor(
  gradesRepository: GradesRepository,
  lessonsRepository: LessonsRepository,
  private val homeworkRepository: HomeworkRepository,
  agendaRepository: AgendaRepository,
  private val materialsRepository: MaterialsRepository,
  private val meetingsRepository: MeetingsRepository,
) : ViewModel() {
  private val local = MutableStateFlow(SubjectHubLocal())
  private var materialJob: Job? = null
  private var materialGeneration = 0L

  internal val state: StateFlow<SubjectHubUiState> = combine(
    combine(
      gradesRepository.observeGrades(),
      gradesRepository.observeSubjects(),
      gradesRepository.observeSubjectGoals(),
    ) { grades, subjects, goals -> SubjectGradeInputs(grades, subjects, goals) },
    combine(
      lessonsRepository.observeLessons(),
      homeworkRepository.observeHomeworks(),
      agendaRepository.observeAgenda(),
    ) { lessons, homeworks, agenda -> SubjectTimeInputs(lessons, homeworks, agenda) },
    combine(
      materialsRepository.observeMaterials(),
      meetingsRepository.observeMeetingTeachers(),
    ) { materials, teachers -> SubjectPeopleInputs(materials, teachers) },
    local,
  ) { g, t, p, l ->
    val key = l.subjectKey
    if (key.isNullOrBlank()) {
      SubjectHubUiState(loading = true)
    } else {
      SubjectHubUiState(
        loading = false,
        hub = buildSubjectHub(
          subjectKey = key,
          grades = g.grades,
          lessons = t.lessons,
          homeworks = applyDoneOverrides(t.homeworks, l.doneOverrides),
          agenda = t.agenda,
          materials = p.materials,
          meetingTeachers = p.teachers,
          subjects = g.subjects,
          goals = g.goals,
          today = l.today,
        ),
        materialTransfers = l.materialTransfers,
        message = l.message,
      )
    }
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SubjectHubUiState())

  init {
    // I materiali e i ricevimenti non arrivano con la sincronizzazione di base: li si chiede una
    // volta, senza forzare (la cache del repository decide se serve la rete).
    viewModelScope.launch { runCatching { materialsRepository.refreshMaterials(force = false) } }
    viewModelScope.launch { runCatching { meetingsRepository.refreshMeetings(force = false) } }
  }

  fun setSubject(subjectKey: String, today: LocalDate = LocalDate.now()) {
    local.update { it.copy(subjectKey = subjectKey, today = today) }
  }

  /** La spunta «Fatto» in un tocco, come nella pagina dei Compiti. */
  fun toggleDone(homework: Homework) {
    val target = !homework.done
    local.update { it.copy(doneOverrides = it.doneOverrides + (homework.id to target)) }
    viewModelScope.launch {
      try {
        homeworkRepository.setHomeworkDone(homework.id, target)
      } catch (error: CancellationException) {
        throw error
      } catch (error: Exception) {
        local.update {
          it.copy(
            doneOverrides = it.doneOverrides - homework.id,
            message = error.message ?: "Non sono riuscito ad aggiornare il compito.",
          )
        }
      }
    }
  }

  fun openMaterial(item: MaterialItem, onAsset: (MaterialAsset) -> Unit) {
    val generation = ++materialGeneration
    materialJob?.cancel()
    setTransfer(item.id, MaterialTransfer.Downloading)
    materialJob = viewModelScope.launch {
      materialsRepository.openAsset(item)
        .onSuccess { asset ->
          setTransfer(item.id, MaterialTransfer.Ready)
          if (generation == materialGeneration) onAsset(asset)
        }
        .onFailure { error ->
          if (error is CancellationException) {
            setTransfer(item.id, null)
            throw error
          }
          setTransfer(item.id, MaterialTransfer.Failed)
          if (generation == materialGeneration) {
            local.update { it.copy(message = error.message ?: "Materiale non disponibile.") }
          }
        }
    }
  }

  fun clearMessage() {
    local.update { it.copy(message = null) }
  }

  private fun setTransfer(id: String, transfer: MaterialTransfer?) {
    local.update {
      it.copy(materialTransfers = if (transfer == null) it.materialTransfers - id else it.materialTransfers + (id to transfer))
    }
  }
}

@Composable
fun SubjectHubRoute(
  subjectKey: String,
  onBack: () -> Unit,
  onOpenGrade: (String) -> Unit = {},
  onOpenHomework: (String) -> Unit = {},
  onOpenAgendaItem: (String) -> Unit = {},
  onOpenMeetings: () -> Unit = {},
  onOpenProfessor: (String) -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val viewModel: SubjectHubViewModel = hiltViewModel()
  val today = rememberCurrentDate()
  LaunchedEffect(subjectKey, today) { viewModel.setSubject(subjectKey, today) }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val hub = state.hub
  val context = LocalContext.current
  val allowLeaving = LocalAllowAppLeaving.current
  val schoolFileViewer = LocalSchoolFileViewer.current

  PublishAriaPage(
    remember(hub) {
      hub?.let { h ->
        AriaPublishedPage(
          title = h.title,
          kind = "subject_hub",
          lines = listOfNotNull(
            "Materia: ${h.title}",
            h.average?.let { "Media: ${GradeMath.format(it)}" } ?: "Media: nessun voto",
            h.target?.let { "Obiettivo: ${GradeMath.format(it)}" },
            neededForTarget(h.grades, h.target)?.let { "Per l'obiettivo serve al prossimo voto: ${GradeMath.format(it)}" },
            h.nextAssessment?.let { "Prossima verifica: ${it.date.take(10)} · ${it.title}" },
            "Compiti aperti: ${h.openHomework.size}",
            h.teacherNames.takeIf { it.isNotEmpty() }?.let { "Docenti: ${it.joinToString()}" },
          ) + h.openHomework.take(5).map { "Compito per ${it.dueDate}: ${it.description.take(140)}" } +
            h.recentTopics.map { "Argomento ${it.date}: ${it.topic.orEmpty().take(140)}" } +
            h.grades.take(8).map { "Voto ${it.date}: ${it.valueLabel} (${it.type})" },
          untrusted = true,
          suggestions = listOfNotNull(
            h.nextAssessment?.let { "Preparami alla verifica" },
            "Quanto mi serve per il target?",
            h.recentTopics.takeIf { it.isNotEmpty() }?.let { "Ripassiamo gli ultimi argomenti" },
          ),
        )
      }
    },
  )

  FluidScreen(
    title = hub?.title ?: "Materia",
    modifier = modifier,
    ambient = FeatureIdentity.Grades.ambient(),
    onBack = onBack,
    itemSpacing = 12.dp,
  ) {
    if (hub == null) {
      item(key = "subject:loading") { FluidLoadingBlock() }
    } else {
      subjectHubContent(
        hub = hub,
        state = state,
        today = today,
        viewModel = viewModel,
        onOpenGrade = onOpenGrade,
        onOpenHomework = onOpenHomework,
        onOpenAgendaItem = onOpenAgendaItem,
        onOpenMeetings = onOpenMeetings,
        onOpenProfessor = onOpenProfessor,
        onOpenMaterial = { material ->
          viewModel.openMaterial(material) { asset ->
            context.openResource(
              contentUri = asset.contentUri,
              externalUrl = asset.externalUrl,
              mimeType = asset.mimeType,
              fileViewer = schoolFileViewer,
              fileName = asset.fileName?.takeIf(String::isNotBlank) ?: material.title,
              identity = "material:${asset.id}",
              onExternalLaunch = allowLeaving,
            )
          }
        },
      )
    }
  }
}

private fun LazyListScope.subjectHubContent(
  hub: SubjectHubSnapshot,
  state: SubjectHubUiState,
  today: LocalDate,
  viewModel: SubjectHubViewModel,
  onOpenGrade: (String) -> Unit,
  onOpenHomework: (String) -> Unit,
  onOpenAgendaItem: (String) -> Unit,
  onOpenMeetings: () -> Unit,
  onOpenProfessor: (String) -> Unit,
  onOpenMaterial: (MaterialItem) -> Unit,
) {
  item(key = "subject:header") { SubjectHeader(hub) }
  state.message?.let { message ->
    item(key = "subject:message") {
      FluidInlineMessage(message = message, tone = FluidTone.Warning, onDismiss = viewModel::clearMessage)
    }
  }
  item(key = "subject:average") { SubjectAverageCard(hub) }

  hub.nextAssessment?.let { assessment ->
    item(key = "subject:next-assessment") {
      val countdown = daysUntilLabel(assessment.date, today)
      FluidListGroup(glass = true) {
        FluidListRow(
          title = assessment.title.ifBlank { "Verifica" },
          subtitle = listOfNotNull(
            compactDateLabel(assessment.date).takeIf(String::isNotBlank),
            assessment.time?.takeIf(String::isNotBlank),
          ).joinToString(" · "),
          eyebrow = "Prossima verifica",
          tone = FluidTone.Warning,
          leading = { FluidIcon(FluidIcons.CalendarMonth, contentDescription = null) },
          labels = if (countdown != null) {
            { FluidStatusBadge(countdown.uppercase(), tone = FluidTone.Warning) }
          } else {
            null
          },
          onClick = { onOpenAgendaItem(assessment.id) },
        )
      }
    }
  }

  if (hub.openHomework.isNotEmpty()) {
    item(key = "subject:homework-header") { FluidSectionHeader("Compiti aperti") }
    item(key = "subject:homework") {
      FluidListGroup(glass = true) {
        hub.openHomework.take(6).forEachIndexed { index, homework ->
          if (index > 0) FluidListDivider()
          FluidListRow(
            title = homework.description,
            subtitle = homework.dueDate.takeIf(String::isNotBlank)?.let { "Consegna ${compactDateLabel(it)}" } ?: "Senza scadenza",
            titleMaxLines = 2,
            tone = homeworkDue(homework.dueDate, today).tone(),
            leading = {
              FluidCheckbox(
                checked = homework.done,
                onCheckedChange = { viewModel.toggleDone(homework) },
                contentDescription = "Segna come fatto",
              )
            },
            leadingTile = false,
            onClick = { onOpenHomework(homework.id) },
          )
        }
      }
    }
  }

  if (hub.recentTopics.isNotEmpty()) {
    item(key = "subject:topics-header") { FluidSectionHeader("Ultimi argomenti") }
    item(key = "subject:topics") {
      FluidListGroup(glass = true) {
        hub.recentTopics.forEachIndexed { index, lesson ->
          if (index > 0) FluidListDivider()
          FluidListRow(
            title = lesson.topic.orEmpty().trim(),
            subtitle = compactDateLabel(lesson.date),
            titleMaxLines = 3,
            disclosure = false,
            animatePress = false,
          )
        }
      }
    }
  }

  if (hub.grades.isNotEmpty()) {
    item(key = "subject:grades-header") { FluidSectionHeader("Ultimi voti") }
    item(key = "subject:grades") {
      FluidListGroup(glass = true) {
        hub.grades.take(4).forEachIndexed { index, grade ->
          if (index > 0) FluidListDivider()
          FluidListRow(
            title = grade.description?.takeIf(String::isNotBlank) ?: grade.type,
            subtitle = compactDateLabel(grade.date),
            titleMaxLines = 2,
            leading = { GradePill(value = grade.valueLabel, numericValue = grade.numericValue) },
            leadingTile = false,
            onClick = { onOpenGrade(grade.id) },
          )
        }
      }
    }
  }

  if (hub.materials.isNotEmpty()) {
    item(key = "subject:materials-header") { FluidSectionHeader("Materiali del docente") }
    hub.materials.forEach { material ->
      item(key = "subject:material:${material.id}") {
        val transfer = state.materialTransfers[material.id]
        FluidFileTile(
          name = material.title,
          onClick = { onOpenMaterial(material) },
          modifier = Modifier.fillMaxWidth(),
          mimeType = material.guessedMimeType(),
          status = when (transfer) {
            MaterialTransfer.Downloading -> FluidFileStatus.Transferring()
            MaterialTransfer.Ready -> FluidFileStatus.Ready
            MaterialTransfer.Failed -> FluidFileStatus.Failed
            null -> if (material.isLinkMaterial()) FluidFileStatus.Ready else FluidFileStatus.Remote
          },
        )
      }
    }
  }

  if (hub.teacherNames.isNotEmpty()) {
    item(key = "subject:teachers-header") {
      FluidSectionHeader(if (hub.teacherNames.size == 1) "Docente" else "Docenti")
    }
    // «Prenota colloquio» sul docente che riceve; se l'abbinamento e' solo per materia, sul primo.
    val bookIndex = hub.meetingTeacher?.let { teacher ->
      hub.teacherNames.indexOfFirst { normalizePersonName(it) == normalizePersonName(teacher.name) }.coerceAtLeast(0)
    }
    hub.teacherNames.take(3).forEachIndexed { index, name ->
      item(key = "subject:teacher:$index") {
        val bookable = index == bookIndex
        TeacherCard(
          name = name,
          subjectTitle = hub.title,
          onOpenProfessor = { onOpenProfessor(name) },
          onBook = if (bookable) onOpenMeetings else null,
        )
      }
    }
  }

  if (hub.isEmpty) {
    item(key = "subject:empty") {
      FluidEmptyState(
        title = "Ancora niente qui",
        detail = "Voti, compiti e lezioni di questa materia compariranno appena il registro li pubblica.",
      )
    }
  }
  item(key = "subject:aria") { AskAriaButton() }
}

/** La testata nel colore della materia: icona, nome, docente. */
@Composable
private fun SubjectHeader(hub: SubjectHubSnapshot) {
  val palette = subjectPalette()
  FluidVividCard(colors = palette.vivid(hub.subjectName)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
      FluidIcon(subjectIcon(hub.subjectName), contentDescription = null, tint = LocalContentColor.current, size = 32.dp)
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(hub.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = LocalContentColor.current)
        hub.teacherNames.firstOrNull()?.let {
          Text(it, style = MaterialTheme.typography.bodyMedium, color = LocalContentColor.current)
        }
      }
      if (hub.openHomework.isNotEmpty()) {
        VividBadge(if (hub.openHomework.size == 1) "1 COMPITO" else "${hub.openHomework.size} COMPITI")
      }
    }
  }
}

/** Media, obiettivo, andamento e simulatore: un pannello solo, quello che si guarda per primo. */
@Composable
private fun SubjectAverageCard(hub: SubjectHubSnapshot) {
  val primary = MaterialTheme.colorScheme.primary
  val average = hub.average
  // Il voto ipotetico parte dalla media arrotondata al mezzo voto: il primo gesto e' "e se prendo
  // quanto ho di media?", non un numero a caso.
  var simulated by rememberSaveable(hub.subjectKey) {
    mutableFloatStateOf(((average ?: 7.0) * 2).roundToInt() / 2f)
  }
  var showSimulator by rememberSaveable(hub.subjectKey) { mutableStateOf(false) }
  val simulation = remember(hub.grades, simulated) { simulateNextGrade(hub.grades, simulated.toDouble()) }
  val needed = remember(hub.grades, hub.target) { neededForTarget(hub.grades, hub.target) }

  FluidCard(modifier = Modifier.fillMaxWidth(), glass = true) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      FluidGauge(
        value = (average ?: 0.0).toFloat().coerceIn(0f, 10f),
        range = 0f..10f,
        style = FluidGaugeStyle.Arc,
        label = "Media",
        valueText = { if (average == null) "—" else GradeMath.format(it.toDouble()) },
        thresholds = hub.target?.let { listOf(FluidGaugeThreshold(it.toFloat(), "Obiettivo ${GradeMath.format(it)}", primary)) }
          ?: listOf(FluidGaugeThreshold(6f, "Sufficienza", MaterialTheme.colorScheme.outline)),
        size = 140.dp,
      )
      Column(modifier = Modifier.weight(1f)) {
        if (hub.trend.size >= 2) {
          FluidLineChart(
            series = listOf(FluidChartSeries("Media", primary)),
            points = listOf(hub.trend.map { it.average.toFloat() }),
            xLabels = hub.trend.map { it.label },
            startAtZero = false,
            showLegend = false,
            height = 110.dp,
            valueText = { GradeMath.format(it.toDouble()) },
            contentDescription = "Andamento della media di ${hub.title}",
          )
        } else {
          Text(
            text = if (hub.grades.isEmpty()) "Nessun voto ancora" else "L'andamento compare dal secondo voto",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
    if (needed != null && hub.target != null) {
      Text(
        text = when {
          average != null && average >= hub.target -> "Obiettivo ${GradeMath.format(hub.target)} raggiunto"
          needed > 10.0 -> "Per il ${GradeMath.format(hub.target)} non basta un voto solo"
          else -> "Per il ${GradeMath.format(hub.target)} serve almeno ${GradeMath.format(needed.coerceAtLeast(1.0))}"
        },
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 8.dp),
      )
    }
    if (hub.grades.any { it.numericValue != null }) {
      if (showSimulator) {
        Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = buildString {
              append("Con un ${GradeMath.format(simulated.toDouble())} la media va a ")
              append(GradeMath.format(simulation.simulatedAverage))
              simulation.delta?.let { delta ->
                append(" (")
                if (delta >= 0) append("+")
                append(GradeMath.format(delta))
                append(")")
              }
            },
            style = MaterialTheme.typography.titleSmall,
          )
          FluidRulerDial(
            value = simulated,
            onValueChange = { simulated = it },
            valueRange = 2f..10f,
            step = 0.25f,
            majorEvery = 4,
            neutralValue = null,
            valueText = { GradeMath.format(it.toDouble()) },
            contentDescription = "Voto ipotetico",
          )
        }
      } else {
        FluidButton(
          text = "Simula un voto",
          onClick = { showSimulator = true },
          style = FluidButtonStyle.Tinted,
          size = FluidButtonSize.Small,
          modifier = Modifier.padding(top = 8.dp),
        )
      }
    }
  }
}

@Composable
private fun TeacherCard(
  name: String,
  subjectTitle: String,
  onOpenProfessor: () -> Unit,
  onBook: (() -> Unit)?,
) {
  FluidCard(modifier = Modifier.fillMaxWidth(), glass = true) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      FluidAvatar(name = name, size = 44.dp)
      Column(modifier = Modifier.weight(1f)) {
        Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(subjectTitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
    Row(modifier = Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      FluidButton(
        text = "Scheda docente",
        onClick = onOpenProfessor,
        style = FluidButtonStyle.Tinted,
        size = FluidButtonSize.Small,
        leading = { FluidIcon(FluidIcons.Person, contentDescription = null) },
      )
      if (onBook != null) {
        FluidButton(
          text = "Prenota colloquio",
          onClick = onBook,
          style = FluidButtonStyle.Plain,
          size = FluidButtonSize.Small,
          leading = { FluidIcon(FluidIcons.Group, contentDescription = null) },
        )
      }
    }
  }
}
