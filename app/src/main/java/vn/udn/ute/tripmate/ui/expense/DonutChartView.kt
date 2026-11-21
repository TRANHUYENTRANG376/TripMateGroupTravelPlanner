package vn.udn.ute.tripmate.ui.expense

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/** H-03: Custom donut Canvas.drawArc, không cần thư viện biểu đồ ngoài. */
class DonutChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }
    private val colors = listOf(
        Color.rgb(15, 122, 99), Color.rgb(59, 130, 246),
        Color.rgb(245, 158, 11), Color.rgb(236, 72, 153), Color.rgb(139, 92, 246)
    )
    private var values: List<Long> = emptyList()

    fun setValues(data: List<Long>) {
        values = data.filter { it > 0L }
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val wanted = (220f * resources.displayMetrics.density).toInt()
        setMeasuredDimension(resolveSize(wanted, widthMeasureSpec), resolveSize(wanted, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = minOf(width, height).toFloat()
        val stroke = size * 0.16f
        paint.strokeWidth = stroke
        val pad = stroke / 2f + 6f
        val cx = width / 2f
        val cy = height / 2f
        val radius = size / 2f - pad
        val rect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        val sum = values.sumOf { it.toDouble() }
        if (sum == 0.0) {
            paint.color = Color.LTGRAY
            canvas.drawArc(rect, 0f, 360f, false, paint)
            return
        }
        var start = -90f
        values.forEachIndexed { index, value ->
            paint.color = colors[index % colors.size]
            val sweep = (value.toDouble() / sum * 360.0).toFloat()
            canvas.drawArc(rect, start, sweep, false, paint)
            start += sweep
        }
    }
}
