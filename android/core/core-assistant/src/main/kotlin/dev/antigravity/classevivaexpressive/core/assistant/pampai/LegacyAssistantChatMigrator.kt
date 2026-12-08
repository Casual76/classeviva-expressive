package dev.antigravity.classevivaexpressive.core.assistant.pampai

import dev.antigravity.classevivaexpressive.core.assistant.db.AssistantConversation
import dev.antigravity.classevivaexpressive.core.assistant.db.AssistantConversationsRepository
import dev.antigravity.classevivaexpressive.core.assistant.db.AssistantMessage
import dev.antigravity.classevivaexpressive.core.assistant.db.MessageRole
import dev.antigravity.classevivaexpressive.core.assistant.db.MessageStatus
import dev.antigravity.classevivaexpressive.core.domain.model.AuthRepository
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistError
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportResult
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportRole
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportStatus
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportThread
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportThreadResult
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportTurn
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Esito della conversione di una conversazione Room nel formato `assist_import` (F8.148). */
sealed interface LegacyThreadBuildResult {
  /** Nessun turno testuale valido da trasferire. */
  data object Empty : LegacyThreadBuildResult

  /**
   * La conversazione supera i limiti del protocollo `assist_import` (piu' di 4.096 turni, piu' di
   * 8 MiB o un blocco non suddivisibile senza alterare testo valido): NON va troncata ne' eliminata.
   */
  data class TooLarge(val externalId: String, val conversationId: Long) : LegacyThreadBuildResult

  /** Conversazione integra e conforme ai limiti R35, pronta per l'invio. */
  data class Ready(val thread: AiAssistImportThread) : LegacyThreadBuildResult
}

/** Esito dettagliato di un tentativo di migrazione delle chat Room verso PampAI (F8.148). */
data class LegacyChatMigrationSummary(
  val totalFound: Int,
  val transferableCount: Int,
  val importedCount: Int,
  val alreadyImportedCount: Int,
  val deletedLocallyCount: Int,
  val remainingCount: Int,
  val skippedEmptyCount: Int,
  val oversizedCount: Int = 0,
  val topLevelError: AiAssistError? = null,
  val threadResults: List<AiAssistImportThreadResult> = emptyList(),
  val firstThreadError: AiAssistError? = null,
  val abortedBySessionChange: Boolean = false,
) {
  val allTransferred: Boolean
    get() = !abortedBySessionChange &&
      topLevelError == null &&
      oversizedCount == 0 &&
      remainingCount == 0

  val confirmedCount: Int get() = importedCount + alreadyImportedCount
}

/**
 * Migra le vecchie conversazioni dell'assistente interno (tabelle Room `assistant_conversations` e
 * `assistant_messages`) verso PampAI tramite `assist_import` (F8.148 / `ScopeImport`).
 *
 * Invarianti di sicurezza:
 * 1. Nessuna chat viene mai troncata: se supera 4.096 turni o 8 MiB resta intatta in Room e viene
 *    segnalata esplicitamente come [LegacyThreadBuildResult.TooLarge].
 * 2. Una conversazione locale viene eliminata da Room (in modo atomico) **esclusivamente** se il suo
 *    `externalId` compare in [AiAssistImportResult.confirmedIds] (`Imported` o `AlreadyImported`).
 * 3. Ogni trasferimento ed eliminazione verifica che `studentId` ed `authenticationEpoch` siano
 *    ancora quelli della sessione originaria.
 */
