package com.vault365.app.domain.usecase

import com.vault365.app.domain.model.AnalyticsSummary
import com.vault365.app.domain.model.ChallengeNumber
import com.vault365.app.domain.model.ChallengeSummary
import com.vault365.app.domain.model.MilestoneProgress
import com.vault365.app.domain.model.PeriodSavingsBucket
import com.vault365.app.domain.model.SavingsTransaction
import com.vault365.app.domain.model.TransactionType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale
import javax.inject.Inject
import kotlin.math.ceil

class ComputeAnalyticsUseCase @Inject constructor() {

    operator fun invoke(
        numbers: List<ChallengeNumber>,
        transactions: List<SavingsTransaction>,
        challengeCreatedAtEpochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        today: LocalDate = LocalDate.now(zoneId),
    ): AnalyticsSummary {
        val paid = numbers.filter { it.isPaid }
        val totalSaved = paid.sumOf { it.numberValue.toLong() }
        val completedCount = paid.size
        val remainingCount = (ChallengeSummary.TOTAL_NUMBERS - completedCount).coerceAtLeast(0)
        val remainingUnits = (ChallengeSummary.TOTAL_TARGET_UNITS - totalSaved).coerceAtLeast(0L)
        val completionPercent = (completedCount.toDouble() / ChallengeSummary.TOTAL_NUMBERS.toDouble()) * 100.0

        val paymentTx = transactions.filter { it.type == TransactionType.PAYMENT }
        val reversalTx = transactions.filter { it.type == TransactionType.REVERSAL }

        // Net active contribution comes from current paid numbers & active transactions
        val avgTxUnits = if (paymentTx.isNotEmpty()) {
            paymentTx.sumOf { it.totalAmountUnits }.toDouble() / paymentTx.size.toDouble()
        } else {
            0.0
        }

        val paidDates = paid.mapNotNull { entry ->
            entry.paidAtEpochMs?.let { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate() }
        }
        val activeDateSet = paidDates.toSet()
        val distinctDays = activeDateSet.sorted()
        val startDate = Instant.ofEpochMilli(challengeCreatedAtEpochMs).atZone(zoneId).toLocalDate()
        val effectiveStart = if (startDate.isAfter(today)) today else startDate
        val missingDateFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault())
        val missingDates = mutableListOf<LocalDate>()
        var cursor = effectiveStart
        while (cursor.isBefore(today)) {
            if (cursor !in activeDateSet) {
                missingDates.add(cursor)
            }
            cursor = cursor.plusDays(1)
        }
        val missingDateLabels = missingDates.sortedDescending().map { it.format(missingDateFormatter) }
        val savedToday = today in activeDateSet
        val daysSinceStart = ChronoUnit.DAYS.between(effectiveStart, today).toInt().coerceAtLeast(0) + 1
        val avgDaysBetween = if (distinctDays.size >= 2) {
            val totalSpan = ChronoUnit.DAYS.between(distinctDays.first(), distinctDays.last()).toDouble()
            totalSpan / (distinctDays.size - 1).toDouble()
        } else {
            null
        }

        val monthFormatter = DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault())
        val dayFormatter = DateTimeFormatter.ofPattern("dd MMM", Locale.getDefault())
        val weekFields = WeekFields.ISO

        val monthlyMap = linkedMapOf<String, MutableList<ChallengeNumber>>()
        val weeklyMap = linkedMapOf<String, MutableList<ChallengeNumber>>()
        val dailyMap = linkedMapOf<LocalDate, MutableList<ChallengeNumber>>()

        paid.sortedBy { it.paidAtEpochMs ?: 0L }.forEach { entry ->
            val ms = entry.paidAtEpochMs ?: return@forEach
            val date = Instant.ofEpochMilli(ms).atZone(zoneId).toLocalDate()
            val monthKey = date.format(monthFormatter)
            val weekKey = "W${date.get(weekFields.weekOfWeekBasedYear())} ${date.get(weekFields.weekBasedYear())}"
            monthlyMap.getOrPut(monthKey) { mutableListOf() }.add(entry)
            weeklyMap.getOrPut(weekKey) { mutableListOf() }.add(entry)
            dailyMap.getOrPut(date) { mutableListOf() }.add(entry)
        }

        val monthlyBuckets = monthlyMap.map { (label, entries) ->
            PeriodSavingsBucket(
                label = label,
                amountUnits = entries.sumOf { it.numberValue.toLong() },
                numbersCompleted = entries.size,
                transactionCount = entries.mapNotNull { it.currentTransactionId }.distinct().size,
            )
        }

        val weeklyBuckets = weeklyMap.map { (label, entries) ->
            PeriodSavingsBucket(
                label = label,
                amountUnits = entries.sumOf { it.numberValue.toLong() },
                numbersCompleted = entries.size,
                transactionCount = entries.mapNotNull { it.currentTransactionId }.distinct().size,
            )
        }

        val dailyBuckets = dailyMap.entries
            .sortedByDescending { it.key }
            .take(14)
            .map { (date, entries) ->
                PeriodSavingsBucket(
                    label = date.format(dayFormatter),
                    amountUnits = entries.sumOf { it.numberValue.toLong() },
                    numbersCompleted = entries.size,
                    transactionCount = entries.mapNotNull { it.currentTransactionId }.distinct().size,
                )
            }

        val milestones = listOf(25, 50, 75, 100).map { pct ->
            val required = ceil(ChallengeSummary.TOTAL_NUMBERS * (pct / 100.0)).toInt()
            MilestoneProgress(
                percentTarget = pct,
                numbersRequired = required,
                currentNumbers = completedCount,
                achieved = completedCount >= required,
            )
        }

        return AnalyticsSummary(
            totalSavedUnits = totalSaved,
            targetUnits = ChallengeSummary.TOTAL_TARGET_UNITS,
            remainingUnits = remainingUnits,
            completedCount = completedCount,
            remainingCount = remainingCount,
            completionPercent = completionPercent,
            largestCompletedNumber = paid.maxOfOrNull { it.numberValue },
            smallestCompletedNumber = paid.minOfOrNull { it.numberValue },
            averageTransactionUnits = avgTxUnits,
            totalPaymentTransactions = paymentTx.size,
            totalReversalTransactions = reversalTx.size,
            activeSavingDays = distinctDays.size,
            missingDaysCount = missingDates.size,
            missingDateLabels = missingDateLabels,
            savedToday = savedToday,
            daysSinceStart = daysSinceStart,
            averageDaysBetweenPayments = avgDaysBetween,
            monthlySavings = monthlyBuckets,
            weeklySavings = weeklyBuckets,
            dailyActivity = dailyBuckets,
            milestones = milestones,
        )
    }
}
