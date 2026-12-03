package com.essaid.user.data.remote

import com.essaid.user.domain.model.BloqueHorario
import com.essaid.user.domain.model.CitaMedica
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class DjangoCitaHttpDataSource(private val baseUrl: String) : CitaDataSource {
    @Volatile override var appointmentsWarning:String?=null
        private set
    private data class SlotKey(val hospital: String, val serviceCode: String, val date: String, val time: String)
    private val slotIds = ConcurrentHashMap<SlotKey, Pair<Long, String>>()

    override suspend fun listarBloquesHorarios(token: String, hospitalId: String, fecha: String, serviceCode: String): List<BloqueHorario> = listarRango(token,hospitalId,fecha,fecha,serviceCode)
    override suspend fun listarRango(token:String,hospitalId:String,desde:String,hasta:String,serviceCode:String):List<BloqueHorario> = withContext(Dispatchers.IO) {
        val hospital = hospitalCode(hospitalId)
        val queryDate = URLEncoder.encode(desde, StandardCharsets.UTF_8)
        val queryEnd = URLEncoder.encode(hasta, StandardCharsets.UTF_8)
        val code = URLEncoder.encode(serviceCode, StandardCharsets.UTF_8)
        val body = request("GET", "/api/paciente/hospitales/$hospital/servicios/$code/disponibilidad/?desde=$queryDate&hasta=$queryEnd", token)
        val slots = JSONObject(body).optJSONArray("slots") ?: return@withContext emptyList()
        buildList {
            for (index in 0 until slots.length()) {
                val slot = slots.optJSONObject(index) ?: continue
                val start = slot.optString("start")
                val fecha = start.take(10)
                val time = start.substringAfter('T').take(5)
                val scheduleId = slot.optString("id").substringBefore(':').toLongOrNull() ?: continue
                val serviceCode = slot.optString("serviceCode", code)
                slotIds[SlotKey(hospital, serviceCode, fecha, time)] = scheduleId to serviceCode
                add(BloqueHorario(time,true,scheduleId,serviceCode,slot.optString("doctorSubject"),slot.optString("doctorName"),slot.optString("site"),slot.optString("room"),fecha))
            }
        }
    }

    override suspend fun reservarCita(token:String,pacienteId:String,hospitalId:String,fecha:String,hora:String,serviceCode:String):CitaMedica = reserve(token,pacienteId,hospitalId,fecha,hora,serviceCode,null,null)
    override suspend fun reservarSeleccion(token:String,pacienteId:String,hospitalId:String,fecha:String,hora:String,serviceCode:String,scheduleId:Long?,authorizationId:Long?):CitaMedica = reserve(token,pacienteId,hospitalId,fecha,hora,serviceCode,scheduleId,authorizationId)
    private suspend fun reserve(token:String,pacienteId:String,hospitalId:String,fecha:String,hora:String,serviceCode:String,scheduleId:Long?,authorizationId:Long?):CitaMedica = withContext(Dispatchers.IO) {
        val hospital = hospitalCode(hospitalId)
        val key = SlotKey(hospital, serviceCode, fecha, hora)
        val slot = scheduleId?.let { it to serviceCode } ?: slotIds[key] ?: run {
            listarBloquesHorarios(token, hospital, fecha, serviceCode)
            slotIds[key]
        } ?: throw IOException("El horario dejó de estar disponible. Actualiza los horarios.")
        val request = JSONObject().put("scheduleId", slot.first).put("serviceCode", slot.second)
            .put("startAt", "${fecha}T$hora:00").put("operationRef", UUID.randomUUID().toString())
        if(authorizationId!=null)request.put("authorizationId",authorizationId)
        val response = JSONObject(request("POST", "/api/paciente/hospitales/$hospital/citas/reservas/", token, request))
        val appointment = response.optJSONObject("appointment") ?: throw IOException("El backend devolvió una reserva incompleta.")
        val paymentMode = appointment.optString("paymentMode")
        val status = if (paymentMode == "UPFRONT") {
            val payment = JSONObject(request("POST", "/api/paciente/hospitales/$hospital/citas/${appointment.optString("id")}/pagos/simular/", token,
                JSONObject().put("operationRef", "payment-${UUID.randomUUID()}")))
            if (payment.optString("status") != "SIMULATED_APPROVED") throw IOException("El pago simulado no fue aprobado.")
            payment.optString("appointmentStatus").takeIf { it=="CONFIRMADA" } ?: throw IOException("El hospital no confirmó la cita tras el pago simulado.")
        } else when (appointment.optString("status")) {
            "CONFIRMADA" -> "CONFIRMADA"
            "RESERVADA_TEMPORALMENTE" -> if (paymentMode == "INSURANCE") "PENDIENTE_SEGURO" else "RESERVADA_TEMPORALMENTE"
            else -> appointment.optString("status", "ESTADO_DESCONOCIDO")
        }
        CitaMedica(
            id = "$hospital:${appointment.optString("id")}", pacienteId = pacienteId, hospitalId = hospital,
            fecha = fecha, hora = hora, estado = status,
        )
    }

    override suspend fun listarCitasPaciente(token: String, pacienteId: String): List<CitaMedica> = withContext(Dispatchers.IO) {
        appointmentsWarning=null
        val root = JSONObject(request("GET", "/api/paciente/citas/", token))
        if(root.optString("status")!="AVAILABLE")appointmentsWarning="Algunos hospitales no respondieron. Se muestran las citas de los hospitales disponibles; vuelve a actualizar."
        val hospitals = root.optJSONArray("hospitals") ?: return@withContext emptyList()
        buildList {
            for (i in 0 until hospitals.length()) {
                val hospital = hospitals.optJSONObject(i) ?: continue
                val code = hospital.optString("sourceHospital")
                val records = hospital.optJSONArray("appointments") ?: continue
                for (j in 0 until records.length()) {
                    val record = records.optJSONObject(j) ?: continue
                    val source = record
                    val start = source.optString("start")
                    if (start.length < 16) continue
                    val status = source.optString("status")
                    val sourceId = source.optString("id")
                    add(CitaMedica(
                        id = "$code:$sourceId", pacienteId = pacienteId, hospitalId = code,
                        fecha = start.substring(0, 10), hora = start.substring(11, 16), estado = status,
                        serviceCode = source.optString("serviceCode"), paymentMode = source.optString("paymentMode"),
                        price = source.optDouble("price", 0.0).takeIf { source.has("price") },
                        hospitalName = source.optString("hospitalName"),
                        serviceName = source.optString("serviceName"),
                        doctorName = source.optString("doctorName"),
                        currency = source.optString("currency", "PEN"),
                    ))
                }
            }
        }
    }

    override suspend fun cancelarCita(token: String, citaId: String, motivo: String): Boolean = withContext(Dispatchers.IO) {
        val hospital = citaId.substringBefore(':')
        val sourceId = citaId.substringAfter(':', "")
        if (hospital !in setOf("HOSPITAL-1", "HOSPITAL-2", "HOSPITAL-3") || sourceId.toLongOrNull() == null) return@withContext false
        request("POST", "/api/paciente/hospitales/$hospital/citas/$sourceId/cancelar/", token, JSONObject())
        true
    }

    private fun hospitalCode(id: String): String = when (id.uppercase()) {
        "H-001", "HOSPITAL-1" -> "HOSPITAL-1"
        "H-002", "HOSPITAL-2" -> "HOSPITAL-2"
        "H-003", "HOSPITAL-3" -> "HOSPITAL-3"
        else -> throw IllegalArgumentException("Hospital no reconocido.")
    }

    private fun request(method: String, path: String, token: String, body: JSONObject? = null): String {
        val connection = (URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 30_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Authorization", "Bearer ${SessionVault.validToken(token)}")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                outputStream.use { it.write(body.toString().toByteArray(StandardCharsets.UTF_8)) }
            }
        }
        return try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val error=runCatching{JSONObject(response)}.getOrNull()
                val errorCode = error?.optString("errorCode").orEmpty()
                val sourceHospital = error?.optString("sourceHospital").orEmpty()
                val hospitalName = when (sourceHospital) {
                    "HOSPITAL-1" -> "Loayza"
                    "HOSPITAL-2" -> "Cayetano Heredia"
                    "HOSPITAL-3" -> "Dos de Mayo"
                    else -> "hospital"
                }
                val explanation=when(errorCode){
                    "PATIENT_NOT_REGISTERED"->"Tu cuenta no tiene una ficha vinculada en este hospital. Solicita al hospital registrar o vincular tu identidad antes de reservar."
                    "SCHEDULE_NOT_FOUND"->"El horario ya no existe. Actualiza y selecciona otro."
                    "KEYCLOAK_EXCHANGE_REJECTED" -> "No se autorizó la consulta de agenda en $hospitalName (KEYCLOAK_EXCHANGE_REJECTED)."
                    "KEYCLOAK_TIMEOUT", "KEYCLOAK_UNAVAILABLE" -> "El servicio de identidad no respondió al consultar la agenda ($errorCode)."
                    "UPSTREAM_TIMEOUT", "UPSTREAM_UNAVAILABLE" -> "$hospitalName no respondió al consultar su agenda ($errorCode)."
                    "UPSTREAM_HTTP_ERROR" -> "$hospitalName rechazó la consulta de agenda (UPSTREAM_HTTP_ERROR)."
                    "UPSTREAM_CONTRACT_INVALID" -> "La respuesta de agenda de $hospitalName no tiene el formato esperado (UPSTREAM_CONTRACT_INVALID)."
                    "KEYCLOAK_SCOPE_MISSING", "KEYCLOAK_INVALID_DELEGATED_TOKEN", "KEYCLOAK_INVALID_RESPONSE" -> "La autorización para consultar $hospitalName no está completa ($errorCode)."
                    "HOSPITAL_URL_NOT_CONFIGURED" -> "Falta configurar el servicio de agenda de $hospitalName."
                    "INVALID_AVAILABILITY_REQUEST", "INVALID_DATE_RANGE" -> "La consulta de agenda contiene fechas o parámetros inválidos ($errorCode)."
                    in listOf("", "null") -> when(status){
                        404->"El hospital no encontró la ficha, horario o cita solicitada. Comprueba tu vinculación y actualiza la disponibilidad."
                        409->error?.optString("detail")?.takeIf{it.isNotBlank()}?:"El horario cambió o ya está ocupado. Actualiza la disponibilidad."
                        403->"El hospital no autorizó la operación. Revisa tu vinculación y la autorización médica si el servicio la requiere."
                        else->"No se pudo completar la operación (HTTP $status)."
                    }
                    else -> "No se pudo consultar la agenda ($errorCode)."
                }
                throw IOException(explanation)
            }
            response
        } finally {
            connection.disconnect()
        }
    }
}
