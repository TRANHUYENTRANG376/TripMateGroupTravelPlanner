package vn.udn.ute.tripmate.ui.expense

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.annotation.ColorInt
import androidx.core.content.ContextCompat
import vn.udn.ute.tripmate.R

/**
 * H-03: biểu đồ Donut tự vẽ bằng Canvas.drawArc, không cần thư viện ngoài.
 * Màu từng lát do màn Thống kê truyền vào (token màu theo danh mục, có bản Dark), khớp với chú thích.
 */
class DonutChartView
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
        defStyleAttr: Int = 0,
    ) : View(context, attrs, defStyleAttr) {
        data class Slice(
            val value: Long,
            @param:ColorInt val color: Int,
        )

        private val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.BUTT
            }
        private val rect = RectF()
        private var slices: List<Slice> = emptyList()

        fun setSlices(data: List<Slice>) {
            val positive = data.filter { it.value > 0L }
            if (positive == slices) return
            slices = positive
            invalidate()
        }

        override fun onMeasure(
            widthMeasureSpec: Int,
            heightMeasureSpec: Int,
        ) {
            val wanted = (DEFAULT_SIZE_DP * resources.displayMetrics.density).toInt()
            setMeasuredDimension(resolveSize(wanted, widthMeasureSpec), resolveSize(wanted, heightMeasureSpec))
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val size = minOf(width, height).toFloat()
            val stroke = size * STROKE_RATIO
            paint.strokeWidth = stroke
            val radius = size / 2f - stroke / 2f - EDGE_PX
            val cx = width / 2f
            val cy = height / 2f
            rect.set(cx - radius, cy - radius, cx + radius, cy + radius)
            val sum = slices.sumOf { it.value.toDouble() }
            if (sum == 0.0) {
                paint.color = ContextCompat.getColor(context, R.color.color_divider)
                canvas.drawArc(rect, 0f, FULL_CIRCLE, false, paint)
                return
            }
            var start = START_ANGLE
            slices.forEach { slice ->
                paint.color = slice.color
                val sweep = (slice.value.toDouble() / sum * FULL_CIRCLE).toFloat()
                canvas.drawArc(rect, start, sweep, false, paint)
                start += sweep
            }
        }

        private companion object {
            const val DEFAULT_SIZE_DP = 200f
            const val STROKE_RATIO = 0.16f
            const val EDGE_PX = 6f
            const val START_ANGLE = -90f
            const val FULL_CIRCLE = 360f
        }
    }
