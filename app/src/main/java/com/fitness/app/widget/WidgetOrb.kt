package com.fitness.app.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/**
 * The pace orb, drawn for the home screen.
 *
 * A straight port of the Compose [com.fitness.app.ui.components.PaceOrb], kept
 * deliberately identical in *order* — body shading, contents, the shell's
 * inward shadow, then the highlights it throws. Drawing the highlights earlier
 * flattens the ball into a disc, and the two implementations have to agree or
 * the widget stops looking like the app.
 *
 * RemoteViews cannot draw, so this is the only way the app's signature object
 * can appear on a home screen at all.
 */
object WidgetOrb {

    private const val SIZE = 320

    fun render(left: Float, due: Float, tint: Color): Bitmap {
        val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val r = SIZE / 2f * 0.86f
        val cx = SIZE / 2f
        val cy = SIZE / 2f - r * 0.07f
        val top = cy - r
        val bottom = cy + r
        val ink = tint.toArgb()

        // ---- the shadow it sits in ----
        canvas.drawOval(
            RectF(cx - r * 0.85f, bottom - r * 0.04f, cx + r * 0.85f, bottom + r * 0.40f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, bottom + r * 0.14f, r * 0.9f,
                    intArrayOf(0x66000000, 0x00000000), floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )

        val ball = Path().apply {
            addOval(RectF(cx - r, top, cx + r, bottom), Path.Direction.CW)
        }

        // ---- the empty glass: dark, so the liquid has somewhere to be ----
        canvas.drawCircle(
            cx, cy, r,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx - r * 0.3f, cy - r * 0.35f, r * 1.5f,
                    intArrayOf(0x1A000000, 0x5C000000), floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )

        canvas.save()
        canvas.clipPath(ball)

        val fill = left.coerceIn(0f, 1f)
        val surface = bottom - (bottom - top) * fill

        if (fill > 0.005f) {
            canvas.drawRect(
                cx - r, surface, cx + r, bottom,
                Paint().apply {
                    shader = LinearGradient(
                        0f, surface, 0f, bottom,
                        intArrayOf(alpha(ink, 0.95f), alpha(ink, 0.70f), alpha(ink, 0.93f)),
                        floatArrayOf(0f, 0.5f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                },
            )
            // Light gathering under the curve.
            canvas.drawOval(
                RectF(cx - r * 0.8f, bottom - r * 0.5f, cx + r * 0.8f, bottom),
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        cx, bottom - r * 0.18f, r * 0.75f,
                        intArrayOf(0x57FFFFFF, 0x00FFFFFF), floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP,
                    )
                },
            )
            // The meniscus — what makes a level look like a level.
            canvas.drawOval(
                RectF(cx - r, surface - r * 0.055f, cx + r, surface + r * 0.055f),
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x80FFFFFF.toInt() },
            )
            canvas.drawOval(
                RectF(cx - r, surface - r * 0.026f, cx + r, surface + r * 0.059f),
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = alpha(ink, 0.92f) },
            )
        }

        // ---- where the day should still be ----
        val dueY = bottom - (bottom - top) * due.coerceIn(0f, 1f)
        canvas.drawLine(
            cx - r * 0.97f, dueY, cx + r * 0.97f, dueY,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xE6FFFFFF.toInt()
                strokeWidth = SIZE * 0.017f
                pathEffect = DashPathEffect(floatArrayOf(SIZE * 0.038f, SIZE * 0.038f), 0f)
            },
        )

        // ---- the shell's shadow, cast inward ----
        canvas.drawCircle(
            cx, cy, r,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, r,
                    intArrayOf(0x00000000, 0x00000000, 0x70000000),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )

        // ---- highlights the shell throws ----
        canvas.drawOval(
            RectF(cx - r * 0.92f, cy - r * 0.98f, cx + r * 0.23f, cy + r * 0.02f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx - r * 0.34f, cy - r * 0.46f, r * 0.6f,
                    intArrayOf(0x80FFFFFF.toInt(), 0x00FFFFFF), floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )
        canvas.save()
        canvas.rotate(-28f, cx - r * 0.36f, cy - r * 0.52f)
        canvas.drawOval(
            RectF(cx - r * 0.60f, cy - r * 0.66f, cx - r * 0.12f, cy - r * 0.39f),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx - r * 0.36f, cy - r * 0.52f, r * 0.28f,
                    intArrayOf(0xF2FFFFFF.toInt(), 0x00FFFFFF), floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            },
        )
        canvas.restore()
        canvas.restore()

        // ---- the rim ----
        canvas.drawCircle(
            cx, cy, r,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = SIZE * 0.011f
                shader = LinearGradient(
                    cx - r, top, cx + r, bottom,
                    0x9EFFFFFF.toInt(), 0x1FFFFFFF, Shader.TileMode.CLAMP,
                )
            },
        )
        return bitmap
    }

    private fun alpha(color: Int, fraction: Float): Int =
        (color and 0x00FFFFFF) or (((fraction * 255).toInt().coerceIn(0, 255)) shl 24)
}
