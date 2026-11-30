package com.petpal.server

import com.petpal.protocol.ChatEvent
import com.petpal.protocol.Emotion
import com.petpal.protocol.GameId
import kotlinx.coroutines.flow.Flow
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
                    val event = tagToEvent(pending.substring(1, pending.length - 1))
                    if (event != null) {
                        out += event
                        afterTag = true
                    } else {
                        plain.append(pending)
                    }
                    pending.clear()
                }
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
        }
        plain.clear()
    }

    companion object {
        const val MAX_TAG_LENGTH = 32
        private val GAME_TAG = Regex("""^(?:start_game|game)\s*[=:]\s*([a-z_]+)$""")

        /**
         * Etiqueta → evento. Emociones ("happy") y, como respaldo para modelos pequeños que no usan
         * bien las herramientas, una petición de juego escrita como texto ("game=tic_tac_toe").
         */
        fun tagToEvent(raw: String): ChatEvent? {
            val name = raw.trim().lowercase()
            Emotion.fromWire(name)?.let { return ChatEvent.EmotionChanged(it) }
            val game = GAME_TAG.find(name)?.groupValues?.get(1)?.let(GameId::fromWire)
            return game?.let { ChatEvent.StartGame(it) }
        }
    }
}

/** Aplica [EmotionTagFilter] a un stream de eventos de un cerebro. */
fun Flow<ChatEvent>.extractEmotionTags(): Flow<ChatEvent> = flow {
    val filter = EmotionTagFilter()
    collect { event ->
        if (event is ChatEvent.TextDelta) {
            filter.push(event.text).forEach { emit(it) }
        } else {
            filter.flush().forEach { emit(it) }
            emit(event)
        }
    }
    filter.flush().forEach { emit(it) }
}
