package dev.antigravity.classevivaexpressive.core.domain.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.time.DayOfWeek
import java.time.LocalDate

@Serializable
enum class ThemeMode {
  SYSTEM,
  LIGHT,
  DARK,
  AMOLED,
}

@Serializable
enum class AccentMode {
  BRAND,
  DYNAMIC,
  CUSTOM_PRESET,
}

@Serializable
enum class SyncState {
  IDLE,
  SYNCING,
  PARTIAL,
  OFFLINE,
  ERROR,
}

@Serializable
enum class CapabilityStatus {
  AVAILABLE,
  EMPTY,
  EXTERNAL_ONLY,
  UNAVAILABLE,
}

@Serializable
enum class AgendaCategory {
  LESSON,
  HOMEWORK,
  ASSESSMENT,
  EVENT,
  CUSTOM,
}

@Serializable
enum class AbsenceType {
  ABSENCE,
  LATE,
  EXIT,
}

/**
 * La risposta data a una richiesta di bacheca che si accetta o si rifiuta: l'adesione (`needJoin`) e
 * la firma (`needSign`).
 *
 * Il valore non dice da solo se la richiesta e' ancora aperta: `null` sul modello vuol dire che
 * l'app non ha mai letto la risposta salvata su ClasseViva (l'elenco non la porta, la porta solo la
 * lettura dell'avviso).
 */
@Serializable
enum class NoticeboardReply {
  /** Letta da ClasseViva e ancora senza risposta. */
  PENDING,
  /** Aderito, o firmato. */
  YES,
  /** Non aderito, o firma rifiutata. */
  NO,
}

@Serializable
enum class NoticeboardActionType {
  ACKNOWLEDGE,
  REPLY,
  JOIN,
  UPLOAD,
  DOWNLOAD,
}

@Serializable
enum class FeatureCapabilityMode {
  DIRECT_REST,
  DIRECT_PORTAL,
  GATEWAY,
  TENANT_OPTIONAL,
  UNSUPPORTED,
}

@Serializable
enum class RegistroFeature {
  LOGIN_SESSION,
  PROFILE,
  GRADES,
  PERIODS,
  SUBJECTS,
  AGENDA,
  HOMEWORKS,
  LESSONS,
  ABSENCES,
  ABSENCE_JUSTIFICATIONS,
  NOTICEBOARD,
  NOTICEBOARD_REPLY,
  NOTICEBOARD_JOIN,
  NOTICEBOARD_UPLOAD,
  NOTES,
  MATERIALS,
  DOCUMENTS,
  SCHOOLBOOKS,
  NOTIFICATIONS,
  PREVIOUS_SCHOOL_YEAR,
  SPORTELLO,
  QUESTIONNAIRES,
}

@Serializable
enum class GatewayActionState {
  IDLE,
  REQUIRES_CONFIGURATION,
  IN_PROGRESS,
  SUCCESS,
  FAILED,
}

@Serializable
enum class AbsenceJustificationMode {
  AUTO,
  TEXT_ONLY,
  ATTACHMENT_ONLY,
  TEXT_AND_ATTACHMENT,
}

@Serializable
data class CapabilityState(
  val status: CapabilityStatus = CapabilityStatus.UNAVAILABLE,
  val label: String = "",
  val detail: String? = null,
)

@Serializable
data class SchoolYearRef(
  val startYear: Int,
  val endYear: Int,
) {
  val id: String
    get() = "$startYear-$endYear"

  val label: String
    get() = "$startYear/${endYear.toString().takeLast(2)}"

  companion object {
    /**
     * The month a new school year starts. September, because that is when Italian schools open and
     * when Classeviva starts serving the new year — asking for it in August is answered with
     * "school year not started yet" and leaves every section empty.
     */
    const val FirstMonth = 9

    /** The month from which the upcoming year is worth offering, for schools that open early. */
    const val UpcomingYearOfferedFromMonth = 6

    /** August is the last month in which the upcoming year is distinct from [current]. */
    const val UpcomingYearOfferedThroughMonth = 8

    fun current(nowYear: Int, nowMonth: Int): SchoolYearRef {
      val start = if (nowMonth >= FirstMonth) nowYear else nowYear - 1
      return SchoolYearRef(start, start + 1)
    }

    /** The year before [year]. */
    fun previousOf(year: SchoolYearRef): SchoolYearRef =
      SchoolYearRef(year.startYear - 1, year.startYear)
  }
}

/**
 * Pure calendar and fallback rules for the school-year selector.
 *
 * Keeping this policy independent from DataStore and the system clock makes the September boundary
 * deterministic and, crucially, makes the one-step fallback invariant testable without Android.
 */
object SchoolYearSelectionPolicy {
  fun current(today: LocalDate): SchoolYearRef = SchoolYearRef.current(today.year, today.monthValue)

  fun available(today: LocalDate): List<SchoolYearRef> {
    val current = current(today)
    val offerUpcoming = today.monthValue in
      SchoolYearRef.UpcomingYearOfferedFromMonth..SchoolYearRef.UpcomingYearOfferedThroughMonth
    val newest = if (offerUpcoming) {
      SchoolYearRef(startYear = current.startYear + 1, endYear = current.endYear + 1)
    } else {
      current
    }
    // Classeviva's non-year-scoped endpoints cannot reconstruct a trustworthy deeper archive.
    // Exposing exactly the newest useful pair also normalises installations that the legacy
    // repeated-fallback bug had left two years behind.
    return listOf(newest, SchoolYearRef.previousOf(newest))
  }

  /**
   * Returns the sole permitted automatic fallback.
   *
   * Only the newest offered year may fall back, and only to its immediate predecessor. Once that
   * predecessor is selected this returns null, so repeated 422 responses can never walk backwards
   * through the archive.
   */
  fun automaticFallback(
    requested: SchoolYearRef,
    available: List<SchoolYearRef>,
  ): SchoolYearRef? {
    val newest = available.maxWithOrNull(compareBy<SchoolYearRef> { it.startYear }.thenBy { it.endYear })
      ?: return null
    if (requested.id != newest.id) return null
    val previous = SchoolYearRef.previousOf(newest)
    return previous.takeIf { candidate -> available.any { it.id == candidate.id } }
  }
}

/** A durable, user-visible record that the requested year was replaced with its predecessor. */
@Serializable
data class SchoolYearFallbackEvent(
  val id: String,
  val requested: SchoolYearRef,
  val selected: SchoolYearRef,
)

@Serializable
data class FeatureCapability(
  val feature: RegistroFeature,
  val mode: FeatureCapabilityMode,
  val enabled: Boolean = true,
  val label: String = "",
  val detail: String? = null,
)

@Serializable
data class SyncStatus(
  val state: SyncState = SyncState.IDLE,
  val lastSuccessfulSyncEpochMillis: Long? = null,
  val message: String? = null,
  val failedSections: List<String> = emptyList(),
  /**
   * Classeviva rejected the requested school year because the school has not opened it yet. Not an
   * error to report so much as a cue to read the previous year instead.
   */
  val schoolYearNotStarted: Boolean = false,
  /** ClasseViva ha chiesto di rallentare: il giro si e' fermato li', e in sottofondo si aspetta. */
  val tooManyRequests: Boolean = false,
)

@Serializable
data class NotificationPreferences(
  val enabled: Boolean = true,
  val homework: Boolean = true,
  val communications: Boolean = true,
  val absences: Boolean = true,
  val grades: Boolean = true,
  val agenda: Boolean = true,
  val notes: Boolean = true,
  val test: Boolean = true,
  val liveTimetable: Boolean = true,
)

