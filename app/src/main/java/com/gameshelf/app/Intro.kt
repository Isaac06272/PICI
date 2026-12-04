package com.gameshelf.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private const val INTRO_MS = 3400

/** 0..1 progress of [p] through the window [a]..[b]. */
private fun seg(p: Float, a: Float, b: Float) = ((p - a) / (b - a)).coerceIn(0f, 1f)

private fun easeOut(x: Float) = 1f - (1f - x) * (1f - x) * (1f - x)

/** Overshoots a little before settling, like something landing. */
private fun easeBack(x: Float): Float {
    val c = 1.9f
    val y = x - 1f
    return 1f + (c + 1f) * y * y * y + c * y * y
}

private class Particle(val x: Float, val y: Float, val speed: Float, val size: Float, val delay: Float)

/**
 * Startup animation, in the spirit of a console boot: light gathers, the console icons spiral in,
 * a flash, then the logo lands. Tap or press any button to skip.
 */
@Composable
fun IntroScreen(onDone: () -> Unit) {
    val t = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var finished by remember { mutableStateOf(false) }
    fun finish() {
        if (!finished) {
            finished = true
            onDone()
        }
    }
    LaunchedEffect(Unit) {
        // Give the sound a moment to be ready on the very first run.
        var waited = 0
        while (!Sfx.isReady(Sfx.Sound.BOOT) && waited < 700) {
            delay(50); waited += 50
        }
        Sfx.play(Sfx.Sound.BOOT)
        t.animateTo(1f, tween(INTRO_MS, easing = LinearEasing))
        finish()
    }
    LaunchedEffect(Unit) {
        Gamepad.unhandled.collect {
            // Any button skips straight to the fade-out.
            if (t.value < 0.86f) scope.launch { t.snapTo(0.86f); t.animateTo(1f, tween(350)); finish() }
        }
    }

    val particles = remember {
        val r = Random(42)
        List(70) { Particle(r.nextFloat(), r.nextFloat(), 0.05f + r.nextFloat() * 0.15f, 1f + r.nextFloat() * 2.5f, r.nextFloat() * 0.3f) }
    }
    val orbiters = remember {
        listOf(GameSystem.NES, GameSystem.GBA, GameSystem.N64, GameSystem.PS1, GameSystem.NDS, GameSystem.ARCADE, GameSystem.GENESIS, GameSystem.DOS)
    }

    val p = t.value
    val fadeOut = 1f - seg(p, 0.88f, 1f)

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fadeOut }
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures {
                    if (t.value < 0.86f) scope.launch { t.snapTo(0.86f); t.animateTo(1f, tween(350)); finish() }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val center = Offset(w / 2f, h / 2f)

            // Deep glow that slowly fills the screen.
            val glow = easeOut(seg(p, 0f, 0.5f))
            drawRect(
                Brush.radialGradient(
                    listOf(Brand.Glow.copy(alpha = 0.55f * glow), Color(0xFF120A30).copy(alpha = glow), Color.Black),
                    center = center,
                    radius = maxOf(w, h) * (0.4f + 0.5f * glow),
                )
            )
            drawWaves(p * 2.5f, Brand.Glow.copy(alpha = glow))

            // Rising dust of light.
            for (pt in particles) {
                val local = seg(p, pt.delay, 1f)
                if (local <= 0f) continue
                val y = ((pt.y - local * pt.speed * 3f) % 1f + 1f) % 1f
                val a = (sin(local * PI).toFloat() * 0.8f).coerceAtLeast(0f)
                drawCircle(Color.White.copy(alpha = a * 0.6f), pt.size * density / 2f, Offset(pt.x * w, y * h))
            }

            // Horizontal light streak that opens out from the centre.
            val streak = easeOut(seg(p, 0.08f, 0.5f)) * (1f - seg(p, 0.6f, 0.8f))
            if (streak > 0f) {
                val half = w * 0.55f * streak
                drawLine(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, Brand.Accent.copy(alpha = 0.9f), Color.White, Brand.Accent.copy(alpha = 0.9f), Color.Transparent),
                        startX = center.x - half, endX = center.x + half,
                    ),
                    Offset(center.x - half, center.y), Offset(center.x + half, center.y),
                    strokeWidth = 2.dp.toPx(),
                )
                drawLine(
                    Brush.horizontalGradient(
                        listOf(Color.Transparent, Brand.AccentHot.copy(alpha = 0.25f), Color.Transparent),
                        startX = center.x - half, endX = center.x + half,
                    ),
                    Offset(center.x - half, center.y), Offset(center.x + half, center.y),
                    strokeWidth = 18.dp.toPx(),
                )
            }

            // The flash as everything comes together.
            val flash = seg(p, 0.5f, 0.53f) * (1f - seg(p, 0.53f, 0.75f))
            if (flash > 0f) {
                drawCircle(
                    Brush.radialGradient(
                        listOf(Color.White.copy(alpha = 0.95f * flash), Brand.Accent.copy(alpha = 0.4f * flash), Color.Transparent),
                        center = center,
                        radius = maxOf(w, h) * 0.6f,
                    ),
                    radius = maxOf(w, h) * 0.6f,
                    center = center,
                )
            }
        }

        // Console icons spiralling into the centre.
        val spiral = seg(p, 0.12f, 0.52f)
        if (spiral in 0.001f..0.999f) {
            for ((i, s) in orbiters.withIndex()) {
                val angle = (i.toFloat() / orbiters.size) * 2f * PI.toFloat() + spiral * 2.4f * PI.toFloat()
                val radius = 170f * (1f - easeOut(spiral))
                val a = seg(spiral, 0f, 0.25f) * (1f - seg(spiral, 0.85f, 1f))
                Box(
                    Modifier.graphicsLayer {
                        translationX = cos(angle) * radius * density
                        translationY = sin(angle) * radius * density
                        alpha = a
                        rotationZ = spiral * 90f
                    }
                ) {
                    SystemIcon(s, Modifier.size(34.dp), tint = systemTint(s))
                }
            }
        }

        // Logo and name.
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val logo = seg(p, 0.5f, 0.68f)
            AppLogo(
                Modifier
                    .size(112.dp)
                    .graphicsLayer {
                        val sc = if (logo > 0f) 0.5f + 0.5f * easeBack(logo) else 0f
                        scaleX = sc; scaleY = sc
                        alpha = logo
                    }
            )
            Spacer(Modifier.height(22.dp))
            val name = easeOut(seg(p, 0.6f, 0.8f))
            Text(
                "GAME SHELF",
                style = GameType.logo.copy(fontSize = 34.sp, letterSpacing = (2f + 16f * (1f - name)).sp),
                color = Color.White,
                modifier = Modifier.graphicsLayer { alpha = name },
            )
            Spacer(Modifier.height(8.dp))
            val tag = seg(p, 0.7f, 0.85f)
            Text(
                "EVERY GAME. ONE SHELF.",
                style = GameType.eyebrow.copy(letterSpacing = 4.sp),
                color = Brand.Accent,
                modifier = Modifier.graphicsLayer { alpha = tag },
            )
        }
    }
}
