package com.essaid.user.data.remote
import com.essaid.user.domain.model.AttendingDoctor
import com.essaid.user.domain.model.CreateAtencionRequest
import com.essaid.user.domain.model.PatientAtencion
import com.essaid.user.domain.model.PatientAtencionesOutcome
import com.essaid.user.domain.model.PatientAtencionesResponse
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class MockPatientAtencionesDataSource : PatientAtencionesDataSource {
    private val mockAtenciones = mutableListOf(
        PatientAtencion(
            id = 101L,
            patientId = 3L,
            medico = AttendingDoctor(id = 7L, nombre = "Dra. María", apellido = "González"),
            fechaAtencion = "2026-03-01T10:30:00Z",
            motivoConsulta = "Control general y seguimiento de presión arterial.",
            presionArterial = "120/80",
            frecuenciaCardiaca = 72,
            temperatura = "36.5",
            saturacionO2 = 98,
            pesoKg = "68.5",
            tallaCm = "170.0",
            diagnostico = "Hipertensión arterial esencial controlada.",
            codigoCie10 = "I10",
            tratamiento = "Continuar con dieta baja en sodio y control diario de presión.",
            notas = "Paciente refiere sentirse bien sin efectos secundarios.",
            creadoEn = "2026-03-01T11:00:00Z",
        ),
        PatientAtencion(
            id = 102L,
            patientId = 3L,
            medico = AttendingDoctor(id = 7L, nombre = "Dra. María", apellido = "González"),
            fechaAtencion = "2026-02-15T09:00:00Z",
            motivoConsulta = "Tos persistente y dolor de garganta.",
            presionArterial = "118/76",
            frecuenciaCardiaca = 80,
            temperatura = "37.2",
            saturacionO2 = 97,
            pesoKg = "68.0",
            tallaCm = "170.0",
            diagnostico = "Faringitis aguda.",
            codigoCie10 = "J02.9",
            tratamiento = "Paracetamol 500mg cada 8 horas por 3 días. Abundantes líquidos.",
            notas = "Amígdalas hiperémicas sin exudado purulento.",
            creadoEn = "2026-02-15T09:30:00Z",
        ),
    )

    override suspend fun getAtenciones(
        token: String,
        patientId: Long,
        desde: String?,
        hasta: String?,
        page: Int,
    ): PatientAtencionesOutcome {
        if (token.isBlank() || token == "invalid-token") {
            return PatientAtencionesOutcome.Unauthorized
        }
        if (token == "forbidden-token") {
            return PatientAtencionesOutcome.Forbidden
        }
        if (patientId <= 0) {
            return PatientAtencionesOutcome.NotFound
        }

        var filtered = mockAtenciones.filter { it.patientId == patientId }
        desde?.takeIf { it.isNotBlank() }?.let { d ->
            filtered = filtered.filter { it.fechaAtencion.take(10) >= d }
        }
        hasta?.takeIf { it.isNotBlank() }?.let { h ->
            filtered = filtered.filter { it.fechaAtencion.take(10) <= h }
        }

        val response = PatientAtencionesResponse(
            count = filtered.size,
            next = null,
            previous = null,
            results = filtered,
        )
        return PatientAtencionesOutcome.Success(response)
    }

    override suspend fun createAtencion(
        token: String,
        patientId: Long,
        request: CreateAtencionRequest,
    ): PatientAtencionesOutcome {
        if (token.isBlank() || token == "invalid-token") {
            return PatientAtencionesOutcome.Unauthorized
        }
        if (token == "forbidden-token") {
            return PatientAtencionesOutcome.Forbidden
        }
        if (patientId <= 0) {
            return PatientAtencionesOutcome.NotFound
        }

        val created = PatientAtencion(
            id = (mockAtenciones.maxOfOrNull { it.id } ?: 100L) + 1L,
            patientId = patientId,
            medico = AttendingDoctor(id = 7L, nombre = "Dra. María", apellido = "González"),
            fechaAtencion = request.fechaAtencion ?: "2026-03-31T12:00:00Z",
            motivoConsulta = request.motivoConsulta,
            presionArterial = request.presionArterial?.takeIf(String::isNotBlank),
            frecuenciaCardiaca = request.frecuenciaCardiaca,
            temperatura = request.temperatura?.takeIf(String::isNotBlank),
            saturacionO2 = request.saturacionO2,
            pesoKg = request.pesoKg?.takeIf(String::isNotBlank),
            tallaCm = request.tallaCm?.takeIf(String::isNotBlank),
            diagnostico = request.diagnostico,
            codigoCie10 = request.codigoCie10?.takeIf(String::isNotBlank),
            tratamiento = request.tratamiento,
            notas = request.notas?.takeIf(String::isNotBlank),
            creadoEn = "2026-03-31T12:00:00Z",
        )
        mockAtenciones.add(0, created)
        return PatientAtencionesOutcome.CreateSuccess(created)
    }
}
