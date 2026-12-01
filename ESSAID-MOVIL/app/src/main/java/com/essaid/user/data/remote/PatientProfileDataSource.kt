package com.essaid.user.data.remote

import com.essaid.user.domain.model.MedicalPatientInfo
import com.essaid.user.domain.model.PatientProfile
import com.essaid.user.domain.model.PatientProfileOutcome
import com.essaid.user.domain.model.PatientProfileUpdateForm
import com.essaid.user.domain.model.PatientProfileUpdateOutcome
import com.essaid.user.domain.model.PersonalPatientInfo
import com.essaid.user.domain.validation.ProfileUpdateValidator
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

interface PatientProfileDataSource {
    suspend fun getProfile(token: String): PatientProfileOutcome
    suspend fun updateProfile(token: String, form: PatientProfileUpdateForm): PatientProfileUpdateOutcome
}

class DjangoPatientProfileHttpClient(
    baseUrl: String,
    private val connectionFactory: (URL) -> HttpURLConnection = {
        it.openConnection() as HttpURLConnection
    },
    private val connectTimeoutMillis: Int = 15_000,
    private val readTimeoutMillis: Int = 15_000,
) : PatientProfileDataSource {
    private val baseUrl = baseUrl.trimEnd('/')

    override suspend fun getProfile(token: String): PatientProfileOutcome {
        val path = "/api/patient/profile/"
        val url = URL("$baseUrl$path")
        val conn = connectionFactory(url).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMillis
            readTimeout = readTimeoutMillis
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer ${SessionVault.validToken(token)}")
        }

        return try {
            val statusCode = conn.responseCode
            when (statusCode) {
                HttpURLConnection.HTTP_OK -> {
                    val profile = parseProfile(conn.inputStream.bufferedReader().use { it.readText() })
                    PatientProfileOutcome.Success(profile)
                }
                HttpURLConnection.HTTP_UNAUTHORIZED -> PatientProfileOutcome.Unauthorized()
                HttpURLConnection.HTTP_FORBIDDEN -> PatientProfileOutcome.Unauthorized("Acceso denegado al perfil del paciente.")
                404 -> PatientProfileOutcome.Empty()
                400 -> PatientProfileOutcome.ValidationError()
                else -> PatientProfileOutcome.ServerError(statusCode = statusCode)
            }
        } catch (_: IOException) {
            PatientProfileOutcome.NetworkError()
        } catch (_: Exception) {
            PatientProfileOutcome.ServerError()
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun updateProfile(token: String, form: PatientProfileUpdateForm): PatientProfileUpdateOutcome {
        val path = "/api/patient/profile/"
        val url = URL("$baseUrl$path")
        val conn = connectionFactory(url).apply {
            requestMethod = "PUT"
            connectTimeout = connectTimeoutMillis
            readTimeout = readTimeoutMillis
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer ${SessionVault.validToken(token)}")
        }

        return try {
            val jsonBody = JSONObject()
                .put("nombre", form.nombre.trim())
                .put("apellido", form.apellido.trim())
                .put("email", form.email.trim())
                .put("celular", form.celular.trim())
                .put("fecha_nacimiento", form.fechaNacimiento.trim())
                .put("direccion", form.direccion.trim())
                .put("contacto_emergencia_nombre", form.contactoEmergenciaNombre.trim())
                .put("contacto_emergencia_telefono", form.contactoEmergenciaTelefono.trim())
                .put("password", form.password.takeIf { it.isNotEmpty() })
                .toString()

            conn.outputStream.use { os ->
                os.write(jsonBody.toByteArray(Charsets.UTF_8))
            }

            val statusCode = conn.responseCode
            when (statusCode) {
                HttpURLConnection.HTTP_OK, HttpURLConnection.HTTP_ACCEPTED -> {
                    val profile = parseProfile(conn.inputStream.bufferedReader().use { it.readText() })
                    PatientProfileUpdateOutcome.Success(profile)
                }
                HttpURLConnection.HTTP_UNAUTHORIZED, HttpURLConnection.HTTP_FORBIDDEN -> PatientProfileUpdateOutcome.Unauthorized()
                400 -> PatientProfileUpdateOutcome.ValidationError()
                else -> PatientProfileUpdateOutcome.ServerError(statusCode = statusCode)
            }
        } catch (_: IOException) {
            PatientProfileUpdateOutcome.NetworkError()
        } catch (_: Exception) {
            PatientProfileUpdateOutcome.ServerError()
        } finally {
            conn.disconnect()
        }
    }
    private fun parseProfile(raw: String): PatientProfile {
        val response = JSONObject(raw)
        val p = response.getJSONObject("personal")
        val m = response.getJSONObject("medical")
        fun value(o: JSONObject, key: String): String? = if (o.isNull(key)) null else o.optString(key).takeIf { it.isNotBlank() }
        fun items(key: String): List<String> {
            val array = m.optJSONArray(key) ?: return emptyList()
            return (0 until array.length()).map { array.getString(it) }
        }
        return PatientProfile(
            selfDeclared = response.optJSONObject("self_declared")?.let { declared ->
                buildMap {
                    listOf("blood_group", "allergies", "history", "conditions", "medications", "declared_at").forEach { key ->
                        if (!declared.isNull(key)) put(key, declared.optString(key))
                    }
                }
            }.orEmpty(),
            personal = PersonalPatientInfo(
                id = p.getLong("id"), email = p.optString("email"), nombre = p.getString("nombre"),
                apellido = p.getString("apellido"), tipoDocumento = p.optString("tipo_documento"),
                numeroDocumento = p.optString("numero_documento"), celular = p.optString("celular"),
                fechaNacimiento = value(p, "fecha_nacimiento").orEmpty(), genero = value(p, "genero"),
            ),
            medical = MedicalPatientInfo(
                tipoSangre = value(m, "tipo_sangre"), alergias = items("alergias"),
                condicionesCronicas = items("condiciones_cronicas"), medicamentosActuales = items("medicamentos_actuales"),
                contactoEmergenciaNombre = value(m, "contacto_emergencia_nombre"),
                contactoEmergenciaTelefono = value(m, "contacto_emergencia_telefono"),
                observacionesMedicas = value(m, "observaciones_medicas"), ultimaActualizacion = value(m, "ultima_actualizacion"),
            ),
        )
    }

}
