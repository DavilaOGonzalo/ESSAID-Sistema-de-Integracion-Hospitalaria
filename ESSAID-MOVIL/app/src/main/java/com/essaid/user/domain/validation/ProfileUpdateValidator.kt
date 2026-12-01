package com.essaid.user.domain.validation

import com.essaid.user.domain.model.PatientProfileUpdateForm

object ProfileUpdateValidator {
    private val phoneRegex = Regex("^9\\d{8}$")
    // Pure Kotlin keeps this validator testable on the JVM; android.util.Patterns is not mocked
    // in local unit tests and made every call fail with a NullPointerException.
    private val emailRegex = Regex("^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

    fun validate(form: PatientProfileUpdateForm): Map<String, String> {
        val errors = linkedMapOf<String, String>()

        val celularClean = form.celular.trim()
        when {
            celularClean.isEmpty() -> errors["celular"] = "El número de celular es obligatorio."
            !phoneRegex.matches(celularClean) -> errors["celular"] = "El celular debe tener 9 dígitos y empezar con 9."
        }

        if (form.nombre.trim().isEmpty()) errors["nombre"] = "El nombre es obligatorio."
        if (form.apellido.trim().isEmpty()) errors["apellido"] = "El apellido es obligatorio."
        if (!emailRegex.matches(form.email.trim())) errors["email"] = "Ingresa un correo válido."
        if (form.password.isNotEmpty() && form.password.length < 8) errors["password"] = "La contraseña debe tener al menos 8 caracteres."

        val telEmergencia = form.contactoEmergenciaTelefono.trim()
        if (telEmergencia.isNotEmpty() && !phoneRegex.matches(telEmergencia)) {
            errors["contactoEmergenciaTelefono"] = "El teléfono de emergencia debe tener 9 dígitos y empezar con 9."
        }

        return errors
    }
}
