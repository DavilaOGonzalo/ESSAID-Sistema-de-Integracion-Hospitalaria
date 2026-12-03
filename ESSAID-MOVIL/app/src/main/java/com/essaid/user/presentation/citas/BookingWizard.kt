package com.essaid.user.presentation.citas

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.essaid.user.di.AppContainer
import com.essaid.user.presentation.hospital.*
import com.essaid.user.domain.model.BloqueHorario
import com.essaid.user.ui.components.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun BookingChoice(label:String,value:String,choices:List<Pair<String,String>>,select:(String)->Unit){
    var expanded by remember{mutableStateOf(false)}
    ExposedDropdownMenuBox(expanded,onExpandedChange={if(choices.isNotEmpty())expanded=!expanded}){
        OutlinedTextField(value,{},readOnly=true,enabled=choices.isNotEmpty(),label={Text(label)},trailingIcon={ExposedDropdownMenuDefaults.TrailingIcon(expanded)},modifier=Modifier.menuAnchor().fillMaxWidth())
        ExposedDropdownMenu(expanded,{expanded=false}){choices.forEach{(id,name)->DropdownMenuItem(text={Text(name)},onClick={select(id);expanded=false})}}
    }
}

@Composable fun BookingWizard(viewModel:CitasViewModel,token:String,pacienteId:String){
    val state by viewModel.uiState.collectAsState()
    val catalog=remember{HospitalServicesViewModel(AppContainer.hospitalServicesRepository)}
    val catalogState by catalog.uiState.collectAsState()
    var hospital by remember{mutableStateOf("")}
    var specialty by remember{mutableStateOf("")}
    var service by remember{mutableStateOf("")}
    var doctor by remember{mutableStateOf("")}
    var day by remember{mutableStateOf("")}
    var slot by remember{mutableStateOf<BloqueHorario?>(null)}
    var authorization by remember{mutableStateOf("")}
    var payment by remember{mutableStateOf(false)}
    var handledReservationVersion by remember{mutableStateOf(state.reservationVersion)}
    val hospitals=listOf("HOSPITAL-1" to "Hospital Nacional Arzobispo Loayza","HOSPITAL-2" to "Hospital Nacional Cayetano Heredia","HOSPITAL-3" to "Hospital Nacional Dos de Mayo")
    LaunchedEffect(hospital,token){if(hospital.isNotBlank())catalog.cargarServicios(token,hospital)}
    LaunchedEffect(hospital,service,token){viewModel.cargarDisponibilidad(token,hospital,service)}
    LaunchedEffect(state.reservationVersion,hospital,service,token){
        if(state.reservationVersion>handledReservationVersion&&hospital.isNotBlank()&&service.isNotBlank()){
            handledReservationVersion=state.reservationVersion
            day=""
            slot=null
            viewModel.cargarDisponibilidad(token,hospital,service)
        }
    }
    val loaded=catalogState as? HospitalServicesUiState.Success
    val services=loaded?.takeIf{it.hospitalId==hospital}?.servicios.orEmpty().filter{it.disponible}
    val selected=services.firstOrNull{it.id==service}
    val slots=state.bloques.filter{it.disponible&&it.fecha.isNotBlank()}
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
        SectionLabel("Reserva paso a paso","Hospital → especialidad → médico → día y hora")
        BookingChoice("1. Hospital",hospitals.firstOrNull{it.first==hospital}?.second.orEmpty(),hospitals){hospital=it;specialty="";service="";doctor="";day="";slot=null;authorization="";payment=false}
        if(hospital.isNotBlank()){
            when(val c=catalogState){
                is HospitalServicesUiState.Error->{Text(c.message,color=MaterialTheme.colorScheme.error);TextButton(onClick={catalog.cargarServicios(token,hospital)}){Text("Reintentar consulta al hospital")}}
                HospitalServicesUiState.Loading,HospitalServicesUiState.Idle->LinearProgressIndicator(Modifier.fillMaxWidth())
                HospitalServicesUiState.Empty->Text("Este hospital no tiene servicios disponibles.")
                else->Unit
            }
            val specialties=services.map{it.specialty.trim()}.filter{it.isNotBlank()}.distinct().sorted()
            BookingChoice("2. Especialidad",specialty,specialties.map{it to it}){specialty=it;service="";doctor="";day="";slot=null;payment=false}
            if(loaded?.hospitalId==hospital&&specialties.isEmpty())Text("Este hospital no publicó especialidades en sus servicios activos. Deben registrarse en su catálogo hospitalario.")
            if(specialty.isNotBlank()){
                val options=services.filter{it.specialty.trim()==specialty}
                LaunchedEffect(options.map{it.id},specialty){if(options.size==1)service=options.single().id}
                if(options.size>1)BookingChoice("Servicio de la especialidad",selected?.nombreServicio.orEmpty(),options.map{it.id to it.nombreServicio}){service=it;doctor="";day="";slot=null;payment=false}
                if(service.isNotBlank()){
                    if(state.isLoading)LinearProgressIndicator(Modifier.fillMaxWidth())
                    if(state.message!=null)TextButton(onClick={viewModel.cargarDisponibilidad(token,hospital,service)}){Text("Reintentar consulta de horarios")}
                    val doctors=selected?.doctors?.map{it.subject to it.nombre}.orEmpty().ifEmpty{
                        slots.distinctBy{it.doctorSubject}.map{it.doctorSubject to it.doctorName.ifBlank{"Nombre no informado por el hospital"}}
                    }
                    BookingChoice("3. Médico disponible",doctors.firstOrNull{it.first==doctor}?.second.orEmpty(),doctors){doctor=it;day="";slot=null}
                    if(!state.isLoading&&state.message==null&&slots.isEmpty())Text("No hay cupos disponibles en los próximos 90 días para este servicio.")
                    if(doctor.isNotBlank()){
                        val days=slots.filter{it.doctorSubject==doctor}.map{it.fecha}.distinct().sorted()
                        if(!state.isLoading&&state.message==null&&days.isEmpty())Text("Este médico no tiene horarios libres para el servicio seleccionado.")
                        BookingChoice("4. Día disponible",day,days.map{it to it}){day=it;slot=null}
                        if(day.isNotBlank()){
                            val times=slots.filter{it.doctorSubject==doctor&&it.fecha==day}
                            BookingChoice("5. Hora disponible",slot?.hora.orEmpty(),times.map{"${it.scheduleId}:${it.hora}" to it.hora}){key->slot=times.firstOrNull{"${it.scheduleId}:${it.hora}"==key}}
                        }
                    }
                    if(selected?.requiresAuthorization==true||selected?.accessType=="RESTRICTED")OutlinedTextField(authorization,{authorization=it},label={Text("ID de autorización médica vigente")},modifier=Modifier.fillMaxWidth())
                    if(selected?.paymentMode=="UPFRONT")Row{Checkbox(payment,{payment=it});Text("Acepto el pago simulado de prueba, sin cobro real.")}
                    slot?.let{chosen->AccentCard{
                        Text(hospitals.first{it.first==hospital}.second,style=MaterialTheme.typography.titleMedium)
                        Text("$specialty · ${selected?.nombreServicio.orEmpty()}")
                        Text("${chosen.doctorName} · ${chosen.fecha} · ${chosen.hora}")
                        Text("${chosen.site} · ${chosen.room}")
                        selected?.let{Text("Tarifa: S/ ${it.costoReferencial} · ${it.paymentMode}")}
                        Button(onClick={viewModel.reservarCita(token,pacienteId,hospital,chosen.fecha,chosen.hora,service,chosen.scheduleId,authorization.toLongOrNull())},enabled=!state.isLoading&&(selected?.paymentMode!="UPFRONT"||payment)&&((selected?.requiresAuthorization!=true&&selected?.accessType!="RESTRICTED")||(authorization.toLongOrNull()?:0)>0),modifier=Modifier.fillMaxWidth()){Text("Confirmar y reservar cita")}
                    }}
                }
            }
        }
    }
}
