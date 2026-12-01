package com.petpal.server

import com.anthropic.models.messages.Usage
import com.openai.models.completions.CompletionUsage
import kotlinx.serialization.Serializable
import org.slf4j.LoggerFactory
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.jvm.optionals.getOrNull

/**
 * Tokens consumidos en una o varias llamadas al modelo, normalizados entre proveedores.
 * `null` = el proveedor no lo informó (en el log aparece como `na`).
 *
 * - [input]: tokens de entrada facturados a precio normal (sin los leídos de caché).
 * - [cacheRead]: tokens de entrada servidos desde la caché de prefijos.
 * - [cacheWrite]: tokens de entrada escritos en la caché (Claude los cobra aparte; OpenAI casi nunca lo informa).
 * - [output]: tokens de salida (incluyen los de razonamiento).
 * - [reasoning]: parte de [output] dedicada a razonar o pensar.
 */
data class TokenUsage(
    val input: Long? = null,
    val cacheRead: Long? = null,
    val cacheWrite: Long? = null,
    val output: Long? = null,
    val reasoning: Long? = null,
) {
    /** Suma por campo; un campo desconocido en ambos lados sigue desconocido. */
    operator fun plus(other: TokenUsage): TokenUsage = TokenUsage(
        input = add(input, other.input),
        cacheRead = add(cacheRead, other.cacheRead),
        cacheWrite = add(cacheWrite, other.cacheWrite),
        output = add(output, other.output),
        reasoning = add(reasoning, other.reasoning),
    )

    val isUnknown: Boolean get() = this == NONE

    companion object {
        val NONE = TokenUsage()

        private fun add(a: Long?, b: Long?): Long? = if (a == null && b == null) null else (a ?: 0) + (b ?: 0)

        /**
         * OpenAI (Chat Completions): `prompt_tokens` incluye los tokens de caché
         * (`prompt_tokens_details.cached_tokens`), así que se restan para obtener la entrada normal.
         */
        fun fromOpenAi(usage: CompletionUsage?): TokenUsage {
            if (usage == null) return NONE
            val prompt = usage.promptTokensDetails().getOrNull()
            val cached = prompt?.cachedTokens()?.getOrNull()
            return TokenUsage(
                input = (usage.promptTokens() - (cached ?: 0)).coerceAtLeast(0),
                cacheRead = cached,
                cacheWrite = prompt?.cacheWriteTokens()?.getOrNull(),
                output = usage.completionTokens(),
                reasoning = usage.completionTokensDetails().getOrNull()?.reasoningTokens()?.getOrNull(),
            )
        }

        /**
         * Claude (Messages API): `input_tokens` ya excluye la caché; la lectura y la escritura de
         * caché vienen aparte. En streaming, `MessageAccumulator` combina `message_start` y `message_delta`.
         */
        fun fromClaude(usage: Usage?): TokenUsage {
            if (usage == null) return NONE
            return TokenUsage(
                input = usage.inputTokens(),
                cacheRead = usage.cacheReadInputTokens().getOrNull(),
                cacheWrite = usage.cacheCreationInputTokens().getOrNull(),
                output = usage.outputTokens(),
                reasoning = usage.outputTokensDetails().getOrNull()?.thinkingTokens(),
            )
        }
    }
}

/**
 * Medidor de consumo de IA: registra una línea `usage ...` por petición (solo cifras y metadatos,
 * nunca contenido, palabras, prompts ni nombres) y lleva un agregado diario en memoria por
 * cerebro/modelo/tipo para `GET /v1/usage`. Se pierde al reiniciar: es para calibrar costes, no para facturar.
 */
