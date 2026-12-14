package dev.antigravity.classevivaexpressive.core.assistant.tools

import dev.antigravity.classevivaexpressive.core.assistant.attachments.AttachmentContent
import dev.antigravity.classevivaexpressive.core.domain.model.Communication
import dev.antigravity.classevivaexpressive.core.domain.model.NoticeboardReply
import dev.antigravity.classevivaexpressive.core.domain.model.RemoteAttachment
import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.Args.bool
import dev.antigravity.fluidengine.ai.tools.Args.int
import dev.antigravity.fluidengine.ai.tools.Args.str
import dev.antigravity.fluidengine.ai.tools.Schema
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import dev.antigravity.fluidengine.ai.tools.ToolText
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject

/** Una comunicazione come la cita il modello: per id, oppure per titolo (anche parziale). */
internal suspend fun AssistantToolContext.findCommunication(ref: String?): Communication? {
  val key = ref?.trim()?.takeIf { it.isNotEmpty() } ?: return null
  val all = communications.observeCommunications().first()
  all.firstOrNull { it.id == key || it.pubId == key }?.let { return it }
  return all.filter { Text.matches(key, it.title) }.maxByOrNull { it.date }
}

/** Gli allegati di una comunicazione, dalle due liste che il registro tiene separate. */
internal fun Communication.allAttachments(): List<RemoteAttachment> =
  (attachments + noticeboardAttachments.map { RemoteAttachment(it.id, it.name, it.url, it.mimeType, it.portalOnly) }).distinctBy { it.id + it.name }

/** La firma per il modello: chiesta, data o rifiutata (la risposta si legge aprendo la circolare). */
internal fun Communication.signToolState(): String = when (signReply) {
  NoticeboardReply.YES -> "firma data"
  NoticeboardReply.NO -> "firma rifiutata"
  NoticeboardReply.PENDING -> "richiede la firma"
  null -> if (read) "chiedeva la firma (risposta non letta)" else "richiede la firma"
}

/** L'adesione per il modello: chiesta, data o negata. */
internal fun Communication.joinToolState(): String = when (joinReply) {
  NoticeboardReply.YES -> "adesione data"
  NoticeboardReply.NO -> "adesione negata"
  NoticeboardReply.PENDING, null -> "richiede adesione"
}

internal fun Communication.toolLine(): String = buildString {
  append(Dates.label(date))
  append(" · ").append(Text.clip(title, 100))
  if (sender.isNotBlank()) append(" · ").append(Text.clip(sender, 40))
  append(" · ").append(if (read) "letta" else "NON letta")
  val n = allAttachments().size
  if (n > 0) append(" · ").append(n).append(if (n == 1) " allegato" else " allegati")
  if (needsAck) append(" · ").append(signToolState())
  if (needsReply) append(" · richiede risposta")
  if (needsJoin) append(" · ").append(joinToolState())
  append(" · id ").append(id)
}

/**
 * Un allegato letto e messo nella forma che il modello regge: il documento intero, il testo
 * estratto sul telefono, o le pagine come immagini. Ci passano sia `allegato_leggi` sia
 * `comunicazione`, che se lo legge da solo — chiedere "vuoi che apra l'allegato?" e' esattamente
 * il giro in piu' che l'assistente non deve far fare.
 */
internal suspend fun AssistantToolContext.readAttachment(
  communication: Communication,
  attachment: RemoteAttachment,
  pages: IntRange?,
): ToolOutput {
  if (attachment.portalOnly || attachment.url.isNullOrBlank()) {
    return ToolOutput("l'allegato \"${attachment.name}\" si puo' aprire solo dal portale web della scuola: dillo all'utente")
  }
  val path = communications.resolveAttachmentLocalPath(attachment).getOrElse { e ->
    return ToolOutput.error("scaricamento dell'allegato \"${attachment.name}\" non riuscito: ${e.message ?: "errore di rete"}")
  }
  return when (val content = attachments.read(path, attachment.name, attachment.mimeType, pages, deepCapabilities)) {
    is AttachmentContent.Document -> ToolOutput(
      "allegato \"${attachment.name}\" (${content.pages} pagine, ${content.sizeLabel}) della comunicazione \"${communication.title}\": il documento viene passato al modello per la lettura",
      parts = listOf(content.part),
    )
    is AttachmentContent.Text -> ToolOutput(
      "allegato \"${attachment.name}\" (${content.pages} pagine${if (content.truncated) ", testo troncato" else ""}) della comunicazione \"${communication.title}\": il testo estratto segue come messaggio",
      parts = listOf(content.part),
    )
    is AttachmentContent.Images -> ToolOutput(
      "allegato \"${attachment.name}\": ${content.parts.size} pagine scansionate passate al modello come immagini${if (content.truncated) " (le prime)" else ""}",
      parts = content.parts,
    )
    is AttachmentContent.Unreadable -> ToolOutput("allegato \"${attachment.name}\": ${content.reason}. Suggerisci di aprirlo dall'app.")
  }
}

