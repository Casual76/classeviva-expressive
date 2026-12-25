package dev.antigravity.classevivaexpressive.core.assistant.tools

import dev.antigravity.classevivaexpressive.core.assistant.actions.AssistantActionSink
import dev.antigravity.classevivaexpressive.core.assistant.attachments.AttachmentReader
import dev.antigravity.classevivaexpressive.core.assistant.math.GradeMath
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
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectGoal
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

  /**
   * I periodi in ordine, per nominarli. Se il registro ne chiama due «Quadrimestre» il nome porta il numero, o una risposta
   * non dice quale. I voti si dividono invece con l'elenco com'e' arrivato, che ha gli stessi nomi scritti sui voti.
   */
  internal suspend fun namedPeriods(): List<Period> {
    val periods = grades.observePeriods().first().sortedBy { it.order }
    return periods.mapIndexed { index, period ->
      if (periods.count { it.name.equals(period.name, ignoreCase = true) } == 1) period
      else period.copy(label = "${index + 1}° ${period.name}")
    }
  }

  /** Il periodo su cui si apre Voti: quello di oggi o, fra un periodo e l'altro, l'ultimo iniziato. */
  suspend fun currentPeriod(): Period? {
    val periods = namedPeriods()
    val code = selectCurrentPeriodCode(periods, null, today)
    return periods.firstOrNull { it.code == code }
  }

  /** Un periodo come lo dice lo studente: "primo", "1", "trimestre", il codice, l'etichetta. */
  suspend fun matchPeriod(query: String?): Period? {
    val raw = query?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val periods = namedPeriods()
    val normalized = Text.normalize(raw)
    if (normalized == "corrente" || normalized == "attuale" || normalized == "questo") return currentPeriod()
    periods.firstOrNull { Text.normalize(it.code) == normalized || Text.normalize(it.label) == normalized }?.let { return it }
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
    if (ordinal != null) return periods.getOrNull(ordinal - 1)
    return periods.firstOrNull { Text.matches(normalized, it.label) || Text.matches(normalized, it.description) }
  }
}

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

/** «tutto l'anno» detto a parole e' il periodo vuoto, non uno che manca. */
internal fun isWholeYear(asked: String?): Boolean =
  asked == null || Text.normalize(asked).let { it.endsWith("anno") || it.startsWith("annual") }

/** Il periodo di un obiettivo com'e' chiamato in Voti; null se vale per tutto l'anno. */
internal fun SubjectGoal.periodName(periods: List<Period>): String? =
  periodCode?.let { code -> periods.firstOrNull { it.code == code }?.name ?: code }

/**
 * L'obiettivo da leggere accanto alla media di [asked] (null: tutto l'anno). Se manca vale quello annuale, o quello del
 * periodo in corso accanto alla media dell'anno, e lo dice. Uno di un altro periodo non c'entra con questa media.
 */
internal fun List<SubjectGoal>.textFor(subject: String, asked: Period?, current: Period?): String? {
  val own = filter { Text.normalize(it.subject) == Text.normalize(subject) }
  own.firstOrNull { it.periodCode == asked?.code }?.let { return GradeMath.format(it.targetAverage) }
  val other = own.firstOrNull { it.periodCode == if (asked == null) current?.code else null } ?: return null
  return "${GradeMath.format(other.targetAverage)} (${if (asked == null) current?.name else "tutto l'anno"})"
}
