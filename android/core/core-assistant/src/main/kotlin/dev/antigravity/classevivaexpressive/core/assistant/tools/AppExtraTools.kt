package dev.antigravity.classevivaexpressive.core.assistant.tools

import dev.antigravity.classevivaexpressive.core.assistant.actions.AssistantAction
import dev.antigravity.classevivaexpressive.core.assistant.math.GradeMath
import dev.antigravity.classevivaexpressive.core.domain.model.FeatureCapabilityMode
import dev.antigravity.classevivaexpressive.core.domain.model.SchoolYearRef
import dev.antigravity.classevivaexpressive.core.domain.model.SubjectGoal
import dev.antigravity.classevivaexpressive.core.domain.model.TemplateSlot
import dev.antigravity.classevivaexpressive.core.domain.model.newSlotFingerprint
import dev.antigravity.classevivaexpressive.core.domain.model.overrideFingerprint
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.Args.int
import dev.antigravity.fluidengine.ai.tools.Args.str
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolText
import java.time.DayOfWeek
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject

private const val ACTIONS_OFF = "le azioni nell'app sono disattivate nelle impostazioni: l'utente può farlo a mano"

/** Quale anno scolastico l'app sta leggendo. Uno strumento a parte perche' la conferma vale per tutto lo strumento, e qui non serve. */
class AnnoInUsoTool : AiTool<AssistantToolContext> {
  override val name = "anno_in_uso"
  override val group: AiToolGroup = RegistroToolGroup.APP
  override val description = "Quale anno scolastico l'app sta mostrando e quali sono disponibili. Per passare a un altro anno: anno_scolastico"
  override val parameters = Schema.obj(emptyMap())

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput {
    val selected = ctx.schoolYear.observeSelectedSchoolYear().first()
    val available = ctx.schoolYear.observeAvailableSchoolYears().first()
    return ToolText.output {
      line("anno in uso", selected.label)
      line("anni disponibili", available.joinToString(", ") { it.label })
    }
  }
}

/** Passa a un altro anno scolastico: sempre con una conferma. */
class AnnoScolasticoTool : AiTool<AssistantToolContext> {
  override val name = "anno_scolastico"
  override val group: AiToolGroup = RegistroToolGroup.APP
  override val description = "Passa a un altro anno scolastico (l'app chiede conferma e ricarica tutto). Per sapere solo quale anno è in uso: anno_in_uso"
  override val parameters = Schema.obj(mapOf("seleziona" to Schema.str("l'anno a cui passare, es. 2025-26 o 2025")), required = listOf("seleziona"))
  override val needsConfirmation = true
  override val isAction = true

  private suspend fun target(args: JsonObject, ctx: AssistantToolContext): SchoolYearRef? {
    val raw = args.str("seleziona")?.trim() ?: return null
    val available = ctx.schoolYear.observeAvailableSchoolYears().first()
    val digits = Regex("\\d{4}").find(raw)?.value?.toIntOrNull()
    return available.firstOrNull { it.id == raw || it.label == raw } ?: digits?.let { year -> available.firstOrNull { it.startYear == year } }
  }

  override suspend fun describe(args: JsonObject, ctx: AssistantToolContext): ConfirmationText? =
    target(args, ctx)?.let { ConfirmationText("Passare all'anno ${it.label}?", "L'app ricarica voti, agenda e orario dell'anno scelto.") }

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput {
    if (!ctx.actionsEnabled) return ToolOutput(ACTIONS_OFF)
    val selected = ctx.schoolYear.observeSelectedSchoolYear().first()
    val available = ctx.schoolYear.observeAvailableSchoolYears().first()
    val year = target(args, ctx) ?: return ToolOutput.error("a quale anno? ci sono: ${available.joinToString(", ") { it.label }}")
    if (year == selected) return ToolOutput("l'app sta già mostrando l'anno ${year.label}")
    val result = ctx.actions.perform(AssistantAction.SelectSchoolYear(year))
    return ToolOutput(result.toolText("fatto: ora l'app mostra l'anno ${year.label}"))
  }
}

