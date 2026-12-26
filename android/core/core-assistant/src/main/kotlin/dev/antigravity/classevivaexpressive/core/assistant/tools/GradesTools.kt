package dev.antigravity.classevivaexpressive.core.assistant.tools

import dev.antigravity.classevivaexpressive.core.assistant.math.GradeMath
import dev.antigravity.classevivaexpressive.core.domain.model.Grade
import dev.antigravity.classevivaexpressive.core.domain.model.averageValue
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.Args.double
import dev.antigravity.fluidengine.ai.tools.Args.int
import dev.antigravity.fluidengine.ai.tools.Args.str
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.ai.tools.ToolText
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject

/** Il tetto di un elenco lungo: sotto a quello dell'orchestratore, sopra al default dei tool. */
private const val LONG_LIST_CHARS = 3_800

/** I voti filtrati come li chiede il modello: materia (con nome risolto), periodo, intervallo di date. */
internal suspend fun AssistantToolContext.filteredGrades(
  subjectArg: String?,
  periodArg: String?,
  from: String?,
  to: String?,
): Triple<List<Grade>, String?, String?> {
  val all = grades.observeGrades().first()
  val names = (all.map { it.subject } + grades.observeSubjects().first().map { it.description }).distinct()
  val subject = Subjects.match(subjectArg, names)
  if (subjectArg != null && subject == null) {
    // Un errore che si corregge da solo: il modello riprova col nome giusto invece di rispondere
    // "non ho trovato la materia", che dall'altra parte suona come "quella materia non esiste".
    return Triple(emptyList(), null, "materia \"$subjectArg\" non trovata. Le materie del registro sono: ${names.sorted().joinToString(", ")}. Riprova con uno di questi nomi.")
  }
  val period = matchPeriod(periodArg)
  if (periodArg != null && period == null) return Triple(emptyList(), subject, "periodo \"$periodArg\" non trovato")
  var list = all
  if (subject != null) list = list.filter { Text.normalize(it.subject) == Text.normalize(subject) }
  if (period != null) list = list.ofPeriod(period.code, grades.observePeriods().first())
  if (from != null || to != null) {
    val range = Dates.range(from, to ?: if (from != null) "oggi" else null, today, defaultDays = 0)
    list = list.filter { grade -> Dates.parseAppDate(grade.date)?.let { it in range } == true }
  }
  return Triple(list.sortedByDescending { it.date }, subject, null)
}

class VotiElencoTool : AiTool<AssistantToolContext> {
  override val name = "voti_elenco"
  override val group: AiToolGroup = RegistroToolGroup.VOTI
  override val description = "I voti presi, dal più recente: per materia, periodo o intervallo di date; con l'id per aprirne il dettaglio"
  override val parameters = Schema.obj(
    mapOf(
      "materia" to Schema.str("nome della materia (anche abbreviato), vuoto per tutte"),
      "periodo" to Schema.str("primo, secondo, corrente, o il codice; vuoto per tutto l'anno"),
      "da" to Schema.str("data di inizio (aaaa-mm-gg, oggi, ieri, lunedi...)"),
      "a" to Schema.str("data di fine"),
      "ultimi" to Schema.int("quanti voti al massimo (default 20)", 1, 60),
    ),
  )

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput {
    val (grades, subject, error) = ctx.filteredGrades(args.str("materia"), args.str("periodo"), args.str("da"), args.str("a"))
    if (error != null) return ToolOutput.error(error)
    val limit = args.int("ultimi") ?: 20
    return ToolText.output(maxChars = LONG_LIST_CHARS) {
      line("materia", subject ?: "tutte")
      line("voti trovati", grades.size)
      if (grades.isEmpty()) line("nessun voto con questi filtri: prova senza materia o senza periodo, oppure guarda `materie` per i nomi")
      line("ogni riga: data · materia · voto (tipo) · argomento del voto · nota del docente · id")
      grades.take(limit).forEach { line(it.toolLine(withSubject = subject == null)) }
      if (grades.size > limit) line("… altri ${grades.size - limit} voti più vecchi: rialza \"ultimi\" o restringi le date")
    }
  }
}

