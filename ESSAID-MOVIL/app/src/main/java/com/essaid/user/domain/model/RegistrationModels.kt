package com.essaid.user.domain.model

import com.google.gson.annotations.SerializedName

data class RegistrationForm(
    val initialInfo: Map<String, String> = emptyMap(),
    val hospital: String = "",
    val hospitalConsent: Boolean = false,
    val nombre: String = "",
    val apellido: String = "",
    val email: String = "",
    val password1: String = "",
    val password2: String = "",
    val tipoDocumento: String = "",
    val numeroDocumento: String = "",
    val caracterVerificador: String = "",
    val fechaNacimiento: String = "",
    val celular: String = "",
    val terminosAceptados: Boolean = false,
    val tratamientoDatosAutorizado: Boolean = false,
) {
    fun toRequest(): UserRegistrationRequest = UserRegistrationRequest(
        sexo = initialInfo["sexo"].orEmpty().trim().lowercase(),
        direccion = initialInfo["direccion"].orEmpty().trim(),
        grupoSanguineo = initialInfo["grupo_sanguineo"].orEmpty().trim().uppercase(),
        alergiasDeclaradas = initialInfo["alergias_declaradas"].toItems(),
        antecedentesDeclarados = initialInfo["antecedentes_declarados"].toItems(),
        enfermedadesDeclaradas = initialInfo["enfermedades_declaradas"].toItems(),
        medicamentosDeclarados = initialInfo["medicamentos_declarados"].toItems(),
        contactoEmergencia = initialInfo["contacto_emergencia"].orEmpty().trim(),
        telefonoEmergencia = initialInfo["telefono_emergencia"].orEmpty().trim(),
        hospital = hospital,
        hospitalConsent = hospitalConsent,
        nombre = nombre.trim(),
        apellido = apellido.trim(),
        email = email.trim(),
        password1 = password1,
        password2 = password2,
        tipoDocumento = tipoDocumento,
        numeroDocumento = numeroDocumento.trim(),
        caracterVerificador = caracterVerificador.trim(),
        fechaNacimiento = fechaNacimiento.trim(),
        celular = celular.trim(),
        terminosAceptados = terminosAceptados,
        tratamientoDatosAutorizado = tratamientoDatosAutorizado,
    )
}

private fun String?.toItems(): List<String> = orEmpty().split(';').map(String::trim).filter(String::isNotBlank)

/** Request field names mirror the public USER registration contract. */
data class UserRegistrationRequest(
    @SerializedName("hospital") val hospital: String,
    @SerializedName("hospital_consent") val hospitalConsent: Boolean,
    @SerializedName("sexo") val sexo: String = "",
    @SerializedName("direccion") val direccion: String = "",
    @SerializedName("grupo_sanguineo") val grupoSanguineo: String = "",
    @SerializedName("alergias_declaradas") val alergiasDeclaradas: List<String> = emptyList(),
    @SerializedName("antecedentes_declarados") val antecedentesDeclarados: List<String> = emptyList(),
    @SerializedName("enfermedades_declaradas") val enfermedadesDeclaradas: List<String> = emptyList(),
    @SerializedName("medicamentos_declarados") val medicamentosDeclarados: List<String> = emptyList(),
    @SerializedName("contacto_emergencia") val contactoEmergencia: String = "",
    @SerializedName("telefono_emergencia") val telefonoEmergencia: String = "",
    @SerializedName("nombre") val nombre: String = "",
    @SerializedName("apellido") val apellido: String = "",
    @SerializedName("email")
    val email: String,
    @SerializedName("password1")
    val password1: String,
    @SerializedName("password2")
    val password2: String,
    @SerializedName("tipo_documento")
    val tipoDocumento: String,
    @SerializedName("numero_documento")
    val numeroDocumento: String,
    @SerializedName("caracter_verificador")
    val caracterVerificador: String,
    @SerializedName("fecha_nacimiento")
    val fechaNacimiento: String,
    @SerializedName("celular")
    val celular: String,
    @SerializedName("terminos_aceptados")
    val terminosAceptados: Boolean,
    @SerializedName("tratamiento_datos_autorizado")
    val tratamientoDatosAutorizado: Boolean,
)

data class RegisteredUser(
    val id: Long? = null,
    val email: String,
)

enum class RegistrationField(val wireName: String) {
    Hospital("hospital"),
    HospitalConsent("hospital_consent"),
    Nombre("nombre"),
    Apellido("apellido"),
    Email("email"),
    Password1("password1"),
    Password2("password2"),
    TipoDocumento("tipo_documento"),
    NumeroDocumento("numero_documento"),
    CaracterVerificador("caracter_verificador"),
    FechaNacimiento("fecha_nacimiento"),
    Celular("celular"),
    TerminosAceptados("terminos_aceptados"),
    TratamientoDatosAutorizado("tratamiento_datos_autorizado"),
    General("__all__"),
    ;

    companion object {
        fun fromWireName(name: String): RegistrationField =
            entries.firstOrNull { it.wireName == name } ?: General
    }
}

sealed interface RegistrationOutcome {
    data class Success(
        val message: String = "Tu cuenta se registró correctamente.",
        val user: RegisteredUser? = null,
    ) : RegistrationOutcome

    data class ValidationError(
        val errors: Map<String, List<String>>,
        val detail: String = "Revisa los datos enviados.",
    ) : RegistrationOutcome

    data class Duplicate(
        val errors: Map<String, List<String>>,
        val detail: String = "Ya existe una cuenta o documento con esos datos.",
    ) : RegistrationOutcome

    data class NetworkError(
        val message: String = "No se pudo conectar con EssAid. Revisa tu conexión e inténtalo de nuevo.",
    ) : RegistrationOutcome

    data class ServerError(
        val message: String = "EssAid no pudo completar el registro. Inténtalo nuevamente.",
        val statusCode: Int? = null,
    ) : RegistrationOutcome
}
