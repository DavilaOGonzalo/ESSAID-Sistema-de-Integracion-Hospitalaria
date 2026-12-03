package com.essaid.user.presentation.citas

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.essaid.user.domain.model.CitaMedica
import com.essaid.user.domain.model.MisCitasOutcome
import com.essaid.user.di.AppContainer
import com.essaid.user.presentation.hospital.HospitalServicesUiState
import com.essaid.user.presentation.hospital.HospitalServicesViewModel
import java.time.LocalDate
import java.time.LocalTime
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import com.essaid.user.domain.model.BloqueHorario
import com.essaid.user.ui.components.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CitasScreen(
    viewModel: CitasViewModel,
    token: String,
    pacienteId: String,
    hospitalId: String = "H-001"
) {
    val state by viewModel.uiState.collectAsState()
    val servicesViewModel = remember { HospitalServicesViewModel(AppContainer.hospitalServicesRepository) }
    val servicesState by servicesViewModel.uiState.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) } // 0: Mis Citas, 1: Reservar Cita
    var showHistory by remember { mutableStateOf(false) }
    var selectedHospital by remember { mutableStateOf(hospitalId) }
    var selectedServiceCode by remember { mutableStateOf("") }
    var hospitalMenuExpanded by remember { mutableStateOf(false) }
    var serviceMenuExpanded by remember { mutableStateOf(false) }

    var fechaInput by remember { mutableStateOf(LocalDate.now().plusDays(1).toString()) }
    var selectedHora by remember { mutableStateOf<String?>(null) }
    var selectedBlock by remember { mutableStateOf<BloqueHorario?>(null) }
    var selectedDoctor by remember { mutableStateOf("") }
    var authorizationInput by remember { mutableStateOf("") }
    var simulationAccepted by remember { mutableStateOf(false) }
    var cancelCitaTarget by remember { mutableStateOf<CitaMedica?>(null) }
    var selectedCitaTarget by remember { mutableStateOf<CitaMedica?>(null) }
    var motivoCancelacion by remember { mutableStateOf("") }

    LaunchedEffect(pacienteId) {
        viewModel.cargarMisCitas(token, pacienteId)
    }
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            ScreenMasthead("Haz espacio para ti", "Tu próxima consulta", modifier=Modifier.padding(horizontal=20.dp))
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0;viewModel.cargarMisCitas(token,pacienteId) },
                    text = { Text("Mis citas") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Nueva reserva") }
                )
            }

            state.successMessage?.let { msg ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = msg, color = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.weight(1f))
                        TextButton(onClick = viewModel::clearMessages) { Text("OK") }
                    }
                }
            }

            state.message?.let { err ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = err, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.weight(1f))
                        TextButton(onClick = viewModel::clearMessages) { Text("OK") }
                    }
                }
            }

            if (selectedTab == 0) {
                // Mis Citas
                Text("Tus citas médicas agendadas en EssAid:", style = MaterialTheme.typography.titleMedium)
                when (val misCitas = state.misCitas) {
                    is MisCitasOutcome.Error -> Text(misCitas.message,color=MaterialTheme.colorScheme.error)
                    is MisCitasOutcome.Empty -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if(state.isLoading)CircularProgressIndicator() else Text("No tienes citas médicas programadas actualmente.")
                        }
                    }
                    is MisCitasOutcome.Success -> {
                        misCitas.warning?.let{Text(it,color=MaterialTheme.colorScheme.error)}
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected=!showHistory,onClick={showHistory=false},label={Text("Próximas")})
                            FilterChip(selected=showHistory,onClick={showHistory=true},label={Text("Historial")})
                        }
                        val citasVisibles = misCitas.citas.filter { esCitaHistorica(it) == showHistory }
                        if (citasVisibles.isEmpty()) {
                            Text(if(showHistory) "No tienes citas pasadas todavía." else "No tienes citas próximas.")
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(citasVisibles, key={it.id}) { cita ->
                                    CitaCard(
                                        cita = cita,
                                        onClick = { selectedCitaTarget = cita }
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                BookingWizard(viewModel,token,pacienteId)
            }
        }

        // Dialog for Cancelling Appointment
        cancelCitaTarget?.let { cita ->
            AlertDialog(
                onDismissRequest = { cancelCitaTarget = null },
                title = { Text("Cancelar Cita Médica") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("¿Estás seguro de cancelar tu cita para el ${cita.fecha} a las ${cita.hora}?")
                        OutlinedTextField(
                            value = motivoCancelacion,
                            onValueChange = { motivoCancelacion = it },
                            label = { Text("Motivo de cancelación") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.cancelarCita(token, cita.id, motivoCancelacion, pacienteId)
                            cancelCitaTarget = null
                            motivoCancelacion = ""
                        }
                    ) {
                        Text("Sí, Cancelar")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { cancelCitaTarget = null }) {
                        Text("Volver")
                    }
                }
            )
        }

        selectedCitaTarget?.let { cita ->
            CitaDetailsDialog(
                cita = cita,
                onDismiss = { selectedCitaTarget = null },
                onCancel = {
                    selectedCitaTarget = null
                    cancelCitaTarget = cita
                },
            )
        }
    }
}

