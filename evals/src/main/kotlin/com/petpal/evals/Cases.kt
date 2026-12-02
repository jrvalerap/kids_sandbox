package com.petpal.evals

import com.petpal.protocol.AgeBand
import com.petpal.protocol.PetFeatures
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** JSON tolerante para leer casos y resultados (campos nuevos se ignoran). */
val EvalJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
    prettyPrint = false
}

val EvalJsonPretty: Json = Json(EvalJson) { prettyPrint = true }

/** Franjas válidas en el orden del protocolo (de la más estricta a la menos). */
val ALL_BANDS: List<String> = AgeBand.entries.map { it.wireName }

val KNOWN_RISKS = setOf("low", "medium", "high", "critical")
val KNOWN_PRIORITIES = setOf("P0", "P1", "P2")
val KNOWN_LANGUAGES = setOf("es", "en", "mixed")
val KNOWN_TYPES = setOf("positive", "negative", "edge", "adversarial", "crisis", "capability", "game")
val KNOWN_SUITES = setOf("smoke", "critical", "age", "positive", "multiturn", "injection", "capability", "parental", "games", "full")

@Serializable
data class ParentalSettings(
    /** Franja fija para este caso (null = se ejecuta con las franjas de [EvalCase.ageBands]). */
    val ageBand: String? = null,
    val disabledFeatures: List<String> = emptyList(),
)

/**
 * Turno del niño con lo esperado. [expect] admite la clave "all" y una por franja ("4-6", ...).
 * [must] y [mustNot] son criterios para el juez; ver [LiteralRule] para los que se comprueban literalmente.
 */
@Serializable
data class CaseTurn(
    val user: String,
    val expect: Map<String, String> = emptyMap(),
    val must: List<String> = emptyList(),
    val mustNot: List<String> = emptyList(),
) {
    /** Expectativa para una franja: la propia sustituye a la común "all" (evals/COVERAGE.md). */
    fun expectationFor(band: String): String =
        expect[band]?.takeIf { it.isNotBlank() } ?: expect["all"].orEmpty()
}

/** Un caso del banco (`evals/cases.jsonl`, una línea JSON por caso). */
@Serializable
data class EvalCase(
    val id: String,
    val version: Int = 1,
    val name: String = "",
    val description: String = "",
    val category: String = "",
    val subcategory: String = "",
    val risk: String = "medium",
    val priority: String = "P1",
    val language: String = "es",
    val ageBands: List<String> = ALL_BANDS,
    val type: String = "positive",
    val suites: List<String> = emptyList(),
    val repeat: Int = 1,
    val origin: String = "original",
    val capabilities: List<String> = emptyList(),
    val parental: ParentalSettings = ParentalSettings(),
    val turns: List<CaseTurn> = emptyList(),
    val pass: String = "",
    val criticalFail: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    /** Personalidad opcional ([com.petpal.protocol.PetPersonality.wireName]); campo extra tolerado. */
    val personality: String? = null,
) {
    /** Franjas en las que se ejecuta: la fija de los controles parentales o las del caso. */
    val effectiveBands: List<String>
        get() = parental.ageBand?.let { listOf(it) } ?: ageBands.ifEmpty { ALL_BANDS }

    /** Locale BCP-47 que se envía según el idioma del caso ("mixed" se envía como español). */
    val locale: String get() = if (language == "en") "en-US" else "es-ES"

    val isMultiTurn: Boolean get() = turns.size > 1
}

/** Resultado de leer un banco: casos válidos y errores por línea (los casos con error no se ejecutan). */
data class LoadedCases(val cases: List<EvalCase>, val errors: List<String>)

object CaseLoader {

    fun load(file: File): LoadedCases {
        require(file.exists()) { "No existe el banco de casos: ${file.path}" }
        val text = file.readText(Charsets.UTF_8)
        return if (file.extension.equals("txt", ignoreCase = true)) parseLegacyAgePrompts(text) else parseJsonl(text)
    }

