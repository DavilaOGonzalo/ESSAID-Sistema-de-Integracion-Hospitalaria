package com.essaid.user.data.remote

import com.essaid.user.domain.model.RegisteredUser
import com.essaid.user.domain.model.RegistrationField
import com.essaid.user.domain.model.RegistrationOutcome
import com.essaid.user.domain.model.UserRegistrationRequest
import com.google.gson.annotations.SerializedName
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.concurrent.TimeUnit

private interface RegistrationApi {
    @POST("api/auth/register/")
    suspend fun register(@Body request: UserRegistrationRequest): Response<RegistrationApiResponse>
}

private data class RegistrationApiResponse(
    val message: String? = null,
    val user: RegistrationApiUser? = null,
)

private data class RegistrationApiUser(
    val id: Long? = null,
    val email: String? = null,
    @SerializedName("patient_id") val patientId: Long? = null,
)

/** Posts a JSON registration to Django. Success is reported only for a complete HTTP 201 response. */
class DjangoRegistrationHttpClient(
    baseUrl: String,
    connectTimeoutMillis: Long = 10,
    readTimeoutMillis: Long = 15,
) : UserRegistrationDataSource {
    private val retrofit = Retrofit.Builder()
        .baseUrl(baseUrl.trimEnd('/') + "/")
        .client(
            OkHttpClient.Builder()
                .connectTimeout(connectTimeoutMillis, TimeUnit.SECONDS)
                .readTimeout(readTimeoutMillis, TimeUnit.SECONDS)
                .build(),
        )
        .addConverterFactory(GsonConverterFactory.create())
        .build()
    private val client = retrofit.create(RegistrationApi::class.java)

    override suspend fun register(request: UserRegistrationRequest): RegistrationOutcome = try {
        val response = client.register(request)
        when {
            response.code() == 201 -> {
                val payload = response.body()
                val user = payload?.user
                if (payload?.message.isNullOrBlank() || user?.id == null || user.email.isNullOrBlank() || user.patientId == null) {
                    RegistrationOutcome.ServerError(statusCode = 201)
                } else {
                    RegistrationOutcome.Success(
                        message = payload.message!!,
                        user = RegisteredUser(id = user.id, email = user.email),
                    )
                }
            }
            response.code() == 409 -> RegistrationOutcome.Duplicate(parseErrors(response.errorBody()?.string()))
            response.code() == 400 -> RegistrationOutcome.ValidationError(parseErrors(response.errorBody()?.string()))
            response.code() in 400..499 -> RegistrationOutcome.ServerError(
                message = "Django rechazó el registro. Verifica los datos e inténtalo de nuevo.",
                statusCode = response.code(),
            )
            else -> RegistrationOutcome.ServerError(statusCode = response.code())
        }
    } catch (_: IOException) {
        RegistrationOutcome.NetworkError()
    } catch (_: Exception) {
        RegistrationOutcome.ServerError()
    }

    private fun parseErrors(raw: String?): Map<String, List<String>> {
        if (raw.isNullOrBlank()) return mapOf(RegistrationField.General.wireName to listOf("Revisa los datos enviados."))
        return runCatching {
            val json = JSONObject(raw)
            buildMap {
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val value = json.opt(key)
                    val messages = when (value) {
                        is JSONArray -> (0 until value.length()).mapNotNull { value.optString(it).takeIf(String::isNotBlank) }
                        else -> listOf(value?.toString().orEmpty()).filter(String::isNotBlank)
                    }
                    put(if (key == "detail") RegistrationField.General.wireName else key, messages)
                }
                if (isEmpty()) put(RegistrationField.General.wireName, listOf("Revisa los datos enviados."))
            }
        }.getOrDefault(mapOf(RegistrationField.General.wireName to listOf("Revisa los datos enviados.")))
    }
}
