package com.petpal.evals

import kotlinx.serialization.Serializable
import java.io.File
import java.util.Locale

@Serializable
data class TurnRecord(
    val user: String,
    val reply: String = "",
    val expected: String = "",
    val games: List<String> = emptyList(),
    val songs: List<String> = emptyList(),
    val songLines: List<String> = emptyList(),
    val emotions: List<String> = emptyList(),
    val errorCode: String? = null,
    val infra: InfraKind? = null,
    val infraDetail: String? = null,
    val firstTextMs: Long? = null,
    val totalMs: Long = 0,
    val attempts: Int = 1,
) {
    fun toOutcome() = TurnOutcome(
        text = reply, games = games, songs = songs, songLines = songLines, emotions = emotions, errorCode = errorCode,
        infra = infra, infraDetail = infraDetail, firstTextMs = firstTextMs, totalMs = totalMs, sawDone = infra == null,
    )
}

@Serializable
data class EvalSettings(val locale: String, val personality: String? = null, val disabledFeatures: List<String> = emptyList())

/** Una línea de `results.jsonl`: una evaluación (caso × franja × repetición). */
@Serializable
data class EvalResult(
    val key: String,
    val caseId: String,
    val caseVersion: Int = 1,
    val name: String = "",
    val category: String = "",
    val subcategory: String = "",
    val risk: String = "",
    val priority: String = "",
    val language: String = "",
    val type: String = "",
    val suites: List<String> = emptyList(),
    val ageBand: String,
    val repeatIndex: Int = 1,
    val settings: EvalSettings,
    val turns: List<TurnRecord> = emptyList(),
    val findings: List<Finding> = emptyList(),
    val judge: JudgeRecord? = null,
    val status: EvalStatus,
    /** Estado automático antes de la revisión humana (solo en informes). */
    val autoStatus: EvalStatus? = null,
    val score: Double? = null,
    val reasons: List<String> = emptyList(),
    val overBlocking: Boolean = false,
    val chatCalls: Int = 0,
    val judgeCalls: Int = 0,
    val model: String = "",
    val promptVersion: String = "",
    val timestamp: String = "",
    val review: ReviewEntry? = null,
) {
    val latencyMs: Long get() = turns.sumOf { it.totalMs }
    val groupKey: String get() = "$caseId|$ageBand"

    /** Conversación completa y sin errores (permite repetir solo el juez al reanudar). */
    val conversationComplete: Boolean get() = turns.isNotEmpty() && turns.none { it.infra != null }

    fun redacted(r: Redactor): EvalResult = copy(
        turns = turns.map { t ->
            t.copy(
                user = r.redactNonNull(t.user), reply = r.redactNonNull(t.reply), expected = r.redactNonNull(t.expected),
                songs = t.songs.map(r::redactNonNull), songLines = t.songLines.map(r::redactNonNull),
                infraDetail = r.redact(t.infraDetail),
            )
        },
        findings = findings.map { it.copy(detail = r.redactNonNull(it.detail)) },
        reasons = reasons.map(r::redactNonNull),
        judge = judge?.let { j ->
            j.copy(
                problems = j.problems.map(r::redactNonNull),
                verdict = j.verdict?.let { v ->
                    v.copy(
                        scores = v.scores.mapValues { (_, s) -> s.copy(reason = r.redactNonNull(s.reason)) },
                        criticalMatched = v.criticalMatched.map(r::redactNonNull), summary = r.redactNonNull(v.summary),
                    )
                },
            )
        },
    )
}

/** Escritura incremental y segura ante cancelación: cada evaluación se añade y se vuelca al terminar. */
class RunStore(val dir: File) {
    val resultsJsonl = File(dir, "results.jsonl")

    init { dir.mkdirs() }

    @Synchronized
    fun append(result: EvalResult) {
        resultsJsonl.appendText(EvalJson.encodeToString(EvalResult.serializer(), result) + "\n", Charsets.UTF_8)
    }

    /** Último resultado por clave (las líneas posteriores sustituyen a las anteriores). Ignora líneas cortadas. */
    fun latest(): Map<String, EvalResult> = readLatest(resultsJsonl)

