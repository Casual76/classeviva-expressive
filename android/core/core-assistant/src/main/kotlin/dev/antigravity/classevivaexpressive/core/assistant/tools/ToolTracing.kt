package dev.antigravity.classevivaexpressive.core.assistant.tools

import dev.antigravity.fluidengine.ai.tools.AiTool
import dev.antigravity.fluidengine.ai.tools.AiToolGroup
import dev.antigravity.fluidengine.ai.tools.ConfirmationText
import dev.antigravity.fluidengine.ai.tools.DelegatingAiTool
import dev.antigravity.fluidengine.ai.tools.ToolArgumentValidator
import dev.antigravity.fluidengine.ai.tools.ToolError
import dev.antigravity.fluidengine.ai.tools.ToolExecution
import dev.antigravity.fluidengine.ai.tools.ToolOutcome
import dev.antigravity.fluidengine.ai.tools.ToolOutput
import dev.antigravity.fluidengine.ai.tools.ToolResultDetails
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * Una chiamata a uno strumento com'e' andata davvero: cosa ha chiesto il modello, quanto ci ha
 * messo, se e' finita bene e come cominciava la risposta.
 */
data class AssistantToolTrace(
  val name: String,
  val args: String,
  val millis: Long,
  val ok: Boolean,
  val chars: Int,
  val preview: String,
)

/**
 * Strumento concreto di lettura che espone sia i filtri nativi di [native] sia i filtri
 * paginati/storici di `registro_dati` fissati sulla [sourceSection].
 *
 * E' uno strumento concreto dichiarato nel catalogo (NON un `AiToolWrapper`): in questo modo
 * [TracedTool] resta un involucro trasparente che delega davvero al proprio `wrapped` (F8.123d).
 * Nelle domande non fidate (`FluidUntrusted`), il flag di rete `aggiorna=true` viene rifiutato
 * lasciando attive solo le letture locali in cache.
 */
class ScopedSectionTool(
  private val native: AiTool<AssistantToolContext>,
  private val sourceSection: String,
) : AiTool<AssistantToolContext> {

  private val registroDati = RegistroDatiTool()

  override val name: String get() = native.name
  override val group: AiToolGroup get() = native.group
  override val description: String get() = native.description
  override val isAction: Boolean get() = native.isAction
  override val needsConfirmation: Boolean get() = native.needsConfirmation
  override val longRunning: Boolean get() = native.longRunning
  override val awaitsConfirmation: Boolean get() = native.awaitsConfirmation
  override val timeoutMillis: Long? get() = native.timeoutMillis

  override val parameters: JsonObject = run {
    val extra = registroDati.parameters["properties"] as JsonObject
    JsonObject(
      native.parameters + (
        "properties" to JsonObject(
          extra.filterKeys { it != "sezione" } + (native.parameters["properties"] as JsonObject),
        )
      ),
    )
  }

  override suspend fun describe(args: JsonObject, ctx: AssistantToolContext): ConfirmationText? =
    native.describe(args, ctx)

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput =
    execute(args, ctx, execution = null)

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext, execution: ToolExecution): ToolOutput =
    execute(args, ctx, execution = execution)

  private suspend fun execute(
    args: JsonObject,
    ctx: AssistantToolContext,
    execution: ToolExecution?,
  ): ToolOutput {
    ToolArgumentValidator.error(args, parameters)?.let { return ToolOutput.error(it) }
    val registroProps = (registroDati.parameters["properties"] as JsonObject).keys
    val nativeProps = (native.parameters["properties"] as JsonObject).keys
    val usesScopedFilters = args.keys.any { it in registroProps && it !in nativeProps }
    if (usesScopedFilters) {
      val unsupported = args.keys - registroProps
      if (unsupported.isNotEmpty()) {
        return ToolOutput.error(
          "filtri non supportati per lettura scoped: ${unsupported.joinToString()}; usa registro_dati",
        )
      }
      if ((args["aggiorna"] as? JsonPrimitive)?.booleanOrNull == true) {
        return ToolOutput(
          "errore: aggiornamento di rete non consentito sugli strumenti di sola lettura; usa aggiorna_dati",
          result = ToolResultDetails(
            ToolOutcome.ERROR,
            error = ToolError("read_only_network_refused", "aggiornamento di rete non consentito sugli strumenti di sola lettura; usa aggiorna_dati"),
          ),
        )
      }
      val forwarded = JsonObject(args.filterKeys { it in registroProps } + ("sezione" to JsonPrimitive(sourceSection)))
      return registroDati.run(forwarded, ctx)
    }
    return if (execution == null) native.run(args, ctx) else native.run(args, ctx, execution)
  }
}

/**
 * Avvolge uno strumento e annota ogni chiamata nel contesto della domanda.
 *
 * Involucro puro (`DelegatingAiTool` / `AiToolWrapper`, F8.123c-d): non cambia `parameters`,
 * non sostituisce lo strumento sottostante e delega sempre allo stesso oggetto [inner] inoltrando
 * anche [ToolExecution].
 */
class TracedTool(private val inner: AiTool<AssistantToolContext>) : DelegatingAiTool<AssistantToolContext>(inner) {

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext): ToolOutput =
    execute(args, ctx, null)

  override suspend fun run(args: JsonObject, ctx: AssistantToolContext, execution: ToolExecution): ToolOutput =
    execute(args, ctx, execution)

  private suspend fun execute(
    args: JsonObject,
    ctx: AssistantToolContext,
    execution: ToolExecution?,
  ): ToolOutput {
    ToolArgumentValidator.error(args, inner.parameters)?.let { return ToolOutput.error(it) }
    val started = System.currentTimeMillis()
    val output = try {
      if (execution == null) {
        inner.run(args, ctx)
      } else {
        inner.run(args, ctx, execution)
      }
    } catch (e: CancellationException) {
      ctx.trace(AssistantToolTrace(inner.name, compact(args), System.currentTimeMillis() - started, ok = false, chars = 0, preview = "fermato prima di finire"))
      throw e
    } catch (e: Throwable) {
      ctx.trace(AssistantToolTrace(inner.name, compact(args), System.currentTimeMillis() - started, ok = false, chars = 0, preview = "eccezione: ${e.message ?: e::class.simpleName}"))
      throw e
    }
    ctx.trace(
      AssistantToolTrace(
        name = inner.name,
        args = compact(args),
        millis = System.currentTimeMillis() - started,
        ok = !output.text.startsWith("errore"),
        chars = output.text.length,
        preview = output.text.take(PREVIEW_CHARS),
      ),
    )
    return if (output.result != null) {
      output
    } else {
      output.copy(
        result = ToolResultDetails(
          ToolOutcome.UNCERTAIN,
          error = ToolError("legacy_evidence_unavailable", "Usa registro_dati per copertura, pagine e freschezza verificabili"),
        ),
      )
    }
  }

  private fun compact(args: JsonObject): String = args.toString().take(ARGS_CHARS)

  companion object {
    const val ARGS_CHARS = 160
    const val PREVIEW_CHARS = 240
  }
}