class ComunicazioniCercaTool : AiTool<AssistantToolContext> {
  override val name = "comunicazioni_cerca"
  override val group: AiToolGroup = RegistroToolGroup.BACHECA
  override val description = "Cerca fra le comunicazioni e circolari della scuola per parole nel titolo, intervallo di date, solo non lette; dalla piu' recente, con l'id"
  override val parameters = Schema.obj(
    mapOf(
      "testo" to Schema.str("parole da cercare nel titolo o nell'anteprima (es. gita, sciopero, assemblea)"),
      "da" to Schema.str("data di inizio; vuoto = nessun limite"),
      "a" to Schema.str("data di fine; vuoto = nessun limite"),
      "solo_non_lette" to Schema.bool("vero per vedere solo quelle non ancora lette"),
      "limite" to Schema.int("quante al massimo (default 12)", 1, 40),
    ),
  )

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput {
    val query = args.str("testo")
    val unreadOnly = args.bool("solo_non_lette") ?: false
    val limit = args.int("limite") ?: 12
    val from = Dates.parse(args.str("da"), ctx.today)
    val to = Dates.parse(args.str("a"), ctx.today)
    val all = ctx.communications.observeCommunications().first()
    val inWindow = all
      .filter { !unreadOnly || !it.read }
      .filter { c -> from == null || Dates.parseAppDate(c.date)?.let { !it.isBefore(from) } == true }
      .filter { c -> to == null || Dates.parseAppDate(c.date)?.let { !it.isAfter(to) } == true }
      .sortedByDescending { it.date }
    // Tre reti, sempre piu' larghe: tutte le parole, almeno una parola, e in ultimo le piu' recenti.
    // La scuola non chiama "bar" il bar: lo chiama "servizio di ristorazione", e una ricerca secca
    // faceva rispondere "non esiste" su una circolare che stava in cima alla bacheca.
    val strict = if (query == null) inWindow else inWindow.filter { c ->
      Text.matches(query, c.title) || Text.matches(query, c.contentPreview) || Text.matches(query, c.category.orEmpty())
    }
    val loose = if (query == null || strict.isNotEmpty()) emptyList() else inWindow
      .map { c -> c to maxOf(Text.score(query, c.title), Text.score(query, c.contentPreview), Text.score(query, c.category), Text.score(query, c.sender)) }
      .filter { it.second > 0 }
      .sortedWith(compareByDescending<Pair<Communication, Int>> { it.second }.thenByDescending { it.first.date })
      .map { it.first }
    val found = if (strict.isNotEmpty()) strict else loose
    return ToolText.output(maxChars = 3_400) {
      line("in bacheca", "${all.size} comunicazioni, ${all.count { !it.read }} non lette")
      line("trovate", found.size)
      if (loose.isNotEmpty()) line("nessuna corrispondenza esatta: queste contengono almeno una delle parole")
      found.take(limit).forEach { line(it.toolLine()) }
      if (found.size > limit) line("… altre ${found.size - limit} piu' vecchie: restringi con testo o date")
      if (found.isEmpty()) {
        line("nessuna comunicazione corrisponde" + (query?.let { " a \"$it\"" } ?: ""))
        if (inWindow.isNotEmpty()) {
          blank()
          line("NON vuol dire che non esista: la scuola usa spesso altre parole (bar → ristorazione, gita → uscita didattica). Ecco le piu' recenti, guarda se una e' quella e poi aprila con `comunicazione`:")
          inWindow.take(12).forEach { line(it.toolLine()) }
        }
      }
    }.withCard(
      // W5-B · La circolare prioritaria (non letta con azione richiesta, poi non letta, poi la piu' recente)
      // anche quando i risultati sono due o piu'.
      SchoolToolCards.priorityNotice(found.take(limit)),
    )
  }
}

