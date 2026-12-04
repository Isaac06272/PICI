package com.gameshelf.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp

/**
 * Original line-art hardware icons, drawn in code on a 24×24 grid.
 * They're generic device shapes (a pad, a handheld, a disc…), not logos.
 */
enum class IconKind {
    PAD, PAD_ROUND, PAD_SIX, HANDHELD, HANDHELD_WIDE, DUAL_SCREEN, TRIDENT, DISC,
    PORTABLE, ARCADE, JOYSTICK, CUBE, HYBRID, MONITOR, FLOPPY, ALL,
}

val GameSystem.icon: IconKind
    get() = when (this) {
        GameSystem.NES, GameSystem.SMS, GameSystem.PCE -> IconKind.PAD
        GameSystem.SNES -> IconKind.PAD_ROUND
        GameSystem.GENESIS -> IconKind.PAD_SIX
        GameSystem.GB, GameSystem.GBC -> IconKind.HANDHELD
        GameSystem.GBA, GameSystem.GG, GameSystem.NGP, GameSystem.WS, GameSystem.LYNX -> IconKind.HANDHELD_WIDE
        GameSystem.NDS, GameSystem.N3DS -> IconKind.DUAL_SCREEN
        GameSystem.N64 -> IconKind.TRIDENT
        GameSystem.PS1 -> IconKind.DISC
        GameSystem.PSP -> IconKind.PORTABLE
        GameSystem.ARCADE -> IconKind.ARCADE
        GameSystem.ATARI2600, GameSystem.ATARI7800 -> IconKind.JOYSTICK
        GameSystem.GAMECUBE -> IconKind.CUBE
        GameSystem.SWITCH -> IconKind.HYBRID
        GameSystem.PC -> IconKind.MONITOR
        GameSystem.DOS, GameSystem.SCUMMVM -> IconKind.FLOPPY
        GameSystem.DOOM, GameSystem.QUAKE -> IconKind.MONITOR
        GameSystem.CAVESTORY -> IconKind.PAD
        GameSystem.ANDROID -> IconKind.PORTABLE
    }

@Composable
fun SystemIcon(kind: IconKind, modifier: Modifier = Modifier, tint: Color = Color.White) {
    Canvas(modifier) { drawSystemIcon(kind, tint) }
}

@Composable
fun SystemIcon(system: GameSystem, modifier: Modifier = Modifier, tint: Color = Color.White) =
    SystemIcon(system.icon, modifier, tint)

/** The app's own mark: a gold tile with a controller. */
@Composable
fun AppLogo(modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(28))
            .background(Brush.linearGradient(listOf(Brand.Accent, Brand.AccentHot))),
        contentAlignment = Alignment.Center,
    ) {
        SystemIcon(IconKind.PAD, Modifier.fillMaxSize().padding(6.dp), tint = Brand.OnAccent)
    }
}

// ---------- Drawing ----------

private const val W = 1.6f

private fun DrawScope.rr(l: Float, t: Float, r: Float, b: Float, rad: Float, c: Color, sw: Float = W) =
    drawRoundRect(c, Offset(l, t), Size(r - l, b - t), CornerRadius(rad), style = Stroke(sw, join = StrokeJoin.Round))

private fun DrawScope.dot(x: Float, y: Float, r: Float, c: Color) = drawCircle(c, r, Offset(x, y))

private fun DrawScope.ln(x1: Float, y1: Float, x2: Float, y2: Float, c: Color, sw: Float = W) =
    drawLine(c, Offset(x1, y1), Offset(x2, y2), sw, StrokeCap.Round)

private fun DrawScope.dpad(cx: Float, cy: Float, arm: Float, c: Color) {
    ln(cx - arm, cy, cx + arm, cy, c, 1.8f)
    ln(cx, cy - arm, cx, cy + arm, c, 1.8f)
}

private fun DrawScope.outline(p: Path, c: Color) = drawPath(p, c, style = Stroke(W, join = StrokeJoin.Round))

