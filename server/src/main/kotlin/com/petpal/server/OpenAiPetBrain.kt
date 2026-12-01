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
import com.openai.models.chat.completions.ChatCompletionStreamOptions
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
    /** Idioma con el que se precalienta la persona (debe coincidir con el de los usuarios para aprovechar la caché). */
    private val warmUpLocale: String = "es-ES",
    /** Medidor de tokens (log `usage` y agregado de `/v1/usage`). */
    private val usageMeter: UsageMeter = UsageMeter.shared,
    clientProvider: () -> OpenAIClient = { OpenAIOkHttpClient.fromEnv() },
) : PetBrainService {

    private val client: OpenAIClient by lazy(clientProvider)

    override fun reply(request: ChatRequest): Flow<ChatEvent> = flow {
        val started = System.nanoTime()
        lastUseMillis = System.currentTimeMillis()
        val texts = ServerTexts.forLocale(request.locale)
        var iterations = 0
        var outcome = "ok"
        var usage = TokenUsage.NONE
        try {
            // include_usage: el último fragmento del stream trae el consumo de tokens (sin opciones, no llega).
            val params = buildParams(request).toBuilder()
                .streamOptions(ChatCompletionStreamOptions.builder().includeUsage(true).build())
            var usedTool = false
            while (true) {
                iterations++
                val accumulator = ChatCompletionAccumulator.create()
                client.chat().completions().createStreaming(params.build()).use { stream ->
                    for (chunk in stream.stream().iterator()) {
                        accumulator.accumulate(chunk)
                        chunk.usage().getOrNull()?.let { usage += TokenUsage.fromOpenAi(it) }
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
                            usedTool = true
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
            // Los modelos pequeños a menudo responden "¡vamos al vaquerito!" sin llamar a start_game:
            // si el niño pidió explícitamente un juego concreto, se abre igualmente.
            if (smallModelTweaks && !usedTool && !AppEvents.lastTurnIsAppEvent(request.history)) {
                val lastUser = request.history.lastOrNull()?.takeIf { it.role == Role.USER }?.text
                lastUser?.let { GameCatalog.explicitRequest(it, FeatureSet.of(request).games) }?.let { game ->
                    log.info("tool brain={} name=start_game valid=true source=intent_fallback", brainName)
                    out(ChatEvent.StartGame(game))
                }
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
            usageMeter.record(brainName, model, UsageMeter.KIND_CHAT, outcome, ms, usage, calls = iterations)
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Precalienta un modelo local: lo carga en memoria y deja procesada la persona (Ollama reutiliza
     * el prefijo del prompt), así la primera conversación no espera ~45 s. Con un proveedor en la nube
     * no hace nada (costaría dinero).
     */
    override suspend fun warmUp() {
        if (!smallModelTweaks) return
        // Si hubo conversación hace poco, el modelo ya está cargado y su caché contiene esa
        // conversación: precalentar ahora la sustituiría por la persona sola y el siguiente turno
        // tendría que recalcular todo (en modelos híbridos la caché solo sirve si el prompt nuevo
        // continúa exactamente el anterior).
        if (System.currentTimeMillis() - lastUseMillis < WARM_UP_IDLE_MILLIS) return
        val started = System.nanoTime()
        var usage = TokenUsage.NONE
        var outcome = "error"
        try {
            usage = withContext(Dispatchers.IO) {
                // SOLO la persona (sin mensaje de usuario): cualquier primera pregunta real la continúa
                // y reutiliza la caché. Medido: lectura del prompt 8–9 s → 0,8 s.
                val params = buildParams(ChatRequest(history = emptyList(), locale = warmUpLocale))
                    .toBuilder().maxCompletionTokens(1L).build()
                TokenUsage.fromOpenAi(client.chat().completions().create(params).usage().getOrNull())
            }
            outcome = "ok"
        } finally {
            usageMeter.record(brainName, model, UsageMeter.KIND_WARMUP, outcome, (System.nanoTime() - started) / 1_000_000, usage)
        }
        log.info("brain={} precalentado en {} ms", brainName, (System.nanoTime() - started) / 1_000_000)
    }

    /** Momento del último uso real (para no precalentar en mitad de una conversación). */
    @Volatile private var lastUseMillis = 0L

    internal fun buildParams(request: ChatRequest): ChatCompletionCreateParams {
        val builder = ChatCompletionCreateParams.builder()
            .model(model)
            // Modelos pequeños: tope bajo para que una generación desbocada (p. ej. una canción sin fin
            // dentro de la herramienta) no tenga la CPU ocupada minutos. 512 da para 8 versos de sobra.
            .maxCompletionTokens(if (smallModelTweaks) SMALL_MODEL_MAX_TOKENS else MAX_TOKENS)
            // "none" por defecto: menor latencia para voz y requisito de algunos modelos para usar herramientas.
            .apply { reasoningEffort?.let { reasoningEffort(ReasoningEffort.of(it)) } }
            // Persona estática primero (aprovecha la caché automática de prefijos) y contexto variable después.
            .addSystemMessage(Persona.systemPrompt(FeatureSet.of(request)) + "\n\n" + Persona.contextBlock(request.locale, request.userName, request.personality, request.ageBand))
            // Herramientas de esta petición (sin las desactivadas por los padres); las estándar, ya traducidas.
            .apply { PetTools.specsFor(request).forEach { spec -> addTool(toolsBySpec[spec] ?: spec.toOpenAiTool()) } }
        for (turn in HistoryMapping.normalize(request.history)) {
            when (turn.role) {
                Role.USER -> builder.addUserMessage(turn.text)
                Role.PET -> builder.addAssistantMessage(turn.text)
            }
        }
        // Los avisos de la app van en inglés y los modelos pequeños contestan en inglés: recordatorio
        // final de idioma. Solo en ese caso, porque un mensaje al final rompe la reutilización de la
        // caché en el turno siguiente.
        if (smallModelTweaks && AppEvents.lastTurnIsAppEvent(request.history)) {
            builder.addSystemMessage(Persona.appEventReminder(request.locale))
        }
        return builder.build()
    }

    companion object {
        private val log = LoggerFactory.getLogger(OpenAiPetBrain::class.java)
        const val MAX_TOKENS = 4096L
        const val SMALL_MODEL_MAX_TOKENS = 512L
        const val MAX_ITERATIONS = 3
        /** No precalentar si hubo conversación en estos últimos milisegundos. */
        const val WARM_UP_IDLE_MILLIS = 3 * 60 * 1000L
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

        private val toolsBySpec: Map<ToolSpec, ChatCompletionFunctionTool> = PetTools.all.associateWith { it.toOpenAiTool() }
        val tools: List<ChatCompletionFunctionTool> = toolsBySpec.values.toList()
    }
}
