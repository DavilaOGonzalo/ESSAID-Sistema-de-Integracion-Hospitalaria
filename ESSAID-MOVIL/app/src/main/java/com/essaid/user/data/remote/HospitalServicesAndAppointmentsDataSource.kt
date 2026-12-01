package com.essaid.user.data.remote

import com.essaid.user.domain.model.BloqueHorario
import com.essaid.user.domain.model.CitaMedica
import com.essaid.user.domain.model.ServicioMedico
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface HospitalServicesDataSource {
    suspend fun listarServicios(token: String, hospitalId: String): List<ServicioMedico>
    suspend fun actualizarDisponibilidadServicio(token: String, servicioId: String, disponible: Boolean): ServicioMedico
}

interface CitaDataSource {
    val appointmentsWarning:String? get()=null
    suspend fun listarRango(token:String,hospitalId:String,desde:String,hasta:String,serviceCode:String):List<BloqueHorario> = listarBloquesHorarios(token,hospitalId,desde,serviceCode)
    suspend fun reservarSeleccion(token:String,pacienteId:String,hospitalId:String,fecha:String,hora:String,serviceCode:String,scheduleId:Long?,authorizationId:Long?):CitaMedica = reservarCita(token,pacienteId,hospitalId,fecha,hora,serviceCode)
    suspend fun listarBloquesHorarios(token: String, hospitalId: String, fecha: String, serviceCode: String = "CONS-GEN"): List<BloqueHorario>
    suspend fun reservarCita(token: String, pacienteId: String, hospitalId: String, fecha: String, hora: String, serviceCode: String = "CONS-GEN"): CitaMedica
    suspend fun listarCitasPaciente(token: String, pacienteId: String): List<CitaMedica>
    suspend fun cancelarCita(token: String, citaId: String, motivo: String): Boolean
}