/** Il pallino del voto nuovo: segnarlo visto e' un gesto dell'app, non tocca il registro. */
class VotoSegnaVistoTool : AiTool<AssistantToolContext> {
  override val name = "voto_segna_visto"
  override val group: AiToolGroup = RegistroToolGroup.APP
  override val description = "Segna come visto un voto nuovo (toglie il pallino nell'app): uno per id, o tutti quelli non ancora visti"
  override val parameters = Schema.obj(mapOf("id" to Schema.str("l'id del voto da voti_elenco; vuoto con tutti=si per segnarli tutti"), "tutti" to Schema.str("si per segnare visti tutti i voti nuovi")))
  override val isAction = true

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput {
    if (!ctx.actionsEnabled) return ToolOutput(ACTIONS_OFF)
    val all = Text.normalize(args.str("tutti").orEmpty()).let { it == "si" || it == "true" || it == "tutti" }
    val grades = ctx.grades.observeGrades().first()
    val seen = ctx.grades.observeSeenGradeStates().first().map { it.gradeId }.toSet()
    if (all) {
      val unseen = grades.filter { it.id !in seen }
      if (unseen.isEmpty()) return ToolOutput("non c'erano voti nuovi da segnare")
      unseen.forEach { ctx.actions.perform(AssistantAction.MarkGradeSeen(it.id, it.subject)) }
      return ToolOutput("fatto: ${unseen.size} voti segnati come visti")
    }
    val id = args.str("id") ?: return ToolOutput.error("dammi l'id del voto, o tutti=si")
    val grade = grades.firstOrNull { it.id == id } ?: return ToolOutput.error("voto \"$id\" non trovato: prendi l'id da voti_elenco")
    if (grade.id in seen) return ToolOutput("quel voto (${grade.subject} ${grade.valueLabel}) era già segnato visto")
    val result = ctx.actions.perform(AssistantAction.MarkGradeSeen(grade.id, "${grade.subject} ${grade.valueLabel}"))
    return ToolOutput(result.toolText("fatto: ${grade.subject} ${grade.valueLabel} segnato visto"))
  }
}

/** Toglie un evento personale dall'agenda: solo i propri, quelli del registro non si toccano. */
class EventoRimuoviTool : AiTool<AssistantToolContext> {
  override val name = "evento_rimuovi"
  override val group: AiToolGroup = RegistroToolGroup.APP
  override val description = "Toglie dall'agenda un evento personale aggiunto dallo studente (per id o per titolo). L'app chiede conferma. Gli impegni del registro non si possono togliere"
  override val parameters = Schema.obj(mapOf("id" to Schema.str("l'id dell'evento, o parole del titolo")), required = listOf("id"))
  override val needsConfirmation = true
  override val isAction = true

  private suspend fun find(args: JsonObject, ctx: AssistantToolContext) = args.str("id")?.let { key ->
    val events = ctx.agenda.observeCustomEvents().first()
    events.firstOrNull { it.id == key } ?: events.filter { Text.matches(key, it.title) }.maxByOrNull { it.date }
  }

  override suspend fun describe(args: JsonObject, ctx: AssistantToolContext): ConfirmationText? =
    find(args, ctx)?.let { ConfirmationText("Togliere dall'agenda?", "${it.title} · ${Dates.label(it.date)}") }

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput {
    if (!ctx.actionsEnabled) return ToolOutput(ACTIONS_OFF)
    val event = find(args, ctx) ?: return ToolOutput.error("evento personale non trovato: guarda eventi_personali (gli impegni del registro non si tolgono)")
    val result = ctx.actions.perform(AssistantAction.RemoveCustomEvent(event.id, event.title))
    return ToolOutput(result.toolText("fatto: \"${event.title}\" tolto dall'agenda"))
  }
}

class ObiettivoRimuoviTool : AiTool<AssistantToolContext> {
  override val name = "obiettivo_rimuovi"
  override val group: AiToolGroup = RegistroToolGroup.APP
  override val description = "Toglie l'obiettivo di media salvato per una materia. L'app chiede conferma. Se la materia ne ha più d'uno serve il periodo"
  override val parameters = Schema.obj(mapOf("materia" to Schema.str("nome della materia"), "periodo" to Schema.str("il codice del periodo, o anno; vuoto se la materia ha un obiettivo solo")), required = listOf("materia"))
  override val needsConfirmation = true
  override val isAction = true

  /**
   * L'obiettivo da togliere col nome del suo periodo, oppure perché non si sa quale. Mai il primo che capita. La conferma e
   * l'esecuzione cercano due volte, quindi vale solo il codice: «corrente» o «ultimo», fra l'una e l'altra, possono
   * diventare un altro periodo.
   */
  private class Found(val goal: SubjectGoal?, val period: String, val problem: String = "")

