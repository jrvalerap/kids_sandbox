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
    clientProvider: () -> AnthropicClient = { AnthropicOkHttpClient.fromEnv() },
) : PetBrainService {

    private val client: AnthropicClient by lazy(clientProvider)

    override fun reply(request: ChatRequest): Flow<ChatEvent> = flow {
        val started = System.nanoTime()
        val texts = ServerTexts.forLocale(request.locale)
        var iterations = 0
        var outcome = "ok"
        try {
            var params = buildParams(request)
            while (true) {
                iterations++
                val accumulator = MessageAccumulator.create()
                client.messages().createStreaming(params).use { stream: StreamResponse<RawMessageStreamEvent> ->
                    for (event in stream.stream().iterator()) {
                        accumulator.accumulate(event)
                        val text = event.contentBlockDelta().getOrNull()?.delta()?.text()?.getOrNull()?.text()
                        if (!text.isNullOrEmpty()) emit(ChatEvent.TextDelta(text))
                    }
                }
                val message = accumulator.message()
                val stopReason = message.stopReason().getOrNull()

                if (stopReason == StopReason.REFUSAL) {
                    outcome = "refusal"
                    emit(ChatEvent.TextDelta(texts.refusalRedirect))
                    break
                }
                if (stopReason != StopReason.TOOL_USE) break

                val results = mutableListOf<ContentBlockParam>()
                for (block in message.content()) {
                    val toolUse = block.toolUse().getOrNull() ?: continue
                    val action = ToolCalls.parse(toolUse.name(), jsonToString(toolUse._input()))
                    val result = ToolResultBlockParam.builder().toolUseId(toolUse.id())
                    when (action) {
                        is ToolAction.SetEmotion -> {
                            emit(ChatEvent.EmotionChanged(action.emotion))
                            result.content("ok")
                        }
                        is ToolAction.StartGame -> {
                            emit(ChatEvent.StartGame(action.game))
                            result.content("ok")
                        }
                        is ToolAction.Invalid -> result.content(action.reason).isError(true)
                    }
                    results += ContentBlockParam.ofToolResult(result.build())
                }
                if (results.isEmpty() || iterations >= MAX_ITERATIONS) break
                params = params.toBuilder()
                    .addMessage(message.toParam())
                    .addMessage(MessageParam.ofUserOfContentBlockParams(results))
                    .build()
            }
            emit(ChatEvent.Done)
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
                        .text(Persona.PERSONA)
                        .cacheControl(CacheControlEphemeral.builder().build())
                        .build(),
                    TextBlockParam.builder()
                        .text(Persona.contextBlock(request.locale, request.userName))
                        .build(),
                ),
            )
            .addTool(gameTool)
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

        private fun enumTool(name: String, description: String, field: String, values: List<String>): Tool =
            Tool.builder()
                .name(name)
                .description(description)
                .inputSchema(
                    Tool.InputSchema.builder()
                        .properties(
                            Tool.InputSchema.Properties.builder()
                                .putAdditionalProperty(field, JsonValue.from(mapOf("type" to "string", "enum" to values)))
                                .build(),
                        )
                        .required(listOf(field))
                        .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                        .build(),
                )
                .strict(true)
                .putAdditionalProperty("eager_input_streaming", JsonValue.from(true))
                .build()

        val emotionTool: Tool = enumTool(
            ToolCalls.SET_EMOTION,
            "Changes Pipo's facial expression to match the mood of the reply. Use at most once per reply. Visual only: never mention it out loud.",
            "emotion",
            Emotion.entries.map { it.wireName },
        )

        val gameTool: Tool = enumTool(
            ToolCalls.START_GAME,
            "Opens a game on the app screen. Use only after the user has clearly agreed to play that game.",
            "game",
            GameId.entries.map { it.wireName },
        )

        private fun jsonToString(value: JsonValue): String =
            com.anthropic.core.jsonMapper().writeValueAsString(value)
    }
}
