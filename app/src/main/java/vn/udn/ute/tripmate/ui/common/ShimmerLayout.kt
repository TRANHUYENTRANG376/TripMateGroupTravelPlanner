package vn.udn.ute.tripmate.ui.common

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.util.AttributeSet
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import vn.udn.ute.tripmate.R

/** LinearLayout có vệt sáng quét ngang trên các khối con (khung chờ tải). Chỉ chạy khi đang hiển thị. */
class ShimmerLayout
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : LinearLayout(context, attrs) {
        private val shineWidth = 160 * resources.displayMetrics.density
        private val highlight =
            ColorUtils.setAlphaComponent(ContextCompat.getColor(context, R.color.color_bg_surface), HIGHLIGHT_ALPHA)
        private val shader =
            LinearGradient(
                0f,
                0f,
                shineWidth,
                0f,
                intArrayOf(highlight and RGB_MASK, highlight, highlight and RGB_MASK),
                null,
                Shader.TileMode.CLAMP,
            )
        private val paint =
            Paint().apply {
                shader = this@ShimmerLayout.shader
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            }
        private val matrix = Matrix()
        private var progress = 0f
        private val animator =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = SWEEP_MS
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    progress = it.animatedValue as Float
                    invalidate()
                }
            }

        override fun onVisibilityAggregated(isVisible: Boolean) {
            super.onVisibilityAggregated(isVisible)
            if (isVisible) animator.start() else animator.cancel()
        }

        override fun onDetachedFromWindow() {
            animator.cancel()
            super.onDetachedFromWindow()
        }

        override fun dispatchDraw(canvas: Canvas) {
            val save = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
            super.dispatchDraw(canvas)
            matrix.setTranslate(-shineWidth + (width + shineWidth) * progress, 0f)
            shader.setLocalMatrix(matrix)
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            canvas.restoreToCount(save)
        }

        private companion object {
            const val SWEEP_MS = 1_200L
            const val HIGHLIGHT_ALPHA = 150
            const val RGB_MASK = 0x00FFFFFF
        }
    }
