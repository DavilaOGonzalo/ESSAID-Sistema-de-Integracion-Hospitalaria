package com.essaid.user.data.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

data class FederatedClinicalRecord(
    val sourceHospital: String,
    val sourcePatientId: String,
    val resourceType: String,
    val receivedAt: String,
    val resourceJson: String,
    val sourceRecordedAt: String = "",
    val sourceProfessional: String? = null,
    val sourceAuthorizationId:Long? = null,
    val sourceServiceCode:String = "",
    val sourceStatus:String = "",
)

data class FederatedHospitalResult(
    val sourceHospital: String,
    val status: String,
    val errorCode: String? = null,
    val records: List<FederatedClinicalRecord> = emptyList(),
)

data class FederatedRecordsOutcome(
    val status: String,
    val hospitals: List<FederatedHospitalResult>,
)

class DjangoFederatedRecordsHttpClient(
    baseUrl: String,
    private val connectionFactory: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    private val url = "${baseUrl.trimEnd('/')}/api/paciente/expediente-hospitales/"

    suspend fun load(token: String,refresh: Boolean = true,force: Boolean = false): FederatedRecordsOutcome = withContext(Dispatchers.IO) {
        val connection = connectionFactory(URL("$url?refresh=$refresh&force=$force")).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 45_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer ${SessionVault.validToken(token)}")
        }
        try {
            val statusCode = connection.responseCode
            if (statusCode == HttpURLConnection.HTTP_UNAUTHORIZED) {
                throw SecurityException("Inicia sesión con ESSAID para consultar tu expediente.")
            }
            if (statusCode == HttpURLConnection.HTTP_FORBIDDEN) {
                throw SecurityException("Tu cuenta no tiene permiso para consultar este expediente.")
            }
            if (statusCode !in 200..299) throw IOException("El backend respondió HTTP $statusCode.")
            val body = connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
            parse(body)
        } finally {
            connection.disconnect()
        }
    }

    internal fun parse(body: String): FederatedRecordsOutcome {
        val response = JSONObject(body)
        val hospitalsJson = response.optJSONArray("hospitals") ?: JSONArray()
        val hospitals = buildList {
            for (index in 0 until hospitalsJson.length()) {
                val item = hospitalsJson.optJSONObject(index) ?: continue
                val recordsJson = item.optJSONArray("records") ?: JSONArray()
                val records = buildList {
                    for (recordIndex in 0 until recordsJson.length()) {
                        val record = recordsJson.optJSONObject(recordIndex) ?: continue
                        val normalized = record.optJSONObject("normalized_resource") ?: JSONObject()
                        add(FederatedClinicalRecord(
                            sourceHospital = record.optString("source_hospital", item.optString("sourceHospital")),
                            sourcePatientId = record.optString("source_patient_id"),
                            resourceType = record.optString("resource_type", normalized.optString("resourceType")),
                            receivedAt = record.optString("received_at"),
                            resourceJson = normalized.toString(2),
                            sourceRecordedAt = if(record.isNull("source_recorded_at")) "" else record.optString("source_recorded_at"),
                            sourceProfessional = record.optJSONObject("original_source_data")?.optString("doctorSubject")?.takeIf(String::isNotBlank),
                            sourceAuthorizationId = record.optJSONObject("original_source_data")?.let{if(it.has("allowedUses")&&it.has("id"))it.getLong("id")else null},
                            sourceServiceCode = record.optJSONObject("original_source_data")?.optString("serviceCode").orEmpty(),
                            sourceStatus = record.optJSONObject("original_source_data")?.optString("status").orEmpty(),
                        ))
                    }
                }
                add(FederatedHospitalResult(
                    sourceHospital = item.optString("sourceHospital"),
                    status = item.optString("status", "UNAVAILABLE"),
                    errorCode = item.optString("errorCode").ifBlank { null },
                    records = records,
                ))
            }
        }
        return FederatedRecordsOutcome(response.optString("status", "UNAVAILABLE"), hospitals)
    }
}
