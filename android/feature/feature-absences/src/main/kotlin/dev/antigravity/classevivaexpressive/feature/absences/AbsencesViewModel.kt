package dev.antigravity.classevivaexpressive.feature.absences

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.domain.math.AttendanceBudgetSnapshot
import dev.antigravity.classevivaexpressive.core.domain.math.calculateAttendanceBudget
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceType
import dev.antigravity.classevivaexpressive.core.domain.model.AbsencesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Homework
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkDetail
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkRepository
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSubmission
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkSubmissionReceipt
import dev.antigravity.classevivaexpressive.core.domain.model.Lesson
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialAsset
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialItem
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import dev.antigravity.classevivaexpressive.core.domain.model.RepositoryRefreshMetadata
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.TimetableTemplate
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AbsencesUiState(
  val absences: List<AbsenceRecord> = emptyList(),
  /** Da giustificare dall'app, gia' filtrate per tipo. */
  val pending: List<AbsenceRecord> = emptyList(),
  /** Lo storico senza le [pending], filtrato per tipo. */
  val history: List<AbsenceRecord> = emptyList(),
  /** Quante registrazioni per tipo (su tutto l'anno, non filtrate): i numeri delle pillole. */
  val typeCounts: Map<AbsenceType, Int> = emptyMap(),
  val typeFilter: Set<AbsenceType> = emptySet(),
  /** Il monte ore stimato; nullo finche' l'orario tipico non e' arrivato. */
  val budget: AttendanceBudgetSnapshot? = null,
  val viewMode: AbsencesViewMode = AbsencesViewMode.Rows,
  val calendarDays: Map<LocalDate, AbsenceCalendarDay> = emptyMap(),
  val selectedCalendarDate: String? = null,
  val selectedDayAbsences: List<AbsenceRecord> = emptyList(),
  /** Il dettaglio aperto, con «Cosa ho perso». */
  val detailAbsence: AbsenceRecord? = null,
  val missedDay: MissedDay? = null,
  val lastMessage: String? = null,
  val isRefreshing: Boolean = false,
) {
  /** Le non giustificabili dall'app, per la nota unica a fine sezione. */
  val hasPortalOnly: Boolean get() = history.any { !it.justified && !it.canJustify }
}

/** Tutto lo stato locale della pagina in un posto solo: un `update {}` per volta, niente stati a meta'. */
private data class AbsencesControl(
  val lastMessage: String? = null,
  val isRefreshing: Boolean = false,
  val typeFilter: Set<AbsenceType> = emptySet(),
  val viewMode: AbsencesViewMode = AbsencesViewMode.Rows,
  val selectedCalendarDate: String? = null,
  val detailAbsenceId: String? = null,
)

/** Cio' che serve a «Cosa ho perso» e al monte ore: arriva dalla cache degli altri repository. */
private data class SchoolContext(
  val lessons: List<Lesson> = emptyList(),
  val homeworks: List<Homework> = emptyList(),
  val materials: List<MaterialItem> = emptyList(),
  val template: TimetableTemplate? = null,
)

@HiltViewModel
class AbsencesViewModel @Inject constructor(
  private val absencesRepository: AbsencesRepository,
  lessonsRepository: LessonsRepository,
  homeworkRepository: HomeworkRepository,
  materialsRepository: MaterialsRepository,
) : ViewModel() {
  /**
   * Solo le assenze, senza «Cosa ho perso» ne' monte ore: per chi costruisce il ViewModel a mano (i test strumentali
   * dell'app). Hilt usa sempre il costruttore completo.
   */
  constructor(absencesRepository: AbsencesRepository) : this(
    absencesRepository,
    NoLessonsRepository,
    NoHomeworkRepository,
    NoMaterialsRepository,
  )

  private val control = MutableStateFlow(AbsencesControl())

  // Ognuno parte vuoto e non fa mai cadere la pagina: le assenze non aspettano i materiali.
  private val schoolContext: Flow<SchoolContext> = combine(
    lessonsRepository.observeLessons().orEmptyOnError(emptyList()),
    homeworkRepository.observeHomeworks().orEmptyOnError(emptyList()),
    materialsRepository.observeMaterials().orEmptyOnError(emptyList()),
    lessonsRepository.observeTimetableTemplate().orEmptyOnError<TimetableTemplate?>(null),
  ) { lessons, homeworks, materials, template ->
    SchoolContext(lessons, homeworks, materials, template)
  }

  val state = combine(
    absencesRepository.observeAbsences(),
    schoolContext,
    control,
  ) { absences, context, control ->
    buildState(absences, context, control)
  }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AbsencesUiState())

  internal val stuckSince = absencesRepository.observeAbsencesStuckSince()
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

  init {
    requestRefresh(force = false, showIndicator = false)
  }

  fun refresh() {
    requestRefresh(force = true, showIndicator = true)
  }

  // ─── Filtri e viste ──────────────────────────────────────────────────────

  fun setTypeFilter(types: Set<AbsenceType>) {
    control.update { it.copy(typeFilter = types) }
  }

  fun setViewMode(mode: AbsencesViewMode) {
    control.update { it.copy(viewMode = mode) }
  }

  fun selectCalendarDate(date: String?) {
    control.update { it.copy(selectedCalendarDate = date?.take(10)) }
  }

  // ─── Dettaglio «Cosa ho perso» ───────────────────────────────────────────

  fun openDetail(absence: AbsenceRecord) {
    control.update { it.copy(detailAbsenceId = absence.id) }
  }

  fun dismissDetail() {
    control.update { it.copy(detailAbsenceId = null) }
  }

  internal fun reportSiteOpenFailure() {
    control.update { it.copy(lastMessage = "Impossibile aprire il sito.") }
  }

  fun clearMessage() {
    control.update { it.copy(lastMessage = null) }
  }

  private fun requestRefresh(force: Boolean, showIndicator: Boolean) {
    viewModelScope.launch {
      if (showIndicator) control.update { it.copy(isRefreshing = true) }
      absencesRepository.refreshAbsences(force = force)
        .onFailure { error ->
          control.update { it.copy(lastMessage = error.message ?: "Impossibile aggiornare le assenze.") }
        }
      control.update { it.copy(isRefreshing = false) }
    }
  }
}