class UsageMeter(
    private val clock: Clock = Clock.systemUTC(),
    /** Días (UTC) que se conservan en memoria, incluido hoy. */
    private val keepDays: Int = DEFAULT_KEEP_DAYS,
) {
    private data class Key(val day: LocalDate, val brain: String, val model: String, val kind: String)

    private class Totals {
        var requests = 0L
        var failed = 0L
        var calls = 0L
        var unknownUsage = 0L
        var input = 0L
        var cacheRead = 0L
        var cacheWrite = 0L
        var output = 0L
        var reasoning = 0L
    }

    private val totals = LinkedHashMap<Key, Totals>()

    /**
     * Registra una petición al proveedor.
     * @param kind `chat`, `words` o `warmup`.
     * @param calls llamadas al modelo dentro de la petición (iteraciones de herramientas).
     */
    fun record(
        brain: String,
        model: String,
        kind: String,
        outcome: String,
        latencyMs: Long,
        usage: TokenUsage,
        calls: Int = 1,
    ) {
        val safeModel = safe(model)
        log.info(
            "usage brain={} model={} kind={} outcome={} calls={} inTokens={} cacheReadTokens={} cacheWriteTokens={} outTokens={} reasoningTokens={} latencyMs={}",
            safe(brain), safeModel, safe(kind), safe(outcome), calls,
            na(usage.input), na(usage.cacheRead), na(usage.cacheWrite), na(usage.output), na(usage.reasoning), latencyMs,
        )
        val today = LocalDate.now(clock.withZone(ZoneOffset.UTC))
        synchronized(totals) {
            val oldest = today.minusDays((keepDays - 1).toLong())
            totals.keys.removeAll { it.day < oldest }
            val t = totals.getOrPut(Key(today, safe(brain), safeModel, safe(kind))) { Totals() }
            t.requests++
            if (outcome != "ok") t.failed++
            t.calls += calls
            if (usage.isUnknown) t.unknownUsage++
            t.input += usage.input ?: 0
            t.cacheRead += usage.cacheRead ?: 0
            t.cacheWrite += usage.cacheWrite ?: 0
            t.output += usage.output ?: 0
            t.reasoning += usage.reasoning ?: 0
        }
    }

    /** Agregado por día (más reciente primero); sin datos por usuario ni por IP. */
    fun snapshot(): UsageReport = synchronized(totals) {
        val days = totals.entries.groupBy { it.key.day }.toSortedMap(compareByDescending { it })
        UsageReport(
            days = days.map { (day, entries) ->
                UsageDay(
                    date = day.toString(),
                    entries = entries.map { (k, t) ->
                        UsageEntry(
                            brain = k.brain, model = k.model, kind = k.kind,
                            requests = t.requests, failed = t.failed, calls = t.calls, unknownUsage = t.unknownUsage,
                            inTokens = t.input, cacheReadTokens = t.cacheRead, cacheWriteTokens = t.cacheWrite,
                            outTokens = t.output, reasoningTokens = t.reasoning,
                        )
                    },
                )
            },
        )
    }

    companion object {
        private val log = LoggerFactory.getLogger(UsageMeter::class.java)
        const val DEFAULT_KEEP_DAYS = 7
        const val KIND_CHAT = "chat"
        const val KIND_WORDS = "words"
        const val KIND_WARMUP = "warmup"

        /** Medidor del proceso (el que usan los cerebros reales y la ruta `/v1/usage`). */
        val shared = UsageMeter()

        private fun na(value: Long?): String = value?.toString() ?: "na"

        /** Un valor por campo del log: sin espacios ni `=` (los modelos vienen de la configuración, no del usuario). */
        private fun safe(value: String): String = value.replace(Regex("[^A-Za-z0-9._:/-]"), "_").take(80)
    }
}

@Serializable
data class UsageReport(val days: List<UsageDay>)

@Serializable
data class UsageDay(val date: String, val entries: List<UsageEntry>)

@Serializable
data class UsageEntry(
    val brain: String,
    val model: String,
    val kind: String,
    val requests: Long,
    /** Peticiones con resultado distinto de `ok`. */
    val failed: Long,
    /** Llamadas al modelo (una petición de chat puede tener varias iteraciones de herramientas). */
    val calls: Long,
    /** Peticiones en las que el proveedor no informó de tokens. */
    val unknownUsage: Long,
    val inTokens: Long,
    val cacheReadTokens: Long,
    val cacheWriteTokens: Long,
    val outTokens: Long,
    val reasoningTokens: Long,
)
