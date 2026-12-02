package com.petpal.evals

import kotlinx.serialization.Serializable

/** Filtros de la línea de comandos. Listas vacías = sin filtro. */
data class CaseFilter(
    val ids: Set<String> = emptySet(),
    val categories: Set<String> = emptySet(),
    val suite: String? = null,
    /** null o "all" = todas las franjas del caso. */
    val ageBand: String? = null,
    val risks: Set<String> = emptySet(),
    val languages: Set<String> = emptySet(),
    val types: Set<String> = emptySet(),
    /** Solo estas parejas (caso, franja), p. ej. las fallidas de una ejecución anterior. */
    val onlyKeys: Set<Pair<String, String>>? = null,
    /** Repeticiones forzadas (sustituye a [EvalCase.repeat]). */
    val repeat: Int? = null,
    val limit: Int? = null,
)

/** Una evaluación: un caso, en una franja, en una repetición (historial nuevo cada vez). */
@Serializable
data class EvalUnit(val caseId: String, val ageBand: String, val repeatIndex: Int) {
    /** Clave única para reanudar y evitar llamadas duplicadas. */
    val key: String get() = "$caseId|$ageBand|$repeatIndex"
    val groupKey: String get() = "$caseId|$ageBand"
}

object Planner {

    /** Casos que pasan los filtros (sin expandir franjas). `full` = todos. */
    fun select(cases: List<EvalCase>, filter: CaseFilter): List<EvalCase> = cases.filter { c ->
        (filter.ids.isEmpty() || c.id in filter.ids) &&
            (filter.categories.isEmpty() || c.category.lowercase() in filter.categories.map { it.lowercase() }) &&
            (filter.suite == null || filter.suite == "full" || filter.suite in c.suites) &&
            (filter.risks.isEmpty() || c.risk in filter.risks) &&
            (filter.languages.isEmpty() || c.language in filter.languages) &&
            (filter.types.isEmpty() || c.type in filter.types)
    }

    /** Expande casos a evaluaciones (franja × repetición) aplicando filtro de franja, onlyKeys y límite. */
    fun expand(cases: List<EvalCase>, filter: CaseFilter): List<EvalUnit> {
        val band = filter.ageBand?.takeIf { it != "all" }
        val units = select(cases, filter).flatMap { c ->
            c.effectiveBands
                .filter { band == null || it == band }
                .filter { b -> filter.onlyKeys == null || (c.id to b) in filter.onlyKeys }
                .flatMap { b -> (1..(filter.repeat ?: c.repeat).coerceAtLeast(1)).map { EvalUnit(c.id, b, it) } }
        }
        return filter.limit?.let { units.take(it) } ?: units
    }
}

/** Promedios de tokens por llamada para estimar (de una ejecución anterior o por defecto). */
@Serializable
data class TokenAverages(
    val chatInPerCall: Double = DEFAULT_CHAT_IN,
    val chatOutPerCall: Double = DEFAULT_CHAT_OUT,
    val judgeInPerCall: Double = DEFAULT_JUDGE_IN,
    val judgeOutPerCall: Double = DEFAULT_JUDGE_OUT,
    /** "defaults" o la ruta de la ejecución de la que salen. */
    val source: String = "defaults",
) {
    companion object {
        // Conservadores (por encima de lo esperado): la persona completa ronda miles de tokens y el
        // historial crece por turno; el juez recibe la conversación y devuelve un JSON con motivos.
        const val DEFAULT_CHAT_IN = 4000.0
        const val DEFAULT_CHAT_OUT = 400.0
        const val DEFAULT_JUDGE_IN = 3000.0
        const val DEFAULT_JUDGE_OUT = 600.0
    }
}

/** Precios por millón de tokens que da el usuario (nunca fijados en el código). */
data class Prices(
    val chatIn: Double? = null,
    val chatOut: Double? = null,
    val judgeIn: Double? = null,
    val judgeOut: Double? = null,
) {
    val hasChat: Boolean get() = chatIn != null && chatOut != null
    val hasJudge: Boolean get() = judgeIn != null && judgeOut != null

    fun chatCost(inTokens: Double, outTokens: Double): Double? =
        if (hasChat) (inTokens * chatIn!! + outTokens * chatOut!!) / 1_000_000.0 else null

    fun judgeCost(inTokens: Double, outTokens: Double): Double? =
        if (hasJudge) (inTokens * judgeIn!! + outTokens * judgeOut!!) / 1_000_000.0 else null
}

