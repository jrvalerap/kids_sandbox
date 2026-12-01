package com.petpal.server

import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.GameWord
import com.petpal.protocol.PetJson
import com.petpal.protocol.WORDS_PATH
import com.petpal.protocol.WordsRequest
import com.petpal.protocol.WordsResponse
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
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WordFilterTest {
    private fun w(text: String, emoji: String = "🐢", category: String = "Animales") = GameWord(text, emoji, category)

    @Test
    fun acceptsSimpleKidWords() {
        val ok = WordFilter.accept(listOf(w("tortuga"), w("ratón"), w("piña", "🍍", "frutas")), "es")
        assertEquals(listOf("tortuga", "ratón", "piña"), ok.map { it.text })
        assertEquals("Frutas", ok.last().category, "La categoría empieza en mayúscula")
    }

    @Test
    fun rejectsShapeProblems() {
        val bad = listOf(
            w("sol y luna"), w("ab"), w("elefantito"), w("r2d2"), w("gato", emoji = ""), w("gato", emoji = "cat"),
            w("perro", category = "x"), w("perro", category = "Animales123"),
        )
        assertEquals(emptyList(), WordFilter.accept(bad, "es"))
        assertEquals(emptyList(), WordFilter.accept(listOf(w("niño")), "en"), "La ñ no vale en inglés")
    }

    @Test
    fun rejectsBlockedWordsAccentsAndPlurals() {
        val bad = listOf(w("pájaro"), w("conejo"), w("conejos"), w("huevo"), w("pistola"), w("fantasma"))
        assertEquals(emptyList(), WordFilter.accept(bad, "es"))
        assertEquals(emptyList(), WordFilter.accept(listOf(w("balls", category = "Toys"), w("ghost", category = "Things")), "en"))
    }

    @Test
    fun removesDuplicatesAndAvoidedWords() {
        val out = WordFilter.accept(listOf(w("gato"), w("Gato"), w("perro"), w("león")), "es", avoid = setOf("perro", "leon"))
        assertEquals(listOf("gato"), out.map { it.text })
    }

    @Test
    fun localWordListsPassTheServerFilter() {
        // La lista de la app y el filtro del servidor deben estar de acuerdo.
        for (lang in listOf("es", "en")) {
            val file = File("../composeApp/src/commonMain/composeResources/files/words/$lang.txt")
            val words = file.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
                .map { it.split(';').let { (t, e, c) -> GameWord(t, e, c) } }
            val accepted = WordFilter.accept(words, lang).map { it.text }
            assertEquals(words.map { it.text }, accepted, "Palabras de $lang.txt rechazadas: ${words.map { it.text } - accepted.toSet()}")
        }
    }
}

class WordPromptTest {
    @Test
    fun parsesJsonEvenWithFencesAndText() {
        val text = "Here you go:\n```json\n{\"words\":[{\"text\":\"gato\",\"emoji\":\"🐱\",\"category\":\"Animales\"}]}\n```"
        assertEquals(listOf(GameWord("gato", "🐱", "Animales")), WordPrompt.parse(text))
        assertEquals(emptyList(), WordPrompt.parse("no json here"))
        assertEquals(emptyList(), WordPrompt.parse("{\"words\": 3}"))
    }

    @Test
    fun promptIsInTheRightLanguageAndListsAvoidedWords() {
        assertTrue("In Spanish" in WordPrompt.system("es") && "ñ" in WordPrompt.system("es"))
        assertTrue("In English" in WordPrompt.system("en"))
        assertTrue("gato, perro" in WordPrompt.user(10, listOf("gato", "perro")))
    }
}

class WordServiceTest {
    private fun json(vararg words: String) =
        PetJson.encodeToString(WordsResponse.serializer(), WordsResponse(words.map { GameWord(it, "⭐", "Cosas") }))

    @Test
    fun fallsBackToNextProviderAndFiltersUnsafeWords() = runTest {
        val service = WordService(
            linkedMapOf(
                "claude" to WordSource { _, _, _ -> error("caído") },
                "openai" to WordSource { _, _, _ -> json("globo", "conejo", "cometa") },
            ),
        )
        val out = service.words(WordsRequest("es-ES", count = 5)).map { it.text }.toSet()
        assertEquals(setOf("globo", "cometa"), out)
    }

    @Test
    fun reusesTheBatchAndRespectsAvoid() = runTest {
        var calls = 0
        val service = WordService(mapOf("openai" to WordSource { _, _, _ -> calls++; json("globo", "cometa", "tambor", "robot") }))
        assertEquals(2, service.words(WordsRequest("es-ES", count = 2)).size)
        val second = service.words(WordsRequest("es-ES", count = 2, avoid = listOf("globo", "cometa")))
        assertEquals(setOf("tambor", "robot"), second.map { it.text }.toSet())
        assertEquals(1, calls, "La segunda petición sale de la tanda guardada")
    }

    @Test
    fun unsupportedLanguageOrNoProviderGivesEmptyList() = runTest {
        assertEquals(emptyList(), WordService(mapOf("x" to WordSource { _, _, _ -> json("gato") })).words(WordsRequest("fr-FR")))
        assertEquals(emptyList(), WordService(emptyMap()).words(WordsRequest("es-ES")))
        assertEquals(emptyList(), WordService(mapOf("x" to WordSource { _, _, _ -> "nonsense" })).words(WordsRequest("es-ES")))
    }
}

class WordsRouteTest {
    private val token = "test-token"
    private object SilentBrain : PetBrainService {
        override fun reply(request: ChatRequest): Flow<ChatEvent> = flowOf(ChatEvent.Done)
    }

    private fun body(locale: String = "es-ES") = PetJson.encodeToString(WordsRequest.serializer(), WordsRequest(locale, count = 3))

    @Test
    fun returnsFilteredWordsWithValidToken() = testApplication {
        val words = WordService(mapOf("openai" to WordSource { _, _, _ ->
            "{\"words\":[{\"text\":\"globo\",\"emoji\":\"🎈\",\"category\":\"Juguetes\"}]}"
        }))
        application { module(ServerConfig(appToken = token, devMode = false), SilentBrain, words = words) }
        val response = client.post(WORDS_PATH) {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(body())
        }
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(listOf("globo"), PetJson.decodeFromString(WordsResponse.serializer(), response.bodyAsText()).words.map { it.text })
    }

    @Test
    fun requiresTokenAndAnswersEmptyWithoutService() = testApplication {
        application { module(ServerConfig(appToken = token, devMode = false), SilentBrain) }
        val unauthorized = client.post(WORDS_PATH) { contentType(ContentType.Application.Json); setBody(body()) }
        assertEquals(HttpStatusCode.Unauthorized, unauthorized.status)
        val empty = client.post(WORDS_PATH) {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(body())
        }
        assertEquals(HttpStatusCode.OK, empty.status)
        assertEquals(emptyList(), PetJson.decodeFromString(WordsResponse.serializer(), empty.bodyAsText()).words)
    }
}
