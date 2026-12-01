package com.essaid.user.presentation.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.essaid.user.data.repository.UserLoginRepository
import com.essaid.user.domain.model.LoginField
import com.essaid.user.domain.model.LoginForm
import com.essaid.user.domain.model.LoginOutcome
import com.essaid.user.domain.model.MedicalPasswordChangeRequest
import com.essaid.user.domain.model.PasswordChangeField
import com.essaid.user.domain.model.TemporaryPasswordChangeOutcome
import com.essaid.user.domain.validation.LoginValidator
import com.essaid.user.domain.validation.MedicalPasswordForm
import com.essaid.user.domain.validation.MedicalPasswordValidator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LoginStatus {
    Idle,
    Loading,
    Success,
    ValidationError,
    InvalidCredentials,
    InactiveAccount,
    PasswordChangeRequired,
    Error,
}

data class PasswordChangeUiState(
    val form: MedicalPasswordForm = MedicalPasswordForm(),
    val fieldErrors: Map<String, String> = emptyMap(),
    val isSubmitting: Boolean = false,
    val message: String? = null,
) {
    fun errorFor(field: PasswordChangeField): String? = fieldErrors[field.wireName]
}

data class LoginUiState(
    val form: LoginForm = LoginForm(),
    val fieldErrors: Map<String, String> = emptyMap(),
    val status: LoginStatus = LoginStatus.Idle,
    val message: String? = null,
    /** Non-null only while the doctor must rotate a temporary credential. */
    val passwordChange: PasswordChangeUiState? = null,
) {
    val isLoading: Boolean
        get() = status == LoginStatus.Loading

    fun errorFor(field: LoginField): String? = fieldErrors[field.wireName]
}

