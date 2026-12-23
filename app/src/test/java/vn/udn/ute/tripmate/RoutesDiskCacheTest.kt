package vn.udn.ute.tripmate

import com.google.android.gms.maps.model.LatLng
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import vn.udn.ute.tripmate.data.repository.RoutesDiskCache
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** K2: đệm Routes trên đĩa, TTL 24 giờ. Codec giả vì org.json trên JVM chỉ là stub. */
class RoutesDiskCacheTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val codec =
        object : RoutesDiskCache.Codec {
            override fun encode(entry: RoutesDiskCache.Entry) =
                "${entry.distanceKm};${entry.durationMin};${entry.savedAtMillis};" +
                    entry.polyline.joinToString(",") { "${it.latitude} ${it.longitude}" }

            override fun decode(text: String): RoutesDiskCache.Entry {
                val (km, min, saved, points) = text.split(";")
                return RoutesDiskCache.Entry(
                    points.split(",").map { p -> p.split(" ").let { LatLng(it[0].toDouble(), it[1].toDouble()) } },
                    km.toDouble(),
                    min.toInt(),
                    saved.toLong(),
                )
            }
        }

    private val start = 1_800_000_000_000L

    private fun cache(
        now: Long,
        dir: File = folder.root,
    ) = RoutesDiskCache(dir, Clock.fixed(Instant.ofEpochMilli(now), ZoneOffset.UTC), codec)

    private val entry = RoutesDiskCache.Entry(listOf(LatLng(16.0, 108.2), LatLng(16.1, 108.3)), 18.5, 45, start)

    @Test
    fun docLaiDuocTrong24Gio_hetHanThiXoa() {
        cache(start).put("k", entry)
        assertEquals(entry, cache(start + RoutesDiskCache.TTL_MS - 1).get("k"))
        assertNull(cache(start + RoutesDiskCache.TTL_MS).get("k"))
        assertFalse(File(folder.root, "k.json").exists())
    }

    @Test
    fun tepHongHoacChuaCoThiTraNull() {
        assertNull(cache(start).get("chua-co"))
        File(folder.root, "hong.json").writeText("không phải dữ liệu")
        assertNull(cache(start).get("hong"))
        assertFalse(File(folder.root, "hong.json").exists())
    }

    @Test
    fun khongGhiDuocThiBoQua() {
        val notADirectory = folder.newFile("chan")
        cache(start, notADirectory).put("k", entry)
        assertNull(cache(start, notADirectory).get("k"))
    }
}
