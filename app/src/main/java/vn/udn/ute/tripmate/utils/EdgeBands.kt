package vn.udn.ute.tripmate.utils

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup

/**
 * Giao diện tràn viền (Figma: header xanh/ảnh nằm dưới thanh trạng thái). MainActivity chừa chỗ cho thanh hệ thống
 * bằng padding, nên hai dải trên/dưới do Drawable này tô: dải trên cùng màu với mép trên màn đang xem,
 * dải dưới cùng màu mép dưới (hoặc màu BottomNav), phần còn lại là màu nền màn hình.
 */
class EdgeBandsDrawable(
    private var middleColor: Int,
) : Drawable() {
    private val paint = Paint()
    private var topColor = middleColor
    private var bottomColor = middleColor
    private var topHeight = 0
    private var bottomHeight = 0

    fun update(
        middle: Int = middleColor,
        top: Int = topColor,
        bottom: Int = bottomColor,
        topInset: Int = topHeight,
        bottomInset: Int = bottomHeight,
    ) {
        middleColor = middle
        topColor = top
        bottomColor = bottom
        topHeight = topInset
        bottomHeight = bottomInset
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        paint.color = middleColor
        canvas.drawRect(b, paint)
        if (topHeight > 0) {
            paint.color = topColor
            canvas.drawRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), (b.top + topHeight).toFloat(), paint)
        }
        if (bottomHeight > 0) {
            paint.color = bottomColor
            canvas.drawRect(b.left.toFloat(), (b.bottom - bottomHeight).toFloat(), b.right.toFloat(), b.bottom.toFloat(), paint)
        }
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Drawable.getOpacity", ReplaceWith("PixelFormat.OPAQUE"))
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}

/** Màu nền đặc đang hiển thị ở mép trên (top = true) hoặc mép dưới của view; null nếu không xác định được. */
fun View.edgeColor(top: Boolean): Int? {
    var view: View = this
    var x = width / 2f
    var y = if (top) 1f else height - 2f
    var best: Int? = null
    while (true) {
        solidColorOf(view.background, top)?.let { best = it }
        val group = view as? ViewGroup ?: break
        var next: View? = null
        for (i in group.childCount - 1 downTo 0) {
            val c = group.getChildAt(i)
            if (c.visibility != View.VISIBLE || c.alpha < 0.99f) continue
            val cx = x + group.scrollX - c.left
            val cy = y + group.scrollY - c.top
            if (cx >= 0 && cy >= 0 && cx < c.width && cy < c.height) {
                next = c
                x = cx
                y = cy
                break
            }
        }
        view = next ?: break
    }
    return best
}

private fun solidColorOf(
    drawable: Drawable?,
    top: Boolean,
): Int? {
    val color =
        when (drawable) {
            is ColorDrawable -> drawable.color
            is GradientDrawable -> {
                val colors = drawable.colors
                when {
                    colors != null && colors.isNotEmpty() -> if (top) colors.first() else colors.last()
                    else -> drawable.color?.defaultColor
                }
            }
            else -> null
        }
    return color?.takeIf { Color.alpha(it) == 255 }
}
