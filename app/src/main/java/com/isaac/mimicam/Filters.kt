package com.isaac.mimicam

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Random
import kotlin.math.hypot
import kotlin.math.max

/** Light leak styles. */
enum class Leak { NONE, WARM, PINK, RAINBOW }

class CamFilter(
    val name: String,
    val emoji: String,
    val matrix: ColorMatrix,
    val swatch: Pair<Int, Int>,
    val vignette: Float = 0f,
    val grain: Float = 0f,
    val leak: Leak = Leak.NONE,
)

private fun chain(vararg ms: ColorMatrix): ColorMatrix {
    val out = ColorMatrix()
    for (m in ms) out.postConcat(m)
    return out
}

private fun sat(s: Float) = ColorMatrix().apply { setSaturation(s) }

private fun contrast(c: Float): ColorMatrix {
    val t = 128f * (1f - c)
    return ColorMatrix(floatArrayOf(c, 0f, 0f, 0f, t, 0f, c, 0f, 0f, t, 0f, 0f, c, 0f, t, 0f, 0f, 0f, 1f, 0f))
}

private fun tint(r: Float, g: Float, b: Float) = ColorMatrix().apply { setScale(r, g, b, 1f) }

private fun shift(r: Float, g: Float, b: Float) =
    ColorMatrix(floatArrayOf(1f, 0f, 0f, 0f, r, 0f, 1f, 0f, 0f, g, 0f, 0f, 1f, 0f, b, 0f, 0f, 0f, 1f, 0f))

private fun sepia() = ColorMatrix(
    floatArrayOf(
        0.393f, 0.769f, 0.189f, 0f, 0f,
        0.349f, 0.686f, 0.168f, 0f, 0f,
        0.272f, 0.534f, 0.131f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )
)

/** Lifted blacks and softer contrast, like old film. */
private fun fade(amount: Float = 1f) = chain(contrast(1f - 0.2f * amount), shift(22f * amount, 20f * amount, 24f * amount))

/** Every filter is free. No locks, no ads, no premium. */
object Filters {
    val all: List<CamFilter> = listOf(
        CamFilter("Original", "📷", ColorMatrix(), 0xFFFFFFFF.toInt() to 0xFFFFD6E7.toInt()),
        CamFilter("Peachy", "🍑", chain(sat(1.1f), tint(1.08f, 1.0f, 0.94f), shift(8f, 4f, 0f)), 0xFFFFC9A8.toInt() to 0xFFFF9EB5.toInt(), vignette = 0.15f),
        CamFilter("Golden", "🌻", chain(sat(1.15f), contrast(1.08f), tint(1.1f, 1.02f, 0.85f), shift(6f, 4f, -4f)), 0xFFFFD36E.toInt() to 0xFFFF9F43.toInt(), vignette = 0.35f, grain = 0.25f),
        CamFilter("Sakura", "🌸", chain(sat(1.05f), tint(1.08f, 0.95f, 1.04f), shift(18f, 0f, 12f), fade(0.5f)), 0xFFFFC1DA.toInt() to 0xFFFF86B6.toInt(), vignette = 0.15f),
        CamFilter("Cotton Candy", "🍭", chain(sat(0.9f), contrast(0.92f), shift(25f, 5f, 30f)), 0xFFFFB8E0.toInt() to 0xFFB8D8FF.toInt(), leak = Leak.PINK),
        CamFilter("Pink Dream", "💗", chain(tint(1.12f, 0.92f, 1.08f), shift(20f, 0f, 15f)), 0xFFFF7EB6.toInt() to 0xFFE85DFF.toInt(), vignette = 0.2f, leak = Leak.PINK),
        CamFilter("Bubblegum", "🫧", chain(sat(1.3f), shift(20f, -5f, 15f)), 0xFFFF6FB5.toInt() to 0xFF7EE8FF.toInt()),
        CamFilter("Berry", "🍓", chain(tint(1.08f, 0.9f, 1.0f), contrast(1.1f), sat(1.1f)), 0xFFE0245E.toInt() to 0xFF9B1B5A.toInt(), vignette = 0.3f),
        CamFilter("Disposable", "🎞️", chain(contrast(1.15f), sat(1.2f), tint(1.06f, 1.0f, 0.9f)), 0xFFFFB347.toInt() to 0xFFFF6F61.toInt(), vignette = 0.5f, grain = 0.45f, leak = Leak.WARM),
        CamFilter("Retro 98", "📼", chain(fade(), sat(0.8f), tint(1.06f, 1.0f, 0.9f)), 0xFFE8C9A0.toInt() to 0xFFB08968.toInt(), vignette = 0.3f, grain = 0.5f),
        CamFilter("Polaroid", "🖼️", chain(shift(10f, 8f, 0f), contrast(0.88f), sat(0.85f), tint(1.05f, 1.0f, 0.92f)), 0xFFFFF3D6.toInt() to 0xFFD9C3A5.toInt(), vignette = 0.25f, grain = 0.15f),
        CamFilter("Mint", "🌿", chain(tint(0.92f, 1.06f, 1.0f), shift(0f, 10f, 6f), sat(0.95f)), 0xFFB5F5D8.toInt() to 0xFF7FD8C0.toInt()),
        CamFilter("Cool Film", "❄️", chain(tint(0.95f, 1.02f, 1.08f), contrast(1.05f), sat(0.9f)), 0xFFB8D8FF.toInt() to 0xFF7FA8E8.toInt(), grain = 0.3f),
        CamFilter("Sunset", "🌅", chain(tint(1.15f, 0.98f, 0.85f), shift(15f, 0f, -10f)), 0xFFFF9A5A.toInt() to 0xFFFF5F8F.toInt(), vignette = 0.2f, leak = Leak.WARM),
        CamFilter("Dreamy", "☁️", chain(fade(), shift(15f, 15f, 15f), sat(0.9f)), 0xFFE8E0FF.toInt() to 0xFFFFE0F0.toInt(), leak = Leak.RAINBOW),
        CamFilter("Lomo", "🔮", chain(contrast(1.3f), sat(1.35f)), 0xFF5A3FA0.toInt() to 0xFFFF4F96.toInt(), vignette = 0.7f),
        CamFilter("Vintage", "🕰️", chain(sat(0.5f), tint(1.1f, 1.0f, 0.8f), shift(10f, 5f, -5f)), 0xFFD9B38C.toInt() to 0xFF8C6A4F.toInt(), vignette = 0.4f, grain = 0.4f),
        CamFilter("Faded", "🌫️", chain(fade(1.6f), sat(0.75f)), 0xFFD8D0D8.toInt() to 0xFFB8AEC0.toInt(), grain = 0.2f),
        CamFilter("Sepia", "🧸", chain(sepia()), 0xFFC8A070.toInt() to 0xFF8A6440.toInt(), vignette = 0.3f, grain = 0.3f),
        CamFilter("Mono", "🤍", chain(sat(0f), contrast(1.1f)), 0xFFFFFFFF.toInt() to 0xFF9A9A9A.toInt()),
        CamFilter("Noir", "🖤", chain(sat(0f), contrast(1.4f)), 0xFF5A5A5A.toInt() to 0xFF111111.toInt(), vignette = 0.6f, grain = 0.5f),
        CamFilter("Midnight", "🦇", chain(sat(0.7f), tint(0.95f, 0.85f, 1.1f), shift(10f, -5f, 25f), contrast(1.15f)), 0xFF3E2C52.toInt() to 0xFFFF5FA2.toInt(), vignette = 0.55f, grain = 0.2f),
    )
}

