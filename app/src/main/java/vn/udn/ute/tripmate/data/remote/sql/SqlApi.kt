package vn.udn.ute.tripmate.data.remote.sql

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import java.util.concurrent.TimeUnit

/** REST của server sql-server. tripId là id tài liệu Firestore; server tự ánh xạ sang id SQL. */
interface SqlApi {
    @GET("health")
    suspend fun health(): SqlHealth

    @GET("api/me/stats")
    suspend fun myStats(): SqlStats

    @GET("api/trips/{tripId}/expense-summary")
    suspend fun expenseSummary(
        @Path("tripId") tripId: String,
    ): SqlExpenseSummary

    @GET("api/trips/{tripId}/report")
    suspend fun report(
        @Path("tripId") tripId: String,
    ): SqlReport

    companion object {
        private const val CONNECT_TIMEOUT_S = 3L
        private const val READ_TIMEOUT_S = 5L
        private const val FALLBACK_URL = "http://10.0.2.2:3000/"

        /**
         * Client riêng (timeout ngắn, không thử lại) vì server này là phần phụ, tắt cũng không sao.
         * Không theo chuyển hướng để ID token không đi sang địa chỉ khác.
         */
        fun create(
            baseUrl: String,
            token: () -> String?,
        ): SqlApi {
            val client =
                OkHttpClient
                    .Builder()
                    .connectTimeout(CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
                    .readTimeout(READ_TIMEOUT_S, TimeUnit.SECONDS)
                    .followRedirects(false)
                    .addInterceptor(FirebaseTokenInterceptor(token))
                    .build()
            val url = "${baseUrl.trim().trimEnd('/')}/".toHttpUrlOrNull() ?: FALLBACK_URL.toHttpUrlOrNull()!!
            return Retrofit
                .Builder()
                .baseUrl(url)
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(SqlApi::class.java)
        }
    }
}

/** Gắn "Authorization: Bearer <Firebase ID token>". Chạy trên luồng của OkHttp nên được phép chờ token. */
internal class FirebaseTokenInterceptor(
    private val token: () -> String?,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val value = token()
        val request =
            if (value.isNullOrBlank()) {
                chain.request()
            } else {
                chain
                    .request()
                    .newBuilder()
                    .header("Authorization", "Bearer $value")
                    .build()
            }
        return chain.proceed(request)
    }
}