  private suspend fun find(args: JsonObject, ctx: AssistantToolContext): Found {
    val raw = args.str("materia") ?: return Found(null, "", "materia mancante")
    val all = ctx.grades.observeSubjectGoals().first()
    val known = ctx.grades.observeSubjects().first().map { it.description } + ctx.grades.observeGrades().first().map { it.subject }
    val matches = Subjects.candidates(raw, all.map { it.subject } + known)
    if (matches.size > 1) return Found(null, "", "Quale materia? Scegli tra ${matches.joinToString()}.")
    val subject = matches.singleOrNull()?.takeIf { name -> all.any { it.subject == name } }
      ?: return Found(null, "", "nessun obiettivo salvato per quella materia: guarda obiettivi")
    val periods = ctx.grades.observePeriods().first()
    fun label(goal: SubjectGoal) = goal.periodCode?.let { code -> periods.firstOrNull { it.code == code }?.label ?: code } ?: "tutto l'anno"
    val goals = all.filter { it.subject == subject }
    val asked = args.str("periodo")?.takeIf(String::isNotBlank)
    val goal = when {
      asked == null -> goals.singleOrNull()
      // «Anno» e' tutto l'anno, ma se un periodo si chiama proprio cosi' non si sa quale dei due.
      isWholeYear(asked) -> goals.singleOrNull { it.periodCode == null || it.periodCode.equals(asked.trim(), ignoreCase = true) }
      // Prima il codice scritto uguale: se il registro ne avesse due diversi solo per le maiuscole, «q2» non e' «Q2».
      goals.any { it.periodCode == asked.trim() } -> goals.first { it.periodCode == asked.trim() }
      else -> goals.singleOrNull { it.periodCode.equals(asked.trim(), ignoreCase = true) }
    }
    return if (goal != null) Found(goal, label(goal))
    else Found(null, "", "per $subject ci sono questi obiettivi: ${goals.joinToString { "${it.periodCode ?: "anno"} (${label(it)}): ${GradeMath.format(it.targetAverage)}" }}. Indica il codice del periodo, o anno")
  }

  override suspend fun describe(args: JsonObject, ctx: AssistantToolContext): ConfirmationText? = find(args, ctx).let { found ->
    found.goal?.let { ConfirmationText("Togliere l'obiettivo?", "${it.subject}, ${found.period}: media ${GradeMath.format(it.targetAverage)}") }
  }

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput {
    if (!ctx.actionsEnabled) return ToolOutput(ACTIONS_OFF)
    val found = find(args, ctx)
    val goal = found.goal ?: return ToolOutput.error(found.problem)
    val result = ctx.actions.perform(AssistantAction.RemoveGoal(goal.subject, goal.periodCode, found.period.takeIf { goal.periodCode != null }))
    return ToolOutput(result.toolText("fatto: obiettivo di ${goal.subject} (${found.period}) rimosso"))
  }
}

/**
 * Corregge una casella dell'orario che l'app ha imparato sbagliata. Resta sul telefono: il registro
 * non espone l'orario ufficiale a tutte le scuole, e l'app lo ricostruisce dalle lezioni firmate.
 */
class OrarioModificaTool : AiTool<AssistantToolContext> {
  override val name = "orario_modifica"
  override val group: AiToolGroup = RegistroToolGroup.APP
  override val description = "Corregge una casella dell'orario settimanale appreso dall'app (giorno + ora → materia, docente, aula). Vale solo dentro l'app, non cambia il registro. Chiede conferma"
  override val parameters = Schema.obj(
    mapOf(
      "giorno" to Schema.str("il giorno della settimana (lunedi, martedi, ...)"),
      "ora" to Schema.str("l'ora di inizio come compare nell'orario, es. 08:00"),
      "materia" to Schema.str("la materia giusta"),
      "docente" to Schema.str("il docente (facoltativo)"),
      "aula" to Schema.str("l'aula (facoltativa)"),
      "durata_minuti" to Schema.int("la durata in minuti (default: quella della casella, o 60)", 15, 240),
    ),
    required = listOf("giorno", "ora", "materia"),
  )
  override val needsConfirmation = true
  override val isAction = true

