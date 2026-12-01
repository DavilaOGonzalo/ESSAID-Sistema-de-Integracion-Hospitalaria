package com.essaid.user.presentation.hospital

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.essaid.user.data.repository.HospitalLink
import com.essaid.user.data.repository.HospitalLinkRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.essaid.user.ui.components.*

data class HospitalLinksState(val links:List<HospitalLink> = emptyList(), val loading:Boolean=false,val error:String?=null)
class HospitalLinksViewModel(private val repository:HospitalLinkRepository=HospitalLinkRepository()):ViewModel(){
    private val mutable=MutableStateFlow(HospitalLinksState());val state=mutable.asStateFlow()
    fun load(token:String)=operation { mutable.value=mutable.value.copy(links=repository.list(token)) }
    fun link(token:String,hospital:String)=operation { repository.link(token,hospital);mutable.value=mutable.value.copy(links=repository.list(token)) }
    fun revoke(token:String,hospital:String)=operation { repository.revoke(token,hospital);mutable.value=mutable.value.copy(links=repository.list(token)) }
    private fun operation(action:suspend ()->Unit){if(mutable.value.loading)return;viewModelScope.launch {
        mutable.value=mutable.value.copy(loading=true,error=null)
        try{action()}catch(e:CancellationException){throw e}catch(_:Exception){mutable.value=mutable.value.copy(error="No se pudo verificar la vinculación. El hospital debe tener tu identidad autorizada; el DNI por sí solo no concede acceso.")}
        finally{mutable.value=mutable.value.copy(loading=false)}
    }}
}

@Composable fun HospitalLinksScreen(token:String,viewModel:HospitalLinksViewModel){
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(token){viewModel.load(token)}
    val hospitals=listOf(
        "HOSPITAL-1" to "Hospital Nacional Arzobispo Loayza",
        "HOSPITAL-2" to "Hospital Nacional Cayetano Heredia",
        "HOSPITAL-3" to "Hospital Nacional Dos de Mayo",
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=16.dp,vertical=16.dp).padding(bottom=88.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        ScreenMasthead("Tú decides qué conectar", "Tu red, tus permisos.", "Cada hospital verifica tu identidad. Puedes retirar el consentimiento cuando lo necesites.")
        if(state.loading)LinearProgressIndicator(Modifier.fillMaxWidth())
        state.error?.let{Text(it,color=MaterialTheme.colorScheme.error)}
        for((hospital,name) in hospitals){
            val link=state.links.firstOrNull{it.hospital==hospital}
            var consent by remember(hospital,link?.status){mutableStateOf(false)}
            Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=if(link?.status=="VERIFIED")MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow)) { Column(Modifier.padding(22.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                Text(name,style=MaterialTheme.typography.titleLarge)
                Text(when(link?.status){"VERIFIED"->"Vinculación verificada";"REQUESTED"->"Pendiente de verificación";"REVOKED"->"Consentimiento retirado";else->"Sin vinculación"})
                if(link?.status=="VERIFIED"){
                    OutlinedButton(onClick={viewModel.revoke(token,hospital)},enabled=!state.loading){Text("Retirar consentimiento")}
                }else{
                    Row{Checkbox(checked=consent,onCheckedChange={consent=it});Text("Autorizo consultar y centralizar mis registros de este hospital.")}
                    Button(onClick={viewModel.link(token,hospital)},enabled=consent&&!state.loading){Text("Solicitar y verificar")}
                }
            }}
        }
        TextButton(onClick={viewModel.load(token)},enabled=!state.loading){Text("Actualizar estados")}
    }
}