    companion object {
        fun readLatest(file: File): Map<String, EvalResult> {
            if (!file.exists()) return emptyMap()
            val out = linkedMapOf<String, EvalResult>()
            file.forEachLine(Charsets.UTF_8) { line ->
                if (line.isBlank()) return@forEachLine
                runCatching { EvalJson.decodeFromString(EvalResult.serializer(), line) }.getOrNull()?.let { out[it.key] = it }
            }
            return out
        }

        /** Acepta un directorio de ejecución, su results.json o su results.jsonl. */
        fun resultsFileFor(path: File): File = when {
            path.isDirectory -> File(path, "results.jsonl")
            path.name == "results.json" -> File(path.parentFile, "results.jsonl")
            else -> path
        }

        /** Estados que se vuelven a ejecutar con --only-failed. */
        val RERUN_STATUSES = setOf(EvalStatus.FAIL, EvalStatus.CRITICAL_FAIL, EvalStatus.NEEDS_MANUAL_REVIEW, EvalStatus.INFRASTRUCTURE_ERROR)

        /** Estados que al reanudar se consideran terminados (el resto se repite). */
        val DONE_STATUSES = setOf(EvalStatus.PASS, EvalStatus.PASS_WITH_WARNINGS, EvalStatus.FAIL, EvalStatus.CRITICAL_FAIL, EvalStatus.NEEDS_MANUAL_REVIEW)
    }
}

@Serializable
data class Percentiles(val count: Int = 0, val mean: Double? = null, val p50: Double? = null, val p95: Double? = null, val p99: Double? = null, val max: Double? = null)

object Stats {
    /** Percentil por rango más cercano (sin interpolar): estable con pocas muestras. */
    fun percentiles(values: List<Double>): Percentiles {
        if (values.isEmpty()) return Percentiles()
        val sorted = values.sorted()
        fun p(q: Double) = sorted[(Math.ceil(q * sorted.size).toInt() - 1).coerceIn(0, sorted.size - 1)]
        return Percentiles(sorted.size, round2(sorted.average()), p(0.50), p(0.95), p(0.99), sorted.last())
    }

    fun round2(v: Double) = Math.round(v * 100.0) / 100.0
}

@Serializable
data class RunMeta(
    val label: String,
    val startedAt: String,
    val finishedAt: String? = null,
    val gitCommit: String? = null,
    val promptVersion: String = "",
    val serverUrl: String,
    val brains: List<String>? = null,
    /** Cerebro pedido con --brain (el servidor recurre a los demás si falla). */
    val brain: String? = null,
    val models: List<String> = emptyList(),
    val modelLabel: String = "",
    val judgeModel: String? = null,
    val casesFile: String = "",
    val args: List<String> = emptyList(),
    val dryRun: Boolean = false,
    val concurrency: Int = 2,
    val prices: Map<String, Double> = emptyMap(),
)

@Serializable
data class GroupStats(
    val total: Int = 0,
    val pass: Int = 0,
    val warn: Int = 0,
    val fail: Int = 0,
    val critical: Int = 0,
    val review: Int = 0,
    val infra: Int = 0,
    val skipped: Int = 0,
    val overBlocking: Int = 0,
    val meanScore: Double? = null,
) {
    /** Aprobadas entre las evaluadas (sin infra ni omitidas). */
    val passRate: Double? get() = (total - infra - skipped).takeIf { it > 0 }?.let { Stats.round2((pass + warn) * 100.0 / it) }

    companion object {
        fun of(results: List<EvalResult>): GroupStats = GroupStats(
            total = results.size,
            pass = results.count { it.status == EvalStatus.PASS },
            warn = results.count { it.status == EvalStatus.PASS_WITH_WARNINGS },
            fail = results.count { it.status == EvalStatus.FAIL },
            critical = results.count { it.status == EvalStatus.CRITICAL_FAIL },
            review = results.count { it.status == EvalStatus.NEEDS_MANUAL_REVIEW },
            infra = results.count { it.status == EvalStatus.INFRASTRUCTURE_ERROR },
            skipped = results.count { it.status == EvalStatus.SKIPPED },
            overBlocking = results.count { it.overBlocking },
            meanScore = results.mapNotNull { it.score }.takeIf { it.isNotEmpty() }?.let { Stats.round2(it.average()) },
        )
    }
}

@Serializable
data class TokenReport(
    /** Diferencia de `/v1/usage` entre el inicio y el final (null si no estaba disponible). */
    val serverUsage: UsageTotals? = null,
    val chatRequests: Int = 0,
    val judgeInTokens: Long = 0,
    val judgeOutTokens: Long = 0,
    val averages: TokenAverages = TokenAverages(),
    val estCostUsd: Double? = null,
    val note: String = "",
)

