package com.essaid.user.presentation.patienthistory

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.essaid.user.data.remote.FederatedRecordsOutcome
import com.essaid.user.data.repository.FederatedRecordsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FederatedRecordsUiState(
    val loading: Boolean = false,
    val outcome: FederatedRecordsOutcome? = null,
    val message: String? = null,
)

class FederatedRecordsViewModel(
    private val repository: FederatedRecordsRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(FederatedRecordsUiState())
    val uiState = _uiState.asStateFlow()

    fun load(token: String,force:Boolean=false) {
        if (token.isBlank() || _uiState.value.loading) return
        _uiState.update { it.copy(loading = true, message = null) }
        viewModelScope.launch {
            try {
                if(_uiState.value.outcome==null){
                    try{repository.cached(token)?.let{cached->_uiState.update{it.copy(outcome=cached)}}}catch(cancelled:CancellationException){throw cancelled}catch(_:Exception){ /* The live refresh below reports failures. */ }
                }
                val outcome = if(force)repository.forceRefresh(token) else repository.load(token)
                _uiState.value = FederatedRecordsUiState(outcome = outcome)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: SecurityException) {
                _uiState.value = FederatedRecordsUiState(message = error.message)
            } catch (_: Exception) {
                _uiState.update{it.copy(loading=false,message="No se pudo actualizar el expediente. Se conservan los últimos datos autorizados consultados.")}
            }
        }
    }
}
