package dev.antigravity.classevivaexpressive.core.assistant.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.antigravity.classevivaexpressive.core.assistant.pampai.AndroidAriaBridgeGateway
import dev.antigravity.classevivaexpressive.core.assistant.pampai.AriaBridgeGateway
import dev.antigravity.classevivaexpressive.core.assistant.tools.AllTools
import dev.antigravity.classevivaexpressive.core.assistant.tools.AssistantToolContext
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistClient
import dev.antigravity.fluidengine.ai.bridge.assist.AiAssistFileChats
import dev.antigravity.fluidengine.ai.tools.ToolRegistry
import javax.inject.Singleton

/**
 * Wiring Hilt per Solo Aria via PampAI:
 * - il catalogo dei 47 strumenti del registro esposti via `RegistroToolHostProvider`;
 * - il cliente `AiAssistClient`, la facciata `AriaBridgeGateway` e il registro `AiAssistFileChats`.
 * Nessun motore/chiave/orchestratore BYOK locale.
 */
@Module
@InstallIn(SingletonComponent::class)
object AssistantModule {

  @Provides
  @Singleton
  fun provideToolRegistry(): ToolRegistry<AssistantToolContext> = AllTools.registry()

  @Provides
  @Singleton
  fun provideAiAssistClient(@ApplicationContext context: Context): AiAssistClient =
    AiAssistClient(context)

  @Provides
  @Singleton
  fun provideAriaBridgeGateway(client: AiAssistClient): AriaBridgeGateway =
    AndroidAriaBridgeGateway(client)

  @Provides
  @Singleton
  fun provideAiAssistFileChats(@ApplicationContext context: Context): AiAssistFileChats =
    AiAssistFileChats.open(context)
}
