package com.petpal.shared.speech

/**
 * Agrupa el texto que llega en streaming en frases completas para enviarlas al TTS
 * en cuanto están listas. Así la mascota empieza a hablar antes de que termine
 * la respuesta completa (clave para la latencia percibida en apps de voz).
 */
class SentenceChunker(private val maxChunkLength: Int = 220) {
    private val buffer = StringBuilder()

    /** Añade un fragmento y devuelve las frases completas que ya se pueden decir. */
    fun push(fragment: String): List<String> {
        buffer.append(fragment)
        val ready = mutableListOf<String>()
        while (true) {
            val cut = findCut() ?: break
            val sentence = buffer.substring(0, cut).trim()
            buffer.deleteRange(0, cut)
            if (sentence.isNotEmpty()) ready += sentence
        }
        return ready
    }

    /** Devuelve lo que quede pendiente al final del stream. */
    fun flush(): String? {
        val rest = buffer.toString().trim()
        buffer.clear()
        return rest.ifEmpty { null }
    }

    private fun findCut(): Int? {
        for (i in buffer.indices) {
            val c = buffer[i]
            if (c == '\n') return i + 1
            val next = buffer.getOrNull(i + 1) ?: break // último carácter: esperar a ver qué sigue
            if (c in TERMINATORS && next.isWhitespace()) return i + 1
        }
        if (buffer.length > maxChunkLength) {
            // Frase muy larga: cortar en la última coma o espacio para no retrasar la voz.
            val window = buffer.substring(0, maxChunkLength)
            val soft = maxOf(window.lastIndexOf(", "), window.lastIndexOf("; "))
            if (soft > 0) return soft + 1
            val space = window.lastIndexOf(' ')
            if (space > 0) return space
        }
        return null
    }

    private companion object {
        val TERMINATORS = setOf('.', '!', '?', '…', ':')
    }
}

/** Limpia texto para TTS: quita marcas de formato que el motor leería en voz alta. */
object SpeechText {
    private val markup = Regex("""[*_#`~>\[\]]""")
    private val spaces = Regex("""\s+""")
    fun sanitize(text: String): String = text.replace(markup, "").replace(spaces, " ").trim()
}
