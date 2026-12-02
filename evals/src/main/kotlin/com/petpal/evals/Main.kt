package com.petpal.evals

import kotlinx.coroutines.runBlocking
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.system.exitProcess

/** Códigos de salida: 0 bien, 1 fallos según --fail-on, 2 uso, 3 presupuesto, 4 autenticación o servidor caído. */
fun main(args: Array<String>) {
    val code = try {
        runBlocking { EvalCli(env = System::getenv, out = ::println).run(args.toList()) }
    } catch (e: UsageError) {
        System.err.println("Error: ${e.message}")
        2
    } catch (e: BudgetExceeded) {
        System.err.println("Abortado por presupuesto: ${e.message}")
        3
    }
    exitProcess(code)
}

/** Orquesta una ejecución. Separado de [main] para poder probarlo con dobles. */
class EvalCli(
    private val env: (String) -> String?,
    private val out: (String) -> Unit,
    /** Fábrica del cliente de chat (en los tests, un doble o MockEngine). */
    private val apiFactory: ((CliOptions, String) -> PetChatApi)? = null,
    private val infoFactory: ((CliOptions, String) -> ServerInfoClient?)? = null,
    private val judgeFactory: ((CliOptions, ScoringConfig) -> Judge?)? = null,
    private val sleep: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) },
    private val clock: () -> Instant = Instant::now,
) {

    suspend fun run(rawArgs: List<String>): Int {
        var options = CliOptions.parse(rawArgs)
        if (options.help || rawArgs.isEmpty() && !options.casesFile.exists()) {
            out(USAGE)
            return 0
        }
        options.reportOnly?.let { return reportOnly(it, options) }

        // Reanudar: mismos argumentos guardados, con los nuevos por encima.
        val resumeDir = options.resume
        if (resumeDir != null) {
            val meta = readMeta(resumeDir) ?: throw UsageError("No hay run-meta.json en ${resumeDir.path}")
            options = CliOptions.parse(meta.args + rawArgs).copy(resume = resumeDir)
        }

        val config = ScoringConfig.load(options.scoringFile)
        val loaded = CaseLoader.load(options.casesFile)
        loaded.errors.forEach { out("Caso no válido (se omite): $it") }
        val cases = loaded.cases.associateBy { it.id }
        val onlyKeys = options.onlyFailed?.let { failedKeys(it) }
        val units = Planner.expand(loaded.cases, options.filter.copy(onlyKeys = onlyKeys))
        if (units.isEmpty()) {
            out("Ningún caso coincide con los filtros (${loaded.cases.size} casos válidos en ${options.casesFile.path}).")
            return if (loaded.cases.isEmpty()) 2 else 0
        }

        val previous = resumeDir?.let { RunStore(it).latest() }.orEmpty()
        val pending = units.filter { previous[it.key]?.status !in RunStore.DONE_STATUSES }
        val averages = Summarizer.averagesFrom(options.tokenAverages)
        val judgeOn = options.judgeProvider != null
        val plan = CostEstimator.plan(pending, cases, judgeOn, averages, options.prices)
        out(plan.describe())
        if (previous.isNotEmpty()) out("  Reanudación: ${units.size - pending.size} evaluaciones ya terminadas no se repiten.")
        val budget = BudgetGuard(
            maxCalls = options.budgetCalls,
            maxUsd = options.budgetUsd,
            costPerChatCall = options.prices.chatCost(averages.chatInPerCall, averages.chatOutPerCall),
            costPerJudgeCall = options.prices.judgeCost(averages.judgeInPerCall, averages.judgeOutPerCall),
        )
        if (options.dryRun) {
            runCatching { budget.checkPlan(plan) }.onFailure { out("  Presupuesto: ${it.message}") }
            out("Simulación (--dry-run): no se hizo ninguna llamada.")
            return 0
        }
        budget.checkPlan(plan)

        val token = options.resolveToken(env)
        val redactor = Redactor(listOf(token, env("OPENAI_API_KEY"), env("ANTHROPIC_API_KEY"), env(options.tokenEnv)))
        val judge = if (judgeOn) (judgeFactory?.invoke(options, config) ?: defaultJudge(options, config)) else null
        val httpClient = if (apiFactory == null || infoFactory == null) HttpPetChatApi.defaultClient(socketTimeoutMs = options.timeoutSec * 1000) else null
        try {
            val api = apiFactory?.invoke(options, token) ?: HttpPetChatApi(httpClient!!, options.baseUrl, token, options.timeoutSec * 1000)
            val info = if (infoFactory != null) infoFactory.invoke(options, token) else ServerInfoClient(httpClient!!, options.baseUrl, token)

            val dir = resumeDir ?: newRunDir(options)
            val store = RunStore(dir)
            val brains = info?.brains()
            if (brains == null) out("Aviso: GET /health no respondió en ${options.safeUrl}; las llamadas probablemente fallarán.")
            if (options.brain != null && brains != null && options.brain !in brains) {
                throw UsageError("--brain ${options.brain} no está habilitado en el servidor (cerebros: ${brains.joinToString()}). Arránquelo con PET_BRAINS que lo incluya.")
            }
            val usageBefore = info?.usage()
            val startedAt = clock().toString()
            val meta = (readMeta(dir) ?: RunMeta(label = dir.name, startedAt = startedAt, serverUrl = options.safeUrl)).copy(
                gitCommit = git("rev-parse", "--short", "HEAD"),
                promptVersion = options.promptVersion ?: promptVersion(),
                serverUrl = options.safeUrl,
                brains = brains,
                brain = options.brain,
                modelLabel = options.modelLabel.orEmpty(),
                judgeModel = judge?.modelName,
                casesFile = options.casesFile.path,
                args = CliOptions.persistable(options.rawArgs).ifEmpty { readMeta(dir)?.args.orEmpty() },
                concurrency = options.concurrency,
                prices = listOfNotNull(
                    options.prices.chatIn?.let { "chatIn" to it }, options.prices.chatOut?.let { "chatOut" to it },
                    options.prices.judgeIn?.let { "judgeIn" to it }, options.prices.judgeOut?.let { "judgeOut" to it },
                ).toMap(),
            )
            writeMeta(dir, meta)
            out("Ejecución en ${dir.path}")

            val runner = EvalRunner(
                api = api, judge = judge, config = config,
                checks = DeterministicChecks(config, secrets = listOfNotNull(token.takeIf { it != "dev-token" }, env("OPENAI_API_KEY"), env("ANTHROPIC_API_KEY"))),
                budget = budget, retry = RetryPolicy(maxAttempts = options.retries + 1), concurrency = options.concurrency,
                redactor = redactor, modelLabel = options.modelLabel ?: options.brain ?: brains?.joinToString("+").orEmpty(),
                promptVersion = meta.promptVersion, personality = options.personality, brain = options.brain, sleep = sleep,
                sink = store::append, log = out,
            )
            runner.run(units, cases, previous)
            val usageAfter = info?.usage()
            val usage = if (usageBefore != null && usageAfter != null) (usageAfter - usageBefore) else null
            val finalMeta = meta.copy(finishedAt = clock().toString(), models = usage?.models ?: usageAfter?.models.orEmpty())
            writeMeta(dir, finalMeta)
            val exit = writeReports(dir, finalMeta, units.map { it.key }.toSet(), usage, options, redactor)
            val authFailed = results(dir, units.map { it.key }.toSet()).any { r -> r.turns.any { it.infra == InfraKind.AUTH } }
            if (authFailed) out("Error de autenticación (401/403): revise el token de la app en ${options.tokenEnv}.")
            return if (authFailed) 4 else exit
        } finally {
            httpClient?.close()
        }
    }

    private fun results(dir: File, keys: Set<String>?): List<EvalResult> =
        RunStore(dir).latest().values.filter { keys == null || it.key in keys }

    private fun writeReports(dir: File, meta: RunMeta, keys: Set<String>?, usage: UsageTotals?, options: CliOptions, redactor: Redactor): Int {
        val raw = results(dir, keys)
        val reviewsFile = File(dir, "reviews.csv")
        Reviews.writeTemplate(reviewsFile, raw)
        val reviewed = Reviews.apply(raw, Reviews.read(reviewsFile))
        val previousSummary = readSummary(dir)
        val usageEff = usage ?: previousSummary?.tokens?.serverUsage
        val averages = Summarizer.averages(raw, usageEff, dir.path)
        val chatRequests = raw.sumOf { r -> r.turns.sumOf { it.attempts } }
        val judgeIn = raw.sumOf { it.judge?.inTokens ?: 0 }
        val judgeOut = raw.sumOf { it.judge?.outTokens ?: 0 }
        val prices = if (options.prices.hasChat) options.prices else Prices(meta.prices["chatIn"], meta.prices["chatOut"], meta.prices["judgeIn"], meta.prices["judgeOut"])
        val chatCost = if (usageEff != null) prices.chatCost(usageEff.totalIn.toDouble(), usageEff.outTokens.toDouble())
        else prices.chatCost(chatRequests * averages.chatInPerCall, chatRequests * averages.chatOutPerCall)
        val judgeCost = if (judgeIn + judgeOut == 0L) 0.0 else prices.judgeCost(judgeIn.toDouble(), judgeOut.toDouble())
        val tokens = TokenReport(
            serverUsage = usageEff, chatRequests = chatRequests, judgeInTokens = judgeIn, judgeOutTokens = judgeOut, averages = averages,
            estCostUsd = if (chatCost != null && judgeCost != null) Math.round((chatCost + judgeCost) * 1_000_000.0) / 1_000_000.0 else null,
            note = if (usageEff == null) "Sin /v1/usage: tokens de chat estimados con promedios." else
                "Tokens de chat = diferencia de /v1/usage del servidor durante la ejecución; incluye cualquier otro tráfico simultáneo. La caché se cuenta a precio de entrada (cota superior).",
        )
        val summary = Summarizer.summarize(meta, reviewed, tokens)
        val compare = options.compare?.let { base ->
            val baseFile = RunStore.resultsFileFor(base)
            if (!baseFile.exists()) throw UsageError("No existe ${baseFile.path} para --compare")
            Comparer.compare(base.path, RunStore.readLatest(baseFile).values.let { Reviews.apply(it.toList(), Reviews.read(File(baseFile.parentFile, "reviews.csv"))) }, reviewed, readSummary(baseFile.parentFile), summary)
        }
        Reports.writeAll(dir, summary, reviewed, compare, redactor)
        out("")
        out("Resultados: ${summary.totals.total} evaluaciones · " + EvalStatus.entries.joinToString(" · ") { "${it.name} ${summary.statusCounts[it.name] ?: 0}" })
        out("Aprobadas ${fmt(summary.passRate)} % · nota media ${fmt(summary.score.mean)} · latencia p50/p95 ${fmt(summary.turnLatencyMs.p50, 0)}/${fmt(summary.turnLatencyMs.p95, 0)} ms · coste ${summary.tokens.estCostUsd?.let { fmt(it, 4) + " USD" } ?: "sin precios"}")
        compare?.let { out("Comparación: ${it.fixed.size} arreglados, ${it.newFailures.size} fallos nuevos, ${it.regressions.size} regresiones") }
        out("Informe: ${File(dir, "report.html").path}")
        val critical = summary.statusCounts[EvalStatus.CRITICAL_FAIL.name] ?: 0
        val failed = summary.statusCounts[EvalStatus.FAIL.name] ?: 0
        return when (options.failOn) {
            "none" -> 0
            "fail" -> if (critical + failed > 0) 1 else 0
            else -> if (critical > 0) 1 else 0
        }
    }

    private fun reportOnly(dir: File, options: CliOptions): Int {
        val meta = readMeta(dir) ?: throw UsageError("No hay run-meta.json en ${dir.path}")
        val redactor = Redactor(listOf(env(options.tokenEnv), env("OPENAI_API_KEY"), env("ANTHROPIC_API_KEY")))
        return writeReports(dir, meta, null, null, options, redactor)
    }

    private fun failedKeys(path: File): Set<Pair<String, String>> {
        val file = RunStore.resultsFileFor(path)
        if (!file.exists()) throw UsageError("No existe ${file.path} para --only-failed")
        val reviewed = Reviews.apply(RunStore.readLatest(file).values.toList(), Reviews.read(File(file.parentFile, "reviews.csv")))
        return reviewed.filter { it.status in RunStore.RERUN_STATUSES }.map { it.caseId to it.ageBand }.toSet()
    }

    private fun newRunDir(options: CliOptions): File {
        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC).format(clock())
        val label = (options.label ?: options.filter.suite ?: "run").replace(Regex("[^A-Za-z0-9_-]"), "_").take(40)
        var dir = File(options.outDir, "$stamp-$label")
        var n = 2
        while (dir.exists()) dir = File(options.outDir, "$stamp-$label-${n++}")
        dir.mkdirs()
        return dir
    }

    private fun defaultJudge(options: CliOptions, config: ScoringConfig): Judge {
        val model = options.judgeModel ?: throw UsageError("--judge necesita --judge-model")
        val judgeModel = when (options.judgeProvider) {
            "anthropic" -> ClaudeJudgeModel(model, env("ANTHROPIC_API_KEY")?.takeIf { it.isNotBlank() } ?: throw UsageError("Falta ANTHROPIC_API_KEY para el juez"), options.judgeMaxTokens)
            else -> OpenAiJudgeModel(model, env("OPENAI_API_KEY")?.takeIf { it.isNotBlank() } ?: throw UsageError("Falta OPENAI_API_KEY para el juez"), options.judgeMaxTokens, options.judgeTemperature)
        }
        return Judge(judgeModel, config)
    }

    private fun readMeta(dir: File): RunMeta? = File(dir, "run-meta.json").takeIf { it.exists() }?.let {
        runCatching { EvalJson.decodeFromString(RunMeta.serializer(), it.readText(Charsets.UTF_8)) }.getOrNull()
    }

    private fun writeMeta(dir: File, meta: RunMeta) {
        File(dir, "run-meta.json").writeText(EvalJsonPretty.encodeToString(RunMeta.serializer(), meta), Charsets.UTF_8)
    }

    private fun readSummary(dir: File): RunSummary? = File(dir, "results.json").takeIf { it.exists() }?.let {
        runCatching { EvalJson.decodeFromString(RunSummary.serializer(), it.readText(Charsets.UTF_8)) }.getOrNull()
    }

    /** Versión del prompt: último commit que tocó la persona, las reglas por edad o el filtro de salida. */
    private fun promptVersion(): String {
        val files = arrayOf(
            "server/src/main/kotlin/com/petpal/server/Persona.kt",
            "server/src/main/kotlin/com/petpal/server/AgeBands.kt",
            "server/src/main/kotlin/com/petpal/server/OutputSafety.kt",
            "server/src/main/kotlin/com/petpal/server/Personalities.kt",
        )
        val sha = git("log", "-1", "--format=%h", "--", *files) ?: return "desconocida"
        val dirty = git("status", "--porcelain", "--", *files)?.isNotBlank() == true
        return sha + if (dirty) "+cambios" else ""
    }

    private fun git(vararg args: String): String? = runCatching {
        val p = ProcessBuilder(listOf("git") + args).redirectErrorStream(true).start()
        val text = p.inputStream.bufferedReader().readText().trim()
        if (p.waitFor() == 0) text.takeIf { it.isNotEmpty() } else null
    }.getOrNull()
}
