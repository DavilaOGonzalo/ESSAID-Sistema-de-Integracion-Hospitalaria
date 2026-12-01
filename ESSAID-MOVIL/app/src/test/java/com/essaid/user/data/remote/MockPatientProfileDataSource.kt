package com.essaid.user.data.remote
import com.essaid.user.domain.model.MedicalPatientInfo
import com.essaid.user.domain.model.PatientProfile
import com.essaid.user.domain.model.PatientProfileOutcome
import com.essaid.user.domain.model.PatientProfileUpdateForm
import com.essaid.user.domain.model.PatientProfileUpdateOutcome
import com.essaid.user.domain.model.PersonalPatientInfo
import com.essaid.user.domain.validation.ProfileUpdateValidator
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class MockPatientProfileDataSource : PatientProfileDataSource {
    override suspend fun getProfile(token: String): PatientProfileOutcome {
        if (token.isBlank() || token == "invalid-token") {
            return PatientProfileOutcome.Unauthorized()
        }
        val profile = PatientProfile(
            personal = PersonalPatientInfo(
                id = 3L,
                email = "paciente.prueba@tecsup.edu.pe",
                nombre = "Juan Carlos",
                apellido = "Pérez Gómez",
                tipoDocumento = "DNI",
                numeroDocumento = "88000000",
                celular = "987654321",
                fechaNacimiento = "15/05/2000",
                genero = "Masculino"
            ),
            medical = MedicalPatientInfo(
                tipoSangre = "O+",
                alergias = emptyList(),
                condicionesCronicas = listOf("Ninguna registrada"),
                medicamentosActuales = listOf("Ninguno"),
                contactoEmergenciaNombre = "Marisol Pérez",
                contactoEmergenciaTelefono = "912345678",
                observacionesMedicas = "Datos ficticios para visualizar la ficha; confirmar con la persona durante la atención.",
                ultimaActualizacion = "2026-03-01"
            )
        )
        return PatientProfileOutcome.Success(profile)
    }

    override suspend fun updateProfile(token: String, form: PatientProfileUpdateForm): PatientProfileUpdateOutcome {
        if (token.isBlank() || token == "invalid-token") {
            return PatientProfileUpdateOutcome.Unauthorized()
        }
        val errors = ProfileUpdateValidator.validate(form)
        if (errors.isNotEmpty()) {
            return PatientProfileUpdateOutcome.ValidationError(fieldErrors = errors)
        }
        val updatedProfile = PatientProfile(
            personal = PersonalPatientInfo(
                id = 3L,
                email = "paciente.prueba@tecsup.edu.pe",
                nombre = "Juan Carlos",
                apellido = "Pérez Gómez",
                tipoDocumento = "DNI",
                numeroDocumento = "88000000",
                celular = form.celular.trim(),
                fechaNacimiento = "15/05/2000",
                genero = "Masculino"
            ),
            medical = MedicalPatientInfo(
                tipoSangre = "O+",
                alergias = emptyList(),
                condicionesCronicas = emptyList(),
                medicamentosActuales = emptyList(),
                contactoEmergenciaNombre = form.contactoEmergenciaNombre.ifBlank { null },
                contactoEmergenciaTelefono = form.contactoEmergenciaTelefono.ifBlank { null },
                observacionesMedicas = null,
                ultimaActualizacion = "2026-03-02"
            )
        )
        return PatientProfileUpdateOutcome.Success(updatedProfile)
    }
}
