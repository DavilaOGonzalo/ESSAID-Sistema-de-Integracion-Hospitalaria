package com.essaid.user.presentation.patientsearch

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.essaid.user.domain.model.PatientSearchResult
import com.essaid.user.presentation.patienthistory.PatientMedicalHistoryScreen
import com.essaid.user.presentation.patienthistory.PatientMedicalHistoryViewModel
import com.essaid.user.presentation.patienthistory.PatientAtencionesScreen
import com.essaid.user.presentation.patienthistory.PatientAtencionesViewModel
import com.essaid.user.ui.components.*

@Composable
fun PatientSearchScreen(
    viewModel: PatientSearchViewModel,
    medicalHistoryViewModel: PatientMedicalHistoryViewModel,
    atencionesViewModel: PatientAtencionesViewModel,
    token: String,
    isDemoMode: Boolean,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(token) {
        viewModel.setSessionToken(token)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenMasthead("Tu espacio profesional", "Cada paciente,\nuna historia.", "Busca pacientes de ESSAID. El expediente clínico requiere autorización vigente.")
        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::onQueryChanged,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("DNI o nombre/apellido") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
        )

        when (state.status) {
            PatientSearchStatus.Idle -> Text(
                text = if (state.query.isBlank()) "Cargando directorio de pacientes…"
                else "Buscando cuando termines de escribir…",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PatientSearchStatus.ValidationError -> StatusMessage(state.message)
            PatientSearchStatus.Loading -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                Text("Buscando pacientes…")
            }
            PatientSearchStatus.Success -> state.patients.forEach { patient ->
                PatientResultCard(patient, onClick = { viewModel.selectPatient(patient) })
            }
            PatientSearchStatus.Empty -> StatusMessage(if (state.query.isBlank()) "No hay pacientes registrados en el directorio." else "No se encontraron pacientes para esa búsqueda.")
            PatientSearchStatus.Unauthorized,
            PatientSearchStatus.Forbidden,
            PatientSearchStatus.NetworkError,
            PatientSearchStatus.ServerError -> {
                StatusMessage(state.message)
                Button(onClick = { viewModel.retry(token) }) {
                    Text("Reintentar")
                }
            }
        }
    }

    state.selectedPatient?.let { patient ->
        Dialog(
            onDismissRequest = viewModel::returnToResults,
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            BoxWithConstraints {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth(0.94f)
                        .widthIn(max = 560.dp)
                        .heightIn(max = maxHeight * 0.9f),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp,
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Expediente del paciente", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    "${patient.nombre} ${patient.apellido} · DNI: ${patient.dni ?: "No registrado"}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = viewModel::returnToResults) {
                                Icon(Icons.Default.Close, contentDescription = "Cerrar expediente")
                            }
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState())
                                .padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            PatientSummary(patient, isDemoMode)
                            if (patient.clinicalAccessGranted) {
                                PatientMedicalHistoryScreen(
                                    viewModel = medicalHistoryViewModel,
                                    token = token,
                                    patient = patient,
                                    isDemoMode = isDemoMode,
                                )
                                PatientAtencionesScreen(
                                    viewModel = atencionesViewModel,
                                    token = token,
                                    patient = patient,
                                    isDemoMode = isDemoMode,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PatientResultCard(patient: PatientSearchResult, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${patient.nombre} ${patient.apellido}",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Text("DNI: ${patient.dni ?: "No registrado"}", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun PatientSummary(patient: PatientSearchResult, isDemoMode: Boolean) {
    Text("Perfil del paciente", style = MaterialTheme.typography.titleLarge)
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PatientDetail("Nombre", "${patient.nombre} ${patient.apellido}")
            PatientDetail("DNI", patient.dni ?: "No registrado")
            PatientDetail("Fecha de nacimiento", patient.fechaNacimiento ?: "No registrado")
            PatientDetail("Sexo", patient.sexo ?: "No registrado")
            if (!patient.clinicalAccessGranted) {
                Text(
                    "La institución debe autorizar el acceso al expediente clínico de este paciente.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    if (patient.clinicalAccessGranted) {
        Spacer(Modifier.height(20.dp))
        Text(
            "Información Médica",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(8.dp))
        MedicalInfoCard("Tipo de Sangre", patient.tipoSangre?.takeIf(String::isNotBlank) ?: "No registrado")
        MedicalInfoCard("Alergias", patient.alergias.displayValue("Sin información registrada"))
        MedicalInfoCard("Condiciones Crónicas", patient.condicionesCronicas.displayValue("Sin información registrada"))
        MedicalInfoCard("Medicamentos Actuales", patient.medicamentosActuales.displayValue("Sin información registrada"))
        val emergencyContact = listOfNotNull(
            patient.contactoEmergencia?.takeIf(String::isNotBlank),
            patient.telefonoEmergencia?.takeIf(String::isNotBlank)?.let { "($it)" },
        ).joinToString(" ")
        MedicalInfoCard("Contacto de Emergencia", emergencyContact.ifBlank { "No registrado" })
        MedicalInfoCard("Observaciones", patient.observacionesMedicas?.takeIf(String::isNotBlank) ?: "Sin observaciones")
        MedicalInfoCard(
            "Última Actualización",
            patient.informacionMedicaActualizada ?: "No registrada",
        )
        if (isDemoMode) {
            Text(
                "Datos ficticios de demostración. Confirma la información médica con el paciente.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun MedicalInfoCard(label: String, value: String) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

private fun List<String>.displayValue(emptyValue: String): String =
    filter(String::isNotBlank).takeIf(List<String>::isNotEmpty)?.joinToString(", ") ?: emptyValue

@Composable
private fun PatientDetail(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun StatusMessage(message: String?) {
    Text(
        text = message ?: "No se pudo completar la búsqueda.",
        color = MaterialTheme.colorScheme.error,
    )
}
