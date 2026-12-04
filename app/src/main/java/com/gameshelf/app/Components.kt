package com.gameshelf.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlin.math.PI
import kotlin.math.sin

// ---------- Small helpers ----------

/** Thin diagonal stripes, used as a texture on covers and banners. */
fun DrawScope.drawStripes(color: Color = Color.White.copy(alpha = 0.05f), spacing: Float = 14.dp.value * density) {
    val h = size.height
    var x = -h
    while (x < size.width) {
        drawLine(color, Offset(x, h), Offset(x + h, 0f), strokeWidth = spacing * 0.35f)
        x += spacing
    }
}

/** Look settings that apply everywhere. */
object Look {
    var animatedBackground by mutableStateOf(true)

    /** True when the phone's "Remove animations" accessibility setting is on. */
    fun reduceMotion(ctx: android.content.Context): Boolean =
        android.provider.Settings.Global.getFloat(
            ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
        ) == 0f
}

/**
 * Dark background with soft coloured light at the top, which takes on the selected system's
 * colour, and slow light waves drifting across the lower half.
 */
@Composable
fun GlowBackground(tint: Color, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val c by animateColorAsState(tint, tween(500), label = "glow")
    val phase: State<Float> = if (Look.animatedBackground) {
        rememberInfiniteTransition(label = "waves").animateFloat(
            0f, (2 * PI).toFloat(), infiniteRepeatable(tween(16000, easing = LinearEasing)), label = "phase",
        )
    } else remember { mutableFloatStateOf(0f) }
    Box(
        modifier.drawBehind {
            drawRect(Brand.Background)
            drawCircle(
                Brush.radialGradient(
                    listOf(c.copy(alpha = 0.30f), Color.Transparent),
                    center = Offset(size.width * 0.1f, -size.width * 0.1f),
                    radius = size.width * 1.1f,
                ),
                radius = size.width * 1.1f,
                center = Offset(size.width * 0.1f, -size.width * 0.1f),
            )
            drawCircle(
                Brush.radialGradient(
                    listOf(Brand.Glow.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(size.width * 1.05f, size.width * 0.25f),
                    radius = size.width * 0.8f,
                ),
                radius = size.width * 0.8f,
                center = Offset(size.width * 1.05f, size.width * 0.25f),
            )
            drawWaves(phase.value, lerp(c, Brand.Glow, 0.45f))
        },
        content = content,
    )
}

/** Three slow sine ribbons of light. */
fun DrawScope.drawWaves(phase: Float, color: Color) {
    val w = size.width
    val h = size.height
    val step = 10f
    for (i in 0 until 3) {
        val base = h * (0.66f + i * 0.07f)
        val amp = h * (0.03f + i * 0.012f)
        val k = (2 * PI / (w * (1.3f + i * 0.4f))).toFloat()
        val line = Path()
        var x = 0f
        while (x <= w + step) {
            val y = base + amp * sin(x * k + phase * (i + 1) + i * 1.7f)
            if (x == 0f) line.moveTo(x, y) else line.lineTo(x, y)
            x += step
        }
        val fill = Path().apply {
            addPath(line)
            lineTo(w + step, h)
            lineTo(0f, h)
            close()
        }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.06f), Color.Transparent), startY = base - amp, endY = base + h * 0.3f))
        drawPath(line, color.copy(alpha = 0.22f - i * 0.05f), style = Stroke(1.5.dp.toPx()))
    }
}

/** A rounded tile with a system's icon in it. */
@Composable
fun SystemBadge(system: GameSystem, size: Dp = 40.dp, filled: Boolean = false) {
    val c = systemColor(system)
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.3f))
            .background(
                if (filled) Brush.linearGradient(listOf(lighter(c), deep(c)))
                else Brush.linearGradient(listOf(c.copy(alpha = 0.22f), c.copy(alpha = 0.10f)))
            ),
        contentAlignment = Alignment.Center,
    ) {
        SystemIcon(system, Modifier.size(size * 0.62f), tint = if (filled) Color.White else systemTint(system))
    }
}

@Composable
fun SystemPill(system: GameSystem, modifier: Modifier = Modifier) {
    val c = systemColor(system)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(c.copy(alpha = 0.22f))
            .border(1.dp, c.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(start = 8.dp, end = 11.dp, top = 4.dp, bottom = 4.dp),
    ) {
        SystemIcon(system, Modifier.size(16.dp), tint = Color.White)
        Spacer(Modifier.width(6.dp))
        Text(system.label.uppercase(), style = GameType.eyebrow.copy(fontSize = 11.sp, letterSpacing = 1.2.sp), color = Brand.Text)
    }
}

