package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Fallback NeonMix Signature Palette (Electric Cyan + Vivid Magenta + Ultraviolet)
val NeonCyan = Color(0xFF00F5D4)
val NeonOnCyan = Color(0xFF00201A)
val NeonCyanContainer = Color(0xFF004D40)
val NeonOnCyanContainer = Color(0xFF9DFCEB)

val NeonMagenta = Color(0xFFFF2E93)
val NeonOnMagenta = Color(0xFF2B0015)
val NeonMagentaContainer = Color(0xFF660033)
val NeonOnMagentaContainer = Color(0xFFFFD8E7)

val NeonViolet = Color(0xFF9D4EDD)
val NeonOnViolet = Color(0xFF1A0033)
val NeonVioletContainer = Color(0xFF3E1866)
val NeonOnVioletContainer = Color(0xFFEDD6FF)

val DeepObsidianBg = Color(0xFF070812)
val DeepObsidianSurface = Color(0xFF0D0F1D)
val DeepObsidianSurfaceHigh = Color(0xFF171A2E)
val DeepObsidianSurfaceHighest = Color(0xFF212540)
val DeepObsidianOutline = Color(0xFF3B4166)

// Light mode expressive neon fallback
val NeonCyanLight = Color(0xFF008F7A)
val NeonMagentaLight = Color(0xFFD6006B)
val NeonVioletLight = Color(0xFF6F2DBD)
val LightNeonBg = Color(0xFFF6F7FC)
val LightNeonSurface = Color(0xFFFFFFFF)
val LightNeonSurfaceHigh = Color(0xFFECEFF8)

@Immutable
data class WallpaperPaletteInfo(
    val isDynamicColorSupported: Boolean = false,
    val hasSystemWallpaperColors: Boolean = false,
    val wallpaperSupportsDarkText: Boolean = false,
    val rawPrimary: Color = NeonCyan,
    val rawSecondary: Color = NeonViolet,
    val rawTertiary: Color = NeonMagenta,
    val neonPrimary: Color = NeonCyan,
    val neonSecondary: Color = NeonViolet,
    val neonTertiary: Color = NeonMagenta,
)
