package vn.udn.ute.tripmate.model

/**
 * Danh mục chi tiêu là enum trong mã, không phải collection (DAC_TA_V7 Mục 5.1 ý 6, Mục 5.4).
 * expenses.categoryId lưu name của enum; giá trị lạ đọc về OTHER.
 */
enum class ExpenseCategory {
    LODGING, // Lưu trú
    FOOD, // Ăn uống
    TRANSPORT, // Di chuyển
    TICKET, // Vé tham quan
    SHOPPING, // Mua sắm
    OTHER, // Khác
    ;

    companion object {
        fun fromId(id: String?): ExpenseCategory = entries.firstOrNull { it.name == id } ?: OTHER
    }
}
