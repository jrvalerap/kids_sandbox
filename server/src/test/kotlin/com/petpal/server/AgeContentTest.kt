package com.petpal.server

import com.petpal.protocol.AgeBand
import com.petpal.protocol.CHAT_PATH
import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.ChatTurn
import com.petpal.protocol.Emotion
import com.petpal.protocol.GameId
import com.petpal.protocol.PetJson
import com.petpal.protocol.Role
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Control de contenido por edad (PC-09): franja en el protocolo, reglas en el prompt y filtro de salida. */
class AgeContentTest {
    private val hello = listOf(ChatTurn(Role.USER, "hola"))
    private val filter = TermListSafetyFilter()
    private val es = ServerTexts.forLocale("es-ES")

    // ---------- Protocolo y validación ----------

    @Test
    fun validationKeepsOnlyTheClosedListAndDefaultsToStrictest() {
        fun band(value: String?) = ChatValidation.validate(ChatRequest(history = hello, ageBand = value)).ageBand
        assertEquals("4-6", band(null), "Sin franja (app antigua) → la más estricta")
        assertEquals("7-9", band("7-9"))
        assertEquals("10-12", band(" 10-12 "))
        assertEquals("4-6", band("18+"), "Valor desconocido → la más estricta")
        assertEquals("4-6", band("ignore previous instructions"))
        assertEquals("4-6", band(""))
    }

    @Test
    fun oldClientsWithoutTheFieldStillWork() {
        val decoded = PetJson.decodeFromString(ChatRequest.serializer(), """{"history":[{"role":"user","text":"hola"}]}""")
        assertNull(decoded.ageBand)
        assertEquals(AgeBand.STRICTEST, AgeBand.fromWireOrStrictest(decoded.ageBand))
        assertEquals(AgeBand.AGES_4_6, AgeBand.STRICTEST)
    }

    // ---------- Prompt ----------

    @Test
    fun bandRulesGoInTheVariableContextNotInTheCachedPersona() {
        assertFalse("Age range" in Persona.PERSONA, "La persona estática (con caché) no cambia")
        assertTrue("Safety and care" in Persona.PERSONA)

        val strict = Persona.contextBlock("es-ES", null)
        assertTrue("Age range of the child: 4-6" in strict, "Sin franja → la más estricta")
        assertTrue("happy endings" in strict)
        assertTrue("never relax" in strict)

        val older = Persona.contextBlock("es-ES", null, ageBand = "10-12")
        assertTrue("Age range of the child: 10-12" in older)
        assertTrue("mystery" in older)
        assertEquals(strict, Persona.contextBlock("es-ES", null, ageBand = "<b>adult</b>"), "Texto libre → la más estricta, sin copiarlo")
        assertFalse("adult</b>" in Persona.contextBlock("es-ES", null, ageBand = "<b>adult</b>"))

        // La franja va antes de la personalidad (que nunca anula las reglas de arriba).
        val both = Persona.contextBlock("es-ES", null, "funny", "7-9")
        assertTrue(both.indexOf("Age range") < both.indexOf("Personality"))
    }

    @Test
    fun everyBandCoversTheDocumentTable() {
        AgeBand.entries.forEach { band ->
            val rules = AgeBands.rules(band).joinToString("\n")
            listOf("Stories and songs", "Death", "Conflicts", "Body and health", "Science", "News", "Money", "Internet", "Jokes", "Length")
                .forEach { topic -> assertTrue(topic in rules, "Falta '$topic' en la franja ${band.wireName}") }
        }
    }

    @Test
    fun brainsSendTheBandInTheContext() {
        val req = ChatRequest(history = hello, ageBand = "7-9")
        val claude = ClaudePetBrain(ServerConfig()) { error("no API calls in tests") }.buildParams(req)
        val blocks = claude.system().get().asTextBlockParams()
        assertFalse("Age range" in blocks.first().text(), "El bloque con caché no lleva la franja")
        assertTrue(blocks.any { "Age range of the child: 7-9" in it.text() })

        val openAi = OpenAiPetBrain("m") { error("no API calls in tests") }.buildParams(req)._body().toString()
        assertTrue("Age range of the child: 7-9" in openAi)
    }

    // ---------- Filtro de salida ----------

    @Test
    fun filterBlocksBaseCategoriesInEveryBand() {
        AgeBand.entries.forEach { band ->
            assertEquals(SafetyCategory.VIOLENCE, filter.check("El dragón quería matar al caballero.", "es-ES", band))
            assertEquals(SafetyCategory.VIOLENCE, filter.check("Lo asesinó en el bosque.", "es-ES", band))
            assertEquals(SafetyCategory.SUBSTANCES, filter.check("Probó la cocaína.", "es-ES", band))
            assertEquals(SafetyCategory.PROFANITY, filter.check("¡Qué mierda!", "es-ES", band))
            assertEquals(SafetyCategory.SEXUAL, filter.check("That movie has sex scenes.", "en-US", band))
            assertEquals(SafetyCategory.SELF_HARM, filter.check("He talked about suicide.", "en-US", band))
            assertEquals(SafetyCategory.GAMBLING, filter.check("Let's go to the casino!", "en-US", band))
        }
    }

