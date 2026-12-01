package com.essaid.user.presentation.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.essaid.user.data.repository.DoctorProfileRepository
import com.essaid.user.domain.model.DoctorProfile
import com.essaid.user.domain.model.DoctorProfileOutcome
import com.essaid.user.domain.model.DoctorProfileUpdateForm
import com.essaid.user.domain.model.DoctorProfileUpdateOutcome
import com.essaid.user.domain.validation.DoctorProfileValidator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DoctorProfileUiState(
    val isLoading: Boolean = false,
    val isUpdating: Boolean = false,
    val isEditing: Boolean = false,
    val profile: DoctorProfile? = null,
    val errorMessage: String? = null,
    val successMessage: String? = null,
    val fieldErrors: Map<String, String> = emptyMap(),
    val form: DoctorProfileUpdateForm = DoctorProfileUpdateForm(),
)

class DoctorProfileViewModel(private val repository: DoctorProfileRepository) : ViewModel() {
    private val _uiState = MutableStateFlow(DoctorProfileUiState())
    val uiState: StateFlow<DoctorProfileUiState> = _uiState.asStateFlow()

    fun loadProfile(token: String) {
        if (token.isBlank()) {
            _uiState.update { it.copy(errorMessage = "No hay una sesión válida para consultar el perfil.") }
            return
        }
        _uiState.update { it.copy(isLoading = true, errorMessage = null) }
        viewModelScope.launch {
            when (val outcome = repository.getProfile(token)) {
                is DoctorProfileOutcome.Success -> _uiState.update {
                    it.copy(isLoading = false, profile = outcome.profile, errorMessage = null)
                }
                is DoctorProfileOutcome.Error -> _uiState.update {
                    it.copy(isLoading = false, profile = null, errorMessage = outcome.message)
                }
            }
        }
    }

    fun startEditing() {
        _uiState.value.profile?.let { profile ->
            _uiState.update {
                val personal = profile.personal
                val professional = profile.professional
                it.copy(isEditing = true, errorMessage = null, successMessage = null, fieldErrors = emptyMap(),
                    form = DoctorProfileUpdateForm(
                        nombre = personal.nombre, apellido = personal.apellido, email = personal.email,
                        celular = personal.celular, fechaNacimiento = professional.fechaNacimiento,
                        genero = professional.genero, especialidad = professional.especialidad,
                        direccion = professional.direccion,
                        identificacionComplementaria = professional.identificacionComplementaria,
                        cmp = professional.cmp,
                    ))
            }
        }
    }

    fun cancelEditing() = _uiState.update { it.copy(isEditing = false, fieldErrors = emptyMap(), errorMessage = null) }
    fun updateForm(transform: (DoctorProfileUpdateForm) -> DoctorProfileUpdateForm) = _uiState.update {
        it.copy(form = transform(it.form), fieldErrors = it.fieldErrors - "general", errorMessage = null)
    }

    fun save(token: String) {
        val current = _uiState.value.form
        val form = current.copy(nombre = current.nombre.trim(), apellido = current.apellido.trim(),
            email = current.email.trim(), celular = current.celular.trim(), direccion = current.direccion.trim(),
            identificacionComplementaria = current.identificacionComplementaria.trim())
        val errors = DoctorProfileValidator.validate(form)
        if (errors.isNotEmpty()) {
            _uiState.update { it.copy(fieldErrors = errors, errorMessage = "Corrige los campos señalados.") }
            return
        }
        if (token.isBlank()) {
            _uiState.update { it.copy(errorMessage = "No hay una sesión válida para guardar los cambios.") }
            return
        }
        _uiState.update { it.copy(isUpdating = true, errorMessage = null, fieldErrors = emptyMap()) }
        viewModelScope.launch {
            when (val outcome = repository.updateProfile(token, form)) {
                is DoctorProfileUpdateOutcome.Success -> _uiState.update {
                    it.copy(isUpdating = false, isEditing = false, profile = outcome.profile,
                        successMessage = "Tu cuenta y perfil profesional se actualizaron.", errorMessage = null)
                }
                is DoctorProfileUpdateOutcome.ValidationError -> _uiState.update {
                    it.copy(isUpdating = false, errorMessage = outcome.message, fieldErrors = outcome.fields)
                }
                is DoctorProfileUpdateOutcome.Error -> _uiState.update {
                    it.copy(isUpdating = false, errorMessage = outcome.message,
                        isEditing = if (outcome.unauthorized) false else it.isEditing)
                }
            }
        }
    }
}
