package dev.antigravity.classevivaexpressive.feature.absences

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.data.sync.JustificationPausedException
import dev.antigravity.classevivaexpressive.core.data.sync.JustificationUnconfirmedException
import dev.antigravity.classevivaexpressive.core.data.sync.PendingJustification
import dev.antigravity.classevivaexpressive.core.data.sync.SchoolSyncCoordinator
import dev.antigravity.classevivaexpressive.core.domain.math.AttendanceBudgetSnapshot
import dev.antigravity.classevivaexpressive.core.domain.math.calculateAttendanceBudget
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceJustificationRequest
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
  val toVerify: List<PendingJustification> = emptyList(),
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
  /** Il foglio di giustificazione aperto: una assenza o tutte quelle giustificabili. */
  val justification: JustificationTarget? = null,
  val attachment: PickedAttachment? = null,
  val attachmentError: String? = null,
  val isReadingAttachment: Boolean = false,
  /** Il dettaglio aperto, con «Cosa ho perso». */
  val detailAbsence: AbsenceRecord? = null,
  val missedDay: MissedDay? = null,
  val lastMessage: String? = null,
  val isSubmitting: Boolean = false,
  val isRefreshing: Boolean = false,
  val justificationSent: Boolean = false,
  val justificationErrorAbsenceId: String? = null,
) {
  /** L'assenza del foglio quando e' una sola. */
  val selectedAbsence: AbsenceRecord? get() = justification?.absences?.singleOrNull()

  /** Quelle che «Giustifica tutte» invia: vuoto sotto le due. */
  val batchJustifiable: List<AbsenceRecord> get() = justifiableInBatch(pending)

  /** Le non giustificabili dall'app, per la nota unica a fine sezione. */
  val hasPortalOnly: Boolean get() = history.any { !it.justified && !it.canJustify }
}

private data class AbsencesNotice(
  val message: String,
  val justificationSent: Boolean = false,
  val justificationErrorAbsenceId: String? = null,
)

