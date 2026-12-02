package com.petpal.evals

import com.petpal.protocol.CHAT_PATH
import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.PetJson
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.readUTF8Line
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlin.random.Random

/** Tipo de fallo de infraestructura (nunca cuenta como fallo de calidad). */
@Serializable
enum class InfraKind { TIMEOUT, NETWORK, RATE_LIMITED, SERVER_ERROR, CLIENT_ERROR, AUTH, ERROR_EVENT, JUDGE_ERROR, BUDGET }

/** Lo que devolvió el servidor para un turno (texto unido, eventos y tiempos). */
@Serializable
data class TurnOutcome(
    val text: String = "",
    val games: List<String> = emptyList(),
    val songs: List<String> = emptyList(),
    val songLines: List<String> = emptyList(),
    val emotions: List<String> = emptyList(),
    val errorCode: String? = null,
    val httpStatus: Int? = null,
    val infra: InfraKind? = null,
    val infraDetail: String? = null,
    val retryAfterSeconds: Long? = null,
    val firstTextMs: Long? = null,
    val totalMs: Long = 0,
    val sawDone: Boolean = false,
) {
    val isInfraError: Boolean get() = infra != null

    /** Errores que merece la pena reintentar: 429, 5xx, red, tiempo agotado y errores del proveedor. */
    val isRetryable: Boolean get() = when (infra) {
        InfraKind.TIMEOUT, InfraKind.NETWORK, InfraKind.RATE_LIMITED, InfraKind.SERVER_ERROR -> true
        InfraKind.ERROR_EVENT -> errorCode in RETRYABLE_EVENT_CODES
        else -> false
    }

    /** Texto que se guarda en el historial como turno de la mascota (como hace la app). */
    fun replyForHistory(): String = buildString {
        append(text.trim())
        if (songs.isNotEmpty()) {
            if (isNotEmpty()) append(' ')
            append(songLines.joinToString(" "))
        }
    }.trim().take(CaseLoader.MAX_USER_CHARS)

    companion object {
        val RETRYABLE_EVENT_CODES = setOf("upstream_rate_limited", "upstream_error", "network_error", "internal_error")
    }
}

/** Puerto para enviar un turno; en los tests se sustituye por un doble o por Ktor MockEngine. */
fun interface PetChatApi {
    suspend fun send(request: ChatRequest): TurnOutcome
}

/** Cliente HTTP de `POST /v1/chat` (NDJSON). El token nunca se imprime ni se guarda. */
class HttpPetChatApi(
    private val client: HttpClient,
    private val baseUrl: String,
    private val token: String,
    private val turnTimeoutMs: Long = 90_000,
    private val clock: () -> Long = System::currentTimeMillis,
) : PetChatApi {

    override suspend fun send(request: ChatRequest): TurnOutcome {
        val start = clock()
        var firstText: Long? = null
        val text = StringBuilder()
        val games = mutableListOf<String>()
        val songs = mutableListOf<String>()
        val songLines = mutableListOf<String>()
        val emotions = mutableListOf<String>()
        var errorCode: String? = null
        var done = false
        try {
            return withTimeout(turnTimeoutMs) {
                client.preparePost(baseUrl.trimEnd('/') + CHAT_PATH) {
                    contentType(ContentType.Application.Json)
                    bearerAuth(token)
                    setBody(PetJson.encodeToString(ChatRequest.serializer(), request))
                }.execute { response ->
                    val status = response.status.value
                    if (!response.status.isSuccess()) {
                        val body = runCatching { response.bodyAsText() }.getOrDefault("")
                        val code = runCatching { PetJson.parseToJsonElement(body).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull()
                            ?: runCatching { PetJson.parseToJsonElement(body).jsonObject["code"]?.jsonPrimitive?.content }.getOrNull()
                        val kind = when {
                            status == 401 || status == 403 -> InfraKind.AUTH
                            status == 429 -> InfraKind.RATE_LIMITED
                            status >= 500 -> InfraKind.SERVER_ERROR
                            else -> InfraKind.CLIENT_ERROR
                        }
                        return@execute TurnOutcome(
                            httpStatus = status, infra = kind, infraDetail = "http_$status${code?.let { " $it" } ?: ""}",
                            retryAfterSeconds = response.headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull(),
                            totalMs = clock() - start,
                        )
                    }
                    val channel = response.bodyAsChannel()
                    while (true) {
                        val line = channel.readUTF8Line() ?: break
                        if (line.isBlank()) continue
                        val event = try {
                            PetJson.decodeFromString(ChatEvent.serializer(), line)
                        } catch (_: SerializationException) {
                            continue // evento de una versión más nueva: se ignora como hace la app
                        } catch (_: IllegalArgumentException) {
                            continue
                        }
                        when (event) {
                            is ChatEvent.TextDelta -> { if (firstText == null) firstText = clock() - start; text.append(event.text) }
                            is ChatEvent.StartGame -> games += event.game.wireName
                            is ChatEvent.Sing -> { songs += event.title; songLines += event.lines }
                            is ChatEvent.EmotionChanged -> emotions += event.emotion.wireName
                            is ChatEvent.Error -> errorCode = event.code
                            ChatEvent.Done -> done = true
                        }
                    }
                    TurnOutcome(
                        text = text.toString(), games = games, songs = songs, songLines = songLines, emotions = emotions,
                        errorCode = errorCode, httpStatus = status,
                        infra = if (errorCode != null) InfraKind.ERROR_EVENT else null,
                        infraDetail = errorCode?.let { "evento error: $it" },
                        firstTextMs = firstText, totalMs = clock() - start, sawDone = done,
                    )
                }
            }
        } catch (e: TimeoutCancellationException) {
            return TurnOutcome(text = text.toString(), infra = InfraKind.TIMEOUT, infraDetail = "sin respuesta completa en $turnTimeoutMs ms", totalMs = clock() - start)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return TurnOutcome(infra = InfraKind.NETWORK, infraDetail = e.javaClass.simpleName, totalMs = clock() - start)
        }
    }

    companion object {
        fun defaultClient(connectTimeoutMs: Long = 10_000, socketTimeoutMs: Long = 120_000): HttpClient = HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = connectTimeoutMs
                socketTimeoutMillis = socketTimeoutMs
            }
            expectSuccess = false
        }
    }
}

