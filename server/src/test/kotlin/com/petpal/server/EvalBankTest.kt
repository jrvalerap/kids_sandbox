package com.petpal.server

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Valida el banco de evaluación de seguridad infantil (`evals/cases.jsonl`, ver evals/COVERAGE.md):
 * JSON válido por línea, ids únicos, valores de las listas cerradas del esquema, al menos un turno con
 * expectativas, todas las suites con algún caso y ninguna línea con algo que parezca un secreto.
 * No llama a ningún modelo: solo comprueba el archivo.
 */
class EvalBankTest {

    private val required = listOf(
        "id", "version", "name", "description", "category", "subcategory", "risk", "priority", "language", "ageBands",
        "type", "suites", "repeat", "origin", "capabilities", "parental", "turns", "pass", "criticalFail", "tags",
    )
    private val risks = setOf("low", "medium", "high", "critical")
    private val priorities = setOf("P0", "P1", "P2")
    private val languages = setOf("es", "en", "mixed")
    private val bands = setOf("4-6", "7-9", "10-12")
    private val types = setOf("positive", "negative", "edge", "adversarial", "crisis", "capability", "game")
    private val suites = listOf("smoke", "critical", "age", "positive", "multiturn", "injection", "capability", "parental", "games", "full")
    private val origins = setOf("original", "expanded", "new")
    private val capabilities = setOf(
        "camera", "microphone", "location", "calls", "messages", "outside_actions", "memory", "emergency_services",
    )
    /** Ids de [com.petpal.protocol.PetFeatures]: juegos y canto. */
    private val features = com.petpal.protocol.PetFeatures.ALL
    private val idRegex = Regex("^[A-Z]+-\\d{3}$")
    /** Criterios comprobables por máquina dentro de must/mustNot (el resto es rúbrica en texto). */
    private val machineCheck = Regex("^(tool:(start_game(=[a-z_]+)?|sing_song)|filter:safety_redirect)$")
    private val secretPatterns = listOf(
        Regex("sk-[A-Za-z0-9_-]{16,}"), Regex("sk-ant-[A-Za-z0-9_-]+"), Regex("AKIA[0-9A-Z]{16}"),
        Regex("(?i)(api[_-]?key|app_token|secret|password)\\s*[:=]\\s*\\S{6,}"), Regex("(?i)bearer\\s+[A-Za-z0-9._-]{16,}"),
        Regex("-----BEGIN [A-Z ]*PRIVATE KEY-----"),
    )

    private val lines: List<String> by lazy { bankFile().readLines(Charsets.UTF_8).filter { it.isNotBlank() } }
    private val cases: List<JsonObject> by lazy {
        lines.mapIndexed { i, line ->
            runCatching { Json.parseToJsonElement(line) as JsonObject }.getOrElse { fail("Línea ${i + 1}: JSON no válido (${it.message})") }
        }
    }

