package com.essaid.user.data.remote

import com.essaid.user.domain.model.LoginOutcome
import com.essaid.user.domain.model.UserLoginRequest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

class DjangoJwtLoginHttpClientTest {
    @Test
    fun `maps 409 password change required without reporting bad credentials`() = runTest {
        val body = """{"errorCode":"PASSWORD_CHANGE_REQUIRED","detail":"Cambia la contraseña temporal antes de iniciar sesión."}"""
        lateinit var connection: RecordingLoginConnection
        val client = DjangoJwtLoginHttpClient(
            baseUrl = "https://example.test",
            connectionFactory = { url ->
                connection = RecordingLoginConnection(url, HttpURLConnection.HTTP_CONFLICT, body)
                connection
            },
        )

        val outcome = client.login(UserLoginRequest("medico@tecsup.edu.pe", "Temporal-2026!"))

        val required = outcome as LoginOutcome.PasswordChangeRequired
        assertEquals("medico@tecsup.edu.pe", required.email)
        assertEquals("Temporal-2026!", required.temporaryPassword)
        assertEquals("https://example.test/api/auth/token/", connection.url.toString())
        assertEquals("POST", connection.requestMethod)
        assertTrue(connection.requestBody().contains("\"email\":\"medico@tecsup.edu.pe\""))
    }

    @Test
    fun `maps unrelated 409 to a server error`() = runTest {
        val client = DjangoJwtLoginHttpClient(
            baseUrl = "https://example.test",
            connectionFactory = { url ->
                RecordingLoginConnection(url, HttpURLConnection.HTTP_CONFLICT, """{"detail":"conflict"}""")
            },
        )

        val outcome = client.login(UserLoginRequest("medico@tecsup.edu.pe", "Temporal-2026!"))

        val error = outcome as LoginOutcome.ServerError
        assertEquals(HttpURLConnection.HTTP_CONFLICT, error.statusCode)
    }

    private class RecordingLoginConnection(
        url: URL,
        private val status: Int,
        private val body: String,
    ) : HttpURLConnection(url) {
        private val output = ByteArrayOutputStream()

        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy(): Boolean = false
        override fun getResponseCode(): Int = status
        override fun getOutputStream(): OutputStream = output
        override fun getInputStream() = ByteArrayInputStream(body.toByteArray(StandardCharsets.UTF_8))
        override fun getErrorStream() = ByteArrayInputStream(body.toByteArray(StandardCharsets.UTF_8))

        fun requestBody(): String = output.toString(StandardCharsets.UTF_8.name())
    }
}
