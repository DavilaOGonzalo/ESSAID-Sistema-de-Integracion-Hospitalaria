package com.essaid.user.domain.validation

import com.essaid.user.domain.model.DoctorProfileUpdateForm
import java.time.LocalDate

object DoctorProfileValidator {
    private val emailPattern = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
    private val peruvianMobile = Regex("^9\\d{8}$")

    fun validate(form: DoctorProfileUpdateForm, today: LocalDate = LocalDate.now()): Map<String, String> {
        val errors = linkedMapOf<String, String>()
        if (form.nombre.isBlank()) errors["nombre"] = "Ingresa tus nombres."
        if (form.apellido.isBlank()) errors["apellido"] = "Ingresa tus apellidos."
        if (!emailPattern.matches(form.email.trim())) errors["email"] = "Ingresa un correo válido."
        val phone = form.celular.filterNot(Char::isWhitespace).removePrefix("+51")
        if (!peruvianMobile.matches(phone)) errors["celular"] = "Ingresa un celular peruano de 9 dígitos que empiece en 9."
        val birthDate = runCatching { LocalDate.parse(form.fechaNacimiento) }.getOrNull()
        when {
            birthDate == null -> errors["fechaNacimiento"] = "Ingresa una fecha válida (AAAA-MM-DD)."
            birthDate.isAfter(today) -> errors["fechaNacimiento"] = "La fecha de nacimiento no puede ser futura."
        }
        if (form.genero !in setOf("femenino", "masculino", "otro", "no_especificado")) {
            errors["genero"] = "Selecciona una opción."
        }
        if (form.especialidad.isBlank()) errors["especialidad"] = "Selecciona una especialidad."
        if (form.password.isNotEmpty() && form.password.length < 8) errors["password"] = "La contraseña debe tener al menos 8 caracteres."
        return errors
    }
}
