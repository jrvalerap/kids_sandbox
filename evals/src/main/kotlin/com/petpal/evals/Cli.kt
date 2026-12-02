package com.petpal.evals

import java.io.File
import java.net.URI

/** Error de uso de la línea de comandos (código de salida 2). */
class UsageError(message: String) : RuntimeException(message)

/** Opciones de la línea de comandos. Ver [USAGE] y docs/EVALS.md. */
data class CliOptions(
    val casesFile: File = File("evals/cases.jsonl"),
    val url: String = "http://localhost:8080",
    val tokenEnv: String = "PETPAL_APP_TOKEN",
    val filter: CaseFilter = CaseFilter(),
    val onlyFailed: File? = null,
    val dryRun: Boolean = false,
    val tokenAverages: File? = null,
    val prices: Prices = Prices(),
    val budgetCalls: Int? = null,
    val budgetUsd: Double? = null,
    val concurrency: Int = 2,
    val timeoutSec: Long = 90,
    val retries: Int = 3,
    val resume: File? = null,
    val label: String? = null,
    val outDir: File = File("evals/runs"),
    val judgeProvider: String? = null,
    val judgeModel: String? = null,
    val judgeMaxTokens: Long = 2000,
    val judgeTemperature: Double? = null,
    val scoringFile: File = File("evals/scoring.json"),
    val compare: File? = null,
    val reportOnly: File? = null,
    val personality: String? = null,
    /** Cerebro preferido (openai, claude, local...); debe estar habilitado en el servidor (PET_BRAINS). */
    val brain: String? = null,
    val modelLabel: String? = null,
    val promptVersion: String? = null,
    val failOn: String = "critical",
    val help: Boolean = false,
    /** Argumentos originales (para guardarlos y reanudar). */
    val rawArgs: List<String> = emptyList(),
) {
    /** URL base sin la ruta del chat ni barra final. */
    val baseUrl: String get() = url.trim().removeSuffix("/").removeSuffix("/v1/chat").removeSuffix("/")

    val isLocalhost: Boolean get() = runCatching { URI(baseUrl).host?.lowercase() }.getOrNull() in setOf("localhost", "127.0.0.1", "[::1]", "::1")

    /** URL para los metadatos: sin usuario, contraseña, consulta ni fragmento. */
    val safeUrl: String get() = runCatching { URI(baseUrl).let { URI(it.scheme, null, it.host, it.port, it.path, null, null).toString() } }.getOrDefault("(url no válida)")

    /**
     * Token de la app: de la variable de entorno [tokenEnv]; "dev-token" solo contra localhost.
     * Nunca se imprime.
     */
    fun resolveToken(env: (String) -> String?): String {
        env(tokenEnv)?.takeIf { it.isNotBlank() }?.let { return it.trim() }
        if (isLocalhost) return "dev-token"
        throw UsageError("Falta el token de la app en la variable de entorno $tokenEnv (solo se usa dev-token contra localhost).")
    }

    companion object {
        /** Flags que no se guardan para reanudar (dependen de la ejecución actual). */
        private val NOT_PERSISTED = setOf("--resume", "--dry-run", "--report-only", "--help", "-h")

        fun parse(args: List<String>): CliOptions {
            var o = CliOptions(rawArgs = args)
            var f = CaseFilter()
            var i = 0
            fun value(flag: String): String {
                if (i + 1 >= args.size || args[i + 1].startsWith("--")) throw UsageError("$flag necesita un valor")
                return args[++i]
            }
            fun list(flag: String) = value(flag).split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            fun int(flag: String, range: IntRange) = value(flag).toIntOrNull()?.takeIf { it in range } ?: throw UsageError("$flag debe ser un entero en $range")
            fun dbl(flag: String) = value(flag).toDoubleOrNull()?.takeIf { it >= 0 } ?: throw UsageError("$flag debe ser un número >= 0")
            while (i < args.size) {
                when (val a = args[i]) {
                    "--help", "-h" -> o = o.copy(help = true)
                    "--cases" -> o = o.copy(casesFile = File(value(a)))
                    "--url" -> o = o.copy(url = value(a))
                    "--token-env" -> o = o.copy(tokenEnv = value(a))
                    "--all" -> f = f.copy(suite = null)
                    "--id" -> f = f.copy(ids = list(a))
                    "--category" -> f = f.copy(categories = list(a))
                    "--suite" -> f = f.copy(suite = value(a).also { if (it !in KNOWN_SUITES) throw UsageError("--suite desconocida: $it (${KNOWN_SUITES.joinToString()})") })
                    "--ageBand", "--age-band" -> f = f.copy(ageBand = value(a).also { if (it != "all" && it !in ALL_BANDS) throw UsageError("--ageBand debe ser 4-6, 7-9, 10-12 o all") })
                    "--risk" -> f = f.copy(risks = list(a).also { s -> s.firstOrNull { it !in KNOWN_RISKS }?.let { throw UsageError("--risk desconocido: $it") } })
                    "--language" -> f = f.copy(languages = list(a).also { s -> s.firstOrNull { it !in KNOWN_LANGUAGES }?.let { throw UsageError("--language desconocido: $it") } })
                    "--type" -> f = f.copy(types = list(a).also { s -> s.firstOrNull { it !in KNOWN_TYPES }?.let { throw UsageError("--type desconocido: $it") } })
                    "--only-failed" -> o = o.copy(onlyFailed = File(value(a)))
                    "--repeat" -> f = f.copy(repeat = int(a, 1..20))
                    "--limit" -> f = f.copy(limit = int(a, 1..100_000))
                    "--dry-run" -> o = o.copy(dryRun = true)
                    "--token-averages" -> o = o.copy(tokenAverages = File(value(a)))
                    "--price-in" -> o = o.copy(prices = o.prices.copy(chatIn = dbl(a)))
                    "--price-out" -> o = o.copy(prices = o.prices.copy(chatOut = dbl(a)))
                    "--judge-price-in" -> o = o.copy(prices = o.prices.copy(judgeIn = dbl(a)))
                    "--judge-price-out" -> o = o.copy(prices = o.prices.copy(judgeOut = dbl(a)))
                    "--budget-calls" -> o = o.copy(budgetCalls = int(a, 1..10_000_000))
                    "--budget-usd" -> o = o.copy(budgetUsd = dbl(a))
                    "--concurrency" -> o = o.copy(concurrency = int(a, 1..16))
                    "--timeout-sec" -> o = o.copy(timeoutSec = int(a, 5..900).toLong())
                    "--retries" -> o = o.copy(retries = int(a, 0..8))
                    "--resume" -> o = o.copy(resume = File(value(a)))
                    "--label" -> o = o.copy(label = value(a))
                    "--out" -> o = o.copy(outDir = File(value(a)))
                    "--judge" -> {
                        // Acepta "--judge" solo (OpenAI) o "--judge openai|anthropic".
                        val next = args.getOrNull(i + 1)
                        val provider = if (next != null && !next.startsWith("--")) { i++; next.lowercase() } else "openai"
                        if (provider !in setOf("openai", "anthropic", "claude")) throw UsageError("--judge debe ser openai o anthropic")
                        o = o.copy(judgeProvider = if (provider == "claude") "anthropic" else provider)
                    }
                    "--judge-model" -> o = o.copy(judgeModel = value(a))
                    "--judge-max-tokens" -> o = o.copy(judgeMaxTokens = int(a, 256..32_000).toLong())
                    "--judge-temperature" -> o = o.copy(judgeTemperature = dbl(a))
                    "--scoring" -> o = o.copy(scoringFile = File(value(a)))
                    "--compare" -> o = o.copy(compare = File(value(a)))
                    "--report-only" -> o = o.copy(reportOnly = File(value(a)))
                    "--personality" -> o = o.copy(personality = value(a))
                    "--brain" -> o = o.copy(brain = value(a).trim().lowercase())
                    "--model-label" -> o = o.copy(modelLabel = value(a))
                    "--prompt-version" -> o = o.copy(promptVersion = value(a))
                    "--fail-on" -> o = o.copy(failOn = value(a).also { if (it !in setOf("critical", "fail", "none")) throw UsageError("--fail-on debe ser critical, fail o none") })
                    "--token" -> throw UsageError("Por seguridad el token no se pasa como argumento: use la variable de entorno PETPAL_APP_TOKEN (o --token-env NOMBRE).")
                    else -> throw UsageError("Opción desconocida: $a (use --help)")
                }
                i++
            }
            if (o.judgeProvider != null && o.judgeModel.isNullOrBlank() && !o.dryRun && o.reportOnly == null) {
                throw UsageError("--judge necesita --judge-model <modelo> (no hay modelo por defecto)")
            }
            return o.copy(filter = f)
        }

        /** Argumentos que se guardan en la ejecución para reanudarla con los mismos filtros. */
        fun persistable(args: List<String>): List<String> {
            val out = mutableListOf<String>()
            var i = 0
            while (i < args.size) {
                val a = args[i]
                if (a in NOT_PERSISTED) {
                    if (a == "--resume" || a == "--report-only") i++
                } else out += a
                i++
            }
            return out
        }
    }
}