@Serializable
data class NotificationChannelStatus(
  val id: String = "",
  val label: String = "",
  val enabled: Boolean = false,
)

@Serializable
data class NotificationRuntimeState(
  val permissionGranted: Boolean = false,
  val appNotificationsEnabled: Boolean = false,
  val channels: List<NotificationChannelStatus> = emptyList(),
)

@Serializable
data class StudentProfile(
  val id: String = "",
  val name: String = "",
  val surname: String = "",
  val email: String = "",
  val schoolClass: String = "",
  val section: String = "",
  val school: String = "",
  val schoolYear: String = "",
)

@Serializable
enum class AuthMethod { PASSWORD, CIE }

@Serializable
enum class RestAuthenticationState { SIGNED_OUT, READY, REAUTHENTICATION_REQUIRED, STORAGE_UNAVAILABLE }

@Serializable
enum class PortalAuthenticationState { UNAVAILABLE, READY, REAUTHENTICATION_REQUIRED }

/** Authentication availability is independent from the identity and its locally cached data. */
@Serializable
data class AuthenticationState(
  val rest: RestAuthenticationState = RestAuthenticationState.SIGNED_OUT,
  val portal: PortalAuthenticationState = PortalAuthenticationState.UNAVAILABLE,
)

@Serializable
data class UserSession(
  val token: String,
  val studentId: String,
  val username: String,
  val profile: StudentProfile,
  val authMethod: AuthMethod = AuthMethod.PASSWORD,
  /** The original server identity; a portal route ID is a different identifier. */
  val ident: String? = null,
  val loginId: String = "",
) {
  override fun toString(): String = "UserSession(authMethod=$authMethod)"
}

@Serializable
data class Grade(
  val id: String,
  val subject: String,
  val valueLabel: String,
  val numericValue: Double? = null,
  val description: String? = null,
  val date: String,
  val type: String,
  val weight: Double? = null,
  val notes: String? = null,
  val period: String? = null,
  val periodCode: String? = null,
  val teacher: String? = null,
  val color: String? = null,
  val history: List<GradeVersion> = emptyList(),
)

@Serializable
data class GradeVersion(
  val recordedAtEpochMillis: Long,
  val subject: String,
  val valueLabel: String,
  val numericValue: Double? = null,
  val description: String? = null,
  val date: String,
  val type: String,
  val weight: Double? = null,
  val notes: String? = null,
  val period: String? = null,
  val periodCode: String? = null,
  val teacher: String? = null,
  val color: String? = null,
)

@Serializable
data class Lesson(
  val id: String,
  val subject: String,
  val date: String,
  val time: String,
  val durationMinutes: Int,
  val topic: String? = null,
  val teacher: String? = null,
  val room: String? = null,
  val endTime: String? = null,
  val isSigned: Boolean = false,
)

@Serializable
data class Homework(
  val id: String,
  val subject: String,
  val description: String,
  val dueDate: String,
  val createdAt: String? = null,
  val history: List<AgendaItemVersion> = emptyList(),
  val notes: String? = null,
  val attachments: List<RemoteAttachment> = emptyList(),
  val teacher: String? = null,
  /** Il giorno in cui il docente l'ha assegnato, quando il registro lo dice (solo la data). */
  val assignedDate: String? = null,
  /** Segnato come svolto nella sezione Compiti del registro. */
  val done: Boolean = false,
  val source: HomeworkSource = HomeworkSource.AGENDA,
  /**
   * Le righe d'agenda che dicono la stessa cosa di questo compito.
   *
   * Un compito della sezione Compiti ha spesso il suo gemello in agenda, scritto dallo stesso
   * docente senza materia: senza questo legame l'agenda li mostrava tutti e due.
   */
  val linkedAgendaIds: List<String> = emptyList(),
)

/**
 * Da dove arriva un compito.
 *
 * [DEDICATED] e' la sezione Compiti del registro (quella che l'app ufficiale mostra in *Oggi*), con
 * id stabili, docente e scadenza propri; [AGENDA] e' un impegno d'agenda riconosciuto come compito.
 */
@Serializable
enum class HomeworkSource { DEDICATED, AGENDA }

@Serializable
data class AttachmentPayload(
  val fileName: String,
  val mimeType: String? = null,
  val base64Content: String,
)

@Serializable
data class HomeworkDetail(
  val homework: Homework,
  val fullText: String,
  val assignedDate: String? = null,
  val teacher: String? = null,
  val capability: FeatureCapability? = null,
  /** Dove si consegna dall'app. Oggi il registro non lo dà mai, e senza «Consegna» non compare. */
  val submitUrl: String? = null,
)

@Serializable
data class HomeworkSubmission(
  val homeworkId: String,
  val text: String? = null,
  val attachments: List<AttachmentPayload> = emptyList(),
  val submitUrl: String? = null,
)

@Serializable
data class HomeworkSubmissionReceipt(
  val homeworkId: String,
  val state: String,
  val submittedAt: String? = null,
  val message: String? = null,
  val remoteReference: String? = null,
)

@Serializable
data class AgendaItem(
  val id: String,
  val title: String,
  val subtitle: String,
  val date: String,
  val time: String? = null,
  val detail: String? = null,
  val subject: String? = null,
  val teacher: String? = null,
  val category: AgendaCategory,
  val sharePayload: String? = null,
  val createdAt: String? = null,
  val history: List<AgendaItemVersion> = emptyList(),
  /**
   * Il compito e' gia' segnato come svolto ([Homework.done]). Arriva solo dalla fusione con i
   * compiti (`mergeHomeworksIntoAgenda`), non e' salvato con la riga d'agenda.
   */
  val done: Boolean = false,
)

@Serializable
data class AgendaItemVersion(
  val recordedAtEpochMillis: Long,
  val title: String,
  val subtitle: String,
  val date: String,
  val time: String? = null,
  val detail: String? = null,
  val subject: String? = null,
  val teacher: String? = null,
  val category: AgendaCategory,
  val sharePayload: String? = null,
  val createdAt: String? = null,
)

@Serializable
data class CustomEvent(
  val id: String,
  val title: String,
  val description: String,
  val subject: String,
  val date: String,
  val time: String? = null,
  val category: AgendaCategory = AgendaCategory.CUSTOM,
  val createdAt: String? = null,
)

@Serializable
data class TemplateSlot(
  val dayOfWeek: Int,
  val time: String,
  val endTime: String? = null,
  val durationMinutes: Int,
  val subject: String,
  val teacher: String? = null,
  val room: String? = null,
  val confidence: Float = 0f,
  val sampleCount: Int = 0,
  val confirmed: Boolean = false,
) {
  val weekday: DayOfWeek
    get() = DayOfWeek.of(dayOfWeek.coerceIn(1, 7))
}

fun TemplateSlot.slotFingerprint(): String = "${dayOfWeek}:${time}"

/**
 * La chiave sotto cui salvare la correzione di uno slot **mostrato**: quella che ha già, anche se la lezione si è spostata.
 * Con l'ora mostrata, correggere una lezione spostata toccherebbe quella che a quell'ora c'era prima.
 */
fun TimetableTemplate.overrideFingerprint(shown: TemplateSlot): String =
  actionFingerprint(manualOverrides.entries.firstOrNull { it.value == shown }?.key ?: shown.slotFingerprint())

// Anche Aria passa solo questa stringa alla conferma. L'anno viaggia con la chiave fino al repository, mai su disco.
private fun TimetableTemplate.actionFingerprint(key: String): String = sourceSchoolYear?.let { "${it.id}/$key" } ?: key

/**
 * La chiave di un'ora aggiunta dove adesso non si vede niente. Se lì c'era una lezione, ora spostata, la sua ora è già la
 * chiave di quello spostamento, e riusarla lo cancellerebbe.
 */
