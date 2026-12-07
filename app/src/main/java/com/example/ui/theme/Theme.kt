package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val FallbackDarkColorScheme = darkColorScheme(
    primary = NeonCyan,
    onPrimary = NeonOnCyan,
    primaryContainer = NeonCyanContainer,
    onPrimaryContainer = NeonOnCyanContainer,
    secondary = NeonViolet,
    onSecondary = NeonOnViolet,
    secondaryContainer = NeonVioletContainer,
    onSecondaryContainer = NeonOnVioletContainer,
    tertiary = NeonMagenta,
    onTertiary = NeonOnMagenta,
    tertiaryContainer = NeonMagentaContainer,
    onTertiaryContainer = NeonOnMagentaContainer,
)

private val FallbackLightColorScheme = lightColorScheme(
    primary = NeonCyanLight,
    secondary = NeonVioletLight,
    tertiary = NeonMagentaLight,
)

// Material 3 Expressive Shapes: generous organic corners & pill geometry
val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(32.dp),
    extraLarge = RoundedCornerShape(40.dp),
)

@Composable
fun NeonMixTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val baseScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> FallbackDarkColorScheme
        else -> FallbackLightColorScheme
    }

    val colorScheme = applyShadedBackdrop(baseScheme, darkTheme)

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = ExpressiveShapes,
        content = content,
    )
}

/**
 * Slightly darkens/shades the Material You backdrop surfaces so neon backlighting
 * stands out clearly while preserving the system's dynamic color hue.
 */
private fun applyShadedBackdrop(scheme: ColorScheme, darkTheme: Boolean): ColorScheme {
    val shadowAnchor = if (darkTheme) Color(0xFF04050A) else Color(0xFF141622)
    val shadeFactor = if (darkTheme) 0.34f else 0.08f
    return scheme.copy(
        background = lerp(scheme.background, shadowAnchor, shadeFactor),
        surface = lerp(scheme.surface, shadowAnchor, shadeFactor * 0.9f),
        surfaceContainerLowest = lerp(scheme.surfaceContainerLowest, shadowAnchor, shadeFactor * 1.15f),
        surfaceContainerLow = lerp(scheme.surfaceContainerLow, shadowAnchor, shadeFactor * 0.45f),
    )
}
