package dev.antigravity.classevivaexpressive.core.assistant.db

import dev.antigravity.classevivaexpressive.core.database.database.AssistantConversationDao
import dev.antigravity.classevivaexpressive.core.database.database.AssistantConversationEntity
import dev.antigravity.classevivaexpressive.core.database.database.AssistantMessageDao
import dev.antigravity.classevivaexpressive.core.database.database.AssistantMessageEntity
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class MessageRole { USER, ASSISTANT }

enum class MessageStatus { PENDING, STREAMING, DONE, FAILED, CANCELLED }

data class AssistantConversation(
  val id: Long,
  val title: String,
  val createdAtMillis: Long,
  val updatedAtMillis: Long,
)

data class AssistantMessage(
  val id: Long,
  val conversationId: Long,
  val role: MessageRole,
  val text: String,
  val status: MessageStatus,
  val createdAtMillis: Long,
)

/**
 * Accesso in sola lettura e pulizia transazionale controllata alle vecchie conversazioni locali
 * dell'assistente interno (tabelle Room mantenute intatte per la migrazione verso PampAI tramite
 * `assist_import`).
 */
@Singleton
class AssistantConversationsRepository @Inject constructor(
  private val conversationDao: AssistantConversationDao,
  private val messageDao: AssistantMessageDao,
) {

  fun observeLegacyCount(studentId: String): Flow<Int> =
    conversationDao.observeCountByStudent(studentId)

  fun observeConversations(studentId: String): Flow<List<AssistantConversation>> =
    conversationDao.observeByStudent(studentId).map { list -> list.map { it.toModel() } }

  suspend fun listConversations(studentId: String): List<AssistantConversation> =
    conversationDao.listByStudent(studentId).map { it.toModel() }

  suspend fun listMessages(conversationId: Long): List<AssistantMessage> =
    messageDao.listByConversation(conversationId).map { it.toModel() }

  /** Elimina una singola conversazione locale in una sola transazione SQLite (solo ID confermati). */
  suspend fun delete(conversationId: Long) {
    conversationDao.deleteConversationAtomically(conversationId)
  }

  private fun AssistantConversationEntity.toModel() = AssistantConversation(
    id = id,
    title = title,
    createdAtMillis = createdAtEpochMillis,
    updatedAtMillis = updatedAtEpochMillis,
  )

  private fun AssistantMessageEntity.toModel() = AssistantMessage(
    id = id,
    conversationId = conversationId,
    role = MessageRole.entries.firstOrNull { it.name == role } ?: MessageRole.ASSISTANT,
    text = text,
    status = MessageStatus.entries.firstOrNull { it.name == status } ?: MessageStatus.DONE,
    createdAtMillis = createdAtEpochMillis,
  )
}
