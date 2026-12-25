package local.etikett

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/** Shows the label to scale: 14 mm tape with the 12 mm printable strip in the middle. */
class LabelView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private val paper = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val image = Paint(Paint.FILTER_BITMAP_FLAG)
    private val rect = RectF()

    var bitmap: Bitmap? = null
        set(value) { field = value; invalidate() }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        // Fixed for the 30 mm label, so the layout does not jump between sizes.
        setMeasuredDimension(w, minOf(w * 14 / 30, (170 * resources.displayMetrics.density).toInt()))
    }

    override fun onDraw(canvas: Canvas) {
        val b = bitmap ?: return
        val lengthMm = b.width.toFloat() / Protocol.DOTS_PER_MM
        val mm = minOf(width / lengthMm, height / 14f)
        val left = (width - lengthMm * mm) / 2
        val top = (height - 14 * mm) / 2
        rect.set(left, top, left + lengthMm * mm, top + 14 * mm)
        canvas.drawRoundRect(rect, mm, mm, paper)
        rect.inset(0f, mm)
        canvas.drawBitmap(b, null, rect, image)
    }
}
