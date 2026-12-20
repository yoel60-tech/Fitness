package com.fitness.app.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.graphics.toArgb
import com.fitness.app.ui.theme.FitnessColors
import com.fitness.app.ui.theme.PaletteStore

/**
 * The widget's lit page, drawn as a bitmap.
 *
 * RemoteViews cannot express a gradient, let alone two soft blooms over one,
 * and a widget that ignores the palette the app is wearing looks like a
 * different app on the same home screen. Painting the page into a bitmap is
 * the only way to give a widget the same ground the app has.
 *
 * The rounded corners are baked in rather than clipped by the host: clipping a
 * RemoteViews ImageView to a shape needs API 31, and the widget supports
 * further back than that.
 */
object WidgetBackdrop {

    /** Big enough to stretch to any placed size without banding. */
    private const val WIDTH = 640
    private const val HEIGHT = 420
    private const val RADIUS = 56f

    fun colors(context: Context): FitnessColors =
        PaletteStore.read(context).fitness(dark = isDark(context))

    fun isDark(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    fun render(context: Context): Bitmap {
        val fitness = colors(context)
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val rect = RectF(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat())

        // The page, corner to corner — the same direction the app draws it.
        val page = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                WIDTH.toFloat(), 0f, 0f, HEIGHT.toFloat(),
                fitness.pageTop.toArgb(), fitness.pageBottom.toArgb(),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(rect, RADIUS, RADIUS, page)

        // Two lights, held off the middle. A bloom that reaches the centre
        // stops being a light source and becomes the page colour.
        canvas.save()
        canvas.clipRect(rect)
        bloom(canvas, fitness.bloomA.toArgb(), WIDTH * 1.02f, -HEIGHT * 0.06f, WIDTH * 0.72f)
        bloom(canvas, fitness.bloomB.toArgb(), -WIDTH * 0.18f, HEIGHT * 0.72f, WIDTH * 0.56f)
        canvas.restore()

        // The lit near edge every card in the app carries.
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, 4f,
                (0x40FFFFFF).toInt(), (0x00FFFFFF),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRoundRect(RectF(0f, 0f, WIDTH.toFloat(), 4f), RADIUS, RADIUS, edge)

        return bitmap
    }

    private fun bloom(canvas: Canvas, color: Int, cx: Float, cy: Float, radius: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, radius,
                intArrayOf(color, color and 0x00FFFFFF),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx, cy, radius, paint)
    }
}
