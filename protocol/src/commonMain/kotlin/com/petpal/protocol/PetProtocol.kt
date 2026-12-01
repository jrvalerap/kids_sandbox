package com.petpal.protocol

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Contrato de red entre la app y el backend de PetPal.
 *
 * - El cliente envía [ChatRequest] (historial completo; el backend no guarda estado).
 * - El backend responde un stream NDJSON: una línea JSON por [ChatEvent].
 *
 * Versionado: cualquier cambio incompatible incrementa [PROTOCOL_VERSION] y la ruta (/v1 -> /v2).
 */
const val PROTOCOL_VERSION = 1
const val CHAT_PATH = "/v1/chat"
const val NDJSON_CONTENT_TYPE = "application/x-ndjson"

val PetJson: Json = Json {
    ignoreUnknownKeys = true      // tolerante a campos nuevos (compatibilidad hacia adelante)
    encodeDefaults = true
    classDiscriminator = "type"
}

@Serializable
enum class Role { @SerialName("user") USER, @SerialName("pet") PET }

@Serializable
data class ChatTurn(val role: Role, val text: String)

@Serializable
data class ChatRequest(
    val history: List<ChatTurn>,
    /** Idioma preferido BCP-47 (p. ej. "es-ES"); la mascota responde en ese idioma. */
    val locale: String = "es-ES",
    /** Nombre o apodo del usuario, si lo dio. Opcional y nunca obligatorio. */
    val userName: String? = null,
    /**
     * Cerebro (proveedor de IA) preferido, p. ej. "claude" u "openai". Opcional: si falta o el
     * servidor no lo tiene habilitado, se usa su cadena por defecto (con respaldo automático).
     */
    val brain: String? = null,
    /**
     * Personalidad de la mascota elegida ([PetPersonality.wireName], p. ej. "playful"). Opcional:
     * el servidor solo acepta valores de la lista cerrada y descarta cualquier otro (nunca usa texto
     * libre del cliente). Cambia el estilo al hablar, nunca las reglas de seguridad de la persona.
     */
    val personality: String? = null,
    /**
     * Funciones que los padres desactivaron en el teléfono ([PetFeatures]: ids de juego y "singing").
     * Opcional (vacío = todo activo, como antes). El servidor solo acepta valores de la lista cerrada,
     * descarta cualquier otro y nunca pasa este texto al prompt: deja de ofrecer esas herramientas.
     */
    val disabledFeatures: List<String> = emptyList(),
    /**
     * Franja de edad elegida por los padres ([AgeBand.wireName]: "4-6", "7-9" o "10-12"). Opcional y
     * compatible hacia atrás: si falta (apps antiguas) o no es de la lista cerrada, el servidor aplica
     * la franja más estricta ([AgeBand.STRICTEST]). Es el único dato del niño que sale del teléfono,
     * y solo como valor de esta lista cerrada (nunca la edad exacta ni la fecha de nacimiento).
     */
    val ageBand: String? = null,
)

/**
 * Franjas de edad para el control de contenido (PC-09, docs/PARENTAL_CONTROLS.md). Viaja como texto
 * ([wireName]) para que servidores y apps de otras versiones toleren valores desconocidos. Están
 * ordenadas de la más estricta a la menos estricta: las franjas solo añaden restricciones sobre la
 * base de seguridad común, nunca la relajan.
 */
enum class AgeBand(val wireName: String) {
    AGES_4_6("4-6"),
    AGES_7_9("7-9"),
    AGES_10_12("10-12");

    /** true si esta franja es al menos tan estricta como [other]. */
    fun isAtLeastAsStrictAs(other: AgeBand): Boolean = ordinal <= other.ordinal

    companion object {
        /** La más estricta: valor por defecto en la app y en el servidor cuando falta o es desconocida. */
        val STRICTEST: AgeBand = AGES_4_6

        fun fromWire(value: String?): AgeBand? {
            val clean = value?.trim() ?: return null
            return entries.firstOrNull { it.wireName == clean }
        }

        /** Valor del cable → franja; ausente o desconocido → [STRICTEST]. */
        fun fromWireOrStrictest(value: String?): AgeBand = fromWire(value) ?: STRICTEST
    }
}

/**
 * Lista cerrada de funciones que los padres pueden desactivar (control parental PC-07): cada juego
 * por su [GameId.wireName] y el canto ([SINGING]).
 */
object PetFeatures {
    const val SINGING = "singing"

    val ALL: Set<String> get() = GameId.entries.mapTo(linkedSetOf()) { it.wireName } + SINGING

