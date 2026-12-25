package dev.antigravity.classevivaexpressive.core.assistant.tools

import dev.antigravity.classevivaexpressive.core.domain.model.*
import dev.antigravity.fluidengine.ai.tools.*
import dev.antigravity.fluidengine.ai.tools.Args.str
import dev.antigravity.fluidengine.ai.tools.Args.int
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*

/** One bounded read-only cached data API across all source areas; never opens UI or network. */
class RegistroDatiTool : AiTool<AssistantToolContext> {
  override val name = "registro_dati"
  override val group = RegistroToolGroup.APP
  override val description = "Dati tipizzati paginati dalla cache locale del registro, anche storici, senza cambiare anno/account ne' effettuare richieste di rete. Per i voti aggregate.appAverage usa la formula dell'app sui dati di questa copia. Riusa nextCursor con gli stessi filtri; per aggiornare dalla rete usa aggiorna_dati."
  override val parameters = Schema.obj(mapOf(
    "sezione" to Schema.str("fonte", SchoolDataQuery.Sections.sorted()),
    "anno" to Schema.str("anno scolastico YYYY-YYYY; default selezione corrente"),
    "account" to Schema.str("username autenticato; altri account non disponibili"),
    "studente" to Schema.str("ID studente autenticato"),
    "da" to Schema.str("inizio ISO yyyy-MM-dd"), "a" to Schema.str("fine ISO yyyy-MM-dd"),
    "materia" to Schema.str("nome esatto della materia"), "periodo" to Schema.str("solo voti: primo, secondo, corrente, codice o nome; per un anno diverso da quello scelto, solo il nome scritto sui voti"),
    "cerca" to Schema.str("testo da cercare nei record"),
    "cursore" to Schema.str("nextCursor precedente"), "limite" to Schema.int("massimo righe per pagina; le pagine lunghe si leggono in blocchi recuperabili", 1, 100),
    "dettaglio_offset" to Schema.int("offset caratteri della stessa pagina; usa il valore restituito", 0, Int.MAX_VALUE),
    "dettaglio_hash" to Schema.str("hash restituito per riprendere la stessa pagina senza perdita"),
    "aggiorna" to Schema.bool("mantenuto per compatibilita'; usa false (per aggiornare dalla rete usa aggiorna_dati)"),
  ), required = listOf("sezione"))
  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput {
    ToolArgumentValidator.error(args, parameters)?.let { return failure("invalid_arguments", it) }
    val access = ctx.schoolData ?: return failure("data_unavailable", "accesso dati non disponibile")
    return try {
      val year = args.str("anno")?.let {
        require(Regex("^[0-9]{4}-[0-9]{4}$").matches(it)) { "invalid_year" }
        SchoolYearRef(it.take(4).toInt(), it.takeLast(4).toInt())
      } ?: ctx.schoolYear.observeSelectedSchoolYear().first()
      // I periodi che l'app conosce sono quelli dell'anno scelto: per un altro resta quello scritto sul voto.
      val asked = args.str("periodo")
      val period = if (asked != null && year == ctx.schoolYear.observeSelectedSchoolYear().first()) ctx.matchPeriod(asked) else null
      val query = SchoolDataQuery(args.str("sezione")!!, year, args.str("account"), args.str("studente"),
        args.str("da"), args.str("a"), args.str("materia"), period?.code ?: asked, args.str("cursore"),
        args.int("limite") ?: 20, (args["aggiorna"] as? JsonPrimitive)?.booleanOrNull == true, args.str("cerca"),
        if (period != null) ctx.grades.observePeriods().first() else emptyList())
      // F8.123 via Binder: `RemoteTools` non trasmette `awaitsConfirmation` del gruppo ne'
      // `FluidUntrusted` cross-process, quindi sia `registro_dati` sia `source_read` restano
      // strettamente di sola lettura dalla cache locale (per il refresh di rete esiste `aggiorna_dati`,
      // marcato `isAction = true` e `longRunning = true`).
      if (query.refresh) {
        return failure(
          "read_only_network_refused",
          "aggiornamento di rete non consentito sugli strumenti di sola lettura; usa aggiorna_dati",
        )
      }
      val page = access.read(query)
      val raw = page.records.joinToString("\n") { it.toString() }
      val hash = java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }
      val offset = args.int("dettaglio_offset") ?: 0
      require(offset == 0 || (args.str("dettaglio_hash") == hash && !query.refresh)) { "detail_changed_or_invalid" }
      require(offset == 0 || offset < raw.length) { "invalid_detail_offset" }
      val end = minOf(raw.length, offset + 1500)
      val moreDetail = end < raw.length
      val nextCursor = if (moreDetail) null else page.nextCursor
      val data = buildJsonObject {
        put("records", JsonArray(page.records)); put("aggregate", page.aggregate)
        put("account", page.account); put("student", page.student); put("year", page.year)
        put("section", page.section); put("retrieval", if(page.refreshed) "refreshed" else "cached")
        page.authValid?.let { put("authValid", it) }
        put("returned", page.records.size); put("textSummarized", moreDetail || offset > 0)
      }
      val staleGrades = page.section == "grades" && page.stale
      val warning = if (staleGrades) "Voti da una copia non aggiornata. La media può differire da Voti.\n" else ""
      val text = warning + "${page.section}: ${page.records.size} di ${page.total}; aggregati completi=${page.aggregate}.\n" +
        (if (moreDetail) "Pagina suddivisa: ripeti stessi filtri/cursore/limite, aggiorna=false, dettaglio_offset=$end, dettaglio_hash=$hash. Non avanzare pagina prima di completarla.\n"
        else nextCursor?.let { "Prossima pagina: cursore=$it; dettaglio_offset=0 (stessi filtri).\n" } ?: "Fine elenco disponibile.\n") +
        "JSON pagina, caratteri $offset..$end di ${raw.length}:\n" + raw.substring(offset, end)
      val card = if (offset == 0 && !staleGrades) SchoolToolCards.fromSchoolDataPage(query.copy(period = period?.name ?: asked), page) else null
      ToolOutput(text,
        result = ToolResultDetails(if(page.complete == true && !page.stale && nextCursor == null && !moreDetail) ToolOutcome.COMPLETED else ToolOutcome.PARTIAL,
          data = data, entities = page.records.mapNotNull { row -> (row["id"] as? JsonPrimitive)?.contentOrNull?.let { ToolEntityRef("cv", page.section, it) } },
          sources = listOf(ToolSourceRef("cv:${page.student}:${page.year}:${page.section}", account = page.account)),
          coverage = ToolCoverage(page.complete, page.from, page.to),
          freshness = ToolFreshness(page.observedAt, page.syncedAt, page.stale),
          pagination = ToolPagination(nextCursor, moreDetail || nextCursor != null, page.total.toLong()),
          card = card))
    } catch(e: kotlinx.coroutines.CancellationException) { throw e }
      catch(e: SchoolDataUnavailable) { failure(e.code, e.code, e.retryable) }
      catch(e: java.time.DateTimeException) { failure("invalid_arguments", "data non valida") }
      catch(e: IllegalArgumentException) { failure("invalid_arguments", e.message ?: "argomenti non validi") }
  }
  private fun failure(code: String, message: String, retry: Boolean = false) = ToolOutput("errore: $message",
    result = ToolResultDetails(ToolOutcome.ERROR, error = ToolError(code, message, retry)))
}
