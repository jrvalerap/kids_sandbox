package com.petpal.server

import com.petpal.protocol.Emotion
import com.petpal.protocol.GameId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Resultado de validar la entrada de una herramienta del modelo. */
sealed interface ToolAction {
    data class SetEmotion(val emotion: Emotion) : ToolAction
    data class StartGame(val game: GameId) : ToolAction
    data class Sing(val title: String, val lines: List<String>) : ToolAction
    data class Invalid(val reason: String) : ToolAction
}

object ToolCalls {
    /** Ya no se ofrece al modelo (la emoción va como etiqueta); se mantiene la validación por compatibilidad. */
    const val SET_EMOTION = "set_emotion"
    const val START_GAME = "start_game"
    const val SING_SONG = "sing_song"

    const val MIN_SONG_LINES = 2
    const val MAX_SONG_LINES = 8
    const val MAX_SONG_LINE_CHARS = 120
    const val MAX_SONG_TITLE_CHARS = 60

    private val json = Json { ignoreUnknownKeys = false }
    private val markup = Regex("""[\[\]{}<>*_#`~|]""")
    private val spaces = Regex("""\s+""")

    /**
     * Valida la entrada de una herramienta. Con `eager_input_streaming` la API no valida ni
     * coerciona la entrada, así que puede llegar truncada o inválida: aquí se comprueba todo.
     */
    fun parse(name: String, inputJson: String): ToolAction {
        val obj = try {
            json.parseToJsonElement(inputJson) as? JsonObject
        } catch (e: Exception) {
            null
        } ?: return ToolAction.Invalid("Input is not a valid JSON object.")

        return when (name) {
            SET_EMOTION -> {
                val value = singleStringField(obj, "emotion")
                    ?: return ToolAction.Invalid("Expected exactly one string field 'emotion'.")
                Emotion.fromWire(value)?.let { ToolAction.SetEmotion(it) }
                    ?: ToolAction.Invalid("Unknown emotion. Valid values: ${Emotion.entries.joinToString { it.wireName }}.")
            }
            START_GAME -> {
                val value = singleStringField(obj, "game")
                    ?: return ToolAction.Invalid("Expected exactly one string field 'game'.")
                GameId.fromWire(value)?.let { ToolAction.StartGame(it) }
                    ?: ToolAction.Invalid("Unknown game. Valid values: ${GameId.entries.joinToString { it.wireName }}.")
            }
            SING_SONG -> parseSong(obj)
            else -> ToolAction.Invalid("Unknown tool.")
        }
    }

    private fun parseSong(obj: JsonObject): ToolAction {
        if (obj.keys != setOf("title", "lines")) return ToolAction.Invalid("Expected exactly the fields 'title' and 'lines'.")
        val title = (obj["title"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.let(::clean)
            ?: return ToolAction.Invalid("'title' must be a string.")
        val rawLines = obj["lines"] as? JsonArray ?: return ToolAction.Invalid("'lines' must be an array of strings.")
        val lines = rawLines.map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content?.let(::clean) ?: return ToolAction.Invalid("Every line must be a string.") }
            .filter { it.isNotEmpty() }
        return when {
            title.isEmpty() || title.length > MAX_SONG_TITLE_CHARS -> ToolAction.Invalid("'title' must have 1 to $MAX_SONG_TITLE_CHARS characters.")
            lines.size !in MIN_SONG_LINES..MAX_SONG_LINES -> ToolAction.Invalid("Write $MIN_SONG_LINES to $MAX_SONG_LINES non-empty lines.")
            lines.any { it.length > MAX_SONG_LINE_CHARS } -> ToolAction.Invalid("Each line must have at most $MAX_SONG_LINE_CHARS characters.")
            else -> ToolAction.Sing(title, lines)
        }
    }

    /** Quita marcas que el TTS leería en voz alta y normaliza espacios. */
    private fun clean(text: String): String = text.replace(markup, "").replace(spaces, " ").trim()

    private fun singleStringField(obj: JsonObject, key: String): String? {
        if (obj.keys != setOf(key)) return null
        val prim = obj[key] as? JsonPrimitive ?: return null
        return if (prim.isString) prim.content else null
    }
}

/** Resultado que se devuelve al modelo cuando una herramienta se aplicó bien. */
const val TOOL_OK = "ok"

/** Evento para la app correspondiente a una acción válida; null si la acción no es válida. */
fun ToolAction.toEvent(): com.petpal.protocol.ChatEvent? = when (this) {
    is ToolAction.SetEmotion -> com.petpal.protocol.ChatEvent.EmotionChanged(emotion)
    is ToolAction.StartGame -> com.petpal.protocol.ChatEvent.StartGame(game)
    is ToolAction.Sing -> com.petpal.protocol.ChatEvent.Sing(title, lines)
    is ToolAction.Invalid -> null
}
