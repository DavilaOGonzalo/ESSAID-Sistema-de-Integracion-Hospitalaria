package com.essaid.user.data.remote

import com.essaid.user.domain.model.AuthenticatedUser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

class DjangoKeycloakIdentityHttpClient(
    baseUrl: String,
    private val connectionFactory: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    private val baseUrl = baseUrl.trimEnd('/')

    suspend fun identity(accessToken: String): AuthenticatedUser = withContext(Dispatchers.IO) {
        val connection = connectionFactory(URL("$baseUrl/api/auth/identity/")).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer $accessToken")
        }
        try {
            val status = connection.responseCode
            if (status == HttpURLConnection.HTTP_UNAUTHORIZED || status == HttpURLConnection.HTTP_FORBIDDEN) {
                throw SecurityException("La identidad central no está autorizada para ESSAID.")
            }
            if (status !in 200..299) throw IOException("El backend móvil respondió HTTP $status.")
            val body = connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            val user = JSONObject(body)
            val name = listOf(user.optString("nombre"), user.optString("apellido"))
                .filter(String::isNotBlank).joinToString(" ").ifBlank { null }
            AuthenticatedUser(
                id = user.optLong("id").takeIf { user.has("id") },
                email = user.optString("email"),
                name = name,
                role = user.optString("rol").ifBlank { null },
            )
        } finally {
            connection.disconnect()
        }
    }
}
