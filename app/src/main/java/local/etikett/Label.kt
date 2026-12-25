package local.etikett

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface

/** Renders text as large as possible onto a label; preview and print share this bitmap. */
object Label {
    private const val MARGIN_X = Protocol.LEAD_DOTS + 4 // both sides, so the text stays centred
    private const val MARGIN_Y = 3
    private const val MIN_SIZE = 14

    /** Null if the text does not fit legibly. */
    fun render(text: String, lengthMm: Int, bold: Boolean, singleLine: Boolean): Bitmap? {
        val width = lengthMm * Protocol.DOTS_PER_MM
        val height = Protocol.HEAD_DOTS
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        if (text.isBlank()) return bitmap

        val paint = Paint().apply {
            isAntiAlias = false
            color = Color.BLACK
            textAlign = Paint.Align.CENTER
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val paragraphs = text.trim().lines().map { it.trim() }
            .let { if (singleLine) listOf(it.joinToString(" ")) else it }
        for (size in 110 downTo MIN_SIZE) {
            paint.textSize = size.toFloat()
            val lines = wrap(paragraphs, paint, width - 2 * MARGIN_X) ?: continue
            if (singleLine && lines.size > 1) continue
            val step = size * 1.08f
            val first = Rect().also { paint.getTextBounds(lines.first(), 0, lines.first().length, it) }
            val last = Rect().also { paint.getTextBounds(lines.last(), 0, lines.last().length, it) }
            val total = -first.top + step * (lines.size - 1) + last.bottom
            if (total > height - 2 * MARGIN_Y) continue

            var baseline = (height - total) / 2 - first.top
            val canvas = Canvas(bitmap)
            for (line in lines) {
                canvas.drawText(line, width / 2f, baseline, paint)
                baseline += step
            }
            return bitmap
        }
        return null
    }

    /** Wraps at spaces only; null if a single word is already too wide. */
    private fun wrap(paragraphs: List<String>, paint: Paint, maxWidth: Int): List<String>? {
        val lines = mutableListOf<String>()
        for (paragraph in paragraphs) {
            var line = ""
            for (word in paragraph.split(' ').filter { it.isNotEmpty() }) {
                if (paint.measureText(word) > maxWidth) return null
                val joined = if (line.isEmpty()) word else "$line $word"
                if (paint.measureText(joined) <= maxWidth) line = joined
                else { lines += line; line = word }
            }
            lines += line
        }
        return lines
    }

    fun toRaster(bitmap: Bitmap): ByteArray {
        val w = bitmap.width
        val pixels = IntArray(w * bitmap.height)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, bitmap.height)
        // Green channel as brightness, so coloured emoji come out as solid shapes.
        return Protocol.raster(w) { x, y -> Color.green(pixels[y * w + x]) < 128 }
    }
}
