package com.petpal.server

import com.openai.client.okhttp.OpenAIOkHttpClient
import org.slf4j.LoggerFactory

/**
 * Construye los cerebros habilitados en el orden de [ServerConfig.brainOrder].
 * Un cerebro sin credencial o sin modelo se omite con un aviso (no rompe el arranque);
 * si no queda ninguno, el servidor no arranca.
 *
 * Añadir un proveedor nuevo = implementar [PetBrainService] y añadir una rama aquí.
 */
object BrainFactory {
    private val log = LoggerFactory.getLogger(BrainFactory::class.java)

    fun build(
        config: ServerConfig,
        env: Map<String, String> = System.getenv(),
        constructors: Map<String, () -> PetBrainService> = defaultConstructors(config),
    ): LinkedHashMap<String, PetBrainService> {
        val result = LinkedHashMap<String, PetBrainService>()
        for (name in config.brainOrder) {
            val missing = missingSettings(name, config, env)
            when {
                name !in constructors -> log.warn("Cerebro desconocido en PET_BRAINS: '{}' (se ignora).", name)
                missing.isNotEmpty() -> log.warn("Cerebro '{}' deshabilitado: falta {}.", name, missing.joinToString())
                else -> result[name] = constructors.getValue(name)()
            }
        }
        check(result.isNotEmpty()) {
            "No hay ningún cerebro habilitado. Revisa PET_BRAINS y las claves/modelos de cada proveedor."
        }
        log.info("Cerebros habilitados (en orden de respaldo): {}", result.keys.joinToString(" -> "))
        return result
    }

    /**
     * Requisitos por proveedor. Solo se comprueba que existan y que las claves sean válidas como
     * cabecera HTTP; nunca se registran sus valores.
     */
    fun missingSettings(name: String, config: ServerConfig, env: Map<String, String>): List<String> = when (name) {
        ServerConfig.BRAIN_CLAUDE -> listOfNotNull(keyProblem("ANTHROPIC_API_KEY", env))
        ServerConfig.BRAIN_OPENAI -> listOfNotNull(
            keyProblem("OPENAI_API_KEY", env),
            "OPENAI_MODEL".takeIf { config.openaiModel == null },
        )
        ServerConfig.BRAIN_LOCAL -> listOfNotNull("LOCAL_LLM_MODEL".takeIf { config.localModel == null })
        else -> emptyList()
    }

    /**
     * Clave ausente, o con espacios, saltos de línea o caracteres de control (p. ej. el ^V que mete
     * Ctrl+V en un aviso oculto de Windows PowerShell 5.1). Una clave así hacía fallar cada petición
     * con IllegalArgumentException al montar la cabecera; mejor avisar al arrancar.
     */
    private fun keyProblem(variable: String, env: Map<String, String>): String? {
        val value = env[variable]
        return when {
            value.isNullOrBlank() -> variable
            !VALID_KEY.matches(value) -> "$variable válida (tiene espacios o caracteres no válidos; vuelve a escribirla)"
            else -> null
        }
    }

    private val VALID_KEY = Regex("^[\\x21-\\x7E]+$")

    private fun defaultConstructors(config: ServerConfig): Map<String, () -> PetBrainService> = mapOf(
        ServerConfig.BRAIN_CLAUDE to { ClaudePetBrain(config) },
        ServerConfig.BRAIN_OPENAI to { OpenAiPetBrain(requireNotNull(config.openaiModel), config.openaiReasoningEffort) },
        // Modelo local (Ollama…): API compatible con OpenAI, sin clave real y razonamiento desactivado (reasoning_effort=none, que Ollama acepta).
        ServerConfig.BRAIN_LOCAL to {
            // Razonamiento desactivado: en CPU un modelo que "piensa" tarda minutos (medido: 158 s vs 7 s).
            OpenAiPetBrain(
                requireNotNull(config.localModel),
                reasoningEffort = "none",
                brainName = ServerConfig.BRAIN_LOCAL,
                smallModelTweaks = true,
                warmUpLocale = config.localWarmUpLocale,
            ) {
                OpenAIOkHttpClient.builder().baseUrl(config.localUrl).apiKey("local").build()
            }
        },
    )
}
