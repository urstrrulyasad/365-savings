package com.vault365.app.domain.model

enum class ChallengeStatus {
    ACTIVE,
    COMPLETED,
    ARCHIVED,
}

enum class TransactionType {
    PAYMENT,
    REVERSAL,
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class BoardSortOrder {
    ASC,
    DESC,
}

enum class NumberFilterStatus {
    ALL,
    UNPAID,
    PAID,
}

data class SavingsChallenge(
    val id: String,
    val title: String,
    val currencyCode: String,
    val isCurrencyLocked: Boolean,
    val status: ChallengeStatus,
    val createdAtEpochMs: Long,
    val archivedAtEpochMs: Long? = null,
    val completedAtEpochMs: Long? = null,
)

data class ChallengeNumber(
    val id: Long,
    val challengeId: String,
    val numberValue: Int,
    val isPaid: Boolean,
    val paidAtEpochMs: Long? = null,
    val currentTransactionId: String? = null,
)

data class SavingsTransaction(
    val transactionId: String,
    val challengeId: String,
    val type: TransactionType,
    val numbers: List<Int>,
    val totalAmountUnits: Long,
    val currencyCode: String,
    val timestampEpochMs: Long,
    val note: String? = null,
    val reversedTransactionId: String? = null,
    val reversedNumbersSoFar: Set<Int> = emptySet(),
) {
    val activeUnreversedNumbers: List<Int>
        get() = if (type == TransactionType.PAYMENT) {
            numbers.filterNot { it in reversedNumbersSoFar }
        } else {
            emptyList()
        }
}

data class ChallengeSummary(
    val challenge: SavingsChallenge,
    val totalSavedUnits: Long,
    val targetUnits: Long,
    val remainingUnits: Long,
    val paidCount: Int,
    val remainingCount: Int,
    val completionPercent: Double,
) {
    companion object {
        const val TOTAL_NUMBERS = 365
        const val TOTAL_TARGET_UNITS = 66_795L

        fun fromNumbers(
            challenge: SavingsChallenge,
            numbers: List<ChallengeNumber>,
        ): ChallengeSummary {
            val paidNumbers = numbers.filter { it.isPaid }
            val totalSaved = paidNumbers.sumOf { it.numberValue.toLong() }
            val paidCount = paidNumbers.size
            val remainingCount = (TOTAL_NUMBERS - paidCount).coerceAtLeast(0)
            val remainingUnits = (TOTAL_TARGET_UNITS - totalSaved).coerceAtLeast(0L)
            val completionPercent = (paidCount.toDouble() / TOTAL_NUMBERS.toDouble()) * 100.0
            return ChallengeSummary(
                challenge = challenge,
                totalSavedUnits = totalSaved,
                targetUnits = TOTAL_TARGET_UNITS,
                remainingUnits = remainingUnits,
                paidCount = paidCount,
                remainingCount = remainingCount,
                completionPercent = completionPercent,
            )
        }
    }
}

data class ChallengeSettings(
    val challengeId: String,
    val defaultSort: BoardSortOrder = BoardSortOrder.ASC,
    val showPaidDates: Boolean = true,
)

data class ReminderSettings(
    val enabled: Boolean = true,
    val hour: Int = 20,
    val minute: Int = 0,
    val lastNotifiedEpochDay: Long? = null,
    val nextScheduledEpochMs: Long? = null,
)

sealed interface ReminderStatus {
    data class Active(val nextTriggerEpochMs: Long) : ReminderStatus
    data object Paused : ReminderStatus
    data object PermissionDenied : ReminderStatus
    data object SystemNotificationsDisabled : ReminderStatus
}

data class UserPreferences(
    val defaultCurrencyCode: String = "INR",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val activeChallengeId: String? = null,
    val updatedAtEpochMs: Long = 0L,
)

sealed class DomainResult<out T> {
    data class Success<T>(val data: T) : DomainResult<T>()
    data class Error(val message: String) : DomainResult<Nothing>()
}
