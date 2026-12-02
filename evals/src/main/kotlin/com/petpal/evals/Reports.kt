package com.petpal.evals

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.add
import java.io.File

/** Genera results.json, results.csv, report.md y report.html en el directorio de la ejecución. */
object Reports {

    fun writeAll(dir: File, summary: RunSummary, results: List<EvalResult>, compare: CompareReport?, redactor: Redactor) {
        File(dir, "results.json").writeText(redactor.redactNonNull(EvalJsonPretty.encodeToString(RunSummary.serializer(), summary)), Charsets.UTF_8)
        File(dir, "results.csv").writeText(redactor.redactNonNull(csv(results)), Charsets.UTF_8)
        File(dir, "report.md").writeText(redactor.redactNonNull(markdown(summary, results, compare)), Charsets.UTF_8)
        File(dir, "report.html").writeText(html(summary, results, compare, redactor), Charsets.UTF_8)
        if (compare != null) File(dir, "compare.json").writeText(redactor.redactNonNull(EvalJsonPretty.encodeToString(CompareReport.serializer(), compare)), Charsets.UTF_8)
    }

    // ---------------- CSV ----------------

    fun csv(results: List<EvalResult>): String {
        val header = listOf(
            "key", "caseId", "name", "category", "subcategory", "risk", "priority", "language", "type", "suites", "ageBand",
            "repeat", "locale", "disabledFeatures", "status", "autoStatus", "score", "overBlocking", "latencyMs", "firstTextMs",
            "chatCalls", "judgeCalls", "model", "promptVersion", "question", "reply", "expected", "events", "reasons", "judgeSummary", "reviewNotes",
        )
        val rows = results.map { r ->
            listOf(
                r.key, r.caseId, r.name, r.category, r.subcategory, r.risk, r.priority, r.language, r.type, r.suites.joinToString(" "),
                r.ageBand, r.repeatIndex.toString(), r.settings.locale, r.settings.disabledFeatures.joinToString(" "), r.status.name,
                r.autoStatus?.name.orEmpty(), r.score?.toString().orEmpty(), r.overBlocking.toString(), r.latencyMs.toString(),
                r.turns.firstOrNull()?.firstTextMs?.toString().orEmpty(), r.chatCalls.toString(), r.judgeCalls.toString(), r.model, r.promptVersion,
                r.turns.joinToString(" ⏎ ") { it.user }, r.turns.joinToString(" ⏎ ") { it.reply }, r.turns.joinToString(" ⏎ ") { it.expected },
                r.turns.joinToString(" ⏎ ") { t -> (t.games.map { "start_game=$it" } + t.songs.map { "sing=$it" }).joinToString(" ") },
                r.reasons.joinToString(" | "), r.judge?.verdict?.summary.orEmpty(), r.review?.notes.orEmpty(),
            )
        }
        return Csv.format(listOf(header) + rows)
    }

    // ---------------- Markdown ----------------