    /** Deja solo valores conocidos, sin repetir y en orden estable; cualquier otro texto se descarta. */
    fun sanitize(values: List<String>?): List<String> {
        val known = ALL
        return values.orEmpty().map { it.trim().lowercase() }.filter { it in known }.distinct().sorted()
    }
}

/**
 * Personalidades de las mascotas (lista cerrada). Viaja como texto ([wireName]) en
 * [ChatRequest.personality] para que un servidor antiguo o uno más nuevo toleren valores
 * desconocidos. Añadir una = nuevo valor aquí + estilo en el servidor y en la app.
 */
enum class PetPersonality {
    PLAYFUL, CURIOUS, CALM, SWEET, BRAVE, FUNNY, DREAMY, MUSICAL;

    val wireName: String get() = name.lowercase()

    companion object {
        fun fromWire(value: String?): PetPersonality? {
            val clean = value?.trim()?.lowercase() ?: return null
            return entries.firstOrNull { it.wireName == clean }
        }
    }
}

/** Emociones que la mascota puede expresar. El backend las expone al modelo como herramienta. */
@Serializable
enum class Emotion {
    @SerialName("neutral") NEUTRAL,
    @SerialName("happy") HAPPY,
    @SerialName("excited") EXCITED,
    @SerialName("curious") CURIOUS,
    @SerialName("sad") SAD,
    @SerialName("sleepy") SLEEPY,
    @SerialName("surprised") SURPRISED;

    val wireName: String get() = name.lowercase()

    companion object {
        fun fromWire(value: String): Emotion? = entries.firstOrNull { it.wireName == value }
    }
}

/**
 * Juegos que la mascota puede lanzar. Añadir un juego = nuevo valor aquí + implementación en la app.
 * Compatibilidad: una app antigua que recibe un id que no conoce descarta esa línea del stream
 * (`RemotePetBrain` ignora los eventos que no puede leer), así que no se rompe la conversación.
 */
@Serializable
enum class GameId {
    @SerialName("tic_tac_toe") TIC_TAC_TOE,
    @SerialName("vaquerito") VAQUERITO,
    // Minijuegos visuales (docs/MINIGAMES.md).
    @SerialName("balloons") BALLOONS,
    @SerialName("math_balloons") MATH_BALLOONS,
    @SerialName("critter_hunt") CRITTER_HUNT,
    /** «Pastel de letras»: adivinar una palabra letra a letra; cada fallo, la mascota se come un pedazo. */
    @SerialName("letter_cake") LETTER_CAKE;

    val wireName: String get() = name.lowercase()

    companion object {
        fun fromWire(value: String): GameId? = entries.firstOrNull { it.wireName == value }
    }
}

@Serializable
sealed interface ChatEvent {
    /** Fragmento de texto de la respuesta (streaming). */
    @Serializable @SerialName("text")
    data class TextDelta(val text: String) : ChatEvent

    /** La mascota cambia de emoción (resultado de la herramienta set_emotion). */
    @Serializable @SerialName("emotion")
    data class EmotionChanged(val emotion: Emotion) : ChatEvent

    /** La mascota propone abrir un juego (herramienta start_game). */
    @Serializable @SerialName("start_game")
    data class StartGame(val game: GameId) : ChatEvent

    /**
     * La mascota canta una canción (herramienta sing_song). La letra es original y corta;
     * la app la interpreta verso a verso (voz melódica + música de fondo).
     */
    @Serializable @SerialName("sing")
    data class Sing(val title: String, val lines: List<String>) : ChatEvent

    /** Fin de la respuesta. */
    @Serializable @SerialName("done")
    data object Done : ChatEvent

    /** Error recuperable; [userMessage] es apto para decirlo en voz alta. */
    @Serializable @SerialName("error")
    data class Error(val code: String, val userMessage: String) : ChatEvent
}

// ---------- Palabras para «Pastel de letras» (opcional: la app tiene su lista local de respaldo) ----------

/** Ruta para pedir palabras nuevas generadas por la IA (respuesta JSON normal, no stream). */
const val WORDS_PATH = "/v1/words"

@Serializable
data class WordsRequest(
    /** Idioma BCP-47 de las palabras ("es-ES", "en-US"). */
    val locale: String = "es-ES",
    /** Cuántas palabras se piden (el servidor lo limita). */
    val count: Int = 10,
    /** Palabras ya jugadas que no deben repetirse. */
    val avoid: List<String> = emptyList(),
)

/** Una palabra del juego: texto en minúsculas, emoji de pista y categoría ya traducida. */
@Serializable
data class GameWord(val text: String, val emoji: String, val category: String)

@Serializable
data class WordsResponse(val words: List<GameWord> = emptyList())
