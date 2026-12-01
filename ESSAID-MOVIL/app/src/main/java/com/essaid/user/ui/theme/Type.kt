package com.essaid.user.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private fun editorial(size:Int,line:Int,weight:FontWeight,spacing:Float=0f)=TextStyle(
    fontFamily=FontFamily.SansSerif,fontWeight=weight,fontSize=size.sp,lineHeight=line.sp,letterSpacing=spacing.sp,
)
val Typography = Typography(
    displayLarge=editorial(52,56,FontWeight.ExtraBold,-2f),
    displayMedium=editorial(42,46,FontWeight.ExtraBold,-1.5f),
    displaySmall=editorial(34,39,FontWeight.Bold,-1f),
    headlineLarge=editorial(30,35,FontWeight.Bold,-0.8f),
    headlineMedium=editorial(27,33,FontWeight.Bold,-0.6f),
    headlineSmall=editorial(24,30,FontWeight.Bold,-0.5f),
    titleLarge=editorial(21,27,FontWeight.Bold,-0.3f),
    titleMedium=editorial(17,23,FontWeight.SemiBold),
    titleSmall=editorial(15,21,FontWeight.SemiBold),
    bodyLarge=editorial(16,25,FontWeight.Normal),bodyMedium=editorial(14,22,FontWeight.Normal),
    bodySmall=editorial(12,18,FontWeight.Normal),labelLarge=editorial(14,20,FontWeight.Bold),
    labelMedium=editorial(12,17,FontWeight.SemiBold,0.3f),labelSmall=editorial(11,16,FontWeight.SemiBold,0.4f),
)