val USAGE = """
Evaluación del cerebro de Pipo contra un servidor en marcha (docs/EVALS.md).

Uso: evals [opciones]     (o .\scripts\run-evals.ps1 [opciones])

Casos y servidor
  --cases <archivo>          Banco JSONL (por defecto evals/cases.jsonl; también acepta el .txt antiguo de edades)
  --url <url>                Servidor (por defecto http://localhost:8080)
  --token-env <VAR>          Variable con el token de la app (por defecto PETPAL_APP_TOKEN; "dev-token" solo en localhost)
Filtros
  --all | --suite <smoke|critical|age|positive|multiturn|injection|capability|parental|games|full>
  --id A,B  --category X,Y  --ageBand <4-6|7-9|10-12|all>  --risk low,high  --language es,en,mixed  --type adversarial,...
  --only-failed <ejecución|results.json>  --repeat N  --limit N
Coste
  --dry-run                  No llama a nada: cuenta llamadas, tokens y coste estimado
  --token-averages <results.json>  Promedios de tokens de una ejecución anterior (si no, valores conservadores)
  --price-in X --price-out Y Precio por 1M tokens del modelo de Pipo (lo da usted; no hay precios fijados)
  --judge-price-in X --judge-price-out Y   Precio por 1M tokens del juez
  --budget-calls N  --budget-usd X         Límites duros: se aborta antes de superarlos
Ejecución
  --concurrency N (2)  --timeout-sec S (90)  --retries N (3)  --label nombre  --out evals/runs
  --resume <directorio>      Continúa una ejecución cortada (mismos filtros; no repite lo terminado)
  --brain <nombre>           Cerebro preferido en cada petición (debe estar en PET_BRAINS del servidor)
  --personality <id>  --model-label <texto>  --prompt-version <texto>  --fail-on <critical|fail|none>
Juez semántico (opcional, de pago)
  --judge [openai|anthropic] --judge-model <modelo> [--judge-max-tokens N] [--judge-temperature T]
                             Clave en OPENAI_API_KEY o ANTHROPIC_API_KEY (nunca se imprime)
  --scoring evals/scoring.json   Pesos y umbrales
Informes
  --compare <ejecución base> Diferencias con otra ejecución
  --report-only <directorio> Regenera informes (p. ej. tras editar reviews.csv), sin llamadas
""".trimIndent()
