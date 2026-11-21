package vn.udn.ute.tripmate.ui.expense

import java.util.Locale

/** NAPAS VietQR account-transfer EMV TLV; bankBin must be the six-digit NAPAS BIN. */
object VietQrPayload {
    private fun tlv(tag: String, value: String): String {
        require(value.length <= 99) { "VietQR field too long" }
        return tag + value.length.toString().padStart(2, '0') + value
    }

    fun transfer(bankBin: String, accountNo: String, amount: Long): String {
        require(bankBin.matches(Regex("[0-9]{6}"))) { "Mã ngân hàng phải là BIN 6 số" }
        require(accountNo.matches(Regex("[0-9A-Za-z]{3,30}"))) { "Số tài khoản không hợp lệ" }
        require(amount > 0L) { "Số tiền chuyển phải lớn hơn 0" }
        val account = tlv("00", bankBin) + tlv("01", accountNo)
        val merchant = tlv("00", "A000000727") + tlv("01", account) + tlv("02", "QRIBFTTA")
        val body = tlv("00", "01") + tlv("01", "12") + tlv("38", merchant) +
            tlv("53", "704") + tlv("54", amount.toString()) + tlv("58", "VN") +
            tlv("62", tlv("08", "TRIPMATE")) + "6304"
        var crc = 0xFFFF
        body.toByteArray(Charsets.US_ASCII).forEach { byte ->
            crc = crc xor ((byte.toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if ((crc and 0x8000) != 0) ((crc shl 1) xor 0x1021) and 0xFFFF
                else (crc shl 1) and 0xFFFF
            }
        }
        return body + String.format(Locale.US, "%04X", crc)
    }
}