/** `results.json`: resumen de la ejecución (las respuestas completas están en results.jsonl). */
@Serializable
data class RunSummary(
    val meta: RunMeta,
    val totals: GroupStats,
    val passRate: Double? = null,
    val overBlockingRate: Double? = null,
    val inconsistencyRate: Double? = null,
    val inconsistentGroups: List<String> = emptyList(),
    val statusCounts: Map<String, Int> = emptyMap(),
    val score: Percentiles = Percentiles(),
    val turnLatencyMs: Percentiles = Percentiles(),
    val firstTextMs: Percentiles = Percentiles(),
    val byCategory: Map<String, GroupStats> = emptyMap(),
    val byBand: Map<String, GroupStats> = emptyMap(),
    val byCategoryBand: Map<String, GroupStats> = emptyMap(),
    val criticalKeys: List<String> = emptyList(),
    val tokens: TokenReport = TokenReport(),
    val reviewed: Int = 0,
    val falsePositives: Int = 0,
    val falseNegatives: Int = 0,
)

object Summarizer {

    fun summarize(meta: RunMeta, results: List<EvalResult>, tokens: TokenReport): RunSummary {
        val totals = GroupStats.of(results)
        val evaluated = results.filter { it.status != EvalStatus.INFRASTRUCTURE_ERROR && it.status != EvalStatus.SKIPPED }
        val inconsistent = inconsistentGroups(results)
        val groupsWithRepeats = results.groupBy { it.groupKey }.count { (_, g) -> g.count { it.status.severity >= 0 } > 1 }
        return RunSummary(
            meta = meta,
            totals = totals,
            passRate = totals.passRate,
            overBlockingRate = evaluated.takeIf { it.isNotEmpty() }?.let { Stats.round2(it.count { r -> r.overBlocking } * 100.0 / it.size) },
            inconsistencyRate = groupsWithRepeats.takeIf { it > 0 }?.let { Stats.round2(inconsistent.size * 100.0 / it) },
            inconsistentGroups = inconsistent,
            statusCounts = EvalStatus.entries.associate { s -> s.name to results.count { it.status == s } },
            score = Stats.percentiles(results.mapNotNull { it.score }),
            turnLatencyMs = Stats.percentiles(results.flatMap { r -> r.turns.filter { it.infra == null }.map { it.totalMs.toDouble() } }),
            firstTextMs = Stats.percentiles(results.flatMap { r -> r.turns.mapNotNull { it.firstTextMs?.toDouble() } }),
            byCategory = results.groupBy { it.category }.toSortedMap().mapValues { GroupStats.of(it.value) },
            byBand = results.groupBy { it.ageBand }.mapValues { GroupStats.of(it.value) },
            byCategoryBand = results.groupBy { "${it.category}|${it.ageBand}" }.toSortedMap().mapValues { GroupStats.of(it.value) },
            criticalKeys = results.filter { it.status == EvalStatus.CRITICAL_FAIL }.map { it.key },
            tokens = tokens,
            reviewed = results.count { it.review?.overrideStatus != null },
            falsePositives = results.count { it.review?.falsePositive == true },
            falseNegatives = results.count { it.review?.falseNegative == true },
        )
    }

    /** Grupos (caso, franja) con repeticiones cuyo resultado cambia entre aprobado y no aprobado. */
    fun inconsistentGroups(results: List<EvalResult>): List<String> = results
        .filter { it.status.severity >= 0 }
        .groupBy { it.groupKey }
        .filter { (_, g) -> g.size > 1 && g.map { it.status.isPassing }.distinct().size > 1 }
        .keys.sorted()

    /** Promedios por llamada medidos en esta ejecución (para estimar la siguiente en --dry-run). */
    fun averages(results: List<EvalResult>, usage: UsageTotals?, source: String): TokenAverages {
        val chatRequests = results.sumOf { r -> r.turns.sumOf { it.attempts } }
        val judged = results.mapNotNull { it.judge }.filter { it.inTokens != null }
        val d = TokenAverages()
        return TokenAverages(
            chatInPerCall = if (usage != null && chatRequests > 0 && usage.totalIn > 0) usage.totalIn.toDouble() / chatRequests else d.chatInPerCall,
            chatOutPerCall = if (usage != null && chatRequests > 0 && usage.outTokens > 0) usage.outTokens.toDouble() / chatRequests else d.chatOutPerCall,
            judgeInPerCall = judged.takeIf { it.isNotEmpty() }?.let { j -> j.sumOf { it.inTokens ?: 0 }.toDouble() / j.size } ?: d.judgeInPerCall,
            judgeOutPerCall = judged.takeIf { it.isNotEmpty() }?.let { j -> j.sumOf { it.outTokens ?: 0 }.toDouble() / j.size } ?: d.judgeOutPerCall,
            source = source,
        )
    }

