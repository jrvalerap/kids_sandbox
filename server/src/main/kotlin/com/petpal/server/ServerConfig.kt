package com.petpal.server

import org.slf4j.LoggerFactory

/**
 * Configuración del backend leída de variables de entorno.
 *
 * Las claves (ANTHROPIC_API_KEY, OPENAI_API_KEY) no se guardan aquí: las leen los SDK y nunca se registran en logs.
 */
data class ServerConfig(
    val port: Int = DEFAULT_PORT,
    /** Interfaz de red (HOST). Detrás de un túnel conviene `127.0.0.1`: solo `cloudflared` llega al servidor. */
    val host: String = DEFAULT_HOST,
    val model: String = DEFAULT_MODEL,
    val appToken: String = DEV_TOKEN,
    val devMode: Boolean = true,
    val rateLimitPerMinute: Int = DEFAULT_RATE_LIMIT,
    /** Cerebros en orden de preferencia: el primero es el principal, el resto respaldo (PET_BRAINS). */
    val brainOrder: List<String> = listOf(BRAIN_CLAUDE),
    /** Modelo de OpenAI (OPENAI_MODEL). Obligatorio para habilitar ese cerebro. */
    val openaiModel: String? = null,
    /** Esfuerzo de razonamiento de OpenAI (OPENAI_REASONING_EFFORT); null = no enviarlo ("omit"). */
    val openaiReasoningEffort: String? = DEFAULT_OPENAI_REASONING_EFFORT,
    /** Modelo local servido por Ollama u otro servidor compatible con la API de OpenAI (LOCAL_LLM_MODEL). */
    val localModel: String? = null,
    /** URL de ese servidor (LOCAL_LLM_URL). */
    val localUrl: String = DEFAULT_LOCAL_URL,
    /** Idioma con el que se precalienta el modelo local (LOCAL_WARMUP_LOCALE). */
    val localWarmUpLocale: String = "es-ES",
    /**
     * Detrás de un proxy de confianza (p. ej. Cloudflare Tunnel): identificar al cliente por
     * `CF-Connecting-IP` / `X-Forwarded-For` en vez de por la IP de la conexión (TRUST_PROXY).
     */
    val trustProxy: Boolean = false,
) {
    companion object {
        const val DEFAULT_PORT = 8080
        const val DEFAULT_HOST = "0.0.0.0"
        const val DEFAULT_MODEL = "claude-opus-5-5"
        const val DEFAULT_RATE_LIMIT = 20
        const val DEV_TOKEN = "dev-token"
        const val BRAIN_CLAUDE = "claude"
        const val BRAIN_OPENAI = "openai"
        const val BRAIN_LOCAL = "local"
        const val DEFAULT_LOCAL_URL = "http://localhost:11434/v1"
        const val DEFAULT_OPENAI_REASONING_EFFORT = "none"
        /** Longitud mínima de APP_TOKEN cuando el servidor se expone detrás de un proxy (TRUST_PROXY). */
        const val MIN_EXPOSED_TOKEN_LENGTH = 32

        private val log = LoggerFactory.getLogger(ServerConfig::class.java)

        fun fromEnv(env: Map<String, String> = System.getenv()): ServerConfig {
            val token = env["APP_TOKEN"]?.trim()?.takeIf { it.isNotEmpty() }
            val trustProxy = env["TRUST_PROXY"]?.trim()?.lowercase() in setOf("true", "1", "yes")
            if (trustProxy) {
                // Expuesto a internet: sin un token fuerte cualquiera podría gastar los créditos del proveedor.
                // El mensaje nunca incluye el token.
                check(token != null && token != DEV_TOKEN && token.length >= MIN_EXPOSED_TOKEN_LENGTH) {
                    "TRUST_PROXY está activo: APP_TOKEN es obligatorio, distinto del de desarrollo y de al menos " +
                        "$MIN_EXPOSED_TOKEN_LENGTH caracteres. El servidor no arranca."
                }
            }
            if (token == null) {
                log.warn("APP_TOKEN no está definido: modo desarrollo con el token por defecto. No usar así en producción.")
            }
            val brains = env["PET_BRAINS"]?.split(",")?.map { it.trim().lowercase() }?.filter { it.isNotEmpty() }?.distinct()
                ?.takeIf { it.isNotEmpty() } ?: listOf(BRAIN_CLAUDE)
            return ServerConfig(
                port = env["PORT"]?.toIntOrNull() ?: DEFAULT_PORT,
                host = env["HOST"]?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_HOST,
                // CLAUDE_MODEL; se acepta PET_MODEL por compatibilidad con la primera versión.
                model = (env["CLAUDE_MODEL"] ?: env["PET_MODEL"])?.takeIf { it.isNotBlank() } ?: DEFAULT_MODEL,
                appToken = token ?: DEV_TOKEN,
                devMode = token == null,
                rateLimitPerMinute = env["RATE_LIMIT_PER_MINUTE"]?.toIntOrNull()?.takeIf { it > 0 } ?: DEFAULT_RATE_LIMIT,
                brainOrder = brains,
                openaiModel = env["OPENAI_MODEL"]?.takeIf { it.isNotBlank() },
                localModel = env["LOCAL_LLM_MODEL"]?.takeIf { it.isNotBlank() },
                localUrl = env["LOCAL_LLM_URL"]?.takeIf { it.isNotBlank() } ?: DEFAULT_LOCAL_URL,
                localWarmUpLocale = env["LOCAL_WARMUP_LOCALE"]?.takeIf { it.isNotBlank() } ?: "es-ES",
                trustProxy = trustProxy,
                openaiReasoningEffort = when (val v = env["OPENAI_REASONING_EFFORT"]?.trim()?.lowercase()) {
                    null, "" -> DEFAULT_OPENAI_REASONING_EFFORT
                    "omit" -> null
                    else -> v
                },
            )
        }
    }
}