private fun esCitaHistorica(cita: CitaMedica): Boolean {
    val terminalStatuses = setOf("CANCELADA", "COMPLETADA", "NO_ASISTIO", "EXPIRADA")
    if (cita.estado.uppercase(Locale.ROOT) in terminalStatuses) return true
    return runCatching {
        val date = LocalDate.parse(cita.fecha)
        val today = LocalDate.now()
        date.isBefore(today) || (date.isEqual(today) && runCatching {
            LocalTime.parse(cita.hora).isBefore(LocalTime.now())
        }.getOrDefault(false))
    }.getOrDefault(false)
}

@Composable
private fun CitaCard(
    cita: CitaMedica,
    onClick: () -> Unit,
) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLow),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DateTile(cita.fecha)
            Text(
                text = fechaCompleta(cita.fecha),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            StatusPill(estadoCitaLabel(cita.estado), positive = cita.estado == "COMPLETADA")
        }
    }
}

@Composable
private fun CitaDetailsDialog(
    cita: CitaMedica,
    onDismiss: () -> Unit,
    onCancel: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.94f).heightIn(max = 680.dp),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(30.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.padding(13.dp).size(24.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Detalle de la cita", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("Información de tu atención", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Cerrar detalle") }
                }

                Surface(
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(cita.serviceName.ifBlank { cita.serviceCode.ifBlank { "Consulta médica" } }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("${fechaCompleta(cita.fecha)} · ${cita.hora}", style = MaterialTheme.typography.bodyMedium)
                        StatusPill(estadoCitaLabel(cita.estado), positive = cita.estado == "COMPLETADA")
                    }
                }

                CitaDetailRow("Hospital", cita.hospitalName.ifBlank { hospitalName(cita.hospitalId) }, Icons.Default.LocationOn)
                CitaDetailRow("Servicio", cita.serviceName.ifBlank { cita.serviceCode.ifBlank { "No especificado" } }, Icons.Default.Info)
                if (cita.doctorName.isNotBlank()) CitaDetailRow("Profesional", cita.doctorName, Icons.Default.Info)
                if (cita.paymentMode.isNotBlank()) CitaDetailRow("Modalidad", paymentModeLabel(cita.paymentMode), Icons.Default.Info)
                cita.price?.let {
                    CitaDetailRow("Tarifa registrada", "${cita.currency} ${"%.2f".format(Locale.US, it)}", Icons.Default.Info)
                }
                CitaDetailRow("Referencia", cita.id, Icons.Default.Info)

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cerrar") }
                    if (cita.estado == "PROGRAMADA" || cita.estado == "CONFIRMADA") {
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Cancelar")
                        }
            }
        }
    }
    }
    }
}

@Composable
private fun CitaDetailRow(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 2.dp).size(19.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
    }
}

private fun estadoCitaLabel(estado: String): String = when (estado) {
    "CONFIRMADA" -> "Confirmada"
    "CANCELADA" -> "Cancelada"
    "COMPLETADA" -> "Completada"
    "EN_ATENCION" -> "En atención"
    "PENDIENTE_SEGURO" -> "Revisión de seguro"
    "RESERVADA_TEMPORALMENTE" -> "Reserva temporal"
    "NO_ASISTIO" -> "No asistió"
    else -> estado
}

private fun fechaCompleta(isoDate: String): String = runCatching {
    val date = LocalDate.parse(isoDate.take(10))
    date.format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM 'de' yyyy", Locale("es", "PE")))
        .replaceFirstChar { it.titlecase(Locale("es", "PE")) }
}.getOrDefault(isoDate)

private fun hospitalName(code: String): String = when (code) {
    "HOSPITAL-1" -> "Hospital Nacional Arzobispo Loayza"
    "HOSPITAL-2" -> "Hospital Nacional Cayetano Heredia"
    "HOSPITAL-3" -> "Hospital Nacional Dos de Mayo"
    else -> code
}

private fun paymentModeLabel(mode: String): String = when (mode) {
    "UPFRONT" -> "Anticipado"
    "IN_PERSON" -> "Presencial"
    "POST_SERVICE" -> "Posterior al servicio"
    "INSURANCE" -> "Cobertura de seguro"
    else -> mode
}