/** Tutto lo stato locale della pagina in un posto solo: un `update {}` per volta, niente stati a meta'. */
private data class AbsencesControl(
  val justification: JustificationTarget? = null,
  val notice: AbsencesNotice? = null,
  val isSubmitting: Boolean = false,
  val isRefreshing: Boolean = false,
  val attachment: PickedAttachment? = null,
  val attachmentError: String? = null,
  val attachmentRead: Any? = null,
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
  private val coordinator: SchoolSyncCoordinator? = null,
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
    coordinator?.observePendingJustifications() ?: flowOf(emptyList()),
  ) { absences, context, control, toVerify ->
    buildState(absences, context, control, toVerify)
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

  // ─── Giustificazione ─────────────────────────────────────────────────────

  internal fun discardJustification(draft: PendingJustification) {
    if (control.value.isSubmitting) return
    viewModelScope.launch {
      coordinator?.discardJustification(draft)?.onFailure {
        control.update { it.copy(notice = AbsencesNotice("Non riesco a scartare la giustificazione.")) }
      }
    }
  }

  fun requestJustification(absence: AbsenceRecord) {
    if (state.value.toVerify.any { it.absenceId == absence.id }) return
    openJustification(listOf(absence))
  }

  /** «Giustifica tutte»: lo stesso foglio, per tutte le giustificabili visibili. */
  fun requestBatchJustification() {
    val targets = state.value.batchJustifiable
    if (targets.isEmpty()) return
    openJustification(targets)
  }

  private fun openJustification(targets: List<AbsenceRecord>) {
    control.update {
      it.copy(
        justification = JustificationTarget(targets),
        detailAbsenceId = null,
        attachment = null,
        attachmentRead = null,
        attachmentError = null,
      )
    }
  }

  internal fun updateReason(reason: String) {
    control.update { if (it.isSubmitting) it else it.copy(justification = it.justification?.copy(reason = reason)) }
  }

  fun dismissJustification() {
    control.update { current ->
      val ids = current.justification?.ids.orEmpty()
      val ownError = current.notice?.justificationErrorAbsenceId?.let { it in ids } == true
      current.copy(
        justification = null,
        notice = if (ownError) null else current.notice,
        attachment = null,
        attachmentRead = null,
        attachmentError = null,
      )
    }
  }

  // Il selettore può sopravvivere al foglio. Solo chi l'ha aperto può ricevere il file.
  private var pickerOwner: Any? = null

  internal fun beginAttachmentPick(): Boolean {
    val current = control.value
    if (pickerOwner != null || current.justification == null || current.isSubmitting || current.attachmentRead != null) return false
    val owner = Any()
    pickerOwner = owner
    control.update { it.copy(attachmentRead = owner, attachmentError = null) }
    return true
  }

  internal fun onAttachmentPicked(read: (suspend () -> Result<PickedAttachment>)?) {
    val owner = pickerOwner ?: return
    pickerOwner = null
    if (control.value.attachmentRead !== owner) return
    viewModelScope.launch {
      try {
        val result = read?.invoke() ?: return@launch
        val error = result.exceptionOrNull()
        if (error is CancellationException) throw error
        control.update {
          if (it.attachmentRead !== owner) it else it.copy(
            attachmentRead = null,
            attachment = result.getOrNull(),
            attachmentError = error?.let { failure -> failure.message?.takeIf(String::isNotBlank) ?: "Non riesco a leggere il file." },
          )
        }
      } finally {
        control.update { if (it.attachmentRead === owner) it.copy(attachmentRead = null) else it }
      }
    }
  }

  fun removeAttachment() {
    control.update { it.copy(attachment = null, attachmentError = null) }
  }

  /**
   * Invia la motivazione a tutte le assenze del foglio, una dopo l'altra: il portale ne accetta una per volta.
   * Quelle non riuscite restano nel foglio, con l'errore, per riprovare solo quelle.
   */
  fun justify(reason: String = control.value.justification?.reason.orEmpty()) {
    val snapshot = control.value
    val target = snapshot.justification?.copy(reason = reason) ?: return
    if (snapshot.isSubmitting || snapshot.attachmentRead != null) return
    val attachment = snapshot.attachment?.toPayload()
    val reasonText = reason.ifBlank { null }
    control.update {
      it.copy(
        isSubmitting = true,
        justification = target,
        notice = if (it.notice?.justificationErrorAbsenceId?.let { id -> id in target.ids } == true) null else it.notice,
      )
    }
    viewModelScope.launch {
      val succeeded = mutableListOf<AbsenceRecord>()
      val failed = mutableListOf<Pair<AbsenceRecord, String>>()
      val unknown = mutableSetOf<String>()
      var pause: String? = null
      try {
        for (absence in target.absences) {
          val result = absencesRepository.justifyAbsence(
            absence,
            reasonText,
            AbsenceJustificationRequest(absenceId = absence.id, reasonText = reasonText, attachment = attachment),
          )
          when (val error = result.exceptionOrNull()) {
            null -> succeeded += absence
            is CancellationException -> throw error
            is JustificationPausedException -> pause = error.message
            is JustificationUnconfirmedException -> {
              unknown += absence.id
              pause = error.pauseMessage
            }
            else -> failed += absence to (error.message?.takeIf(String::isNotBlank) ?: "Non sono riuscito a giustificare l'assenza.")
          }
          if (pause != null) break
        }
      } catch (cancelled: CancellationException) {
        control.update { it.copy(isSubmitting = false) }
        throw cancelled
      } catch (failure: Exception) {
        // Un errore che non e' passato dal Result: le assenze non ancora tentate contano come non riuscite.
        val message = failure.message?.takeIf(String::isNotBlank) ?: "Non sono riuscito a giustificare l'assenza."
        val tried = (succeeded + failed.map { it.first }).mapTo(HashSet()) { it.id }
        target.absences.filterNot { it.id in tried || it.id in unknown }.forEach { failed += it to message }
      }
      val outcome = BatchJustificationOutcome(succeeded, failed)
      control.update { current -> current.afterJustification(target, outcome, unknown, pause) }
    }
  }

  private fun AbsencesControl.afterJustification(
    target: JustificationTarget,
    outcome: BatchJustificationOutcome,
    unknown: Set<String>,
    pause: String?,
  ): AbsencesControl {
    // Il foglio si chiude o si restringe solo se mostra ancora quello che e' stato inviato.
    val stillShowing = justification?.ids == target.ids
    val remaining = target.absences.filterNot { it in outcome.succeeded || it.id in unknown }
    return if (remaining.isEmpty()) {
      copy(
        isSubmitting = false,
        justification = if (stillShowing) null else justification,
        attachment = if (stillShowing) null else attachment,
        notice = if (unknown.isNotEmpty()) pause?.let { AbsencesNotice(it) } else AbsencesNotice(
          message = if (target.isBatch) outcome.summary else "Giustificazione inviata.",
          justificationSent = true,
        ),
      )
    } else {
      copy(
        isSubmitting = false,
        justification = if (stillShowing) target.copy(absences = remaining) else justification,
        notice = AbsencesNotice(
          message = pause ?: if (target.isBatch && unknown.isEmpty()) outcome.summary else outcome.failed.first().second,
          justificationErrorAbsenceId = remaining.first().id,
        ),
      )
    }
  }

  fun clearMessage() {
    control.update { it.copy(notice = null) }
  }

  private fun requestRefresh(force: Boolean, showIndicator: Boolean) {
    viewModelScope.launch {
      if (showIndicator) control.update { it.copy(isRefreshing = true) }
      absencesRepository.refreshAbsences(force = force)
        .onFailure { error ->
          control.update { it.copy(notice = AbsencesNotice(error.message ?: "Impossibile aggiornare le assenze.")) }
        }
      control.update { it.copy(isRefreshing = false) }
    }
  }
}

