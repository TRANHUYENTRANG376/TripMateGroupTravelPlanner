package vn.udn.ute.tripmate.ui.member

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import vn.udn.ute.tripmate.R

/** Khung ngắm vuông của màn Quét QR: vùng ngoài tối mờ, 4 góc trắng dày, vạch quét chạy lên xuống. Chỉ để vẽ. */
class ScanFrameView
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : View(context, attrs) {
        private val density = resources.displayMetrics.density
        private val radius = 24 * density
        private val arm = 36 * density
        private val frame = RectF()
        private val arc = RectF()
        private val corners = Path()

        private val scrim = Paint().apply { color = ContextCompat.getColor(context, R.color.color_badge_dark_overlay) }
        private val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        private val corner =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ContextCompat.getColor(context, R.color.color_text_on_primary)
                style = Paint.Style.STROKE
                strokeWidth = 5 * density
                strokeCap = Paint.Cap.ROUND
            }
        private val line =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ContextCompat.getColor(context, R.color.color_primary)
                strokeWidth = 3 * density
                strokeCap = Paint.Cap.ROUND
            }

        private var progress = 0.5f
        private val animator =
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = SWEEP_MS
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    progress = it.animatedValue as Float
                    invalidate()
                }
            }

        init {
            setLayerType(LAYER_TYPE_HARDWARE, null)
        }

        fun setDetected(detected: Boolean) {
            corner.color =
                ContextCompat.getColor(
                    context,
                    if (detected) R.color.color_primary else R.color.color_text_on_primary,
                )
            if (detected) animator.pause() else if (!animator.isRunning) animator.start()
            invalidate()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            animator.start()
        }

        override fun onDetachedFromWindow() {
            animator.cancel()
            super.onDetachedFromWindow()
        }

        override fun onSizeChanged(
            w: Int,
            h: Int,
            oldw: Int,
            oldh: Int,
        ) {
            val side = minOf(w * 0.7f, h * 0.5f)
            val left = (w - side) / 2
            val top = (h - side) / 2
            frame.set(left, top, left + side, top + side)
            buildCorners()
        }

        private fun buildCorners() {
            val d = radius * 2
            corners.rewind()
            corners.moveTo(frame.left, frame.top + arm)
            arc.set(frame.left, frame.top, frame.left + d, frame.top + d)
            corners.arcTo(arc, 180f, 90f)
            corners.lineTo(frame.left + arm, frame.top)
            corners.moveTo(frame.right - arm, frame.top)
            arc.set(frame.right - d, frame.top, frame.right, frame.top + d)
            corners.arcTo(arc, 270f, 90f)
            corners.lineTo(frame.right, frame.top + arm)
            corners.moveTo(frame.right, frame.bottom - arm)
            arc.set(frame.right - d, frame.bottom - d, frame.right, frame.bottom)
            corners.arcTo(arc, 0f, 90f)
            corners.lineTo(frame.right - arm, frame.bottom)
            corners.moveTo(frame.left + arm, frame.bottom)
            arc.set(frame.left, frame.bottom - d, frame.left + d, frame.bottom)
            corners.arcTo(arc, 90f, 90f)
            corners.lineTo(frame.left, frame.bottom - arm)
        }

        override fun onDraw(canvas: Canvas) {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrim)
            canvas.drawRoundRect(frame, radius, radius, hole)
            canvas.drawPath(corners, corner)
            val y = frame.top + radius + (frame.height() - 2 * radius) * progress
            canvas.drawLine(frame.left + radius / 2, y, frame.right - radius / 2, y, line)
        }

        private companion object {
            const val SWEEP_MS = 1_800L
        }
    }
