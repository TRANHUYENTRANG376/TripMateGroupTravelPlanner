package vn.udn.ute.tripmate.data.remote.sql

/**
 * JSON của server sql-server (bản sao SQL của Firestore). Mọi tham số đều có mặc định để Gson dựng được
 * đối tượng khi server thiếu trường. Giữ nguyên tên trường: xem keepRules/rules.keep.
 */
data class SqlHealth(
    val ok: Boolean = false,
)

data class SqlStats(
    val trips: Int = 0,
    val favorites: Int = 0,
    val reviews: Int = 0,
)

data class SqlExpenseSummary(
    val totalBudget: Long = 0L,
    val totalSpent: Long = 0L,
    val expenseCount: Int = 0,
    val categories: List<SqlCategoryTotal> = emptyList(),
    val balances: List<SqlBalance> = emptyList(),
)

data class SqlCategoryTotal(
    val category: String = "",
    val total: Long = 0L,
    val count: Int = 0,
)

/** balance > 0: được nợ; balance < 0: đang nợ. */
data class SqlBalance(
    val name: String = "",
    val paid: Long = 0L,
    val share: Long = 0L,
    val balance: Long = 0L,
)

data class SqlReport(
    val trip: SqlReportTrip = SqlReportTrip(),
    val members: List<SqlReportMember> = emptyList(),
    val activities: List<SqlReportActivity> = emptyList(),
    val expenses: List<SqlReportExpense> = emptyList(),
)

data class SqlReportTrip(
    val code: String = "",
    val title: String = "",
    val destination: String = "",
    val startDate: Long = 0L,
    val endDate: Long = 0L,
    val totalBudget: Long = 0L,
    val totalSpent: Long = 0L,
    val memberCount: Int = 0,
    val status: String = "",
)

data class SqlReportMember(
    val name: String = "",
    val role: String = "",
    val active: Boolean = false,
    val paid: Long = 0L,
    val share: Long = 0L,
    val balance: Long = 0L,
)

data class SqlReportActivity(
    val day: Int = 0,
    val order: Int = 0,
    val startMin: Int = 0,
    val endMin: Int = 0,
    val title: String = "",
    val location: String = "",
    val cost: Long = 0L,
    val status: String = "",
)

data class SqlReportExpense(
    val date: Long = 0L,
    val title: String = "",
    val payer: String = "",
    val category: String = "",
    val amount: Long = 0L,
)
