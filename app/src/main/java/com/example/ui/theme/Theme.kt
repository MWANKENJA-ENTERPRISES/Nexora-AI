package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val NexoraDarkColorScheme = darkColorScheme(
    primary = NexoraElectricBlue,
    onPrimary = NexoraWhite,
    primaryContainer = NexoraNavyElevated,
    onPrimaryContainer = NexoraCyanBlue,
    secondary = NexoraGold,
    onSecondary = NexoraObsidian,
    secondaryContainer = ColorTokens.GoldContainerDark,
    onSecondaryContainer = NexoraGoldLight,
    tertiary = NexoraCyanBlue,
    onTertiary = NexoraObsidian,
    background = NexoraDeepNavy,
    onBackground = NexoraWhite,
    surface = NexoraNavySurface,
    onSurface = NexoraWhite,
    surfaceVariant = NexoraNavyCard,
    onSurfaceVariant = NexoraSlateMuted,
    outline = NexoraBorderDark,
    error = NexoraCrimson,
    onError = NexoraWhite,
)

private val NexoraLightColorScheme = lightColorScheme(
    primary = NexoraElectricBlueLight,
    onPrimary = NexoraWhite,
    primaryContainer = NexoraLightSurfaceAlt,
    onPrimaryContainer = NexoraElectricBlueLight,
    secondary = NexoraGoldDark,
    onSecondary = NexoraWhite,
    secondaryContainer = ColorTokens.GoldContainerLight,
    onSecondaryContainer = NexoraLightText,
    tertiary = NexoraElectricBlue,
    onTertiary = NexoraWhite,
    background = NexoraLightBg,
    onBackground = NexoraLightText,
    surface = NexoraLightSurface,
    onSurface = NexoraLightText,
    surfaceVariant = NexoraLightSurfaceAlt,
    onSurfaceVariant = NexoraLightTextMuted,
    outline = NexoraLightBorder,
    error = NexoraCrimson,
    onError = NexoraWhite,
)

private object ColorTokens {
    val GoldContainerDark = androidx.compose.ui.graphics.Color(0xFF332305)
    val GoldContainerLight = androidx.compose.ui.graphics.Color(0xFFFEF3C7)
}

val NexoraShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
)

@Composable
fun NexoraTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) NexoraDarkColorScheme else NexoraLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = NexoraTypography,
        shapes = NexoraShapes,
        content = content,
    )
}
