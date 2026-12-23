package vn.udn.ute.tripmate.data.remote.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import org.json.JSONObject
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Query
import vn.udn.ute.tripmate.utils.Constants
import java.io.File
import java.time.Clock
import java.util.concurrent.ConcurrentHashMap

/** Thời tiết hiện tại của điểm đến. weatherCode là mã WMO của Open-Meteo; UI tự đổi sang chữ. */
data class WeatherNow(
    val temperatureC: Double,
    val weatherCode: Int,
    val fetchedAtMillis: Long,
    /** true khi mất mạng và đang hiện số liệu đệm (UI hiện kèm giờ cập nhật). */
    val isStale: Boolean,
)

/** Open-Meteo forecast API (không cần khóa). Retrofit trả ResponseBody, tự đọc JSON bằng org.json. */
internal interface OpenMeteoService {
    @GET("v1/forecast")
    suspend fun forecast(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("current") current: String = "temperature_2m,weather_code",
        @Query("timezone") timezone: String = Constants.TIME_ZONE_ID,
    ): ResponseBody
}

/**
 * Thời tiết theo tọa độ điểm đến (DAC_TA_V7 Mục 1.1, 12.5): đệm 30 phút theo điểm đến ở bộ nhớ và
 * đĩa (cacheDir/weather); mất mạng thì trả số liệu đệm với isStale = true; không có đệm thì ném lỗi
 * để màn hình hiện UiState.Error có nút Thử lại.
 */
class WeatherApi internal constructor(
    private val service: OpenMeteoService,
    private val cacheDir: File,
    private val clock: Clock,
) {
    constructor(client: OkHttpClient, cacheDir: File, clock: Clock) : this(
        Retrofit
            .Builder()
            .baseUrl(BASE_URL)
            .client(client)
            .build()
            .create(OpenMeteoService::class.java),
        File(cacheDir, CACHE_DIR_NAME),
        clock,
    )

    private val memory = ConcurrentHashMap<String, WeatherNow>()

    suspend fun current(
        destinationKey: String,
        latitude: Double,
        longitude: Double,
    ): WeatherNow {
        val key = destinationKey.ifBlank { "$latitude,$longitude" }
        val now = clock.millis()
        val cached = memory[key] ?: readDisk(key)?.also { memory[key] = it }
        if (cached != null && now - cached.fetchedAtMillis < CACHE_TTL_MS) return cached.copy(isStale = false)

        return try {
            val json =
                withContext(Dispatchers.IO) {
                    service.forecast(latitude, longitude).use { JSONObject(it.string()) }
                }
            val current = json.getJSONObject("current")
            val fresh =
                WeatherNow(
                    temperatureC = current.getDouble("temperature_2m"),
                    weatherCode = current.getInt("weather_code"),
                    fetchedAtMillis = now,
                    isStale = false,
                )
            memory[key] = fresh
            writeDisk(key, fresh)
            fresh
        } catch (e: Exception) {
            cached?.copy(isStale = true) ?: throw e
        }
    }

    private suspend fun readDisk(key: String): WeatherNow? =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = cacheFile(key)
                if (!file.exists()) return@runCatching null
                val o = JSONObject(file.readText())
                WeatherNow(o.getDouble("t"), o.getInt("c"), o.getLong("at"), isStale = false)
            }.getOrNull()
        }

    private suspend fun writeDisk(
        key: String,
        value: WeatherNow,
    ) = withContext(Dispatchers.IO) {
        runCatching {
            cacheDir.mkdirs()
            cacheFile(key).writeText(
                JSONObject()
                    .put("t", value.temperatureC)
                    .put("c", value.weatherCode)
                    .put("at", value.fetchedAtMillis)
                    .toString(),
            )
        }
    }

    private fun cacheFile(key: String) = File(cacheDir, "${key.hashCode().toUInt()}.json")

    private companion object {
        const val BASE_URL = "https://api.open-meteo.com/"
        const val CACHE_DIR_NAME = "weather"
        const val CACHE_TTL_MS = 30 * 60 * 1_000L
    }
}
