package com.petpal.server

import com.petpal.protocol.AgeBand
import com.petpal.protocol.CHAT_PATH
import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.NDJSON_CONTENT_TYPE
import com.petpal.protocol.PetJson
import com.petpal.protocol.WORDS_PATH
import com.petpal.protocol.WordsRequest
import com.petpal.protocol.WordsResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.engine.connector
import io.ktor.utils.io.ClosedByteChannelException
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.request.receive
import io.ktor.server.response.respondText
import io.ktor.server.response.respondBytesWriter
import io.ktor.util.cio.ChannelWriteException
import io.ktor.utils.io.ClosedWriteChannelException
import io.ktor.utils.io.writeStringUtf8
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.filter
import org.slf4j.LoggerFactory
import org.slf4j.event.Level
import java.security.MessageDigest

private val log = LoggerFactory.getLogger("com.petpal.server.Application")

fun main() {
    val config = ServerConfig.fromEnv()
    val brain = BrainRouter(BrainFactory.build(config))
    val words = WordService.build(config, brain.enabledBrains)
    log.info(
        "PetPal server en puerto {} (cerebros {}, devMode={}, trustProxy={})",
        config.port, brain.enabledBrains, config.devMode, config.trustProxy,
    )
    // Precalentamiento en segundo plano (no retrasa el arranque) y cada pocos minutos, para que un
    // modelo local no se descargue de memoria (Ollama lo hace tras 5 min sin uso).
    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
        while (isActive) {
            brain.warmUp()
            delay(WARM_UP_INTERVAL)
        }
    }
    embeddedServer(
        Netty,
        configure = {
            connector {
                port = config.port
                host = config.host
            }
            // Las respuestas son streams largos: un modelo lento (p. ej. local en CPU) puede tardar
            // más de 10 s (valor por defecto de Netty) en enviar la primera palabra.
            responseWriteTimeoutSeconds = RESPONSE_WRITE_TIMEOUT_SECONDS
        },
    ) {
        module(config, brain, words = words)
    }.start(wait = true)
}

/** Cada cuánto se repite el precalentamiento (por debajo de los 5 min que Ollama mantiene un modelo cargado). */
val WARM_UP_INTERVAL = 4.minutes

/** Tiempo máximo para escribir una respuesta en streaming (Netty usa 10 s por defecto). */
const val RESPONSE_WRITE_TIMEOUT_SECONDS = 300

/** Tamaño máximo del cuerpo de una petición de palabras (locale, número y lista corta de palabras a evitar). */
const val WORDS_MAX_BODY_BYTES = 4_096L

/** Consumo agregado de tokens por día, cerebro, modelo y tipo (solo con el token de la app). */
const val USAGE_PATH = "/v1/usage"

/** Excepciones HTTP propias con mensaje seguro. */
class HttpError(val status: HttpStatusCode, val code: String, val safeMessage: String) : RuntimeException(code)