fun TimetableTemplate.newSlotFingerprint(added: TemplateSlot): String {
  val hour = added.slotFingerprint()
  val key = if (hour !in manualOverrides) hour else generateSequence(1) { it + 1 }.map { "$hour+$it" }.first { it !in manualOverrides }
  return actionFingerprint(key)
}

/** Se questa correzione ha aula e docente di un'altra delle lezioni mostrate alla stessa ora, e non quelli di [lesson]. */
private fun TemplateSlot.belongsToAnother(lesson: TemplateSlot, shown: List<TemplateSlot>): Boolean {
  fun sameClass(other: TemplateSlot) = subject == other.subject && room == other.room && teacher == other.teacher
  val candidates = shown.filter { it.subject == subject }
  if (candidates.size < 2) return false
  // Cambiando aula si perde la corrispondenza esatta. Nel dubbio conserviamo tutte le chiavi.
  val exact = candidates.filter(::sameClass)
  val owners = exact.ifEmpty { candidates.filter { !teacher.isNullOrBlank() && it.teacher == teacher } }
  return owners.singleOrNull() !== lesson
}

@Serializable
data class TimetableTemplate(
  val slots: List<TemplateSlot> = emptyList(),
  val sampledWeeks: Int = 0,
  val lastComputedAt: Long = 0L,
  val manualOverrides: Map<String, TemplateSlot> = emptyMap(),
  /** Se [slots] ha già dentro le correzioni ([withOverridesApplied]). Non si salva: quello su disco è sempre da applicare. */
  @Transient
  val overridesApplied: Boolean = false,
  /** L'anno della lettura, anche se il selettore cambia mentre il foglio è aperto. */
  @Transient
  val sourceSchoolYear: SchoolYearRef? = null,
) {
  fun slotsByDay(): Map<DayOfWeek, List<TemplateSlot>> {
    return slots
      .groupBy(TemplateSlot::weekday)
      .mapValues { (_, items) -> items.sortedBy { it.time } }
  }

  fun hasLessonsOn(dayOfWeek: DayOfWeek): Boolean = slots.any { it.weekday == dayOfWeek }

  /**
   * Applica le correzioni manuali (anche quelle arrivate via sync da un altro dispositivo):
   * 1. sostituisce in-place gli slot inferiti il cui `slotFingerprint()` è una chiave di [manualOverrides];
   * 2. considera già applicata una correzione se uno slot è già identico al suo valore;
   * 3. appende le correzioni rimaste (secondo dispositivo con `slots` ancora vuoti, slot aggiunti a mano) e ordina per
   *    giorno e ora. Se a quell'ora si vede già la stessa materia è la stessa lezione, e non si ripete; una materia diversa
   *    si vede accanto: due righe alla stessa ora si possono correggere, una sparita no.
   *
   * Una volta sola: gli slot già corretti hanno ore che possono essere la chiave di un'altra correzione, e applicarle di
   * nuovo sposterebbe la lezione sbagliata. Chi riceve un orario già applicato può richiamarla senza danni.
   */
  fun withOverridesApplied(): TimetableTemplate {
    if (manualOverrides.isEmpty() || overridesApplied) return this
    val applied = HashSet<String>()
    val replaced = slots.map { slot ->
      val key = slot.slotFingerprint()
      val override = manualOverrides[key]
      if (override != null) {
        applied += key
        override
      } else {
        slot
      }
    }
    val present = replaced.toHashSet()
    for ((key, override) in manualOverrides) {
      if (override in present) applied += key
    }
    val result = ArrayList(replaced)
    val shown = replaced.mapTo(HashSet()) { it.slotFingerprint() to it.subject }
    for ((key, override) in manualOverrides) {
      if (key !in applied && shown.add(override.slotFingerprint() to override.subject)) result += override
    }
    return copy(slots = result.sortedWith(compareBy<TemplateSlot>({ it.dayOfWeek }, { it.time })), overridesApplied = true)
  }

  /**
   * [withOverridesApplied], ma la correzione di una lezione non ne nasconde un'altra. Si salva sotto l'ora: se poi il registro
   * mette li' un'altra materia (l'orario definitivo dopo quello provvisorio), si vedono tutte e due. Una materia diversa e' la
   * stessa lezione, rinominata a mano, solo se il docente e' lo stesso e in [lessons], a quell'ora, non c'e' mai stata, ne' il
   * docente aveva cominciato con un'altra ancora: potrebbe essere quella, la lezione rinominata.
   */
  fun withOverridesBesideNewLessons(lessons: List<Lesson>): TimetableTemplate {
    val hidden = slots.filter { slot ->
      val edited = manualOverrides[slot.slotFingerprint()] ?: return@filter false
      val (before, now) = SubjectKeys.normalize(edited.subject) to SubjectKeys.normalize(slot.subject)
      if (before == now) return@filter false
      // Una conferma di un'ora appresa può venire da un orario provvisorio ormai fuori dallo storico.
      if (edited.teacher.isNullOrBlank() || (edited.confirmed && edited.sampleCount > 0)) return@filter true
      val rows = lessons.filter { it.isAt(slot) }
      !edited.teacher.isTeacher(slot.teacher) || rows.any { SubjectKeys.normalize(it.subject) == before } ||
        rows.filter { it.teacher.isTeacher(slot.teacher) }.minByOrNull { it.date }?.let { SubjectKeys.normalize(it.subject) != now } == true
    }
    return withOverridesApplied().let { it.copy(slots = it.slots + hidden) }
  }

  private fun String?.isTeacher(other: String?): Boolean = this?.trim().equals(other?.trim(), ignoreCase = true)

  /** Anche dalla seconda ora in poi di una riga che ne dura piu' d'una. */
  private fun Lesson.isAt(slot: TemplateSlot): Boolean =
    (time == slot.time || (time < slot.time && slot.time < endTime.orEmpty())) &&
      runCatching { LocalDate.parse(date).dayOfWeek }.getOrNull() == slot.weekday

  /**
   * Le correzioni di un orario **scritto dalla 7.17.1**, con una chiave sola per lezione.
   *
   * La 7.17.1 salvava la seconda correzione di una lezione già spostata sotto l'ora mostrata: «8 → 9» e poi «9 → 10». È la
   * stessa lezione, che sta alle 10. Da qui in poi conta una correzione sola, «8 → 10». Non se alle 9 il registro ha
   * un'altra lezione, se la materia è diversa, o se è di un'altra lezione mostrata alle 9 ([belongsToAnother]).
   *
   * Un passo solo: la 7.17.1 continuava a mostrare la lezione alle 9, quindi una correzione salvata sotto le 10 non è sua.
   *
   * Solo per quei dati: con la 8.0 le stesse due correzioni sono due lezioni vere, spostate tutte e due di un'ora.
   */
  fun withPublishedMovesFolded(): TimetableTemplate {
    if (slots.isEmpty() || manualOverrides.size < 2) return this
    val inferred = slots.mapTo(LinkedHashSet()) { it.slotFingerprint() }
    val shownAt = inferred.mapNotNull(manualOverrides::get).groupBy { it.slotFingerprint() }
    val followed = HashSet<String>()
    val folded = LinkedHashMap(manualOverrides)
    for (key in inferred) {
      val slot = manualOverrides[key] ?: continue
      val hour = slot.slotFingerprint()
      val next = manualOverrides[hour] ?: continue
      if (hour in inferred || next.subject != slot.subject || next.belongsToAnother(slot, shownAt.getValue(hour))) continue
      if (followed.add(hour)) folded[key] = next
    }
    return copy(manualOverrides = folded - followed)
  }
}