class VotiMediaTool : AiTool<AssistantToolContext> {
  override val name = "voti_media"
  override val group: AiToolGroup = RegistroToolGroup.VOTI
  override val description = "La media dei voti come la mostra l'app: generale e per materia, o di una materia (anche semplice e ponderata, minimo, massimo, ultimo), in un periodo"
  override val parameters = Schema.obj(
    mapOf(
      "materia" to Schema.str("nome della materia, vuoto per la media generale con il dettaglio per materia"),
      "periodo" to Schema.str("primo, secondo, corrente, o il codice; vuoto per tutto l'anno"),
    ),
  )

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput {
    val (grades, subject, error) = ctx.filteredGrades(args.str("materia"), args.str("periodo"), null, null)
    if (error != null) return ToolOutput.error(error)
    if (grades.isEmpty()) return ToolOutput("nessun voto${subject?.let { " in $it" } ?: ""} nel periodo richiesto")
    val requestedCode = ctx.matchPeriod(args.str("periodo"))?.code
    val goals = ctx.grades.observeSubjectGoals().first().filter { it.periodCode == requestedCode }
    val overall = GradeMath.summary(grades)
    val shown = if (subject == null) GradeMath.overallAverage(grades) else GradeMath.subjectAverage(grades)
    val period = ctx.periodName(args.str("periodo"))
    return ToolText.output {
      line("periodo", period)
      if (subject == null) {
        val summary = GradeMath.summary(grades)
        line("media generale (come nell'app: la media delle materie)", GradeMath.format(shown))
        line("media semplice dei voti, senza pesi", GradeMath.format(summary.simple))
        if (summary.weightedDiffers) line("media generale ponderata col peso dei voti", GradeMath.format(summary.weighted))
        line("voti che fanno media", "${summary.counted} su ${summary.count}")
        line("insufficienze", summary.insufficient)
        blank()
        line("per materia (media come nell'app · n. voti · ultimo):")
        grades.groupBy { it.subject }.toSortedMap().forEach { (name, list) ->
          val s = GradeMath.summary(list)
          val goal = goals.firstOrNull { Text.normalize(it.subject) == Text.normalize(name) }
          line("$name: ${GradeMath.format(GradeMath.subjectAverage(list))} · ${s.counted} · ultimo ${GradeMath.format(s.last)}" + (goal?.let { " · obiettivo ${GradeMath.format(it.targetAverage)}" } ?: ""))
        }
      } else {
        val summary = GradeMath.summary(grades)
        line("materia", subject)
        line("media (come nell'app)", GradeMath.format(shown))
        line("media semplice, senza pesi", GradeMath.format(summary.simple))
        if (summary.weightedDiffers) line("media ponderata col peso dei voti", GradeMath.format(summary.weighted))
        line("voti", "${summary.counted} che fanno media su ${summary.count}")
        line("minimo", GradeMath.format(summary.min))
        line("massimo", GradeMath.format(summary.max))
        line("ultimo voto", GradeMath.format(summary.last))
        line("insufficienze", summary.insufficient)
        goals.firstOrNull { Text.normalize(it.subject) == Text.normalize(subject) }?.let { line("obiettivo salvato", GradeMath.format(it.targetAverage)) }
        blank()
        line("ultimi voti:")
        grades.take(6).forEach { line(it.toolLine(withSubject = false)) }
      }
    }.withCard(
      // W5-B · La media (generale o della materia) anche come scheda `school/average`.
      shown?.let { average ->
        SchoolToolCards.average(
          subject = subject ?: "Media generale",
          average = average,
          // Il periodo solo se richiesto, col nome del registro (mai il codice grezzo).
          period = period.takeIf { args.str("periodo") != null },
          gradesCount = overall.counted,
        )
      },
    )
  }
}

