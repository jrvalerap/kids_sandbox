package com.petpal.shared.data

import com.petpal.protocol.CHAT_PATH
import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.PetJson
import com.petpal.shared.domain.PetBrain
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.readUTF8Line
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.SerializationException

/**
 * Adaptador de red: habla con el backend de PetPal (nunca directamente con el proveedor de IA,
 * para no exponer claves en el dispositivo). Lee el stream NDJSON línea a línea.
 */
class RemotePetBrain(
    private val client: HttpClient,
    /** Se consulta en cada petición: un cambio de servidor en el dispositivo se aplica sin reiniciar. */
    private val endpoint: () -> BackendEndpoint,
) : PetBrain {

    constructor(client: HttpClient, baseUrl: String, appToken: String) :
        this(client, { BackendEndpoint(baseUrl, appToken) })

    override fun chat(request: ChatRequest): Flow<ChatEvent> = flow {
        val target = endpoint()
        client.preparePost(target.baseUrl.trimEnd('/') + CHAT_PATH) {
            contentType(ContentType.Application.Json)
            bearerAuth(target.appToken)
            setBody(PetJson.encodeToString(ChatRequest.serializer(), request))
        }.execute { response ->
            if (!response.status.isSuccess()) {
                // Sin texto: el controlador lo traduce al idioma del usuario según el código.
                emit(ChatEvent.Error("http_${response.status.value}", userMessage = ""))
                return@execute
            }
            val channel = response.bodyAsChannel()
            while (true) {
                val line = channel.readUTF8Line() ?: break
                if (line.isBlank()) continue
                val event = try {
                    PetJson.decodeFromString(ChatEvent.serializer(), line)
                } catch (_: SerializationException) {
                    continue // evento desconocido de una versión más nueva del backend: se ignora
                }
                emit(event)
            }
        }
    }
}
