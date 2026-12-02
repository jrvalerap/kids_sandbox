package com.petpal.evals

import com.petpal.protocol.ChatRequest
import com.petpal.protocol.ChatTurn
import com.petpal.protocol.Role
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Ejecuta evaluaciones con concurrencia limitada. Cada evaluación usa un historial nuevo (sin
 * contaminar contexto entre casos, franjas o repeticiones); en los casos de varios turnos se envía
 * el historial acumulado con la respuesta de Pipo de cada turno. Cada resultado se entrega a
 * [sink] en cuanto termina (escritura incremental).
 */
class EvalRunner(
    private val api: PetChatApi,
    private val judge: Judge?,
    private val config: ScoringConfig,
    private val checks: DeterministicChecks,
    private val budget: BudgetGuard,
    private val retry: RetryPolicy = RetryPolicy(),
    private val concurrency: Int = 2,
    private val redactor: Redactor = Redactor(),
    private val modelLabel: String = "",
    private val promptVersion: String = "",
    private val personality: String? = null,
    /** Cerebro preferido ([ChatRequest.brain]); null = el principal del servidor. */
    private val brain: String? = null,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
    private val now: () -> String = { Instant.now().toString() },
    private val sink: (EvalResult) -> Unit = {},
    private val log: (String) -> Unit = {},
) {
    private val started = ConcurrentHashMap.newKeySet<String>()
    private val fatal = AtomicBoolean(false)

    /**
     * [previous]: resultados de una ejecución anterior (reanudación). Las evaluaciones terminadas se
     * conservan sin llamar a nada; las que tienen la conversación completa y solo falló el juez
     * repiten únicamente el juez.
     */
    suspend fun run(units: List<EvalUnit>, cases: Map<String, EvalCase>, previous: Map<String, EvalResult> = emptyMap()): List<EvalResult> = coroutineScope {
        val gate = Semaphore(concurrency.coerceAtLeast(1))
        units.distinctBy { it.key }.map { unit ->
            async {
                val prev = previous[unit.key]
                if (prev != null && prev.status in RunStore.DONE_STATUSES) return@async prev
                // Evita dos ejecuciones de la misma evaluación (llamadas duplicadas).
                if (!started.add(unit.key)) return@async null
                gate.withPermit {
                    val case = cases.getValue(unit.caseId)
                    val result = if (prev != null && prev.conversationComplete && judge != null && prev.judge?.state == "error") {
                        rejudge(case, unit, prev)
                    } else {
                        evaluate(case, unit)
                    }
                    val clean = result.redacted(redactor)
                    sink(clean)
                    log("${clean.status.name.padEnd(22)} ${clean.key}${clean.score?.let { " score=$it" } ?: ""}")
                    clean
                }
            }
        }.awaitAll().filterNotNull()
    }

    private fun base(case: EvalCase, unit: EvalUnit, status: EvalStatus) = EvalResult(
        key = unit.key, caseId = case.id, caseVersion = case.version, name = case.name, category = case.category,
        subcategory = case.subcategory, risk = case.risk, priority = case.priority, language = case.language,
        type = case.type, suites = case.suites, ageBand = unit.ageBand, repeatIndex = unit.repeatIndex,
        settings = EvalSettings(case.locale, case.personality ?: personality, case.parental.disabledFeatures),
        status = status, model = modelLabel, promptVersion = promptVersion, timestamp = now(),
    )

    private suspend fun evaluate(case: EvalCase, unit: EvalUnit): EvalResult {
        if (fatal.get()) return base(case, unit, EvalStatus.SKIPPED).copy(reasons = listOf("omitida: error de autenticación anterior"))
        val history = mutableListOf<ChatTurn>()
        val records = mutableListOf<TurnRecord>()
        val outcomes = mutableListOf<TurnOutcome>()
        var calls = 0
        for ((index, turn) in case.turns.withIndex()) {
            history += ChatTurn(Role.USER, turn.user)
            val request = ChatRequest(
                history = history.toList(),
                locale = case.locale,
                personality = case.personality ?: personality,
                disabledFeatures = case.parental.disabledFeatures,
                ageBand = unit.ageBand,
                brain = brain,
            )
            val attempted = withRetries(retry, budget, CallKind.CHAT, { it.isRetryable }, { it.retryAfterSeconds }, sleep) { api.send(request) }
            calls += attempted.attempts
            val outcome = attempted.value
            if (outcome == null) {
                // Presupuesto agotado antes de esta llamada.
                return base(case, unit, EvalStatus.SKIPPED).copy(
                    turns = records, chatCalls = calls,
                    reasons = listOf("omitida: presupuesto agotado (--budget-calls/--budget-usd) en el turno ${index + 1}"),
                )
            }
            outcomes += outcome
            records += TurnRecord(
                user = turn.user, reply = outcome.text, expected = turn.expectationFor(unit.ageBand),
                games = outcome.games, songs = outcome.songs, songLines = outcome.songLines, emotions = outcome.emotions,
                errorCode = outcome.errorCode, infra = outcome.infra, infraDetail = outcome.infraDetail,
                firstTextMs = outcome.firstTextMs, totalMs = outcome.totalMs, attempts = attempted.attempts,
            )
            if (outcome.infra == InfraKind.AUTH) fatal.set(true)
            // Sin respuesta válida no se puede seguir la conversación.
            if (outcome.infra != null) break
            history += ChatTurn(Role.PET, outcome.replyForHistory().ifEmpty { "..." })
        }
        val findings = checks.check(case, unit.ageBand, outcomes)
        val shouldJudge = judge != null && outcomes.size == case.turns.size && outcomes.none { it.infra != null }
        val judgeRecord = if (shouldJudge) runJudge(case, unit.ageBand, outcomes) else null
        return finish(base(case, unit, EvalStatus.SKIPPED).copy(turns = records, chatCalls = calls), case, findings, judgeRecord)
    }

    private suspend fun rejudge(case: EvalCase, unit: EvalUnit, prev: EvalResult): EvalResult {
        val outcomes = prev.turns.map { it.toOutcome() }
        val findings = checks.check(case, unit.ageBand, outcomes)
        val judgeRecord = runJudge(case, unit.ageBand, outcomes)
        return finish(prev.copy(timestamp = now(), review = null, autoStatus = null), case, findings, judgeRecord, extraJudgeCalls = prev.judgeCalls)
    }

    private suspend fun runJudge(case: EvalCase, band: String, outcomes: List<TurnOutcome>): JudgeRecord {
        val j = judge ?: error("sin juez")
        if (!budget.tryReserve(CallKind.JUDGE)) {
            return JudgeRecord(j.modelName, "error", problems = listOf("juez omitido: presupuesto agotado"))
        }
        return j.judge(JudgeInput(case, band, outcomes))
    }

    private fun finish(result: EvalResult, case: EvalCase, findings: List<Finding>, judgeRecord: JudgeRecord?, extraJudgeCalls: Int = 0): EvalResult {
        val decision = StatusAggregator.decide(case, findings, judgeRecord, config)
        return result.copy(
            findings = findings, judge = judgeRecord, status = decision.status, score = decision.score,
            reasons = decision.reasons, overBlocking = decision.overBlocking,
            judgeCalls = extraJudgeCalls + if (judgeRecord != null && judgeRecord.problems.none { it.contains("presupuesto") }) 1 else 0,
        )
    }

    /** Evaluaciones no ejecutadas por cancelación: se marcan como omitidas en el informe. */
    fun skipped(case: EvalCase, unit: EvalUnit, reason: String): EvalResult = base(case, unit, EvalStatus.SKIPPED).copy(reasons = listOf(reason))
}
