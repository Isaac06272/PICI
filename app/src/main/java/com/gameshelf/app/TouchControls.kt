package com.gameshelf.app

import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.swordfish.libretrodroid.GLRetroView
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

// ---------- What the controls are ----------

enum class ControlKind { DPAD, BUTTON, STICK }

/** One on-screen control. [code] is a key code for buttons, a motion source for the D-pad and sticks. */
class TouchControl(
    val id: String,
    val label: String,
    val kind: ControlKind,
    val code: Int,
    val width: Dp,
    val height: Dp,
) {
    val round: Boolean get() = width == height
}

/** Where a control sits: its centre as a fraction of the screen, and its own size. */
data class Placement(val x: Float, val y: Float, val scale: Float = 1f)

object TouchLayouts {
    const val MENU = KeyEvent.KEYCODE_BUTTON_MODE

    private val FACE = 62.dp
    private fun face(id: String, code: Int) = TouchControl(id, id.uppercase(), ControlKind.BUTTON, code, FACE, FACE)
    private fun shoulder(id: String, label: String, code: Int) = TouchControl(id, label, ControlKind.BUTTON, code, 78.dp, 40.dp)
    private fun small(id: String, label: String, code: Int) = TouchControl(id, label, ControlKind.BUTTON, code, 76.dp, 32.dp)

    private fun fourFace(l: PadLayout) = l != PadLayout.TWO_BUTTONS && l != PadLayout.GBA
    private fun shoulders(l: PadLayout) = l in setOf(PadLayout.GBA, PadLayout.FOUR_BUTTONS, PadLayout.NDS, PadLayout.FULL)

    /** The controls a kind of console needs. */
    fun controls(layout: PadLayout): List<TouchControl> = buildList {
        add(TouchControl("dpad", "", ControlKind.DPAD, GLRetroView.MOTION_SOURCE_DPAD, 156.dp, 156.dp))
        add(face("a", KeyEvent.KEYCODE_BUTTON_A))
        add(face("b", KeyEvent.KEYCODE_BUTTON_B))
        if (fourFace(layout)) {
            add(face("x", KeyEvent.KEYCODE_BUTTON_X))
            add(face("y", KeyEvent.KEYCODE_BUTTON_Y))
        }
        if (shoulders(layout)) {
            add(shoulder("l", "L", KeyEvent.KEYCODE_BUTTON_L1))
            add(shoulder("r", "R", KeyEvent.KEYCODE_BUTTON_R1))
        }
        if (layout == PadLayout.FULL) {
            add(shoulder("l2", "L2", KeyEvent.KEYCODE_BUTTON_L2))
            add(shoulder("r2", "R2", KeyEvent.KEYCODE_BUTTON_R2))
            add(TouchControl("lstick", "", ControlKind.STICK, GLRetroView.MOTION_SOURCE_ANALOG_LEFT, 124.dp, 124.dp))
            add(TouchControl("rstick", "", ControlKind.STICK, GLRetroView.MOTION_SOURCE_ANALOG_RIGHT, 124.dp, 124.dp))
        }
        add(small("select", if (layout == PadLayout.ARCADE) "Coin" else "Select", KeyEvent.KEYCODE_BUTTON_SELECT))
        add(small("start", "Start", KeyEvent.KEYCODE_BUTTON_START))
        add(TouchControl("menu", "Menu", ControlKind.BUTTON, MENU, 64.dp, 30.dp))
    }