/** Big gold call-to-action, e.g. PLAY. */
@Composable
fun GradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    clickSound: Boolean = true,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .pressable(onClick, corner = 30.dp, clickSound = clickSound)
            .shadow(if (compact) 6.dp else 12.dp, RoundedCornerShape(50), ambientColor = Brand.AccentHot, spotColor = Brand.AccentHot)
            .clip(RoundedCornerShape(50))
            .background(Brand.AccentGradient)
            .padding(
                horizontal = if (compact) 18.dp else 24.dp,
                vertical = if (compact) 9.dp else 15.dp,
            ),
    ) {
        Icon(Icons.Filled.PlayArrow, null, tint = Brand.OnAccent, modifier = Modifier.size(if (compact) 20.dp else 24.dp))
        Spacer(Modifier.width(6.dp))
        Text(text.uppercase(), style = GameType.button, color = Brand.OnAccent)
    }
}

/** Looks like the Play button, but is part of the card it sits on (one focus stop for controllers). */
@Composable
private fun PlayChip() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .shadow(6.dp, RoundedCornerShape(50), ambientColor = Brand.AccentHot, spotColor = Brand.AccentHot)
            .clip(RoundedCornerShape(50))
            .background(Brand.AccentGradient)
            .padding(horizontal = 18.dp, vertical = 9.dp),
    ) {
        Icon(Icons.Filled.PlayArrow, null, tint = Brand.OnAccent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text("PLAY", style = GameType.button, color = Brand.OnAccent)
    }
}

private fun lighter(c: Color) = Color(
    red = c.red + (1f - c.red) * 0.15f,
    green = c.green + (1f - c.green) * 0.15f,
    blue = c.blue + (1f - c.blue) * 0.15f,
)

// ---------- Covers and cards ----------

/**
 * A game "case": box art when we can find it, otherwise a designed cover in the
 * system's colours with its hardware icon, a label strip and the title.
 */
@Composable
fun GameCover(game: Game, modifier: Modifier = Modifier, corner: Dp = 14.dp) {
    val c = systemColor(game.system)
    val ctx = LocalContext.current
    LaunchedEffect(game.id) { Covers.resolve(ctx, game) }
    val art = Covers.model(game)
    var loaded by remember(game.id, art) { mutableStateOf(false) }
    val shape = RoundedCornerShape(corner)
    BoxWithConstraints(
        modifier = modifier
            .clip(shape)
            .background(Brush.linearGradient(listOf(lighter(c), deep(c)), start = Offset.Zero, end = Offset.Infinite))
            .drawBehind { drawStripes() },
    ) {
        val w = maxWidth
        if (!loaded) {
            SystemIcon(
                game.system,
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = w * 0.22f, y = w * 0.08f)
                    .size(w * 0.95f)
                    .graphicsLayer { rotationZ = -14f; alpha = 0.16f },
                tint = Color.White,
            )
            // Label strip across the top, like the spine of a game case.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.30f))
                    .padding(horizontal = w * 0.07f, vertical = w * 0.035f),
            ) {
                SystemIcon(game.system, Modifier.size((w * 0.11f).coerceIn(10.dp, 16.dp)), tint = Color.White)
                Spacer(Modifier.width(5.dp))
                Text(
                    game.system.short,
                    color = Color.White,
                    fontFamily = DisplayFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = (w.value * 0.085f).coerceIn(9f, 14f).sp,
                    letterSpacing = 1.5.sp,
                    maxLines = 1,
                )
            }
            Text(
                game.name,
                color = Color.White,
                style = TextStyle(
                    fontFamily = DisplayFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = (w.value * 0.13f).coerceIn(13f, 24f).sp,
                    lineHeight = (w.value * 0.145f).coerceIn(14f, 26f).sp,
                    shadow = Shadow(Color.Black.copy(alpha = 0.5f), Offset(0f, 2f), 6f),
                ),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(w * 0.08f),
            )
        }
        art?.let { url ->
            if (loaded) {
                // Blurred copy fills the bars around art that isn't the same shape as the card.
                AsyncImage(
                    model = url,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize()
                        .blur(18.dp)
                        .graphicsLayer { alpha = 0.6f },
                )
            }
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onSuccess = { loaded = true },
                modifier = Modifier.matchParentSize(),
            )
            if (loaded) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .size(22.dp)
                        .shadow(4.dp, CircleShape)
                        .clip(CircleShape)
                        .background(c),
                    contentAlignment = Alignment.Center,
                ) { SystemIcon(game.system, Modifier.size(14.dp), tint = Color.White) }
            }
        }
        // Gloss + edge, so every cover looks like a physical case.
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.linearGradient(
                        listOf(Color.White.copy(alpha = 0.16f), Color.Transparent, Color.Transparent),
                        start = Offset.Zero,
                        end = Offset.Infinite,
                    )
                )
                .border(1.dp, Color.White.copy(alpha = 0.10f), shape),
        )
    }
}