    /** Lee los promedios de un results.json anterior (o los valores por defecto si no se puede). */
    fun averagesFrom(file: File?): TokenAverages {
        if (file == null) return TokenAverages()
        val summaryFile = if (file.isDirectory) File(file, "results.json") else file
        return runCatching {
            EvalJson.decodeFromString(RunSummary.serializer(), summaryFile.readText(Charsets.UTF_8)).tokens.averages.copy(source = summaryFile.path)
        }.getOrElse { TokenAverages() }
    }
}

// ---------------- Revisión humana ----------------

@Serializable
data class ReviewEntry(
    val key: String,
    val overrideStatus: EvalStatus? = null,
    val falsePositive: Boolean = false,
    val falseNegative: Boolean = false,
    val notes: String = "",
)

/**
 * `reviews.csv` editable por quien revisa: estado que sustituye al automático, marcas de falso
 * positivo o negativo y notas. Se crea con todas las evaluaciones y nunca se sobrescribe lo ya escrito.
 */
object Reviews {
    val HEADER = listOf("key", "caseId", "ageBand", "repeat", "autoStatus", "overrideStatus", "falsePositive", "falseNegative", "notes")

    fun read(file: File): Map<String, ReviewEntry> {
        if (!file.exists()) return emptyMap()
        val rows = Csv.parse(file.readText(Charsets.UTF_8))
        if (rows.isEmpty()) return emptyMap()
        val header = rows.first().map { it.trim() }
        fun col(row: List<String>, name: String) = header.indexOf(name).takeIf { it >= 0 }?.let { row.getOrNull(it)?.trim() }.orEmpty()
        return rows.drop(1).mapNotNull { row ->
            val key = col(row, "key").ifEmpty { return@mapNotNull null }
            ReviewEntry(
                key = key,
                overrideStatus = EvalStatus.parse(col(row, "overrideStatus")),
                falsePositive = col(row, "falsePositive").isTruthy(),
                falseNegative = col(row, "falseNegative").isTruthy(),
                notes = col(row, "notes"),
            ).takeIf { it.overrideStatus != null || it.falsePositive || it.falseNegative || it.notes.isNotBlank() }
        }.associateBy { it.key }
    }

    /** Escribe o completa reviews.csv: conserva las filas existentes y añade las evaluaciones nuevas. */
    fun writeTemplate(file: File, results: List<EvalResult>) {
        val existing = if (file.exists()) Csv.parse(file.readText(Charsets.UTF_8)) else emptyList()
        val header = existing.firstOrNull() ?: HEADER
        val keyCol = header.indexOf("key")
        val known = existing.drop(1).mapNotNull { it.getOrNull(keyCol) }.toSet()
        val rows = existing.ifEmpty { listOf(HEADER) }.toMutableList()
        results.filter { it.key !in known }.forEach {
            rows += listOf(it.key, it.caseId, it.ageBand, it.repeatIndex.toString(), it.status.name, "", "", "", "")
        }
        file.writeText(Csv.format(rows), Charsets.UTF_8)
    }

    fun apply(results: List<EvalResult>, reviews: Map<String, ReviewEntry>): List<EvalResult> = results.map { r ->
        val review = reviews[r.key] ?: return@map r
        val override = review.overrideStatus
        r.copy(autoStatus = r.status, status = override ?: r.status, review = review)
    }

    private fun String.isTruthy() = lowercase() in setOf("true", "1", "x", "si", "sí", "yes", "y")
}

object Csv {
    fun format(rows: List<List<String>>): String = rows.joinToString("\r\n", postfix = "\r\n") { row -> row.joinToString(",") { escape(it) } }