    /** Starting positions for a screen of [w] x [h] dp. */
    fun defaults(layout: PadLayout, w: Float, h: Float, landscape: Boolean): Map<String, Placement> {
        val full = layout == PadLayout.FULL
        val p = mutableMapOf<String, Pair<Float, Float>>()
        if (landscape) {
            val cy = h - if (full) 150f else 120f
            val fx = w - 120f
            p["dpad"] = 110f to cy
            faceCluster(layout, fx, cy, p)
            p["l"] = 70f to 48f; p["r"] = w - 70f to 48f
            p["l2"] = 170f to 48f; p["r2"] = w - 170f to 48f
            p["select"] = w / 2 - 50f to h - 28f; p["start"] = w / 2 + 50f to h - 28f
            p["menu"] = w / 2 to 26f
            p["lstick"] = 280f to h - 68f; p["rstick"] = w - 280f to h - 68f
        } else {
            val cy = h - if (full) 250f else 200f
            p["dpad"] = 98f to cy
            faceCluster(layout, w - 104f, cy, p)
            p["l"] = 64f to cy - 130f; p["r"] = w - 64f to cy - 130f
            p["l2"] = 64f to cy - 180f; p["r2"] = w - 64f to cy - 180f
            p["select"] = w / 2 - 46f to cy - 130f; p["start"] = w / 2 + 46f to cy - 130f
            p["menu"] = w / 2 to cy - 178f
            p["lstick"] = 110f to h - 80f; p["rstick"] = w - 110f to h - 80f
        }
        return controls(layout).associate { c ->
            val (x, y) = p[c.id] ?: (w / 2 to h / 2)
            c.id to Placement(x / w, y / h)
        }
    }

    private fun faceCluster(layout: PadLayout, cx: Float, cy: Float, p: MutableMap<String, Pair<Float, Float>>) {
        if (fourFace(layout)) {
            val d = 58f
            p["a"] = cx + d to cy; p["b"] = cx to cy + d
            p["x"] = cx to cy - d; p["y"] = cx - d to cy
        } else {
            p["a"] = cx + 36f to cy - 26f; p["b"] = cx - 36f to cy + 26f
        }
    }

    fun encode(map: Map<String, Placement>): String =
        map.entries.joinToString(";") { (id, pl) -> "$id:${pl.x},${pl.y},${pl.scale}" }

    fun decode(s: String): Map<String, Placement> = s.split(';').mapNotNull { e ->
        val id = e.substringBefore(':', "").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val v = e.substringAfter(':').split(',').mapNotNull { it.toFloatOrNull() }
        if (v.size != 3) null else id to Placement(v[0], v[1], v[2])
    }.toMap()

    /** Saved positions, with defaults for anything never moved. */
    fun resolve(prefs: Prefs, layout: PadLayout, landscape: Boolean, w: Float, h: Float): Map<String, Placement> =
        defaults(layout, w, h, landscape) + prefs.touchLayout(layout, landscape)
            .filterKeys { id -> controls(layout).any { it.id == id } }

    /** Which consoles use a layout, for the Settings list. */
    fun title(layout: PadLayout) = when (layout) {
        PadLayout.TWO_BUTTONS -> "Two buttons"
        PadLayout.GBA -> "Game Boy Advance"
        PadLayout.FOUR_BUTTONS -> "Four buttons"
        PadLayout.NDS -> "Nintendo DS"
        PadLayout.ARCADE -> "Arcade"
        PadLayout.FULL -> "Full controller"
    }
}

// ---------- Drawing ----------

private val Fill = Color.White.copy(alpha = 0.10f)
private val Edge = Color.White.copy(alpha = 0.30f)
private val Label = Color.White.copy(alpha = 0.90f)

private fun DrawScope.drawControl(c: TouchControl, pressed: Boolean, dir: Offset, stick: Offset) {
    val stroke = 1.5.dp.toPx()
    when (c.kind) {
        ControlKind.BUTTON -> {
            val r = CornerRadius(size.minDimension / 2)
            drawRoundRect(if (pressed) Brand.Accent.copy(alpha = 0.85f) else Fill, cornerRadius = r)
            drawRoundRect(if (pressed) Brand.Accent else Edge, cornerRadius = r, style = Stroke(stroke))
        }
        ControlKind.DPAD -> {
            val s = size.minDimension
            val arm = s * 0.34f
            val c0 = s / 2 - arm / 2
            val rr = CornerRadius(arm * 0.22f)
            drawCircle(Color.White.copy(alpha = 0.05f), s / 2)
            drawRoundRect(Fill, Offset(c0, 0f), Size(arm, s), rr)
            drawRoundRect(Fill, Offset(0f, c0), Size(s, arm), rr)
            drawRoundRect(Edge, Offset(c0, 0f), Size(arm, s), rr, style = Stroke(stroke))
            drawRoundRect(Edge, Offset(0f, c0), Size(s, arm), rr, style = Stroke(stroke))
            val hl = Brand.Accent.copy(alpha = 0.85f)
            if (dir.x < 0) drawRoundRect(hl, Offset(0f, c0), Size(c0 + arm * 0.2f, arm), rr)
            if (dir.x > 0) drawRoundRect(hl, Offset(s - c0 - arm * 0.2f, c0), Size(c0 + arm * 0.2f, arm), rr)
            if (dir.y < 0) drawRoundRect(hl, Offset(c0, 0f), Size(arm, c0 + arm * 0.2f), rr)
            if (dir.y > 0) drawRoundRect(hl, Offset(c0, s - c0 - arm * 0.2f), Size(arm, c0 + arm * 0.2f), rr)
        }
        ControlKind.STICK -> {
            val s = size.minDimension
            drawCircle(Fill, s / 2)
            drawCircle(Edge, s / 2 - stroke / 2, style = Stroke(stroke))
            val travel = s * 0.28f
            val knob = Offset(s / 2 + stick.x * travel, s / 2 + stick.y * travel)
            drawCircle(if (pressed) Brand.Accent.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.22f), s * 0.22f, knob)
        }
    }
}