private fun buildState(
  absences: List<AbsenceRecord>,
  context: SchoolContext,
  control: AbsencesControl,
): AbsencesUiState {
  val allPending = pendingAbsences(absences)
  val allHistory = absenceHistory(absences, allPending)
  val history = filterByType(allHistory, control.typeFilter)
  val detail = control.detailAbsenceId?.let { id -> absences.firstOrNull { it.id == id } }
  return AbsencesUiState(
    absences = absences,
    pending = filterByType(allPending, control.typeFilter),
    history = history,
    typeCounts = typeCounts(absences),
    typeFilter = control.typeFilter,
    budget = context.template?.let { calculateAttendanceBudget(absences, it) },
    viewMode = control.viewMode,
    calendarDays = absenceCalendarDays(history),
    selectedCalendarDate = control.selectedCalendarDate,
    selectedDayAbsences = control.selectedCalendarDate?.let { absencesOn(it, history) }.orEmpty(),
    detailAbsence = detail,
    missedDay = detail?.let { missedOnDay(it.date, context.lessons, context.homeworks, context.materials) },
    lastMessage = control.lastMessage,
    isRefreshing = control.isRefreshing,
  )
}

private object NoLessonsRepository : LessonsRepository {
  override fun observeLessons(): Flow<List<Lesson>> = flowOf(emptyList())
  override fun observeTimetableTemplate(): Flow<TimetableTemplate> = emptyFlow()
  override suspend fun refreshLessons(force: Boolean): Result<List<Lesson>> = Result.success(emptyList())
  override suspend fun saveSlotOverride(fingerprint: String, slot: TemplateSlot) = Unit
  override suspend fun deleteSlotOverride(fingerprint: String) = Unit
  override suspend fun regenerateTimetableTemplate(): Result<TimetableTemplate> = Result.success(TimetableTemplate())
}

private object NoHomeworkRepository : HomeworkRepository {
  override fun observeHomeworks(): Flow<List<Homework>> = flowOf(emptyList())
  override suspend fun refreshHomeworks(force: Boolean): Result<List<Homework>> = Result.success(emptyList())
  override suspend fun getHomeworkDetail(id: String): Result<HomeworkDetail> = Result.failure(UnsupportedOperationException())
  override suspend fun submitHomework(submission: HomeworkSubmission): Result<HomeworkSubmissionReceipt> =
    Result.failure(UnsupportedOperationException())
  override suspend fun queueAttachmentDownload(attachment: RemoteAttachment): Result<Long> =
    Result.failure(UnsupportedOperationException())
}

private object NoMaterialsRepository : MaterialsRepository {
  override fun observeMaterials(): Flow<List<MaterialItem>> = flowOf(emptyList())
  override fun observeMaterialsRefreshMetadata(): Flow<RepositoryRefreshMetadata> = flowOf(RepositoryRefreshMetadata())
  override suspend fun refreshMaterials(force: Boolean): Result<List<MaterialItem>> = Result.success(emptyList())
  override suspend fun openAsset(item: MaterialItem): Result<MaterialAsset> = Result.failure(UnsupportedOperationException())
  override suspend fun queueDownload(item: MaterialItem): Result<MaterialAsset> = Result.failure(UnsupportedOperationException())
}

private fun <T> Flow<T>.orEmptyOnError(empty: T): Flow<T> =
  onStart { emit(empty) }.catch { error ->
    if (error is CancellationException) throw error
    emit(empty)
  }
