package com.essaid.user.presentation.home

import androidx.compose.foundation.layout.*
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import com.essaid.user.ui.components.*
import com.essaid.user.ui.theme.ExpressiveColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Assignment
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.essaid.user.BuildConfig
import com.essaid.user.di.AppContainer
import com.essaid.user.domain.model.AuthSession
import com.essaid.user.presentation.profile.PatientProfileScreen
import com.essaid.user.presentation.profile.PatientProfileViewModel
import com.essaid.user.presentation.patienthistory.PatientMedicalHistoryViewModel
import com.essaid.user.presentation.patienthistory.PatientAtencionesViewModel
import com.essaid.user.presentation.patientsearch.PatientSearchScreen
import com.essaid.user.presentation.patientsearch.PatientSearchViewModel
import com.essaid.user.presentation.hospital.HospitalDirectoryScreen
import com.essaid.user.presentation.hospital.HospitalViewModel
import com.essaid.user.presentation.citas.CitasScreen
import com.essaid.user.presentation.citas.CitasViewModel
import com.essaid.user.presentation.patienthistory.FederatedRecordsViewModel
import com.essaid.user.presentation.patienthistory.FederatedRecordsScreen
import com.essaid.user.presentation.patienthistory.AuthorizationsScreen
import com.essaid.user.presentation.hospital.HospitalLinksScreen
import com.essaid.user.presentation.hospital.HospitalLinksViewModel
import com.essaid.user.presentation.patienthistory.DoctorHospitalViewModel
import com.essaid.user.presentation.patienthistory.DoctorHospitalScreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    session: AuthSession,
    onLogout: () -> Unit,
) {
    val profileViewModel = remember {
        PatientProfileViewModel(
            repository = AppContainer.patientProfileRepository,
            isDemoMode = BuildConfig.USE_MOCK_API,
        )
    }
    val searchViewModel = remember {
        PatientSearchViewModel(AppContainer.patientSearchRepository)
    }
    val patientMedicalHistoryViewModel = remember {
        PatientMedicalHistoryViewModel(AppContainer.patientMedicalHistoryRepository)
    }
    val patientAtencionesViewModel = remember {
        PatientAtencionesViewModel(AppContainer.patientAtencionesRepository)
    }
    val hospitalViewModel = remember {
        HospitalViewModel(AppContainer.hospitalRepository)
    }
    val citasViewModel = remember {
        CitasViewModel(AppContainer.citaRepository)
    }
    val federatedRecordsViewModel = remember {
        FederatedRecordsViewModel(AppContainer.federatedRecordsRepository)
    }
    val linksViewModel = remember { HospitalLinksViewModel() }
    val doctorHospitalViewModel = remember { DoctorHospitalViewModel() }

    val homeRole = HomeRole.from(session.user.role)
    var selectedTab by rememberSaveable(session.user.id, homeRole) { mutableIntStateOf(-1) }
    val patient=homeRole==HomeRole.Patient
    val destinations=if(patient) listOf(
        DockDestination(-1,"Inicio",Icons.Default.Home),
        DockDestination(1,"Red",Icons.Default.LocalHospital),
        DockDestination(2,"Citas",Icons.Default.DateRange),
        DockDestination(3,"Historial",Icons.Default.Assignment),
        DockDestination(0,"Perfil",Icons.Default.Person),
    ) else listOf(
        DockDestination(-1,"Inicio",Icons.Default.Home),
        DockDestination(2,"Agenda",Icons.Default.DateRange),
        DockDestination(0,"Pacientes",Icons.Default.Search),
        DockDestination(1,"Red",Icons.Default.LocalHospital),
    )
    OrganicBackdrop(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor=Color.Transparent,
            contentWindowInsets=WindowInsets(0,0,0,0),
            topBar={
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal=20.dp,vertical=10.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                        EssAidMark(size=40.dp)
                        Column{
                            Text("essAid",style=MaterialTheme.typography.titleLarge)
                            Text(if(patient)"TU ESPACIO DE SALUD" else "ESPACIO PROFESIONAL",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    IconButton(onClick=onLogout){Icon(Icons.AutoMirrored.Filled.Logout,contentDescription="Cerrar sesión")}
                }
            },
            bottomBar={
                if(homeRole!=HomeRole.Unsupported)Box(Modifier.navigationBarsPadding()){
                    FloatingDock(destinations,selectedTab){selectedTab=it}
                }
            },
        ){innerPadding->
            AnimatedContent(
                targetState=selectedTab,
                modifier=Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding),
                transitionSpec={ (fadeIn(tween(220))+slideInVertically(tween(260)){it/24}) togetherWith fadeOut(tween(120)) },
                label="portal destination",
            ){tab->
                when(homeRole){
                    HomeRole.Patient->when(tab){
                        -1->PortalDashboard(false){selectedTab=it}
                        0->PatientProfileScreen(profileViewModel,session.token,Modifier.fillMaxWidth())
                        1->HospitalDirectoryScreen(hospitalViewModel,session.token,isStaff=false)
                        2->CitasScreen(citasViewModel,session.token,session.user.id?.toString()?:"P-001")
                        3->FederatedRecordsScreen(federatedRecordsViewModel,session.token,Modifier.fillMaxWidth()) { selectedTab = 5 }
                        4->AuthorizationsScreen(federatedRecordsViewModel,session.token)
                        5->HospitalLinksScreen(session.token,linksViewModel)
                    }
                    HomeRole.Doctor->when(tab){
                        -1->PortalDashboard(true){selectedTab=it}
                        0->PatientSearchScreen(searchViewModel,patientMedicalHistoryViewModel,patientAtencionesViewModel,
                            session.token,BuildConfig.USE_MOCK_API,Modifier.fillMaxWidth())
                        1->HospitalDirectoryScreen(hospitalViewModel,session.token,isStaff=true)
                        2->DoctorHospitalScreen(session.token,doctorHospitalViewModel)
                    }
                    HomeRole.Unsupported->Column(Modifier.padding(24.dp)){
                        ScreenMasthead("Tu cuenta","Revisemos tu perfil","No tienes un perfil médico o paciente asignado. Contacta al administrador para revisar el rol de la cuenta.")
                    }
                }
            }
        }
    }
}

