package com.petpal.shared.data

import com.petpal.protocol.PetJson
import com.petpal.protocol.WORDS_PATH
import com.petpal.protocol.WordsRequest
import com.petpal.protocol.WordsResponse
import com.petpal.shared.games.lettercake.CakeWord
import com.petpal.shared.games.lettercake.RemoteWords
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Adaptador de red de [RemoteWords]: pide palabras al backend de PetPal (`/v1/words`). Un error,
 * un servidor antiguo sin la ruta (404) o un tiempo de espera vencido dan lista vacía.
 */
class RemoteWordsClient(
    private val client: HttpClient,
    /** Se consulta en cada petición (igual que [RemotePetBrain]). */
    private val endpoint: () -> BackendEndpoint,
    private val timeoutMillis: Long = 30_000,
) : RemoteWords {
    override suspend fun fetch(languageTag: String, count: Int, avoid: List<String>): List<CakeWord> {
        val target = endpoint()
        return try {
            request(target, languageTag, count, avoid)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList() // sin conexión, respuesta ilegible…: la app sigue con su lista local
        }
    }

    private suspend fun request(target: BackendEndpoint, languageTag: String, count: Int, avoid: List<String>): List<CakeWord> =
        withTimeoutOrNull(timeoutMillis) {
            val response = client.post(target.baseUrl.trimEnd('/') + WORDS_PATH) {
                contentType(ContentType.Application.Json)
                bearerAuth(target.appToken)
                setBody(PetJson.encodeToString(WordsRequest.serializer(), WordsRequest(languageTag, count, avoid)))
            }
            if (!response.status.isSuccess()) return@withTimeoutOrNull emptyList()
            PetJson.decodeFromString(WordsResponse.serializer(), response.bodyAsText()).words
                .map { CakeWord(it.text, it.emoji, it.category) }
        } ?: emptyList()
}
