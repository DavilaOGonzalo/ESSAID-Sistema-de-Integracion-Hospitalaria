package com.essaid.user.data.remote

import com.essaid.user.domain.model.DoctorProfile
import com.essaid.user.domain.model.DoctorProfileOutcome
import com.essaid.user.domain.model.DoctorProfileUpdateForm
import com.essaid.user.domain.model.DoctorProfileUpdateOutcome
import com.essaid.user.domain.model.PersonalDoctorInfo
import com.essaid.user.domain.model.ProfessionalDoctorInfo
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

interface DoctorProfileDataSource {
    suspend fun getProfile(token: String): DoctorProfileOutcome
    suspend fun updateProfile(token: String, form: DoctorProfileUpdateForm): DoctorProfileUpdateOutcome
}

class DjangoDoctorProfileHttpClient(
    baseUrl: String,
    private val connectionFactory: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
    private val connectTimeoutMillis: Int = 15_000,
    private val readTimeoutMillis: Int = 15_000,
) : DoctorProfileDataSource {
    private val baseUrl = baseUrl.trimEnd('/')

    override suspend fun getProfile(token: String): DoctorProfileOutcome =
        request(token, null) as DoctorProfileOutcome

    override suspend fun updateProfile(token: String, form: DoctorProfileUpdateForm): DoctorProfileUpdateOutcome =
        request(
            token,
            JSONObject()
            .put("nombre", form.nombre.trim())
            .put("apellido", form.apellido.trim())
            .put("email", form.email.trim())
            .put("celular", form.celular.trim())
            .put("fecha_nacimiento", form.fechaNacimiento.trim())
            .put("genero", form.genero)
            .put("especialidad", form.especialidad)
            .put("direccion", form.direccion.trim())
            .put("identificacion_complementaria", form.identificacionComplementaria.trim())
            .put("password", form.password.takeIf(String::isNotEmpty)),
        ) as DoctorProfileUpdateOutcome

    private suspend fun request(token: String, payload: JSONObject?): Any {
        val conn = connectionFactory(URL("$baseUrl/api/doctor/profile/")).apply {
            requestMethod = if (payload == null) "GET" else "PUT"
            connectTimeout = connectTimeoutMillis
            readTimeout = readTimeoutMillis
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer ${SessionVault.validToken(token)}")
            if (payload != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        return try {
            if (payload != null) conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            when {
                status == HttpURLConnection.HTTP_OK -> {
                    val profile = parseProfile(body)
                    if (payload == null) DoctorProfileOutcome.Success(profile) else DoctorProfileUpdateOutcome.Success(profile)
                }
                status == HttpURLConnection.HTTP_UNAUTHORIZED || status == HttpURLConnection.HTTP_FORBIDDEN ->
                    if (payload == null) DoctorProfileOutcome.Error("No tienes acceso al perfil médico.", true)
                    else DoctorProfileUpdateOutcome.Error("No tienes permiso para actualizar este perfil.", true)
                status == HttpURLConnection.HTTP_NOT_FOUND ->
                    if (payload == null) DoctorProfileOutcome.Error("No se encontró el perfil médico.")
                    else DoctorProfileUpdateOutcome.Error("No se encontró el perfil médico.")
                status == HttpURLConnection.HTTP_BAD_REQUEST && payload != null -> validationError(body)
                else -> if (payload == null) DoctorProfileOutcome.Error("No se pudo consultar el perfil. (HTTP $status)")
                else DoctorProfileUpdateOutcome.Error("No se pudo actualizar el perfil. (HTTP $status)")
            }
        } catch (_: IOException) {
            if (payload == null) DoctorProfileOutcome.Error("No se pudo conectar con EssAid. Revisa tu conexión.")
            else DoctorProfileUpdateOutcome.Error("No se pudo conectar con EssAid. Revisa tu conexión.")
        } catch (_: Exception) {
            if (payload == null) DoctorProfileOutcome.Error("La respuesta del servidor no es válida.")
            else DoctorProfileUpdateOutcome.Error("La respuesta del servidor no es válida.")
        } finally {
            conn.disconnect()
        }
    }

    private fun parseProfile(raw: String): DoctorProfile {
        val root = JSONObject(raw)
        val personal = root.getJSONObject("personal")
        val professional = root.getJSONObject("professional")
        return DoctorProfile(
            personal = PersonalDoctorInfo(
                nombre = personal.optString("nombre"), apellido = personal.optString("apellido"),
                email = personal.optString("email"), celular = personal.optString("celular"),
            ),
            professional = ProfessionalDoctorInfo(
                cmp = professional.optString("cmp"), especialidad = professional.optString("especialidad"),
                direccion = professional.optString("direccion"), fechaNacimiento = professional.optString("fecha_nacimiento"),
                genero = professional.optString("genero"),
                identificacionComplementaria = professional.optString("identificacion_complementaria"),
            ),
        )
    }

    private fun validationError(raw: String): DoctorProfileUpdateOutcome.ValidationError {
        val json = runCatching { JSONObject(raw) }.getOrNull()
        val fields = linkedMapOf<String, String>()
        json?.keys()?.forEach { key ->
            val value = json.opt(key)
            fields[key] = when (value) {
                is org.json.JSONArray -> value.optString(0)
                else -> value.toString()
            }
        }
        val message = fields.values.firstOrNull() ?: "Corrige los datos indicados."
        return DoctorProfileUpdateOutcome.ValidationError(message, fields)
    }
}
