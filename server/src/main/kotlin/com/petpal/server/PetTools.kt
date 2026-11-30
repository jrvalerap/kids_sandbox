package com.petpal.server

import com.petpal.protocol.GameId

/**
 * Definición de una herramienta independiente del proveedor de IA. Cada cerebro la traduce
 * a su SDK (ver [ClaudePetBrain] y [OpenAiPetBrain]); la validación de la entrada es común
 * ([ToolCalls.parse]). Añadir una herramienta = una entrada aquí + su rama en ToolCalls.
 *
 * Los esquemas evitan palabras clave de límites (minItems, maxLength…) porque el modo
 * estricto de los proveedores no siempre las admite; los límites se validan en ToolCalls.
 */
data class ToolSpec(
    val name: String,
    val description: String,
    /** Propiedades del esquema JSON (objeto con `additionalProperties: false`). */
    val properties: Map<String, Any>,
    val required: List<String>,
)

object PetTools {
    val startGame = ToolSpec(
        name = ToolCalls.START_GAME,
        description = GameCatalog.toolDescription(),
        properties = mapOf("game" to mapOf("type" to "string", "enum" to GameId.entries.map { it.wireName })),
        required = listOf("game"),
    )

    val singSong = ToolSpec(
        name = ToolCalls.SING_SONG,
        description = "Sings a short ORIGINAL children's song out loud in the app, with music and a little dance. " +
            "Use when the user asks you to sing. Write new, simple, cheerful lyrics in the user's language " +
            "(${ToolCalls.MIN_SONG_LINES} to ${ToolCalls.MAX_SONG_LINES} short lines, rhymes welcome). " +
            "Never reproduce lyrics of existing copyrighted songs.",
        properties = mapOf(
            "title" to mapOf("type" to "string", "description" to "Short song title."),
            "lines" to mapOf(
                "type" to "array",
                "items" to mapOf("type" to "string"),
                "description" to "The song lines, in order. Plain words only: no brackets, emojis or symbols.",
            ),
        ),
        required = listOf("title", "lines"),
    )

    val all: List<ToolSpec> = listOf(startGame, singSong)

    /**
     * Nombres de las herramientas que se ofrecen en esta petición. Tras un aviso de la app no se
     * ofrece start_game: algunos modelos solo llamaban a la herramienta (el router la descarta) y
     * la respuesta quedaba vacía. Sin ella, el modelo tiene que contestar con palabras.
     */
    fun namesFor(request: com.petpal.protocol.ChatRequest): Set<String> =
        if (AppEvents.lastTurnIsAppEvent(request.history)) setOf(singSong.name) else all.mapTo(mutableSetOf()) { it.name }
}