@Serializable
data class AbsenceRecord(
  val id: String,
  val date: String,
  val type: AbsenceType,
  val hours: Int? = null,
  val justified: Boolean,
  val canJustify: Boolean = false,
  val justificationDate: String? = null,
  val justificationReason: String? = null,
  val justifyUrl: String? = null,
  val detailUrl: String? = null,
  @Transient val explicit: Boolean = true,
  @Transient val source: Pair<String, String>? = null,
  @Transient val check: AbsenceCheck? = null,
)

/** Quante sono da giustificare, dall'app o sul sito: un conto solo per Home, «Altro», widget, orologio e assistente. */
fun List<AbsenceRecord>.toJustifyCount(): Int = count { !it.justified }

/** [toJustifyCount] a parole. Ci sono anche ritardi e uscite: non sono tutte assenze. */
fun toJustifyLabel(count: Int): String = if (count == 1) "1 giustificazione da fare" else "$count giustificazioni da fare"

@Serializable
data class AbsenceJustificationRequest(
  val absenceId: String,
  val reasonText: String? = null,
  val attachment: AttachmentPayload? = null,
  val justifyUrl: String? = null,
  val detailUrl: String? = null,
  val submissionMode: AbsenceJustificationMode = AbsenceJustificationMode.AUTO,
)

@Serializable
data class RemoteAttachment(
  val id: String,
  val name: String,
  val url: String? = null,
  val mimeType: String? = null,
  val portalOnly: Boolean = false,
)

@Serializable
data class NoticeboardAction(
  val type: NoticeboardActionType,
  val label: String,
  val url: String? = null,
)

@Serializable
data class NoticeboardAttachment(
  val id: String,
  val name: String,
  val url: String? = null,
  val mimeType: String? = null,
  val portalOnly: Boolean = false,
  val action: NoticeboardAction? = null,
)

@Serializable
data class Communication(
  val id: String,
  val pubId: String,
  val evtCode: String,
  val title: String,
  val contentPreview: String,
  val sender: String,
  val date: String,
  val read: Boolean,
  val attachments: List<RemoteAttachment> = emptyList(),
  val category: String? = null,
  val needsAck: Boolean = false,
  val needsReply: Boolean = false,
  val needsJoin: Boolean = false,
  val needsFile: Boolean = false,
  val actions: List<NoticeboardAction> = emptyList(),
  val noticeboardAttachments: List<NoticeboardAttachment> = emptyList(),
  val capabilityState: CapabilityState = CapabilityState(),
  /** La risposta all'adesione, se l'app l'ha letta o data; `null` se non si sa ancora. */
  val joinReply: NoticeboardReply? = null,
  /** La risposta alla firma (`needSign`, qui [needsAck]); `null` se non si sa ancora. */
  val signReply: NoticeboardReply? = null,
)

/**
 * La firma che la circolare chiede ancora (`needSign`, qui [Communication.needsAck]).
 *
 * Con la risposta letta da ClasseViva decide la risposta: firmata o rifiutata non chiede piu' niente.
 * Senza risposta nota una circolare gia' letta non chiede: sono le vecchie circolari firmate altrove,
 * che altrimenti si riaccenderebbero tutte; aprirla basta per leggere la risposta vera.
 */
fun Communication.signPending(): Boolean {
  if (!needsAck) return false
  return when (signReply) {
    NoticeboardReply.YES, NoticeboardReply.NO -> false
    NoticeboardReply.PENDING -> true
    null -> !read
  }
}

/**
 * L'adesione che la circolare chiede ancora (`needJoin`): finche' non c'e' una risposta, «aderisco» o
 * «non aderisco». `needJoin` resta vero anche dopo la risposta, percio' conta la risposta salvata.
 */
fun Communication.joinPending(): Boolean {
  return needsJoin && joinReply != NoticeboardReply.YES && joinReply != NoticeboardReply.NO
}

/**
 * Se la circolare aspetta **di sicuro** qualcosa: quello che finisce in Home e al polso senza che nessuno lo cerchi.
 *
 * Diverso da [joinPending] solo per una circolare gia' letta di cui non si sa la risposta. La 7.17.1 non le salvava: chi
 * aggiorna si ritroverebbe in Home tutte le adesioni dell'anno, anche quelle gia' date. In Bacheca restano segnate, e
 * aprirle basta per leggere la risposta vera.
 */
fun Communication.hasOpenRequest(): Boolean =
  signPending() || (joinPending() && (!read || joinReply == NoticeboardReply.PENDING))

/**
 * L'adesione salvata su ClasseViva ([serverJoined], `replJoin`) unita a quella nota all'app.
 *
 * `replJoin` arriva sempre come booleano, anche senza risposta (`false`): solo `true` e' una risposta
 * certa. Un «Non aderire» dato dall'app ([NoticeboardReply.NO]) resta finche' ClasseViva non dice `true`.
 */
fun NoticeboardReply?.mergeServerJoin(serverJoined: Boolean?): NoticeboardReply = when {
  serverJoined == true -> NoticeboardReply.YES
  this == NoticeboardReply.NO -> NoticeboardReply.NO
  else -> NoticeboardReply.PENDING
}

/**
 * La firma salvata su ClasseViva ([serverSigned], `replSign`: `true` firmato, `false` rifiutato, `null`
 * nessuna risposta) unita a quella nota all'app: con `null` resta un rifiuto dato dall'app.
 */
fun NoticeboardReply?.mergeServerSign(serverSigned: Boolean?): NoticeboardReply = when (serverSigned) {
  true -> NoticeboardReply.YES
  false -> NoticeboardReply.NO
  null -> if (this == NoticeboardReply.NO) NoticeboardReply.NO else NoticeboardReply.PENDING
}

@Serializable
data class CommunicationDetail(
  val communication: Communication,
  val content: String,
  val replyText: String? = null,
  val portalDetailUrl: String? = null,
  val acknowledgeUrl: String? = null,
  val replyUrl: String? = null,
  val joinUrl: String? = null,
  val fileUploadUrl: String? = null,
  val actions: List<NoticeboardAction> = emptyList(),
  @Transient val downloadUrls: Set<String> = emptySet(),
  @Transient val replyForComparison: String? = null,
  @Transient val replyChecked: Boolean = false,
  @Transient val replyCheck: BoardAttempt? = null,
  @Transient val fileCheck: BoardAttempt? = null,
  @Transient val fileConfirmed: Boolean = false,
  @Transient val siteActions: Map<NoticeboardActionType, String> = emptyMap(),
  @kotlinx.serialization.Transient val signatureChecked: Boolean = false,
  @kotlinx.serialization.Transient val sourceStudentId: String? = null,
  @kotlinx.serialization.Transient val sourceSchoolYearId: String? = null,
) {
  val verifyReply get() = replyCheck != null && replyText == null
  val verifyFile get() = fileCheck != null
  val canSignFromList: Boolean
    get() = signatureChecked && communication.needsAck && communication.signReply == NoticeboardReply.PENDING
}

@Serializable
data class Note(
  val id: String,
  val categoryCode: String,
  val categoryLabel: String,
  val title: String,
  val contentPreview: String,
  val date: String,
  val author: String,
  val read: Boolean,
  val severity: String,
)

@Serializable
data class NoteDetail(
  val note: Note,
  val content: String,
)

@Serializable
data class MaterialItem(
  val id: String,
  val teacherId: String,
  val teacherName: String,
  val folderId: String,
  val folderName: String,
  val title: String,
  val objectId: String,
  val objectType: String,
  val sharedAt: String,
  val capabilityState: CapabilityState,
  val attachments: List<RemoteAttachment> = emptyList(),
)

