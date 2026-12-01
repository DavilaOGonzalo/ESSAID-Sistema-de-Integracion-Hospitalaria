package com.essaid.user.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.Role
import com.essaid.user.ui.theme.ExpressiveColors

/** Decorative geometry only: never represents clinical measurements or API data. */
@Composable
fun OrganicBackdrop(modifier:Modifier=Modifier, content:@Composable BoxScope.()->Unit) {
    val colors=MaterialTheme.colorScheme
    Box(modifier.background(colors.background)) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(colors.primary.copy(alpha=.055f),size.width*.62f,Offset(size.width,size.height*.14f))
            drawCircle(colors.secondary.copy(alpha=.055f),size.width*.54f,Offset(0f,size.height*.76f))
        }
        content()
    }
}

@Composable
fun ExpressiveHero(eyebrow:String,title:String,subtitle:String,doctor:Boolean=false,modifier:Modifier=Modifier) {
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit){appeared=true}
    val entrance by animateFloatAsState(if(appeared)1f else 0f,tween(450),label="hero entrance")
    val start=if(doctor)Color(0xFF075C54) else ExpressiveColors.Indigo
    val end=if(doctor)Color(0xFF176F63) else Color(0xFF6A59C1)
    Box(modifier.fillMaxWidth().graphicsLayer{alpha=entrance;translationY=(1f-entrance)*18f}
        .clip(RoundedCornerShape(topStart=32.dp,topEnd=32.dp,bottomEnd=12.dp,bottomStart=32.dp))
        .background(Brush.linearGradient(listOf(start,end)))) {
        Canvas(Modifier.matchParentSize()) {
            drawCircle(Color.White.copy(alpha=.10f),size.width*.34f,Offset(size.width*.97f,size.height*.08f))
            drawCircle(Color.White.copy(alpha=.08f),size.width*.29f,Offset(size.width*.99f,size.height*.93f))
            val curve=Path().apply{moveTo(size.width*.6f,size.height);cubicTo(size.width*.3f,size.height*.1f,size.width*1.1f,size.height*.9f,size.width,size.height*.1f)}
            drawPath(curve,Color.White.copy(alpha=.20f),style=Stroke(2.dp.toPx()))
        }
        Column(Modifier.padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Surface(color=Color.White.copy(alpha=.16f),shape=CircleShape){Text(eyebrow,Modifier.padding(horizontal=12.dp,vertical=6.dp),color=Color.White,style=MaterialTheme.typography.labelSmall)}
            Text(title,color=Color.White,style=MaterialTheme.typography.displaySmall)
            Text(subtitle,color=Color.White.copy(alpha=.9f),style=MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun ScreenMasthead(kicker:String,title:String,description:String?=null,modifier:Modifier=Modifier) {
    Column(modifier.fillMaxWidth().padding(vertical=8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
        Text(kicker.uppercase(),color=MaterialTheme.colorScheme.secondary,style=MaterialTheme.typography.labelSmall)
        Text(title,style=MaterialTheme.typography.headlineLarge)
        description?.let{Text(it,color=MaterialTheme.colorScheme.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium)}
    }
}

@Composable
fun BentoAction(title:String,description:String,icon:ImageVector,tint:Color,onClick:()->Unit,modifier:Modifier=Modifier) {
    Card(onClick=onClick,modifier=modifier.heightIn(min=164.dp),
        shape=RoundedCornerShape(topStart=26.dp,topEnd=26.dp,bottomEnd=26.dp,bottomStart=10.dp),
        colors=CardDefaults.cardColors(containerColor=tint,contentColor=ExpressiveColors.Ink)) {
        Column(Modifier.fillMaxWidth().padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                Icon(icon,null,Modifier.size(28.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward,null,Modifier.size(19.dp))
            }
            Text(title,style=MaterialTheme.typography.titleLarge)
            Text(description,style=MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun SectionLabel(title:String,caption:String?=null) {
    Column(Modifier.padding(top=8.dp,bottom=4.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
        Text(title,style=MaterialTheme.typography.titleLarge)
        caption?.let{Text(it,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)}
    }
}

@Composable
fun AccentCard(modifier:Modifier=Modifier,content:@Composable ColumnScope.()->Unit) {
    Card(modifier.fillMaxWidth(),shape=RoundedCornerShape(28.dp),
        colors=CardDefaults.cardColors(containerColor=MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp),content=content)
    }
}

data class DockDestination(val id:Int,val label:String,val icon:ImageVector)

@Composable
fun FloatingDock(destinations:List<DockDestination>,selected:Int,onSelect:(Int)->Unit) {
    Surface(modifier=Modifier.padding(horizontal=16.dp,vertical=10.dp).fillMaxWidth(),
        shape=RoundedCornerShape(30.dp),color=MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation=12.dp,tonalElevation=3.dp) {
        Row(Modifier.padding(7.dp),horizontalArrangement=Arrangement.spacedBy(3.dp)) {
            destinations.forEach { destination ->
                val active=destination.id==selected
                val scale by animateFloatAsState(if(active)1.12f else 1f,tween(220),label="dock icon scale")
                val color by animateColorAsState(if(active)MaterialTheme.colorScheme.primaryContainer else Color.Transparent,tween(220),label="dock color")
                Surface(onClick={onSelect(destination.id)},modifier=Modifier.weight(1f).semantics{this.selected=active;this.role=Role.Tab},shape=RoundedCornerShape(24.dp),color=color){
                    Column(Modifier.heightIn(min=58.dp).padding(horizontal=2.dp,vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)){
                        Icon(destination.icon,contentDescription=null,modifier=Modifier.size(22.dp).graphicsLayer{scaleX=scale;scaleY=scale},tint=if(active)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(destination.label,style=MaterialTheme.typography.labelSmall,maxLines=1,overflow=TextOverflow.Ellipsis,color=if(active)MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun StatusPill(label:String,positive:Boolean=false){
    val colors=MaterialTheme.colorScheme
    Surface(shape=CircleShape,color=if(positive)colors.secondaryContainer else colors.primaryContainer,
        contentColor=if(positive)colors.onSecondaryContainer else colors.onPrimaryContainer){
        Text(label,Modifier.padding(horizontal=12.dp,vertical=7.dp),style=MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun DateTile(isoDate:String){
    val date=remember(isoDate){runCatching{java.time.LocalDate.parse(isoDate.take(10))}.getOrNull()}
    Surface(shape=RoundedCornerShape(20.dp),color=MaterialTheme.colorScheme.primaryContainer){
        Column(Modifier.padding(horizontal=17.dp,vertical=12.dp),horizontalAlignment=Alignment.CenterHorizontally){
            Text(date?.dayOfMonth?.toString()?:isoDate,style=MaterialTheme.typography.headlineMedium,color=MaterialTheme.colorScheme.onPrimaryContainer)
            date?.let{Text(it.format(java.time.format.DateTimeFormatter.ofPattern("MMM",java.util.Locale("es","PE"))).uppercase(),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onPrimaryContainer)}
        }
    }
}
