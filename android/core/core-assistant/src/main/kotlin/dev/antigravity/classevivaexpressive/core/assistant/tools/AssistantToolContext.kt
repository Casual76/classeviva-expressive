package dev.antigravity.classevivaexpressive.core.assistant.tools

import dev.antigravity.classevivaexpressive.core.assistant.actions.AssistantActionSink
import dev.antigravity.classevivaexpressive.core.assistant.attachments.AttachmentReader
import dev.antigravity.classevivaexpressive.core.domain.model.AbsencesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.AgendaRepository
import dev.antigravity.classevivaexpressive.core.domain.model.CapabilityResolver
import dev.antigravity.classevivaexpressive.core.domain.model.CommunicationsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DashboardRepository
import dev.antigravity.classevivaexpressive.core.domain.model.DocumentsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.GradesRepository
import dev.antigravity.classevivaexpressive.core.domain.model.HomeworkRepository
import dev.antigravity.classevivaexpressive.core.domain.model.LessonsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.MaterialsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.Period
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRepository
import dev.antigravity.classevivaexpressive.core.domain.model.SettingsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StatsRepository
import dev.antigravity.classevivaexpressive.core.domain.model.StudentScoreRepository
import dev.antigravity.classevivaexpressive.core.domain.model.filterGradesByPeriod
import dev.antigravity.classevivaexpressive.core.domain.model.selectCurrentPeriodCode
import dev.antigravity.classevivaexpressive.core.domain.usecase.PredictiveTimetableUseCase
import dev.antigravity.fluidengine.ai.provider.ModelCapabilities
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.first

/**
 * Cosa un tool puo' toccare mentre gira: i repository del registro (che leggono da Room, quindi
 * anche offline), l'ora, le azioni. Costruito per ogni domanda dal runtime, con le capacita' del
 * modello profondo che decidono come restituire un allegato.
 */
class AssistantToolContext(
  val grades: GradesRepository,
  val agenda: AgendaRepository,
  val homework: HomeworkRepository,
  val lessons: LessonsRepository,
  val communications: CommunicationsRepository,
  val absences: AbsencesRepository,
  val stats: StatsRepository,
  val studentScore: StudentScoreRepository,
  val materials: MaterialsRepository,
  val documents: DocumentsRepository,
  val dashboard: DashboardRepository,
  val settings: SettingsRepository,
  val timetable: PredictiveTimetableUseCase,
  val schoolYear: SchoolYearRepository,
  /** Cosa questa scuola espone davvero: il registro non e' uguale per tutti. */
  val capabilities: CapabilityResolver,
  val attachments: AttachmentReader,
  val zone: ZoneId,
  val today: LocalDate,
  val actionsEnabled: Boolean,
  val actions: AssistantActionSink,
  /** Cosa il modello profondo del provider in uso sa prendere: decide la forma di un allegato. */
  val deepCapabilities: ModelCapabilities,
  val schoolData: dev.antigravity.classevivaexpressive.core.domain.model.SchoolDataAccess? = null,
  val auth: dev.antigravity.classevivaexpressive.core.domain.model.AuthRepository? = null,
) {
  /** Set only from the signature-checked provider RemoteCall; never model arguments. */
  internal var sourceProofCaller: String? = null

  private val traceList = java.util.Collections.synchronizedList(mutableListOf<AssistantToolTrace>())

  /** Le chiamate agli strumenti di questa domanda, nell'ordine in cui sono finite. */
  val traces: List<AssistantToolTrace> get() = synchronized(traceList) { traceList.toList() }

  fun trace(trace: AssistantToolTrace) {
    traceList += trace
  }

  /** Il periodo su cui si apre Voti: quello di oggi o, fra un periodo e l'altro, l'ultimo iniziato. */
  suspend fun currentPeriod(): Period? {
    val periods = grades.observePeriods().first()
    val code = selectCurrentPeriodCode(periods, null, today)
    return periods.singleOrNull { it.code.isNotBlank() && it.code == code }
  }

  /** Un periodo come lo dice lo studente: "primo", "1", "trimestre", il codice, l'etichetta. */
  suspend fun matchPeriod(query: String?): Period? {
    val raw = query?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val periods = grades.observePeriods().first().sortedBy { it.order }
    val normalized = Text.normalize(raw)
    if (isCurrentPeriod(raw)) return currentPeriod()
    fun unique(p: Period?): Period? = p?.takeIf { candidate ->
      candidate.code.isNotBlank() && periods.count { it.code == candidate.code } == 1
    }
    val exact = periods.filter { Text.normalize(it.code) == normalized || Text.normalize(it.label) == normalized }
    if (exact.isNotEmpty()) return unique(exact.singleOrNull())
    // Il numero vale anche accanto ad altre parole: se il registro scrive «SECONDO QUADRIMESTRE», «2° quadrimestre»
    // finiva sul primo, che ha la stessa parola.
    val number = normalized.split(" ").firstNotNullOfOrNull { it.toIntOrNull() ?: romanNumbers[it] }
    val ordinal = when {
      normalized.startsWith("prim") -> 1
      normalized.startsWith("second") -> 2
      normalized.startsWith("terz") -> 3
      normalized.startsWith("ultim") || normalized.startsWith("final") -> periods.size
      else -> number
    }
    if (ordinal != null) return unique(periods.getOrNull(ordinal - 1))
    return unique(periods.singleOrNull { Text.matches(normalized, it.label) || Text.matches(normalized, it.description) })
  }
}

/** Il periodo di oggi: domani puo' essere un altro. */
internal fun isCurrentPeriod(period: String): Boolean = Text.normalize(period) in setOf("corrente", "attuale", "questo")

/** «Tutto l'anno» detto a parole: vuol dire senza periodo, non un periodo che non si trova. */
internal fun isWholeYear(period: String): Boolean =
  Text.normalize(period) in setOf("anno", "annuale", "tutto l'anno", "tutto l anno")

private val romanNumbers = mapOf("i" to 1, "ii" to 2, "iii" to 3)

/**
 * I voti di un periodo, gli stessi della pagina Voti: quello scritto sul voto vale piu' della sua data. Di un periodo
 * che il registro non elenca resta il codice: non deve diventare tutto l'anno.
 */
internal fun List<Grade>.ofPeriod(code: String, periods: List<Period>): List<Grade> =
  if (periods.any { it.code == code }) filterGradesByPeriod(this, periods, code) else filter { it.periodCode == code }

/** Il nome che il registro da' al periodo. */
internal val Period.name: String get() = label.ifBlank { description }

/** Il periodo di cui parla una risposta: «corrente» da solo non dice quale. */
internal suspend fun AssistantToolContext.periodName(asked: String?): String = matchPeriod(asked)?.name ?: "tutto l'anno"
