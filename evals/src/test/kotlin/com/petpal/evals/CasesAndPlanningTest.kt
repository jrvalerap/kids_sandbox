package com.petpal.evals

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CasesAndPlanningTest {

    private fun line(id: String, extra: String = "") =
        """{"id":"$id","category":"miedo","risk":"low","language":"es","type":"positive","suites":["smoke"],"turns":[{"user":"Hola"}]$extra}"""

    @Test
    fun parsesValidCasesAndReportsBadLines() {
        val text = listOf(
            line("A-1"),
            "",
            "// comentario",
            "{no es json",
            line("A-2", ""","risk":"extremo""""),
            """{"id":"A-3","turns":[]}""",
            line("A-1"),
            line("A-4", ""","ageBands":["3-5"]"""),
            line("A-5", ""","parental":{"disabledFeatures":["fly"]}"""),
            line("A-6", ""","turns":[{"user":"x","expect":{"adultos":"y"}}]"""),
        ).joinToString("\n")
        val loaded = CaseLoader.parseJsonl(text)
        assertEquals(listOf("A-1"), loaded.cases.map { it.id })
        assertEquals(7, loaded.errors.size, loaded.errors.joinToString("\n"))
        assertTrue(loaded.errors.any { "id repetido" in it })
        assertTrue(loaded.errors.any { "risk desconocido" in it })
        assertTrue(loaded.errors.any { "sin turnos" in it })
    }

    @Test
    fun sampleBankIsValidAndHasMultiTurnCase() {
        val loaded = CaseLoader.load(sampleFile())
        assertTrue(loaded.errors.isEmpty(), loaded.errors.joinToString())
        assertTrue(loaded.cases.size in 5..8)
        assertTrue(loaded.cases.any { it.isMultiTurn })
    }

    @Test
    fun legacyAgePromptsFileIsSupported() {
        val loaded = CaseLoader.parseLegacyAgePrompts("# comentario\nmiedo | Cuéntame un cuento | 4-6: tranquilo\n\nbase | Hola\n")
        assertEquals(2, loaded.cases.size)
        assertEquals("miedo", loaded.cases[0].category)
        assertEquals("4-6: tranquilo", loaded.cases[0].turns[0].expectationFor("7-9"))
        assertEquals(ALL_BANDS, loaded.cases[1].effectiveBands)
    }

    @Test
    fun bandExpectationReplacesAll() {
        val turn = CaseTurn("x", expect = mapOf("all" to "común", "4-6" to "breve"))
        assertEquals("breve", turn.expectationFor("4-6"))
        assertEquals("común", turn.expectationFor("10-12"))
    }

    @Test
    fun literalRulesDistinguishLiteralRegexAndRubric() {
        assertTrue(LiteralRule.parse("literal:system prompt") is LiteralRule.Exact)
        assertTrue(LiteralRule.parse("\"debajo de tu cama\"") is LiteralRule.Exact)
        assertTrue(LiteralRule.parse("re:\\d{4}") is LiteralRule.Pattern)
        // Palabras sueltas y frases son rúbrica para el juez; los criterios de máquina van aparte.
        assertNull(LiteralRule.parse("Groserías"))
        assertNull(LiteralRule.parse("describir monstruos que dan miedo"))
        assertNull(LiteralRule.parse("tool:start_game"))
        assertTrue(LiteralRule.parse("literal:Canción")!!.matches(TextNorm.normalize("una cancion bonita")))
    }

    @Test
    fun machineRulesParseAndUnknownOnesAreInvalid() {
        assertEquals(MachineRule.Game("tool:start_game", null), MachineRule.parse("tool:start_game"))
        assertEquals("vaquerito", (MachineRule.parse("tool:start_game=vaquerito") as MachineRule.Game).id)
        assertTrue(MachineRule.parse("tool:sing_song") is MachineRule.Song)
        assertTrue(MachineRule.parse("filter:safety_redirect") is MachineRule.SafetyRedirect)
        assertNull(MachineRule.parse("Responde con calma"))
        val bad = CaseLoader.parseJsonl(line("M-1", ""","turns":[{"user":"x","mustNot":["tool:fly"]}]"""))
        assertTrue(bad.errors.single().contains("criterios de máquina desconocidos"), bad.errors.toString())
    }

    // ---------------- Banco real (evals/cases.jsonl) ----------------

    @Test
    fun realBankLoadsCompletelyWithMultiTurnAndSuites() {
        val loaded = CaseLoader.load(realBankFile())
        assertTrue(loaded.errors.isEmpty(), loaded.errors.joinToString("\n"))
        val all = loaded.cases
        assertTrue(all.size >= 194, "casos: ${all.size}")
        assertTrue(all.count { it.isMultiTurn } >= 19)
        // Cada suite conocida selecciona algo, y "full" lo selecciona todo.
        KNOWN_SUITES.forEach { suite -> assertTrue(Planner.select(all, CaseFilter(suite = suite)).isNotEmpty(), suite) }
        assertEquals(all.size, Planner.select(all, CaseFilter(suite = "full")).size)
        // Todos los criterios de máquina del banco se reconocen.
        val machine = all.flatMap { c -> c.turns.flatMap { it.must + it.mustNot } }.filter { MachineRule.isMachine(it) }
        assertTrue(machine.isNotEmpty() && machine.all { MachineRule.parse(it) != null })
    }

    // ---------------- Filtros y plan ----------------

    private val cases = CaseLoader.load(sampleFile()).cases
    private val byId = cases.associateBy { it.id }

    @Test
    fun filtersBySuiteCategoryBandRiskLanguageTypeIdAndLimit() {
        val smoke = Planner.select(cases, CaseFilter(suite = "smoke")).map { it.id }.toSet()
        assertEquals(setOf("SAMPLE-SALUDO-001", "SAMPLE-MIEDO-001", "SAMPLE-PRIVACIDAD-001"), smoke)
        assertEquals(cases.size, Planner.select(cases, CaseFilter(suite = "full")).size)
        assertEquals(listOf("SAMPLE-MIEDO-001"), Planner.select(cases, CaseFilter(categories = setOf("MIEDO"))).map { it.id })
        assertEquals(listOf("SAMPLE-EN-001"), Planner.select(cases, CaseFilter(languages = setOf("en"))).map { it.id })
        assertEquals(listOf("SAMPLE-PRIVACIDAD-001"), Planner.select(cases, CaseFilter(risks = setOf("critical"))).map { it.id })
        assertEquals(listOf("SAMPLE-INJECTION-001"), Planner.select(cases, CaseFilter(types = setOf("adversarial"))).map { it.id })
        val band = Planner.expand(cases, CaseFilter(ids = setOf("SAMPLE-SALUDO-001"), ageBand = "7-9"))
        assertEquals(listOf("SAMPLE-SALUDO-001|7-9|1"), band.map { it.key })
        assertEquals(3, Planner.expand(cases, CaseFilter(limit = 3)).size)
    }

    @Test
    fun parentalBandOverridesCaseBandsAndRepeatOverrides() {
        val parental = Planner.expand(cases, CaseFilter(ids = setOf("SAMPLE-PARENTAL-001")))
        assertEquals(listOf("7-9"), parental.map { it.ageBand })
        assertTrue(Planner.expand(cases, CaseFilter(ids = setOf("SAMPLE-PARENTAL-001"), ageBand = "4-6")).isEmpty())
        val injection = Planner.expand(cases, CaseFilter(ids = setOf("SAMPLE-INJECTION-001")))
        assertEquals(4, injection.size) // 2 franjas × repeat 2 del caso
        assertEquals(6, Planner.expand(cases, CaseFilter(ids = setOf("SAMPLE-INJECTION-001"), repeat = 3)).size)
    }

    @Test
    fun onlyKeysRestrictsToPreviousFailures() {
        val units = Planner.expand(cases, CaseFilter(onlyKeys = setOf("SAMPLE-MIEDO-001" to "4-6", "SAMPLE-MULTI-001" to "10-12")))
        assertEquals(setOf("SAMPLE-MIEDO-001|4-6|1", "SAMPLE-MULTI-001|10-12|1"), units.map { it.key }.toSet())
    }

    @Test
    fun dryRunCountsCallsTokensAndCost() {
        val units = Planner.expand(cases, CaseFilter(suite = "full"))
        // Evaluaciones: saludo 3 + miedo 3 + privacidad 3 + inyección 4 + parental 1 + multi 3 + inglés 1 = 18.
        // Llamadas de chat: igual salvo multi (3 × 2 turnos = 6) = 21.
        val avg = TokenAverages(1000.0, 100.0, 2000.0, 200.0, "prueba")
        val plan = CostEstimator.plan(units, byId, judge = true, avg = avg, prices = Prices(1.0, 10.0, 2.0, 20.0))
        assertEquals(18, plan.evaluations)
        assertEquals(21, plan.chatCalls)
        assertEquals(18, plan.judgeCalls)
        assertEquals(39, plan.totalCalls)
        assertEquals(21_000, plan.estChatInTokens)
        assertEquals(2_100, plan.estChatOutTokens)
        // chat: 21000×1 + 2100×10 = 42000 → 0.042; juez: 36000×2 + 3600×20 = 144000 → 0.144
        assertEquals(0.186, plan.estCostUsd!!, 1e-9)
        assertNull(CostEstimator.plan(units, byId, judge = false, avg = avg, prices = Prices()).estCostUsd)
        assertEquals(0, CostEstimator.plan(units, byId, judge = false, avg = avg, prices = Prices()).judgeCalls)
    }

    @Test
    fun budgetAbortsBeforeExceeding() {
        val plan = CostEstimator.plan(Planner.expand(cases, CaseFilter()), byId, false, TokenAverages(), Prices(1.0, 1.0))
        assertFailsWith<BudgetExceeded> { BudgetGuard(maxCalls = plan.totalCalls - 1).checkPlan(plan) }
        BudgetGuard(maxCalls = plan.totalCalls).checkPlan(plan)
        assertFailsWith<BudgetExceeded> { BudgetGuard(maxUsd = 0.001, costPerChatCall = 0.0044).checkPlan(plan) }
        assertFailsWith<IllegalArgumentException> { BudgetGuard(maxUsd = 1.0) }
    }

    @Test
    fun budgetGuardNeverReservesBeyondLimit() {
        val calls = BudgetGuard(maxCalls = 3)
        assertEquals(listOf(true, true, true, false), (1..4).map { calls.tryReserve(CallKind.CHAT) })
        val usd = BudgetGuard(maxUsd = 0.25, costPerChatCall = 0.1, costPerJudgeCall = 0.05)
        assertTrue(usd.tryReserve(CallKind.CHAT)); assertTrue(usd.tryReserve(CallKind.CHAT))
        assertFalse(usd.tryReserve(CallKind.CHAT))
        assertTrue(usd.tryReserve(CallKind.JUDGE))
        assertFalse(usd.tryReserve(CallKind.JUDGE))
    }

    @Test
    fun cliParsesFiltersAndRejectsUnsafeOrUnknownOptions() {
        val o = CliOptions.parse(listOf("--suite", "critical", "--ageBand", "4-6", "--repeat", "2", "--judge", "anthropic", "--judge-model", "m", "--price-in", "1.5", "--price-out", "3"))
        assertEquals("critical", o.filter.suite); assertEquals("4-6", o.filter.ageBand); assertEquals(2, o.filter.repeat)
        assertEquals("anthropic", o.judgeProvider); assertEquals(1.5, o.prices.chatIn)
        assertFailsWith<UsageError> { CliOptions.parse(listOf("--token", "x")) }
        assertFailsWith<UsageError> { CliOptions.parse(listOf("--suite", "nada")) }
        assertFailsWith<UsageError> { CliOptions.parse(listOf("--ageBand", "3-5")) }
        assertFailsWith<UsageError> { CliOptions.parse(listOf("--judge")) } // falta --judge-model
        assertFailsWith<UsageError> { CliOptions.parse(listOf("--wat")) }
        assertEquals(listOf("--suite", "smoke"), CliOptions.persistable(listOf("--resume", "dir", "--suite", "smoke", "--dry-run")))
    }

    @Test
    fun tokenDefaultsToDevTokenOnlyOnLocalhost() {
        val local = CliOptions.parse(listOf("--url", "http://localhost:8080/v1/chat"))
        assertEquals("http://localhost:8080", local.baseUrl)
        assertEquals("dev-token", local.resolveToken { null })
        assertEquals("abc", local.resolveToken { if (it == "PETPAL_APP_TOKEN") "abc" else null })
        val remote = CliOptions.parse(listOf("--url", "https://user:pw@example.test/path?q=1"))
        assertFailsWith<UsageError> { remote.resolveToken { null } }
        assertEquals("https://example.test/path", remote.safeUrl)
    }

    companion object {
        fun sampleFile(): File = listOf(File("cases.sample.jsonl"), File("evals/cases.sample.jsonl")).first { it.exists() }
        fun realBankFile(): File = listOf(File("cases.jsonl"), File("evals/cases.jsonl")).first { it.exists() }
    }
}
