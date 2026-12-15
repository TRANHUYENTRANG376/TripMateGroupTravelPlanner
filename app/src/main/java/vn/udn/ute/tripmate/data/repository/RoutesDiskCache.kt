package vn.udn.ute.tripmate.data.repository

import com.google.android.gms.maps.model.LatLng
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Clock

/**
 * Đệm kết quả Routes API ra tệp trong cacheDir, TTL 24 giờ (K-10), để mở lại app không gọi lại API tính phí.
 * Tên tệp là khóa băm của tọa độ + phương tiện. Tệp hỏng, hết hạn hay không đọc được thì coi như chưa có.
 * Đọc/ghi đĩa: gọi ngoài luồng chính.
 */
class RoutesDiskCache(
    private val dir: File,
    private val clock: Clock,
    private val codec: Codec = OrgJsonCodec,
) {
    data class Entry(
        val polyline: List<LatLng>,
        val distanceKm: Double,
        val durationMin: Int,
        val savedAtMillis: Long,
    )

    /** Tách phần JSON để Unit Test JVM thay được (org.json trên JVM chỉ là stub của android.jar). */
    interface Codec {
        fun encode(entry: Entry): String

        fun decode(text: String): Entry
    }

    fun get(key: String): Entry? {
        val file = file(key)
        if (!file.isFile) return null
        val entry = runCatching { codec.decode(file.readText()) }.getOrNull()
        if (entry == null || !isFresh(entry.savedAtMillis)) {
            file.delete()
            return null
        }
        return entry
    }

    /** Ghi hỏng thì bỏ qua: đệm không được làm hỏng bản đồ. Tiện thể xóa tệp đã quá hạn. */
    fun put(
        key: String,
        entry: Entry,
    ) {
        runCatching {
            dir.mkdirs()
            dir.listFiles()?.filter { !isFresh(it.lastModified()) }?.forEach { it.delete() }
            file(key).writeText(codec.encode(entry))
        }
    }

    private fun isFresh(savedAtMillis: Long): Boolean = clock.millis() - savedAtMillis in 0 until TTL_MS

    private fun file(key: String) = File(dir, "$key.json")

    private object OrgJsonCodec : Codec {
        override fun encode(entry: Entry): String =
            JSONObject()
                .put("distanceKm", entry.distanceKm)
                .put("durationMin", entry.durationMin)
                .put("savedAt", entry.savedAtMillis)
                .put("points", JSONArray().apply { entry.polyline.forEach { put(it.latitude).put(it.longitude) } })
                .toString()

        override fun decode(text: String): Entry {
            val json = JSONObject(text)
            val points = json.getJSONArray("points")
            return Entry(
                polyline = (0 until points.length() step 2).map { LatLng(points.getDouble(it), points.getDouble(it + 1)) },
                distanceKm = json.getDouble("distanceKm"),
                durationMin = json.getInt("durationMin"),
                savedAtMillis = json.getLong("savedAt"),
            )
        }
    }

    companion object {
        const val TTL_MS = 24L * 60 * 60 * 1000
    }
}
