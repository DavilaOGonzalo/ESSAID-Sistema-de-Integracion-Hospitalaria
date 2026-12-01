package com.essaid.user.domain.model

data class PersonalDoctorInfo(
    val nombre: String,
    val apellido: String,
    val email: String,
    val celular: String,
)

data class ProfessionalDoctorInfo(
    val cmp: String,
    val especialidad: String,
    val direccion: String,
    val fechaNacimiento: String,
    val genero: String,
    val identificacionComplementaria: String,
)

data class DoctorProfile(
    val personal: PersonalDoctorInfo,
    val professional: ProfessionalDoctorInfo,
)

data class DoctorProfileUpdateForm(
    val nombre: String = "",
    val apellido: String = "",
    val email: String = "",
    val celular: String = "",
    val fechaNacimiento: String = "",
    val genero: String = "",
    val especialidad: String = "",
    val direccion: String = "",
    val identificacionComplementaria: String = "",
    val password: String = "",
    val cmp: String = "",
)

sealed interface DoctorProfileOutcome {
    data class Success(val profile: DoctorProfile) : DoctorProfileOutcome
    data class Error(val message: String, val unauthorized: Boolean = false) : DoctorProfileOutcome
}

sealed interface DoctorProfileUpdateOutcome {
    data class Success(val profile: DoctorProfile) : DoctorProfileUpdateOutcome
    data class ValidationError(val message: String, val fields: Map<String, String> = emptyMap()) : DoctorProfileUpdateOutcome
    data class Error(val message: String, val unauthorized: Boolean = false) : DoctorProfileUpdateOutcome
}
