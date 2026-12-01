package com.essaid.user.presentation.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.essaid.user.domain.model.DoctorProfile
import com.essaid.user.domain.model.DoctorProfileUpdateForm
import com.essaid.user.ui.components.AccentCard
import com.essaid.user.ui.components.ExpressiveHero
import com.essaid.user.ui.components.ScreenMasthead

private val specialties = listOf(
    "Cardiologia" to "Cardiología", "Dermatologia" to "Dermatología",
    "Medicina general" to "Medicina general", "Neurologia" to "Neurología",
    "Pediatria" to "Pediatría", "Traumatologia" to "Traumatología",
)
private val genders = listOf("femenino" to "Femenino", "masculino" to "Masculino", "otro" to "Otro", "no_especificado" to "Prefiero no decir")

@Composable
fun DoctorProfileScreen(viewModel: DoctorProfileViewModel, token: String, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsState()
    LaunchedEffect(token) { if (state.profile == null && !state.isLoading) viewModel.loadProfile(token) }

    Column(modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ScreenMasthead("Tu espacio profesional", "Mi perfil", "Mantén actualizados tus datos de cuenta y profesionales.")
            ExpressiveHero("TU INFORMACIÓN PROFESIONAL", "Tu perfil,\na tu cuidado.", "Actualiza tus datos de contacto y práctica profesional.", true)
            state.successMessage?.let { AccentCard { Text(it, color = MaterialTheme.colorScheme.primary) } }
            state.errorMessage?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            when {
                state.isLoading -> CircularProgressIndicator()
                state.profile == null -> OutlinedButton(onClick = { viewModel.loadProfile(token) }) {
                    Icon(Icons.Default.Refresh, null); Text("Reintentar")
                }
                state.isEditing -> DoctorProfileForm(state.form, state.fieldErrors, viewModel::updateForm)
                else -> DoctorProfileDetails(state.profile!!)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.isEditing) {
                OutlinedButton(onClick = viewModel::cancelEditing, enabled = !state.isUpdating, modifier = Modifier.weight(1f)) { Text("Cancelar") }
                Button(onClick = { viewModel.save(token) }, enabled = !state.isUpdating, modifier = Modifier.weight(1f)) {
                    if (state.isUpdating) CircularProgressIndicator(Modifier.size(18.dp)) else Text("Guardar cambios")
                }
            } else {
                OutlinedButton(onClick = { viewModel.loadProfile(token) }, enabled = !state.isLoading, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Refresh, null, Modifier.size(16.dp)); Spacer(Modifier.size(6.dp)); Text("Actualizar")
                }
                Button(onClick = viewModel::startEditing, enabled = state.profile != null && !state.isLoading, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.Edit, null, Modifier.size(16.dp)); Spacer(Modifier.size(6.dp)); Text("Editar")
                }
            }
        }
    }
}

@Composable
private fun DoctorProfileDetails(profile: DoctorProfile) {
    ProfileCard("Datos de cuenta") {
        ProfileRow("Nombres", profile.personal.nombre)
        ProfileRow("Apellidos", profile.personal.apellido)
        ProfileRow("Correo", profile.personal.email)
        ProfileRow("Celular", profile.personal.celular)
    }
    ProfileCard("Datos profesionales") {
        ProfileRow("Especialidad", profile.professional.especialidad)
        ProfileRow("CMP", profile.professional.cmp)
        ProfileRow("Fecha de nacimiento", profile.professional.fechaNacimiento)
        ProfileRow("Género", genders.firstOrNull { it.first == profile.professional.genero }?.second ?: profile.professional.genero)
        ProfileRow("Dirección laboral", profile.professional.direccion)
        ProfileRow("Identificación complementaria", profile.professional.identificacionComplementaria)
    }
    Text("El expediente e historial de pacientes no se editan desde este perfil.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ProfileCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
private fun ProfileRow(label: String, value: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value.ifBlank { "Sin registrar" }, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun DoctorProfileForm(
    form: DoctorProfileUpdateForm,
    errors: Map<String, String>,
    update: ((DoctorProfileUpdateForm) -> DoctorProfileUpdateForm) -> Unit,
) {
    ProfileCard("Cuenta") {
        InputField("Nombres", form.nombre, { update { f -> f.copy(nombre = it) } }, errors["nombre"])
        InputField("Apellidos", form.apellido, { update { f -> f.copy(apellido = it) } }, errors["apellido"])
        InputField("Correo electrónico", form.email, { update { f -> f.copy(email = it) } }, errors["email"])
        InputField("Celular peruano", form.celular, { update { f -> f.copy(celular = it) } }, errors["celular"])
        InputField("Nueva contraseña (opcional)", form.password, { update { f -> f.copy(password = it) } }, errors["password"], password = true)
    }
    ProfileCard("Perfil profesional") {
        val specialtyChoices = specialties + listOfNotNull(form.especialidad.takeIf { value -> value.isNotBlank() && specialties.none { it.first == value } }?.let { it to it })
        ChoiceField("Especialidad", form.especialidad, specialtyChoices, errors["especialidad"]) { update { f -> f.copy(especialidad = it) } }
        InputField("Fecha de nacimiento (AAAA-MM-DD)", form.fechaNacimiento, { update { f -> f.copy(fechaNacimiento = it) } }, errors["fechaNacimiento"])
        ChoiceField("Género", form.genero, genders, errors["genero"]) { update { f -> f.copy(genero = it) } }
        InputField("Dirección laboral", form.direccion, { update { f -> f.copy(direccion = it) } }, errors["direccion"])
        InputField("Identificación complementaria (opcional)", form.identificacionComplementaria,
            { update { f -> f.copy(identificacionComplementaria = it) } }, errors["identificacion_complementaria"])
        ProfileRow("CMP", form.cmpPlaceholder())
        Text("El CMP es de solo lectura y debe ser verificado por el administrador.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text("Esta pantalla no modifica expedientes, diagnósticos ni historiales clínicos.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private fun DoctorProfileUpdateForm.cmpPlaceholder() = "Se conserva el CMP registrado"

@Composable
private fun InputField(label: String, value: String, onChange: (String) -> Unit, error: String? = null, password: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        OutlinedTextField(value, onChange, label = { Text(label) }, isError = error != null, singleLine = !label.contains("Dirección"),
            visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            modifier = Modifier.fillMaxWidth())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ChoiceField(label: String, value: String, choices: List<Pair<String, String>>, error: String? = null, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val display = choices.firstOrNull { it.first == value }?.second ?: value
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
            OutlinedTextField(value = display, onValueChange = {}, readOnly = true, label = { Text(label) },
                isError = error != null, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                modifier = Modifier.menuAnchor().fillMaxWidth())
            ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                choices.forEach { (id, name) -> DropdownMenuItem(text = { Text(name) }, onClick = { onSelect(id); expanded = false }) }
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}