class LoginViewModel(
    private val repository: UserLoginRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    fun onEmailChanged(value: String) = updateForm(LoginField.Email) {
        it.copy(email = value)
    }

    fun onPasswordChanged(value: String) = updateForm(LoginField.Password) {
        it.copy(password = value)
    }

    fun submit(expectedRole: String) {
        val current = _uiState.value
        if (current.isLoading) return

        val validationErrors = LoginValidator.validate(current.form)
        if (validationErrors.isNotEmpty()) {
            _uiState.value = current.copy(
                fieldErrors = validationErrors,
                status = LoginStatus.ValidationError,
                message = "Revisa los campos ingresados.",
            )
            return
        }

        val request = current.form.toRequest()
        // Clear password from form state after creating request to prevent plain text persistence
        _uiState.value = current.copy(
            form = current.form.copy(password = ""),
            fieldErrors = emptyMap(),
            status = LoginStatus.Loading,
            message = null,
        )

        viewModelScope.launch {
            when (val outcome = repository.login(request, expectedRole)) {
                is LoginOutcome.Success -> _uiState.update {
                    LoginUiState(
                        status = LoginStatus.Success,
                        message = outcome.message,
                    )
                }

                is LoginOutcome.InvalidCredentials -> _uiState.update {
                    it.copy(
                        status = LoginStatus.InvalidCredentials,
                        message = outcome.message,
                    )
                }

                is LoginOutcome.InactiveAccount -> _uiState.update {
                    it.copy(
                        status = LoginStatus.InactiveAccount,
                        message = outcome.message,
                    )
                }

                is LoginOutcome.RoleMismatch -> _uiState.update {
                    it.copy(status = LoginStatus.Error, message = outcome.message)
                }

                is LoginOutcome.PasswordChangeRequired -> _uiState.update { state ->
                    state.copy(
                        fieldErrors = emptyMap(),
                        status = LoginStatus.PasswordChangeRequired,
                        message = null,
                        passwordChange = PasswordChangeUiState(
                            form = MedicalPasswordForm(
                                email = outcome.email.ifBlank { request.email },
                                temporaryPassword = outcome.temporaryPassword,
                            ),
                        ),
                    )
                }

                is LoginOutcome.ValidationError -> _uiState.update {
                    it.copy(
                        fieldErrors = flattenErrors(outcome.errors),
                        status = LoginStatus.ValidationError,
                        message = outcome.detail,
                    )
                }

                is LoginOutcome.NetworkError -> _uiState.update {
                    it.copy(status = LoginStatus.Error, message = outcome.message)
                }

                is LoginOutcome.ServerError -> _uiState.update {
                    it.copy(status = LoginStatus.Error, message = outcome.message)
                }
            }
        }
    }

    fun showRoleMismatch(expectedRole: String) {
        val requested = if (expectedRole == "medico") "médico" else "paciente"
        _uiState.update { it.copy(status = LoginStatus.Error, message = "Esta cuenta no tiene el rol de $requested. Selecciona el espacio correspondiente.") }
    }

    fun onTemporaryPasswordChanged(value: String) = updatePasswordChangeForm(
        PasswordChangeField.TemporaryPassword,
    ) { it.copy(temporaryPassword = value) }

    fun onNewPasswordChanged(value: String) = updatePasswordChangeForm(
        PasswordChangeField.NewPassword,
    ) { it.copy(newPassword = value) }

    fun onConfirmPasswordChanged(value: String) = updatePasswordChangeForm(
        PasswordChangeField.ConfirmPassword,
    ) { it.copy(confirmPassword = value) }

    fun submitTemporaryPasswordChange() {
        val change = _uiState.value.passwordChange ?: return
        if (change.isSubmitting) return

        val validationErrors = MedicalPasswordValidator.validate(change.form)
        if (validationErrors.isNotEmpty()) {
            updatePasswordChange {
                it.copy(
                    fieldErrors = validationErrors,
                    message = "Revisa los campos ingresados.",
                )
            }
            return
        }

        val request = MedicalPasswordChangeRequest(
            email = change.form.email.trim(),
            temporaryPassword = change.form.temporaryPassword,
            newPassword = change.form.newPassword,
        )
        updatePasswordChange {
            it.copy(isSubmitting = true, fieldErrors = emptyMap(), message = null)
        }

        viewModelScope.launch {
            when (val outcome = repository.changeTemporaryPassword(request)) {
                is TemporaryPasswordChangeOutcome.Success -> {
                    // The repository has already stored the new session.
                    _uiState.value = LoginUiState(status = LoginStatus.Success)
                }

                is TemporaryPasswordChangeOutcome.Changed -> {
                    _uiState.value = LoginUiState(
                        form = LoginForm(email = request.email),
                        status = LoginStatus.Idle,
                        message = outcome.message,
                    )
                }

                is TemporaryPasswordChangeOutcome.InvalidCredentials -> updatePasswordChange {
                    it.copy(
                        isSubmitting = false,
                        message = outcome.message,
                        fieldErrors = mapOf(
                            PasswordChangeField.TemporaryPassword.wireName to outcome.message,
                        ),
                    )
                }

                is TemporaryPasswordChangeOutcome.NotPending -> {
                    _uiState.value = LoginUiState(
                        form = LoginForm(email = request.email),
                        status = LoginStatus.Idle,
                        message = outcome.message,
                    )
                }

                is TemporaryPasswordChangeOutcome.ValidationError -> updatePasswordChange {
                    it.copy(isSubmitting = false, message = outcome.message)
                }

                is TemporaryPasswordChangeOutcome.TooManyAttempts -> updatePasswordChange {
                    it.copy(isSubmitting = false, message = outcome.message)
                }

                is TemporaryPasswordChangeOutcome.NetworkError -> updatePasswordChange {
                    it.copy(isSubmitting = false, message = outcome.message)
                }

                is TemporaryPasswordChangeOutcome.ServerError -> updatePasswordChange {
                    it.copy(isSubmitting = false, message = outcome.message)
                }
            }
        }
    }

    fun cancelTemporaryPasswordChange() {
        val email = _uiState.value.passwordChange?.form?.email ?: _uiState.value.form.email
        _uiState.value = LoginUiState(form = LoginForm(email = email))
    }

    suspend fun logout() {
        viewModelScope.launch {
            repository.logout()
        }
        _uiState.value = LoginUiState()
    }

    private fun updateForm(
        field: LoginField,
        update: (LoginForm) -> LoginForm,
    ) {
        _uiState.update { state ->
            val errors = state.fieldErrors.toMutableMap().apply {
                remove(field.wireName)
            }
            state.copy(
                form = update(state.form),
                fieldErrors = errors,
                status = LoginStatus.Idle,
                message = null,
            )
        }
    }

    private fun updatePasswordChangeForm(
        field: PasswordChangeField,
        update: (MedicalPasswordForm) -> MedicalPasswordForm,
    ) {
        updatePasswordChange { change ->
            change.copy(
                form = update(change.form),
                fieldErrors = change.fieldErrors.toMutableMap().apply {
                    remove(field.wireName)
                },
                message = null,
            )
        }
    }

    private inline fun updatePasswordChange(
        transform: (PasswordChangeUiState) -> PasswordChangeUiState,
    ) {
        _uiState.update { state ->
            state.passwordChange?.let { change ->
                state.copy(passwordChange = transform(change))
            } ?: state
        }
    }

    private fun flattenErrors(errors: Map<String, List<String>>): Map<String, String> =
        errors.mapValues { (_, messages) -> messages.joinToString(" ") }
            .filterValues { it.isNotBlank() }

    class Factory(
        private val repository: UserLoginRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(LoginViewModel::class.java)) {
                return LoginViewModel(repository) as T
            }
            throw IllegalArgumentException("Unknown ViewModel: ${modelClass.name}")
        }
    }
}
