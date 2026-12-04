package com.gameshelf.app

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import android.view.InputDevice
import android.view.KeyEvent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/** Whether the user is driving the UI with a controller (shows focus highlights and button hints). */
object InputMode {
    var controller by mutableStateOf(false)
}

/**
 * Gamepad handling shared by both activities:
 * A acts as "OK" (D-pad centre), B as Back. Buttons the UI doesn't use (L1, R1, Start…) are
 * passed on through [unhandled] so screens can give them a job.
 */
object Gamepad {
    private val _unhandled = MutableSharedFlow<Int>(extraBufferCapacity = 16)
    val unhandled: SharedFlow<Int> = _unhandled

    fun isGamepad(event: android.view.InputEvent): Boolean =
        event.source and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
            event.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK ||
            event.source and InputDevice.SOURCE_DPAD == InputDevice.SOURCE_DPAD

    /**
     * Runs [event] through the UI. [dispatch] is the activity's own super.dispatchKeyEvent,
     * [back] its back action. Returns whether the event was used.
     */
    fun dispatch(event: KeyEvent, dispatch: (KeyEvent) -> Boolean, back: () -> Unit): Boolean {
        if (isGamepad(event) && event.keyCode != KeyEvent.KEYCODE_BACK) InputMode.controller = true
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_B) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) back()
            return true
        }
        val e = if (event.keyCode == KeyEvent.KEYCODE_BUTTON_A) {
            KeyEvent(
                event.downTime, event.eventTime, event.action, KeyEvent.KEYCODE_DPAD_CENTER, event.repeatCount,
                event.metaState, event.deviceId, event.scanCode, event.flags, event.source,
            )
        } else event
        if (dispatch(e)) return true
        if (!isGamepad(e)) return false
        // D-pad moves focus on key down; other buttons act on release.
        val nav = e.keyCode in navKeys
        if ((nav && e.action == KeyEvent.ACTION_DOWN) || (!nav && e.action == KeyEvent.ACTION_UP)) _unhandled.tryEmit(e.keyCode)
        return true
    }

    val navKeys = setOf(
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER,
    )
}

private val ringColor = Brand.Accent

/**
 * Click + long-click for cards and buttons. Shrinks while pressed; with a controller, the focused
 * one grows a little, gets a gold ring and ticks. Y or X on a controller does the long-click.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.pressable(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    corner: Dp = 18.dp,
    clickSound: Boolean = true,
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val ring = focused && InputMode.controller
    val haptics = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        when {
            pressed -> 0.95f
            ring -> 1.05f
            else -> 1f
        },
        // Tactile press: quick and nearly flat. The controller focus lift keeps a little bounce.
        if (pressed) spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium)
        else spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "press",
    )
    LaunchedEffect(ring) { if (ring) Sfx.play(Sfx.Sound.MOVE) }
    this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .drawWithContent {
            drawContent()
            if (ring) {
                val pad = 4.dp.toPx()
                val r = corner.toPx() + pad
                drawRoundRect(
                    ringColor.copy(alpha = 0.35f), Offset(-pad - 3f, -pad - 3f),
                    Size(size.width + 2 * pad + 6f, size.height + 2 * pad + 6f), CornerRadius(r + 3f), style = Stroke(6.dp.toPx()),
                )
                drawRoundRect(
                    ringColor, Offset(-pad, -pad), Size(size.width + 2 * pad, size.height + 2 * pad),
                    CornerRadius(r), style = Stroke(2.5.dp.toPx()),
                )
            }
        }
        .onKeyEvent {
            if (onLongClick != null && (it.key == Key.ButtonY || it.key == Key.ButtonX)) {
                if (it.type == KeyEventType.KeyUp) {
                    Sfx.play(Sfx.Sound.OPEN)
                    onLongClick()
                }
                true
            } else false
        }
        .combinedClickable(
            interactionSource = source,
            indication = null,
            role = Role.Button,
            onLongClick = onLongClick?.let { lc ->
                {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    Sfx.play(Sfx.Sound.OPEN)
                    lc()
                }
            },
            onClick = {
                if (clickSound) Sfx.play(Sfx.Sound.SELECT)
                onClick()
            },
        )
}

/** Clickable list row (menus, sheets) with a ripple and a controller focus highlight. */
fun Modifier.menuClick(onClick: () -> Unit, corner: Dp = 14.dp): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val ring = focused && InputMode.controller
    LaunchedEffect(ring) { if (ring) Sfx.play(Sfx.Sound.MOVE) }
    val shape = RoundedCornerShape(corner)
    this
        .clip(shape)
        .background(if (ring) Brand.Accent.copy(alpha = 0.12f) else Color.Transparent)
        .border(if (ring) 2.dp else 0.dp, if (ring) Brand.Accent else Color.Transparent, shape)
        .clickable(interactionSource = source, indication = ripple()) {
            Sfx.play(Sfx.Sound.SELECT)
            onClick()
        }
}

/** A controller button glyph, e.g. (A). */
@Composable
fun ButtonGlyph(label: String, color: Color) {
    Box(
        Modifier
            .height(22.dp)
            .widthIn(min = 22.dp)
            .clip(if (label.length == 1) CircleShape else RoundedCornerShape(6.dp))
            .background(color)
            .padding(horizontal = if (label.length == 1) 0.dp else 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.Black.copy(alpha = 0.8f), fontSize = 11.sp, fontFamily = DisplayFont, maxLines = 1)
    }
}

/** Bar of button hints shown while a controller is in use, like a console's menu footer. */
@Composable
fun ControllerHints(hints: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(Brand.Surface.copy(alpha = 0.92f))
            .border(1.dp, Brand.Outline, RoundedCornerShape(50))
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        for ((button, action) in hints) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ButtonGlyph(button, glyphColor(button))
                Spacer(Modifier.width(6.dp))
                Text(action, color = Brand.Text, fontSize = 12.sp, maxLines = 1)
            }
        }
    }
}

private fun glyphColor(button: String) = when (button) {
    "A" -> Color(0xFF6BD68A)
    "B" -> Color(0xFFFF7B7B)
    "X" -> Color(0xFF6FA8FF)
    "Y" -> Color(0xFFFFD45E)
    else -> Color(0xFFC9CEDD)
}