private fun buildState(
  absences: List<AbsenceRecord>,
  context: SchoolContext,
  control: AbsencesControl,
  toVerify: List<PendingJustification>,
): AbsencesUiState {
  val available = absences.filterNot { row -> toVerify.any { it.absenceId == row.id } }
  val allPending = pendingAbsences(available)
  val allHistory = absenceHistory(available, allPending)
  val history = filterByType(allHistory, control.typeFilter)
  val detail = control.detailAbsenceId?.let { id -> absences.firstOrNull { it.id == id } }
  // Le assenze del foglio si rileggono dalla lista: dopo un aggiornamento il foglio mostra i dati nuovi.
  val justification = control.justification?.let { target ->
    val byId = absences.associateBy { it.id }
    target.copy(absences = target.absences.map { byId[it.id] ?: it })
  }
  return AbsencesUiState(
    absences = absences,
    toVerify = toVerify,
    pending = filterByType(allPending, control.typeFilter),
    history = history,
    typeCounts = typeCounts(absences),
    typeFilter = control.typeFilter,
    budget = context.template?.let { calculateAttendanceBudget(absences, it) },
    viewMode = control.viewMode,
    calendarDays = absenceCalendarDays(history),
    selectedCalendarDate = control.selectedCalendarDate,
    selectedDayAbsences = control.selectedCalendarDate?.let { absencesOn(it, history) }.orEmpty(),
    justification = justification,
    attachment = control.attachment,
    attachmentError = control.attachmentError,
    isReadingAttachment = control.attachmentRead != null,
    detailAbsence = detail,
    missedDay = detail?.let { missedOnDay(it.date, context.lessons, context.homeworks, context.materials) },
    lastMessage = control.notice?.message,
    isSubmitting = control.isSubmitting,
    isRefreshing = control.isRefreshing,
    justificationSent = control.notice?.justificationSent == true,
    justificationErrorAbsenceId = control.notice?.justificationErrorAbsenceId,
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
