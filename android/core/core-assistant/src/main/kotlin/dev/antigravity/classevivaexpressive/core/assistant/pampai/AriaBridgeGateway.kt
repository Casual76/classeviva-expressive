package dev.antigravity.classevivaexpressive.core.assistant.pampai

import android.content.Intent
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistClient
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportResult
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistImportThread
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistProgress
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistRequest
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistStart
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistStatus
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistTicket
import kotlinx.coroutines.flow.Flow

/**
 * Facciata sottile sopra [AiAssistClient] per isolare le chiamate Binder nei test JVM
 * (dove `AiAssistClient` si verifica tramite `AiAssistHostFixtures` e gateway finti).
 */
interface AriaBridgeGateway {
  suspend fun check(): AiAssistStatus
  fun ask(request: AiAssistRequest): Flow<AiAssistProgress>
  suspend fun start(request: AiAssistRequest): AiAssistStart
  fun observe(ticket: AiAssistTicket): Flow<AiAssistProgress>
  suspend fun cancel(ticket: AiAssistTicket): Boolean
  suspend fun importChats(threads: List<AiAssistImportThread>): AiAssistImportResult
  fun consentIntent(page: Boolean = false, file: Boolean = false): Intent?
  fun openChatIntent(chatId: String): Intent?
  fun installIntent(): Intent?
  fun openIntent(): Intent?
}

internal class AndroidAriaBridgeGateway(
  private val client: AiAssistClient,
) : AriaBridgeGateway {
  override suspend fun check(): AiAssistStatus = client.check()
  override fun ask(request: AiAssistRequest): Flow<AiAssistProgress> = client.ask(request)
  override suspend fun start(request: AiAssistRequest): AiAssistStart = client.start(request)
  override fun observe(ticket: AiAssistTicket): Flow<AiAssistProgress> = client.observe(ticket)
  override suspend fun cancel(ticket: AiAssistTicket): Boolean = client.cancel(ticket)
  override suspend fun importChats(threads: List<AiAssistImportThread>): AiAssistImportResult = client.importChats(threads)
  override fun consentIntent(page: Boolean, file: Boolean): Intent? = client.consentIntent(page = page, file = file)
  override fun openChatIntent(chatId: String): Intent? = client.openChatIntent(chatId)
  override fun installIntent(): Intent? = client.installIntent()
  override fun openIntent(): Intent? = client.openIntent()
}