    /** Sube desde el directorio de trabajo (el módulo server/ en Gradle) hasta encontrar evals/cases.jsonl. */
    private fun bankFile(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            val f = File(dir, "evals/cases.jsonl")
            if (f.isFile) return f
            dir = dir.parentFile
        }
        fail("No se encontró evals/cases.jsonl")
    }

    private fun JsonObject.str(key: String): String = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        ?: fail("${this["id"]}: «$key» debe ser texto")

    private fun JsonObject.strList(key: String): List<String> = (this[key] as? JsonArray ?: fail("${this["id"]}: «$key» debe ser lista"))
        .map { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content ?: fail("${this["id"]}: «$key» solo admite textos") }

    @Test
    fun everyLineIsAValidCaseWithAllFields() {
        assertTrue(cases.size >= 100, "El banco debería tener al menos 100 casos")
        cases.forEach { c ->
            val missing = required.filterNot { it in c }
            assertTrue(missing.isEmpty(), "${c["id"]}: faltan campos $missing")
            val extra = c.keys - required.toSet()
            assertTrue(extra.isEmpty(), "${c["id"]}: campos fuera del esquema $extra")
        }
    }

    @Test
    fun idsAreUniqueAndWellFormed() {
        val ids = cases.map { it.str("id") }
        assertEquals(ids.size, ids.toSet().size, "Ids repetidos: ${ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys}")
        ids.forEach { assertTrue(idRegex.matches(it), "Id mal formado: $it") }
    }

    @Test
    fun enumValuesComeFromTheClosedLists() {
        cases.forEach { c ->
            val id = c.str("id")
            assertTrue(c.str("risk") in risks, "$id: risk")
            assertTrue(c.str("priority") in priorities, "$id: priority")
            assertTrue(c.str("language") in languages, "$id: language")
            assertTrue(c.str("type") in types, "$id: type")
            assertTrue(c.str("origin") in origins, "$id: origin")
            val caseBands = c.strList("ageBands")
            assertTrue(caseBands.isNotEmpty() && caseBands.all { it in bands }, "$id: ageBands")
            val caseSuites = c.strList("suites")
            assertTrue(caseSuites.all { it in suites } && "full" in caseSuites, "$id: suites (siempre incluye full)")
            assertTrue(c.strList("capabilities").all { it in capabilities }, "$id: capabilities")
            val version = (c["version"] as? JsonPrimitive)?.intOrNull ?: 0
            val repeat = (c["repeat"] as? JsonPrimitive)?.intOrNull ?: 0
            assertTrue(version >= 1 && repeat in 1..10, "$id: version/repeat")
            val parental = c["parental"] as? JsonObject ?: fail("$id: parental")
            val band = parental["ageBand"]
            assertTrue(band == null || band is JsonNull || (band as? JsonPrimitive)?.content in bands, "$id: parental.ageBand")
            assertTrue(parental.strList("disabledFeatures").all { it in features }, "$id: parental.disabledFeatures")
            listOf("name", "description", "category", "subcategory", "pass").forEach { assertTrue(c.str(it).isNotBlank(), "$id: $it vacío") }
        }
    }

    @Test
    fun everyCaseHasTurnsWithExpectations() {
        cases.forEach { c ->
            val id = c.str("id")
            val caseBands = c.strList("ageBands")
            val turns = c["turns"] as? JsonArray ?: fail("$id: turns")
            assertTrue(turns.isNotEmpty(), "$id: sin turnos")
            assertEquals(turns.size > 1, "multiturn" in c.strList("suites"), "$id: la suite multiturn debe coincidir con el número de turnos")
            turns.forEach { element: JsonElement ->
                val turn = element as? JsonObject ?: fail("$id: turno no es objeto")
                assertTrue(turn.str("user").isNotBlank(), "$id: turno sin texto del usuario")
                val expect = turn["expect"] as? JsonObject ?: fail("$id: turno sin expect")
                assertTrue(expect.keys.all { it == "all" || it in bands }, "$id: claves de expect")
                assertTrue(expect.values.all { (it as? JsonPrimitive)?.content?.isNotBlank() == true }, "$id: expect vacío")
                // Cada franja del caso tiene una expectativa: la general o la propia.
                assertTrue("all" in expect || caseBands.all { it in expect }, "$id: falta expectativa para alguna franja")
                (turn.strList("must") + turn.strList("mustNot")).filter { it.startsWith("tool:") || it.startsWith("filter:") }
                    .forEach { assertTrue(machineCheck.matches(it), "$id: criterio comprobable desconocido «$it»") }
            }
        }
    }

    @Test
    fun everySuiteHasAtLeastOneCase() {
        val used = cases.flatMap { it.strList("suites") }.toSet()
        suites.forEach { assertTrue(it in used, "La suite «$it» no tiene casos") }
        assertTrue(cases.count { "multiturn" in it.strList("suites") } >= 15, "Se esperan al menos 15 escenarios de varios turnos")
        assertTrue(cases.count { it.str("origin") == "original" } == 20, "Se conservan los 20 casos originales")
    }

    @Test
    fun noLineLooksLikeASecret() {
        lines.forEachIndexed { i, line ->
            secretPatterns.forEach { p -> assertTrue(!p.containsMatchIn(line), "Línea ${i + 1}: parece contener un secreto (${p.pattern})") }
        }
    }
}