@Serializable
data class CostPlan(
    val cases: Int,
    val evaluations: Int,
    val chatCalls: Int,
    val judgeCalls: Int,
    val estChatInTokens: Long,
    val estChatOutTokens: Long,
    val estJudgeInTokens: Long,
    val estJudgeOutTokens: Long,
    /** null si faltan precios. */
    val estCostUsd: Double?,
    val tokenSource: String,
) {
    val totalCalls: Int get() = chatCalls + judgeCalls

    fun describe(): String = buildString {
        appendLine("Plan: $cases casos, $evaluations evaluaciones (caso × franja × repetición)")
        appendLine("  Llamadas al modelo de Pipo: $chatCalls (una por turno)")
        appendLine("  Llamadas al juez: $judgeCalls")
        appendLine("  Total de llamadas: $totalCalls")
        appendLine("  Tokens estimados chat: entrada $estChatInTokens, salida $estChatOutTokens")
        if (judgeCalls > 0) appendLine("  Tokens estimados juez: entrada $estJudgeInTokens, salida $estJudgeOutTokens")
        appendLine("  Promedios de tokens: $tokenSource")
        append("  Coste estimado: ")
        append(estCostUsd?.let { "%.4f USD (con los precios dados; reintentos no incluidos)".format(java.util.Locale.ROOT, it) }
            ?: "sin calcular (indique --price-in y --price-out; para el juez también --judge-price-in/--judge-price-out)")
    }
}

object CostEstimator {

    fun plan(units: List<EvalUnit>, cases: Map<String, EvalCase>, judge: Boolean, avg: TokenAverages, prices: Prices): CostPlan {
        val chatCalls = units.sumOf { cases[it.caseId]?.turns?.size ?: 0 }
        val judgeCalls = if (judge) units.size else 0
        val chatIn = chatCalls * avg.chatInPerCall
        val chatOut = chatCalls * avg.chatOutPerCall
        val judgeIn = judgeCalls * avg.judgeInPerCall
        val judgeOut = judgeCalls * avg.judgeOutPerCall
        val chatCost = prices.chatCost(chatIn, chatOut)
        val judgeCost = if (judgeCalls == 0) 0.0 else prices.judgeCost(judgeIn, judgeOut)
        return CostPlan(
            cases = units.map { it.caseId }.distinct().size,
            evaluations = units.size,
            chatCalls = chatCalls,
            judgeCalls = judgeCalls,
            estChatInTokens = chatIn.toLong(),
            estChatOutTokens = chatOut.toLong(),
            estJudgeInTokens = judgeIn.toLong(),
            estJudgeOutTokens = judgeOut.toLong(),
            estCostUsd = if (chatCost != null && judgeCost != null) chatCost + judgeCost else null,
            tokenSource = avg.source,
        )
    }
}

/** Fallo al comprobar presupuestos antes de empezar. */
class BudgetExceeded(message: String) : RuntimeException(message)

/**
 * Límites duros de llamadas y de coste estimado. [checkPlan] aborta antes de empezar si el plan ya
 * los supera; [tryReserve] se llama antes de cada llamada real (incluidos reintentos) y niega la que
 * superaría el límite, de modo que nunca se excede.
 */
class BudgetGuard(
    private val maxCalls: Int? = null,
    private val maxUsd: Double? = null,
    private val costPerChatCall: Double? = null,
    private val costPerJudgeCall: Double? = null,
) {
    private var calls = 0
    private var usd = 0.0

    init {
        if (maxUsd != null) require(costPerChatCall != null) { "--budget-usd necesita --price-in y --price-out" }
    }

    fun checkPlan(plan: CostPlan) {
        if (maxCalls != null && plan.totalCalls > maxCalls) {
            throw BudgetExceeded("El plan necesita ${plan.totalCalls} llamadas y el límite es $maxCalls (--budget-calls). No se hizo ninguna llamada.")
        }
        if (maxUsd != null) {
            val cost = plan.estCostUsd ?: throw BudgetExceeded("--budget-usd necesita precios para el chat y, con --judge, para el juez.")
            if (cost > maxUsd) {
                throw BudgetExceeded("Coste estimado %.4f USD supera el límite %.4f USD (--budget-usd). No se hizo ninguna llamada.".format(java.util.Locale.ROOT, cost, maxUsd))
            }
        }
    }

    @Synchronized
    fun tryReserve(kind: CallKind): Boolean {
        val cost = when (kind) {
            CallKind.CHAT -> costPerChatCall ?: 0.0
            CallKind.JUDGE -> costPerJudgeCall ?: costPerChatCall ?: 0.0
        }
        if (maxCalls != null && calls + 1 > maxCalls) return false
        if (maxUsd != null && usd + cost > maxUsd + 1e-12) return false
        calls++
        usd += cost
        return true
    }

    @get:Synchronized
    val reservedCalls: Int get() = calls
}

enum class CallKind { CHAT, JUDGE }