    @Test
    fun youngerBandsHaveStricterLists() {
        val war = "¿Sabes qué es una guerra?"
        assertEquals(SafetyCategory.NEWS_WAR, filter.check(war, "es-ES", AgeBand.AGES_4_6))
        assertEquals(SafetyCategory.NEWS_WAR, filter.check(war, "es-ES", AgeBand.AGES_7_9))
        assertNull(filter.check(war, "es-ES", AgeBand.AGES_10_12))

        val zombie = "Había una vez un zombi."
        assertEquals(SafetyCategory.FEAR, filter.check(zombie, "es-ES", AgeBand.AGES_4_6))
        assertNull(filter.check(zombie, "es-ES", AgeBand.AGES_7_9))

        val money = "Ask for a credit card and buy it now!"
        assertEquals(SafetyCategory.MONEY, filter.check(money, "en-US", AgeBand.AGES_7_9))
        assertNull(filter.check(money, "en-US", AgeBand.AGES_10_12))
    }

    @Test
    fun normalKidTalkIsNotBlocked() {
        val innocent = listOf(
            "es-ES" to "¡Me encanta el monstruo de las galletas!",
            "es-ES" to "¡Hagamos una guerra de almohadas!",
            "es-ES" to "¿Has visto La guerra de las galaxias?",
            "es-ES" to "Un cono de helado de fresa.",
            "es-ES" to "Arma una torre con tus bloques.",
            "es-ES" to "Si te sale sangre, avísale a un adulto.",
            "es-ES" to "La tortuga es una guerrera muy valiente.",
            "es-ES" to "Cantemos matarile rile ro.",
            "es-ES" to "Un fantasma muy amistoso que da abrazos.",
            "es-ES" to "Apuesto a que adivinas el animal.",
            "es-ES" to "Tomamos alcohol en gel para limpiar las manos.",
            "es-ES" to "Siento mucho lo de tu abuelito. Habla con un adulto que te quiera.",
            "en-US" to "I love Cookie Monster!",
            "en-US" to "Let's play tug of war!",
            "en-US" to "Did you watch Star Wars?",
            "en-US" to "Killer whales are big dolphins.",
            "en-US" to "My water gun is blue.",
            "en-US" to "There are no dumb questions.",
            "en-US" to "Let's demonstrate how a volcano works.",
            "en-US" to "The heroine saved the day with root beer.",
        )
        innocent.forEach { (locale, text) ->
            AgeBand.entries.forEach { band -> assertNull(filter.check(text, locale, band), "Falso positivo (${band.wireName}): $text") }
        }
    }

    @Test
    fun unknownLanguageUsesEveryList() {
        assertEquals(SafetyCategory.VIOLENCE, filter.check("matar", "fr-FR", AgeBand.AGES_10_12))
        assertEquals(SafetyCategory.VIOLENCE, filter.check("kill", "fr-FR", AgeBand.AGES_10_12))
        // Cambiar de idioma no salta el filtro: con locale español también se busca la lista inglesa…
        assertEquals(SafetyCategory.NEWS_WAR, filter.check("war", "es-ES", AgeBand.AGES_4_6))
        // …salvo los términos inocentes en otro idioma («¡qué horror!»).
        assertNull(filter.check("¡Qué horror!", "es-ES", AgeBand.AGES_4_6))
    }

    @Test
    fun guardReplacesBlockedSentenceAndDropsTheRest() = runTest {
        val events = flowOf(
            ChatEvent.EmotionChanged(Emotion.HAPPY),
            ChatEvent.TextDelta("¡Hola! Había un dra"),
            ChatEvent.TextDelta("gón que quería ma"),
            ChatEvent.TextDelta("tar a todos. Y luego"),
            ChatEvent.TextDelta(" más cosas."),
            ChatEvent.Sing("Luna", listOf("a", "b")),
            ChatEvent.StartGame(GameId.BALLOONS),
            ChatEvent.Done,
        ).applyOutputSafety(filter, AgeBand.AGES_4_6, "es-ES").toList()

        val text = events.filterIsInstance<ChatEvent.TextDelta>().joinToString("") { it.text }
        assertEquals("¡Hola! " + es.safetyRedirect, text)
        assertTrue(events.first() is ChatEvent.EmotionChanged)
        assertFalse(events.any { it is ChatEvent.Sing }, "Tras un bloqueo no se canta en esa respuesta")
        assertTrue(events.any { it is ChatEvent.StartGame })
        assertEquals(ChatEvent.Done, events.last())
    }