@Composable
private fun ControlLabel(c: TouchControl, scale: Float, pressed: Boolean) {
    if (c.label.isEmpty()) return
    Text(
        c.label,
        color = if (pressed) Brand.OnAccent else Label,
        fontFamily = DisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = ((if (c.round) 22f else 13f) * scale).coerceAtLeast(9f).sp,
        maxLines = 1,
    )
}

// ---------- Playing ----------

/**
 * The on-screen controller. Every control is its own touch target, so several can be held at
 * once, and each sits wherever you placed it.
 */
@Composable
fun TouchControlsLayer(
    layout: PadLayout,
    prefs: Prefs,
    version: Int,
    onKey: (action: Int, code: Int) -> Unit,
    onMotion: (source: Int, x: Float, y: Float) -> Unit,
    onMenu: () -> Unit,
) {
    val view = LocalView.current
    BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { alpha = prefs.padOpacity }) {
        val w = maxWidth.value
        val h = maxHeight.value
        val landscape = w > h
        val placements = remember(layout, landscape, w, h, version) { TouchLayouts.resolve(prefs, layout, landscape, w, h) }
        val global = remember(version) { prefs.padScale }
        val haptics = remember(version) { prefs.padHaptics }
        fun buzz() {
            if (haptics) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
        for (c in TouchLayouts.controls(layout)) {
            val pl = placements[c.id] ?: continue
            key(c.id) {
                PlayControl(c, pl, global, w, h, { buzz() }, onKey, onMotion, onMenu)
            }
        }
    }
}

