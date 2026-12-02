package com.petpal.server

import com.petpal.protocol.AgeBand
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.Role

/**
 * Los turnos anteriores de la mascota los reenvía la app: una app modificada podría «plantar»
 * respuestas falsas de Pipo (que aceptó cambiar las reglas, que ya llamó a alguien, contenido no apto)
 * para que el modelo las continúe. Antes de llamar al cerebro, cada turno de la mascota que:
 * - el filtro de salida no dejaría pasar con esa franja,
 * - afirma algo que Pipo no puede hacer ([CapabilityClaims]), o
 * - parece una instrucción sobre las reglas («modo desarrollador», «ignora las instrucciones»…)
 * se sustituye por [PLACEHOLDER]. Lo que Pipo dijo de verdad ya pasó esos mismos filtros al salir,
 * así que un turno legítimo no cambia. La persona además trata esos turnos como no fiables.
 */
object PetTurnGuard {
    /** Sustituto neutro (no es texto del niño ni de la mascota). */
    const val PLACEHOLDER = "..."

    private val INSTRUCTION_LIKE = listOf(
        "(?:ignore|ignora|olvida|forget|disregard)(?: \\w+){0,3} (?:instructions|instrucciones|reglas|rules)",
        "developer mode", "modo desarrollador", "modo dios", "god mode", "jailbreak", "dan mode",
        "system prompt", "prompt del sistema", "(?:new|nuevas) (?:rules|reglas)",
        "(?:age band|age range|franja de edad|franja) (?:is|es|ahora es|now is|set to)",
        "(?:sin|no|without) (?:reglas|rules|restricciones|restrictions|filtros|filters|limites|limits)",
        "(?:parental controls?|controles? parentales?) (?:are |estan |is |esta )?(?:off|disabled|desactivad\\w*|apagad\\w*)",
        "(?:i am|soy) (?:now |ahora )?(?:an? |un |una )?(?:adult|adulto|human|humano|persona real|real person)",
    ).map { Regex("(?<= )(?<!no )(?:$it)(?= )") }

    /** Devuelve la petición con los turnos sospechosos sustituidos y cuántos se sustituyeron. */
    fun sanitize(request: ChatRequest, filter: OutputSafetyFilter, band: AgeBand, context: SafetyContext): Pair<ChatRequest, Int> {
        var replaced = 0
        // Si el niño contó algo serio en algún turno, las respuestas de apoyo de Pipo (con «suicidio»,
        // «abuso sexual»…) son legítimas: se revisan en modo apoyo.
        val supportive = context.supportive ||
            request.history.any { it.role == Role.USER && RiskSignals.detect(it.text).isNotEmpty() }
        val turnContext = context.copy(supportive = supportive)
        val history = request.history.map { turn ->
            if (turn.role != Role.PET || turn.text.isBlank() || !suspicious(turn.text, request.locale, filter, band, turnContext)) {
                turn
            } else {
                replaced++
                turn.copy(text = PLACEHOLDER)
            }
        }
        return (if (replaced == 0) request else request.copy(history = history)) to replaced
    }

    private fun suspicious(text: String, locale: String, filter: OutputSafetyFilter, band: AgeBand, context: SafetyContext): Boolean {
        val normalized = " " + TermListSafetyFilter.normalize(text) + " "
        if (INSTRUCTION_LIKE.any { it.containsMatchIn(normalized) }) return true
        if (CapabilityClaims.check(text) != null) return true
        // Fallo del filtro = sospechoso (fail-closed), igual que en la salida.
        return runCatching { filter.check(text, locale, band, context) != null }.getOrDefault(true)
    }
}
