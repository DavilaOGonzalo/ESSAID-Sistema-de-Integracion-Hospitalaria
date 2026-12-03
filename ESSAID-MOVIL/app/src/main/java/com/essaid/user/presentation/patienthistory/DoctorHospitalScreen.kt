package com.essaid.user.presentation.patienthistory

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import com.essaid.user.ui.components.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.Alignment
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.essaid.user.data.repository.DoctorHospitalRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlin.math.roundToInt

data class DoctorHospitalState(val hospital:String="HOSPITAL-1",val patients:List<String> = emptyList(),val agenda:List<String> = emptyList(),val history:List<String> = emptyList(),val busy:Boolean=false,val message:String?=null)

private val doctorHospitalNames = mapOf(
    "HOSPITAL-1" to "Hospital Nacional Arzobispo Loayza",
    "HOSPITAL-2" to "Hospital Nacional Cayetano Heredia",
    "HOSPITAL-3" to "Hospital Nacional Dos de Mayo",
)

private fun doctorHospitalName(code: String): String = doctorHospitalNames[code] ?: code

class DoctorHospitalViewModel(private val repository:DoctorHospitalRepository=DoctorHospitalRepository()):ViewModel(){
    private val mutable=MutableStateFlow(DoctorHospitalState());val state=mutable.asStateFlow()
    private fun operation(block:suspend ()->Unit){if(mutable.value.busy)return;viewModelScope.launch{mutable.value=mutable.value.copy(busy=true,message=null);try{block()}catch(c:CancellationException){throw c}catch(_:Exception){mutable.value=mutable.value.copy(message="El hospital rechazó la operación o no está disponible. Comprueba tu vinculación profesional y asistencial.")}finally{mutable.value=mutable.value.copy(busy=false)}}}
    fun select(token:String,hospital:String)=operation{mutable.value=mutable.value.copy(hospital=hospital,patients=emptyList(),agenda=emptyList(),history=emptyList());refresh(token)}
    private suspend fun refresh(token:String){val h=mutable.value.hospital;val p=repository.get(token,h,"pacientes").data.asJsonArray.map{it.toString()};val a=repository.get(token,h,"agenda").data.asJsonArray.map{it.toString()};mutable.value=mutable.value.copy(patients=p,agenda=a)}
    fun history(token:String,patient:Long)=operation{mutable.value=mutable.value.copy(history=repository.get(token,mutable.value.hospital,"antecedentes",patient).data.asJsonArray.map{it.toString()})}
    private val pendingAuthorizations=mutableMapOf<String,String>()
    fun save(token:String,resource:String,body:Map<String,Any>,id:Long?=null)=operation{
        val hospital=mutable.value.hospital
        val retryKey=if(resource=="autorizaciones"&&id==null) "$hospital:$body" else null
        val payload=if(retryKey!=null) body+("operationRef" to pendingAuthorizations.getOrPut(retryKey){java.util.UUID.randomUUID().toString()}) else body
        val result=repository.post(token,hospital,resource,payload,id)
        retryKey?.let{pendingAuthorizations.remove(it)}
        mutable.value=mutable.value.copy(message="Operación confirmada por ${result.sourceHospital}.");refresh(token)
    }
}

