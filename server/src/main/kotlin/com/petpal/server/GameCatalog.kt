package com.petpal.server

import com.petpal.protocol.GameId

/**
 * Juegos que Pipo puede ofrecer y abrir. Fuente única: de aquí salen la parte de juegos de la
 * persona y la descripción de la herramienta start_game. Añadir un juego = un valor en [GameId]
 * más su ficha en [info]; el `when` exhaustivo hace que el compilador avise si falta alguna.
 */
object GameCatalog {

    data class GameInfo(
        /** Nombre con el que Pipo lo ofrece (en inglés; el modelo lo dice en el idioma del usuario). */
        val title: String,
        /** Cómo pueden llamarlo los niños (para reconocer la petición). */
        val aliases: List<String>,
        /** Una frase sobre cómo se juega, para que Pipo pueda explicarlo. */
        val howToPlay: String,
    )

    fun info(game: GameId): GameInfo = when (game) {
        GameId.TIC_TAC_TOE -> GameInfo(
            title = "tic-tac-toe",
            aliases = listOf("tres en raya", "tic tac toe", "tic-tac-toe", "gato", "triqui"),
            howToPlay = "players take turns marking X and O on a 3x3 grid; three in a row wins.",
        )
        GameId.VAQUERITO -> GameInfo(
            title = "vaquerito (cowboy duel)",
            aliases = listOf("vaquerito", "vaquero", "cowboy", "duelo"),
            howToPlay = "a playful cowboy standoff: each turn both secretly choose reload, shoot, block or reflect; " +
                "reloading adds a bullet, shooting a reloading cowboy wins the round, block stops a shot, " +
                "reflect (once per round) bounces the shot back and the shooter loses the round; first to 3 rounds wins. " +
                "Keep it cartoonish and silly, never violent.",
        )
    }

    /** Líneas de la persona sobre los juegos disponibles (texto estático: no rompe la caché del prompt). */
    fun personaLines(): String = buildString {
        appendLine("- Games you can open with start_game (use exactly these ids):")
        GameId.entries.forEach { game ->
            val i = info(game)
            appendLine("  - ${game.wireName}: ${i.title}. Kids may call it ${i.aliases.joinToString { "\"$it\"" }}. How it works: ${i.howToPlay}")
        }
        appendLine("- If the user wants to play but does not say which game, briefly name the available games and ask which one they want. Do not open any game until they choose.")
        append("- If the user names a game (by any of its names), open exactly that one once they have clearly agreed. If they ask for a game that is not in the list, say kindly that you do not have it yet and offer the ones you have.")
    }

    /** Descripción de la herramienta start_game con la lista de juegos. */
    fun toolDescription(): String =
        "Opens a game on the app screen. Use only after the user has clearly agreed to play that specific game. Available games: " +
            GameId.entries.joinToString("; ") { "${it.wireName} = ${info(it).title}" } + "."
}
