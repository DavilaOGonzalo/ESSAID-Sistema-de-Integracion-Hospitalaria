package com.essaid.user.presentation.patienthistory

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.essaid.user.data.remote.FederatedHospitalResult
import com.essaid.user.data.remote.FederatedClinicalRecord
import com.essaid.user.ui.components.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material3.TextButton
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalHospital
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun FederatedRecordsScreen(
    viewModel: FederatedRecordsViewModel,
    token: String,
    modifier: Modifier = Modifier,
    onNavigateToLinks: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var hospitalFilter by remember { mutableStateOf("") }
    var categoryFilter by remember { mutableStateOf("") }
    var startDate by remember { mutableStateOf("") }
    var endDate by remember { mutableStateOf("") }
    var filtersExpanded by remember { mutableStateOf(false) }
    var selectedRecord by remember { mutableStateOf<FederatedClinicalRecord?>(null) }
    LaunchedEffect(token){viewModel.load(token)}
    Column(modifier = modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenMasthead("Tu historia, conectada", "Cada detalle cuenta.", "Consulta tus registros y reconoce siempre su hospital de origen.")
        Button(onClick = { viewModel.load(token,force=true) }, enabled = !state.loading && token.isNotBlank()) {
            Text("Actualizar desde hospitales")
        }
        TextButton(onClick={filtersExpanded=!filtersExpanded}){Text(if(filtersExpanded)"Ocultar filtros" else "Filtrar por hospital, categoría o fecha")}
        AnimatedVisibility(visible=filtersExpanded){Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedTextField(hospitalFilter,{hospitalFilter=it},label={Text("Hospital")},modifier=Modifier.weight(1f),singleLine=true)
            OutlinedTextField(categoryFilter,{categoryFilter=it},label={Text("Categoría FHIR")},modifier=Modifier.weight(1f),singleLine=true)
        }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedTextField(startDate,{startDate=it},label={Text("Desde AAAA-MM-DD")},modifier=Modifier.weight(1f),singleLine=true)
            OutlinedTextField(endDate,{endDate=it},label={Text("Hasta AAAA-MM-DD")},modifier=Modifier.weight(1f),singleLine=true)
        }
        }}
        if (state.loading) CircularProgressIndicator()
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        state.outcome?.let { outcome ->
            val unlinked = outcome.hospitals.count { it.status == "NOT_LINKED" }
            val allUnlinked = outcome.hospitals.isNotEmpty() && unlinked == outcome.hospitals.size
            val summary = when {
                allUnlinked -> "Vincula tus hospitales para ver tu historia clínica"
                outcome.status == "UNAVAILABLE" -> "No se pudo consultar la red hospitalaria ahora"
                outcome.status == "PARTIAL" -> "Hay información disponible en algunos hospitales"
                else -> "Disponibilidad de tu historia clínica"
            }
            Text(summary, style = MaterialTheme.typography.titleMedium)
            if (allUnlinked) {
                Text("Conecta tu cuenta y expresa tu consentimiento desde Conexiones. Luego podrás consultar aquí los registros autorizados.")
                Button(onClick = onNavigateToLinks) { Text("Ir a Conexiones") }
            }
            LazyColumn(modifier=Modifier.weight(1f),verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items(outcome.hospitals.filter{it.sourceHospital.contains(hospitalFilter,ignoreCase=true)}, key = { it.sourceHospital }) { hospital ->
                    HospitalRecordSection(hospital.copy(records=hospital.records.filter{
                        it.resourceType.contains(categoryFilter,ignoreCase=true) && (startDate.isBlank() || it.sourceRecordedAt.take(10)>=startDate) && (endDate.isBlank() || it.sourceRecordedAt.take(10)<=endDate)
                    }), onNavigateToLinks, onRecordClick = { selectedRecord = it })
                }
            }
        }
        selectedRecord?.let { record -> RecordDetailsDialog(record, onDismiss = { selectedRecord = null }) }
    }
}

@Composable
private fun HospitalRecordSection(hospital: FederatedHospitalResult, onNavigateToLinks: () -> Unit, onRecordClick: (FederatedClinicalRecord) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(hospitalName(hospital.sourceHospital), style = MaterialTheme.typography.titleLarge,color=MaterialTheme.colorScheme.primary)
            Text(statusLabel(hospital.status), style = MaterialTheme.typography.bodyMedium)
            hospital.errorCode?.let { Text("Código: $it", style = MaterialTheme.typography.bodySmall) }
            if (hospital.records.isEmpty()) {
                if (hospital.status == "NOT_LINKED") {
                    Text("Solicita la vinculación y confirma tu consentimiento para consultar los registros de este hospital.")
                    TextButton(onClick = onNavigateToLinks) { Text("Vincular hospital") }
                } else {
                    Text("No hay registros disponibles para mostrar en este momento.")
                }
            } else {
                hospital.records.forEach { record -> ClinicalRecordCard(record, onClick = { onRecordClick(record) }) }
            }
        }
    }
}

