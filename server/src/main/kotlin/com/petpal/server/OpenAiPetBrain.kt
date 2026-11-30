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
import kotlinx.coroutines.withContext
import com.petpal.protocol.ChatTurn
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
    /** Nombre del cerebro en los logs ("openai", "local"…): la misma clase sirve a cualquier API compatible. */
    private val brainName: String = ServerConfig.BRAIN_OPENAI,
    /** Modelos pequeños (local): quitar comillas que envuelven la respuesta y precalentar al arrancar. */
    private val smallModelTweaks: Boolean = false,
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
                            val clean = if (smallModelTweaks) text?.replace(QUOTES, "") else text
                            if (!clean.isNullOrEmpty()) out(ChatEvent.TextDelta(clean))
                        }
                    }
                }
                val choice = accumulator.chatCompletion().choices().firstOrNull() ?: break
                val message = choice.message()

                if (message.refusal().getOrNull() != null) {
                    outcome = "refusal"
                    out(ChatEvent.TextDelta(texts.refusalRedirect))
                    break
                }
                val toolCalls = message.toolCalls().getOrNull().orEmpty()
                if (choice.finishReason() != ChatCompletion.Choice.FinishReason.TOOL_CALLS || toolCalls.isEmpty()) break

                var sang = false
                params.addMessage(message)
                for (call in toolCalls) {
                    val function = call.asFunction()
                    val action = ToolCalls.parse(function.function().name(), function.function().arguments())
                    log.info("tool brain={} name={} valid={}", brainName, function.function().name(), action !is ToolAction.Invalid)
                    val result = when (val event = action.toEvent()) {
                        null -> "error: ${(action as ToolAction.Invalid).reason}"
                        else -> {
                            out(event)
                            if (event is ChatEvent.Sing || event is ChatEvent.StartGame) sang = true
                            TOOL_OK
                        }
                    }
                    params.addMessage(ChatCompletionToolMessageParam.builder().toolCallId(function.id()).content(result).build())
                }
                // Tras cantar o abrir un juego el turno termina: un texto posterior sonaría antes de la canción
                // (o con el juego ya abierto) y costaría otra llamada al modelo.
                if (sang || iterations >= MAX_ITERATIONS) break
            }
            out(ChatEvent.Done)
        } catch (e: RateLimitException) {
            logUpstream(log, brainName, e)
            outcome = BrainErrors.UPSTREAM_RATE_LIMITED
            emit(ChatEvent.Error(BrainErrors.UPSTREAM_RATE_LIMITED, texts.upstreamRateLimited))
        } catch (e: OpenAIServiceException) {
            logUpstream(log, brainName, e)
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
            log.info("chat brain={} turns={} iterations={} outcome={} latencyMs={}", brainName, request.history.size, iterations, outcome, ms)
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Precalienta un modelo local: lo carga en memoria y deja procesada la persona (Ollama reutiliza
     * el prefijo del prompt), así la primera conversación no espera ~45 s. Con un proveedor en la nube
     * no hace nada (costaría dinero).
     */
    override suspend fun warmUp() {
        if (!smallModelTweaks) return
        val started = System.nanoTime()
        withContext(Dispatchers.IO) {
            val params = buildParams(ChatRequest(history = listOf(ChatTurn(Role.USER, "hola")), locale = "es-ES"))
                .toBuilder().maxCompletionTokens(1L).build()
            client.chat().completions().create(params)
        }
        log.info("brain={} precalentado en {} ms", brainName, (System.nanoTime() - started) / 1_000_000)
    }

    internal fun buildParams(request: ChatRequest): ChatCompletionCreateParams {
        val builder = ChatCompletionCreateParams.builder()
            .model(model)
            .maxCompletionTokens(MAX_TOKENS)
            // "none" por defecto: menor latencia para voz y requisito de algunos modelos para usar herramientas.
            .apply { reasoningEffort?.let { reasoningEffort(ReasoningEffort.of(it)) } }
            // Persona estática primero (aprovecha la caché automática de prefijos) y contexto variable después.
            .addSystemMessage(Persona.PERSONA + "\n\n" + Persona.contextBlock(request.locale, request.userName))
            .apply { tools.forEach { addTool(it) } }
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
        /** Comillas rectas y tipográficas con las que los modelos pequeños envuelven la respuesta. */
        private val QUOTES = Regex("[\"“”]")

        /** Traduce una [ToolSpec] común al tipo del SDK de OpenAI. */
        private fun ToolSpec.toOpenAiTool(): ChatCompletionFunctionTool =
            ChatCompletionFunctionTool.builder()
                .function(
                    FunctionDefinition.builder()
                        .name(name)
                        .description(description)
                        .parameters(
                            FunctionParameters.builder()
                                .putAdditionalProperty("type", JsonValue.from("object"))
                                .putAdditionalProperty("properties", JsonValue.from(properties))
                                .putAdditionalProperty("required", JsonValue.from(required))
                                .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                                .build(),
                        )
                        .strict(true)
                        .build(),
                )
                .build()

        val tools: List<ChatCompletionFunctionTool> = PetTools.all.map { it.toOpenAiTool() }
    }
}
