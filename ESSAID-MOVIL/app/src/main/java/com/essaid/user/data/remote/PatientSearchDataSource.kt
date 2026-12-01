package com.essaid.user.data.remote

import com.essaid.user.domain.model.PatientSearchOutcome
import com.essaid.user.domain.model.PatientSearchResult
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

interface PatientSearchDataSource {
    suspend fun searchPatients(token: String, query: String): PatientSearchOutcome
}

class DjangoPatientSearchHttpClient(
    baseUrl: String,
    private val connectionFactory: (URL) -> HttpURLConnection = {
        it.openConnection() as HttpURLConnection
    },
    private val connectTimeoutMillis: Int = 15_000,
    private val readTimeoutMillis: Int = 15_000,
) : PatientSearchDataSource {
    private val baseUrl = baseUrl.trimEnd('/')

    override suspend fun searchPatients(token: String, query: String): PatientSearchOutcome {
        if (token.isBlank()) return PatientSearchOutcome.Unauthorized
        val encodedQuery = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8.name())
        return try {
            val patients = mutableListOf<PatientSearchResult>()
            var page = 1
            while (page <= MAX_SEARCH_PAGES) {
                val url = URL("$baseUrl/api/medico/pacientes/?q=$encodedQuery&page=$page")
                val connection = connectionFactory(url).apply {
                    requestMethod = "GET"
                    connectTimeout = connectTimeoutMillis
                    readTimeout = readTimeoutMillis
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Authorization", "Bearer ${SessionVault.validToken(token)}")
                }

                val response = try {
                    when (val statusCode = connection.responseCode) {
                        HttpURLConnection.HTTP_OK -> {
                            val body = connection.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                            parsePage(body)
                        }
                        HttpURLConnection.HTTP_UNAUTHORIZED -> return PatientSearchOutcome.Unauthorized
                        HttpURLConnection.HTTP_FORBIDDEN -> return PatientSearchOutcome.Forbidden
                        else -> return PatientSearchOutcome.ServerError(statusCode)
                    }
                } finally {
                    connection.disconnect()
                }
                patients += response.patients
                if (!response.hasNext) return PatientSearchOutcome.Success(patients)
                page += 1
            }
            PatientSearchOutcome.ServerError()
        } catch (_: IOException) {
            PatientSearchOutcome.NetworkError
        } catch (_: Exception) {
            PatientSearchOutcome.ServerError()
        }
    }

    private fun parsePage(body: String): SearchPage {
        val root = JSONObject(body)
        val results = root.optJSONArray("results")
            ?: if (root.has("id")) JSONArray().put(root) else JSONArray()
        val patients = (0 until results.length()).map { index ->
            val patient = results.getJSONObject(index)
            PatientSearchResult(
                id = patient.getLong("id"),
                nombre = patient.getString("nombre"),
                apellido = patient.getString("apellido"),
                dni = patient.nullableString("dni"),
                fechaNacimiento = patient.nullableString("fecha_nacimiento"),
                sexo = patient.nullableString("sexo"),
                tipoSangre = patient.nullableString("tipo_sangre"),
                alergias = patient.stringList("alergias"),
                condicionesCronicas = patient.stringList("condiciones_cronicas"),
                medicamentosActuales = patient.stringList("medicamentos_actuales"),
                contactoEmergencia = patient.nullableString("contacto_emergencia"),
                telefonoEmergencia = patient.nullableString("telefono_emergencia"),
                observacionesMedicas = patient.nullableString("observaciones_medicas"),
                informacionMedicaActualizada = patient.nullableString("informacion_medica_actualizada"),
                clinicalAccessGranted = patient.optBoolean("acceso_clinico_autorizado", false),
            )
        }
        return SearchPage(patients, hasNext = !root.isNull("next") && root.optString("next").isNotBlank())
    }

    private data class SearchPage(val patients: List<PatientSearchResult>, val hasNext: Boolean)

    private fun JSONObject.nullableString(key: String): String? =
        if (isNull(key) || !has(key)) null else getString(key)

    private fun JSONObject.stringList(key: String): List<String> {
        val values = optJSONArray(key) ?: return emptyList()
        return (0 until values.length()).map(values::getString)
    }

    private companion object {
        const val MAX_SEARCH_PAGES = 100
    }
}