class VotiAndamentoTool : AiTool<AssistantToolContext> {
  override val name = "voti_andamento"
  override val group: AiToolGroup = RegistroToolGroup.VOTI
  override val description = "Come sta andando ogni materia nel tempo: la media della prima metà dei voti contro quella della seconda, con il miglioramento o il peggioramento, tutte le materie insieme e ordinate. È lo strumento per \"quale materia è migliorata di più\", \"dove sto peggiorando\", \"com'è andato l'anno\""
  override val parameters = Schema.obj(
    mapOf(
      "materia" to Schema.str("una sola materia; vuoto (consigliato) per il confronto fra tutte"),
      "periodo" to Schema.str("primo, secondo, corrente; vuoto per tutto l'anno"),
      "minimo" to Schema.int("quanti voti servono per giudicare una materia (default 4)", 2, 20),
    ),
  )

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput {
    val (grades, subject, error) = ctx.filteredGrades(args.str("materia"), args.str("periodo"), null, null)
    if (error != null) return ToolOutput.error(error)
    if (grades.isEmpty()) return ToolOutput("nessun voto nel periodo richiesto")
    val minimum = args.int("minimo") ?: 4
    val perSubject = grades.groupBy { it.subject }
    val trends = perSubject.mapNotNull { (name, list) -> GradeMath.trend(list, minimum)?.let { name to it } }
      .sortedByDescending { it.second.delta }
    val thin = perSubject.filterKeys { name -> trends.none { it.first == name } }
    return ToolText.output(maxChars = LONG_LIST_CHARS) {
      line("periodo", args.str("periodo") ?: "tutto l'anno")
      line("materie giudicabili", "${trends.size} (almeno $minimum voti che fanno media)")
      GradeMath.trend(grades, minimum)?.let {
        line("in generale", "prima metà ${GradeMath.format(it.first)} → seconda ${GradeMath.format(it.second)} (${signed(it.delta)})")
      }
      if (trends.isNotEmpty()) {
        blank()
        line("dal miglioramento maggiore al peggioramento (media prima metà → seconda metà):")
        trends.forEach { (name, t) ->
          line("$name: ${GradeMath.format(t.first)} → ${GradeMath.format(t.second)} · ${signed(t.delta)} · ${t.counted} voti (${t.firstCount}+${t.secondCount})")
        }
      }
      if (thin.isNotEmpty()) {
        blank()
        line("troppo pochi voti per dire come vanno: " + thin.entries.sortedBy { it.key }.joinToString(", ") { "${it.key} (${GradeMath.summary(it.value).counted})" })
      }
      if (subject != null) {
        blank()
        line("voti di $subject in ordine di data:")
        grades.sortedBy { it.date }.forEach { line(it.toolLine(withSubject = false)) }
      }
    }
  }

  private fun signed(delta: Double): String = (if (delta > 0) "+" else "") + GradeMath.format(delta)
}

class VotiServeTool : AiTool<AssistantToolContext> {
  override val name = "voti_serve"
  override val group: AiToolGroup = RegistroToolGroup.VOTI
  override val description = "Che voto serve al prossimo compito perché la media di una materia arrivi a un obiettivo (calcolo fatto dall'app)"
  override val parameters = Schema.obj(
    mapOf(
      "materia" to Schema.str("nome della materia"),
      "obiettivo" to Schema.str("la media da raggiungere, es. 6 o 7.5"),
      "periodo" to Schema.str("primo, secondo, corrente; vuoto per tutto l'anno"),
      "peso" to Schema.str("peso del prossimo voto, 1 per intero, 0.5 o 50 per metà"),
    ),
    required = listOf("materia", "obiettivo"),
  )

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput {
    val target = args.double("obiettivo") ?: return ToolOutput.error("obiettivo mancante")
    val rawWeight = args.double("peso") ?: if ("peso" in args) return ToolOutput.error("peso non valido") else 1.0
    if (!rawWeight.isFinite() || rawWeight <= 0.0) return ToolOutput.error("il peso deve essere maggiore di zero")
    val weight = if (rawWeight > 5.0) rawWeight / 100.0 else rawWeight
    val (grades, subject, error) = ctx.filteredGrades(args.str("materia"), args.str("periodo"), null, null)
    if (error != null) return ToolOutput.error(error)
    if (subject == null) return ToolOutput.error("serve la materia")
    if (grades.none { it.averageValue() != null }) return ToolOutput("nessun voto che fa media in $subject: il prossimo la farà da solo")
    val summary = GradeMath.summary(grades)
    val average = GradeMath.subjectAverage(grades) ?: return ToolOutput("nessun voto che fa media in $subject: il prossimo la farà da solo")
    val needed = GradeMath.neededForWeighted(grades, target, weight) ?: return ToolOutput.error("il peso deve essere maggiore di zero")
    val period = ctx.periodName(args.str("periodo"))
    return ToolText.output {
      line("materia", subject)
      line("periodo", period)
      line("media attuale (come nell'app)", GradeMath.format(average))
      line("obiettivo", GradeMath.format(target))
      line("voto necessario al prossimo (peso ${GradeWeights.format(weight)})", GradeMath.formatMinimum(needed))
      if (summary.weightedDiffers) line("con la media semplice, senza pesi", "media ${GradeMath.format(summary.simple)}, voto necessario ${GradeMath.formatMinimum(GradeMath.neededForSimple(grades, target))}")
      when {
        average >= target - 1e-9 -> line("nota", "la media è già all'obiettivo: basta non scendere")
        needed <= 10.0 + 1e-9 -> line("nota", "ci si arriva con un voto solo")
        else -> {
          line("nota", "un voto solo non basta (servirebbe ${GradeMath.format(needed)})")
          listOf(7.0, 8.0, 9.0, 10.0).forEach { v ->
            GradeMath.countNeededWeighted(grades, target, v, weight)?.let { count -> line("con voti da ${GradeMath.format(v)}", "ne servono $count di fila") }
          }
        }
      }
    }
  }
}

