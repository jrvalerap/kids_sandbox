package com.petpal.server

import com.openai.client.OpenAIClient
import com.openai.client.okhttp.OpenAIOkHttpClient
import com.openai.core.JsonValue
import com.openai.errors.OpenAIIoException
import com.openai.errors.OpenAIServiceException
import com.openai.errors.RateLimitException
import com.openai.helpers.ChatCompletionAccumulator
import com.openai.models.FunctionDefinition
import com.openai.models.FunctionParameters
import com.openai.models.ReasoningEffort
import com.openai.models.chat.completions.ChatCompletion
import com.openai.models.chat.completions.ChatCompletionCreateParams
import com.openai.models.chat.completions.ChatCompletionFunctionTool
import com.openai.models.chat.completions.ChatCompletionToolMessageParam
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
 * Implementación de [PetBrainService] con la API de OpenAI (SDK oficial Java, Chat Completions).
 * Misma personalidad, mismas herramientas y mismos códigos de error que [ClaudePetBrain]:
 * la app no nota qué proveedor responde.
 *
 * Se usa Chat Completions (y no Responses) porque documenta el historial con turnos de
 * asistente y tiene acumulador de streaming; OpenAI la mantiene soportada indefinidamente.
 */
class OpenAiPetBrain(
    private val model: String,
    /** Esfuerzo de razonamiento ("none", "low"...). null = no enviar el parámetro. */
    private val reasoningEffort: String? = ServerConfig.DEFAULT_OPENAI_REASONING_EFFORT,
    clientProvider: () -> OpenAIClient = { OpenAIOkHttpClient.fromEnv() },
) : PetBrainService {

    private val client: OpenAIClient by lazy(clientProvider)

    override fun reply(request: ChatRequest): Flow<ChatEvent> = flow {
        val started = System.nanoTime()
        val texts = ServerTexts.forLocale(request.locale)
        var iterations = 0
        var outcome = "ok"
        try {
            val params = buildParams(request).toBuilder()
            while (true) {
                iterations++
                val accumulator = ChatCompletionAccumulator.create()
                client.chat().completions().createStreaming(params.build()).use { stream ->
                    for (chunk in stream.stream().iterator()) {
                        accumulator.accumulate(chunk)
                        for (choice in chunk.choices()) {
                            val text = choice.delta().content().getOrNull()
                            if (!text.isNullOrEmpty()) emit(ChatEvent.TextDelta(text))
                        }
                    }
                }
                val choice = accumulator.chatCompletion().choices().firstOrNull() ?: break
                val message = choice.message()

                if (message.refusal().getOrNull() != null) {
                    outcome = "refusal"
                    emit(ChatEvent.TextDelta(texts.refusalRedirect))
                    break
                }
                val toolCalls = message.toolCalls().getOrNull().orEmpty()
                if (choice.finishReason() != ChatCompletion.Choice.FinishReason.TOOL_CALLS || toolCalls.isEmpty()) break

                params.addMessage(message)
                for (call in toolCalls) {
                    val function = call.asFunction()
                    val result = when (val action = ToolCalls.parse(function.function().name(), function.function().arguments())) {
                        is ToolAction.SetEmotion -> { emit(ChatEvent.EmotionChanged(action.emotion)); "ok" }
                        is ToolAction.StartGame -> { emit(ChatEvent.StartGame(action.game)); "ok" }
                        is ToolAction.Invalid -> "error: ${action.reason}"
                    }
                    params.addMessage(ChatCompletionToolMessageParam.builder().toolCallId(function.id()).content(result).build())
                }
                if (iterations >= MAX_ITERATIONS) break
            }
            emit(ChatEvent.Done)
        } catch (e: RateLimitException) {
            logUpstream(log, "openai", e)
            outcome = BrainErrors.UPSTREAM_RATE_LIMITED
            emit(ChatEvent.Error(BrainErrors.UPSTREAM_RATE_LIMITED, texts.upstreamRateLimited))
        } catch (e: OpenAIServiceException) {
            logUpstream(log, "openai", e)
            outcome = "upstream_${e.statusCode()}"
            emit(ChatEvent.Error(BrainErrors.UPSTREAM_ERROR, texts.upstreamError))
        } catch (e: OpenAIIoException) {
            outcome = "upstream_io"
            emit(ChatEvent.Error(BrainErrors.NETWORK_ERROR, texts.networkError))
        } catch (e: IOException) {
            outcome = "upstream_io"
            emit(ChatEvent.Error(BrainErrors.NETWORK_ERROR, texts.networkError))
        } finally {
            // Solo metadatos: nunca contenido de la conversación.
            val ms = (System.nanoTime() - started) / 1_000_000
            log.info("chat brain=openai turns={} iterations={} outcome={} latencyMs={}", request.history.size, iterations, outcome, ms)
        }
    }.flowOn(Dispatchers.IO)

    internal fun buildParams(request: ChatRequest): ChatCompletionCreateParams {
        val builder = ChatCompletionCreateParams.builder()
            .model(model)
            .maxCompletionTokens(MAX_TOKENS)
            // "none" por defecto: menor latencia para voz y requisito de algunos modelos para usar herramientas.
            .apply { reasoningEffort?.let { reasoningEffort(ReasoningEffort.of(it)) } }
            // Persona estática primero (aprovecha la caché automática de prefijos) y contexto variable después.
            .addSystemMessage(Persona.PERSONA + "\n\n" + Persona.contextBlock(request.locale, request.userName))
            .addTool(gameTool)
        for (turn in HistoryMapping.normalize(request.history)) {
            when (turn.role) {
                Role.USER -> builder.addUserMessage(turn.text)
                Role.PET -> builder.addAssistantMessage(turn.text)
            }
        }
        return builder.build()
    }

    companion object {
        private val log = LoggerFactory.getLogger(OpenAiPetBrain::class.java)
        const val MAX_TOKENS = 4096L
        const val MAX_ITERATIONS = 3

        private fun enumTool(name: String, description: String, field: String, values: List<String>) =
            ChatCompletionFunctionTool.builder()
                .function(
                    FunctionDefinition.builder()
                        .name(name)
                        .description(description)
                        .parameters(
                            FunctionParameters.builder()
                                .putAdditionalProperty("type", JsonValue.from("object"))
                                .putAdditionalProperty("properties", JsonValue.from(mapOf(field to mapOf("type" to "string", "enum" to values))))
                                .putAdditionalProperty("required", JsonValue.from(listOf(field)))
                                .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                                .build(),
                        )
                        .strict(true)
                        .build(),
                )
                .build()

        val emotionTool = enumTool(
            ToolCalls.SET_EMOTION,
            "Changes Pipo's facial expression to match the mood of the reply. Use at most once per reply. Visual only: never mention it out loud.",
            "emotion",
            Emotion.entries.map { it.wireName },
        )

        val gameTool = enumTool(
            ToolCalls.START_GAME,
            "Opens a game on the app screen. Use only after the user has clearly agreed to play that game.",
            "game",
            GameId.entries.map { it.wireName },
        )
    }
}