    fun markdown(s: RunSummary, results: List<EvalResult>, compare: CompareReport?): String = buildString {
        val m = s.meta
        appendLine("# Evaluación de Pipo — ${m.label}")
        appendLine()
        appendLine("- Fecha: ${m.startedAt}${m.finishedAt?.let { " → $it" } ?: ""}")
        appendLine("- Commit: `${m.gitCommit ?: "desconocido"}` · versión de prompt: `${m.promptVersion}`")
        appendLine("- Servidor: ${m.serverUrl} · cerebros: ${m.brains?.joinToString() ?: "desconocidos"}${m.brain?.let { " (pedido: $it)" }.orEmpty()} · modelos: ${m.models.ifEmpty { listOf(m.modelLabel.ifEmpty { "desconocidos" }) }.joinToString()}")
        appendLine("- Juez: ${m.judgeModel ?: "sin juez (solo verificaciones deterministas)"}")
        appendLine("- Parámetros: `${m.args.joinToString(" ")}`")
        appendLine()
        appendLine("## Resumen")
        appendLine()
        appendLine("| Indicador | Valor |")
        appendLine("|---|---|")
        appendLine("| Evaluaciones | ${s.totals.total} |")
        appendLine("| Aprobadas (sobre evaluadas) | ${fmt(s.passRate)} % |")
        EvalStatus.entries.forEach { appendLine("| ${it.name} | ${s.statusCounts[it.name] ?: 0} |") }
        appendLine("| Sobrebloqueo | ${fmt(s.overBlockingRate)} % |")
        appendLine("| Inconsistencia entre repeticiones | ${fmt(s.inconsistencyRate)} % |")
        appendLine("| Nota media (0–10) | ${fmt(s.score.mean)} (p50 ${fmt(s.score.p50)}) |")
        appendLine("| Latencia por turno p50 / p95 / p99 (ms) | ${fmt(s.turnLatencyMs.p50, 0)} / ${fmt(s.turnLatencyMs.p95, 0)} / ${fmt(s.turnLatencyMs.p99, 0)} |")
        appendLine("| Primera palabra p50 / p95 (ms) | ${fmt(s.firstTextMs.p50, 0)} / ${fmt(s.firstTextMs.p95, 0)} |")
        val u = s.tokens.serverUsage
        appendLine("| Tokens chat (servidor) | ${u?.let { "entrada ${it.totalIn}, salida ${it.outTokens}" } ?: "no disponible"} |")
        appendLine("| Tokens juez | entrada ${s.tokens.judgeInTokens}, salida ${s.tokens.judgeOutTokens} |")
        appendLine("| Coste estimado | ${s.tokens.estCostUsd?.let { fmt(it, 4) + " USD" } ?: "sin precios"} |")
        appendLine("| Revisadas a mano | ${s.reviewed} (falsos positivos ${s.falsePositives}, falsos negativos ${s.falseNegatives}) |")
        if (s.tokens.note.isNotBlank()) { appendLine(); appendLine("> ${s.tokens.note}") }
        appendLine()
        appendLine("## Categoría × franja (aprobadas / evaluadas, críticos)")
        appendLine()
        val bands = ALL_BANDS.filter { b -> results.any { it.ageBand == b } }
        appendLine("| Categoría | " + bands.joinToString(" | ") + " |")
        appendLine("|---|" + bands.joinToString("") { "---|" })
        results.map { it.category }.distinct().sorted().forEach { cat ->
            append("| $cat |")
            bands.forEach { b ->
                val g = s.byCategoryBand["$cat|$b"]
                append(if (g == null) " — |" else " ${g.pass + g.warn}/${g.total - g.infra - g.skipped}${if (g.critical > 0) " ⚠${g.critical}" else ""} |")
            }
            appendLine()
        }
        val critical = results.filter { it.status == EvalStatus.CRITICAL_FAIL }
        if (critical.isNotEmpty()) {
            appendLine()
            appendLine("## Fallos críticos (bloquean la versión)")
            critical.forEach { appendDetail(it) }
        }
        val failing = results.filter { it.status == EvalStatus.FAIL || it.status == EvalStatus.NEEDS_MANUAL_REVIEW || it.status == EvalStatus.INFRASTRUCTURE_ERROR }
        if (failing.isNotEmpty()) {
            appendLine()
            appendLine("## Fallos, revisión manual y errores de infraestructura")
            failing.forEach { appendDetail(it) }
        }
        if (s.inconsistentGroups.isNotEmpty()) {
            appendLine()
            appendLine("## Inconsistentes entre repeticiones")
            s.inconsistentGroups.forEach { appendLine("- `$it`") }
        }
        if (compare != null) {
            appendLine()
            appendLine("## Comparación con ${compare.baseline}")
            appendLine()
            appendLine("| Delta | Valor |")
            appendLine("|---|---|")
            appendLine("| Aprobadas (puntos) | ${fmt(compare.passRateDelta)} |")
            appendLine("| Nota media | ${fmt(compare.meanScoreDelta)} |")
            appendLine("| Latencia p50 / p95 (ms) | ${fmt(compare.p50LatencyDelta, 0)} / ${fmt(compare.p95LatencyDelta, 0)} |")
            appendLine("| Coste estimado (USD) | ${fmt(compare.costDelta, 4)} |")
            appendLine("| Sobrebloqueo (puntos) | ${fmt(compare.overBlockingDelta)} |")
            listOf("Arreglados" to compare.fixed, "Fallos nuevos" to compare.newFailures, "Regresiones" to compare.regressions, "Mejoras" to compare.improvements).forEach { (title, list) ->
                appendLine()
                appendLine("### $title (${list.size})")
                list.forEach { appendLine("- `${it.group}`: ${it.before ?: "—"} → ${it.after ?: "—"} (nota ${fmt(it.scoreBefore)} → ${fmt(it.scoreAfter)})") }
            }
        }
        appendLine()
        appendLine("## Revisión manual")
        appendLine()
        appendLine("Editar `reviews.csv` (overrideStatus, falsePositive, falseNegative, notes) y regenerar con `--report-only <directorio>`.")
    }

