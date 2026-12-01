package com.essaid.user.presentation.login

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.essaid.user.domain.model.LoginField
import com.essaid.user.presentation.home.HomeRole
import com.essaid.user.ui.components.*

@Composable
fun LoginScreen(
    viewModel:LoginViewModel,selectedRole:HomeRole,roleMismatch:Boolean,
    onRoleSelected:(HomeRole)->Unit,onNavigateToRegister:()->Unit,onKeycloakLogin:(HomeRole)->Unit,
){
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var passwordVisible by remember{mutableStateOf(false)}
    state.passwordChange?.let { change ->
        TemporaryPasswordChangeDialog(
            state = change,
            onTemporaryPasswordChanged = viewModel::onTemporaryPasswordChanged,
            onNewPasswordChanged = viewModel::onNewPasswordChanged,
            onConfirmPasswordChanged = viewModel::onConfirmPasswordChanged,
            onSubmit = viewModel::submitTemporaryPasswordChange,
            onCancel = viewModel::cancelTemporaryPasswordChange,
        )
    }
    OrganicBackdrop(Modifier.fillMaxSize()){
        Scaffold(containerColor=Color.Transparent){padding->
            Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).imePadding().padding(22.dp),
                verticalArrangement=Arrangement.spacedBy(18.dp)){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        EssAidMark(size=38.dp)
                        Text("essAid",style=MaterialTheme.typography.headlineMedium,color=MaterialTheme.colorScheme.primary)
                    }
                    Icon(Icons.Default.FavoriteBorder,null,tint=MaterialTheme.colorScheme.secondary,modifier=Modifier.size(30.dp))
                }
                ExpressiveHero("HOLA, QUÉ BUENO VERTE","Tu bienestar\ncomienza aquí.","Un espacio para conectar con tu salud y con quienes te cuidan.",doctor=selectedRole==HomeRole.Doctor)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    listOf(HomeRole.Patient to "Soy paciente",HomeRole.Doctor to "Soy médico").forEach{(role,label)->
                        val active=role==selectedRole
                        Surface(onClick={onRoleSelected(role)},modifier=Modifier.weight(1f),shape=RoundedCornerShape(22.dp),
                            color=if(active)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow){
                            Row(Modifier.padding(16.dp),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.CenterVertically){
                                Icon(if(role==HomeRole.Patient)Icons.Default.Person else Icons.Default.MedicalServices,null,Modifier.size(22.dp))
                                Text(label,style=MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
                AccentCard{
                    Text("Entra a tu espacio",style=MaterialTheme.typography.headlineSmall)
                    Text("Usa el correo de tu cuenta ESSAID.",style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    if(roleMismatch)Text("Esta cuenta pertenece al otro apartado. Selecciona el rol correcto para continuar.",color=MaterialTheme.colorScheme.error)
                    OutlinedTextField(state.form.email,viewModel::onEmailChanged,label={Text("Correo electrónico")},
                        leadingIcon={Icon(Icons.Default.AlternateEmail,null)},modifier=Modifier.fillMaxWidth(),singleLine=true,
                        isError=state.errorFor(LoginField.Email)!=null,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Email))
                    FieldErrorText(state.errorFor(LoginField.Email))
                    OutlinedTextField(state.form.password,viewModel::onPasswordChanged,label={Text("Contraseña")},
                        leadingIcon={Icon(Icons.Default.Lock,null)},modifier=Modifier.fillMaxWidth(),singleLine=true,
                        isError=state.errorFor(LoginField.Password)!=null,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),
                        visualTransformation=if(passwordVisible)VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon={IconButton(onClick={passwordVisible=!passwordVisible}){
                            Icon(if(passwordVisible)Icons.Default.VisibilityOff else Icons.Default.Visibility,if(passwordVisible)"Ocultar contraseña" else "Mostrar contraseña")
                        }})
                    FieldErrorText(state.errorFor(LoginField.Password))
                    if(state.message!=null&&state.passwordChange==null&&state.status!=LoginStatus.Success){
                        val informational=state.status==LoginStatus.Idle
                        Text(state.message!!,color=if(informational)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodyMedium)
                    }
                    Button({ viewModel.submit(if(selectedRole==HomeRole.Doctor) "medico" else "paciente") },modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),enabled=!state.isLoading&&!roleMismatch){
                        if(state.isLoading)CircularProgressIndicator(Modifier.size(22.dp),color=MaterialTheme.colorScheme.onPrimary,strokeWidth=2.dp)
                        else Text("Entrar como ${if(selectedRole==HomeRole.Doctor)"médico" else "paciente"}")
                    }
                }
                OutlinedButton({ onKeycloakLogin(selectedRole) },modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)){
                    Icon(Icons.Default.VerifiedUser,null,Modifier.size(20.dp));Spacer(Modifier.width(8.dp));Text("Acceso centralizado ESSAID")
                }
                Text("Accede con el proveedor de identidad de tu organización.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onNavigateToRegister,modifier=Modifier.fillMaxWidth()){Text("¿Primera vez aquí? Crea tu cuenta")}
            }
        }
    }
}

@Composable
private fun FieldErrorText(error:String?){
    error?.let{Text(it,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.bodySmall,modifier=Modifier.fillMaxWidth())}
}
