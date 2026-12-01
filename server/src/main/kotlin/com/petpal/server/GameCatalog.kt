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
        /**
         * Nombres inequívocos para detectar una petición explícita sin el modelo (ver [explicitRequest]).
         * Sin palabras corrientes como "gato" o "vaquero", que aparecen en frases que no piden el juego.
         */
        val requestKeywords: List<String>,
    )

    fun info(game: GameId): GameInfo = when (game) {
        GameId.TIC_TAC_TOE -> GameInfo(
            title = "tic-tac-toe",
            aliases = listOf("tres en raya", "tic tac toe", "tic-tac-toe", "gato", "triqui"),
            howToPlay = "players take turns marking X and O on a 3x3 grid; three in a row wins.",
            requestKeywords = listOf("tres en raya", "tic tac toe", "triqui"),
        )
        GameId.VAQUERITO -> GameInfo(
            title = "vaquerito (cowboy duel)",
            aliases = listOf("vaquerito", "vaquero", "cowboy", "duelo"),
            howToPlay = "a playful cowboy standoff: each turn both secretly choose reload, shoot, block or reflect; " +
                "reloading adds a bullet, shooting a reloading cowboy wins the round, block stops a shot, " +
                "reflect (once per round) bounces the shot back and the shooter loses the round; first to 3 rounds wins. " +
                "Keep it cartoonish and silly, never violent.",
            requestKeywords = listOf("vaquerito"),
        )
        // Minijuegos visuales (docs/MINIGAMES.md): partidas cortas por puntos, sin perder contra Pipo.
        GameId.BALLOONS -> GameInfo(
            title = "pop the balloons",
            aliases = listOf("globos", "explotar globos", "reventar globos", "balloons", "pop the balloons"),
            howToPlay = "balloons float up for 45 seconds and the child taps them to pop them; pop 15 to reach the goal. " +
                "First the child picks a level (easy, normal, hard): harder levels have faster, smaller balloons and a higher goal. " +
                "You cheer from the top of the screen.",
            requestKeywords = listOf("explotar globos", "reventar globos", "pop the balloons", "balloon pop"),
        )
        GameId.MATH_BALLOONS -> GameInfo(
            title = "math balloons (\"mates en globos\" in Spanish)",
            // "sumas" no va en los alias (el modelo lo decía como nombre: «sumas con globos»): solo en
            // requestKeywords, así «juguemos a las sumas» sigue abriéndolo.
            aliases = listOf("mates en globos", "mates", "matematicas", "matemáticas", "math balloons", "math", "math game"),
            howToPlay = "rounds of small additions shown at the bottom (with dots to count); the answers float in balloons " +
                "and the child taps the right one. A wrong tap is fine: they just try again. The child picks a level: " +
                "easy = 5 sums up to 10, normal = sums up to 15 and some subtractions, hard = sums and subtractions up to 20. " +
                "When you comment a normal or hard game, call them math problems (\"cuentas\" in Spanish), not just sums.",
            requestKeywords = listOf("mates", "matematicas", "sumas", "math", "sums"),
        )
        GameId.CRITTER_HUNT -> GameInfo(
            title = "catch the critters",
            aliases = listOf("atrapa bichitos", "atrapar bichitos", "cazar", "cazar ratoncitos", "catch the critters", "whack"),
            howToPlay = "for 40 seconds little critters peek out of holes and hide again; the child taps them to catch them. " +
                "What appears depends on the pet's family (a cat catches mice and fish, a dog bones and balls). " +
                "Caught critters get a heart and go home: it is a gentle game of tag, never hurting anyone. " +
                "The child picks a level; on normal and hard a cactus sometimes peeks out and touching it takes a point.",
            requestKeywords = listOf("bichitos", "cazar", "critter"),
        )
        GameId.LETTER_CAKE -> GameInfo(
            title = "letter cake (\"pastel de letras\" in Spanish)",
            // "ahorcado"/"hangman" no van en los alias (el modelo los repetiría): solo en requestKeywords,
            // que el servidor usa para reconocer la petición sin mostrárselos al modelo.
            aliases = listOf("pastel de letras", "adivina la palabra", "letter cake", "guess the word"),
            howToPlay = "the user guesses a secret word letter by letter (there is an emoji and a category as hints); " +
                "for each wrong letter you playfully eat one slice of the cake (yum!); the user wins by finding the word " +
                "before the cake is gone, and you win if you eat it all. If the user asks for hangman or a word-guessing game, " +
                "open this one and call it only \"letter cake\" (\"pastel de letras\"): never mention hanging, gallows or hangman.",
            requestKeywords = listOf("pastel de letras", "letter cake", "ahorcado", "hangman", "adivina la palabra", "guess the word"),
        )
    }

    /** Verbos que indican que se pide jugar ahora (texto ya normalizado: minúsculas, sin tildes). */
    private val PLAY_INTENT = Regex("\\b(jugar|juguemos|juega|jugamos|abre|abrir|abramos|pon|empecemos|play|open|start)\\b")
    /** Negaciones y preguntas sobre el juego ("¿cómo se juega…?"): no son peticiones de abrirlo. */
    private val NEGATION = Regex("\\b(no|not|dont|don't|never|nunca|como|how|what|que es)\\b")

    /**
     * Petición explícita de un juego concreto ("juguemos al tres en raya", "abre el vaquerito"),
     * o null. Solo para modelos pequeños que dicen "¡vamos!" sin llamar a start_game: el texto
     * debe nombrar un único juego sin ambigüedad, llevar un verbo de jugar y no ser una negación.
     */
    fun explicitRequest(userText: String, games: List<GameId> = GameId.entries): GameId? {
        val text = java.text.Normalizer.normalize(userText.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace('-', ' ')
        if (!PLAY_INTENT.containsMatchIn(text) || NEGATION.containsMatchIn(text)) return null
        val named = games.filter { game -> info(game).requestKeywords.any { text.contains(it) } }
        return named.singleOrNull()
    }

    /**
     * Líneas de la persona sobre los juegos disponibles. Con la lista completa es texto estático (no
     * rompe la caché del prompt); con juegos desactivados por los padres solo nombra los permitidos.
     */
    fun personaLines(games: List<GameId> = GameId.entries): String = buildString {
        if (games.isEmpty()) {
            append("- There are no games available right now (the grown-ups switched them off). If the user wants to play, say kindly that the games are resting today and suggest chatting, a riddle or a little story instead. Never call start_game.")
            return@buildString
        }
        appendLine("- Games you can open with start_game (use exactly these ids):")
        games.forEach { game ->
            val i = info(game)
            appendLine("  - ${game.wireName}: ${i.title}. Kids may call it ${i.aliases.joinToString { "\"$it\"" }}. How it works: ${i.howToPlay}")
        }
        appendLine("- If the user wants to play but does not say which game, briefly name the available games and ask which one they want. Do not open any game until they choose.")
        append("- If the user names a game (by any of its names), open exactly that one; if they are asking to play it now, that is already their agreement, so call start_game immediately. If they ask for a game that is not in the list, say kindly that you do not have it yet and offer the ones you have.")
    }

    /** Descripción de la herramienta start_game con la lista de juegos. */
    fun toolDescription(games: List<GameId> = GameId.entries): String =
        "Opens a game on the app screen. Use only after the user has clearly agreed to play that specific game. Available games: " +
            games.joinToString("; ") { "${it.wireName} = ${info(it).title}" } + "."
}