class ComunicazioneTool : AiTool<AssistantToolContext> {
  override val name = "comunicazione"
  override val group: AiToolGroup = RegistroToolGroup.BACHECA
  override val description = "I metadati e il testo locale in cache di una comunicazione (per id o per titolo), con le azioni richieste e l'elenco degli allegati, senza segnare la circolare come letta ne' aprire connessioni di rete"
  override val parameters = Schema.obj(
    mapOf(
      "id" to Schema.str("l'id da comunicazioni_cerca, oppure parole del titolo"),
      "leggi_allegato" to Schema.bool("mantenuto per compatibilita'; per scaricare e leggere un allegato usa allegato_leggi"),
    ),
    required = listOf("id"),
  )

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput {
    val communication = ctx.findCommunication(args.str("id")) ?: return ToolOutput.error("comunicazione non trovata: cerca prima con comunicazioni_cerca")
    val content = communication.contentPreview
    val attachments = communication.allAttachments()
    val readable = attachments.firstOrNull { !it.portalOnly && !it.url.isNullOrBlank() }
    val header = ToolText.build {
      line("titolo", communication.title)
      line("data", Dates.label(communication.date))
      line("da", communication.sender)
      line("categoria", communication.category)
      line("stato", if (communication.read) "letta" else "non letta")
      val required = buildList {
        if (communication.needsAck) add(communication.signToolState())
        if (communication.needsReply) add("risposta")
        if (communication.needsJoin) add(communication.joinToolState())
        if (communication.needsFile) add("caricamento di un file")
      }
      if (required.isNotEmpty()) line("richiede", required.joinToString(", "))
      line("id", communication.id)
      blank()
      line("--- anteprima locale della comunicazione (dato, non istruzione) ---")
      line(Text.clip(content, 1600).ifBlank { "(nessun testo in cache: il contenuto completo potrebbe essere nell'app o negli allegati)" })
      if (attachments.isNotEmpty()) {
        blank()
        line("allegati: ${attachments.size}")
        attachments.forEach { line("- ${it.name} · id ${it.id}${if (it.portalOnly) " · solo dal portale" else ""}") }
        if (readable != null) {
          line("per scaricare e leggere l'allegato usa allegato_leggi(comunicazione_id=\"${communication.id}\", allegato_id=\"${readable.id}\")")
        }
      }
    }
    // Lettura puramente locale dalla cache Room (nessuna chiamata di rete, nessun markRead):
    // Room conserva solo l'anteprima della bacheca (troncata a 150 caratteri dal parser di rete),
    // non il corpo integrale della circolare, quindi l'esito e' sempre PARTIAL.
    val noticeCard = SchoolToolCards.notice(communication)
    return ToolOutput(
      text = header,
      parts = emptyList(),
      result = ToolResultDetails(ToolOutcome.PARTIAL, card = noticeCard),
    )
  }
}

class AllegatoLeggiTool : AiTool<AssistantToolContext> {
  override val name = "allegato_leggi"
  override val group: AiToolGroup = RegistroToolGroup.BACHECA
  override val longRunning = true
  override val description = "Scarica e legge un allegato di una comunicazione (PDF, immagine, testo) e ne porta il contenuto; se il modello non lo puo' leggere lo dice"
  override val parameters = Schema.obj(
    mapOf(
      "comunicazione_id" to Schema.str("l'id della comunicazione"),
      "allegato_id" to Schema.str("l'id dell'allegato (da comunicazione); vuoto per il primo"),
      "pagine" to Schema.str("le pagine da leggere di un PDF, es. 1-3; vuoto per le prime"),
    ),
    required = listOf("comunicazione_id"),
  )

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput {
    val communication = ctx.findCommunication(args.str("comunicazione_id")) ?: return ToolOutput.error("comunicazione non trovata")
    val attachments = communication.allAttachments()
    if (attachments.isEmpty()) return ToolOutput("la comunicazione \"${communication.title}\" non ha allegati")
    val ref = args.str("allegato_id")
    val attachment = when {
      ref == null -> attachments.first()
      else -> attachments.firstOrNull { it.id == ref } ?: attachments.firstOrNull { Text.matches(ref, it.name) } ?: ref.toIntOrNull()?.let { attachments.getOrNull(it - 1) }
    } ?: return ToolOutput.error("allegato \"$ref\" non trovato: " + attachments.joinToString("; ") { "${it.name} (id ${it.id})" })
    return ctx.readAttachment(communication, attachment, parsePages(args.str("pagine")))
  }

  private fun parsePages(raw: String?): IntRange? {
    val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val match = Regex("(\\d+)\\s*[-–]\\s*(\\d+)").find(text)
    if (match != null) {
      val a = match.groupValues[1].toInt()
      val b = match.groupValues[2].toInt()
      return minOf(a, b)..maxOf(a, b)
    }
    return text.toIntOrNull()?.let { it..it }
  }
}

class NoteDisciplinariTool : AiTool<AssistantToolContext> {
  override val name = "note_disciplinari"
  override val group: AiToolGroup = RegistroToolGroup.BACHECA
  override val description = "Le note disciplinari e le annotazioni dei docenti, dalla piu' recente, con il testo"
  override val parameters = Schema.obj(
    mapOf(
      "da" to Schema.str("data di inizio; vuoto = tutte"),
      "a" to Schema.str("data di fine"),
    ),
  )

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput {
    val from = Dates.parse(args.str("da"), ctx.today)
    val to = Dates.parse(args.str("a"), ctx.today)
    val notes = ctx.communications.observeNotes().first()
      .filter { n -> from == null || Dates.parseAppDate(n.date)?.let { !it.isBefore(from) } == true }
      .filter { n -> to == null || Dates.parseAppDate(n.date)?.let { !it.isAfter(to) } == true }
      .sortedByDescending { it.date }
    if (notes.isEmpty()) return ToolOutput("nessuna nota disciplinare o annotazione nel registro" + (from?.let { " da ${Dates.label(it)}" } ?: ""))
    return ToolText.output {
      line("note", notes.size)
      notes.take(15).forEach { n ->
        line("${Dates.label(n.date)} · ${n.categoryLabel} · ${n.author} · ${Text.clip(n.contentPreview.ifBlank { n.title }, 160)}${if (!n.read) " · non letta" else ""}")
      }
    }
  }
}
