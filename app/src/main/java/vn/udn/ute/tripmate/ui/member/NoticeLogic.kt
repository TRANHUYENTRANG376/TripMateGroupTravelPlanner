package vn.udn.ute.tripmate.ui.member

/** Loại sự kiện báo trong app (CHẾ ĐỘ SPARK S3). */
enum class NoticeKind { EXPENSE, POLL, JOIN_REQUEST }

/** key duy nhất cho một sự kiện; notify = false khi chỉ cần ghi nhớ (do chính mình tạo, không liên quan). */
data class NoticeItem(
    val key: String,
    val kind: NoticeKind,
    val notify: Boolean,
    val title: String = "",
    val amount: Long = 0,
    val atMillis: Long = 0,
)

/** message = null khi không có gì mới; seen là tập key cần lưu lại. */
data class NoticeResult(
    val message: String?,
    val seen: Set<String>,
)

object NoticeLogic {
    /**
     * seen = null là lần đầu theo dõi chuyến này trên máy: chỉ ghi mốc, không báo. Tập seen được cộng dồn
     * nên khoản chi xóa rồi hoàn tác không bị báo lại.
     */
    fun diff(
        seen: Set<String>?,
        items: List<NoticeItem>,
    ): NoticeResult {
        val all = seen.orEmpty() + items.map { it.key }
        if (seen == null) return NoticeResult(null, all)
        val fresh = items.filter { it.notify && it.key !in seen }.groupingBy { it.kind }.eachCount()
        val parts =
            listOfNotNull(
                fresh[NoticeKind.EXPENSE]?.let { "$it khoản chi mới" },
                fresh[NoticeKind.POLL]?.let { "$it bình chọn mới" },
                fresh[NoticeKind.JOIN_REQUEST]?.let { "$it yêu cầu tham gia" },
            )
        return NoticeResult(parts.takeIf { it.isNotEmpty() }?.joinToString(", "), all)
    }
}
