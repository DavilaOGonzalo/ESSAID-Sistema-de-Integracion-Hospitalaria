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
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.essaid.user.data.remote.FederatedClinicalRecord
import com.essaid.user.presentation.patienthistory.FederatedRecordsViewModel
import org.json.JSONObject
import com.essaid.user.ui.components.*

@Composable
fun AuthorizationsScreen(viewModel: FederatedRecordsViewModel, token: String) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val authorizations = state.outcome?.hospitals.orEmpty()
        .flatMap { hospital -> hospital.records.filter { it.resourceType in setOf("ServiceRequest","Consent") } }
        .groupBy { it.sourceHospital to authorizationReference(it) }
        .values.mapNotNull { versions -> versions.maxByOrNull { it.receivedAt } }

    Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        ScreenMasthead("Indicaciones que te acompañan", "Mis autorizaciones", "Emitidas por tus profesionales. Consúltalas aquí, sin modificar su contenido.")
        Button(onClick = { viewModel.load(token) }, enabled = !state.loading && token.isNotBlank()) {
            Text(if (state.outcome == null) "Consultar autorizaciones" else "Actualizar")
        }
        if (state.loading) CircularProgressIndicator()
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (state.outcome != null && authorizations.isEmpty()) {
            Text("No hay autorizaciones almacenadas para esta cuenta.", style = MaterialTheme.typography.bodyMedium)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(authorizations, key = { "${it.sourceHospital}:${authorizationReference(it)}" }) { item -> AuthorizationCard(item) }
        }
    }
}

@Composable
private fun AuthorizationCard(record: FederatedClinicalRecord) {
    val resource = runCatching { JSONObject(record.resourceJson) }.getOrDefault(JSONObject())
    val active = resource.optString("status") == "active"
    val identifier = authorizationReference(record)
    val validUntil = (resource.optJSONObject("occurrencePeriod")?:resource.optJSONObject("provision")?.optJSONObject("period"))?.optString("end").orEmpty()
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = if(active)MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(record.sourceHospital, style = MaterialTheme.typography.titleMedium)
            Text(if (active) "Vigente según el último registro sincronizado" else "No vigente según el último registro sincronizado", color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
            if (identifier.isNotBlank()) Text("Referencia: $identifier", style = MaterialTheme.typography.bodyMedium)
            record.sourceAuthorizationId?.let{Text("ID hospitalario para reservar: $it")}
            if(record.sourceServiceCode.isNotBlank())Text("Servicio autorizado: ${record.sourceServiceCode}")
            if(record.sourceStatus.isNotBlank())Text("Estado de origen: ${record.sourceStatus}")
            Text("Última copia central: ${record.receivedAt}", style = MaterialTheme.typography.bodySmall)
            if (validUntil.isNotBlank()) Text("Válida hasta: $validUntil", style = MaterialTheme.typography.bodySmall)
            Text("La aceptación final depende de que el hospital receptor valide la autorización.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun authorizationReference(record: FederatedClinicalRecord): String = runCatching {
    JSONObject(record.resourceJson).optJSONArray("identifier")?.optJSONObject(0)?.optString("value").orEmpty()
}.getOrDefault("")