@Serializable
data class MaterialAsset(
  val id: String,
  val title: String,
  val objectType: String,
  val fileName: String? = null,
  val mimeType: String? = null,
  /** Private FileProvider URI for an authenticated asset cached on-device. */
  val contentUri: String? = null,
  /** Public URL that can safely be handed to another application. */
  val externalUrl: String? = null,
  /** Inline representation used only when the asset is textual. */
  val textPreview: String? = null,
  /** Transitional wire compatibility. Repositories must convert this to [contentUri]. */
  @Deprecated("Convert authenticated content to a private contentUri in core-data")
  val base64Content: String? = null,
  /** Transitional wire compatibility. Prefer [externalUrl]. */
  @Deprecated("Use externalUrl")
  val sourceUrl: String? = null,
  val capabilityState: CapabilityState = CapabilityState(),
) {
  init {
    require(listOf(contentUri, externalUrl, textPreview).count { !it.isNullOrBlank() } <= 1) {
      "MaterialAsset can expose at most one canonical content location."
    }
  }
}

@Serializable
enum class DocumentKind {
  DOCUMENT,
  SCHOOL_REPORT,
}

data class RepositoryRefreshMetadata(
  val lastAttemptAtEpochMillis: Long? = null,
  val lastSuccessAtEpochMillis: Long? = null,
  val refreshError: String? = null,
) {
  val isStale: Boolean
    get() = lastSuccessAtEpochMillis != null &&
      (lastAttemptAtEpochMillis ?: Long.MIN_VALUE) > lastSuccessAtEpochMillis
}

@Serializable
data class DocumentItem(
  val id: String,
  val title: String,
  val detail: String,
  val kind: DocumentKind = DocumentKind.DOCUMENT,
  val remoteHash: String? = null,
  val restReadUrl: String? = null,
  val portalViewUrl: String? = null,
  val portalConfirmUrl: String? = null,
  /** Transitional compatibility for older REST parsers. */
  val viewUrl: String? = null,
  /** Transitional compatibility for older portal parsers. */
  val confirmUrl: String? = null,
  val capabilityState: CapabilityState = CapabilityState(),
)

@Serializable
data class DocumentAsset(
  val id: String,
  val title: String,
  val fileName: String? = null,
  val mimeType: String? = null,
  /** Private FileProvider URI for an authenticated document cached on-device. */
  val contentUri: String? = null,
  /** Public URL that can safely be handed to another application. */
  val externalUrl: String? = null,
  /** Inline representation used only when the document is textual. */
  val textPreview: String? = null,
  /** Transitional wire compatibility. Repositories must convert this to [contentUri]. */
  @Deprecated("Convert authenticated content to a private contentUri in core-data")
  val base64Content: String? = null,
  /** Transitional wire compatibility. Prefer [externalUrl]. */
  @Deprecated("Use externalUrl")
  val sourceUrl: String? = null,
  val capabilityState: CapabilityState = CapabilityState(),
) {
  init {
    require(listOf(contentUri, externalUrl, textPreview).count { !it.isNullOrBlank() } <= 1) {
      "DocumentAsset can expose at most one canonical content location."
    }
  }
}

@Serializable
data class Schoolbook(
  val id: String,
  val isbn: String,
  val title: String,
  val subtitle: String? = null,
  val volume: String? = null,
  val author: String? = null,
  val publisher: String? = null,
  val subject: String,
  val price: Double? = null,
  val coverUrl: String? = null,
  val toBuy: Boolean = false,
  val alreadyOwned: Boolean = false,
  val alreadyInUse: Boolean = false,
  val recommended: Boolean = false,
  val recommendedFor: String? = null,
  val newAdoption: Boolean = false,
)

@Serializable
data class SchoolbookCourse(
  val id: String,
  val title: String,
  val books: List<Schoolbook> = emptyList(),
)

@Serializable
data class Period(
  val code: String,
  val order: Int,
  val description: String,
  val label: String,
  val isFinal: Boolean,
  val startDate: String,
  val endDate: String,
)

@Serializable
data class Subject(
  val id: String,
  val description: String,
  val order: Int,
  val teachers: List<String> = emptyList(),
)

@Serializable
data class TimelinePoint(
  val label: String,
  val value: Double,
)

@Serializable
data class SubjectSummary(
  val subject: String,
  val average: Double? = null,
  val teacherLabel: String = "",
  val count: Int = 0,
  val recentValues: List<Double> = emptyList(),
  val typeBreakdown: String = "",
)

@Serializable
data class GradeDistribution(
  val insufficient: Int = 0,
  val sufficient: Int = 0,
  val good: Int = 0,
  val veryGood: Int = 0,
  val excellent: Int = 0,
)

@Serializable
data class DashboardStat(
  val id: String,
  val label: String,
  val value: String,
  val detail: String,
)

@Serializable
data class DashboardSnapshot(
  val profile: StudentProfile = StudentProfile(),
  val headline: String = "",
  val subheadline: String = "",
  val averageLabel: String = "--",
  val averageNumeric: Double? = null,
  val stats: List<DashboardStat> = emptyList(),
  val todayLessons: List<Lesson> = emptyList(),
  /** Gli id delle [todayLessons] solo previste, in un giorno in cui la scuola potrebbe essere chiusa ([SchoolDay.Uncertain]). */
  val lessonsToConfirm: Set<String> = emptySet(),
  /** Le chiusure note, per dire quando si torna a scuola. */
  @Transient
  val calendar: SchoolCalendar = SchoolCalendar(),
  val recentGrades: List<Grade> = emptyList(),
  val unseenGrades: List<Grade> = emptyList(),
  val upcomingItems: List<AgendaItem> = emptyList(),
  val unreadCommunications: List<Communication> = emptyList(),
  /**
   * Le circolari gia' lette che chiedono ancora una firma o un'adesione, con la richiesta letta da
   * ClasseViva ([NoticeboardReply.PENDING]): il «Da fare» della Home le tiene finche' non c'e' una risposta.
   */
  val openRequestCommunications: List<Communication> = emptyList(),
  val highlightedNotes: List<Note> = emptyList(),
  val recentAbsences: List<AbsenceRecord> = emptyList(),
  val pendingAbsenceJustificationsCount: Int = 0,
  val schoolDocuments: List<DocumentItem> = emptyList(),
  val syncStatus: SyncStatus = SyncStatus(),
  @Transient val cachedFeatures: Set<RegistroFeature> = emptySet(),
)

@Serializable
data class StatsSnapshot(
  val overallAverage: Double? = null,
  val subjectSummaries: List<SubjectSummary> = emptyList(),
  val gradeDistribution: GradeDistribution = GradeDistribution(),
  val gradeTrend: List<TimelinePoint> = emptyList(),
  val absenceBreakdown: Map<String, Int> = emptyMap(),
  val workloadBreakdown: Map<String, Int> = emptyMap(),
)

@Serializable
data class SeenGradeState(
  val studentId: String,
  val gradeId: String,
  val seenAtEpochMillis: Long,
)

@Serializable
data class SubjectGoal(
  val studentId: String,
  val subject: String,
  val periodCode: String? = null,
  val targetAverage: Double,
)

@Serializable
data class StudentScoreComponent(
  val title: String,
  val value: Double,
  val maxValue: Double,
  val weight: Double,
)

@Serializable
data class StudentScoreSnapshot(
  val score: Double,
  val label: String,
  val computedAtEpochMillis: Long,
  val components: List<StudentScoreComponent>,
  val sharePayload: String,
)

@Serializable
data class StudentScoreComparison(
  val current: StudentScoreSnapshot,
  val imported: StudentScoreSnapshot,
  val difference: Double,
)

