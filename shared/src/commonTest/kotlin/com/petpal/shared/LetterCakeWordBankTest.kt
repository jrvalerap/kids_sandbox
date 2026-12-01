package com.petpal.shared

import com.petpal.protocol.GameWord
import com.petpal.protocol.PetJson
import com.petpal.protocol.WordsRequest
import com.petpal.protocol.WordsResponse
import com.petpal.shared.data.BackendEndpoint
import com.petpal.shared.data.RemoteWordsClient
import com.petpal.shared.games.lettercake.CakeWord
import com.petpal.shared.games.lettercake.LetterCakeWordBank
import com.petpal.shared.games.lettercake.RemoteWords
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LetterCakeWordBankTest {
    private val localText = "gato;🐱;Animales\nperro;🐶;Animales\noso;🐻;Animales\n"
    private fun word(t: String) = CakeWord(t, "⭐", "Cosas")

    @Test
    fun usesLocalListWhenThereIsNoServer() = runTest {
        val bank = LetterCakeWordBank({ localText }, RemoteWords.None, Random(1))
        bank.refill("es")
        val words = List(3) { bank.next("es").text }
        assertEquals(setOf("gato", "perro", "oso"), words.toSet(), "Sin repetir mientras haya otras")
    }

    @Test
    fun serverWordsComeFirstAndInvalidOnesAreDropped() = runTest {
        var asked: List<String>? = null
        val remote = RemoteWords { lang, _, avoid ->
            asked = avoid
            assertEquals("es", lang)
            listOf(word("Globo"), word("ab"), word("x1z2"), word("cometa"), word("cometa"))
        }
        val bank = LetterCakeWordBank({ localText }, remote, Random(1))
        val first = bank.next("es") // local, todavía no se ha pedido nada
        bank.refill("es")
        assertTrue(first.text in asked.orEmpty(), "Pide evitar lo ya jugado")
        assertEquals(2, bank.freshCount("es"))
        assertEquals(setOf("globo", "cometa"), setOf(bank.next("es").text, bank.next("es").text))
        assertTrue(bank.next("es").text in setOf("gato", "perro", "oso"), "Agotadas las nuevas, vuelve a la lista local")
    }

    @Test
    fun serverIsAskedToAvoidTheLocalListAndRepeatsAreDropped() = runTest {
        // La IA tiende a proponer las palabras más comunes, que ya están en la lista local.
        var asked: List<String> = emptyList()
        val remote = RemoteWords { _, _, avoid ->
            asked = avoid
            listOf(word("gato"), word("tortuga"), word("perro"), word("uvas"))
        }
        val bank = LetterCakeWordBank({ localText }, remote, Random(1))
        bank.refill("es")
        assertTrue(asked.containsAll(listOf("gato", "perro", "oso")), "Pide evitar toda la lista local")
        assertEquals(setOf("tortuga", "uvas"), setOf(bank.next("es").text, bank.next("es").text))
    }

    @Test
    fun recentWordsSurviveRestartSoLocalOnesDoNotRepeat() = runTest {
        // Al volver a abrir la app no deben salir las mismas palabras locales.
        val saved = mutableListOf<String>()
        val store = object : com.petpal.shared.games.lettercake.RecentWordsStore {
            override fun load(): List<String> = saved.toList()
            override fun save(words: List<String>) { saved.clear(); saved.addAll(words) }
        }
        val first = LetterCakeWordBank({ localText }, RemoteWords.None, Random(3), store)
        val a = first.next("es").text
        val b = first.next("es").text
        // «Reinicio»: otro banco con el mismo almacén.
        val second = LetterCakeWordBank({ localText }, RemoteWords.None, Random(3), store)
        val c = second.next("es").text
        assertEquals(setOf("gato", "perro", "oso"), setOf(a, b, c), "La tercera es la que no se jugó")
    }

    @Test
    fun serverWordsArePlayedInRandomOrder() = runTest {
        val sent = listOf("globo", "cometa", "tortuga", "uvas", "nube", "abeja", "fresa", "pelota")
        val remote = RemoteWords { _, _, _ -> sent.map(::word) }
        val orders = (1..5).map { seed ->
            val bank = LetterCakeWordBank({ localText }, remote, Random(seed))
            bank.refill("es")
            List(sent.size) { bank.next("es").text }
        }
        orders.forEach { assertEquals(sent.toSet(), it.toSet(), "Juega todas las recibidas") }
        assertTrue(orders.any { it != sent }, "No siempre en el orden en que llegan")
        assertTrue(orders.toSet().size > 1, "Distintas partidas, distinto orden")
    }

    @Test
    fun failingServerFallsBackToLocal() = runTest {
        val bank = LetterCakeWordBank({ localText }, RemoteWords { _, _, _ -> error("sin red") }, Random(1))
        bank.refill("es")
        assertEquals(0, bank.freshCount("es"))
        assertTrue(bank.next("es").text in setOf("gato", "perro", "oso"))
    }

    @Test
    fun doesNotAskAgainWhileItHasEnoughWords() = runTest {
        var calls = 0
        val remote = RemoteWords { _, _, _ -> calls++; listOf("globo", "cometa", "tambor", "robot").map(::word) }
        val bank = LetterCakeWordBank({ localText }, remote)
        bank.refill("es")
        bank.refill("es")
        assertEquals(1, calls)
    }
}

class RemoteWordsClientTest {
    private val endpoint = { BackendEndpoint("http://server/", "tok") }

    @Test
    fun sendsTokenAndReadsWords() = runTest {
        var path = ""
        var auth: String? = null
        var sent: WordsRequest? = null
        val engine = MockEngine { request ->
            path = request.url.encodedPath
            auth = request.headers[HttpHeaders.Authorization]
            sent = PetJson.decodeFromString(WordsRequest.serializer(), request.body.toByteArray().decodeToString())
            respond(
                PetJson.encodeToString(WordsResponse.serializer(), WordsResponse(listOf(GameWord("globo", "🎈", "Juguetes")))),
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        // Tiempo real (no el virtual de runTest), para que el tiempo de espera del cliente no venza al instante.
        val words = withContext(Dispatchers.Default) { RemoteWordsClient(HttpClient(engine), endpoint).fetch("es", 5, listOf("gato")) }
        assertEquals(listOf(CakeWord("globo", "🎈", "Juguetes")), words)
        assertEquals("/v1/words", path)
        assertEquals("Bearer tok", auth)
        assertEquals(WordsRequest("es", 5, listOf("gato")), sent)
    }

    @Test
    fun oldServerOrBadResponseGivesEmptyList() = runTest {
        val notFound = MockEngine { respond("", HttpStatusCode.NotFound) }
        assertEquals(emptyList(), withContext(Dispatchers.Default) { RemoteWordsClient(HttpClient(notFound), endpoint).fetch("es", 5, emptyList()) })
        val garbage = MockEngine { respond("<html>", HttpStatusCode.OK) }
        assertEquals(emptyList(), withContext(Dispatchers.Default) { RemoteWordsClient(HttpClient(garbage), endpoint).fetch("es", 5, emptyList()) })
    }
}