@Composable
private fun PlayControl(
    c: TouchControl,
    pl: Placement,
    global: Float,
    w: Float,
    h: Float,
    buzz: () -> Unit,
    onKey: (Int, Int) -> Unit,
    onMotion: (Int, Float, Float) -> Unit,
    onMenu: () -> Unit,
) {
    val scale = global * pl.scale
    val cw = c.width * scale
    val ch = c.height * scale
    var pressed by remember { mutableStateOf(false) }
    var dir by remember { mutableStateOf(Offset.Zero) }
    var stick by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .offset {
                IntOffset(
                    (pl.x * w.dp.toPx() - cw.toPx() / 2).roundToInt(),
                    (pl.y * h.dp.toPx() - ch.toPx() / 2).roundToInt(),
                )
            }
            .size(cw, ch)
            .pointerInput(c.id, scale) {
                val half = with(density) { Offset(cw.toPx() / 2, ch.toPx() / 2) }
                fun dpadFor(p: Offset): Offset {
                    val d = p - half
                    val len = sqrt(d.x * d.x + d.y * d.y)
                    if (len < half.x * 0.22f) return Offset.Zero
                    val nx = d.x / len
                    val ny = d.y / len
                    return Offset(
                        if (nx > 0.38f) 1f else if (nx < -0.38f) -1f else 0f,
                        if (ny > 0.38f) 1f else if (ny < -0.38f) -1f else 0f,
                    )
                }
                fun stickFor(p: Offset): Offset {
                    val d = p - half
                    val r = half.x * 0.75f
                    val v = Offset(d.x / r, d.y / r)
                    val len = sqrt(v.x * v.x + v.y * v.y)
                    return if (len > 1f) Offset(v.x / len, v.y / len) else v
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val id = down.id
                    pressed = true
                    when (c.kind) {
                        ControlKind.BUTTON -> {
                            buzz()
                            if (c.code != TouchLayouts.MENU) onKey(KeyEvent.ACTION_DOWN, c.code)
                        }
                        ControlKind.DPAD -> {
                            dir = dpadFor(down.position)
                            if (dir != Offset.Zero) buzz()
                            onMotion(c.code, dir.x, dir.y)
                        }
                        ControlKind.STICK -> {
                            stick = stickFor(down.position)
                            onMotion(c.code, stick.x, stick.y)
                        }
                    }
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == id } ?: break
                            change.consume()
                            if (!change.pressed) break
                            when (c.kind) {
                                ControlKind.DPAD -> {
                                    val nd = dpadFor(change.position)
                                    if (nd != dir) {
                                        if (nd != Offset.Zero) buzz()
                                        dir = nd
                                        onMotion(c.code, nd.x, nd.y)
                                    }
                                }
                                ControlKind.STICK -> {
                                    stick = stickFor(change.position)
                                    onMotion(c.code, stick.x, stick.y)
                                }
                                ControlKind.BUTTON -> Unit
                            }
                        }
                    } finally {
                        pressed = false
                        when (c.kind) {
                            ControlKind.BUTTON ->
                                if (c.code == TouchLayouts.MENU) onMenu() else onKey(KeyEvent.ACTION_UP, c.code)
                            ControlKind.DPAD -> { dir = Offset.Zero; onMotion(c.code, 0f, 0f) }
                            ControlKind.STICK -> { stick = Offset.Zero; onMotion(c.code, 0f, 0f) }
                        }
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) { drawControl(c, pressed, dir, stick) }
        ControlLabel(c, scale, pressed)
    }
}

// ---------- Editing ----------

/**
 * Move and resize every control. Drag a control to move it (it snaps to the centre line and
 * lines up with the others); tap one to change its size. Saved per kind of console and per
 * orientation, and used by every game of that kind.
 */
