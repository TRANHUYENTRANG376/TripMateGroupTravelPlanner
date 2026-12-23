package vn.udn.ute.tripmate.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Trạng thái mạng cho banner "Đang ngoại tuyến" (DAC_TA_V7 Mục 12.2). NetworkCallback đăng ký khi có người thu thập
 * (MainActivity thu thập trong repeatOnLifecycle(STARTED)) và gỡ ở awaitClose.
 * Chỉ coi là có mạng khi mạng mặc định có INTERNET và đã được hệ thống xác minh (VALIDATED).
 */
fun Context.networkOnlineFlow(): Flow<Boolean> =
    callbackFlow {
        val manager = applicationContext.getSystemService(ConnectivityManager::class.java)
        if (manager == null) {
            trySend(true)
            awaitClose { }
            return@callbackFlow
        }

        fun NetworkCapabilities?.isOnline() =
            this != null &&
                hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)

        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(
                    network: Network,
                    capabilities: NetworkCapabilities,
                ) {
                    trySend(capabilities.isOnline())
                }

                override fun onLost(network: Network) {
                    trySend(false)
                }
            }
        // Giá trị ban đầu: registerDefaultNetworkCallback không gọi lại khi đang không có mạng nào.
        trySend(manager.getNetworkCapabilities(manager.activeNetwork).isOnline())
        manager.registerDefaultNetworkCallback(callback)
        awaitClose { manager.unregisterNetworkCallback(callback) }
    }.distinctUntilChanged()