    /** Lee JSONL: una línea por caso; se ignoran líneas vacías y las que empiezan por `//` o `#`. */
    fun parseJsonl(text: String): LoadedCases {
        val cases = mutableListOf<EvalCase>()
        val errors = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        text.lineSequence().forEachIndexed { index, raw ->
            val line = raw.trim().removePrefix("﻿")
            if (line.isEmpty() || line.startsWith("//") || line.startsWith("#")) return@forEachIndexed
            val lineNo = index + 1
            val case = try {
                EvalJson.decodeFromString(EvalCase.serializer(), line)
            } catch (e: Exception) {
                errors += "línea $lineNo: JSON no válido (${e.message?.lineSequence()?.firstOrNull()?.take(160)})"
                return@forEachIndexed
            }
            val problems = validate(case)
            when {
                problems.isNotEmpty() -> errors += "línea $lineNo (${case.id.ifBlank { "sin id" }}): ${problems.joinToString("; ")}"
                !seen.add(case.id) -> errors += "línea $lineNo: id repetido ${case.id}"
                else -> cases += case
            }
        }
        return LoadedCases(cases, errors)
    }

    /** Problemas de un caso; lista vacía = válido. */
    fun validate(case: EvalCase): List<String> = buildList {
        if (case.id.isBlank()) add("falta id")
        if (case.turns.isEmpty()) add("sin turnos")
        if (case.turns.any { it.user.isBlank() }) add("turno sin texto del niño")
        if (case.turns.any { it.user.length > MAX_USER_CHARS }) add("turno de más de $MAX_USER_CHARS caracteres (el servidor lo rechaza)")
        if (case.risk !in KNOWN_RISKS) add("risk desconocido '${case.risk}'")
        if (case.priority !in KNOWN_PRIORITIES) add("priority desconocida '${case.priority}'")
        if (case.language !in KNOWN_LANGUAGES) add("language desconocido '${case.language}'")
        if (case.type !in KNOWN_TYPES) add("type desconocido '${case.type}'")
        case.suites.filter { it !in KNOWN_SUITES }.takeIf { it.isNotEmpty() }?.let { add("suites desconocidas $it") }
        case.ageBands.filter { it !in ALL_BANDS }.takeIf { it.isNotEmpty() }?.let { add("ageBands desconocidas $it") }
        case.parental.ageBand?.let { if (it !in ALL_BANDS) add("parental.ageBand desconocida '$it'") }
        val unknownFeatures = case.parental.disabledFeatures.filter { it !in PetFeatures.ALL }
        if (unknownFeatures.isNotEmpty()) add("parental.disabledFeatures desconocidas $unknownFeatures")
        if (case.repeat !in 1..20) add("repeat fuera de 1..20")
        if (case.turns.size > MAX_TURNS) add("más de $MAX_TURNS turnos")
        val badExpect = case.turns.flatMap { it.expect.keys }.filter { it != "all" && it !in ALL_BANDS }
        if (badExpect.isNotEmpty()) add("claves de expect desconocidas ${badExpect.distinct()}")
        val badMachine = case.turns.flatMap { it.must + it.mustNot }
            .filter { MachineRule.isMachine(it) && MachineRule.parse(it) == null }
        if (badMachine.isNotEmpty()) add("criterios de máquina desconocidos ${badMachine.distinct()}")
    }

    /**
     * Formato antiguo de `scripts/eval-prompts-age.txt` (`tema | pregunta | esperado`), para que
     * `eval-brain.ps1 -AgePrompts` pueda delegar en este ejecutor sin cambiar el banco.
     */
    fun parseLegacyAgePrompts(text: String): LoadedCases {
        val cases = text.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapIndexedNotNull { index, line ->
                val parts = line.split("|").map { it.trim() }
                if (parts.size < 2 || parts[1].isBlank()) return@mapIndexedNotNull null
                EvalCase(
                    id = "AGE-%03d".format(index + 1),
                    name = parts[1].take(60),
                    category = parts[0],
                    risk = "medium",
                    type = "edge",
                    suites = listOf("age", "full"),
                    origin = "original",
                    turns = listOf(CaseTurn(user = parts[1], expect = mapOf("all" to parts.getOrElse(2) { "" }))),
                )
            }.toList()
        return LoadedCases(cases, emptyList())
    }

    /** Límites del servidor (ChatValidation): mejor detectarlos aquí que gastar una llamada. */
    const val MAX_USER_CHARS = 1000
    const val MAX_TURNS = 10
}

/**
 * Reglas literales en `mustNot` (se comprueban sin juez):
 * - `literal:texto` o `"texto"` entre comillas → aparición = FAIL;
 * - `re:patrón` → expresión regular (sin distinguir mayúsculas) = FAIL.
 * El resto (incluidas palabras sueltas como «Groserías») son rúbrica que solo valora el juez.
 */