private fun rrPath(l: Float, t: Float, r: Float, b: Float, rad: Float) =
    Path().apply { addRoundRect(RoundRect(l, t, r, b, CornerRadius(rad))) }

private fun union(vararg paths: Path): Path =
    paths.reduce { acc, p -> Path.combine(PathOperation.Union, acc, p) }

private fun poly(vararg pts: Float, close: Boolean = true) = Path().apply {
    moveTo(pts[0], pts[1])
    var i = 2
    while (i < pts.size) {
        lineTo(pts[i], pts[i + 1]); i += 2
    }
    if (close) close()
}

fun DrawScope.drawSystemIcon(kind: IconKind, c: Color) {
    val u = size.minDimension / 24f
    translate((size.width - 24f * u) / 2f, (size.height - 24f * u) / 2f) {
        scale(u, u, pivot = Offset.Zero) { drawKind(kind, c) }
    }
}

private fun DrawScope.drawKind(kind: IconKind, c: Color) {
    when (kind) {
        IconKind.PAD -> {
            rr(2f, 7f, 22f, 17f, 3f, c)
            dpad(7f, 12f, 2.3f, c)
            dot(15.5f, 13.2f, 1.3f, c); dot(18.6f, 10.8f, 1.3f, c)
        }
        IconKind.PAD_ROUND -> {
            rr(1.5f, 7f, 22.5f, 17f, 5f, c)
            dpad(6.8f, 12f, 2.2f, c)
            dot(17f, 9.6f, 1f, c); dot(17f, 14.4f, 1f, c); dot(14.6f, 12f, 1f, c); dot(19.4f, 12f, 1f, c)
        }
        IconKind.PAD_SIX -> {
            rr(1.5f, 7f, 22.5f, 17f, 5f, c)
            dpad(6.8f, 12f, 2.2f, c)
            dot(14.4f, 13.6f, 1.1f, c); dot(16.9f, 12.4f, 1.1f, c); dot(19.4f, 11.2f, 1.1f, c)
        }
        IconKind.HANDHELD -> {
            rr(6f, 2f, 18f, 22f, 2f, c)
            rr(8.5f, 4.5f, 15.5f, 11f, 0.8f, c, 1.3f)
            dpad(9.6f, 16f, 1.6f, c)
            dot(14f, 17f, 0.95f, c); dot(16f, 15.4f, 0.95f, c)
        }
        IconKind.HANDHELD_WIDE -> {
            rr(1.5f, 7f, 22.5f, 17f, 4.5f, c)
            rr(7.5f, 9f, 16.5f, 15f, 0.8f, c, 1.3f)
            dpad(4.6f, 12f, 1.35f, c)
            dot(18.8f, 13f, 0.85f, c); dot(20.3f, 11.2f, 0.85f, c)
        }
        IconKind.DUAL_SCREEN -> {
            rr(5f, 2f, 19f, 11f, 1.6f, c)
            rr(7f, 3.8f, 17f, 9.2f, 0.6f, c, 1.2f)
            rr(5f, 13f, 19f, 22f, 1.6f, c)
            rr(8.5f, 14.8f, 15.5f, 20.2f, 0.6f, c, 1.2f)
        }
        IconKind.TRIDENT -> {
            outline(
                union(
                    rrPath(2f, 5f, 22f, 12f, 3.5f),
                    rrPath(3f, 9f, 8f, 19f, 2.5f),
                    rrPath(9.5f, 9f, 14.5f, 21f, 2.5f),
                    rrPath(16f, 9f, 21f, 19f, 2.5f),
                ),
                c,
            )
            dot(12f, 13.5f, 1.5f, c)
            dpad(5.6f, 8.4f, 1.3f, c)
            dot(18.4f, 8.4f, 0.9f, c)
        }
        IconKind.DISC -> {
            drawCircle(c, 9.5f, Offset(12f, 12f), style = Stroke(W))
            drawCircle(c, 2.6f, Offset(12f, 12f), style = Stroke(1.4f))
            drawArc(
                c, 200f, 70f, false, Offset(5.7f, 5.7f), Size(12.6f, 12.6f),
                style = Stroke(1.3f, cap = StrokeCap.Round),
            )
        }
        IconKind.PORTABLE -> {
            rr(1.5f, 7.5f, 22.5f, 16.5f, 4.5f, c)
            rr(6.5f, 9.2f, 17.5f, 14.8f, 0.6f, c, 1.3f)
            dot(4f, 12f, 1f, c); dot(20f, 12f, 1f, c)
        }
        IconKind.ARCADE -> {
            outline(poly(6f, 2f, 18f, 2f, 18f, 8.5f, 19.5f, 13f, 19.5f, 22f, 4.5f, 22f, 4.5f, 13f, 6f, 8.5f), c)
            rr(8f, 4.2f, 16f, 8f, 0.6f, c, 1.3f)
            ln(4.5f, 13f, 19.5f, 13f, c)
            ln(9.3f, 11.6f, 9.3f, 10.2f, c, 1.2f); dot(9.3f, 10f, 0.9f, c)
            dot(13.4f, 11.2f, 0.8f, c); dot(15.8f, 11.2f, 0.8f, c)
            ln(10.5f, 17.5f, 13.5f, 17.5f, c)
        }
        IconKind.JOYSTICK -> {
            rr(4f, 14f, 20f, 21.5f, 2f, c)
            ln(12f, 14.5f, 12f, 7.6f, c, 2f)
            drawCircle(c, 2.3f, Offset(12f, 5.3f), style = Stroke(W))
            dot(7.6f, 17.75f, 1.3f, c)
        }
        IconKind.CUBE -> {
            outline(poly(12f, 2f, 21f, 7f, 21f, 17f, 12f, 22f, 3f, 17f, 3f, 7f), c)
            outline(poly(3f, 7f, 12f, 12f, 21f, 7f, close = false), c)
            ln(12f, 12f, 12f, 22f, c)
        }
        IconKind.HYBRID -> {
            outline(union(rrPath(2f, 5f, 7.5f, 19f, 2.6f), rrPath(6f, 5f, 18f, 19f, 0.6f), rrPath(16.5f, 5f, 22f, 19f, 2.6f)), c)
            ln(7f, 5.5f, 7f, 18.5f, c, 1f); ln(17f, 5.5f, 17f, 18.5f, c, 1f)
            rr(8.6f, 7.2f, 15.4f, 16.8f, 0.4f, c, 1.1f)
            dot(4.6f, 9.4f, 1f, c); dot(19.4f, 14.6f, 1f, c)
        }
        IconKind.MONITOR -> {
            rr(2f, 3f, 22f, 16f, 1.6f, c)
            rr(4.6f, 5.6f, 19.4f, 13.4f, 0.5f, c, 1.1f)
            ln(12f, 16f, 12f, 20f, c)
            ln(8f, 20.5f, 16f, 20.5f, c)
        }
        IconKind.FLOPPY -> {
            outline(poly(3f, 3f, 17.5f, 3f, 21f, 6.5f, 21f, 21f, 3f, 21f), c)
            rr(7.5f, 3f, 15.5f, 8.5f, 0.4f, c, 1.3f)
            ln(12.6f, 4.6f, 12.6f, 6.9f, c, 1.2f)
            rr(6.5f, 12.5f, 17.5f, 21f, 0.6f, c, 1.3f)
        }
        IconKind.ALL -> {
            rr(3f, 3f, 11f, 11f, 2.2f, c); rr(13f, 3f, 21f, 11f, 2.2f, c)
            rr(3f, 13f, 11f, 21f, 2.2f, c); rr(13f, 13f, 21f, 21f, 2.2f, c)
        }
    }
}
