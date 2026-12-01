package com.essaid.user.data.remote

import com.essaid.user.domain.model.MedicalPasswordChangeRequest
import com.essaid.user.domain.model.MedicalPasswordOutcome
import kotlinx.coroutines.CancellationException
import okhttp3.OkHttpClient
import org.json.JSONObject
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import java.io.IOException
import java.util.concurrent.TimeUnit

private interface MedicalPasswordApi {
    @POST("api/auth/medical-password/change/")
    suspend fun changePassword(@Body request: MedicalPasswordChangeRequest): Response<MedicalPasswordResponse>
}

private data class MedicalPasswordResponse(val detail: String? = null)

/**
 * Rotates an ESSAID Admin temporary credential. The endpoint is unauthenticated by design: it
 * proves possession of the temporary password and only works while the doctor still has a pending
 * rotation.
 */
class DjangoMedicalPasswordHttpClient(
    baseUrl: String,
    connectTimeoutMillis: Long = 10,
    readTimeoutMillis: Long = 15,
) : MedicalPasswordDataSource {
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
    private val client = retrofit.create(MedicalPasswordApi::class.java)

    override suspend fun changePassword(request: MedicalPasswordChangeRequest): MedicalPasswordOutcome =
        try {
            val response = client.changePassword(request)
            when (response.code()) {
                200 -> MedicalPasswordOutcome.Success
                400 -> MedicalPasswordOutcome.ValidationError(
                    parseError(response.errorBody()?.string())
                        ?: "La nueva contraseña no cumple las políticas de seguridad.",
                )
                401 -> MedicalPasswordOutcome.InvalidCredentials
                409 -> MedicalPasswordOutcome.NotPending
                429 -> MedicalPasswordOutcome.TooManyAttempts
                else -> MedicalPasswordOutcome.ServerError(statusCode = response.code())
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            MedicalPasswordOutcome.NetworkError
        } catch (_: Exception) {
            MedicalPasswordOutcome.ServerError()
        }

    private fun parseError(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val json = JSONObject(raw)
            json.optString("error").takeIf(String::isNotBlank)
                ?: json.optString("detail").takeIf(String::isNotBlank)
        }.getOrNull()
    }
}
