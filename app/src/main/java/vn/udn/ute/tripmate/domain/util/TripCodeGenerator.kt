package vn.udn.ute.tripmate.domain.util

import java.security.SecureRandom

object TripCodeGenerator {
    private val random = SecureRandom()
    private val kyTu = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"

    fun taoMaChuyenDi(): String {
        val phanMa =
            (1..4)
                .map { kyTu[random.nextInt(kyTu.length)] }
                .joinToString("")

        return "TRIP-$phanMa"
    }
}