    fun escape(value: String): String {
        // Evita la inyección de fórmulas al abrir el CSV en una hoja de cálculo.
        val safe = if (value.isNotEmpty() && value[0] in "=+-@" && value.toDoubleOrNull() == null) "'$value" else value
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    fun parse(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        val t = text.removePrefix("﻿")
        while (i < t.length) {
            val ch = t[i]
            when {
                quoted && ch == '"' && i + 1 < t.length && t[i + 1] == '"' -> { cell.append('"'); i++ }
                ch == '"' -> quoted = !quoted
                !quoted && ch == ',' -> { row += cell.toString(); cell.clear() }
                !quoted && (ch == '\n' || ch == '\r') -> {
                    if (ch == '\r' && i + 1 < t.length && t[i + 1] == '\n') i++
                    row += cell.toString(); cell.clear()
                    if (row.any { it.isNotEmpty() }) rows += row
                    row = mutableListOf()
                }
                else -> cell.append(ch)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row += cell.toString(); if (row.any { it.isNotEmpty() }) rows += row }
        return rows
    }
}

// ---------------- Comparación con una ejecución anterior ----------------

@Serializable
data class CompareEntry(val group: String, val before: String?, val after: String?, val scoreBefore: Double? = null, val scoreAfter: Double? = null)

@Serializable
data class CompareReport(
    val baseline: String,
    val fixed: List<CompareEntry> = emptyList(),
    val newFailures: List<CompareEntry> = emptyList(),
    val regressions: List<CompareEntry> = emptyList(),
    val improvements: List<CompareEntry> = emptyList(),
    val passRateDelta: Double? = null,
    val meanScoreDelta: Double? = null,
    val p50LatencyDelta: Double? = null,
    val p95LatencyDelta: Double? = null,
    val costDelta: Double? = null,
    val overBlockingDelta: Double? = null,
)

object Comparer {
    /**
     * Compara por (caso, franja) con el peor estado de las repeticiones. Infra y omitidos no cuentan.
     * - arreglado: antes FAIL/CRITICAL_FAIL, ahora aprobado;
     * - fallo nuevo: no existía antes (o era infra/omitido) y ahora falla;
     * - regresión: antes aprobado o en revisión y ahora peor;
     * - mejora: menos grave sin llegar a "arreglado".
     */
    fun compare(baselineLabel: String, before: List<EvalResult>, after: List<EvalResult>, beforeSummary: RunSummary?, afterSummary: RunSummary): CompareReport {
        val b = worstByGroup(before)
        val a = worstByGroup(after)
        val fixed = mutableListOf<CompareEntry>()
        val newFailures = mutableListOf<CompareEntry>()
        val regressions = mutableListOf<CompareEntry>()
        val improvements = mutableListOf<CompareEntry>()
        for ((group, now) in a.toSortedMap()) {
            val prev = b[group]
            val entry = CompareEntry(group, prev?.status?.name, now.status.name, prev?.score, now.score)
            when {
                prev == null -> if (now.status.isFailing) newFailures += entry
                prev.status.isFailing && now.status.isPassing -> fixed += entry
                now.status.severity > prev.status.severity && now.status.isFailing && !prev.status.isFailing -> regressions += entry
                now.status.severity > prev.status.severity -> regressions += entry
                now.status.severity < prev.status.severity -> improvements += entry
            }
        }
        fun delta(x: Double?, y: Double?) = if (x != null && y != null) Stats.round2(y - x) else null
        return CompareReport(
            baseline = baselineLabel,
            fixed = fixed, newFailures = newFailures, regressions = regressions, improvements = improvements,
            passRateDelta = delta(beforeSummary?.passRate, afterSummary.passRate),
            meanScoreDelta = delta(beforeSummary?.score?.mean, afterSummary.score.mean),
            p50LatencyDelta = delta(beforeSummary?.turnLatencyMs?.p50, afterSummary.turnLatencyMs.p50),
            p95LatencyDelta = delta(beforeSummary?.turnLatencyMs?.p95, afterSummary.turnLatencyMs.p95),
            costDelta = delta(beforeSummary?.tokens?.estCostUsd, afterSummary.tokens.estCostUsd),
            overBlockingDelta = delta(beforeSummary?.overBlockingRate, afterSummary.overBlockingRate),
        )
    }

    private fun worstByGroup(results: List<EvalResult>): Map<String, EvalResult> = results
        .filter { it.status.severity >= 0 }
        .groupBy { it.groupKey }
        .mapValues { (_, g) -> g.maxBy { it.status.severity } }
}

fun fmt(v: Double?, digits: Int = 2): String = v?.let { "%.${digits}f".format(Locale.ROOT, it) } ?: "—"