@Serializable
data class NetworkConfig(
  @Serializable(with = FeatureModesSerializer::class)
  val featureModes: Map<RegistroFeature, FeatureCapabilityMode> = RegistroFeature.entries.associateWith {
    FeatureCapabilityMode.DIRECT_REST
  },
  val gatewayBaseUrl: String = "",
)

@Serializable
data class AppSettings(
  val themeMode: ThemeMode = ThemeMode.SYSTEM,
  val accentMode: AccentMode = AccentMode.BRAND,
  val customAccentName: String = "expressive",
  val dynamicColorEnabled: Boolean = true,
  val amoledEnabled: Boolean = false,
  /** Le vibrazioni dei tocchi (aptica dell'engine). Acceso di serie: prima non c'era modo di spegnerle. */
  val hapticsEnabled: Boolean = true,
  /** F8.134: chiarezza del vetro (0 = trasparente, 0.5 = di serie, null = profilo di serie dell'engine). */
  val glassPreference: Float? = null,
  val notificationPreferences: NotificationPreferences = NotificationPreferences(),
  val periodicSyncEnabled: Boolean = true,
  val networkConfig: NetworkConfig = NetworkConfig(),
  val ignoredStableUpdateVersion: String = "",
  /**
   * I colori scelti per le materie, per famiglia ([SubjectKeys]) e in ARGB. Solo le scelte: una
   * famiglia assente ha il colore di default, cosi' un default che cambia arriva anche a chi non ha
   * mai toccato niente.
   */
  val subjectColors: Map<String, Int> = emptyMap(),
  /**
   * F8.78 · Voci dell'aspetto modificate localmente in quest'app mentre e' presente l'aspetto
   * condiviso di Pampa Store (`EngineAppearanceItem.name`: `Theme`, `Accent`, `Glass`, ...).
   */
  val localAppearanceOverrides: Set<String> = emptySet(),
) {
  val notificationsEnabled: Boolean
    get() = notificationPreferences.enabled

  fun getFeatureMode(feature: RegistroFeature): FeatureCapabilityMode {
    return networkConfig.featureModes[feature] ?: FeatureCapabilityMode.DIRECT_REST
  }
}

interface AuthRepository {
  val session: StateFlow<UserSession?>
  val authenticationState: Flow<AuthenticationState>
    get() = session.map {
      AuthenticationState(rest = if (it == null) RestAuthenticationState.SIGNED_OUT else RestAuthenticationState.READY)
    }
  suspend fun restore(): UserSession?
  /** Non-secret generation captured before an external authentication flow begins. */
  fun authenticationEpoch(): Long = 0L
  fun dataEpoch(): Long = 0L
  /** Observe cache admission changes, including a logout/login with the same session values. */
  fun observeDataEpoch(): Flow<Long> = session.map { dataEpoch() }.distinctUntilChanged()
  suspend fun login(username: String, password: String): Result<UserSession>
  suspend fun loginWithCie(
    pa: String,
    portalCookieHeader: String = "",
    expectedEpoch: Long? = null,
  ): Result<UserSession> =
    Result.failure(UnsupportedOperationException("Accesso CIE non disponibile."))
  suspend fun logout()
  /**
   * Butta l'accesso salvato che non si apre piu' e i dati scritti a mano su questo dispositivo, per poter rifare l'accesso.
   * Se nel frattempo l'archivio e' tornato leggibile non cancella niente e l'accesso torna. Vero se ha cancellato.
   */
  suspend fun startOver(): Boolean = throw UnsupportedOperationException("Non disponibile.")
  /** Se proporre [startOver]: l'accesso non si apre nemmeno dopo aver riavviato il telefono. */
  fun canStartOver(): Boolean = false
}

interface DashboardRepository {
  fun observeDashboard(): Flow<DashboardSnapshot>

  /**
   * L'ultimo quadro gia' calcolato per lo studente collegato adesso, o null. E' il primo fotogramma di una pagina che
   * si apre: senza, la testata ripartirebbe ogni volta da «Ciao, Studente» e «Mai aggiornato» per un istante.
   */
  fun latestDashboard(): DashboardSnapshot? = null

  /**
   * Solo lo stato della sincronizzazione, lo stesso di [observeDashboard]. Per la pagina che mostra il segno nella
   * barra e basta: il repository vero lo da' senza ricalcolare la Home.
   */
  fun observeSyncStatus(): Flow<SyncStatus> = observeDashboard().map { it.syncStatus }.distinctUntilChanged()

  /** Esito di questa richiesta. Con null aggiorna in un giro le sezioni della Home, Voti e Assenze. */
  suspend fun refreshWithStatus(feature: RegistroFeature?): SyncStatus =
    SyncStatus(state = SyncState.ERROR, message = "Aggiornamento non disponibile.")

  suspend fun refreshDashboard(force: Boolean = false): Result<DashboardSnapshot>

  /** [refreshDashboard] con in piu' quello che mostra solo la scheda «Altro»: assenze, materiali e documenti. */
  suspend fun refreshMoreHub(force: Boolean = false): Result<DashboardSnapshot>
}

/** Lo stato della sincronizzazione da cui parte una pagina che si apre: vedi [DashboardRepository.latestDashboard]. */
fun DashboardRepository.latestSyncStatus(): SyncStatus = latestDashboard()?.syncStatus ?: SyncStatus()

interface GradesRepository {
  fun observeGrades(): Flow<List<Grade>>
  fun observePeriods(): Flow<List<Period>>
  fun observeSubjects(): Flow<List<Subject>>
  fun observeSeenGradeStates(): Flow<List<SeenGradeState>>
  fun observeSubjectGoals(): Flow<List<SubjectGoal>>
  /** Da quando i voti non si leggono piu' mentre il resto si aggiorna, o null se vanno. Così anche le altre sezioni. */
  fun observeGradesStuckSince(): Flow<Long?> = flowOf(null)
  suspend fun refreshGrades(force: Boolean = false): Result<List<Grade>>
  suspend fun markGradeSeen(gradeId: String)
  suspend fun saveSubjectGoal(subject: String, periodCode: String?, targetAverage: Double)
  suspend fun removeSubjectGoal(subject: String, periodCode: String?)
}

data class AgendaCategoryEdit(val studentId: String, val schoolYearId: String, val item: AgendaItem)

interface AgendaRepository {
  fun observeAgenda(): Flow<List<AgendaItem>>
  fun observeCustomEvents(): Flow<List<CustomEvent>>
  fun observeAgendaStuckSince(): Flow<Long?> = flowOf(null)
  /** Per una circolare già in agenda restituisce l'evento senza modificarlo. Altrimenti salva e restituisce null. */
  suspend fun addCustomEvent(event: CustomEvent): CustomEvent?
  suspend fun addScopedCustomEvent(event: CustomEvent, expectedAuthenticationEpoch: Long, expectedDataEpoch: Long? = null) { throw UnsupportedOperationException("Scoped event writes unavailable") }
  suspend fun removeCustomEvent(id: String)
  /**
   * Modifica un evento gia' salvato. A differenza di [addCustomEvent] non e' un'operazione
   * idempotente per id: sovrascrive il contenuto anche per gli eventi creati da Aria (`cv-event:`).
   */
  suspend fun updateCustomEvent(event: CustomEvent) { addCustomEvent(event) }
  fun beginCategoryEdit(item: AgendaItem): AgendaCategoryEdit?
  suspend fun setCategoryOverride(edit: AgendaCategoryEdit, category: AgendaCategory): Boolean
  suspend fun refreshAgenda(force: Boolean = false): Result<List<AgendaItem>>
}

