package com.essaid.user.data.remote

import com.essaid.user.domain.model.Hospital
import com.essaid.user.domain.model.ServicioMedico
import com.essaid.user.domain.model.MedicoHospitalario
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/** Catálogo local de nombres de hospitales para garantizar que siempre se muestren aunque el backend no los envíe. */
private val HospitalNombreMapper = mapOf(
    "HOSPITAL-1" to "Hospital Nacional Arzobispo Loayza",
    "HOSPITAL-2" to "Hospital Nacional Cayetano Heredia",
    "HOSPITAL-3" to "Hospital Nacional Dos de Mayo",
)

/** Reads the configured hospitals and each live service catalog through the mobile REST backend. */
class DjangoHospitalHttpDataSource(private val baseUrl: String) : HospitalDataSource, HospitalServicesDataSource {
    override suspend fun listarHospitales(token: String): List<Hospital> = withContext(Dispatchers.IO) {
        val json = JSONObject(request("/api/paciente/hospitales/", token))
        val hospitals = json.optJSONArray("hospitals") ?: return@withContext emptyList()
        buildList {
            for (index in 0 until hospitals.length()) {
                val item = hospitals.optJSONObject(index) ?: continue
                val id = item.optString("id")
                if (id !in hospitalIds) continue
                // Usa el nombre del backend si viene; si no, mapea localmente al nombre de la base de datos.
                val nombreBackend = item.optString("name", "")
                val nombre = if (nombreBackend.isNotBlank()) nombreBackend else HospitalNombreMapper[id] ?: id
                add(Hospital(
                    id = androidId(id),
                    nombre = nombre,
                    direccion = "",
                    region = "",
                    telefono = "",
                    activo = item.optString("status") == "AVAILABLE",
                ))
            }
        }
    }

    override suspend fun listarServicios(token: String, hospitalId: String): List<ServicioMedico> = withContext(Dispatchers.IO) {
        val code = hospitalCode(hospitalId)
        val json = JSONObject(request("/api/paciente/hospitales/$code/servicios/", token))
        val services = json.optJSONArray("services") ?: return@withContext emptyList()
        buildList {
            for (index in 0 until services.length()) {
                val item = services.optJSONObject(index) ?: continue
                if (item.optString("sourceHospital") != code || item.optString("code").isBlank()) continue
                val doctors = item.optJSONArray("doctors")
                val doctorOptions = buildList {
                    if (doctors != null) for (doctorIndex in 0 until doctors.length()) {
                        val doctor = doctors.optJSONObject(doctorIndex) ?: continue
                        val subject = doctor.optString("subject")
                        if (subject.isNotBlank()) add(MedicoHospitalario(subject, doctor.optString("name"), doctor.optString("specialty")))
                    }
                }
                add(ServicioMedico(
                    id = item.optString("code"),
                    hospitalId = androidId(code),
                    nombreServicio = item.optString("name", item.optString("code")),
                    descripcion = item.optString("description"),
                    costoReferencial = item.optDouble("price", 0.0),
                    disponible = item.optBoolean("active", false),
                    accessType = item.optString("accessType", "DIRECT"),
                    requiresAuthorization = item.optBoolean("authorizationRequired", false),
                    paymentMode = item.optString("paymentMode", "IN_PERSON"),
                    specialty = item.optString("specialty"),
                    doctors = doctorOptions,
                ))
            }
        }
    }

    override suspend fun actualizarDisponibilidadServicio(token: String, servicioId: String, disponible: Boolean): ServicioMedico {
        throw IOException("El backend móvil solo consulta el catálogo. Los cambios requieren el rol ADMIN_HOSPITAL en la API hospitalaria.")
    }

    suspend fun fetchAllPatients(token: String): List<Map<String, String>> = withContext(Dispatchers.IO) {
        val json = JSONObject(request("/api/medico/pacientes/todos/", token))
        val patientsJson = json.optJSONArray("patients")
        val patients = if (patientsJson != null) patientsJson.length() else 0
        buildList {
            for (i in 0 until patients) {
                val item = patientsJson?.getJSONObject(i) ?: continue
                val map = mutableMapOf<String, String>(
                    "id" to item.optString("id"),
                    "nombre" to item.optString("nombre", ""),
                    "apellido" to item.optString("apellido", ""),
                    "email" to item.optString("email", ""),
                    "sourceHospital" to item.optString("sourceHospital", ""),
                    "historial" to item.optString("historial", ""),
                    "ultimaAtencion" to item.optString("ultimaAtencion", ""),
                )
                add(map)
            }
        }
    }

    private fun request(path: String, token: String): String {
        val connection = (URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer ${SessionVault.validToken(token)}")
        }
        return try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) throw IOException("La API ESSAID respondió HTTP $status.")
            response
        } finally {
            connection.disconnect()
        }
    }

    private fun hospitalCode(id: String): String = when (id.uppercase()) {
        "H-001", "HOSPITAL-1" -> "HOSPITAL-1"
        "H-002", "HOSPITAL-2" -> "HOSPITAL-2"
        "H-003", "HOSPITAL-3" -> "HOSPITAL-3"
        else -> throw IllegalArgumentException("Hospital no reconocido.")
    }

    private fun androidId(id: String): String = when (id) {
        "HOSPITAL-1" -> "H-001"
        "HOSPITAL-2" -> "H-002"
        else -> "H-003"
    }

    private companion object {
        val hospitalIds = setOf("HOSPITAL-1", "HOSPITAL-2", "HOSPITAL-3")
    }
}
