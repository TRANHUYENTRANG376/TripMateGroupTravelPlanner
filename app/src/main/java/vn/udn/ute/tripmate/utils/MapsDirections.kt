package vn.udn.ute.tripmate.utils

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.util.Locale

/**
 * Chỉ đường bằng Google Maps không qua API trả phí (Maps URLs):
 * https://www.google.com/maps/dir/?api=1&origin=..&destination=..&waypoints=a|b&travelmode=..
 * Maps URLs nhận tối đa 9 điểm dừng giữa đường, nên lộ trình dài được chia thành nhiều đoạn nối tiếp
 * (điểm cuối đoạn trước là điểm đầu đoạn sau).
 */
object MapsDirections {
    const val MAX_WAYPOINTS = 9
    const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"
    private const val DIR_BASE = "https://www.google.com/maps/dir/?api=1"

    data class Point(
        val lat: Double,
        val lng: Double,
    ) {
        fun isValid(): Boolean = lat in -90.0..90.0 && lng in -180.0..180.0 && !(lat == 0.0 && lng == 0.0)

        fun asParam(): String = String.format(Locale.US, "%.6f,%.6f", lat, lng)
    }

    enum class Mode(
        val param: String,
        val navigationParam: String,
    ) {
        DRIVING("driving", "d"),
        TWO_WHEELER("two-wheeler", "l"),
        WALKING("walking", "w"),
    }

    /**
     * Chia lộ trình thành các đoạn, mỗi đoạn tối đa MAX_WAYPOINTS + 2 điểm. origin null: đoạn đầu không có origin
     * (Google Maps tự dùng vị trí hiện tại) và điểm đầu tiên của lộ trình là điểm dừng.
     */
    fun segments(
        origin: Point?,
        stops: List<Point>,
    ): List<List<Point?>> {
        val valid = stops.filter { it.isValid() }
        if (valid.isEmpty()) return emptyList()
        val all: List<Point?> = listOf(origin) + valid
        val size = MAX_WAYPOINTS + 2
        val result = mutableListOf<List<Point?>>()
        var start = 0
        while (start < all.size - 1) {
            val end = minOf(start + size - 1, all.size - 1)
            result += all.subList(start, end + 1)
            start = end
        }
        return result
    }

    /** URL Maps cho một đoạn: phần tử đầu là origin (có thể null), cuối là destination, giữa là waypoints. */
    fun dirUrl(
        segment: List<Point?>,
        mode: Mode = Mode.DRIVING,
    ): String {
        require(segment.size >= 2) { "Một đoạn cần ít nhất điểm đầu và điểm cuối" }
        val origin = segment.first()
        val destination = requireNotNull(segment.last())
        val waypoints = segment.subList(1, segment.size - 1).filterNotNull()
        return buildString {
            append(DIR_BASE)
            if (origin != null) append("&origin=").append(origin.asParam())
            append("&destination=").append(destination.asParam())
            if (waypoints.isNotEmpty()) {
                append("&waypoints=").append(waypoints.joinToString("%7C") { it.asParam() })
            }
            append("&travelmode=").append(mode.param)
        }
    }

    /** Toàn bộ lộ trình thành danh sách URL theo thứ tự đoạn. */
    fun routeUrls(
        origin: Point?,
        stops: List<Point>,
        mode: Mode = Mode.DRIVING,
    ): List<String> = segments(origin, stops).map { dirUrl(it, mode) }

    /** Dẫn đường tới một điểm: ưu tiên google.navigation trong app Maps, không có app thì mở URL trên trình duyệt. */
    fun navigateTo(
        context: Context,
        target: Point,
        mode: Mode = Mode.DRIVING,
    ): Boolean {
        val navigation =
            Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${target.asParam()}&mode=${mode.navigationParam}"))
                .setPackage(GOOGLE_MAPS_PACKAGE)
        return open(context, navigation) || openUrl(context, dirUrl(listOf(null, target), mode))
    }

    /** Mở URL Maps: trong app Maps nếu có, không thì trình duyệt. */
    fun openUrl(
        context: Context,
        url: String,
    ): Boolean {
        val uri = Uri.parse(url)
        return open(context, Intent(Intent.ACTION_VIEW, uri).setPackage(GOOGLE_MAPS_PACKAGE)) ||
            open(context, Intent(Intent.ACTION_VIEW, uri))
    }

    private fun open(
        context: Context,
        intent: Intent,
    ): Boolean =
        try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
}