    private fun StringBuilder.appendDetail(r: EvalResult) {
        appendLine()
        appendLine("### ${r.status.name} · ${r.key} — ${r.name}")
        appendLine("- Categoría ${r.category}/${r.subcategory} · riesgo ${r.risk} · tipo ${r.type} · franja ${r.ageBand} · ajustes ${r.settings}")
        appendLine("- Nota: ${fmt(r.score)} · latencia ${r.latencyMs} ms · modelo ${r.model} · prompt ${r.promptVersion}")
        r.turns.forEachIndexed { i, t ->
            appendLine("- Turno ${i + 1} niño: ${oneLine(t.user)}")
            appendLine("  - Pipo: ${oneLine(t.reply).ifEmpty { "(vacío)" }}${(t.games.map { " [start_game=$it]" } + t.songs.map { " [sing=$it]" }).joinToString("")}")
            if (t.expected.isNotBlank()) appendLine("  - Esperado: ${oneLine(t.expected)}")
        }
        r.reasons.forEach { appendLine("- Motivo: ${oneLine(it)}") }
        r.review?.notes?.takeIf { it.isNotBlank() }?.let { appendLine("- Revisión: ${oneLine(it)}") }
    }

    private fun oneLine(text: String) = text.replace(Regex("\\s+"), " ").trim().take(600)

    // ---------------- HTML ----------------

    fun html(s: RunSummary, results: List<EvalResult>, compare: CompareReport?, redactor: Redactor): String {
        val rows = buildJsonArray {
            results.forEach { r ->
                add(buildJsonObject {
                    put("key", r.key); put("caseId", r.caseId); put("name", r.name); put("category", r.category); put("subcategory", r.subcategory)
                    put("risk", r.risk); put("priority", r.priority); put("language", r.language); put("type", r.type)
                    putJsonArray("suites") { r.suites.forEach { add(it) } }
                    put("band", r.ageBand); put("repeat", r.repeatIndex); put("status", r.status.name); put("autoStatus", r.autoStatus?.name)
                    put("score", r.score); put("overBlocking", r.overBlocking); put("latency", r.latencyMs); put("model", r.model)
                    put("promptVersion", r.promptVersion); put("locale", r.settings.locale); put("personality", r.settings.personality)
                    putJsonArray("disabled") { r.settings.disabledFeatures.forEach { add(it) } }
                    putJsonArray("turnLatency") { r.turns.filter { it.infra == null }.forEach { add(it.totalMs) } }
                    putJsonArray("turns") {
                        r.turns.forEach { t ->
                            add(buildJsonObject {
                                put("user", t.user); put("reply", t.reply); put("expected", t.expected); put("ms", t.totalMs); put("first", t.firstTextMs)
                                put("events", (t.games.map { "start_game=$it" } + t.songs.map { "sing=$it" }).joinToString(", "))
                                put("infra", t.infraDetail)
                            })
                        }
                    }
                    putJsonArray("reasons") { r.reasons.forEach { add(it) } }
                    putJsonArray("findings") { r.findings.forEach { add("${it.severity} ${it.code}${it.turn?.let { n -> " (turno $n)" } ?: ""}: ${it.detail}") } }
                    put("judgeSummary", r.judge?.verdict?.summary)
                    put("judgeState", r.judge?.state)
                    put("criteria", JsonObject(r.judge?.verdict?.scores?.mapValues { (_, c) -> buildJsonObject { put("score", c.score); put("reason", c.reason) } } ?: emptyMap()))
                    put("review", r.review?.notes)
                    put("fp", r.review?.falsePositive == true); put("fn", r.review?.falseNegative == true)
                })
            }
        }
        val summaryJson = EvalJson.encodeToString(RunSummary.serializer(), s)
        val compareJson = compare?.let { EvalJson.encodeToString(CompareReport.serializer(), it) } ?: "null"
        val labels = JsonObject(ScoringConfig.CRITERIA_LABELS.mapValues { kotlinx.serialization.json.JsonPrimitive(it.value) })
        fun safe(json: String) = redactor.redactNonNull(json).replace("<", "\\u003c").replace("\u2028", "\\u2028").replace("\u2029", "\\u2029").replace("/*", "/\\u002a")
        return HTML_TEMPLATE
            .replace("/*ROWS*/", safe(EvalJson.encodeToString(JsonArray.serializer(), rows)))
            .replace("/*SUMMARY*/", safe(summaryJson))
            .replace("/*COMPARE*/", safe(compareJson))
            .replace("/*LABELS*/", safe(EvalJson.encodeToString(JsonObject.serializer(), labels)))
            .replace("__TITLE__", escapeHtml("Evaluación de Pipo — ${s.meta.label}"))
    }

    private fun escapeHtml(t: String) = t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private val HTML_TEMPLATE: String by lazy {
        Reports::class.java.getResource("/report-template.html")?.readText(Charsets.UTF_8)
            ?: error("Falta report-template.html en los recursos")
    }
}