fun Application.module(
    config: ServerConfig,
    brain: PetBrainService,
    rateLimiter: RateLimiter = RateLimiter(config.rateLimitPerMinute),
    /** Palabras generadas por la IA para «Pastel de letras»; null = la ruta responde una lista vacía. */
    words: WordService? = null,
    /** Agregado diario de tokens que expone `GET /v1/usage`. */
    usage: UsageMeter = UsageMeter.shared,
    /** Filtro de salida (PC-09): revisa cada frase antes de enviarla a la app. */
    safetyFilter: OutputSafetyFilter = TermListSafetyFilter(),
) {
    install(ContentNegotiation) { json(PetJson) }
    install(CallLogging) {
        level = Level.INFO
        // Formato propio: sin cabeceras ni cuerpo (nunca token ni contenido).
        format { call -> "${call.response.status()?.value} ${call.request.local.method.value} ${call.request.local.uri.substringBefore('?')}" }
    }
    install(StatusPages) {
        exception<HttpError> { call, e -> call.respondError(e.status, e.code, e.safeMessage) }
        exception<ValidationException> { call, e -> call.respondError(HttpStatusCode.BadRequest, "invalid_request", e.safeMessage) }
        exception<BadRequestException> { call, _ -> call.respondError(HttpStatusCode.BadRequest, "invalid_request", "Malformed request.") }
        exception<ContentTransformationException> { call, _ -> call.respondError(HttpStatusCode.BadRequest, "invalid_request", "Malformed request.") }
        exception<Throwable> { call, e ->
            if (e is CancellationException) throw e
            if (e is DownstreamClosed || e is ClosedByteChannelException) {
                // La app dejó de esperar (p. ej. su tiempo de espera venció): no es un error del servidor.
                log.info("El cliente cerró la conexión antes de terminar la respuesta")
                return@exception
            }
            log.error("Error no controlado: {}", e.javaClass.simpleName)
            call.respondError(HttpStatusCode.InternalServerError, "internal_error", "Internal error.")
        }
    }

    routing {
        get("/health") {
            // Expone qué cerebros hay habilitados (sin modelos ni detalles de configuración).
            val brains = (brain as? BrainRouter)?.enabledBrains.orEmpty()
            call.respondText(
                PetJson.encodeToString(HealthBody.serializer(), HealthBody("ok", brains)),
                ContentType.Application.Json,
            )
        }

        // Consumo de tokens del día (y de los anteriores que sigan en memoria) para calcular costes.
        // Requiere el token de la app; no contiene datos por usuario, IP ni contenido.
        get(USAGE_PATH) {
            val clientKey = ClientIp.resolve(
                remoteHost = call.request.origin.remoteHost,
                cfConnectingIp = call.request.headers[ClientIp.CF_CONNECTING_IP],
                forwardedFor = call.request.headers[HttpHeaders.XForwardedFor],
                trustProxy = config.trustProxy,
            )
            if (!rateLimiter.tryAcquire(clientKey)) {
                throw HttpError(HttpStatusCode.TooManyRequests, "rate_limited", "Too many requests. Please wait a moment.")
            }
            if (!call.hasValidToken(config.appToken)) {
                throw HttpError(HttpStatusCode.Unauthorized, "unauthorized", "Unauthorized.")
            }
            call.respondText(
                PetJson.encodeToString(UsageReport.serializer(), usage.snapshot()),
                ContentType.Application.Json,
            )
        }

        // Palabras nuevas para «Pastel de letras». Nunca falla hacia la app: ante cualquier problema,
        // lista vacía (la app sigue con su lista local).
        post(WORDS_PATH) {
            val clientKey = ClientIp.resolve(
                remoteHost = call.request.origin.remoteHost,
                cfConnectingIp = call.request.headers[ClientIp.CF_CONNECTING_IP],
                forwardedFor = call.request.headers[HttpHeaders.XForwardedFor],
                trustProxy = config.trustProxy,
            )
            if (!rateLimiter.tryAcquire(clientKey)) {
                throw HttpError(HttpStatusCode.TooManyRequests, "rate_limited", "Too many requests. Please wait a moment.")
            }
            if (!call.hasValidToken(config.appToken)) {
                throw HttpError(HttpStatusCode.Unauthorized, "unauthorized", "Unauthorized.")
            }
            val contentLength = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
            if (contentLength != null && contentLength > WORDS_MAX_BODY_BYTES) {
                throw HttpError(HttpStatusCode.PayloadTooLarge, "payload_too_large", "Request too large.")
            }
            val request = call.receive<WordsRequest>()
            val result = try {
                words?.words(request).orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log.info("words outcome=error type={}", e.javaClass.simpleName)
                emptyList()
            }
            call.respondText(
                PetJson.encodeToString(WordsResponse.serializer(), WordsResponse(result)),
                ContentType.Application.Json,
            )
        }

        post(CHAT_PATH) {
            val clientKey = ClientIp.resolve(
                remoteHost = call.request.origin.remoteHost,
                cfConnectingIp = call.request.headers[ClientIp.CF_CONNECTING_IP],
                forwardedFor = call.request.headers[HttpHeaders.XForwardedFor],
                trustProxy = config.trustProxy,
            )
            if (!rateLimiter.tryAcquire(clientKey)) {
                throw HttpError(HttpStatusCode.TooManyRequests, "rate_limited", "Too many requests. Please wait a moment.")
            }
            if (!call.hasValidToken(config.appToken)) {
                throw HttpError(HttpStatusCode.Unauthorized, "unauthorized", "Unauthorized.")
            }
            val contentLength = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
            if (contentLength != null && contentLength > ChatValidation.MAX_BODY_BYTES) {
                throw HttpError(HttpStatusCode.PayloadTooLarge, "payload_too_large", "Request too large.")
            }

            val validated = ChatValidation.validate(call.receive<ChatRequest>())
            // Contexto del filtro (juegos y modo apoyo) y franja ya validada (ausente o desconocida → la más estricta).
            val safetyContext = SafetyContext.of(validated)
            val band = AgeBand.fromWireOrStrictest(validated.ageBand)
            // Turnos de la mascota reenviados por la app: los manipulados no llegan al modelo (solo se registra cuántos).
            val (request, replacedPetTurns) = PetTurnGuard.sanitize(validated, safetyFilter, band, safetyContext)
            if (replacedPetTurns > 0) log.info("history pet_turns_replaced={}", replacedPetTurns)
            // Señales de riesgo del último turno (los cerebros añaden la nota al contexto): solo la categoría.
            RiskSignals.forHistory(request.history).forEach { log.info("risk signal={}", it.wireName) }

            call.respondBytesWriter(ContentType.parse(NDJSON_CONTENT_TYPE)) {
                try {
                    // Juegos y canto desactivados por los padres no llegan a la app, sea cual sea el cerebro.
                    val features = FeatureSet.of(request)
                    brain.reply(request)
                        .filter { features.allows(it) }
                        .catch { e ->
                            if (e is CancellationException || e is DownstreamClosed) throw e
                            log.error("Fallo en el cerebro: {}", e.javaClass.simpleName)
                            emit(ChatEvent.Error("internal_error", ServerTexts.forLocale(request.locale).internalError))
                        }
                        // Filtro de salida sea cual sea el cerebro: cada frase se revisa antes de salir.
                        // Con el contexto de juego (para no cortar sus palabras) y el modo apoyo (para no tragarse una ayuda).
                        .applyOutputSafety(safetyFilter, band, request.locale, safetyContext)
                        .collect { event ->
                            writeStringUtf8(PetJson.encodeToString(ChatEvent.serializer(), event) + "\n")
                            flush()
                        }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    // La app cortó la respuesta (p. ej. el niño interrumpe con «Me toca»): es normal,
                    // no un fallo del servidor. Se registra sin traza y se termina sin error.
                    if (!e.isClientGone()) throw e
                    log.info("El cliente cerró la conexión antes de terminar la respuesta")
                }
            }
        }
    }
}

/** Fallo por haberse ido la app a mitad de respuesta (en la propia excepción o en su causa). */
private fun Throwable.isClientGone(): Boolean =
    generateSequence(this) { it.cause }.take(8).any {
        it is DownstreamClosed || it is ClosedByteChannelException || it is ClosedWriteChannelException ||
            it is ChannelWriteException
    }

private fun ApplicationCall.hasValidToken(expected: String): Boolean {
    val header = request.headers[HttpHeaders.Authorization] ?: return false
    if (!header.startsWith("Bearer ", ignoreCase = true)) return false
    val provided = header.substring(7).trim()
    return MessageDigest.isEqual(provided.toByteArray(), expected.toByteArray())
}

private suspend fun ApplicationCall.respondError(status: HttpStatusCode, code: String, message: String) {
    val body = PetJson.encodeToString(ErrorBody.serializer(), ErrorBody(code, message))
    respondText(body, ContentType.Application.Json, status)
}

@kotlinx.serialization.Serializable
data class ErrorBody(val error: String, val message: String)

@kotlinx.serialization.Serializable
data class HealthBody(val status: String, val brains: List<String>)
