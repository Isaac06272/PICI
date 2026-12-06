package com.isaac.mimicam

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Pink = Color(0xFFFF5FA2)
val PinkDeep = Color(0xFFE23E86)
val PinkSoft = Color(0xFFFFD6E7)
val PinkBg = Color(0xFFFFF0F6)
val Plum = Color(0xFF3B2A4A)

@Composable
fun MimiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Pink,
            onPrimary = Color.White,
            secondary = Plum,
            onSecondary = Color.White,
            background = PinkBg,
            onBackground = Plum,
            surface = Color.White,
            onSurface = Plum,
        ),
        content = content,
    )
}
