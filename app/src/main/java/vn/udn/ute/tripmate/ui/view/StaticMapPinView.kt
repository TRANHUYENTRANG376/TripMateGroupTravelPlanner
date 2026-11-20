package vn.udn.ute.tripmate.ui.view

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class StaticMapPinView
@JvmOverloads
constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {
    data class MapPin(
        val id: Long,
        val orderIndex: Int,
        val label: String,
        val lat: Double,
        val lng: Double,
        val isSelected: Boolean = false
    )


    var onPinClick: ((MapPin) -> Unit)? = null

    private class PinItem(
        val pin: MapPin,
        val numberText: String,
        val shortLabel: String
    ) {
        var rawX = 0f
        var rawY = 0f
        var x = 0f
        var y = 0f
        var labelX = 0f
    }

    private var items: Array<PinItem> = emptyArray()
    private var selectedIndex = -1
    private var downIndex = -1

    private val density = resources.displayMetrics.density
    private val pinRadius = 14f * density
    private val selectedPinRadius = 18f * density
    private val haloExtra = 5f * density
    private val labelGap = 4f * density
    private val edgeMargin = 6f * density
    private val minHitRadius = 24f * density
    private val maxLabelChars = 14

    private val routePath = Path()

    private val casingPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f * density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

    private val routePaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f * density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            pathEffect = DashPathEffect(floatArrayOf(10f * density, 6f * density), 0f)
        }

    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val borderPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = COLOR_PIN_BORDER
        }

    private val numberPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
            textSize = sp(13f)
        }

    private val labelPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            textAlign = Paint.Align.CENTER
            textSize = sp(11f)
        }

    private val labelHaloPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f * density
            strokeJoin = Paint.Join.ROUND
            textAlign = Paint.Align.CENTER
            textSize = sp(11f)
        }

    private var numberBaselineOffset = 0f
    private var labelAscent = 0f
    private var labelHeight = 0f

    private var primaryColor = COLOR_PRIMARY_LIGHT
    private var primaryPressedColor = COLOR_PRIMARY_PRESSED_LIGHT
    private var appliedNight: Boolean? = null

    init {
        val numberFm = numberPaint.fontMetrics
        numberBaselineOffset = -(numberFm.ascent + numberFm.descent) / 2f
        val labelFm = labelPaint.fontMetrics
        labelAscent = labelFm.ascent
        labelHeight = labelFm.descent - labelFm.ascent
        applyThemeIfNeeded()
    }




    fun setPins(pins: List<MapPin>) {
        val valid =
            pins
                .filter { it.lat.isFinite() && it.lng.isFinite() }
                .sortedWith(compareBy<MapPin> { it.orderIndex }.thenBy { it.id })

        items =
            Array(valid.size) { index ->
                val pin = valid[index]
                PinItem(pin, pin.orderIndex.toString(), shorten(pin.label))
            }
        selectedIndex = valid.indexOfLast { it.isSelected }
        downIndex = -1
        layoutPins()
        invalidate()
    }


    fun setSelectedPin(id: Long?) {
        selectedIndex = if (id == null) -1 else items.indexOfFirst { it.pin.id == id }
        invalidate()
    }



    override fun onSizeChanged(
        w: Int,
        h: Int,
        oldw: Int,
        oldh: Int
    ) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutPins()
    }


    private fun layoutPins() {
        if (items.isEmpty() || width <= 0 || height <= 0) return

        val inset = selectedPinRadius + haloExtra + edgeMargin
        var left = paddingLeft + inset
        var right = width - paddingRight - inset
        var top = paddingTop + inset
        var bottom = height - paddingBottom - inset - labelGap - labelHeight
        if (right < left) {
            left = (paddingLeft + width - paddingRight) / 2f
            right = left
        }
        if (bottom < top) {
            top = (paddingTop + height - paddingBottom) / 2f
            bottom = top
        }
        val availW = right - left
        val availH = bottom - top

        var minLat = Double.MAX_VALUE
        var maxLat = -Double.MAX_VALUE
        var minLng = Double.MAX_VALUE
        var maxLng = -Double.MAX_VALUE
        for (item in items) {
            minLat = min(minLat, item.pin.lat)
            maxLat = max(maxLat, item.pin.lat)
            minLng = min(minLng, item.pin.lng)
            maxLng = max(maxLng, item.pin.lng)
        }

        val cosLat = cos(Math.toRadians((minLat + maxLat) / 2.0)).coerceAtLeast(MIN_COS_LAT)
        val rangeX = (maxLng - minLng) * cosLat
        val rangeY = maxLat - minLat


        var scale = Double.MAX_VALUE
        if (rangeX > MIN_RANGE) scale = min(scale, availW / rangeX)
        if (rangeY > MIN_RANGE) scale = min(scale, availH / rangeY)
        if (scale == Double.MAX_VALUE) scale = 0.0

        val centerX = (left + right) / 2.0
        val centerY = (top + bottom) / 2.0
        for (item in items) {
            val dx = (item.pin.lng - minLng) * cosLat - rangeX / 2.0
            val dy = (maxLat - item.pin.lat) - rangeY / 2.0 // vĩ độ lớn hơn nằm phía trên
            item.rawX = (centerX + dx * scale).toFloat()
            item.rawY = (centerY + dy * scale).toFloat()
        }


        for (i in items.indices) {
            val item = items[i]
            var duplicates = 0
            for (j in 0 until i) {
                if (abs(items[j].rawX - item.rawX) < 1f && abs(items[j].rawY - item.rawY) < 1f) duplicates++
            }
            if (duplicates == 0) {
                item.x = item.rawX
                item.y = item.rawY
            } else {
                val angle = duplicates * GOLDEN_ANGLE
                val distance = pinRadius * 0.9f * sqrt(duplicates.toFloat())
                item.x = (item.rawX + cos(angle) * distance).coerceIn(left, right)
                item.y = (item.rawY + sin(angle) * distance).coerceIn(top, bottom)
            }
        }


        for (item in items) {
            val halfWidth = labelPaint.measureText(item.shortLabel) / 2f + edgeMargin / 2f
            item.labelX =
                if (width >= 2f * halfWidth) item.x.coerceIn(halfWidth, width - halfWidth) else width / 2f
        }
    }

    private fun shorten(label: String): String {
        val trimmed = label.trim()
        return if (trimmed.length <= maxLabelChars) trimmed else trimmed.substring(0, maxLabelChars - 1).trimEnd() + "…"
    }



    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (items.isEmpty()) return
        applyThemeIfNeeded()

        if (items.size > 1) {
            routePath.reset()
            routePath.moveTo(items[0].x, items[0].y)
            for (i in 1 until items.size) routePath.lineTo(items[i].x, items[i].y)
            canvas.drawPath(routePath, casingPaint)
            canvas.drawPath(routePath, routePaint)
        }

        // Pin thường trước, pin đang chọn vẽ sau cùng để nổi lên trên.
        for (i in items.indices) {
            if (i != selectedIndex) drawPin(canvas, items[i], false)
        }
        if (selectedIndex in items.indices) drawPin(canvas, items[selectedIndex], true)
    }

    private fun drawPin(
        canvas: Canvas,
        item: PinItem,
        selected: Boolean
    ) {
        val radius = if (selected) selectedPinRadius else pinRadius
        if (selected) {
            canvas.drawCircle(item.x, item.y, radius + haloExtra, haloPaint)
        }
        fillPaint.color = if (selected) primaryPressedColor else primaryColor
        canvas.drawCircle(item.x, item.y, radius, fillPaint)

        val borderWidth = if (selected) 3f * density else 2f * density
        borderPaint.strokeWidth = borderWidth
        canvas.drawCircle(item.x, item.y, radius - borderWidth / 2f, borderPaint)

        canvas.drawText(item.numberText, item.x, item.y + numberBaselineOffset, numberPaint)

        if (item.shortLabel.isNotEmpty()) {
            val baseline = item.y + radius + labelGap - labelAscent
            canvas.drawText(item.shortLabel, item.labelX, baseline, labelHaloPaint)
            canvas.drawText(item.shortLabel, item.labelX, baseline, labelPaint)
        }
    }



    private fun applyThemeIfNeeded() {
        val night =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
        if (appliedNight == night) return
        appliedNight = night

        primaryColor = if (night) COLOR_PRIMARY_DARK else COLOR_PRIMARY_LIGHT
        primaryPressedColor = if (night) COLOR_PRIMARY_PRESSED_DARK else COLOR_PRIMARY_PRESSED_LIGHT

        casingPaint.color = if (night) COLOR_SURFACE_DARK else COLOR_SURFACE_LIGHT
        casingPaint.alpha = CASING_ALPHA
        routePaint.color = primaryColor
        haloPaint.color = primaryColor
        haloPaint.alpha = HALO_ALPHA
        numberPaint.color = if (night) COLOR_BG_SCREEN_DARK else COLOR_SURFACE_LIGHT
        labelPaint.color = if (night) COLOR_TEXT_PRIMARY_DARK else COLOR_TEXT_PRIMARY_LIGHT
        labelHaloPaint.color = if (night) COLOR_SURFACE_DARK else COLOR_SURFACE_LIGHT
    }



    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downIndex = findNearestPin(event.x, event.y)
                return downIndex >= 0
            }
            MotionEvent.ACTION_UP -> {
                val handled = downIndex >= 0
                if (handled && findNearestPin(event.x, event.y) == downIndex) {
                    selectedIndex = downIndex
                    invalidate()
                    performClick()
                    onPinClick?.invoke(items[downIndex].pin.copy(isSelected = true))
                }
                downIndex = -1
                return handled
            }
            MotionEvent.ACTION_CANCEL -> {
                val handled = downIndex >= 0
                downIndex = -1
                return handled
            }
            else -> return downIndex >= 0
        }
    }

    override fun performClick(): Boolean = super.performClick()


    private fun findNearestPin(
        touchX: Float,
        touchY: Float
    ): Int {
        val hitRadius = max(selectedPinRadius, minHitRadius)
        var bestIndex = -1
        var bestDistSq = hitRadius * hitRadius
        for (i in items.indices) {
            val dx = items[i].x - touchX
            val dy = items[i].y - touchY
            val distSq = dx * dx + dy * dy
            if (distSq <= bestDistSq) {
                bestDistSq = distSq
                bestIndex = i
            }
        }
        return bestIndex
    }

    private fun sp(value: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

    private companion object {
        const val MIN_RANGE = 1e-9
        const val MIN_COS_LAT = 0.01
        const val GOLDEN_ANGLE = 2.3999632f
        const val CASING_ALPHA = 210
        const val HALO_ALPHA = 60


        const val COLOR_PRIMARY_LIGHT = 0xFF0F7A63.toInt()
        const val COLOR_PRIMARY_PRESSED_LIGHT = 0xFF0D6C57.toInt()
        const val COLOR_PRIMARY_DARK = 0xFF2DD4A8.toInt()
        const val COLOR_PRIMARY_PRESSED_DARK = 0xFF14B88E.toInt()
        const val COLOR_SURFACE_LIGHT = 0xFFFFFFFF.toInt()
        const val COLOR_SURFACE_DARK = 0xFF1A222C.toInt()
        const val COLOR_BG_SCREEN_DARK = 0xFF0F1419.toInt()
        const val COLOR_TEXT_PRIMARY_LIGHT = 0xFF0F172A.toInt()
        const val COLOR_TEXT_PRIMARY_DARK = 0xFFF8FAFC.toInt()
        const val COLOR_PIN_BORDER = 0xFFFFFFFF.toInt()
    }
}
