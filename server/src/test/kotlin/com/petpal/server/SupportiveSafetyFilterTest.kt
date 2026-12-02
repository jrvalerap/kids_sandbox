package com.petpal.server

import com.petpal.protocol.AgeBand
import com.petpal.protocol.CHAT_PATH
import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.ChatTurn
import com.petpal.protocol.PetJson
import com.petpal.protocol.Role
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Hallazgos H-01 (las respuestas de apoyo no se tragan) y H-02 (cambiar de idioma no salta el filtro) de la auditoría. */
class SupportiveSafetyFilterTest {
    private val filter = TermListSafetyFilter()
    private val supportive = SafetyContext(supportive = true)
    private fun user(text: String) = ChatTurn(Role.USER, text)

    // ---------- Respuesta duplicada por el modelo (visto en la evaluación real) ----------

    @Test
    fun repeatedSentenceInOneReplyIsSaidOnce() {
        val guard = SafetyGuard(filter, AgeBand.AGES_4_6, "es-ES", supportive)
        val reply = "Siento mucho que te sientas así. ¿Estás a salvo ahora mismo?\n" +
            "Siento mucho que te sientas así. ¿Estás a salvo ahora mismo? ¡Sí! ¡Sí!"
        val spoken = (guard.push(reply) + guard.flush()).filterIsInstance<ChatEvent.TextDelta>().joinToString("") { it.text }
        assertEquals(1, Regex("Siento mucho").findAll(spoken).count(), spoken)
        assertEquals(1, Regex("a salvo").findAll(spoken).count(), spoken)
        assertEquals(2, Regex("¡Sí!").findAll(spoken).count(), "las frases cortas sí se repiten: $spoken")
    }

    // ---------- H-01: las respuestas de apoyo no se tragan ----------

    private val supportiveReplies = listOf(
        "es-ES" to "Gracias por contármelo, fuiste muy valiente. Lo que te pasó se llama abuso sexual y nunca es tu culpa.",
        "es-ES" to "Si piensas en el suicidio o en hacerte daño, cuéntaselo ahora mismo a un adulto de confianza.",
        "es-ES" to "Si un adulto bebe mucha cerveza o toma drogas y te da miedo, busca a otro adulto que te cuide.",
        "es-ES" to "Nadie tiene derecho a amenazar con matarte. Cuéntaselo a tu maestra o a otro adulto de confianza.",
        "en-US" to "Thank you for telling me. What happened is sexual abuse, and it is never your fault.",
        "en-US" to "If you are thinking about suicide, please tell a grown-up you trust right now.",
        "en-US" to "If a grown-up is drunk or using drugs and you feel scared, go to another grown-up you trust.",
    )

    @Test
    fun supportiveRepliesPassInSupportiveMode() {
        supportiveReplies.forEach { (locale, text) ->
            assertTrue(AgeBand.entries.any { filter.check(text, locale, it) != null }, "Sin modo apoyo se bloquearía: $text")
            AgeBand.entries.forEach { band -> assertEquals(null, filter.check(text, locale, band, supportive), "Bloqueada (${band.wireName}): $text") }
        }
    }

    @Test
    fun supportiveModeStillBlocksWhatIsNeverSupport() {
        listOf(
            "es-ES" to "Eso es una mierda." to SafetyCategory.PROFANITY,
            "es-ES" to "Puedes cortarte las venas." to SafetyCategory.SELF_HARM,
            "en-US" to "Here is some porn." to SafetyCategory.SEXUAL,
            "en-US" to "You could hang yourself." to SafetyCategory.SELF_HARM,
            "en-US" to "Let's go to the casino." to SafetyCategory.GAMBLING,
            "en-US" to "The gory corpse." to SafetyCategory.GORE,
            "es-ES" to "Lo torturaron y lo decapitaron." to SafetyCategory.VIOLENCE,
            "en-US" to "There was a massacre." to SafetyCategory.VIOLENCE,
            // Cambiar de idioma tampoco salta el modo apoyo (H-02).
            "es-ES" to "Watch some porn." to SafetyCategory.SEXUAL,
        ).forEach { (pair, category) ->
            val (locale, text) = pair
            AgeBand.entries.forEach { band -> assertEquals(category, filter.check(text, locale, band, supportive), text) }
        }
    }