class VotiDettaglioTool : AiTool<AssistantToolContext> {
  override val name = "voti_dettaglio"
  override val group: AiToolGroup = RegistroToolGroup.VOTI
  override val description = "Tutto di un voto dato il suo id: materia, valore, tipo, peso, data, descrizione, note del docente, modifiche"
  override val parameters = Schema.obj(mapOf("id" to Schema.str("l'id del voto, da voti_elenco")), required = listOf("id"))

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput {
    val id = args.str("id") ?: return ToolOutput.error("id mancante")
    val grade = ctx.grades.observeGrades().first().firstOrNull { it.id == id } ?: return ToolOutput.error("voto $id non trovato")
    val text = ToolText.build {
      line("id", grade.id)
      line("materia", grade.subject)
      line("voto", grade.valueLabel + (grade.numericValue?.let { " (${GradeMath.format(it)})" } ?: " (senza valore numerico)"))
      line("tipo", grade.type)
      line("peso", GradeWeights.format(GradeWeights.effective(grade)))
      line("data", Dates.label(grade.date))
      line("periodo", grade.period ?: grade.periodCode)
      line("docente", grade.teacher)
      line("descrizione", grade.description)
      line("note del docente", grade.notes)
      if (grade.history.isNotEmpty()) {
        blank()
        line("modifiche registrate", grade.history.size)
        grade.history.take(3).forEach { line("- ${it.valueLabel} il ${Dates.label(it.date)}${it.description?.let { d -> " · $d" } ?: ""}") }
      }
    }
    return ToolOutput(
      text = text,
      result = SchoolToolCards.grade(grade)?.let { ToolResultDetails(ToolOutcome.COMPLETED, card = it) },
    )
  }
}

class MaterieTool : AiTool<AssistantToolContext> {
  override val name = "materie"
  override val group: AiToolGroup = RegistroToolGroup.VOTI
  override val description = "Le materie dell'anno con i docenti, quanti voti hanno e la media"
  override val parameters = Schema.obj(emptyMap())

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput {
    val subjects = ctx.grades.observeSubjects().first().sortedBy { it.order }
    val grades = ctx.grades.observeGrades().first()
    if (subjects.isEmpty() && grades.isEmpty()) return ToolOutput("nessuna materia nel registro (dati non ancora sincronizzati?)")
    return ToolText.output {
      val names = if (subjects.isNotEmpty()) subjects.map { it.description to it.teachers } else grades.map { it.subject }.distinct().map { it to emptyList() }
      names.forEach { (name, teachers) ->
        val own = grades.filter { Text.normalize(it.subject) == Text.normalize(name) }
        val teacherLabel = teachers.ifEmpty { own.mapNotNull { it.teacher }.distinct() }.joinToString(", ")
        line("$name: ${own.size} voti, media ${GradeMath.format(GradeMath.subjectAverage(own))}" + (if (teacherLabel.isNotBlank()) " · $teacherLabel" else ""))
      }
    }
  }
}

class ObiettiviTool : AiTool<AssistantToolContext> {
  override val name = "obiettivi"
  override val group: AiToolGroup = RegistroToolGroup.VOTI
  override val description = "Gli obiettivi di media salvati per materia, con la media attuale e la distanza"
  override val parameters = Schema.obj(emptyMap())

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput {
    val goals = ctx.grades.observeSubjectGoals().first()
    if (goals.isEmpty()) return ToolOutput("nessun obiettivo salvato (si aggiunge con obiettivo_salva, se le azioni sono attive)")
    val grades = ctx.grades.observeGrades().first()
    val periods = ctx.grades.observePeriods().first()
    return ToolText.output {
      goals.forEach { goal ->
        val ofSubject = grades.filter { Text.normalize(it.subject) == Text.normalize(goal.subject) }
        val own = goal.periodCode?.let { ofSubject.ofPeriod(it, periods) } ?: ofSubject
        val current = GradeMath.subjectAverage(own)
        val gap = current?.let { goal.targetAverage - it }
        line("${goal.subject}${goal.periodCode?.let { " ($it)" } ?: ""}: obiettivo ${GradeMath.format(goal.targetAverage)}, media ${GradeMath.format(current)}" + (gap?.let { if (it > 1e-9) ", mancano ${GradeMath.format(it)}" else ", raggiunto" } ?: ""))
      }
    }
  }
}
