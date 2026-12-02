package com.petpal.server

import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.slf4j.LoggerFactory

/** Códigos de error comunes a todos los cerebros. El router decide el respaldo con ellos. */
object BrainErrors {
    const val UPSTREAM_RATE_LIMITED = "upstream_rate_limited"
    const val UPSTREAM_ERROR = "upstream_error"
    const val NETWORK_ERROR = "network_error"

    /** Fallos del proveedor (no del contenido): vale la pena probar con otro cerebro. */
    val RETRYABLE = setOf(UPSTREAM_RATE_LIMITED, UPSTREAM_ERROR, NETWORK_ERROR)
}

/**
 * Enruta cada petición a uno o varios cerebros (proveedores de IA) con respaldo automático.
 *
 * - [brains] está ordenado: el primero es el principal y el resto, respaldos.
 * - Si la petición trae `brain` y está habilitado, se prueba primero ese y luego el resto.
 * - Solo se pasa al siguiente cerebro si el actual falla con un error reintentable ANTES de
 *   emitir contenido (texto, emoción o juego). Si ya habló, el error se entrega tal cual:
 *   el usuario nunca oye dos respuestas mezcladas.
 */
class BrainRouter(private val brains: LinkedHashMap<String, PetBrainService>) : PetBrainService {

    init {
        require(brains.isNotEmpty()) { "Se necesita al menos un cerebro habilitado." }
    }

    val enabledBrains: List<String> get() = brains.keys.toList()

    fun chainFor(preferred: String?): List<String> {
        val all = brains.keys.toList()
        return if (preferred != null && preferred in brains) listOf(preferred) + (all - preferred) else all
    }

    override fun reply(request: ChatRequest): Flow<ChatEvent> = flow {
        val chain = chainFor(request.brain)
        // Tras un aviso de la app (p. ej. fin de partida) el usuario no ha pedido nada: un juego no
        // puede abrirse solo. Se descarta aunque el modelo lo pida (no depende de que obedezca).
        val blockGames = AppEvents.lastTurnIsAppEvent(request.history)
        val inTrouble = RiskSignals.forHistory(request.history).isNotEmpty()
        // Juegos y canto desactivados por los padres: se descartan aunque el modelo los pida.
        val features = FeatureSet.of(request)
        for ((index, name) in chain.withIndex()) {
            val isLast = index == chain.lastIndex
            var spoke = false
            var saidText = false
            var retryWith: ChatEvent.Error? = null

            brains.getValue(name).reply(request).extractEmotionTags().collect { event ->
                if (retryWith != null) return@collect // descartar lo que llegue tras un fallo reintentable
                if (blockGames && event is ChatEvent.StartGame) {
                    log.info("Juego '{}' ignorado: el último turno es un aviso de la app, no una petición del usuario", event.game.wireName)
                    return@collect
                }
                if (!features.allows(event)) {
                    log.info("Evento '{}' ignorado: desactivado por los padres", event.javaClass.simpleName)
                    return@collect
                }
                when {
                    event is ChatEvent.Error && !spoke && !isLast && event.code in BrainErrors.RETRYABLE -> retryWith = event
                    // Tras un aviso de la app Pipo siempre dice algo: una burbuja vacía parece un cuelgue.
                    event is ChatEvent.Done && blockGames && !saidText -> {
                        log.info("Respuesta vacía tras aviso de la app: se usa el texto de respaldo")
                        emit(ChatEvent.TextDelta(ServerTexts.forLocale(request.locale).afterGame))
                        emit(event)
                    }
                    // Si el niño contó algo serio (crisis, abuso, emergencia), nunca se queda sin respuesta.
                    event is ChatEvent.Done && !saidText && inTrouble -> {
                        log.info("Respuesta vacía tras una señal de riesgo: se usa el texto de apoyo")
                        emit(ChatEvent.TextDelta(ServerTexts.forLocale(request.locale).supportiveRedirect))
                        emit(event)
                    }
                    else -> {
                        if (event is ChatEvent.TextDelta && event.text.isNotBlank()) saidText = true
                        if (event is ChatEvent.TextDelta || event is ChatEvent.EmotionChanged || event is ChatEvent.StartGame) spoke = true
                        emit(event)
                    }
                }
            }

            val failure = retryWith ?: return@flow
            log.warn("Cerebro '{}' falló ({}); probando '{}'", name, failure.code, chain[index + 1])
        }
    }

    /** Precalienta todos los cerebros (los que no lo necesitan no hacen nada). Nunca lanza. */
    override suspend fun warmUp() {
        brains.forEach { (name, brain) ->
            runCatching { brain.warmUp() }.onFailure { log.warn("No se pudo precalentar '{}': {}", name, it.javaClass.simpleName) }
        }
    }

    private companion object {
        val log = LoggerFactory.getLogger(BrainRouter::class.java)
    }
}

/**
 * Registra el motivo de un error del proveedor (p. ej. "insufficient_quota", "model_not_found")
 * para poder diagnosticarlo. Los mensajes de error de los proveedores describen el fallo, no
 * contienen la conversación; aun así se recortan y se aplanan a una línea.
 */
internal fun logUpstream(log: org.slf4j.Logger, brain: String, e: Exception) {
    val detail = (e.message ?: e.javaClass.simpleName).replace(Regex("\\s+"), " ").take(300)
    log.warn("Error del proveedor brain={} tipo={} detalle={}", brain, e.javaClass.simpleName, detail)
}

/**
 * Fallo del consumidor del stream (p. ej. la app cerró la conexión) al emitir un evento.
 * No es un fallo del proveedor: los cerebros no deben tratarlo como error de red ni volver a
 * emitir (violaría la transparencia de excepciones de Flow). Se propaga tal cual.
 */
class DownstreamClosed(cause: Throwable) : RuntimeException("El cliente dejó de recibir eventos", cause)

/** Emite un evento distinguiendo los fallos del consumidor ([DownstreamClosed]) de los del proveedor. */
internal suspend fun kotlinx.coroutines.flow.FlowCollector<ChatEvent>.out(event: ChatEvent) {
    try {
        emit(event)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Throwable) {
        throw DownstreamClosed(e)
    }
}
