package com.essaid.user.data.repository

import com.essaid.user.data.remote.CitaDataSource
import com.essaid.user.domain.model.BloqueHorario
import com.essaid.user.domain.model.CitaMedica
import com.essaid.user.domain.model.MisCitasOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class CitaRepository(private val dataSource: CitaDataSource) {
    suspend fun disponibilidad(token:String,hospital:String,servicio:String):List<BloqueHorario> {
        val today=java.time.LocalDate.now()
        return dataSource.listarRango(token,hospital,today.toString(),today.plusDays(90).toString(),servicio)
    }

    suspend fun obtenerBloquesHorarios(token: String, hospitalId: String, fecha: String, serviceCode: String = "CONS-GEN"): List<BloqueHorario> = withContext(Dispatchers.IO) {
        try {
            dataSource.listarBloquesHorarios(token, hospitalId, fecha, serviceCode)
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun reservarCita(token: String, pacienteId: String, hospitalId: String, fecha: String, hora: String, serviceCode: String = "CONS-GEN",scheduleId:Long?=null,authorizationId:Long?=null): Result<CitaMedica> = withContext(Dispatchers.IO) {
        try {
            Result.success(dataSource.reservarSeleccion(token, pacienteId, hospitalId, fecha, hora, serviceCode,scheduleId,authorizationId))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun obtenerCitasPaciente(token: String, pacienteId: String): MisCitasOutcome = withContext(Dispatchers.IO) {
        try {
            val lista = dataSource.listarCitasPaciente(token, pacienteId)
            if (lista.isEmpty()&&dataSource.appointmentsWarning!=null) MisCitasOutcome.Error(dataSource.appointmentsWarning!!)
            else if(lista.isEmpty()) MisCitasOutcome.Empty else MisCitasOutcome.Success(lista,dataSource.appointmentsWarning)
        } catch (_: Exception) {
            MisCitasOutcome.Error("No se pudieron consultar las citas. Comprueba la conexión y actualiza.")
        }
    }

    suspend fun cancelarCita(token: String, citaId: String, motivo: String): Boolean = withContext(Dispatchers.IO) {
        try {
            dataSource.cancelarCita(token, citaId, motivo)
        } catch (_: Exception) {
            false
        }
    }
}
