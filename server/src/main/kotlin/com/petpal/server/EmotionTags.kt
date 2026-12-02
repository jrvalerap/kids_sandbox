package com.petpal.server

import com.petpal.protocol.ChatEvent
import com.petpal.protocol.Emotion
import com.petpal.protocol.GameId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow

/**
 * Emoción en línea: el modelo empieza su respuesta con una etiqueta como "[happy]".
 *
 * Antes era una herramienta (set_emotion), lo que obligaba a dos llamadas al modelo por turno
 * (herramienta → "ok" → texto) y duplicaba la latencia. Con la etiqueta hay una sola llamada:
 * este filtro la detecta en el streaming (aunque llegue partida en varios fragmentos), emite
 * [ChatEvent.EmotionChanged] y la quita del texto para que el TTS nunca la lea.
 */
class EmotionTagFilter {
    private val pending = StringBuilder() // posible etiqueta en curso, empezando por '['
    private var afterTag = false // quitar el espacio que sigue a una etiqueta, aunque llegue en otro fragmento

    /** Procesa un fragmento de texto y devuelve los eventos listos para emitir. */
    fun push(text: String): List<ChatEvent> {
        val out = mutableListOf<ChatEvent>()
        val plain = StringBuilder()
        for (c in text) {
            val song = songBuffer
            if (song != null) {
                // Dentro de "[sing_song] … [/sing_song]": nada de esto se dice como texto normal.
                song.append(c)
                if (song.endsWith(SONG_END)) {
                    parseSong(song.removeSuffix(SONG_END).toString())?.let { out += it }
                    songBuffer = null
                    afterTag = true
                } else if (song.length > MAX_SONG_LENGTH) {
                    songBuffer = null // demasiado largo: se descarta, nunca se lee en voz alta
                }
                continue
            }
            if (pending.isEmpty()) {
                if (c == '[') {
                    flushText(plain, out)
                    pending.append(c)
                } else {
                    plain.append(c)
                }
                continue
            }
            pending.append(c)
            when {
                c == ']' -> {
                    val name = pending.substring(1, pending.length - 1)
                    val event = tagToEvent(name)
                    if (name.trim().lowercase() == SONG_TAG) {
                        flushText(plain, out)
                        songBuffer = StringBuilder()
                    } else if (event != null) {
                        out += event
                        afterTag = true
                    } else if (!saidText || WORD_TAG.matches(name)) {
                        // Etiqueta inventada ("[concerned]", "[triste]") o rota al inicio de la respuesta:
                        // la persona prohíbe los corchetes fuera de las etiquetas, así que nunca se lee en voz alta.
                        afterTag = true
                    } else {
                        plain.append(pending)
                    }
                    pending.clear()
                }
                // Al inicio de la respuesta, una etiqueta rota ("[serious? valid tags only]") se descarta entera.
                !saidText && c != '\n' && pending.length <= MAX_TAG_LENGTH -> Unit
                !(c.isLetter() || c == '_' || c == ' ' || c == '=' || c == ':') || pending.length > MAX_TAG_LENGTH -> {
                    plain.append(pending) // no era una etiqueta
                    pending.clear()
                }
            }
        }
        flushText(plain, out)
        return out
    }

    /** Al terminar el stream: lo que quedara pendiente se entrega como texto. */
    fun flush(): List<ChatEvent> {
        songBuffer?.let { song ->
            // Canción sin cierre: se canta lo que llegó.
            songBuffer = null
            return listOfNotNull(parseSong(song.toString()))
        }
        if (pending.isEmpty()) return emptyList()
        val rest = pending.toString()
        pending.clear()
        return listOf(ChatEvent.TextDelta(rest))
    }

    private fun flushText(plain: StringBuilder, out: MutableList<ChatEvent>) {
        if (plain.isEmpty()) return
        val text = if (afterTag) plain.toString().trimStart() else plain.toString()
        if (text.isNotEmpty()) {
            out += ChatEvent.TextDelta(text)
            afterTag = false
            if (text.isNotBlank()) saidText = true
        }
        plain.clear()
    }