interface LessonsRepository {
  /** Le lezioni dell'anno scelto, gia' in ordine di giorno e ora. */
  fun observeLessons(): Flow<List<Lesson>>
  fun observeTimetableTemplate(): Flow<TimetableTemplate>

  /** I giorni in cui l'orario tipo non vale. Un flusso piccolo: chi mostra l'orario non deve leggere il quadro della Home. */
  fun observeSchoolCalendar(): Flow<SchoolCalendar> = flowOf(SchoolCalendar())

  suspend fun refreshLessons(force: Boolean = false): Result<List<Lesson>>
  suspend fun saveSlotOverride(fingerprint: String, slot: TemplateSlot)
  suspend fun deleteSlotOverride(fingerprint: String)
  suspend fun regenerateTimetableTemplate(): Result<TimetableTemplate>
  suspend fun regenerateTimetableTemplate(year: SchoolYearRef): Result<TimetableTemplate> =
    regenerateTimetableTemplate()
}

interface HomeworkRepository {
  fun observeHomeworks(): Flow<List<Homework>>
  suspend fun refreshHomeworks(force: Boolean = false): Result<List<Homework>>
  suspend fun getHomeworkDetail(id: String): Result<HomeworkDetail>
  suspend fun submitHomework(submission: HomeworkSubmission): Result<HomeworkSubmissionReceipt>
  suspend fun queueAttachmentDownload(attachment: RemoteAttachment): Result<Long>

  /**
   * Segna un compito come «Fatto» / «Da fare» solo su questo dispositivo (e sui dispositivi
   * dello stesso utente via sync user-local). Il registro non viene mai toccato: la spunta locale
   * sovrascrive [Homework.done] ovunque il compito venga mostrato.
   */
  suspend fun setHomeworkDone(homeworkId: String, done: Boolean) {}

  /** Scarica (o riusa dalla cache privata) l'allegato di un compito e ne restituisce il percorso locale. */
  suspend fun resolveAttachmentLocalPath(attachment: RemoteAttachment): Result<String> =
    Result.failure(UnsupportedOperationException("Attachment download unavailable"))
}

interface CommunicationsRepository {
  fun observeCommunications(): Flow<List<Communication>>
  fun observeCommunicationsStuckSince(): Flow<Long?> = flowOf(null)
  fun observeNotes(): Flow<List<Note>>
  suspend fun refreshCommunications(force: Boolean = false): Result<List<Communication>>
  suspend fun markAllAsRead(): Result<Unit>
  suspend fun markCommunicationRead(id: String): Result<Unit>
  /** Segna lette quelle scelte: senza rete solo sul telefono. Se il registro ne rifiuta qualcuna, il risultato dice quante. */
  suspend fun markCommunicationsRead(ids: Set<String>): Result<Unit>
  suspend fun getCommunicationDetail(pubId: String, evtCode: String): Result<CommunicationDetail>
  suspend fun getNoteDetail(id: String, categoryCode: String): Result<NoteDetail>
  suspend fun queueDownload(attachment: RemoteAttachment): Result<Long>
  /** Downloads the attachment if not locally cached (or if expired), returns its absolute local path. */
  suspend fun resolveAttachmentLocalPath(attachment: RemoteAttachment): Result<String>
  /** Firma la circolare ([accept] vero) o rifiuta la firma ([accept] falso). */
  suspend fun acknowledgeCommunication(detail: CommunicationDetail, accept: Boolean = true): Result<CommunicationDetail>
  suspend fun replyToCommunication(detail: CommunicationDetail, text: String): Result<CommunicationDetail>
  /** Aderisce alla circolare ([accept] vero) o dice di non aderire ([accept] falso). */
  suspend fun joinCommunication(detail: CommunicationDetail, accept: Boolean = true): Result<CommunicationDetail>
  suspend fun uploadCommunicationFile(
    detail: CommunicationDetail,
    fileName: String,
    mimeType: String?,
    bytes: ByteArray,
  ): Result<CommunicationDetail>
}

interface MaterialsRepository {
  fun observeMaterials(): Flow<List<MaterialItem>>
  fun observeMaterialsRefreshMetadata(): Flow<RepositoryRefreshMetadata>
  suspend fun refreshMaterials(force: Boolean = false): Result<List<MaterialItem>>
  suspend fun openAsset(item: MaterialItem): Result<MaterialAsset>
  suspend fun queueDownload(item: MaterialItem): Result<MaterialAsset>
}

interface DocumentsRepository {
  fun observeDocuments(): Flow<List<DocumentItem>>
  fun observeSchoolbooks(): Flow<List<SchoolbookCourse>>
  fun observeDocumentsRefreshMetadata(): Flow<RepositoryRefreshMetadata>
  fun observeSchoolbooksRefreshMetadata(): Flow<RepositoryRefreshMetadata>
  suspend fun refreshDocuments(force: Boolean = false): Result<List<DocumentItem>>
  suspend fun openDocument(document: DocumentItem): Result<DocumentAsset>
  suspend fun queueDownload(document: DocumentItem): Result<DocumentAsset>
}

const val MissingSubmission = "L'ultimo invio non risulta ancora sul registro."
const val UnknownJustification = "Non so se la scuola ha ricevuto la giustificazione. Aggiorna le assenze e controlla prima di mandarla di nuovo."
const val UnknownReply = "Non so se la risposta è arrivata. Riapri la circolare e controlla prima di mandarla di nuovo."
const val UnknownFile = "Non so se il file è arrivato. Controlla sul registro prima di mandarlo di nuovo."

const val SentFile = "File mandato. Controlla sul sito che ci sia."
const val WaitingReply = "Testo mandato, ma sul registro la risposta non risulta ancora. Ricontrolla più tardi."

/** L'identità dell'oggetto lega la conferma al singolo tentativo, anche fra due pagine. */
class BoardAttempt(val message: String)

enum class AbsenceCheck(val message: String) {
  SENDING(UnknownJustification), UNKNOWN(UnknownJustification), NOT_FOUND(MissingSubmission),
  WAITING("Richiesta mandata, ma sul registro l'assenza non risulta ancora giustificata. Ricontrolla più tardi."),
  STALE("Aggiorna le assenze prima di giustificare questa voce.")
}

class SubmissionUncertain(
  message: String, cause: Throwable? = null, val registered: CommunicationDetail? = null,
  val absences: List<AbsenceRecord>? = null,
) : Exception(message, cause)

/** Non e' partito niente: il modulo non si riconosce con certezza, o e' solo un collegamento. */
class CompleteOnSite(val url: String) : Exception("Questo modulo non è partito: si completa sul sito.")

interface AbsencesRepository {
  fun observeAbsences(): Flow<List<AbsenceRecord>>
  fun observeAbsencesStuckSince(): Flow<Long?> = flowOf(null)
  suspend fun refreshAbsences(force: Boolean = false): Result<List<AbsenceRecord>>
  suspend fun justifyAbsence(
    record: AbsenceRecord,
    reason: String? = null,
    request: AbsenceJustificationRequest = AbsenceJustificationRequest(absenceId = record.id, reasonText = reason),
  ): Result<List<AbsenceRecord>>
}

data class PortalCookieDto(val name: String, val value: String) {
  override fun toString(): String = "PortalCookieDto(redacted)"
}

interface SchoolYearRepository {
  fun observeSelectedSchoolYear(): Flow<SchoolYearRef>
  fun observeAvailableSchoolYears(): Flow<List<SchoolYearRef>>
  fun observeFallbackEvents(): Flow<SchoolYearFallbackEvent>
  suspend fun selectSchoolYear(year: SchoolYearRef)
  suspend fun selectAutomaticFallback(requested: SchoolYearRef): SchoolYearFallbackEvent?
  suspend fun acknowledgeFallbackEvent(id: String)
}

