
package vn.udn.ute.tripmate.ui.expense

data class ExpenseBudgetSummary(
    val totalBudget: Long,
    val totalSpent: Long,
    val remaining: Long,
    val usedPercent: Int,
    val isOverBudget: Boolean,
)

object ExpenseBudgetCalculator {
    fun calculate(
        totalBudget: Long,
        totalSpent: Long,
    ): ExpenseBudgetSummary {
        require(totalBudget >= 0L)
        require(totalSpent >= 0L)

        val remaining = totalBudget - totalSpent

        val usedPercent =
            if (totalBudget == 0L) {
                0
            } else {
                ((totalSpent.toDouble() / totalBudget) * 100)
                    .coerceIn(0.0, 100.0)
                    .toInt()
            }

        return ExpenseBudgetSummary(
            totalBudget = totalBudget,
            totalSpent = totalSpent,
            remaining = remaining,
            usedPercent = usedPercent,
            isOverBudget = totalSpent > totalBudget,
        )
    }
}