@Singleton
class LegacyAssistantChatMigrator @Inject constructor(
  private val repository: AssistantConversationsRepository,
  private val gateway: AriaBridgeGateway,
  private val authRepository: AuthRepository,
) {

  fun observeLegacyCount(studentId: String): Flow<Int> = repository.observeLegacyCount(studentId)

  suspend fun migrateForStudent(
    studentId: String,
    expectedAuthEpoch: Long = authRepository.authenticationEpoch(),
  ): LegacyChatMigrationSummary {
    fun sessionMatches(): Boolean =
      authRepository.session.value?.studentId == studentId &&
        authRepository.authenticationEpoch() == expectedAuthEpoch

    if (!sessionMatches()) {
      return abortedSummary(totalFound = 0, transferableCount = 0, skippedEmpty = 0, oversized = 0)
    }

    val conversations = repository.listConversations(studentId)
    if (conversations.isEmpty()) {
      return LegacyChatMigrationSummary(
        totalFound = 0,
        transferableCount = 0,
        importedCount = 0,
        alreadyImportedCount = 0,
        deletedLocallyCount = 0,
        remainingCount = 0,
        skippedEmptyCount = 0,
      )
    }

    val localByExternalId = linkedMapOf<String, Long>()
    val threads = mutableListOf<AiAssistImportThread>()
    val oversizedResults = mutableListOf<AiAssistImportThreadResult>()
    var skippedEmpty = 0

    for (conversation in conversations) {
      if (!sessionMatches()) {
        return abortedSummary(
          totalFound = conversations.size,
          transferableCount = threads.size + oversizedResults.size,
          skippedEmpty = skippedEmpty,
          oversized = oversizedResults.size,
        )
      }
      val messages = repository.listMessages(conversation.id)
      when (val built = buildImportThread(studentId, conversation, messages)) {
        is LegacyThreadBuildResult.Empty -> skippedEmpty++
        is LegacyThreadBuildResult.TooLarge -> {
          oversizedResults += AiAssistImportThreadResult(
            externalId = built.externalId,
            status = AiAssistImportStatus.Rejected,
            error = AiAssistError(AiAssistError.TooLarge),
          )
        }
        is LegacyThreadBuildResult.Ready -> {
          localByExternalId[built.thread.externalId] = conversation.id
          threads += built.thread
        }
      }
    }

    val transferableCount = threads.size + oversizedResults.size
    if (threads.isEmpty()) {
      return LegacyChatMigrationSummary(
        totalFound = conversations.size,
        transferableCount = transferableCount,
        importedCount = 0,
        alreadyImportedCount = 0,
        deletedLocallyCount = 0,
        remainingCount = oversizedResults.size,
        skippedEmptyCount = skippedEmpty,
        oversizedCount = oversizedResults.size,
        threadResults = oversizedResults,
        firstThreadError = oversizedResults.firstOrNull()?.error,
      )
    }

    if (!sessionMatches()) {
      return abortedSummary(
        totalFound = conversations.size,
        transferableCount = transferableCount,
        skippedEmpty = skippedEmpty,
        oversized = oversizedResults.size,
      )
    }

    val result = gateway.importChats(threads)
    val confirmedIds = result.confirmedIds
    var deletedLocally = 0
    var abortedDuringCleanup = false

    // Cancella da Room SOLO gli ID esplicitamente confermati da PampAI (`confirmedIds`),
    // ricontrollando l'epoch di sessione prima di ogni eliminazione atomica.
    for (externalId in confirmedIds) {
      if (!sessionMatches()) {
        abortedDuringCleanup = true
        break
      }
      val localId = localByExternalId[externalId] ?: continue
      repository.delete(localId)
      deletedLocally++
    }

    val combinedThreadResults = result.threads + oversizedResults
    val firstThreadError = result.threads.firstOrNull { it.error != null }?.error
      ?: oversizedResults.firstOrNull()?.error
    val remaining = (transferableCount - deletedLocally).coerceAtLeast(0)

    return LegacyChatMigrationSummary(
      totalFound = conversations.size,
      transferableCount = transferableCount,
      importedCount = result.imported,
      alreadyImportedCount = result.alreadyImported,
      deletedLocallyCount = deletedLocally,
      remainingCount = remaining,
      skippedEmptyCount = skippedEmpty,
      oversizedCount = oversizedResults.size,
      topLevelError = result.error,
      threadResults = combinedThreadResults,
      firstThreadError = firstThreadError,
      abortedBySessionChange = abortedDuringCleanup,
    )
  }

  private fun abortedSummary(
    totalFound: Int,
    transferableCount: Int,
    skippedEmpty: Int,
    oversized: Int,
  ) = LegacyChatMigrationSummary(
    totalFound = totalFound,
    transferableCount = transferableCount,
    importedCount = 0,
    alreadyImportedCount = 0,
    deletedLocallyCount = 0,
    remainingCount = transferableCount,
    skippedEmptyCount = skippedEmpty,
    oversizedCount = oversized,
    abortedBySessionChange = true,
  )

  companion object {
    private const val MAX_TITLE_CHARS = 160
    private const val MAX_TURN_TEXT_CHARS = 16 * 1024
    private const val MAX_TURNS_PER_THREAD = 4096
    private const val MAX_THREAD_BYTES = 8 * 1024 * 1024
    private const val MAX_CHUNK_BYTES = 256 * 1024
    private const val MAX_CHUNK_CHARS = 120 * 1024
    private const val MAX_ID_CHARS = 256
    private val TitleWhitespace = Regex("[\\p{Cc}\\s]+")

    fun externalIdFor(studentId: String, conversationId: Long): String {
      val cleanStudent = studentId.filterNot { it.isISOControl() }.trim().ifEmpty { "student" }
      val candidate = "cv:$cleanStudent:$conversationId"
      return if (candidate.length <= MAX_ID_CHARS) candidate else candidate.take(MAX_ID_CHARS)
    }

    /**
     * Converte una conversazione Room e i suoi messaggi in un [LegacyThreadBuildResult] conforme ai
     * vincoli esatti di `AiAssistImportProtocol` (nessuna alterazione del testo valido, nessuna
     * troncatura: oltre 4.096 turni o 8 MiB restituisce [LegacyThreadBuildResult.TooLarge]).
     */
    fun buildImportThread(
      studentId: String,
      conversation: AssistantConversation,
      messages: List<AssistantMessage>,
    ): LegacyThreadBuildResult {
      val externalId = externalIdFor(studentId, conversation.id)
      val turns = mutableListOf<AiAssistImportTurn>()

      var hasUnrepresentableBlankMessage = false

      for (message in messages) {
        if (message.text.isEmpty()) continue
        val sanitized = sanitizeTurnText(message.text)
        if (sanitized.isBlank()) {
          // Un messaggio composto solo da spazi o a capo non e' rappresentabile in `assist_import`
          // (`turn.text.isNotBlank()`): non scartarlo silenziosamente se il filo ha altro contenuto.
          hasUnrepresentableBlankMessage = true
          continue
        }
        val role = when (message.role) {
          MessageRole.USER -> AiAssistImportRole.User
          MessageRole.ASSISTANT -> AiAssistImportRole.Assistant
        }
        val ts = message.createdAtMillis.coerceAtLeast(0L)
        val outcome = if (role == AiAssistImportRole.Assistant) outcomeLabel(message.status) else null
        val remainingTurns = MAX_TURNS_PER_THREAD - turns.size
        if (remainingTurns <= 0 || sanitized.length > MAX_THREAD_BYTES) {
          return LegacyThreadBuildResult.TooLarge(externalId, conversation.id)
        }
        val chunks = splitPreservingAllText(sanitized, MAX_TURN_TEXT_CHARS, maxChunks = remainingTurns)
          ?: return LegacyThreadBuildResult.TooLarge(externalId, conversation.id)
        chunks.forEachIndexed { partIndex, chunk ->
          val requestId = if (chunks.size == 1) "msg-${message.id}" else "msg-${message.id}-p${partIndex + 1}"
          turns += AiAssistImportTurn(
            role = role,
            text = chunk,
            timestampMillis = ts,
            requestId = requestId,
            outcome = outcome,
          )
        }
      }

      if (turns.isEmpty()) return LegacyThreadBuildResult.Empty
      if (hasUnrepresentableBlankMessage) {
        // Conserva la conversazione intatta in Room anziche' perdere il messaggio non rappresentabile.
        return LegacyThreadBuildResult.TooLarge(externalId, conversation.id)
      }

      val created = conversation.createdAtMillis.coerceAtLeast(0L)
      val latestTurnTs = turns.maxOfOrNull { it.timestampMillis } ?: created
      val updated = maxOf(conversation.updatedAtMillis, created, latestTurnTs)
      val title = sanitizeTitle(conversation.title)

      val thread = AiAssistImportThread(
        externalId = externalId,
        title = title,
        createdAtMillis = created,
        updatedAtMillis = updated,
        turns = turns,
      )
      if (!fitsProtocolBudget(thread)) {
        return LegacyThreadBuildResult.TooLarge(externalId, conversation.id)
      }
      return LegacyThreadBuildResult.Ready(thread)
    }

    /** Compatibilita' diretta per chiamanti che vogliono il thread solo se pronto. */
    fun toImportThread(
      studentId: String,
      conversation: AssistantConversation,
      messages: List<AssistantMessage>,
    ): AiAssistImportThread? = (buildImportThread(studentId, conversation, messages) as? LegacyThreadBuildResult.Ready)?.thread

    private fun fitsProtocolBudget(thread: AiAssistImportThread): Boolean {
      if (thread.turns.size !in 1..MAX_TURNS_PER_THREAD) return false
      val headerJson = buildJsonObject {
        put("externalId", thread.externalId)
        put("title", thread.title)
        put("createdAtMillis", thread.createdAtMillis)
        put("updatedAtMillis", thread.updatedAtMillis)
      }
      val envelope = buildJsonObject {
        put("version", 1)
        headerJson.forEach { (k, v) -> put(k, v) }
        put("digest", "0".repeat(64))
        put("chunkIndex", MAX_TURNS_PER_THREAD - 1)
        put("chunkCount", MAX_TURNS_PER_THREAD)
        put("turnCount", MAX_TURNS_PER_THREAD)
        put("turns", JsonArray(emptyList()))
      }.toString()
      val baseBytes = envelope.encodeToByteArray().size
      val baseChars = envelope.length
      var threadBytes = headerJson.toString().encodeToByteArray().size
      for (turn in thread.turns) {
        val roleWire = when (turn.role) {
          AiAssistImportRole.User -> "user"
          AiAssistImportRole.Assistant -> "assistant"
        }
        val turnEncoded = buildJsonObject {
          put("role", roleWire)
          put("text", turn.text)
          put("timestampMillis", turn.timestampMillis)
          turn.requestId?.let { put("requestId", it) }
          turn.outcome?.let { put("outcome", it) }
        }.toString()
        val encodedBytes = turnEncoded.encodeToByteArray().size + 1
        if (baseBytes + encodedBytes > MAX_CHUNK_BYTES || baseChars + turnEncoded.length + 1 > MAX_CHUNK_CHARS) {
          return false
        }
        threadBytes += encodedBytes
        if (threadBytes > MAX_THREAD_BYTES) return false
      }
      return true
    }

    private fun outcomeLabel(status: MessageStatus): String = when (status) {
      MessageStatus.DONE -> "done"
      MessageStatus.FAILED -> "failed"
      MessageStatus.CANCELLED -> "cancelled"
      MessageStatus.PENDING, MessageStatus.STREAMING -> "incomplete"
    }

    private fun sanitizeTitle(raw: String): String {
      val stripped = stripInvalidUnicode(raw)
      val collapsed = TitleWhitespace.replace(stripped, " ").trim().take(MAX_TITLE_CHARS)
        .dropLastWhile { it.isHighSurrogate() }
        .trim()
      return collapsed.ifEmpty { "Conversazione" }
    }

    /**
     * Preserva esattamente gli spazi e il testo valido del messaggio originale (nessun `trim()`):
     * rimuove solo surrogati UTF-16 malformati e sostituisce NUL (`\u0000`) vietato dal protocollo.
     */
    private fun sanitizeTurnText(raw: String): String =
      stripInvalidUnicode(raw).replace('\u0000', ' ')

    private fun stripInvalidUnicode(text: String): String {
      if (runCatching { text.encodeToByteArray(throwOnInvalidSequence = true) }.isSuccess) return text
      val out = StringBuilder(text.length)
      var i = 0
      while (i < text.length) {
        val ch = text[i]
        if (ch.isHighSurrogate()) {
          if (i + 1 < text.length && text[i + 1].isLowSurrogate()) {
            out.append(ch).append(text[i + 1])
            i += 2
            continue
          }
        } else if (!ch.isLowSurrogate()) {
          out.append(ch)
        }
        i++
      }
      return out.toString()
    }

    /**
     * Suddivide [text] nel numero minimo di parti `<= [maxChars]` **senza mai perdere caratteri**,
     * garantendo che ogni singola parte rispetti `isNotBlank()` e non spezzi coppie surrogate UTF-16.
     *
     * Algoritmo esatto in due passate O(L) con `BitSet` (1 bit per indice):
     * 1. Da destra a sinistra calcola `canSplit[i]` = il suffisso `text[i..]` ammette una partizione
     *    valida senza tagliare coppie surrogate.
     * 2. Da sinistra a destra salta sempre al massimo `end` con `canSplit[end] == true`, ottenendo
     *    una partizione minima garantita.
     * Restituisce `null` se e solo se non esiste alcuna partizione valida o se servirebbero piu' di
     * [maxChunks] parti.
     */
    internal fun splitPreservingAllText(
      text: String,
      maxChars: Int,
      maxChunks: Int = MAX_TURNS_PER_THREAD,
    ): List<String>? {
      val len = text.length
      if (len == 0 || maxChars <= 0 || maxChunks <= 0) return null
      if (len <= maxChars) return if (text.isNotBlank()) listOf(text) else null
      if (len.toLong() > maxChunks.toLong() * maxChars.toLong()) return null

      fun isValidCut(index: Int): Boolean =
        index == 0 || index == len || !(text[index - 1].isHighSurrogate() && text[index].isLowSurrogate())

      val canSplit = java.util.BitSet(len + 1)
      canSplit.set(len)
      var lastGood = len
      var lastGoodAfterNonWs = len
      var nextNonWs = len
      for (i in (len - 1) downTo 0) {
        if (!text[i].isWhitespace()) {
          nextNonWs = i
          lastGoodAfterNonWs = lastGood
        }
        if (isValidCut(i) && nextNonWs < len && lastGoodAfterNonWs - i <= maxChars) {
          canSplit.set(i)
          lastGood = i
        }
      }
      if (!canSplit.get(0)) return null

      val parts = mutableListOf<String>()
      var start = 0
      while (start < len) {
        if (parts.size >= maxChunks) return null
        var firstNonWs = start
        while (firstNonWs < len && text[firstNonWs].isWhitespace()) {
          firstNonWs++
        }
        var end = minOf(len, start + maxChars)
        while (end > firstNonWs && !canSplit.get(end)) {
          end--
        }
        if (end <= firstNonWs || !canSplit.get(end)) return null
        parts += text.substring(start, end)
        start = end
      }
      return parts
    }
  }
}