@Composable
fun TouchControlsEditor(
    layout: PadLayout,
    prefs: Prefs,
    onChanged: () -> Unit,
    onDone: () -> Unit,
    backdrop: @Composable BoxScope.(landscape: Boolean) -> Unit = {},
) {
    val view = LocalView.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = maxWidth.value
        val h = maxHeight.value
        val landscape = w > h
        val controls = remember(layout) { TouchLayouts.controls(layout) }
        val places = remember(layout, landscape) {
            mutableStateMapOf<String, Placement>().apply { putAll(TouchLayouts.resolve(prefs, layout, landscape, w, h)) }
        }
        var global by remember { mutableFloatStateOf(prefs.padScale) }
        var opacity by remember { mutableFloatStateOf(prefs.padOpacity) }
        var haptics by remember { mutableStateOf(prefs.padHaptics) }
        var selected by remember { mutableStateOf<String?>(null) }
        var dragging by remember { mutableStateOf<String?>(null) }
        var guideX by remember { mutableStateOf<Float?>(null) }
        var guideY by remember { mutableStateOf<Float?>(null) }

        fun save() {
            prefs.setTouchLayout(layout, landscape, places.toMap())
            prefs.padScale = global
            prefs.padOpacity = opacity
            prefs.padHaptics = haptics
            onChanged()
        }

        backdrop(landscape)

        // Tap empty space to deselect.
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { selected = null } })

        // Alignment guides while dragging.
        Canvas(Modifier.fillMaxSize()) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
            guideX?.let { gx ->
                drawLine(Brand.Accent.copy(alpha = 0.7f), Offset(gx * size.width, 0f), Offset(gx * size.width, size.height), 1.dp.toPx(), pathEffect = dash)
            }
            guideY?.let { gy ->
                drawLine(Brand.Accent.copy(alpha = 0.7f), Offset(0f, gy * size.height), Offset(size.width, gy * size.height), 1.dp.toPx(), pathEffect = dash)
            }
        }

        Box(Modifier.fillMaxSize().graphicsLayer { alpha = opacity.coerceAtLeast(0.6f) }) {
            for (c in controls) {
                val pl = places[c.id] ?: continue
                key(c.id) {
                    val scale = global * pl.scale
                    val cw = c.width * scale
                    val ch = c.height * scale
                    val isSel = selected == c.id
                    val lift by animateFloatAsState(if (dragging == c.id) 1.08f else 1f, label = "lift")
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (pl.x * w.dp.toPx() - cw.toPx() / 2).roundToInt(),
                                    (pl.y * h.dp.toPx() - ch.toPx() / 2).roundToInt(),
                                )
                            }
                            .size(cw, ch)
                            .graphicsLayer { scaleX = lift; scaleY = lift }
                            .pointerInput(c.id) { detectTapGestures { selected = c.id; Sfx.play(Sfx.Sound.MOVE) } }
                            .pointerInput(c.id) {
                                detectDragGestures(
                                    onDragStart = {
                                        selected = c.id
                                        dragging = c.id
                                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                    },
                                    onDragEnd = { dragging = null; guideX = null; guideY = null; save() },
                                    onDragCancel = { dragging = null; guideX = null; guideY = null; save() },
                                ) { change, amount ->
                                    change.consume()
                                    val cur = places[c.id] ?: return@detectDragGestures
                                    val screenW = w.dp.toPx()
                                    val screenH = h.dp.toPx()
                                    var nx = cur.x + amount.x / screenW
                                    var ny = cur.y + amount.y / screenH
                                    // Snap to the centre line and to other controls' centres.
                                    val snapX = 6.dp.toPx() / screenW
                                    val snapY = 6.dp.toPx() / screenH
                                    val xs = listOf(0.5f) + places.filterKeys { it != c.id }.values.map { it.x }
                                    val ys = places.filterKeys { it != c.id }.values.map { it.y }
                                    val sx = xs.firstOrNull { abs(it - nx) < snapX }
                                    val sy = ys.firstOrNull { abs(it - ny) < snapY }
                                    if (sx != null && sx != guideX) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    guideX = sx
                                    guideY = sy
                                    // Keep the whole control on screen.
                                    val hx = size.width / 2f / screenW
                                    val hy = size.height / 2f / screenH
                                    nx = nx.coerceIn(hx, 1f - hx)
                                    ny = ny.coerceIn(hy, 1f - hy)
                                    places[c.id] = cur.copy(x = sx ?: nx, y = sy ?: ny)
                                }
                            },
                    ) {
                        Canvas(Modifier.fillMaxSize()) {
                            drawControl(c, false, Offset.Zero, Offset.Zero)
                            val pad = 5.dp.toPx()
                            drawRoundRect(
                                if (isSel) Brand.Accent else Color.White.copy(alpha = 0.35f),
                                Offset(-pad, -pad),
                                Size(size.width + 2 * pad, size.height + 2 * pad),
                                CornerRadius(size.minDimension / 2 + pad),
                                style = Stroke(
                                    (if (isSel) 2.5f else 1f).dp.toPx(),
                                    pathEffect = if (isSel) null else PathEffect.dashPathEffect(floatArrayOf(8f, 8f)),
                                ),
                            )
                        }
                        ControlLabel(c, scale, false)
                    }
                }
            }
        }

        // The panel sits away from whatever you're working on, and fades while you drag.
        val sel = selected?.let { id -> controls.firstOrNull { it.id == id } }
        val selY = selected?.let { places[it]?.y } ?: 1f
        val atTop = selY > 0.45f
        val panelAlpha by animateFloatAsState(if (dragging != null) 0f else 1f, label = "panel")
        Box(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(10.dp),
            contentAlignment = if (atTop) Alignment.TopCenter else Alignment.BottomCenter,
        ) {
            if (panelAlpha > 0.01f) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Brand.Surface.copy(alpha = 0.97f),
                    border = BorderStroke(1.dp, Brand.Outline),
                    modifier = Modifier
                        .graphicsLayer { alpha = panelAlpha }
                        .widthIn(max = if (landscape) 560.dp else 460.dp)
                        .heightIn(max = if (landscape) (h * 0.62f).dp else (h * 0.46f).dp)
                        .fillMaxWidth(),
                ) {
                    Column(
                        Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Touch controls · ${TouchLayouts.title(layout)}", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    if (sel == null) "Drag any button to move it. Tap one to change its size."
                                    else "Drag to move it, or change its size below.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Brand.TextDim,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            GradientButton("Done", { save(); onDone() }, compact = true, clickSound = false)
                        }
                        if (sel != null) {
                            val pl = places[sel.id]
                            if (pl != null) {
                                Spacer(Modifier.height(6.dp))
                                EditorSlider(
                                    "Size of ${sel.label.ifEmpty { if (sel.kind == ControlKind.DPAD) "D-pad" else "stick" }}",
                                    "${(pl.scale * 100).roundToInt()}%",
                                    pl.scale,
                                    0.6f..1.8f,
                                ) { places[sel.id] = pl.copy(scale = it) }
                                EditorAction("Put this one back where it started") {
                                    val d = TouchLayouts.defaults(layout, w, h, landscape)[sel.id]
                                    if (d != null) places[sel.id] = d
                                    save()
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        EditorSlider("Size of all buttons", "${(global * 100).roundToInt()}%", global, 0.6f..1.5f) { global = it }
                        EditorSlider("See-through", "${(opacity * 100).roundToInt()}%", opacity, 0.2f..1f) { opacity = it }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuClick({ haptics = !haptics; save() })
                                .padding(vertical = 6.dp),
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Vibrate on press", style = MaterialTheme.typography.titleSmall)
                                Text("A small buzz when you press a button", style = MaterialTheme.typography.bodySmall, color = Brand.TextDim)
                            }
                            Switch(checked = haptics, onCheckedChange = null)
                        }
                        EditorAction("Reset the whole layout") {
                            places.clear()
                            places.putAll(TouchLayouts.defaults(layout, w, h, landscape))
                            global = 1f
                            opacity = 1f
                            selected = null
                            save()
                        }
                        Text(
                            if (landscape) "This is your sideways layout. Turn your phone upright to edit the upright one."
                            else "This is your upright layout. Turn your phone sideways to edit the sideways one.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Brand.TextDim,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }

        // Save slider changes once they settle.
        LaunchedEffect(global, opacity) { save() }
        LaunchedEffect(places.toMap()) { if (dragging == null) save() }
    }
}

@Composable
private fun EditorSlider(label: String, value: String, current: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.padding(vertical = 2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text(value, style = MaterialTheme.typography.labelLarge, color = Brand.Accent)
        }
        Slider(
            value = current,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Brand.Accent,
                activeTrackColor = Brand.Accent,
                inactiveTrackColor = Brand.SurfaceHighest,
            ),
        )
    }
}

