package vn.udn.ute.tripmate.data.remote.api

import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * OkHttp dùng chung (DAC_TA_V7 Mục 12.5): chờ kết nối 10 giây, đọc 15 giây;
 * thử lại một lần với GET; lùi dần (backoff) khi gặp 429 hoặc 5xx.
 */
object HttpClients {
    private const val CONNECT_TIMEOUT_S = 10L
    private const val READ_TIMEOUT_S = 15L

    fun create(): OkHttpClient =
        OkHttpClient
            .Builder()
            .connectTimeout(CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_S, TimeUnit.SECONDS)
            .addInterceptor(RetryOnceForGetInterceptor())
            .build()
}

/** Chỉ GET (an toàn để gửi lại); POST như Routes API không thử lại để tránh tính phí hai lần. */
internal class RetryOnceForGetInterceptor(
    private val backoffMillis: Long = DEFAULT_BACKOFF_MS,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.method != "GET") return chain.proceed(request)

        val first =
            try {
                chain.proceed(request)
            } catch (e: IOException) {
                return chain.proceed(request) // lỗi mạng tạm thời: thử lại đúng một lần
            }
        if (first.code != 429 && first.code !in 500..599) return first

        val waitMillis = first.header("Retry-After")?.toLongOrNull()?.times(1_000L) ?: backoffMillis
        first.close()
        Thread.sleep(waitMillis.coerceAtMost(MAX_BACKOFF_MS))
        return chain.proceed(request)
    }

    private companion object {
        const val DEFAULT_BACKOFF_MS = 1_000L
        const val MAX_BACKOFF_MS = 5_000L
    }
}