@Composable
private fun ClinicalRecordCard(record: FederatedClinicalRecord, onClick: () -> Unit) {
    val date = record.sourceRecordedAt.ifBlank { record.receivedAt }
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(Icons.Default.LocalHospital, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(13.dp).size(22.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(recordTitle(record), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(formatRecordDate(date), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            StatusPill(recordStatus(record), positive = record.sourceStatus.equals("finished", true) || record.sourceStatus.equals("completed", true))
        }
    }
}

@Composable
private fun RecordDetailsDialog(record: FederatedClinicalRecord, onDismiss: () -> Unit) {
    val json = runCatching { org.json.JSONObject(record.resourceJson) }.getOrNull()
    val date = record.sourceRecordedAt.ifBlank { record.receivedAt }
    val summary = clinicalSummary(record.resourceJson)
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.94f).heightIn(max = 700.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 8.dp,
        ) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(12.dp).size(22.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Detalle de la atención", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Información del registro clínico", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Cerrar detalle") }
                }
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = .48f), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(recordTitle(record), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(formatRecordDate(date), style = MaterialTheme.typography.bodyMedium)
                        StatusPill(recordStatus(record), positive = record.sourceStatus.equals("finished", true) || record.sourceStatus.equals("completed", true))
                    }
                }
                if (isSimulationRecord(record)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "Registro de simulación para presentación. La información es ficticia y no corresponde a una atención clínica real.",
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                        )
                    }
                }
                RecordDetailRow("Hospital de origen", hospitalName(record.sourceHospital))
                RecordDetailRow("Tipo de registro", record.resourceType)
                RecordDetailRow("Fecha de atención", formatRecordDate(date))
                val service = json?.optJSONObject("serviceType")?.optJSONArray("coding")?.optJSONObject(0)?.optString("display").orEmpty()
                    .ifBlank { json?.optJSONObject("code")?.optString("text").orEmpty() }
                    .ifBlank { record.sourceServiceCode }
                if (service.isNotBlank()) RecordDetailRow("Servicio", service)
                record.sourceProfessional?.takeIf(String::isNotBlank)?.let { RecordDetailRow("Profesional", it) }
                json?.optString("status")?.takeIf(String::isNotBlank)?.let { RecordDetailRow("Estado del registro", it.replaceFirstChar(Char::uppercase)) }
                RecordDetailRow("Resumen", summary)
                if (record.sourceAuthorizationId != null) RecordDetailRow("Autorización", "Consentimiento registrado")
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                OutlinedButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Cerrar") }
            }
        }
    }
}

@Composable
private fun RecordDetailRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun recordTitle(record: FederatedClinicalRecord): String = when (record.resourceType) {
    "Encounter" -> "Atención médica"
    "Appointment" -> "Cita médica"
    "Observation" -> "Resultado clínico"
    "MedicationRequest" -> "Tratamiento indicado"
    "DiagnosticReport" -> "Informe diagnóstico"
    else -> record.resourceType.ifBlank { "Registro clínico" }
}

private fun recordStatus(record: FederatedClinicalRecord): String = when (record.sourceStatus.lowercase()) {
    "finished", "completed" -> "Completada"
    "in-progress", "in_progress" -> "En atención"
    "cancelled", "canceled" -> "Cancelada"
    "booked", "arrived" -> "Confirmada"
    else -> "Registrada"
}

private fun isSimulationRecord(record: FederatedClinicalRecord): Boolean =
    listOf(record.resourceJson, record.sourceServiceCode, record.sourceStatus)
        .any { it.contains("simulaci", ignoreCase = true) || it.contains("fictici", ignoreCase = true) }

private fun formatRecordDate(raw: String): String = runCatching {
    val datePart = raw.take(10)
    val date = LocalDate.parse(datePart)
    val time = Regex("T(\\d{2}:\\d{2})").find(raw)?.groupValues?.get(1)
    val formatted = date.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM 'de' yyyy", Locale("es", "PE")))
        .replaceFirstChar { it.titlecase(Locale("es", "PE")) }
    if (time != null) "$formatted · $time" else formatted
}.getOrDefault(raw)

private fun statusLabel(status: String): String = when (status) {
    "AVAILABLE" -> "Disponible · datos consultados ahora"
    "STALE_AVAILABLE" -> "Hospital no disponible · mostrando datos guardados"
    "STORED_AVAILABLE" -> "Registros centrales guardados · actualización en curso"
    "NOT_LINKED" -> "Tu cuenta aún no está vinculada con este hospital"
    "DENIED" -> "Acceso no autorizado para este hospital"
    else -> "Hospital no disponible"
}

private fun hospitalName(code: String): String = when (code) {
    "HOSPITAL-1" -> "Hospital Nacional Arzobispo Loayza"
    "HOSPITAL-2" -> "Hospital Nacional Cayetano Heredia"
    "HOSPITAL-3" -> "Hospital Nacional Dos de Mayo"
    else -> code
}


private fun clinicalSummary(raw:String):String = runCatching {
    val data=org.json.JSONObject(raw)
    val lines=mutableListOf<String>()
    for(key in listOf("code","vaccineCode","medicationCodeableConcept")) {
        data.optJSONObject(key)?.optString("text")?.takeIf{it.isNotBlank()}?.let(lines::add)
    }
    for(key in listOf("description","conclusion","valueString","status")) {
        if(!data.isNull(key))data.optString(key).takeIf{it.isNotBlank()}?.let(lines::add)
    }
    data.optJSONObject("text")?.optString("div")?.takeIf{it.isNotBlank()}?.let {
        lines.add(android.text.Html.fromHtml(it,android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim())
    }
    val attachment=data.optJSONArray("content")?.optJSONObject(0)?.optJSONObject("attachment")
    attachment?.optString("data")?.takeIf{it.isNotBlank()}?.let {
        lines.add(String(android.util.Base64.decode(it,android.util.Base64.DEFAULT),Charsets.UTF_8))
    }
    lines.distinct().joinToString("\n").ifBlank{"Registro disponible sin descripción clínica adicional."}
}.getOrDefault("No se pudo mostrar el detalle de este registro.")
