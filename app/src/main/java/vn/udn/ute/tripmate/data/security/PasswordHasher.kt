package vn.udn.ute.tripmate.data.security

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

object PasswordHasher {

    private const val ITERATIONS = 120000
    private const val KEY_LENGTH = 256
    private const val SALT_LENGTH = 16

    private val secureRandom = SecureRandom()

    fun taoSalt(): String {
        val salt = ByteArray(SALT_LENGTH)
        secureRandom.nextBytes(salt)

        return Base64.encodeToString(
            salt,
            Base64.NO_WRAP
        )
    }

    fun bamMatKhau(
        matKhau: String,
        saltBase64: String
    ): String {
        val salt = Base64.decode(
            saltBase64,
            Base64.NO_WRAP
        )

        val spec = PBEKeySpec(
            matKhau.toCharArray(),
            salt,
            ITERATIONS,
            KEY_LENGTH
        )

        return try {
            val factory = SecretKeyFactory.getInstance(
                "PBKDF2WithHmacSHA256"
            )

            val hash = factory.generateSecret(spec).encoded

            Base64.encodeToString(
                hash,
                Base64.NO_WRAP
            )
        } finally {
            spec.clearPassword()
        }
    }

    fun kiemTraMatKhau(
        matKhau: String,
        salt: String,
        hashGoc: String
    ): Boolean {
        val hashMoi = bamMatKhau(matKhau, salt)

        val hashMoiBytes = Base64.decode(
            hashMoi,
            Base64.NO_WRAP
        )

        val hashGocBytes = Base64.decode(
            hashGoc,
            Base64.NO_WRAP
        )

        return MessageDigest.isEqual(
            hashMoiBytes,
            hashGocBytes
        )
    }
}
