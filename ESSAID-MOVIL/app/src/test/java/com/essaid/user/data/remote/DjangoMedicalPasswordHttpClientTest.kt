package com.essaid.user.data.remote

import com.essaid.user.domain.model.MedicalPasswordChangeRequest
import com.essaid.user.domain.model.MedicalPasswordOutcome
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets

class DjangoMedicalPasswordHttpClientTest {
    @Test
    fun `posts the exact Django contract and maps success`() = runTest {
        var receivedBody = ""
        withServer(
            status = 200,
            body = """{"detail":"Contraseña actualizada."}""",
            onRequest = { exchange ->
                receivedBody = exchange.requestBody.readBytes().toString(StandardCharsets.UTF_8)
            },
            block = { baseUrl ->
                val outcome = client(baseUrl).changePassword(REQUEST)

                assertEquals(MedicalPasswordOutcome.Success, outcome)
                assertTrue(receivedBody.contains("\"temporaryPassword\":\"Temporal-2026!\""))
                assertTrue(receivedBody.contains("\"newPassword\":\"NuevaClave-2026!\""))
                assertTrue(receivedBody.contains("\"email\":\"doctor@example.test\""))
            },
        )
    }

    @Test
    fun `maps validation, credential, conflict and throttling responses`() = runTest {
        withServer(
            status = 400,
            body = """{"error":"Esta contraseña es demasiado común."}""",
            onRequest = { },
            block = { baseUrl ->
                assertEquals(
                    MedicalPasswordOutcome.ValidationError("Esta contraseña es demasiado común."),
                    client(baseUrl).changePassword(REQUEST),
                )
            },
        )
        withServer(
            status = 401,
            body = """{"error":"Credenciales inválidas."}""",
            onRequest = { },
            block = { baseUrl ->
                assertEquals(
                    MedicalPasswordOutcome.InvalidCredentials,
                    client(baseUrl).changePassword(REQUEST),
                )
            },
        )
        withServer(
            status = 409,
            body = """{"error":"No hay una contraseña temporal pendiente."}""",
            onRequest = { },
            block = { baseUrl ->
                assertEquals(
                    MedicalPasswordOutcome.NotPending,
                    client(baseUrl).changePassword(REQUEST),
                )
            },
        )
        withServer(
            status = 429,
            body = """{"detail":"throttled"}""",
            onRequest = { },
            block = { baseUrl ->
                assertEquals(
                    MedicalPasswordOutcome.TooManyAttempts,
                    client(baseUrl).changePassword(REQUEST),
                )
            },
        )
    }

    private fun client(baseUrl: String) = DjangoMedicalPasswordHttpClient(baseUrl)

    private suspend fun withServer(
        status: Int,
        body: String,
        onRequest: (HttpExchange) -> Unit,
        block: suspend (String) -> Unit,
    ) {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/auth/medical-password/change/") { exchange ->
            if (exchange.requestMethod == "POST") onRequest(exchange)
            val bytes = body.toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            block("http://127.0.0.1:${server.address.port}")
        } finally {
            server.stop(0)
        }
    }

    private companion object {
        val REQUEST = MedicalPasswordChangeRequest(
            email = "doctor@example.test",
            temporaryPassword = "Temporal-2026!",
            newPassword = "NuevaClave-2026!",
        )
    }
}
