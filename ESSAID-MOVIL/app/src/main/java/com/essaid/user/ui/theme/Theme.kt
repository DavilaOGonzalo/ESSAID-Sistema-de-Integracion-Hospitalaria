package com.essaid.user.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = EssAidPrimary,
    onPrimary = EssAidOnPrimary,
    primaryContainer = EssAidPrimaryContainer,
    onPrimaryContainer = EssAidOnPrimaryContainer,
    secondary = EssAidSecondary,
    secondaryContainer = EssAidSecondaryContainer,
    onSecondaryContainer = EssAidOnSecondaryContainer,
    tertiary = Color(0xFF934B33),
    tertiaryContainer = ExpressiveColors.Coral,
    onTertiaryContainer = Color(0xFF462012),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFFDFA),
    surfaceContainer = Color(0xFFF0EDF6),
    surfaceContainerHigh = Color(0xFFEAE5F0),
    surfaceContainerHighest = Color(0xFFE0DCE9),
    outlineVariant = Color(0xFFDBD5E5),
    background = EssAidBackground,
    onBackground = EssAidOnBackground,
    surface = EssAidBackground,
    onSurface = EssAidOnBackground,
    surfaceVariant = EssAidSecondaryContainer,
    onSurfaceVariant = Color(0xFF625F73),
    error = EssAidError,
    errorContainer = EssAidErrorContainer,
    onErrorContainer = EssAidOnErrorContainer,
)

private val DarkColors = darkColorScheme(
    primary = ColorTokens.DarkPrimary,
    onPrimary = ColorTokens.DarkOnPrimary,
    primaryContainer = ColorTokens.DarkPrimaryContainer,
    onPrimaryContainer = ColorTokens.DarkOnPrimaryContainer,
    secondary = ColorTokens.DarkSecondary,
    secondaryContainer = ColorTokens.DarkSecondaryContainer,
    onSecondaryContainer = ColorTokens.DarkOnSecondaryContainer,
    background = Color(0xFF15141D),
    onBackground = Color(0xFFF1ECF8),
    surface = Color(0xFF15141D),
    onSurface = Color(0xFFF1ECF8),
    surfaceVariant = Color(0xFF35313F),
    onSurfaceVariant = Color(0xFFCCC4D8),
    surfaceContainerLow = Color(0xFF1E1B28),
    surfaceContainer = Color(0xFF25212F),
    surfaceContainerHigh = Color(0xFF302B3B),
    surfaceContainerHighest = Color(0xFF3B3547),
    tertiaryContainer = Color(0xFF663C31),
    onTertiaryContainer = Color(0xFFFFDACE),
    error = ColorTokens.DarkError,
    errorContainer = ColorTokens.DarkErrorContainer,
    onErrorContainer = ColorTokens.DarkOnErrorContainer,
)

@Composable
fun EssAidTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography,
        shapes = Shapes(extraSmall=RoundedCornerShape(10.dp),small=RoundedCornerShape(16.dp),
            medium=RoundedCornerShape(22.dp),large=RoundedCornerShape(28.dp),extraLarge=RoundedCornerShape(36.dp)),
        content = content,
    )
}

private object ColorTokens {
    val DarkPrimary = Color(0xFFC8BCFF)
    val DarkOnPrimary = EssAidOnPrimaryContainer
    val DarkPrimaryContainer = Color(0xFF3D3091)
    val DarkOnPrimaryContainer = EssAidPrimaryContainer
    val DarkSecondary = Color(0xFF9DDFC7)
    val DarkSecondaryContainer = Color(0xFF164C40)
    val DarkOnSecondaryContainer = Color(0xFFB9F1DD)
    val DarkError = Color(0xFFFFB4AB)
    val DarkErrorContainer = Color(0xFF93000A)
    val DarkOnErrorContainer = Color(0xFFFFDAD6)
}
