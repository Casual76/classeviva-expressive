package dev.antigravity.classevivaexpressive.feature.absences

import dev.antigravity.classevivaexpressive.core.designsystem.theme.PickedAttachment
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.antigravity.classevivaexpressive.core.data.sync.JustificationPausedException
import dev.antigravity.classevivaexpressive.core.domain.math.AttendanceBudgetSnapshot
import dev.antigravity.classevivaexpressive.core.domain.math.calculateAttendanceBudget
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceJustificationRequest
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceRecord
import dev.antigravity.classevivaexpressive.core.domain.model.SubmissionUncertain
import dev.antigravity.classevivaexpressive.core.domain.model.CompleteOnSite
import dev.antigravity.classevivaexpressive.core.domain.model.UnknownJustification
import dev.antigravity.classevivaexpressive.core.domain.model.AbsenceCheck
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
  val attachmentRead: String? = null,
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

  fun requestJustification(absence: AbsenceRecord) {
    if (state.value.absences.none { it.sameRow(absence) && !it.justified && it.canJustify && !it.blocked }) return
    openJustification(listOf(absence))
  }

  /** «Giustifica tutte»: lo stesso foglio, per tutte le giustificabili visibili. */
  fun requestBatchJustification() {
    val targets = state.value.batchJustifiable
    if (targets.isEmpty()) return
    openJustification(targets)
  }

  private fun openJustification(targets: List<AbsenceRecord>) {
    pickerId.value = null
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
    pickerId.value = null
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
  internal val pickerId = androidx.compose.runtime.mutableStateOf<String?>(null)

  internal fun beginAttachmentPick(): Boolean {
    val current = control.value
    if (pickerId.value != null || current.justification == null || current.isSubmitting || current.attachmentRead != null) return false
    val owner = java.util.UUID.randomUUID().toString()
    pickerId.value = owner
    control.update { it.copy(attachmentRead = owner, attachmentError = null) }
    return true
  }

  internal fun onAttachmentPicked(owner: String, read: (suspend () -> PickedAttachment)?) {
    if (pickerId.value != owner) return
    pickerId.value = null
    if (control.value.attachmentRead != owner) return
    viewModelScope.launch {
      try {
        val result = runCatching { read?.invoke() ?: return@launch }
        val error = result.exceptionOrNull()
        if (error is CancellationException) throw error
        control.update {
          if (it.attachmentRead != owner) it else it.copy(
            attachmentRead = null,
            attachment = result.getOrNull(),
            attachmentError = error?.let { failure -> failure.message?.takeIf(String::isNotBlank) ?: "Non riesco a leggere il file." },
          )
        }
      } finally {
        control.update { if (it.attachmentRead == owner) it.copy(attachmentRead = null) else it }
      }
    }
  }

  fun removeAttachment() {
    control.update { it.copy(attachment = null, attachmentError = null) }
  }

  fun justify(reason: String = control.value.justification?.reason.orEmpty()) {
    val snapshot = control.value
    val target = snapshot.justification?.copy(reason = reason) ?: return
    if (snapshot.isSubmitting || snapshot.attachmentRead != null || target.site != null) return
    val attachment = snapshot.attachment?.toPayload()
    val text = reason.ifBlank { null }
    control.value = snapshot.copy(isSubmitting = true, justification = target, notice = null)
    viewModelScope.launch {
      val failed = mutableListOf<Pair<AbsenceRecord, String>>()
      var stopped: String? = null
      var site: String? = null
      var latest: List<AbsenceRecord>? = null
      fun confirmed(row: AbsenceRecord) = latest?.singleOrNull { it.id == row.id }?.let {
        it.explicit && it.justified && it.type == row.type && it.date == row.date
      } == true
      try {
        for (absence in target.absences) {
          val row = state.value.absences.singleOrNull { it.sameRow(absence) }
          val seen = (latest ?: listOfNotNull(row)).singleOrNull { it.id == absence.id }
          if (row == null || row.blocked || seen == null || (latest != null && !seen.explicit) || seen.type != absence.type || seen.date != absence.date ||
            listOf(row, seen).any { it.justified || !it.canJustify || it.justifyUrl != absence.justifyUrl || it.detailUrl != absence.detailUrl }
          ) {
            stopped = row?.check?.message ?: "Le assenze sono cambiate. Riapri il foglio."
            break
          }
          val result = absencesRepository.justifyAbsence(absence, text, AbsenceJustificationRequest(absence.id, text, attachment))
          val error = result.exceptionOrNull()
          latest = result.getOrNull() ?: (error as? SubmissionUncertain)?.absences ?: latest
          when {
            error is CancellationException -> throw error
            error is CompleteOnSite -> {
              site = error.url
              stopped = error.message
            }
            error is SubmissionUncertain || error is JustificationPausedException -> stopped = error.message
            error != null -> failed += absence to (error.message ?: "Non sono riuscito a giustificare l'assenza.")
            !confirmed(absence) -> stopped = UnknownJustification
          }
          if (stopped != null) break
        }
      } catch (cancelled: CancellationException) {
        control.update { it.copy(isSubmitting = false) }
        throw cancelled
      } catch (error: Exception) {
        stopped = error.message ?: UnknownJustification
      }
      val (done, pending) = target.absences.partition(::confirmed)
      val left = pending.takeIf { it.isNotEmpty() }
      failed.removeAll { it.first in done }
      val review = pending.size - failed.size
      val message = stopped?.takeIf { left != null } ?: if (target.isBatch) {
        BatchJustificationOutcome(done, failed).summary + if (review > 0) " · $review da ricontrollare" else ""
      } else failed.firstOrNull()?.second ?: "Risulta giustificata."
      control.update {
        if (it.justification !== target) it.copy(isSubmitting = false)
        else it.copy(
          isSubmitting = false, justification = left?.let { rows -> target.copy(absences = rows, site = site) },
          attachment = if (left == null) null else it.attachment,
          notice = AbsencesNotice(message, left == null, left?.first()?.id),
        )
      }
    }
  }

  internal fun reportSiteOpenFailure() {
    control.update { it.copy(notice = AbsencesNotice("Impossibile aprire il sito.")) }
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
): AbsencesUiState {
  val allPending = pendingAbsences(absences)
  val allHistory = absenceHistory(absences, allPending)
  val history = filterByType(allHistory, control.typeFilter)
  val detail = control.detailAbsenceId?.let { id -> absences.firstOrNull { it.id == id } }
  // Le assenze del foglio si rileggono dalla lista: dopo un aggiornamento il foglio mostra i dati nuovi.
  val justification = control.justification?.let { target ->
    val rows = target.absences.map { old -> absences.singleOrNull { it.sameRow(old) } ?: return@let null }
    if (rows.all { it.justified }) null else target.copy(absences = rows)
  }
  val verification = (justification?.absences?.firstOrNull { it.blocked } ?: justification?.absences?.firstOrNull { it.check != null })
    ?.takeUnless { control.isSubmitting }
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
    justification = justification,
    attachment = control.attachment,
    attachmentError = control.attachmentError,
    isReadingAttachment = control.attachmentRead != null,
    detailAbsence = detail,
    missedDay = detail?.let { missedOnDay(it.date, context.lessons, context.homeworks, context.materials) },
    lastMessage = if (verification?.check == AbsenceCheck.UNKNOWN && control.notice != null) control.notice.message
      else verification?.check?.message ?: control.notice?.message,
    isSubmitting = control.isSubmitting,
    isRefreshing = control.isRefreshing,
    justificationSent = control.notice?.justificationSent == true,
    justificationErrorAbsenceId = verification?.id ?: control.notice?.justificationErrorAbsenceId,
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