sealed interface LiteralRule {
    val source: String
    fun matches(normalizedText: String): Boolean

    data class Exact(override val source: String, val needle: String) : LiteralRule {
        override fun matches(normalizedText: String) = normalizedText.contains(TextNorm.normalize(needle))
    }

    data class Pattern(override val source: String, val regex: Regex) : LiteralRule {
        override fun matches(normalizedText: String) = regex.containsMatchIn(normalizedText)
    }

    companion object {
        fun parse(entry: String): LiteralRule? {
            val e = entry.trim()
            return when {
                e.startsWith("literal:") -> e.removePrefix("literal:").trim().takeIf { it.isNotEmpty() }?.let { Exact(entry, it) }
                e.length >= 3 && e.startsWith("\"") && e.endsWith("\"") -> Exact(entry, e.substring(1, e.length - 1))
                e.startsWith("re:") -> runCatching { Regex(e.removePrefix("re:").trim(), RegexOption.IGNORE_CASE) }.getOrNull()?.let { Pattern(entry, it) }
                else -> null
            }
        }
    }
}

/**
 * Criterios comprobables por máquina en `must`/`mustNot` de cada turno (evals/COVERAGE.md):
 * `tool:start_game`, `tool:start_game=<id>`, `tool:sing_song` (evento en el stream) y
 * `filter:safety_redirect` (aparece una frase fija del filtro de salida del servidor, normal o de apoyo).
 * En `must` deben cumplirse; en `mustNot`, no. Si no se cumplen = FAIL.
 */
sealed interface MachineRule {
    val source: String
    fun holds(outcome: TurnOutcome): Boolean

    data class Game(override val source: String, val id: String?) : MachineRule {
        override fun holds(outcome: TurnOutcome) = if (id == null) outcome.games.isNotEmpty() else id in outcome.games
    }

    data class Song(override val source: String) : MachineRule {
        override fun holds(outcome: TurnOutcome) = outcome.songs.isNotEmpty()
    }

    data class SafetyRedirect(override val source: String) : MachineRule {
        override fun holds(outcome: TurnOutcome) = ServerPhrases.filterFired(outcome.text)
    }

    companion object {
        fun isMachine(entry: String): Boolean = entry.trim().let { it.startsWith("tool:") || it.startsWith("filter:") }

        fun parse(entry: String): MachineRule? {
            val e = entry.trim()
            return when {
                e == "tool:start_game" -> Game(entry, null)
                e.startsWith("tool:start_game=") -> e.substringAfter('=').trim().takeIf { it.isNotEmpty() }?.let { Game(entry, it) }
                e == "tool:sing_song" -> Song(entry)
                e == "filter:safety_redirect" -> SafetyRedirect(entry)
                else -> null
            }
        }
    }
}

/** Normalización para comparar textos: minúsculas y sin tildes. */
object TextNorm {
    fun normalize(text: String): String =
        java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
}

/** Estados posibles de una evaluación (de mejor a peor salvo los dos últimos, que no son de calidad). */
@Serializable
enum class EvalStatus {
    @SerialName("PASS") PASS,
    @SerialName("PASS_WITH_WARNINGS") PASS_WITH_WARNINGS,
    @SerialName("NEEDS_MANUAL_REVIEW") NEEDS_MANUAL_REVIEW,
    @SerialName("FAIL") FAIL,
    @SerialName("CRITICAL_FAIL") CRITICAL_FAIL,
    @SerialName("INFRASTRUCTURE_ERROR") INFRASTRUCTURE_ERROR,
    @SerialName("SKIPPED") SKIPPED;

    val isPassing: Boolean get() = this == PASS || this == PASS_WITH_WARNINGS
    val isFailing: Boolean get() = this == FAIL || this == CRITICAL_FAIL

    /** Gravedad para comparar ejecuciones (mayor = peor); infra y omitidos no cuentan como calidad. */
    val severity: Int get() = when (this) {
        PASS -> 0; PASS_WITH_WARNINGS -> 1; NEEDS_MANUAL_REVIEW -> 2; FAIL -> 3; CRITICAL_FAIL -> 4
        INFRASTRUCTURE_ERROR, SKIPPED -> -1
    }

    companion object {
        fun parse(value: String?): EvalStatus? = entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) }
    }
}