interface CapabilityResolver {
  fun observeCapabilityMatrix(): Flow<List<FeatureCapability>>
  fun observeCapability(feature: RegistroFeature): Flow<FeatureCapability>
}

interface StatsRepository {
  fun observeStats(): Flow<StatsSnapshot>
  suspend fun refreshStats(force: Boolean = false): Result<StatsSnapshot>
}

interface StudentScoreRepository {
  /** Il punteggio di adesso; null finché non ci sono voti che fanno media. */
  fun observeCurrentScore(): Flow<StudentScoreSnapshot?>
  fun observeSnapshots(): Flow<List<StudentScoreSnapshot>>
  /** Aggiorna i dati e aggiunge il punteggio allo storico; senza voti non c'è niente da aggiungere. */
  suspend fun refreshStudentScore(force: Boolean = false): Result<StudentScoreSnapshot?>
  suspend fun exportCurrentPayload(): Result<String>
  suspend fun importPayload(payload: String): Result<StudentScoreComparison>
}

/**
 * Il file di backup contiene i dati di altri studenti: prima di mescolarli al profilo attivo decide chi importa.
 * [includesActiveStudent] distingue un file fatto quando il backup prendeva tutti gli studenti del telefono.
 */
class OtherStudentBackupException(
  val includesActiveStudent: Boolean,
  val unknownOwner: Boolean = false,
) :
  IllegalStateException("Il backup contiene i dati di un altro studente.")

interface AppBackupRepository {
  /**
   * Captures the owning account before I/O and admits the complete file write with logout.
   * [expectedAuthenticationEpoch] belongs to the action that opened the file picker.
   * [write] performs file I/O only; it must not re-enter account or repository mutations.
   */
  suspend fun exportBackupTo(expectedAuthenticationEpoch: Long, write: suspend (String) -> Unit): Result<Unit>

  /**
   * Reads outside the gate, retaining the account epoch captured before opening the picker.
   * Fails with [OtherStudentBackupException], writing nothing, unless [acceptOtherStudents] says the user agreed.
   */
  suspend fun importBackupFrom(
    expectedAuthenticationEpoch: Long,
    acceptOtherStudents: Boolean = false,
    read: suspend () -> String,
  ): Result<AppBackupImportSummary>

  /** In-memory payload only; file exports must use [exportBackupTo] to retain account ownership. */
  suspend fun exportBackup(): Result<String>
  suspend fun importBackup(payload: String, acceptOtherStudents: Boolean = false): Result<AppBackupImportSummary>
}

@Serializable
data class AppBackupImportSummary(
  val settingsImported: Boolean = false,
  val timetableTemplates: Int = 0,
  val customEvents: Int = 0,
  val seenGrades: Int = 0,
  val subjectGoals: Int = 0,
  val scoreSnapshots: Int = 0,
  val grades: Int = 0,
  val gradeHistory: Int = 0,
  /**
   * Gli anni scolastici a cui appartengono i voti importati.
   *
   * "487 voti" non dimostra niente; "487 voti (2024-2025, 2025-2026)" dimostra che l'anno scorso e'
   * arrivato, che e' l'unico motivo per cui i voti stanno nel backup. Senza questa riga chi importa
   * cambia anno, non li vede subito perche' deve ancora selezionarlo, e conclude che non ha
   * funzionato.
   */
  val gradeSchoolYears: List<String> = emptyList(),
  /** Voti appartenenti a un altro profilo: scritti, ma invisibili con l'account corrente. */
  val skippedForeignStudentGrades: Int = 0,
  val skippedGoals: Int = 0,
)

/** Come si guarda l'agenda: il mese intero o la settimana sulle ore. */
enum class AgendaViewMode {
  MONTH,
  WEEK,
}

/**
 * Le preferenze di vista: come una pagina si e' lasciata l'ultima volta.
 *
 * Separate da [AppSettings] di proposito: non sono impostazioni che si scelgono, sono il segno di
 * come si e' usata l'app. Non vanno nel backup (una settimana ripristinata su un telefono non ha
 * dove mostrarsi) e cambiarle non deve far riemettere il tema a tutta l'app.
 */
interface ViewPreferencesRepository {
  fun observeAgendaViewMode(): Flow<AgendaViewMode>
  suspend fun setAgendaViewMode(mode: AgendaViewMode)
}

data class AppearancePatch(
  val themeMode: ThemeMode? = null,
  val accentMode: AccentMode? = null,
  val customAccentName: String? = null,
  val dynamicColorEnabled: Boolean? = null,
  val amoledEnabled: Boolean? = null,
  val hapticsEnabled: Boolean? = null,
  val glassPreference: Float? = null,
  val updateGlassPreference: Boolean = false,
  val localAppearanceOverrides: Set<String>? = null,
)

interface SettingsRepository {
  fun observeSettings(): Flow<AppSettings>
  fun observeNotificationRuntimeState(): Flow<NotificationRuntimeState>
  suspend fun updateThemeMode(mode: ThemeMode)
  suspend fun updateAccentMode(mode: AccentMode)
  suspend fun updateCustomAccent(name: String)
  suspend fun setDynamicColorEnabled(enabled: Boolean)
  suspend fun setAmoledEnabled(enabled: Boolean)
  suspend fun setHapticsEnabled(enabled: Boolean)
  suspend fun setGlassPreference(preference: Float?)
  suspend fun updateAppearance(patch: AppearancePatch)
  suspend fun setLocalAppearanceOverrides(overrides: Set<String>) {}
  suspend fun setNotificationsEnabled(enabled: Boolean)
  suspend fun setPeriodicSyncEnabled(enabled: Boolean)
  suspend fun updateNotificationPreferences(preferences: NotificationPreferences)
  suspend fun setNotificationCategoryEnabled(channelId: String, enabled: Boolean)
  suspend fun refreshNotificationRuntimeState()
  suspend fun sendTestNotification(): Result<Unit>
  suspend fun sendTestNotificationForChannel(channelId: String): Result<Unit>
  suspend fun updateGatewayBaseUrl(url: String)
  suspend fun refreshLiveTimetable()
  suspend fun ignoreStableUpdateVersion(version: String)

  /** Il colore di una famiglia di materie; null la riporta al default. */
  suspend fun setSubjectColor(key: String, argb: Int?)
  suspend fun resetSubjectColors()
}

@Serializable
data class ProfessorStats(
  val teacherName: String,
  val subjects: List<String>,
  // Presenza (basata sui giorni tipici di insegnamento nel dataset)
  val expectedDays: Int,
  val actualDays: Int,
  val presenceRate: Float,
  val absenceDays: List<String>,
  // Voti (metadati, non valori — uguali per tutti gli studenti)
  val gradeCount: Int,
  val averageGrade: Double?,
  val mostFrequentGradeType: String?,
  // Indice di rigore multi-fattore (0–100, basato su dati oggettivi)
  val strictnessScore: Int,
  val strictnessLabel: String,
  // Fattori del punteggio (mostrati nel dettaglio)
  val evaluationDensity: Float,   // voti per lezione
  val writtenExamRatio: Float,    // frazione di esami scritti
  val avgGradeWeight: Float,      // peso medio dei voti
  val topicCoverageRate: Float,   // frazione di lezioni con argomento firmato
  // Fun stats (dossier segreto)
  val longestPresenceStreakWeeks: Int = 0,
  val favoriteDayOfWeek: Int? = null,  // DayOfWeek.value (1=Lun … 7=Dom)
  val funNickname: String = "",
)
