package com.isaac.mimicam

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/**
 * The Mimi Cam characters, drawn in code so they stay sharp at any size.
 * Mimi: a pink bunny with a bow. Nyx: a little bat-kitty with a heart clip.
 * Each one is drawn around (cx, cy), the centre of its head; [s] is the head width.
 */
object Cuties {

    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
    }

    private fun line(color: Int, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        this.color = color
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private fun Canvas.oval(x: Float, y: Float, rx: Float, ry: Float, p: Paint) =
        drawOval(RectF(x - rx, y - ry, x + rx, y + ry), p)

    /** Head width 100 units: everything below is drawn in that unit space. */
    private inline fun Canvas.unitSpace(cx: Float, cy: Float, s: Float, block: Canvas.() -> Unit) {
        save()
        translate(cx, cy)
        scale(s / 100f, s / 100f)
        block()
        restore()
    }

    fun heartPath(cx: Float, cy: Float, size: Float): Path = Path().apply {
        moveTo(cx, cy + 0.35f * size)
        cubicTo(cx - 0.6f * size, cy - 0.05f * size, cx - 0.35f * size, cy - 0.55f * size, cx, cy - 0.2f * size)
        cubicTo(cx + 0.35f * size, cy - 0.55f * size, cx + 0.6f * size, cy - 0.05f * size, cx, cy + 0.35f * size)
        close()
    }

    fun drawHeart(c: Canvas, cx: Float, cy: Float, size: Float, color: Int = 0xFFFF5FA2.toInt(), outline: Boolean = true) {
        val p = heartPath(cx, cy, size)
        c.drawPath(p, fill(color))
        if (outline) c.drawPath(p, line(0xFF6B4558.toInt(), size * 0.07f))
    }

    fun drawSparkle(c: Canvas, cx: Float, cy: Float, r: Float, color: Int = 0xFFFFFFFF.toInt()) {
        val p = Path().apply {
            moveTo(cx, cy - r)
            quadTo(cx, cy, cx + r, cy)
            quadTo(cx, cy, cx, cy + r)
            quadTo(cx, cy, cx - r, cy)
            quadTo(cx, cy, cx, cy - r)
            close()
        }
        c.drawPath(p, fill(color))
    }

    fun drawMimi(c: Canvas, cx: Float, cy: Float, s: Float) = c.unitSpace(cx, cy, s) {
        val out = line(0xFF6B4558.toInt(), 3.2f)
        val white = fill(0xFFFFF5F8.toInt())
        val innerEar = fill(0xFFFFB6D0.toInt())

        // ears
        for (side in intArrayOf(-1, 1)) {
            save()
            rotate(side * 12f, side * 24f, -40f)
            oval(side * 24f, -62f, 13f, 34f, white)
            oval(side * 24f, -62f, 13f, 34f, out)
            oval(side * 24f, -58f, 6.5f, 24f, innerEar)
            restore()
        }
        // head
        oval(0f, 0f, 50f, 40f, white)
        oval(0f, 0f, 50f, 40f, out)
        // blush
        val blush = fill(0x99FF8FB8.toInt())
        oval(-33f, 14f, 9f, 5.5f, blush)
        oval(33f, 14f, 9f, 5.5f, blush)
        // eyes
        val eye = fill(0xFF3B2A3A.toInt())
        val shine = fill(0xFFFFFFFF.toInt())
        for (side in intArrayOf(-1, 1)) {
            oval(side * 19f, 0f, 6.5f, 9f, eye)
            oval(side * 19f - 2f, -3.5f, 2.6f, 2.6f, shine)
            oval(side * 19f + 2f, 3f, 1.2f, 1.2f, shine)
        }
        // nose + mouth
        oval(0f, 9f, 3f, 2.2f, fill(0xFFFF7FAF.toInt()))
        val mouth = Path().apply {
            moveTo(-7f, 13f)
            quadTo(-3.5f, 19f, 0f, 14f)
            quadTo(3.5f, 19f, 7f, 13f)
        }
        drawPath(mouth, line(0xFF6B4558.toInt(), 2.4f))
        // bow
        val bow = Path().apply {
            moveTo(30f, -38f); lineTo(15f, -49f); lineTo(17f, -27f); close()
            moveTo(30f, -38f); lineTo(45f, -49f); lineTo(43f, -27f); close()
        }
        drawPath(bow, fill(0xFFFF4F96.toInt()))
        drawPath(bow, line(0xFF6B4558.toInt(), 2.4f))
        oval(30f, -38f, 5f, 5f, fill(0xFFFF8FC0.toInt()))
        oval(30f, -38f, 5f, 5f, line(0xFF6B4558.toInt(), 2.2f))
    }

    fun drawNyx(c: Canvas, cx: Float, cy: Float, s: Float) = c.unitSpace(cx, cy, s) {
        val out = line(0xFF22172E.toInt(), 3.2f)
        val body = fill(0xFF3E2C52.toInt())
        val wing = fill(0xFF5A4275.toInt())
        val pinkInner = fill(0xFFFF9CC7.toInt())

        // bat wings
        for (side in intArrayOf(-1, 1)) {
            val w = Path().apply {
                moveTo(side * 44f, -8f)
                lineTo(side * 82f, -34f)
                quadTo(side * 80f, -12f, side * 70f, -6f)
                quadTo(side * 68f, 4f, side * 58f, 4f)
                quadTo(side * 56f, 14f, side * 44f, 12f)
                close()
            }
            drawPath(w, wing)
            drawPath(w, out)
        }
        // cat ears
        for (side in intArrayOf(-1, 1)) {
            val ear = Path().apply {
                moveTo(side * 46f, -18f); lineTo(side * 40f, -68f); lineTo(side * 8f, -36f); close()
            }
            drawPath(ear, body)
            drawPath(ear, out)
            val inner = Path().apply {
                moveTo(side * 37f, -30f); lineTo(side * 36f, -56f); lineTo(side * 18f, -37f); close()
            }
            drawPath(inner, pinkInner)
        }
        // head
        oval(0f, 0f, 50f, 40f, body)
        oval(0f, 0f, 50f, 40f, out)
        // eyes
        val white = fill(0xFFFFFFFF.toInt())
        val pupil = fill(0xFFB57BEA.toInt())
        val dark = fill(0xFF22172E.toInt())
        for (side in intArrayOf(-1, 1)) {
            oval(side * 19f, 2f, 10f, 12f, white)
            oval(side * 19f, 4f, 6.5f, 8.5f, pupil)
            oval(side * 19f, 5f, 3.5f, 4.5f, dark)
            oval(side * 19f - 2.5f, -0.5f, 2.8f, 2.8f, white)
        }
        // blush
        val blush = fill(0xAAFF7FB0.toInt())
        oval(-34f, 17f, 8f, 4.5f, blush)
        oval(34f, 17f, 8f, 4.5f, blush)
        // mouth with a tiny fang
        val mouth = Path().apply {
            moveTo(-6f, 15f)
            quadTo(-3f, 19f, 0f, 15.5f)
            quadTo(3f, 19f, 6f, 15f)
        }
        drawPath(mouth, line(0xFFFFC2DC.toInt(), 2.2f))
        val fang = Path().apply { moveTo(2f, 16.5f); lineTo(6f, 16f); lineTo(4.3f, 21f); close() }
        drawPath(fang, white)
        // heart hair clip
        drawHeart(this, 30f, -42f, 16f, 0xFFFF5FA2.toInt())
    }
}