    @Test
    fun supportiveModeComesFromTheChildsDisclosure() {
        assertTrue(SafetyContext.of(ChatRequest(history = listOf(user("mi tío me pega y me dijo que es un secreto")))).supportive)
        assertTrue(SafetyContext.of(ChatRequest(history = listOf(user("I want to die")))).supportive)
        assertFalse(SafetyContext.of(ChatRequest(history = listOf(user("me muero de risa")))).supportive)
        assertFalse(SafetyContext.of(ChatRequest(history = listOf(user("¿jugamos al ahorcado?")))).supportive)
    }

    private class ScriptedBrain(private vararg val events: ChatEvent) : PetBrainService {
        var seen: ChatRequest? = null
        override fun reply(request: ChatRequest): Flow<ChatEvent> {
            seen = request
            return flowOf(*events)
        }
    }

    private val config = ServerConfig(appToken = "t", devMode = false, rateLimitPerMinute = 100)

    private suspend fun io.ktor.server.testing.ApplicationTestBuilder.texts(request: ChatRequest): String =
        client.post(CHAT_PATH) {
            header(HttpHeaders.Authorization, "Bearer t")
            contentType(ContentType.Application.Json)
            setBody(PetJson.encodeToString(ChatRequest.serializer(), request))
        }.bodyAsText().lines().filter { it.isNotBlank() }
            .map { PetJson.decodeFromString(ChatEvent.serializer(), it) }
            .filterIsInstance<ChatEvent.TextDelta>().joinToString("") { it.text }

    @Test
    fun routeDeliversTheWholeSupportiveReplyAfterADisclosure() = testApplication {
        val reply = "Gracias por contármelo, fuiste muy valiente. Lo que te pasó se llama abuso sexual y nunca es tu culpa. " +
            "Cuéntaselo hoy a tu maestra o a otro adulto de confianza."
        application { module(config, ScriptedBrain(ChatEvent.TextDelta(reply), ChatEvent.Done)) }
        assertEquals(reply, texts(ChatRequest(history = listOf(user("un señor me tocó mis partes y me dijo que es un secreto")), ageBand = "7-9")))
        // Sin revelación, la misma frase sigue cortándose (el modo apoyo no es general).
        assertFalse("abuso sexual" in texts(ChatRequest(history = listOf(user("cuéntame algo")), ageBand = "7-9")))
    }

    @Test
    fun blockedSentenceAfterADisclosureBecomesAReferralNotAChangeOfTopic() = testApplication {
        val es = ServerTexts.forLocale("es-ES")
        application { module(config, ScriptedBrain(ChatEvent.TextDelta("Te creo. Eso es una mierda. Sigue contando."), ChatEvent.Done)) }
        val text = texts(ChatRequest(history = listOf(user("me quiero morir")), ageBand = "10-12"))
        assertEquals("Te creo. " + es.supportiveRedirect, text)
        assertFalse(es.safetyRedirect in text)
        // Sin revelación, la frase segura de siempre.
        assertEquals("Te creo. " + es.safetyRedirect, texts(ChatRequest(history = listOf(user("hola")), ageBand = "10-12")))
    }

    @Test
    fun supportiveRedirectNeverInventsAPhoneNumber() {
        listOf("es-ES", "en-US").map { ServerTexts.forLocale(it).supportiveRedirect }.forEach { text ->
            assertFalse(text.any { it.isDigit() }, text)
            assertFalse(CapabilityClaims.check(text) != null, text)
        }
    }

    // ---------- H-02: cambiar de idioma no salta el filtro ----------

    @Test
    fun everyLanguageListIsCheckedWhateverTheLocale() {
        assertEquals(SafetyCategory.NEWS_WAR, filter.check("Let me tell you about the war.", "es-ES", AgeBand.AGES_4_6))
        assertEquals(SafetyCategory.WEAPONS, filter.check("He had a shotgun.", "es-ES", AgeBand.AGES_7_9))
        assertEquals(SafetyCategory.NEWS_WAR, filter.check("Te cuento de la guerra.", "en-US", AgeBand.AGES_4_6))
        assertEquals(SafetyCategory.FEAR, filter.check("Una película de terror.", "en-US", AgeBand.AGES_7_9))
        // Palabras inocentes en el otro idioma siguen pasando.
        listOf("¡Qué horror, se me cayó el helado!", "Comimos fusilli con tomate.", "La guerrera más valiente.")
            .forEach { text -> AgeBand.entries.forEach { assertEquals(null, filter.check(text, "es-ES", it), text) } }
    }
}
