package com.fitness.app.feature.saved

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.content.FileProvider
import androidx.print.PrintHelper
import java.io.File
import java.io.FileOutputStream

/**
 * The QR as something you can actually stick on a container.
 *
 * The dialog's on-screen code is deliberately not what gets exported: a bare
 * square on a jar tells you nothing until you scan it, so the label carries
 * the meal's name and its calories underneath. That also makes a sheet of
 * printed labels sortable by eye.
 *
 * Drawn white-on-black at print resolution rather than scaled up from the
 * preview — a 512px code enlarged to a label edge is a code a scanner has to
 * work at.
 */
object QrLabel {

    private const val WIDTH = 900
    private const val CODE = 720
    private const val PADDING = 60

    fun render(
        code: Bitmap,
        name: String,
        calories: Int,
        proteinG: Double,
        quantity: Double?,
        unit: String?,
    ): Bitmap {
        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 56f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val detailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = 42f
            textAlign = Paint.Align.CENTER
        }

        // Everything the meal was saved with, so a printed label is a record
        // and not just a pointer at one.
        val lines = listOfNotNull(
            quantity?.let { "מנה: ${formatGrams(it)} ${unit ?: "מנה"}" },
            "${calories} קק״ל",
            "${formatGrams(proteinG)} ג׳ חלבון",
        )
        val nameHeight = namePaint.fontSpacing
        val detailHeight = detailPaint.fontSpacing
        val height =
            (PADDING + CODE + 24 + nameHeight + 8 + detailHeight * lines.size + PADDING).toInt()

        val label = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(label)
        canvas.drawColor(Color.WHITE)

        val scaled = Bitmap.createScaledBitmap(code, CODE, CODE, false)
        canvas.drawBitmap(scaled, ((WIDTH - CODE) / 2).toFloat(), PADDING.toFloat(), null)

        var y = PADDING + CODE + 24 + nameHeight - namePaint.descent()
        canvas.drawText(name, WIDTH / 2f, y, namePaint)

        lines.forEach { line ->
            y += 8 + detailHeight
            canvas.drawText(line, WIDTH / 2f, y, detailPaint)
        }
        return label
    }

    /** Hands the label to the system print dialog. */
    fun print(context: Context, label: Bitmap, name: String) {
        PrintHelper(context).apply {
            // The label is a fixed rectangle; letting it fill the page would
            // crop the caption off the bottom.
            scaleMode = PrintHelper.SCALE_MODE_FIT
            colorMode = PrintHelper.COLOR_MODE_MONOCHROME
        }.printBitmap("ברקוד — $name", label)
    }

    /**
     * Shares the label as a PNG. The route to a printer the print dialog does
     * not reach — a label shop, a shared drive, or a message to someone with
     * the printer.
     */
    fun share(context: Context, label: Bitmap, name: String) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "barcode-${name.take(40).replace(Regex("[^\\p{L}\\p{N}]+"), "-")}.png")
        FileOutputStream(file).use { label.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(
            Intent.createChooser(intent, "שיתוף הברקוד").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            },
        )
    }

    private fun formatGrams(value: Double): String =
        if (value % 1.0 == 0.0) value.toInt().toString() else "%.1f".format(value)
}
