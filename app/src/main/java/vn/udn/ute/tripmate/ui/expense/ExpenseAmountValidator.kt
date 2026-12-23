package vn.udn.ute.tripmate.ui.expense

object ExpenseAmountValidator {
    data class ValidationResult(
        val isValid: Boolean,
        val amount: Long? = null,
    )

    fun validateAmount(input: String): ValidationResult {
        val normalized = input.trim()
        if (normalized.isEmpty() || !normalized.all(Char::isDigit)) {
            return ValidationResult(false)
        }
        val amount = normalized.toLongOrNull()
        return if (amount != null && amount > 0L) {
            ValidationResult(true, amount)
        } else {
            ValidationResult(false)
        }
    }
}