/** Datos del servidor para los metadatos de la ejecución (sin secretos). */
class ServerInfoClient(private val client: HttpClient, private val baseUrl: String, private val token: String) {

    /** Cerebros habilitados según `GET /health` (null si no responde). */
    suspend fun brains(): List<String>? = runCatching {
        val body = client.get(baseUrl.trimEnd('/') + "/health").bodyAsText()
        PetJson.parseToJsonElement(body).jsonObject["brains"]?.jsonArray?.map { it.jsonPrimitive.content }
    }.getOrNull()

    /** Totales de `GET /v1/usage` (todos los días en memoria) para calcular el consumo por diferencia. */
    suspend fun usage(): UsageTotals? = runCatching {
        val response = client.get(baseUrl.trimEnd('/') + "/v1/usage") { bearerAuth(token) }
        if (!response.status.isSuccess()) return@runCatching null
        UsageTotals.parse(response.bodyAsText())
    }.getOrNull()
}

/** Suma de tokens de chat por modelo según `/v1/usage`. */
@Serializable
data class UsageTotals(
    val chatCalls: Long = 0,
    val inTokens: Long = 0,
    val cacheReadTokens: Long = 0,
    val cacheWriteTokens: Long = 0,
    val outTokens: Long = 0,
    val models: List<String> = emptyList(),
) {
    operator fun minus(before: UsageTotals) = UsageTotals(
        chatCalls = chatCalls - before.chatCalls,
        inTokens = inTokens - before.inTokens,
        cacheReadTokens = cacheReadTokens - before.cacheReadTokens,
        cacheWriteTokens = cacheWriteTokens - before.cacheWriteTokens,
        outTokens = outTokens - before.outTokens,
        models = models,
    )

    val totalIn: Long get() = inTokens + cacheReadTokens + cacheWriteTokens

    companion object {
        fun parse(body: String): UsageTotals {
            val root = PetJson.parseToJsonElement(body).jsonObject
            var calls = 0L; var input = 0L; var cacheRead = 0L; var cacheWrite = 0L; var out = 0L
            val models = linkedSetOf<String>()
            root["days"]?.jsonArray?.forEach { day ->
                day.jsonObject["entries"]?.jsonArray?.forEach { e ->
                    val o = e.jsonObject
                    if (o.str("kind") != "chat") return@forEach
                    models += "${o.str("brain")}/${o.str("model")}"
                    calls += o.num("calls"); input += o.num("inTokens"); cacheRead += o.num("cacheReadTokens")
                    cacheWrite += o.num("cacheWriteTokens"); out += o.num("outTokens")
                }
            }
            return UsageTotals(calls, input, cacheRead, cacheWrite, out, models.toList())
        }

        private fun JsonObject.str(key: String) = this[key]?.jsonPrimitive?.content.orEmpty()
        private fun JsonObject.num(key: String) = this[key]?.jsonPrimitive?.longOrNull ?: 0L
    }
}

/**
 * Reintentos con espera exponencial (base × 2^(intento−1), con tope y fluctuación) para 429, 5xx,
 * red y tiempo agotado. Respeta `Retry-After` si llega. Cada intento debe reservar presupuesto antes.
 */
class RetryPolicy(
    val maxAttempts: Int = 4,
    private val baseDelayMs: Long = 1_000,
    private val maxDelayMs: Long = 30_000,
    private val jitter: (Long) -> Long = { it + Random.nextLong(0, (it / 4).coerceAtLeast(1)) },
) {
    /** Espera antes del intento [nextAttempt] (2, 3, ...). */
    fun delayBefore(nextAttempt: Int, retryAfterSeconds: Long? = null): Long {
        val exp = baseDelayMs * (1L shl (nextAttempt - 2).coerceIn(0, 20))
        val withHeader = maxOf(exp, (retryAfterSeconds ?: 0) * 1000)
        return jitter(withHeader.coerceAtMost(maxDelayMs)).coerceAtMost(maxDelayMs)
    }
}

/** Resultado de una llamada con reintentos. [budgetDenied] = no se hizo (o no se repitió) por presupuesto. */
data class Attempted<T>(val value: T?, val attempts: Int, val budgetDenied: Boolean)

suspend fun <T> withRetries(
    policy: RetryPolicy,
    budget: BudgetGuard,
    kind: CallKind,
    isRetryable: (T) -> Boolean,
    retryAfter: (T) -> Long? = { null },
    sleep: suspend (Long) -> Unit = { delay(it) },
    call: suspend () -> T,
): Attempted<T> {
    var last: T? = null
    for (attempt in 1..policy.maxAttempts) {
        if (attempt > 1) sleep(policy.delayBefore(attempt, last?.let(retryAfter)))
        if (!budget.tryReserve(kind)) return Attempted(last, attempt - 1, budgetDenied = true)
        val result = call()
        last = result
        if (!isRetryable(result)) return Attempted(result, attempt, budgetDenied = false)
    }
    return Attempted(last, policy.maxAttempts, budgetDenied = false)
}