  private fun weekday(raw: String?): DayOfWeek? = when (Text.normalize(raw.orEmpty()).trim('\'')) {
    "lunedi" -> DayOfWeek.MONDAY
    "martedi" -> DayOfWeek.TUESDAY
    "mercoledi" -> DayOfWeek.WEDNESDAY
    "giovedi" -> DayOfWeek.THURSDAY
    "venerdi" -> DayOfWeek.FRIDAY
    "sabato" -> DayOfWeek.SATURDAY
    "domenica" -> DayOfWeek.SUNDAY
    else -> null
  }

  private class Plan(val fingerprint: String, val slot: TemplateSlot, val what: String)

  private suspend fun plan(args: JsonObject, ctx: AssistantToolContext): Plan? {
    val day = weekday(args.str("giorno")) ?: return null
    val time = args.str("ora")?.takeIf { Regex("^\\d{1,2}:\\d{2}$").matches(it) }?.padStart(5, '0') ?: return null
    val subject = args.str("materia") ?: return null
    val template = ctx.lessons.observeTimetableTemplate().first().withOverridesApplied()
    val existing = template.slots.firstOrNull { it.dayOfWeek == day.value && it.time == time }
    val slot = TemplateSlot(
      dayOfWeek = day.value,
      time = time,
      endTime = existing?.endTime,
      durationMinutes = args.int("durata_minuti") ?: existing?.durationMinutes ?: 60,
      subject = subject,
      teacher = args.str("docente") ?: existing?.teacher,
      room = args.str("aula") ?: existing?.room,
      confidence = 1f,
      sampleCount = existing?.sampleCount ?: 0,
      confirmed = true,
    )
    val what = "${Dates.longDay(day)} $time: ${existing?.subject?.let { "$it → " } ?: ""}$subject"
    val fingerprint = existing?.let(template::overrideFingerprint) ?: template.newSlotFingerprint(slot)
    return Plan(fingerprint, slot, what)
  }

  override suspend fun describe(args: JsonObject, ctx: AssistantToolContext): ConfirmationText? =
    plan(args, ctx)?.let { ConfirmationText("Correggere l'orario?", it.what) }

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput {
    if (!ctx.actionsEnabled) return ToolOutput(ACTIONS_OFF)
    val plan = plan(args, ctx) ?: return ToolOutput.error("servono giorno (lunedi...), ora (hh:mm) e materia")
    val result = ctx.actions.perform(AssistantAction.SaveSlotOverride(plan.fingerprint, plan.slot, plan.what))
    return ToolOutput(result.toolText("fatto: orario corretto (${plan.what}). Vale solo nell'app"))
  }
}

/**
 * Cosa questa scuola espone davvero. Il registro non e' uguale per tutti: dire "non ci sono
 * materiali" quando la scuola non li pubblica affatto e' una risposta sbagliata.
 */
class FunzioniDisponibiliTool : AiTool<AssistantToolContext> {
  override val name = "funzioni_disponibili"
  override val group: AiToolGroup = RegistroToolGroup.APP
  override val description = "Quali funzioni del registro questa scuola espone davvero (voti, agenda, bacheca, materiali, documenti...) e quali no. Da usare quando una sezione risulta sempre vuota"
  override val parameters = Schema.obj(emptyMap())

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput {
    val matrix = ctx.capabilities.observeCapabilityMatrix().first()
    if (matrix.isEmpty()) return ToolOutput("l'app non ha ancora capito cosa espone questa scuola: succede prima del primo accesso completo")
    val (ok, off) = matrix.partition { it.enabled && it.mode != FeatureCapabilityMode.UNSUPPORTED }
    return ToolText.output {
      line("disponibili", ok.joinToString(", ") { it.label.ifBlank { it.feature.name.lowercase() } })
      if (off.isNotEmpty()) {
        line("non disponibili in questa scuola", off.joinToString(", ") { it.label.ifBlank { it.feature.name.lowercase() } })
        off.mapNotNull { c -> c.detail?.takeIf { it.isNotBlank() }?.let { "${c.label.ifBlank { c.feature.name.lowercase() }}: $it" } }.take(5).forEach { line(it) }
      }
      line("nota", "se una sezione è fra le non disponibili, è vuota per la scuola, non per un errore dell'app")
    }
  }
}

fun appExtraTools(): List<AiTool<AssistantToolContext>> = listOf(
  AnnoInUsoTool(), AnnoScolasticoTool(), VotoSegnaVistoTool(), EventoRimuoviTool(), ObiettivoRimuoviTool(), OrarioModificaTool(), FunzioniDisponibiliTool(),
)
