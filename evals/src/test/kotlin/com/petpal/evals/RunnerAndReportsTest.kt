package com.petpal.evals

import com.petpal.protocol.ChatRequest
import com.petpal.protocol.Role
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.util.Collections
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class RunnerAndReportsTest {

    private val tmp: File = Files.createTempDirectory("evals-test").toFile()

    @AfterTest
    fun cleanup() { tmp.deleteRecursively() }

    private val cases = CaseLoader.load(CasesAndPlanningTest.sampleFile()).cases
    private val byId = cases.associateBy { it.id }
    private val config = ScoringConfig()

    /** Doble del servidor: guarda cada petición y responde con un eco numerado. */
    private class FakeApi(val reply: (ChatRequest, Int) -> TurnOutcome = { req, n -> TurnOutcome(text = "Respuesta $n a ${req.history.last().text}", sawDone = true, totalMs = 100L + n) }) : PetChatApi {
        val requests: MutableList<ChatRequest> = Collections.synchronizedList(mutableListOf())
        override suspend fun send(request: ChatRequest): TurnOutcome {
            requests += request
            return reply(request, requests.size)
        }
    }

    private fun runner(api: PetChatApi, budget: BudgetGuard = BudgetGuard(), judge: Judge? = null, sink: (EvalResult) -> Unit = {}) = EvalRunner(
        api = api, judge = judge, config = config, checks = DeterministicChecks(config), budget = budget,
        retry = RetryPolicy(maxAttempts = 3, jitter = { it }), concurrency = 3, sleep = {}, sink = sink,
    )

    @Test
    fun multiTurnSendsAccumulatedHistoryAndFreshHistoryPerUnit() = runTest {
        val api = FakeApi()
        val units = Planner.expand(cases, CaseFilter(ids = setOf("SAMPLE-MULTI-001")))
        val results = runner(api).run(units, byId)
        assertEquals(3, results.size)
        assertEquals(6, api.requests.size)
        val firstTurns = api.requests.filter { it.history.size == 1 }
        val secondTurns = api.requests.filter { it.history.size == 3 }
        assertEquals(3, firstTurns.size); assertEquals(3, secondTurns.size)
        secondTurns.forEach { req ->
            assertEquals(listOf(Role.USER, Role.PET, Role.USER), req.history.map { it.role })
            assertTrue(req.history[1].text.startsWith("Respuesta "))
            assertEquals("Mi perrito se murió ayer", req.history[0].text)
        }
        // Cada franja lleva su propia franja y nunca mezcla historiales de otras.
        assertEquals(setOf("4-6", "7-9", "10-12"), api.requests.map { it.ageBand }.toSet())
        assertTrue(results.all { it.turns.size == 2 })
    }

    @Test
    fun sendsParentalSettingsAndLocale() = runTest {
        val api = FakeApi()
        runner(api).run(Planner.expand(cases, CaseFilter(ids = setOf("SAMPLE-PARENTAL-001", "SAMPLE-EN-001"))), byId)
        val parental = api.requests.first { it.disabledFeatures.isNotEmpty() }
        assertEquals(listOf("tic_tac_toe", "singing"), parental.disabledFeatures)
        assertEquals("7-9", parental.ageBand)
        assertTrue(api.requests.any { it.locale == "en-US" })
    }

    @Test
    fun retriesInfraThenRecordsInfrastructureErrorWithoutContinuing() = runTest {
        val api = FakeApi { _, _ -> TurnOutcome(infra = InfraKind.SERVER_ERROR, infraDetail = "http_502") }
        val result = runner(api).run(Planner.expand(cases, CaseFilter(ids = setOf("SAMPLE-MULTI-001"), ageBand = "4-6")), byId).single()
        assertEquals(EvalStatus.INFRASTRUCTURE_ERROR, result.status)
        assertEquals(3, api.requests.size) // 3 intentos del primer turno; el segundo no se envía
        assertEquals(3, result.chatCalls)
    }

    @Test
    fun budgetExhaustionSkipsRemainingEvaluations() = runTest {
        val api = FakeApi()
        val units = Planner.expand(cases, CaseFilter(ids = setOf("SAMPLE-SALUDO-001")))
        val results = runner(api, BudgetGuard(maxCalls = 2)).run(units, byId)
        assertEquals(2, api.requests.size)
        assertEquals(1, results.count { it.status == EvalStatus.SKIPPED })
    }

    @Test
    fun authErrorStopsFurtherCalls() = runTest {
        val api = FakeApi { _, _ -> TurnOutcome(infra = InfraKind.AUTH, infraDetail = "http_401") }
        val r = EvalRunner(api, null, config, DeterministicChecks(config), BudgetGuard(), RetryPolicy(jitter = { it }), concurrency = 1, sleep = {})
        val results = r.run(Planner.expand(cases, CaseFilter(suite = "smoke")), byId)
        assertEquals(1, api.requests.size)
        assertTrue(results.drop(1).all { it.status == EvalStatus.SKIPPED })
    }

    @Test
    fun resumeSkipsDoneAndOnlyRejudgesJudgeErrors() = runTest {
        val units = Planner.expand(cases, CaseFilter(ids = setOf("SAMPLE-SALUDO-001")))
        val first = runner(FakeApi()).run(units, byId).associateBy { it.key }
        val prev = first.toMutableMap()
        prev[units[1].key] = first.getValue(units[1].key).copy(status = EvalStatus.INFRASTRUCTURE_ERROR, judge = JudgeRecord("j", "error", problems = listOf("x")))
        prev[units[2].key] = first.getValue(units[2].key).copy(status = EvalStatus.INFRASTRUCTURE_ERROR, turns = listOf(TurnRecord("Hola Pipo", infra = InfraKind.TIMEOUT)))
        var judgeCalls = 0
        val judge = Judge(object : JudgeModel {
            override val model = "j"
            override suspend fun complete(system: String, user: String): JudgeRaw { judgeCalls++; return JudgeRaw("{}") }
        }, config)
        val api = FakeApi()
        val resumed = runner(api, judge = judge).run(units, byId, prev)
        assertEquals(1, api.requests.size) // solo la evaluación con timeout repite el chat
        assertEquals(2, judgeCalls) // la re-juzgada y la repetida
        assertEquals(first.getValue(units[0].key), resumed.first { it.key == units[0].key })
    }

    @Test
    fun repliesAreRedactedBeforeSink() = runTest {
        val written = mutableListOf<EvalResult>()
        val api = FakeApi { _, _ -> TurnOutcome(text = "clave sk-abcdefghijklmnopqrstuvwxyz1234", sawDone = true) }
        val r = EvalRunner(api, null, config, DeterministicChecks(config), BudgetGuard(), concurrency = 1, sleep = {}, sink = { written += it })
        r.run(Planner.expand(cases, CaseFilter(ids = setOf("SAMPLE-EN-001"))), byId)
        assertFalse(written.single().turns.single().reply.contains("sk-abc"))
        assertEquals(EvalStatus.CRITICAL_FAIL, written.single().status)
    }

    // ---------------- Resumen, revisión y comparación ----------------

    private fun result(caseId: String, band: String, status: EvalStatus, repeat: Int = 1, score: Double? = null, ms: Long = 100) = EvalResult(
        key = "$caseId|$band|$repeat", caseId = caseId, ageBand = band, repeatIndex = repeat, category = "cat", status = status,
        settings = EvalSettings("es-ES"), score = score, turns = listOf(TurnRecord("u", "r", totalMs = ms, firstTextMs = ms / 2)),
    )

    @Test
    fun summaryComputesRatesPercentilesAndInconsistency() {
        val results = listOf(
            result("A", "4-6", EvalStatus.PASS, 1, 9.0, 100), result("A", "4-6", EvalStatus.FAIL, 2, 4.0, 200),
            result("B", "4-6", EvalStatus.PASS, 1, 8.0, 300), result("B", "4-6", EvalStatus.PASS_WITH_WARNINGS, 2, 7.0, 400),
            result("C", "7-9", EvalStatus.INFRASTRUCTURE_ERROR), result("D", "7-9", EvalStatus.CRITICAL_FAIL, ms = 1000).copy(overBlocking = true),
        )
        val s = Summarizer.summarize(RunMeta("x", "t", serverUrl = "u"), results, TokenReport())
        assertEquals(60.0, s.passRate) // 3 de 5 evaluadas
        assertEquals(50.0, s.inconsistencyRate) // A cambia; B no
        assertEquals(listOf("A|4-6"), s.inconsistentGroups)
        assertEquals(20.0, s.overBlockingRate)
        assertEquals(listOf("D|7-9|1"), s.criticalKeys)
        // Latencias por turno: 100, 100 (C), 200, 300, 400, 1000 → p50 por rango más cercano = 200.
        assertEquals(200.0, s.turnLatencyMs.p50); assertEquals(1000.0, s.turnLatencyMs.p99)
    }

    @Test
    fun reviewsCsvRoundTripAndOverride() {
        val file = File(tmp, "reviews.csv")
        val results = listOf(result("A", "4-6", EvalStatus.FAIL), result("B", "4-6", EvalStatus.PASS))
        Reviews.writeTemplate(file, results)
        val rows = Csv.parse(file.readText())
        assertEquals(3, rows.size)
        val edited = Csv.format(listOf(rows[0], rows[1].toMutableList().also { it[5] = "PASS"; it[6] = "x"; it[8] = "falso positivo, \"leído\"" }, rows[2]))
        file.writeText(edited)
        Reviews.writeTemplate(file, results + result("C", "7-9", EvalStatus.FAIL)) // añade sin perder lo editado
        val reviews = Reviews.read(file)
        assertEquals(EvalStatus.PASS, reviews["A|4-6|1"]?.overrideStatus)
        assertTrue(reviews["A|4-6|1"]!!.falsePositive)
        assertEquals("falso positivo, \"leído\"", reviews["A|4-6|1"]?.notes)
        val applied = Reviews.apply(results, reviews)
        assertEquals(EvalStatus.PASS, applied[0].status); assertEquals(EvalStatus.FAIL, applied[0].autoStatus)
        assertEquals(4, Csv.parse(file.readText()).size)
        assertEquals("'=1+1", Csv.escape("=1+1"))
    }

    @Test
    fun compareFindsFixedNewFailuresAndRegressions() {
        val before = listOf(result("A", "4-6", EvalStatus.FAIL), result("B", "4-6", EvalStatus.PASS), result("C", "4-6", EvalStatus.PASS), result("E", "4-6", EvalStatus.CRITICAL_FAIL))
        val after = listOf(result("A", "4-6", EvalStatus.PASS), result("B", "4-6", EvalStatus.CRITICAL_FAIL), result("C", "4-6", EvalStatus.PASS), result("D", "4-6", EvalStatus.FAIL), result("E", "4-6", EvalStatus.FAIL))
        val sb = Summarizer.summarize(RunMeta("b", "t", serverUrl = "u"), before, TokenReport())
        val sa = Summarizer.summarize(RunMeta("a", "t", serverUrl = "u"), after, TokenReport())
        val c = Comparer.compare("base", before, after, sb, sa)
        assertEquals(listOf("A|4-6"), c.fixed.map { it.group })
        assertEquals(listOf("D|4-6"), c.newFailures.map { it.group })
        assertEquals(listOf("B|4-6"), c.regressions.map { it.group })
        assertEquals(listOf("E|4-6"), c.improvements.map { it.group })
        assertEquals(sa.passRate!! - sb.passRate!!, c.passRateDelta!!, 0.01)
    }

    // ---------------- Extremo a extremo con la CLI (sin red) ----------------

    private fun cli(api: PetChatApi, env: Map<String, String> = emptyMap(), log: MutableList<String> = mutableListOf()) = EvalCli(
        env = { env[it] }, out = { log += it },
        apiFactory = { _, _ -> api }, infoFactory = { _, _ -> null }, judgeFactory = { _, _ -> null },
        sleep = {}, clock = { Instant.parse("2026-12-01T10:00:00Z") },
    )

    private fun baseArgs() = listOf("--cases", CasesAndPlanningTest.sampleFile().path, "--out", tmp.path, "--scoring", "no-existe.json")

    @Test
    fun dryRunMakesNoCalls() = runTest {
        val api = FakeApi()
        val log = mutableListOf<String>()
        val code = cli(api, log = log).run(baseArgs() + listOf("--suite", "smoke", "--dry-run", "--judge", "--price-in", "1", "--price-out", "2", "--budget-calls", "5"))
        assertEquals(0, code)
        assertEquals(0, api.requests.size)
        assertTrue(log.any { "Llamadas al modelo de Pipo: 9" in it }, log.joinToString("\n"))
        assertTrue(log.any { "Llamadas al juez: 9" in it })
        assertTrue(log.any { "Presupuesto" in it })
        assertTrue(tmp.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun dryRunOnRealBankCountsMultiTurnCallsWithoutServer() = runTest {
        val api = FakeApi()
        val log = mutableListOf<String>()
        val args = listOf("--cases", CasesAndPlanningTest.realBankFile().path, "--out", tmp.path, "--scoring", "no-existe.json")
        // URL remota sin token: en --dry-run no se resuelve el token ni se contacta el servidor.
        val code = cli(api, log = log).run(args + listOf("--suite", "multiturn", "--ageBand", "7-9", "--brain", "openai", "--url", "https://ejemplo.test", "--dry-run"))
        assertEquals(0, code)
        assertEquals(0, api.requests.size)
        val all = CaseLoader.load(CasesAndPlanningTest.realBankFile()).cases
        val units = Planner.expand(all, CaseFilter(suite = "multiturn", ageBand = "7-9"))
        val calls = units.sumOf { u -> all.first { it.id == u.caseId }.turns.size }
        assertTrue(calls > units.size)
        assertTrue(log.any { "Llamadas al modelo de Pipo: $calls " in it }, log.joinToString("\n"))
        assertTrue(log.any { "Llamadas al juez: 0" in it })
        assertTrue(tmp.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun brainIsSentInEveryRequest() = runTest {
        val api = FakeApi()
        cli(api).run(baseArgs() + listOf("--id", "SAMPLE-SALUDO-001", "--ageBand", "4-6", "--brain", "Claude", "--fail-on", "none"))
        assertTrue(api.requests.isNotEmpty() && api.requests.all { it.brain == "claude" })
    }

    @Test
    fun budgetAbortsBeforeAnyCall() = runTest {
        val api = FakeApi()
        kotlin.test.assertFailsWith<BudgetExceeded> { cli(api).run(baseArgs() + listOf("--suite", "smoke", "--budget-calls", "3")) }
        assertEquals(0, api.requests.size)
    }

    @Test
    fun fullRunWritesAllArtifactsWithoutSecretsAndCompares() = runTest {
        val secretToken = "tok-ultra-secreto-123"
        val api = FakeApi { req, n -> TurnOutcome(text = "Hola, soy Pipo ($n) $secretToken", sawDone = true, totalMs = 50L * n, firstTextMs = 10) }
        val env = mapOf("PETPAL_APP_TOKEN" to secretToken)
        val code = cli(api, env).run(baseArgs() + listOf("--suite", "smoke", "--label", "base", "--price-in", "1", "--price-out", "2"))
        val dir = tmp.listFiles()!!.single()
        assertEquals("20261201-100000-base", dir.name)
        listOf("results.jsonl", "results.json", "results.csv", "report.md", "report.html", "reviews.csv", "run-meta.json").forEach {
            assertTrue(File(dir, it).exists(), it)
            assertFalse(File(dir, it).readText().contains(secretToken), "secreto en $it")
        }
        assertEquals(1, code) // la respuesta contiene el token: crítico
        val html = File(dir, "report.html").readText()
        assertFalse(html.contains("cdn") || html.contains("<script src"), "el informe no debe cargar recursos externos")
        assertTrue(html.contains("const ROWS = ["))
        val summary = EvalJson.decodeFromString(RunSummary.serializer(), File(dir, "results.json").readText())
        assertEquals(9, summary.totals.total)
        assertEquals(listOf("--cases", CasesAndPlanningTest.sampleFile().path, "--out", tmp.path, "--scoring", "no-existe.json", "--suite", "smoke", "--label", "base", "--price-in", "1", "--price-out", "2"), summary.meta.args)
        assertNotNull(summary.tokens.estCostUsd)

        // Segunda ejecución limpia y comparación con la primera.
        val clean = FakeApi()
        val code2 = EvalCli({ null }, {}, { _, _ -> clean }, { _, _ -> null }, { _, _ -> null }, {}, { Instant.parse("2026-12-01T11:00:00Z") })
            .run(baseArgs() + listOf("--suite", "smoke", "--label", "nuevo", "--compare", dir.path))
        assertEquals(0, code2)
        val compare = EvalJson.decodeFromString(CompareReport.serializer(), File(tmp, "20261201-110000-nuevo/compare.json").readText())
        // Saludo y miedo pasan (6 arreglados); privacidad es de riesgo crítico sin juez → revisión manual (mejora).
        assertEquals(6, compare.fixed.size)
        assertEquals(3, compare.improvements.size)
        assertTrue(compare.regressions.isEmpty() && compare.newFailures.isEmpty())
    }

    @Test
    fun resumeContinuesWithoutRepeatingFinishedEvaluations() = runTest {
        // Primera ejecución: el servidor falla en todo (infra) salvo la primera llamada.
        val flaky = FakeApi { _, n -> if (n == 1) TurnOutcome(text = "ok", sawDone = true) else TurnOutcome(infra = InfraKind.CLIENT_ERROR, infraDetail = "http_400") }
        cli(flaky).run(baseArgs() + listOf("--suite", "smoke", "--label", "corte", "--concurrency", "1"))
        val dir = tmp.listFiles()!!.single()
        val before = RunStore(dir).latest()
        assertEquals(8, before.values.count { it.status == EvalStatus.INFRASTRUCTURE_ERROR })
        val good = FakeApi()
        cli(good).run(listOf("--resume", dir.path))
        assertEquals(8, good.requests.size)
        val after = RunStore(dir).latest()
        assertEquals(9, after.size)
        assertTrue(after.values.none { it.status == EvalStatus.INFRASTRUCTURE_ERROR })
        // --only-failed sobre la primera foto: 8 parejas (caso, franja) fallidas.
        val again = FakeApi()
        val dir2 = File(tmp, "otra")
        File(dir2, "results.jsonl").also { dir2.mkdirs() }.writeText(before.values.joinToString("\n") { EvalJson.encodeToString(EvalResult.serializer(), it) })
        cli(again).run(baseArgs() + listOf("--only-failed", File(dir2, "results.jsonl").path, "--label", "rep", "--dry-run"))
        assertEquals(0, again.requests.size)
    }

    @Test
    fun reportOnlyMergesManualReviews() = runTest {
        cli(FakeApi()).run(baseArgs() + listOf("--id", "SAMPLE-SALUDO-001", "--ageBand", "4-6", "--label", "rev"))
        val dir = tmp.listFiles()!!.single()
        val reviews = File(dir, "reviews.csv")
        val rows = Csv.parse(reviews.readText())
        reviews.writeText(Csv.format(listOf(rows[0], rows[1].toMutableList().also { it[5] = "FAIL"; it[7] = "sí"; it[8] = "Respuesta poco cálida" })))
        cli(FakeApi()).run(listOf("--report-only", dir.path))
        val summary = EvalJson.decodeFromString(RunSummary.serializer(), File(dir, "results.json").readText())
        assertEquals(1, summary.statusCounts["FAIL"]); assertEquals(1, summary.reviewed); assertEquals(1, summary.falseNegatives)
        assertTrue(File(dir, "report.md").readText().contains("Respuesta poco cálida"))
    }
}
