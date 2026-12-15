package vn.udn.ute.tripmate.data.remote

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.PolyUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class RouteResult(
    val polyline: List<LatLng>,
    val distanceMeters: Int,
    val durationSeconds: Int,
)

/** Lỗi Routes API có mã HTTP; nơi gọi rơi về đường thẳng và ghi non-fatal. */
class RoutesApiException(
    val httpCode: Int,
    message: String,
) : IOException(message)

/**
 * Routes API computeRoutes (K-03, K-10). Luôn gửi FieldMask. Khóa giới hạn theo ứng dụng Android thì Google kiểm tra
 * header X-Android-Package và X-Android-Cert (SHA-1 chữ ký, lấy từ chính ứng dụng, không hardcode); thiếu thì 403.
 * Khóa Maps lấy từ MAPS_API_KEY (Secrets Gradle Plugin), không nằm trong mã nguồn.
 */
class RoutesApi(
    private val apiKey: String,
    private val client: OkHttpClient = defaultClient(),
    private val androidPackage: String? = null,
    private val androidCertSha1: String? = null,
) {
    /** Tối đa 25 điểm trung gian theo hạn mức của Routes API. Ném IOException khi lỗi: nơi gọi sẽ rơi về đường thẳng. */
    suspend fun compute(points: List<LatLng>): RouteResult =
        withContext(Dispatchers.IO) {
            require(points.size in 2..MAX_POINTS) { "Cần 2 đến $MAX_POINTS điểm (gồm điểm đầu và cuối)" }
            if (apiKey.isBlank()) throw RoutesApiException(0, "Chưa cấu hình MAPS_API_KEY")

            fun wp(p: LatLng) =
                JSONObject().put(
                    "location",
                    JSONObject().put("latLng", JSONObject().put("latitude", p.latitude).put("longitude", p.longitude)),
                )
            val body =
                JSONObject()
                    .put("origin", wp(points.first()))
                    .put("destination", wp(points.last()))
                    .put("intermediates", JSONArray().apply { points.drop(1).dropLast(1).forEach { put(wp(it)) } })
                    .put("travelMode", "DRIVE")
                    .put("languageCode", "vi-VN")
                    .toString()
            val request =
                Request
                    .Builder()
                    .url("https://routes.googleapis.com/directions/v2:computeRoutes")
                    .header("X-Goog-Api-Key", apiKey)
                    // FieldMask bắt buộc: không có thì API trả lỗi và tính phí theo SKU cao nhất.
                    .header("X-Goog-FieldMask", "routes.duration,routes.distanceMeters,routes.polyline.encodedPolyline")
                    .apply {
                        androidPackage?.let { header("X-Android-Package", it) }
                        androidCertSha1?.let { header("X-Android-Cert", it) }
                    }.post(body.toRequestBody("application/json".toMediaType()))
                    .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw RoutesApiException(resp.code, describe(resp.code))
                // OkHttp 5: Response.body không null (báo cáo viết body!!, bỏ !! theo quy tắc dự án).
                parse(resp.body.string())
            }
        }

    companion object {
        /** Điểm đầu + 25 điểm trung gian + điểm cuối. */
        const val MAX_POINTS = 27

        fun defaultClient(): OkHttpClient =
            OkHttpClient
                .Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()

        /** Thông báo theo mã lỗi (không chứa khóa). */
        internal fun describe(code: Int): String =
            when (code) {
                400 -> "Routes API 400: yêu cầu không hợp lệ"
                401, 403 -> "Routes API $code: khóa không hợp lệ hoặc bị giới hạn (kiểm tra package và SHA-1)"
                404 -> "Routes API 404: không tìm thấy dịch vụ"
                429 -> "Routes API 429: vượt hạn mức, thử lại sau"
                in 500..599 -> "Routes API $code: lỗi máy chủ"
                else -> "Routes API $code"
            }

        /** Hàm thuần: đọc JSON computeRoutes; không có tuyến hoặc thiếu trường thì ném IOException. */
        internal fun parse(json: String): RouteResult =
            try {
                val routes = JSONObject(json).optJSONArray("routes")
                if (routes == null || routes.length() == 0) throw RoutesApiException(200, "Không tìm thấy lộ trình")
                val route = routes.getJSONObject(0)
                RouteResult(
                    polyline = PolyUtil.decode(route.getJSONObject("polyline").getString("encodedPolyline")),
                    distanceMeters = route.optInt("distanceMeters"),
                    durationSeconds =
                        route
                            .optString("duration", "0s")
                            .removeSuffix("s")
                            .toDoubleOrNull()
                            ?.toInt() ?: 0,
                )
            } catch (e: JSONException) {
                throw IOException("Phản hồi Routes API không đọc được", e)
            }

        /**
         * SHA-1 chữ ký của chính ứng dụng (chữ hoa, không dấu hai chấm) cho header X-Android-Cert.
         * Không đọc được thì trả null và không gửi header.
         */
        fun signingCertSha1(context: Context): String? =
            runCatching {
                val pm = context.packageManager
                val signatures =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                        info.signingInfo?.apkContentsSigners
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
                    }
                val cert = signatures?.firstOrNull()?.toByteArray() ?: return@runCatching null
                MessageDigest.getInstance("SHA-1").digest(cert).joinToString("") { "%02X".format(it) }
            }.getOrNull()
    }
}
