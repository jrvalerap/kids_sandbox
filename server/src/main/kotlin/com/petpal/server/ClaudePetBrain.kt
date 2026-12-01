package com.petpal.server

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.core.http.StreamResponse
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.RateLimitException
import com.anthropic.helpers.MessageAccumulator
import com.anthropic.models.messages.CacheControlEphemeral
import com.anthropic.models.messages.ContentBlockParam
import com.anthropic.models.messages.MessageCreateParams
import com.anthropic.models.messages.MessageParam
import com.anthropic.models.messages.OutputConfig
import com.anthropic.models.messages.RawMessageStreamEvent
import com.anthropic.models.messages.StopReason
import com.anthropic.models.messages.TextBlockParam
import com.anthropic.models.messages.Tool
import com.anthropic.models.messages.ToolResultBlockParam
import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.Emotion
import com.petpal.protocol.GameId
import com.petpal.protocol.Role
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import org.slf4j.LoggerFactory
import java.io.IOException
import kotlin.jvm.optionals.getOrNull

/**
 * Implementación de [PetBrainService] con la API de Claude (SDK Java, Messages API no beta).
 * Bucle manual de herramientas (máx. [MAX_ITERATIONS] llamadas) con streaming de texto.
 */
class ClaudePetBrain(
    private val config: ServerConfig,
    /** Medidor de tokens (log `usage` y agregado de `/v1/usage`). */
    private val usageMeter: UsageMeter = UsageMeter.shared,
    clientProvider: () -> AnthropicClient = { AnthropicOkHttpClient.fromEnv() },
) : PetBrainService {

    private val client: AnthropicClient by lazy(clientProvider)

    override fun reply(request: ChatRequest): Flow<ChatEvent> = flow {
        val started = System.nanoTime()
        val texts = ServerTexts.forLocale(request.locale)
        var iterations = 0
        var outcome = "ok"
        var usage = TokenUsage.NONE
        try {
            var params = buildParams(request)
            while (true) {
                iterations++
                val accumulator = MessageAccumulator.create()
                client.messages().createStreaming(params).use { stream: StreamResponse<RawMessageStreamEvent> ->
                    for (event in stream.stream().iterator()) {
                        accumulator.accumulate(event)
                        val text = event.contentBlockDelta().getOrNull()?.delta()?.text()?.getOrNull()?.text()
                        if (!text.isNullOrEmpty()) out(ChatEvent.TextDelta(text))
                    }
                }
                val message = accumulator.message()
                // El acumulador combina el uso de message_start (entrada y caché) con el de message_delta (salida).
                usage += TokenUsage.fromClaude(message.usage())
                val stopReason = message.stopReason().getOrNull()

                if (stopReason == StopReason.REFUSAL) {
                    outcome = "refusal"
                    out(ChatEvent.TextDelta(texts.refusalRedirect))
                    break
                }
                if (stopReason != StopReason.TOOL_USE) break

                val results = mutableListOf<ContentBlockParam>()
                var sang = false
                for (block in message.content()) {
                    val toolUse = block.toolUse().getOrNull() ?: continue
                    val action = ToolCalls.parse(toolUse.name(), jsonToString(toolUse._input()))
                    log.info("tool brain=claude name={} valid={}", toolUse.name(), action !is ToolAction.Invalid)
                    val result = ToolResultBlockParam.builder().toolUseId(toolUse.id())
                    when (val event = action.toEvent()) {
                        null -> result.content((action as ToolAction.Invalid).reason).isError(true)
                        else -> {
                            out(event)
                            if (event is ChatEvent.Sing || event is ChatEvent.StartGame) sang = true
                            result.content(TOOL_OK)
                        }
                    }
                    results += ContentBlockParam.ofToolResult(result.build())
                }
                // Tras cantar o abrir un juego el turno termina: un texto posterior sonaría antes de la canción
                // (o con el juego ya abierto) y costaría otra llamada al modelo.
                if (results.isEmpty() || sang || iterations >= MAX_ITERATIONS) break
                params = params.toBuilder()
                    .addMessage(message.toParam())
                    .addMessage(MessageParam.ofUserOfContentBlockParams(results))
                    .build()
            }
            out(ChatEvent.Done)
        } catch (e: RateLimitException) {
            logUpstream(log, "claude", e)
            outcome = "upstream_rate_limited"
            emit(ChatEvent.Error("upstream_rate_limited", texts.upstreamRateLimited))
        } catch (e: AnthropicServiceException) {
            logUpstream(log, "claude", e)
            outcome = "upstream_${e.statusCode()}"
            emit(ChatEvent.Error("upstream_error", texts.upstreamError))
        } catch (e: AnthropicIoException) {
            outcome = "upstream_io"
            emit(ChatEvent.Error("network_error", texts.networkError))
        } catch (e: IOException) {
            outcome = "upstream_io"
            emit(ChatEvent.Error("network_error", texts.networkError))
        } finally {
            // Solo metadatos: nunca contenido de la conversación.
            val ms = (System.nanoTime() - started) / 1_000_000
            log.info("chat turns={} iterations={} outcome={} latencyMs={}", request.history.size, iterations, outcome, ms)
            usageMeter.record(ServerConfig.BRAIN_CLAUDE, config.model, UsageMeter.KIND_CHAT, outcome, ms, usage, calls = iterations)
        }
    }.flowOn(Dispatchers.IO)

    internal fun buildParams(request: ChatRequest): MessageCreateParams {
        val builder = MessageCreateParams.builder()
            .model(config.model)
            .maxTokens(MAX_TOKENS)
            .outputConfig(OutputConfig.builder().effort(OutputConfig.Effort.LOW).build())
            .systemOfTextBlockParams(
                listOf(
                    TextBlockParam.builder()
                        .text(Persona.systemPrompt(FeatureSet.of(request)))
                        .cacheControl(CacheControlEphemeral.builder().build())
                        .build(),
                    TextBlockParam.builder()
                        .text(Persona.contextBlock(request.locale, request.userName, request.personality, request.ageBand))
                        .build(),
                ),
            )
            // Herramientas de esta petición (sin las desactivadas por los padres); las estándar, ya traducidas.
            .apply { PetTools.specsFor(request).forEach { spec -> addTool(toolsBySpec[spec] ?: spec.toClaudeTool()) } }
            // Fallback del lado del servidor ante rechazos (refusal) del modelo principal.
            .putAdditionalHeader("anthropic-beta", "server-side-fallback-2026-07-01")
            .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))

        for (turn in HistoryMapping.normalize(request.history)) {
            when (turn.role) {
                Role.USER -> builder.addUserMessage(turn.text)
                Role.PET -> builder.addAssistantMessage(turn.text)
            }
        }
        return builder.build()
    }

    companion object {
        private val log = LoggerFactory.getLogger(ClaudePetBrain::class.java)
        const val MAX_TOKENS = 4096L
        const val MAX_ITERATIONS = 3

        /** Traduce una [ToolSpec] común al tipo del SDK de Anthropic. */
        private fun ToolSpec.toClaudeTool(): Tool {
            val props = Tool.InputSchema.Properties.builder()
            properties.forEach { (key, schema) -> props.putAdditionalProperty(key, JsonValue.from(schema)) }
            return Tool.builder()
                .name(name)
                .description(description)
                .inputSchema(
                    Tool.InputSchema.builder()
                        .properties(props.build())
                        .required(required)
                        .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                        .build(),
                )
                .strict(true)
                .putAdditionalProperty("eager_input_streaming", JsonValue.from(true))
                .build()
        }

        private val toolsBySpec: Map<ToolSpec, Tool> = PetTools.all.associateWith { it.toClaudeTool() }
        val tools: List<Tool> = toolsBySpec.values.toList()

        private fun jsonToString(value: JsonValue): String =
            com.anthropic.core.jsonMapper().writeValueAsString(value)
    }
}
