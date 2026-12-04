package com.gameshelf.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import android.graphics.Typeface
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object Brand {
    val Background = Color(0xFF07080F)
    val Surface = Color(0xFF10121D)
    val SurfaceHigh = Color(0xFF171A29)
    val SurfaceHighest = Color(0xFF212538)
    val Outline = Color(0xFF272B40)
    val Accent = Color(0xFFF5B841)
    val AccentHot = Color(0xFFFF7A45)
    val Glow = Color(0xFF6D4CFF)
    val OnAccent = Color(0xFF231900)
    val Text = Color(0xFFEEF0F7)
    val TextDim = Color(0xFF8D93AD)
    val Danger = Color(0xFFFF6B6B)

    val AccentGradient = Brush.horizontalGradient(listOf(Accent, AccentHot))
}

fun systemColor(system: GameSystem) = Color(system.color)

/** A brighter version of a system colour, readable as an icon tint on the dark background. */
fun systemTint(system: GameSystem): Color {
    val c = systemColor(system)
    return if (c.luminance() < 0.3f) lerp(c, Color.White, 0.45f) else c
}

/** The dark end of a system's gradient. */
fun deep(c: Color) = Color(
    red = c.red * 0.32f + 0.02f,
    green = c.green * 0.32f + 0.02f,
    blue = c.blue * 0.32f + 0.05f,
    alpha = 1f,
)

/** Condensed bold face for titles: reads like a game menu. */
val DisplayFont = FontFamily(Typeface.create("sans-serif-condensed", Typeface.BOLD))

object GameType {
    val logo = TextStyle(
        fontFamily = DisplayFont, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic,
        fontSize = 26.sp, letterSpacing = 0.5.sp,
    )
    val hero = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 28.sp)
    val section = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 17.sp, letterSpacing = 1.4.sp)
    val eyebrow = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 13.sp, letterSpacing = 0.4.sp)
    val button = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 16.sp, letterSpacing = 1.6.sp)
}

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
    headlineMedium = base.headlineMedium.copy(fontFamily = DisplayFont, fontWeight = FontWeight.Bold),
    headlineSmall = base.headlineSmall.copy(fontFamily = DisplayFont, fontWeight = FontWeight.Bold),
    titleLarge = base.titleLarge.copy(fontFamily = DisplayFont, fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = type, content = content)
}
