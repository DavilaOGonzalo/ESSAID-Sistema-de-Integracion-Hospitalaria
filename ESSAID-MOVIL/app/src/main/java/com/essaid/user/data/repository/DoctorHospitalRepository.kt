package com.essaid.user.data.repository

import com.essaid.user.BuildConfig
import com.essaid.user.data.remote.SessionVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.*

data class DoctorHospitalResponse(val sourceHospital:String,val data:com.google.gson.JsonElement)
private interface DoctorHospitalApi {
    @GET("api/medico/hospitales/{hospital}/{resource}/") suspend fun get(@Header("Authorization") authorization:String,@Path("hospital") hospital:String,@Path("resource") resource:String):DoctorHospitalResponse
    @GET("api/medico/hospitales/{hospital}/{resource}/{id}/") suspend fun detail(@Header("Authorization") authorization:String,@Path("hospital") hospital:String,@Path("resource") resource:String,@Path("id") id:Long):DoctorHospitalResponse
    @POST("api/medico/hospitales/{hospital}/{resource}/") suspend fun post(@Header("Authorization") authorization:String,@Path("hospital") hospital:String,@Path("resource") resource:String,@Body body:Map<String,@JvmSuppressWildcards Any>):DoctorHospitalResponse
    @POST("api/medico/hospitales/{hospital}/{resource}/{id}/") suspend fun action(@Header("Authorization") authorization:String,@Path("hospital") hospital:String,@Path("resource") resource:String,@Path("id") id:Long,@Body body:Map<String,@JvmSuppressWildcards Any>):DoctorHospitalResponse
}
class DoctorHospitalRepository {
    private val api=Retrofit.Builder().baseUrl(BuildConfig.ESSAID_API_BASE_URL.trimEnd('/')+"/").addConverterFactory(GsonConverterFactory.create()).build().create(DoctorHospitalApi::class.java)
    suspend fun get(token:String,hospital:String,resource:String,id:Long?=null)=withContext(Dispatchers.IO){
        val auth="Bearer "+SessionVault.validToken(token)
        if(id==null)api.get(auth,hospital,resource) else api.detail(auth,hospital,resource,id)
    }
    suspend fun post(token:String,hospital:String,resource:String,body:Map<String,Any>,id:Long?=null)=withContext(Dispatchers.IO){
        val auth="Bearer "+SessionVault.validToken(token)
        if(id==null)api.post(auth,hospital,resource,body) else api.action(auth,hospital,resource,id,body)
    }
}