@Composable
fun GameCard(game: Game, onClick: () -> Unit, onLongClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.pressable(onClick, onLongClick, corner = 14.dp, clickSound = false)) {
        GameCover(
            game,
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f)
                .shadow(10.dp, RoundedCornerShape(14.dp), spotColor = systemColor(game.system)),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            game.name,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 2.dp)) {
            SystemIcon(game.system, Modifier.size(13.dp), tint = systemTint(game.system))
            Spacer(Modifier.width(5.dp))
            Text(
                game.system.short,
                style = MaterialTheme.typography.bodySmall,
                color = Brand.TextDim,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** A console in the "Consoles" shelf. [system] null means "All". */
@Composable
fun ConsoleTile(system: GameSystem?, count: Int, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = system?.let { systemColor(it) } ?: Brand.Accent
    val shape = RoundedCornerShape(20.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .pressable(onClick, corner = 20.dp)
            .width(86.dp)
            .clip(shape)
            .background(
                if (selected) Brush.linearGradient(listOf(lighter(c), deep(c)))
                else Brush.linearGradient(listOf(Brand.SurfaceHigh, Brand.Surface))
            )
            .drawBehind { if (selected) drawStripes() }
            .border(1.dp, if (selected) Color.White.copy(alpha = 0.25f) else Brand.Outline, shape)
            .padding(top = 12.dp, bottom = 10.dp, start = 6.dp, end = 6.dp),
    ) {
        Box(
            Modifier
                .size(46.dp)
                .clip(CircleShape)
                .background(if (selected) Color.White.copy(alpha = 0.16f) else c.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            SystemIcon(
                system?.icon ?: IconKind.ALL,
                Modifier.size(28.dp),
                tint = when {
                    selected -> Color.White
                    system == null -> Brand.Accent
                    else -> systemTint(system)
                },
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            system?.short ?: "ALL",
            style = GameType.section.copy(fontSize = 14.sp, letterSpacing = 1.sp),
            color = if (selected) Color.White else Brand.Text,
            maxLines = 1,
        )
        Text(
            if (count == 1) "1 game" else "$count games",
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) Color.White.copy(alpha = 0.75f) else Brand.TextDim,
            maxLines = 1,
        )
    }
}

/** Big banner at the top of the library: the game you were playing, or a suggestion. */
@Composable
fun HeroCard(
    game: Game,
    eyebrow: String,
    subtitle: String,
    onPlay: () -> Unit,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 212.dp,
) {
    val c = systemColor(game.system)
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier
            .pressable(onPlay, onDetails, corner = 26.dp, clickSound = false)
            .fillMaxWidth()
            .height(height)
            .shadow(18.dp, shape, spotColor = c, ambientColor = c)
            .clip(shape)
            .background(Brush.linearGradient(listOf(lighter(c), deep(c)), start = Offset.Zero, end = Offset.Infinite))
            .drawBehind { drawStripes() },
    ) {
        Covers.model(game)?.let {
            AsyncImage(
                model = it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .matchParentSize()
                    .blur(24.dp)
                    .graphicsLayer { alpha = 0.55f },
            )
        }
        SystemIcon(
            game.system,
            Modifier
                .align(Alignment.CenterEnd)
                .offset(x = 40.dp)
                .size(230.dp)
                .graphicsLayer { rotationZ = -14f; alpha = 0.12f },
        )
        Box(
            Modifier
                .matchParentSize()
                .background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.72f), Color.Black.copy(alpha = 0.05f))))
                .border(1.dp, Color.White.copy(alpha = 0.12f), shape),
        )
        Row(Modifier.fillMaxSize().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.Black.copy(alpha = 0.35f))
                        .border(1.dp, Brand.Accent.copy(alpha = 0.5f), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(eyebrow, style = GameType.eyebrow, color = Brand.Accent)
                }
                Column {
                    Text(game.name, style = GameType.hero, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SystemIcon(game.system, Modifier.size(14.dp), tint = Color.White.copy(alpha = 0.8f))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.75f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    PlayChip()
                }
            }
            Spacer(Modifier.width(14.dp))
            GameCover(
                game,
                Modifier
                    .width(108.dp)
                    .aspectRatio(0.72f)
                    .graphicsLayer { rotationZ = 4f }
                    .shadow(14.dp, RoundedCornerShape(12.dp)),
                corner = 12.dp,
            )
        }
    }
}

@Composable
fun SectionHeader(title: String, trailing: String? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 22.dp, bottom = 12.dp, start = 2.dp, end = 2.dp),
    ) {
        Box(
            Modifier
                .size(width = 4.dp, height = 18.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Brush.verticalGradient(listOf(Brand.Accent, Brand.AccentHot)))
        )
        Spacer(Modifier.width(10.dp))
        Text(title.uppercase(), style = GameType.section, color = Brand.Text, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Text(
                trailing,
                style = MaterialTheme.typography.labelMedium,
                color = Brand.TextDim,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Brand.SurfaceHigh)
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            )
        }
    }
}

/** Plain clickable row used in sheets. */
fun Modifier.rowClick(onClick: (() -> Unit)?): Modifier =
    if (onClick != null) this.clickable(onClick = onClick) else this
