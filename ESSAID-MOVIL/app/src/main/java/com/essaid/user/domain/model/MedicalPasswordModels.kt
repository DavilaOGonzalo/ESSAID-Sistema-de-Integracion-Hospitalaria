package com.essaid.user.domain.model

/** Exact payload accepted by POST /api/auth/medical-password/change/. */
data class MedicalPasswordChangeRequest(
    val email: String,
    val temporaryPassword: String,
    val newPassword: String,
)

/** Result of the one-time temporary credential rotation in Django. */
sealed interface MedicalPasswordOutcome {
    data object Success : MedicalPasswordOutcome
    data object InvalidCredentials : MedicalPasswordOutcome
    data object NotPending : MedicalPasswordOutcome
    data object TooManyAttempts : MedicalPasswordOutcome
    data object NetworkError : MedicalPasswordOutcome
    data class ValidationError(val message: String) : MedicalPasswordOutcome
    data class ServerError(val statusCode: Int? = null) : MedicalPasswordOutcome
}

/**
 * Repository-level result. A successful rotation is followed by a fresh SimpleJWT login so the
 * doctor never has to type the new password twice. [Changed] is used when the rotation succeeded
 * but the automatic re-authentication did not, so the UI can send the user back to the login form.
 */
sealed interface TemporaryPasswordChangeOutcome {
    data class Success(val session: AuthSession) : TemporaryPasswordChangeOutcome
    data class Changed(val message: String) : TemporaryPasswordChangeOutcome
    data class InvalidCredentials(val message: String) : TemporaryPasswordChangeOutcome
    data class NotPending(val message: String) : TemporaryPasswordChangeOutcome
    data class ValidationError(val message: String) : TemporaryPasswordChangeOutcome
    data class TooManyAttempts(val message: String) : TemporaryPasswordChangeOutcome
    data class NetworkError(val message: String) : TemporaryPasswordChangeOutcome
    data class ServerError(
        val message: String,
        val statusCode: Int? = null,
    ) : TemporaryPasswordChangeOutcome
}

enum class PasswordChangeField(val wireName: String) {
    TemporaryPassword("temporaryPassword"),
    NewPassword("newPassword"),
    ConfirmPassword("confirmPassword"),
    General("__all__"),
}
