package com.petpal.server

import com.petpal.protocol.Emotion
import com.petpal.protocol.GameId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Resultado de validar la entrada de una herramienta del modelo. */
sealed interface ToolAction {
    data class SetEmotion(val emotion: Emotion) : ToolAction
    data class StartGame(val game: GameId) : ToolAction
    data class Invalid(val reason: String) : ToolAction
}

object ToolCalls {
    const val SET_EMOTION = "set_emotion"
    const val START_GAME = "start_game"

    private val json = Json { ignoreUnknownKeys = false }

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
            else -> ToolAction.Invalid("Unknown tool.")
        }
    }

    private fun singleStringField(obj: JsonObject, key: String): String? {
        if (obj.keys != setOf(key)) return null
        val prim = obj[key] as? JsonPrimitive ?: return null
        return if (prim.isString) prim.content else null
    }
}