/** Frames added around the finished photo. */
object Frames {
    const val NONE = 0
    const val CUTIES = 1
    const val POLAROID = 2
    const val FILM = 3
    val names = listOf("No frame", "Cuties", "Polaroid", "Pink film")
}

/** Overlays shared by the live preview and the saved photo, so what you see is what you get. */
object Fx {

    private val grainTile: Bitmap by lazy {
        val n = 160
        val rnd = Random(7)
        val px = IntArray(n * n) {
            val v = (128 + rnd.nextGaussian() * 42).toInt().coerceIn(0, 255)
            Color.argb(255, v, v, v)
        }
        Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
    }

    fun dateText(): String = SimpleDateFormat("''yy MM dd", Locale.US).format(Date())

    fun drawOverlays(c: Canvas, w: Float, h: Float, f: CamFilter, dateStamp: Boolean, stickers: Boolean) {
        val big = max(w, h)

        when (f.leak) {
            Leak.NONE -> Unit
            Leak.WARM -> leak(c, w, h, w * 0.02f, h * 0.12f, big * 0.65f, 0xB0FF8A3D.toInt(), 0x60FF5FA2)
            Leak.PINK -> leak(c, w, h, w * 0.98f, h * 0.08f, big * 0.6f, 0xA0FF6FB5.toInt(), 0x50C77DFF)
            Leak.RAINBOW -> {
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, w, h,
                        intArrayOf(0x50FF9AC8, 0x40FFE38A, 0x308AF0D0, 0x40A8B8FF, 0x50E8A0FF),
                        null, Shader.TileMode.CLAMP,
                    )
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
                }
                c.drawRect(0f, 0f, w, h, p)
            }
        }

        if (f.vignette > 0f) {
            val r = hypot(w, h) / 2f
            val a = (f.vignette * 230).toInt().coerceIn(0, 255)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w / 2f, h / 2f, r,
                    intArrayOf(0, 0, Color.argb(a, 20, 0, 15)),
                    floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
                )
            }
            c.drawRect(0f, 0f, w, h, p)
        }

        if (f.grain > 0f) {
            val p = Paint().apply {
                shader = BitmapShader(grainTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
                    setLocalMatrix(Matrix().apply { val k = w / 720f; setScale(k, k) })
                }
                alpha = (f.grain * 170).toInt().coerceIn(0, 255)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.OVERLAY)
            }
            c.drawRect(0f, 0f, w, h, p)
        }

        if (stickers) drawStickers(c, w, h)

        if (dateStamp) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xFFFF8A2A.toInt()
                textSize = w * 0.05f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textAlign = Paint.Align.RIGHT
                setShadowLayer(w * 0.012f, 0f, 0f, 0xCCFF5A1A.toInt())
            }
            c.drawText(dateText(), w * 0.94f, h - w * 0.06f, p)
        }
    }

    private fun leak(c: Canvas, w: Float, h: Float, x: Float, y: Float, r: Float, c1: Int, c2: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(x, y, r, intArrayOf(c1, c2, 0), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SCREEN)
        }
        c.drawRect(0f, 0f, w, h, p)
    }

    private fun drawStickers(c: Canvas, w: Float, h: Float) {
        Cuties.drawMimi(c, w * 0.17f, h - w * 0.13f, w * 0.22f)
        Cuties.drawNyx(c, w * 0.8f, w * 0.2f, w * 0.18f)
        Cuties.drawHeart(c, w * 0.1f, w * 0.1f, w * 0.07f)
        Cuties.drawHeart(c, w * 0.33f, h - w * 0.06f, w * 0.045f, 0xFFFF9CC7.toInt())
        Cuties.drawHeart(c, w * 0.93f, h * 0.55f, w * 0.05f, 0xFFFF7EB6.toInt())
        Cuties.drawSparkle(c, w * 0.22f, w * 0.08f, w * 0.03f)
        Cuties.drawSparkle(c, w * 0.6f, w * 0.06f, w * 0.022f)
        Cuties.drawSparkle(c, w * 0.92f, h * 0.45f, w * 0.025f)
        Cuties.drawSparkle(c, w * 0.06f, h * 0.7f, w * 0.025f)
    }

    /** Renders the final photo: filter, overlays, then the frame. */
    fun render(src: Bitmap, f: CamFilter, dateStamp: Boolean, frame: Int, mirror: Boolean): Bitmap {
        val scale = minOf(1f, 2400f / max(src.width, src.height))
        val w = (src.width * scale).toInt()
        val h = (src.height * scale).toInt()
        val photo = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(photo)
        val m = Matrix().apply {
            setScale(scale, scale)
            if (mirror) {
                postScale(-1f, 1f)
                postTranslate(w.toFloat(), 0f)
            }
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = android.graphics.ColorMatrixColorFilter(f.matrix)
        }
        c.drawBitmap(src, m, paint)
        drawOverlays(c, w.toFloat(), h.toFloat(), f, dateStamp, frame == Frames.CUTIES)
        return when (frame) {
            Frames.POLAROID -> polaroid(photo).also { photo.recycle() }
            Frames.FILM -> film(photo).also { photo.recycle() }
            else -> photo
        }
    }

    private fun polaroid(photo: Bitmap): Bitmap {
        val w = photo.width.toFloat()
        val h = photo.height.toFloat()
        val b = w * 0.055f
        val bottom = w * 0.26f
        val out = Bitmap.createBitmap((w + 2 * b).toInt(), (h + b + bottom).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(0xFFFFFCF7.toInt())
        c.drawBitmap(photo, b, b, null)
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFF5FA2.toInt()
            textSize = w * 0.065f
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC)
        }
        c.drawText("Mimi Cam ♡", b * 1.4f, h + b + bottom * 0.5f, title)
        val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF9A7A8C.toInt()
            textSize = w * 0.036f
            typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        }
        c.drawText(SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date()), b * 1.45f, h + b + bottom * 0.75f, sub)
        Cuties.drawMimi(c, out.width - b - bottom * 0.4f, h + b + bottom * 0.62f, bottom * 0.5f)
        Cuties.drawHeart(c, out.width - b - bottom * 0.95f, h + b + bottom * 0.4f, bottom * 0.16f)
        return out
    }

    private fun film(photo: Bitmap): Bitmap {
        val w = photo.width.toFloat()
        val h = photo.height.toFloat()
        val side = w * 0.1f
        val tb = w * 0.035f
        val out = Bitmap.createBitmap((w + 2 * side).toInt(), (h + 2 * tb).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(0xFFFF7EB6.toInt())
        c.drawBitmap(photo, side, tb, null)
        val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFF0F6.toInt() }
        val hw = side * 0.42f
        val hh = side * 0.3f
        val step = side * 0.62f
        var y = tb + step * 0.3f
        while (y + hh < out.height - tb * 0.5f) {
            for (x in floatArrayOf(side / 2f, out.width - side / 2f)) {
                c.drawRoundRect(RectF(x - hw / 2, y, x + hw / 2, y + hh), hh * 0.3f, hh * 0.3f, hole)
            }
            y += step
        }
        return out
    }
}
