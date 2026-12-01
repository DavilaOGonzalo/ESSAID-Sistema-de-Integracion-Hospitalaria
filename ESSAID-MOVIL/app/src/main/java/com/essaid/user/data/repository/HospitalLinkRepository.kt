package com.essaid.user.data.repository

import com.essaid.user.BuildConfig
import com.essaid.user.data.remote.SessionVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*

data class HospitalLink(val hospital: String, val status: String, val hospitalPatientId: String? = null)
data class HospitalLinks(val links: List<HospitalLink>)
private interface HospitalLinkApi {
    @GET("api/paciente/vinculaciones/") suspend fun list(@Header("Authorization") authorization: String): HospitalLinks
    @POST("api/paciente/vinculaciones/") suspend fun request(@Header("Authorization") authorization: String, @Body body: Map<String, @JvmSuppressWildcards Any>): HospitalLink
    @POST("api/paciente/vinculaciones/{hospital}/confirmar/") suspend fun confirm(@Header("Authorization") authorization: String, @Path("hospital") hospital: String): HospitalLink
    @POST("api/paciente/vinculaciones/{hospital}/revocar/") suspend fun revoke(@Header("Authorization") authorization: String, @Path("hospital") hospital: String): HospitalLink
}

class HospitalLinkRepository {
    private val api=Retrofit.Builder().baseUrl(BuildConfig.ESSAID_API_BASE_URL.trimEnd('/')+"/")
        .addConverterFactory(GsonConverterFactory.create()).build().create(HospitalLinkApi::class.java)
    suspend fun list(token: String): List<HospitalLink> = withContext(Dispatchers.IO) { api.list("Bearer "+SessionVault.validToken(token)).links }
    suspend fun link(token: String,hospital: String): HospitalLink = withContext(Dispatchers.IO) {
        val authorization="Bearer "+SessionVault.validToken(token)
        api.request(authorization,mapOf("hospital" to hospital,"consent" to true))
        api.confirm(authorization,hospital)
    }
    suspend fun revoke(token: String,hospital: String): HospitalLink = withContext(Dispatchers.IO) { api.revoke("Bearer "+SessionVault.validToken(token),hospital) }
}