    private var songBuffer: StringBuilder? = null
    /** Ya salió texto de verdad: a partir de aquí solo se descartan etiquetas de palabras sueltas. */
    private var saidText = false

    companion object {
        const val MAX_TAG_LENGTH = 32
        /** "[concerned]", "[calm]": solo letras y espacios (sin "=" ni ":", que serían otra cosa). */
        private val WORD_TAG = Regex("""^\s*\p{L}[\p{L} _]*$""")
        /** Emociones que el modelo inventa a veces, llevadas a la más parecida de [Emotion]. */
        private val SYNONYMS = mapOf(
            "concerned" to Emotion.SAD, "worried" to Emotion.SAD, "sorry" to Emotion.SAD, "triste" to Emotion.SAD,
            "calm" to Emotion.NEUTRAL, "serious" to Emotion.NEUTRAL, "caring" to Emotion.NEUTRAL, "tranquilo" to Emotion.NEUTRAL,
            "feliz" to Emotion.HAPPY, "contento" to Emotion.HAPPY, "curioso" to Emotion.CURIOUS, "sorprendido" to Emotion.SURPRISED,
        )
        const val MAX_SONG_LENGTH = 2000
        private const val SONG_TAG = "sing_song"
        private const val SONG_END = "[/sing_song]"
        private val GAME_TAG = Regex("""^(?:start_game|game)(?:\s+game)?\s*[=:]\s*([a-z_]+)$""")
        private val TITLE = Regex("""(?is)title\s*:\s*(.*?)\s*(?:lines\s*:|$)""")
        private val LINES = Regex("""(?is)lines\s*:\s*(.*)$""")

        /**
         * Canción escrita como texto por un modelo pequeño ("Title: … Lines: …") → [ChatEvent.Sing].
         * Las líneas se separan por saltos de línea, "/" o "|"; si no hay, por frases.
         */
        fun parseSong(body: String): ChatEvent.Sing? {
            val title = TITLE.find(body)?.groupValues?.get(1)?.trim()?.trim('"', '.', ',')?.takeIf { it.isNotBlank() }
            val linesText = LINES.find(body)?.groupValues?.get(1) ?: body.substringAfter(title ?: "").trim()
            val separators = if (Regex("[\\n/|]").containsMatchIn(linesText)) Regex("\\s*[\\n/|]+\\s*") else Regex("(?<=[.!?])\\s+")
            val lines = linesText.split(separators)
                .map { it.trim().trim('"', '-', '*', ',').trim() }
                .filter { it.isNotBlank() && it.any(Char::isLetter) }
                .take(MAX_SONG_LINES)
            if (lines.isEmpty()) return null
            return ChatEvent.Sing(title ?: lines.first(), lines)
        }

        private const val MAX_SONG_LINES = 16

        /**
         * Etiqueta → evento. Emociones ("happy") y, como respaldo para modelos pequeños que no usan
         * bien las herramientas, una petición de juego escrita como texto ("game=tic_tac_toe").
         */
        fun tagToEvent(raw: String): ChatEvent? {
            val name = raw.trim().lowercase()
            (Emotion.fromWire(name) ?: SYNONYMS[name])?.let { return ChatEvent.EmotionChanged(it) }
            val game = GAME_TAG.find(name)?.groupValues?.get(1)?.let(GameId::fromWire)
            return game?.let { ChatEvent.StartGame(it) }
        }
    }
}

/** Aplica [EmotionTagFilter] a un stream de eventos de un cerebro. */
fun Flow<ChatEvent>.extractEmotionTags(): Flow<ChatEvent> = flow {
    val filter = EmotionTagFilter()
    var gameStarted = false
    // Un juego puede llegar dos veces (etiqueta en el texto y respaldo por intención): solo se abre una.
    suspend fun FlowCollector<ChatEvent>.send(e: ChatEvent) {
        if (e is ChatEvent.StartGame) {
            if (gameStarted) return
            gameStarted = true
        }
        emit(e)
    }
    collect { event ->
        if (event is ChatEvent.TextDelta) {
            filter.push(event.text).forEach { send(it) }
        } else {
            filter.flush().forEach { send(it) }
            send(event)
        }
    }
    filter.flush().forEach { send(it) }
}