@Composable
private fun PortalDashboard(doctor:Boolean,onNavigate:(Int)->Unit){
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
        ScreenMasthead(if(doctor)"Conecta · atiende · acompaña" else "Conecta con tu bienestar",if(doctor)"Un buen día\npara cuidar." else "Tu salud,\nmás cerca.")
        ExpressiveHero(
            if(doctor)"TU PRÁCTICA, CONECTADA" else "TODO EMPIEZA CONTIGO",
            if(doctor)"Atención con\nuna nueva mirada." else "Un espacio.\nToda tu salud.",
            if(doctor)"Consulta tu agenda y continúa la atención desde el hospital de origen." else "Tus hospitales, documentos y próximas consultas, a tu alcance.",doctor,
        )
        SectionLabel(if(doctor)"Tu jornada" else "A tu ritmo","Elige dónde quieres continuar")
        if(doctor){
            Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
                BentoAction("Mi agenda","Citas y atención",Icons.Default.DateRange,ExpressiveColors.Mint,{onNavigate(2)},Modifier.weight(1f))
                BentoAction("Pacientes","Búsqueda autorizada",Icons.Default.Groups,ExpressiveColors.Lavender,{onNavigate(0)},Modifier.weight(1f))
            }
            BentoAction("Red hospitalaria","Hospitales, sedes y servicios de tu red",Icons.Default.LocalHospital,ExpressiveColors.Coral,{onNavigate(1)},Modifier.fillMaxWidth())
            AccentCard{Icon(Icons.Default.VerifiedUser,null,tint=MaterialTheme.colorScheme.secondary);Text("Cuidar también es proteger",style=MaterialTheme.typography.titleMedium);Text("Los expedientes se consultan según tu relación asistencial y los permisos de cada hospital.",style=MaterialTheme.typography.bodyMedium)}
        }else{
            Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
                BentoAction("Mis citas","Reserva y gestiona",Icons.Default.DateRange,ExpressiveColors.Lime,{onNavigate(2)},Modifier.weight(1f))
                BentoAction("Expediente","Tu historia de salud",Icons.Default.Assignment,ExpressiveColors.Lavender,{onNavigate(3)},Modifier.weight(1f))
            }
            BentoAction("Explora tu red","Encuentra hospitales, sedes y servicios",Icons.Default.LocalHospital,ExpressiveColors.Mint,{onNavigate(1)},Modifier.fillMaxWidth())
            Row(horizontalArrangement=Arrangement.spacedBy(12.dp)){
                BentoAction("Permisos médicos","Tus autorizaciones",Icons.Default.VerifiedUser,ExpressiveColors.Coral,{onNavigate(4)},Modifier.weight(1f))
                BentoAction("Conexiones","Hospitales y consentimiento",Icons.Default.Link,ExpressiveColors.Lavender,{onNavigate(5)},Modifier.weight(1f))
            }
            AccentCard{Text("Un perfil que habla de ti",style=MaterialTheme.typography.titleMedium);Text("Revisa tu información personal y tus datos de contacto.",style=MaterialTheme.typography.bodyMedium);TextButton(onClick={onNavigate(0)}){Text("Abrir mi perfil")}}
        }
        Spacer(Modifier.height(8.dp))
    }
}
