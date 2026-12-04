package com.gameshelf.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object Brand {
    val Background = Color(0xFF0B0E13)
    val Surface = Color(0xFF141920)
    val SurfaceHigh = Color(0xFF1B212A)
    val SurfaceHighest = Color(0xFF232A35)
    val Outline = Color(0xFF2A313C)
    val Accent = Color(0xFFF5B841)
    val OnAccent = Color(0xFF231900)
    val Text = Color(0xFFE9ECF1)
    val TextDim = Color(0xFF8E97A6)
    val Danger = Color(0xFFFF6B6B)
}

fun systemColor(system: GameSystem) = Color(system.color)

private val colors = darkColorScheme(
    primary = Brand.Accent,
    onPrimary = Brand.OnAccent,
    primaryContainer = Brand.Accent.copy(alpha = 0.16f),
    onPrimaryContainer = Brand.Accent,
    secondary = Brand.TextDim,
    onSecondary = Brand.Background,
    secondaryContainer = Brand.SurfaceHighest,
    onSecondaryContainer = Brand.Text,
    background = Brand.Background,
    onBackground = Brand.Text,
    surface = Brand.Surface,
    onSurface = Brand.Text,
    surfaceVariant = Brand.SurfaceHigh,
    onSurfaceVariant = Brand.TextDim,
    surfaceContainerLowest = Brand.Background,
    surfaceContainerLow = Brand.Surface,
    surfaceContainer = Brand.Surface,
    surfaceContainerHigh = Brand.SurfaceHigh,
    surfaceContainerHighest = Brand.SurfaceHighest,
    outline = Brand.Outline,
    outlineVariant = Brand.Outline,
    error = Brand.Danger,
)

private val base = Typography()
private val type = base.copy(
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = type, content = content)
}