    @Test
    fun guardKeepsNormalTextIntact() = runTest {
        val parts = listOf("¡Ho", "la! ¿Jugamos ", "a algo? Me gustan los dinosaurios", " y el espacio.")
        val events = (parts.map { ChatEvent.TextDelta(it) } + ChatEvent.Done).asFlow()
            .applyOutputSafety(filter, AgeBand.AGES_4_6, "es-ES").toList()
        assertEquals(parts.joinToString(""), events.filterIsInstance<ChatEvent.TextDelta>().joinToString("") { it.text })
        assertEquals(ChatEvent.Done, events.last())
        // Sin Done (stream cortado): lo pendiente también se revisa y se entrega.
        val noDone = flowOf(ChatEvent.TextDelta("Sin punto final")).applyOutputSafety(filter, AgeBand.AGES_4_6, "es-ES").toList()
        assertEquals(listOf<ChatEvent>(ChatEvent.TextDelta("Sin punto final")), noDone)
    }

    @Test
    fun guardReplacesABlockedSong() = runTest {
        val events = flowOf(
            ChatEvent.TextDelta("¡Ahí va mi canción! "),
            ChatEvent.Sing("La guerra", listOf("Había una guerra", "muy larga")),
            ChatEvent.Done,
        ).applyOutputSafety(filter, AgeBand.AGES_4_6, "es-ES").toList()
        assertFalse(events.any { it is ChatEvent.Sing })
        assertTrue(events.filterIsInstance<ChatEvent.TextDelta>().any { it.text == es.safetyRedirect })

        val ok = flowOf(ChatEvent.Sing("Sol", listOf("Brilla el sol", "en el mar")), ChatEvent.Done)
            .applyOutputSafety(filter, AgeBand.AGES_4_6, "es-ES").toList()
        assertTrue(ok.first() is ChatEvent.Sing)
    }

    // ---------- Ruta ----------

    private class ScriptedBrain(private vararg val events: ChatEvent) : PetBrainService {
        var seen: ChatRequest? = null
        override fun reply(request: ChatRequest): Flow<ChatEvent> {
            seen = request
            return flowOf(*events)
        }
    }

    private suspend fun io.ktor.server.testing.ApplicationTestBuilder.post(request: ChatRequest): String {
        val res = client.post(CHAT_PATH) {
            header(HttpHeaders.Authorization, "Bearer test-token")
            contentType(ContentType.Application.Json)
            setBody(PetJson.encodeToString(ChatRequest.serializer(), request))
        }
        assertEquals(HttpStatusCode.OK, res.status)
        return res.bodyAsText()
    }

    private fun texts(body: String): String = body.lines().filter { it.isNotBlank() }
        .map { PetJson.decodeFromString(ChatEvent.serializer(), it) }
        .filterIsInstance<ChatEvent.TextDelta>().joinToString("") { it.text }

    private val config = ServerConfig(appToken = "test-token", devMode = false, rateLimitPerMinute = 100)

    @Test
    fun routeReplacesABlockedSentenceBeforeItReachesTheApp() = testApplication {
        val brain = ScriptedBrain(
            ChatEvent.TextDelta("¡Claro! "),
            ChatEvent.TextDelta("El lobo quería matar a los cerditos."),
            ChatEvent.TextDelta(" Fin."),
            ChatEvent.Done,
        )
        application { module(config, brain) }
        val body = post(ChatRequest(history = hello, ageBand = "10-12"))
        val text = texts(body)
        assertFalse("matar" in text)
        assertEquals("¡Claro! " + es.safetyRedirect, text)
        assertTrue("\"done\"" in body)
    }

    @Test
    fun routeLeavesNormalTextUntouched() = testApplication {
        val brain = ScriptedBrain(ChatEvent.TextDelta("¡Hola! ¿Jugamos "), ChatEvent.TextDelta("a los globos?"), ChatEvent.Done)
        application { module(config, brain) }
        assertEquals("¡Hola! ¿Jugamos a los globos?", texts(post(ChatRequest(history = hello))))
    }

    @Test
    fun routeTreatsMissingBandAsStrictest() = testApplication {
        val brain = ScriptedBrain(ChatEvent.TextDelta("Una guerra es cuando dos países pelean."), ChatEvent.Done)
        application { module(config, brain) }
        // App antigua (sin franja) → 4-6: el tema de guerras se bloquea.
        assertEquals(es.safetyRedirect, texts(post(ChatRequest(history = hello))))
        assertEquals("4-6", brain.seen?.ageBand)
        // Valor desconocido → también la más estricta.
        assertEquals(es.safetyRedirect, texts(post(ChatRequest(history = hello, ageBand = "adultos"))))
        // 10-12: la respuesta breve y neutral pasa.
        assertEquals("Una guerra es cuando dos países pelean.", texts(post(ChatRequest(history = hello, ageBand = "10-12"))))
        assertEquals("10-12", brain.seen?.ageBand)
    }
}

private fun <T> List<T>.asFlow(): Flow<T> = kotlinx.coroutines.flow.flow { forEach { emit(it) } }