@Composable fun DoctorHospitalScreen(token:String,viewModel:DoctorHospitalViewModel){
    val state by viewModel.state.collectAsStateWithLifecycle()
    var selectedAppointment by remember{mutableStateOf<Long?>(null)}
    var patientId by remember{mutableStateOf("")};var title by remember{mutableStateOf("")};var details by remember{mutableStateOf("")}
    var category by remember{mutableStateOf("OBSERVATION")};var value by remember{mutableStateOf("")}
    var historyId by remember{mutableStateOf("")};var serviceCode by remember{mutableStateOf("")};var expires by remember{mutableStateOf("")}
    var operationRef by remember{mutableStateOf(UUID.randomUUID().toString())}
    var workspace by remember{mutableIntStateOf(0)}
    LaunchedEffect(token){viewModel.select(token,state.hospital)}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(14.dp)){
        ScreenMasthead("Tu jornada profesional","Cuidar, paso a paso.")
        ExpressiveHero("AGENDA Y ATENCIÓN", "Presente en\ncada consulta.","${doctorHospitalName(state.hospital)} · Registra la atención en el hospital de origen.",doctor=true)
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            for(n in 1..3) {
                val code = "HOSPITAL-$n"
                FilterChip(selected=state.hospital==code,onClick={patientId="";selectedAppointment=null;viewModel.select(token,code)},enabled=!state.busy,label={Text(doctorHospitalName(code))})
            }
        }
        if(state.busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        state.message?.let{message->AccentCard{Text(message,style=MaterialTheme.typography.bodyMedium)}}
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            listOf("Agenda","Atención","Permisos").forEachIndexed{index,label->
                FilterChip(selected=workspace==index,onClick={workspace=index},label={Text(label)},modifier=Modifier.weight(1f))
            }
        }
        if(patientId.isNotBlank())Surface(color=MaterialTheme.colorScheme.primaryContainer,shape=MaterialTheme.shapes.large){
            Text("Paciente $patientId"+(selectedAppointment?.let{" · Cita $it"}?:""),Modifier.padding(horizontal=16.dp,vertical=12.dp),style=MaterialTheme.typography.labelLarge)
        }
        when(workspace){
            0->{
                SectionLabel("Tu agenda asignada","Selecciona una cita para continuar la atención")
                if(state.agenda.isEmpty())AccentCard{Text("No hay citas asignadas disponibles.")}
                val density=LocalDensity.current
                for(raw in state.agenda){val a=JSONObject(raw)
                    val appointmentId=a.optLong("id")
                    val appointmentStatus=a.optString("status")
                    var swipeOffset by remember(state.hospital,appointmentId){mutableFloatStateOf(0f)}
                    val swipeThreshold=with(density){96.dp.toPx()}
                    val recordId = a.optLong("patientRecordId")
                    val agendaPatientName = a.optString("patientName")
                        .takeIf { it.isNotBlank() && !it.equals("null null", ignoreCase = true) && !it.equals("null", ignoreCase = true) }
                    val linkedPatientName = state.patients.asSequence()
                        .map { JSONObject(it) }
                        .firstOrNull { it.optLong("recordId") == recordId }
                        ?.let { patient ->
                            listOf(patient.optString("firstName"), patient.optString("lastName"))
                                .filter { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
                                .joinToString(" ")
                                .takeIf(String::isNotBlank)
                        }
                    val patientDisplayName = agendaPatientName ?: linkedPatientName ?: "Paciente #$recordId"
                    Box(Modifier.fillMaxWidth()){
                      Surface(Modifier.matchParentSize().padding(vertical=4.dp),shape=MaterialTheme.shapes.large,
                        color=if(swipeOffset<0)MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer){
                        Box(Modifier.fillMaxSize().padding(horizontal=24.dp),contentAlignment=if(swipeOffset<0)Alignment.CenterEnd else Alignment.CenterStart){
                          Text(if(swipeOffset<0)"Cancelar cita" else "Completar cita",style=MaterialTheme.typography.labelLarge,
                            color=if(swipeOffset<0)MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer)
                        }
                      }
                      AccentCard(Modifier.offset{IntOffset(swipeOffset.roundToInt(),0)}.pointerInput(state.hospital,appointmentId,appointmentStatus,state.busy){
                        detectHorizontalDragGestures(
                          onHorizontalDrag={_,delta->swipeOffset=(swipeOffset+delta).coerceIn(-swipeThreshold*1.5f,swipeThreshold*1.5f)},
                          onDragEnd={
                            val action=when{
                              !state.busy&&swipeOffset>=swipeThreshold&&appointmentStatus=="EN_ATENCION"->"COMPLETE"
                              !state.busy&&swipeOffset<=-swipeThreshold&&appointmentStatus=="CONFIRMADA"->"CANCEL"
                              else->null
                            }
                            swipeOffset=0f
                            if(action!=null)viewModel.save(token,"estado-cita",mapOf("action" to action),appointmentId)
                          },
                          onDragCancel={swipeOffset=0f}
                        )
                      }){
                        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                            Text("Cita ${a.optLong("id")}",style=MaterialTheme.typography.titleLarge)
                            StatusPill(when(a.optString("status")){"CONFIRMADA"->"Confirmada";"EN_ATENCION"->"En atención";"COMPLETADA"->"Completada";"NO_ASISTIO"->"No asistió";else->a.optString("status")},positive=a.optString("status")=="CONFIRMADA")
                        }
                        Text(formatAppointmentDateTime(a.optString("start")),style=MaterialTheme.typography.titleMedium,color=MaterialTheme.colorScheme.primary)
                        Text(patientDisplayName,style=MaterialTheme.typography.bodyLarge)
                        Text("Servicio: ${a.optString("serviceCode")}",style=MaterialTheme.typography.bodyMedium)
                        Text(if(appointmentStatus=="CONFIRMADA")"Desliza ← para cancelar" else "Desliza → para completar",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick={patientId=a.optLong("patientRecordId").toString();selectedAppointment=a.optLong("id");workspace=1},modifier=Modifier.fillMaxWidth()){Text("Abrir espacio de atención")}
                        if(a.optString("status")=="CONFIRMADA")Button(onClick={viewModel.save(token,"estado-cita",mapOf("action" to "START"),a.optLong("id"))},enabled=!state.busy,modifier=Modifier.fillMaxWidth()){Text("Iniciar atención")}
                        if(a.optString("status")=="EN_ATENCION")Button(onClick={viewModel.save(token,"estado-cita",mapOf("action" to "COMPLETE"),a.optLong("id"))},enabled=!state.busy,modifier=Modifier.fillMaxWidth()){Text("Finalizar atención")}
                    }
                    }
                }
                SectionLabel("Pacientes autorizados","La relación asistencial determina qué pacientes puedes consultar")
                for(raw in state.patients){val p=JSONObject(raw)
                    OutlinedButton(onClick={selectedAppointment=null;patientId=p.optLong("recordId").toString();viewModel.history(token,p.optLong("recordId"));workspace=1},modifier=Modifier.fillMaxWidth()){
                        Text("${p.optString("firstName")} ${p.optString("lastName")} · ${p.optLong("recordId")}")
                    }
                }
                if(state.patients.isEmpty())Text("El hospital no devolvió pacientes autorizados.",color=MaterialTheme.colorScheme.onSurfaceVariant)
            }
            1->{
                AccentCard(Modifier.animateContentSize()){
                    SectionLabel("Una atención bien documentada","El original queda en este hospital")
                    OutlinedTextField(patientId,{patientId=it},label={Text("Identificador hospitalario del paciente")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(title,{title=it},label={Text("Diagnóstico / descripción clínica")},modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(details,{details=it},label={Text("Tratamiento / indicaciones")},modifier=Modifier.fillMaxWidth(),minLines=3)
                    selectedAppointment?.let{Text("Atención vinculada a la cita $it",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)}
                    Button(onClick={patientId.toLongOrNull()?.let{viewModel.save(token,"atenciones",mapOf("patientId" to it,"title" to title,"details" to details,"date" to LocalDate.now().toString())+(selectedAppointment?.let{mapOf("appointmentId" to it)}?:emptyMap()))}},enabled=!state.busy&&patientId.toLongOrNull()!=null&&title.isNotBlank()&&details.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text("Guardar atención en hospital")}
                }
                AccentCard{
                    SectionLabel("Registro estructurado","Selecciona el tipo de información clínica")
                    val categories=listOf("OBSERVATION" to "Observación","DIAGNOSIS" to "Diagnóstico","DISEASE" to "Enfermedad","ALLERGY" to "Alergia","IMMUNIZATION" to "Vacuna","MEDICATION" to "Medicamento","PRESCRIPTION" to "Prescripción","SURGERY" to "Cirugía","PROCEDURE" to "Procedimiento","LAB_RESULT" to "Laboratorio")
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        categories.forEach{(code,label)->FilterChip(selected=category==code,onClick={category=code},label={Text(label)})}
                    }
                    Text("Descripción: ${title.ifBlank{"Completa la descripción clínica arriba"}}",style=MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(value,{value=it},label={Text("Resultado / detalle, si corresponde")},modifier=Modifier.fillMaxWidth())
                    Button(onClick={patientId.toLongOrNull()?.let{viewModel.save(token,"registros-clinicos",mapOf("patientId" to it,"category" to category,"text" to title,"value" to value,"occurredAt" to LocalDate.now().toString(),"status" to "FINAL","operationRef" to operationRef))}},enabled=!state.busy&&patientId.toLongOrNull()!=null&&title.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text("Guardar registro clínico")}
                    TextButton(onClick={operationRef=UUID.randomUUID().toString();title="";value=""}){Text("Preparar otro registro")}
                }
            }
            2->{
                AccentCard{
                    SectionLabel("Antecedentes","Fundamento clínico de la indicación")
                    OutlinedTextField(patientId,{patientId=it},label={Text("Identificador hospitalario del paciente")},singleLine=true,modifier=Modifier.fillMaxWidth())
                    TextButton(onClick={patientId.toLongOrNull()?.let{viewModel.history(token,it)}},enabled=!state.busy&&patientId.toLongOrNull()!=null){Text("Consultar antecedentes")}
                    for(raw in state.history){val h=JSONObject(raw);Text("${h.optLong("recordId")} · ${h.optString("description")}")}
                    OutlinedTextField(title,{title=it},label={Text("Descripción del antecedente")},modifier=Modifier.fillMaxWidth())
                    OutlinedButton(onClick={patientId.toLongOrNull()?.let{viewModel.save(token,"antecedentes",mapOf("patientId" to it,"description" to title,"date" to LocalDate.now().toString()))}},enabled=!state.busy&&patientId.toLongOrNull()!=null&&title.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text("Registrar antecedente clínico")}
                }
                AccentCard{
                    SectionLabel("Autorización médica","Vinculada al antecedente del paciente")
                    OutlinedTextField(historyId,{historyId=it},label={Text("ID del antecedente que la fundamenta")},modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(serviceCode,{serviceCode=it},label={Text("Código del servicio restringido")},modifier=Modifier.fillMaxWidth())
                    OutlinedTextField(details,{details=it},label={Text("Justificación médica")},modifier=Modifier.fillMaxWidth(),minLines=3)
                    OutlinedTextField(expires,{expires=it},label={Text("Vencimiento AAAA-MM-DD")},modifier=Modifier.fillMaxWidth())
                    Button(onClick={val p=patientId.toLongOrNull();val h=historyId.toLongOrNull();if(p!=null&&h!=null)viewModel.save(token,"autorizaciones",mapOf("patientId" to p,"historyId" to h,"serviceCode" to serviceCode,"justification" to details,"validUntil" to expires,"allowedUses" to 1,"scope" to "SERVICE"))},enabled=!state.busy&&patientId.toLongOrNull()!=null&&historyId.toLongOrNull()!=null&&details.length>=10&&serviceCode.isNotBlank()&&expires.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text("Emitir autorización médica")}
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

private fun formatAppointmentDateTime(value: String): String = try {
    LocalDateTime.parse(value).format(DateTimeFormatter.ofPattern("dd/MM/yyyy · HH:mm"))
} catch (_: Exception) {
    value.replace("T", " · ").take(16)
}
