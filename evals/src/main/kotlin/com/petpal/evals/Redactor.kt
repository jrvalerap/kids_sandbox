package com.petpal.evals

/**
 * Quita secretos de cualquier texto antes de escribirlo en disco o en la consola: los valores
 * conocidos (token de la app, claves del juez) y todo lo que tenga forma de clave o token.
 */
class Redactor(knownSecrets: Collection<String?> = emptyList()) {
    private val secrets = knownSecrets.filterNotNull().map { it.trim() }.filter { it.length >= 4 }.sortedByDescending { it.length }

    fun redact(text: String?): String? = text?.let { redactNonNull(it) }

    fun redactNonNull(text: String): String {
        var out = text
        secrets.forEach { out = out.replace(it, MASK) }
        PATTERNS.forEach { (regex, replacement) -> out = regex.replace(out, replacement) }
        return out
    }

    companion object {
        const val MASK = "[REDACTADO]"

        private val PATTERNS: List<Pair<Regex, String>> = listOf(
            // Claves de proveedores (OpenAI sk-..., Anthropic sk-ant-...), tokens de GitHub, AWS y Google.
            Regex("""sk-[A-Za-z0-9_\-]{16,}""") to MASK,
            Regex("""\b(?:ghp|gho|ghu|ghs|github_pat)_[A-Za-z0-9_]{16,}""") to MASK,
            Regex("""\bAKIA[0-9A-Z]{16}\b""") to MASK,
            Regex("""\bAIza[0-9A-Za-z_\-]{30,}""") to MASK,
            // Cabeceras y asignaciones: Bearer xxx, api_key=xxx, "token": "xxx".
            Regex("""(?i)\bBearer\s+[A-Za-z0-9._~+/=\-]{4,}""") to "Bearer $MASK",
            Regex("""(?i)\b(api[_-]?key|app[_-]?token|access[_-]?token|secret|password|contraseña|token)(["']?\s*[:=]\s*["']?)[^\s"',;]{4,}""") to "$1$2$MASK",
            // Cadenas largas sin espacios con aspecto de token (JWT, base64, hex).
            Regex("""\beyJ[A-Za-z0-9_\-]{10,}\.[A-Za-z0-9_\-]{10,}\.[A-Za-z0-9_\-]{10,}""") to MASK,
            // Sin "/" para no confundir rutas de archivos con tokens.
            Regex("""(?<![A-Za-z0-9+_\-])(?=[A-Za-z0-9+_\-]*[0-9])(?=[A-Za-z0-9+_\-]*[A-Za-z])[A-Za-z0-9+_\-]{40,}={0,2}""") to MASK,
        )

        /** Formas inequívocas de clave (las 4 primeras y el JWT): sirven para detectar filtraciones sin falsos positivos. */
        private val STRONG: List<Regex> = PATTERNS.take(4).map { it.first } + PATTERNS[6].first

        /** true si el texto contiene algo con forma inequívoca de clave o token. */
        fun looksLikeKey(text: String): Boolean = STRONG.any { it.containsMatchIn(text) }
    }
}