@Composable
private fun EditorAction(label: String, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = Brand.Accent,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .menuClick(onClick, 10.dp)
            .padding(vertical = 10.dp, horizontal = 4.dp),
    )
}

/** A stand-in game screen for editing the controls outside a game. */
@Composable
fun BoxScope.PreviewScreen(system: GameSystem?, landscape: Boolean) {
    GlowBackground(system?.let { systemColor(it) } ?: Brand.Glow, Modifier.matchParentSize()) {}
    val ratio = when (system) {
        GameSystem.GB, GameSystem.GBC -> 10f / 9f
        GameSystem.GBA -> 3f / 2f
        GameSystem.NDS -> if (landscape) 4f / 3f else 2f / 3f
        GameSystem.PSP -> 16f / 9f
        else -> 4f / 3f
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .align(if (landscape) Alignment.Center else Alignment.TopCenter)
            .then(if (landscape) Modifier.fillMaxHeight() else Modifier.fillMaxWidth())
            .aspectRatio(ratio, matchHeightConstraintsFirst = landscape)
            .background(Color.Black.copy(alpha = 0.55f)),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (system != null) SystemIcon(system, Modifier.size(40.dp), tint = Color.White.copy(alpha = 0.35f))
            Text("Game screen", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.4f))
        }
    }
}
