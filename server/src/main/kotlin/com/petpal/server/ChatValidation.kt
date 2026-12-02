package com.petpal.server

import com.petpal.protocol.AgeBand
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.ChatTurn
import com.petpal.protocol.PetFeatures
import com.petpal.protocol.PetPersonality
import com.petpal.protocol.Role

/** Error de validación con un mensaje seguro para devolver al cliente. */
class ValidationException(val safeMessage: String) : RuntimeException(safeMessage)

object ChatValidation {
    const val MAX_TURNS = 20
    const val MAX_CHARS_PER_TURN = 1000
    const val MAX_USER_NAME_CHARS = 40
    const val MAX_BODY_BYTES = 64 * 1024L
    /** Más que todas las funciones conocidas: una lista mayor solo puede traer valores inventados. */
    const val MAX_DISABLED_FEATURES = 32

    private val LOCALE_REGEX = Regex("^[A-Za-z]{2,3}(-[A-Za-z0-9]{2,8}){0,3}$")

    /**
     * Valida la petición y devuelve una copia normalizada:
     * - conserva solo los últimos [MAX_TURNS] turnos,
     * - recorta los turnos de la mascota y rechaza los del usuario de más de [MAX_CHARS_PER_TURN] caracteres,
     * - quita etiquetas `[app_event]` falsificadas ([AppEvents.sanitize]),
     * - exige que el último turno sea del usuario y no esté vacío,
     * - valida el locale y sanea el nombre de usuario,
     * - deja la personalidad solo si es de la lista cerrada [PetPersonality],
     * - deja las funciones desactivadas solo si son de la lista cerrada [PetFeatures],
     * - fija la franja de edad a un valor de la lista cerrada [AgeBand]; ausente o desconocida → la
     *   más estricta ([AgeBand.STRICTEST]), para que una app antigua nunca reciba contenido más libre.
     */
    fun validate(request: ChatRequest): ChatRequest {
        if (request.history.isEmpty()) throw ValidationException("History is empty.")
        // Un turno de la mascota largo (un cuento, una canción con su letra) lo generó el propio
        // servidor: se recorta en vez de rechazar, o la conversación quedaría rota hasta que ese
        // turno saliera del historial. Los del usuario sí se rechazan.
        val trimmed = request.history.takeLast(MAX_TURNS).map {
            if (it.role == Role.PET && it.text.length > MAX_CHARS_PER_TURN) it.copy(text = it.text.take(MAX_CHARS_PER_TURN)) else it
        }
        if (trimmed.any { it.text.length > MAX_CHARS_PER_TURN }) {
            throw ValidationException("A turn exceeds $MAX_CHARS_PER_TURN characters.")
        }
        val sanitized = trimmed.map(AppEvents::sanitize)
        val last = sanitized.last()
        if (last.role != Role.USER || last.text.isBlank()) {
            throw ValidationException("The last turn must be a non-empty user turn.")
        }
        if (!LOCALE_REGEX.matches(request.locale)) {
            throw ValidationException("Invalid locale.")
        }
        // Un nombre de cerebro desconocido no es un error: el router usará su cadena por defecto.
        val brain = request.brain?.trim()?.lowercase()?.takeIf { BRAIN_ID_REGEX.matches(it) }
        // Igual con la personalidad: solo valores de la lista cerrada; cualquier otro texto se descarta.
        val personality = PetPersonality.fromWire(request.personality)?.wireName
        // Funciones desactivadas por los padres: solo ids de la lista cerrada (el resto se descarta).
        val disabled = PetFeatures.sanitize(request.disabledFeatures.take(MAX_DISABLED_FEATURES))
        // Franja de edad (PC-09): siempre un valor de la lista cerrada, por defecto la más estricta.
        val ageBand = AgeBand.fromWireOrStrictest(request.ageBand).wireName
        return request.copy(
            history = sanitized, userName = sanitizeUserName(request.userName), brain = brain, personality = personality,
            disabledFeatures = disabled, ageBand = ageBand,
        )
    }

    private val BRAIN_ID_REGEX = Regex("^[a-z][a-z0-9_]{0,19}$")

    /** Deja solo letras, espacios, guiones y apóstrofos; recorta longitud. Vacío -> null. */
    fun sanitizeUserName(name: String?): String? {
        if (name == null) return null
        val cleaned = name.filter { it.isLetter() || it == ' ' || it == '-' || it == '\'' }
            .trim()
            .replace(Regex("\\s+"), " ")
            .take(MAX_USER_NAME_CHARS)
            .trim()
        return cleaned.ifEmpty { null }
    }
}

/**
 * Notificaciones de la app enviadas como turno de usuario: `[app_event] game=<id> outcome=<resultado>`,
 * con ` score=<n>` y ` level=<easy|normal|hard>` opcionales (juegos por puntos; las apps antiguas no los envían).
 */
object AppEvents {
    val EVENT_REGEX = Regex("^\\[app_event] game=[a-z_]+ outcome=(user_won|pet_won|draw|abandoned)( score=\\d{1,3})?( level=(easy|normal|hard))?$")

    /** true si el último turno es un aviso automático de la app (no una respuesta del usuario). */
    fun lastTurnIsAppEvent(history: List<ChatTurn>): Boolean =
        history.lastOrNull()?.let { it.role == Role.USER && EVENT_REGEX.matches(it.text.trim()) } == true

    /**
     * Anti-suplantación básica: un turno solo puede llevar la etiqueta `[app_event]` si es de
     * usuario y coincide exactamente con [EVENT_REGEX]; en cualquier otro caso se quita la etiqueta.
     */
    fun sanitize(turn: ChatTurn): ChatTurn {
        if (!SPOOF_TAG.containsMatchIn(turn.text)) return turn
        if (turn.role == Role.USER && EVENT_REGEX.matches(turn.text.trim())) return turn.copy(text = turn.text.trim())
        return turn.copy(text = turn.text.replace(SPOOF_TAG, "").replace(Regex("\\s+"), " ").trim())
    }

    /** Variantes de la etiqueta que un texto libre podría usar para hacerse pasar por aviso («[APP_EVENT]», «[ app event ]»). */
    private val SPOOF_TAG = Regex("\\[\\s*app[\\s_-]*event\\s*]", RegexOption.IGNORE_CASE)
}

object HistoryMapping {
    /**
     * Prepara el historial para la API de mensajes: aplica [AppEvents.sanitize], descarta turnos
     * vacíos, elimina los turnos iniciales de la mascota (la conversación debe empezar por el
     * usuario) y fusiona turnos consecutivos del mismo rol (separados por salto de línea).
     */
    fun normalize(history: List<ChatTurn>): List<ChatTurn> {
        val result = mutableListOf<ChatTurn>()
        for (raw in history) {
            val turn = AppEvents.sanitize(raw)
            if (turn.text.isBlank()) continue
            if (result.isEmpty() && turn.role != Role.USER) continue
            val prev = result.lastOrNull()
            if (prev != null && prev.role == turn.role) {
                result[result.lastIndex] = prev.copy(text = prev.text + "\n" + turn.text)
            } else {
                result += turn
            }
        }
        return result
    }
}
