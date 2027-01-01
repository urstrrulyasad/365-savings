package com.vault365.app.domain.model

data class MilestoneProgress(
    val percentTarget: Int,
    val numbersRequired: Int,
    val currentNumbers: Int,
    val achieved: Boolean,
)

data class PeriodSavingsBucket(
    val label: String,
    val amountUnits: Long,
    val numbersCompleted: Int,
    val transactionCount: Int,
)

data class AnalyticsSummary(
    val totalSavedUnits: Long,
    val targetUnits: Long,
    val remainingUnits: Long,
    val completedCount: Int,
    val remainingCount: Int,
    val completionPercent: Double,
    val largestCompletedNumber: Int?,
    val smallestCompletedNumber: Int?,
    val averageTransactionUnits: Double,
    val totalPaymentTransactions: Int,
    val totalReversalTransactions: Int,
    val activeSavingDays: Int,
    val missingDaysCount: Int,
    val missingDateLabels: List<String>,
    val savedToday: Boolean,
    val daysSinceStart: Int,
    val averageDaysBetweenPayments: Double?,
    val monthlySavings: List<PeriodSavingsBucket>,
    val weeklySavings: List<PeriodSavingsBucket>,
    val dailyActivity: List<PeriodSavingsBucket>,
    val milestones: List<MilestoneProgress>,
)
