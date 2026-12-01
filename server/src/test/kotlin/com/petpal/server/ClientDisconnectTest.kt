package com.petpal.server

import ch.qos.logback.classic.Level
import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.read.ListAppender
import com.petpal.protocol.CHAT_PATH
import com.petpal.protocol.ChatEvent
import com.petpal.protocol.ChatRequest
import com.petpal.protocol.ChatTurn
import com.petpal.protocol.PetJson
import com.petpal.protocol.Role
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.slf4j.LoggerFactory
import java.net.Socket
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Cuando la app corta una respuesta a medias (el niño interrumpe con «Me toca»), el servidor
 * no debe registrarlo como ERROR con la traza completa: es un caso normal, no un fallo.
 * Usa Netty real (testApplication no cierra sockets) y un cerebro falso lento; sin APIs reales.
 */
class ClientDisconnectTest {
    private val token = "test-token"

    private class SlowBrain : PetBrainService {
        override fun reply(request: ChatRequest): Flow<ChatEvent> = flow {
            out(ChatEvent.TextDelta("Había una vez "))
            repeat(200) {
                delay(20)
                out(ChatEvent.TextDelta("un dragón "))
            }
            // Sigue escribiendo hasta que el corte se note (el test lo cancela al parar el servidor).
            repeat(1000) {
                delay(20)
                out(ChatEvent.TextDelta("y colorín "))
            }
            out(ChatEvent.Done)
        }
    }

    @Test
    fun clientClosingMidStreamIsNotLoggedAsError() {
        val root = LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME) as Logger
        val logs = ListAppender<ILoggingEvent>().apply { start() }
        root.addAppender(logs)
        val config = ServerConfig(appToken = token, devMode = false, rateLimitPerMinute = 100)
        val server = embeddedServer(Netty, port = 0, host = "127.0.0.1") { module(config, SlowBrain()) }.start(wait = false)
        try {
            val port = runBlocking { server.engine.resolvedConnectors().first().port }
            val body = PetJson.encodeToString(
                ChatRequest.serializer(),
                ChatRequest(history = listOf(ChatTurn(Role.USER, "Cuéntame un cuento"))),
            ).toByteArray()
            Socket("127.0.0.1", port).use { socket ->
                val head = "POST $CHAT_PATH HTTP/1.1\r\nHost: 127.0.0.1\r\nAuthorization: Bearer $token\r\n" +
                    "Content-Type: application/json\r\nContent-Length: ${body.size}\r\n\r\n"
                socket.getOutputStream().apply { write(head.toByteArray()); write(body); flush() }
                // Lee hasta ver el primer evento y corta, como la app al interrumpir.
                val input = socket.getInputStream()
                val seen = StringBuilder()
                val buf = ByteArray(512)
                while (!seen.contains("TextDelta") && !seen.contains("text_delta") && !seen.contains("Había")) {
                    val n = input.read(buf)
                    if (n < 0) break
                    seen.append(String(buf, 0, n, Charsets.UTF_8))
                }
                assertTrue(seen.contains("200"), "La respuesta debía empezar con 200: $seen")
            }
            // Da tiempo a que el servidor intente seguir escribiendo y note el corte (hasta 10 s:
            // en una máquina ocupada, p. ej. compilando a la vez, tarda más).
            val deadline = System.currentTimeMillis() + 10_000
            while (System.currentTimeMillis() < deadline && logs.list.none { it.formattedMessage.contains("cerró la conexión") }) {
                Thread.sleep(100)
            }
            Thread.sleep(300) // por si el ERROR llega justo después
            val errors = logs.list.filter { it.level == Level.ERROR }
            assertTrue(errors.isEmpty(), "No debe haber ERROR al cortar la app: ${errors.map { it.formattedMessage }}")
            assertTrue(
                logs.list.any { it.formattedMessage.contains("cerró la conexión") },
                "Debe quedar una línea INFO del corte",
            )
        } finally {
            server.stop(0, 0)
            root.detachAppender(logs)
        }
    }
}
