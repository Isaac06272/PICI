package com.gameshelf.app

import android.view.KeyEvent
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.radialgamepad.library.config.ButtonConfig
import com.swordfish.radialgamepad.library.config.CrossConfig
import com.swordfish.radialgamepad.library.config.PrimaryDialConfig
import com.swordfish.radialgamepad.library.config.RadialGamePadConfig
import com.swordfish.radialgamepad.library.config.RadialGamePadTheme
import com.swordfish.radialgamepad.library.config.SecondaryDialConfig

/** On-screen controller layouts, built with RadialGamePad. */
object Pads {

    private val theme = RadialGamePadTheme(
        normalColor = 0x40FFFFFF,
        pressedColor = 0xCCF5B841.toInt(),
        simulatedColor = 0x66F5B841,
        textColor = 0xE6FFFFFF.toInt(),
        backgroundColor = 0x14FFFFFF,
        lightColor = 0x26FFFFFF,
        strokeWidthDp = 1.5f,
        normalStrokeColor = 0x33FFFFFF,
        lightStrokeColor = 0x1FFFFFFF,
        backgroundStrokeColor = 0x1AFFFFFF,
    )

    private fun button(id: Int, label: String) = ButtonConfig(id = id, label = label)

    private fun single(index: Int, id: Int, label: String) =
        SecondaryDialConfig.SingleButton(index, 1f, 0f, button(id, label))

    private fun empty(index: Int) = SecondaryDialConfig.Empty(index, 1, 1f, 0f)

    fun left(layout: PadLayout): RadialGamePadConfig {
        val hasL = layout in setOf(PadLayout.GBA, PadLayout.FOUR_BUTTONS, PadLayout.NDS, PadLayout.FULL)
        val hasL2 = layout == PadLayout.FULL
        val selectLabel = if (layout == PadLayout.ARCADE) "COIN" else "SELECT"
        val dials = buildList<SecondaryDialConfig> {
            add(single(2, KeyEvent.KEYCODE_BUTTON_SELECT, selectLabel))
            add(if (hasL) single(3, KeyEvent.KEYCODE_BUTTON_L1, "L") else empty(3))
            add(if (hasL2) single(4, KeyEvent.KEYCODE_BUTTON_L2, "L2") else empty(4))
            if (layout == PadLayout.FULL) {
                add(empty(8))
                add(SecondaryDialConfig.Stick(9, 2, 2.2f, 0.1f, GLRetroView.MOTION_SOURCE_ANALOG_LEFT, KeyEvent.KEYCODE_BUTTON_THUMBL))
            }
        }
        return RadialGamePadConfig(
            sockets = 12,
            primaryDial = PrimaryDialConfig.Cross(CrossConfig(GLRetroView.MOTION_SOURCE_DPAD)),
            secondaryDials = dials,
            theme = theme,
        )
    }

    fun right(layout: PadLayout): RadialGamePadConfig {
        val hasR = layout in setOf(PadLayout.GBA, PadLayout.FOUR_BUTTONS, PadLayout.NDS, PadLayout.FULL)
        val hasR2 = layout == PadLayout.FULL
        val primary = when (layout) {
            PadLayout.TWO_BUTTONS, PadLayout.GBA -> PrimaryDialConfig.PrimaryButtons(
                listOf(button(KeyEvent.KEYCODE_BUTTON_A, "A"), button(KeyEvent.KEYCODE_BUTTON_B, "B")),
                rotationInDegrees = 30f,
            )
            else -> PrimaryDialConfig.PrimaryButtons(
                listOf(
                    button(KeyEvent.KEYCODE_BUTTON_A, "A"),
                    button(KeyEvent.KEYCODE_BUTTON_X, "X"),
                    button(KeyEvent.KEYCODE_BUTTON_Y, "Y"),
                    button(KeyEvent.KEYCODE_BUTTON_B, "B"),
                )
            )
        }
        val dials = buildList<SecondaryDialConfig> {
            add(single(4, KeyEvent.KEYCODE_BUTTON_START, "START"))
            add(if (hasR) single(3, KeyEvent.KEYCODE_BUTTON_R1, "R") else empty(3))
            add(if (hasR2) single(2, KeyEvent.KEYCODE_BUTTON_R2, "R2") else empty(2))
            add(single(10, KeyEvent.KEYCODE_BUTTON_MODE, "MENU"))
            if (layout == PadLayout.FULL) {
                add(SecondaryDialConfig.Stick(8, 2, 2.2f, 0.1f, GLRetroView.MOTION_SOURCE_ANALOG_RIGHT, KeyEvent.KEYCODE_BUTTON_THUMBR))
            }
        }
        return RadialGamePadConfig(
            sockets = 12,
            primaryDial = primary,
            secondaryDials = dials,
            theme = theme,
        )
    }
}
