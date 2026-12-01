package com.essaid.user.domain.validation

import com.essaid.user.domain.model.PasswordChangeField

/** Client-side pre-checks; Django remains the authority through AUTH_PASSWORD_VALIDATORS. */
data class MedicalPasswordForm(
    val email: String = "",
    val temporaryPassword: String = "",
    val newPassword: String = "",
    val confirmPassword: String = "",
)

object MedicalPasswordValidator {
    const val MIN_LENGTH = 8

    fun validate(form: MedicalPasswordForm): Map<String, String> {
        val errors = linkedMapOf<String, String>()
        when {
            form.temporaryPassword.isEmpty() ->
                errors[PasswordChangeField.TemporaryPassword.wireName] = "Ingresa la contraseña temporal."
        }
        when {
            form.newPassword.isEmpty() ->
                errors[PasswordChangeField.NewPassword.wireName] = "Ingresa la nueva contraseña."
            form.newPassword.length < MIN_LENGTH ->
                errors[PasswordChangeField.NewPassword.wireName] =
                    "La nueva contraseña debe tener al menos $MIN_LENGTH caracteres."
            form.newPassword == form.temporaryPassword ->
                errors[PasswordChangeField.NewPassword.wireName] =
                    "Elige una contraseña diferente a la temporal."
        }
        when {
            form.confirmPassword.isEmpty() ->
                errors[PasswordChangeField.ConfirmPassword.wireName] = "Confirma la nueva contraseña."
            form.confirmPassword != form.newPassword ->
                errors[PasswordChangeField.ConfirmPassword.wireName] = "Las contraseñas no coinciden."
        }
        return errors
    }
}
