package com.essaid.user.presentation.citas

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.essaid.user.data.repository.CitaRepository
import com.essaid.user.domain.model.BloqueHorario
import com.essaid.user.domain.model.MisCitasOutcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.net.SocketTimeoutException

data class CitasUiState(
    val bloques: List<BloqueHorario> = emptyList(),
    val misCitas: MisCitasOutcome = MisCitasOutcome.Empty,
    val isLoading: Boolean = false,
    val message: String? = null,
    val successMessage: String? = null,
    val reservationVersion: Int = 0
)

class CitasViewModel(
    private val repository: CitaRepository
) : ViewModel() {
    private var availabilityJob:kotlinx.coroutines.Job?=null
    private var appointmentsJob:kotlinx.coroutines.Job?=null
    fun cargarDisponibilidad(token:String,hospital:String,servicio:String){
        availabilityJob?.cancel()
        _uiState.value=_uiState.value.copy(bloques=emptyList(),message=null,isLoading=false)
        if(servicio.isBlank())return
        availabilityJob=viewModelScope.launch{
            _uiState.value=_uiState.value.copy(isLoading=true)
            try{val slots=repository.disponibilidad(token,hospital,servicio);_uiState.value=_uiState.value.copy(bloques=slots,isLoading=false)}
            catch(e:kotlinx.coroutines.CancellationException){throw e}
            catch(e:Exception){
                val message=if(e is SocketTimeoutException)"La consulta de horarios tardó demasiado. Comprueba tu conexión y vuelve a intentarlo."
                else e.message?.takeIf{it.isNotBlank()&&it!="timeout"}?:"No se pudo consultar la agenda del hospital. Intenta actualizar."
                _uiState.value=_uiState.value.copy(isLoading=false,message=message)
            }
        }
    }

    private val _uiState = MutableStateFlow(CitasUiState())
    val uiState: StateFlow<CitasUiState> = _uiState.asStateFlow()

    fun cargarBloques(token: String, hospitalId: String, fecha: String, serviceCode: String = "CONS-GEN") {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            val lista = repository.obtenerBloquesHorarios(token, hospitalId, fecha, serviceCode)
            _uiState.value = _uiState.value.copy(bloques = lista, isLoading = false)
        }
    }

    fun reservarCita(token: String, pacienteId: String, hospitalId: String, fecha: String, hora: String, serviceCode: String = "CONS-GEN",scheduleId:Long?=null,authorizationId:Long?=null) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, message = null, successMessage = null)
            val result = repository.reservarCita(token, pacienteId, hospitalId, fecha, hora, serviceCode,scheduleId,authorizationId)
            if (result.isSuccess) {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    successMessage = "¡Cita reservada con éxito para el $fecha a las $hora!",
                    reservationVersion = _uiState.value.reservationVersion + 1
                )
                cargarMisCitas(token, pacienteId)
            } else {
                _uiState.value = _uiState.value.copy(
                    isLoading = false,
                    message = result.exceptionOrNull()?.message ?: "Error al reservar la cita"
                )
            }
        }
    }

    fun cargarMisCitas(token: String, pacienteId: String) {
        appointmentsJob?.cancel()
        appointmentsJob=viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            val outcome = repository.obtenerCitasPaciente(token, pacienteId)
            if(kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]?.isActive!=true)return@launch
            _uiState.value = _uiState.value.copy(misCitas = outcome, isLoading = false)
        }
    }

    fun cancelarCita(token: String, citaId: String, motivo: String, pacienteId: String) {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true)
            val success = repository.cancelarCita(token, citaId, motivo)
            if (success) {
                _uiState.value = _uiState.value.copy(
                    successMessage = "Cita cancelada correctamente."
                )
                cargarMisCitas(token, pacienteId)
            } else {
                _uiState.value = _uiState.value.copy(
                    message = "No se pudo cancelar la cita."
                )
            }
            _uiState.value = _uiState.value.copy(isLoading = false)
        }
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(message = null, successMessage = null)
    }
}
