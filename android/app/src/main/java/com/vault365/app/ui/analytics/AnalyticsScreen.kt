package com.vault365.app.ui.analytics

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vault365.app.domain.currency.Iso4217CurrencyCatalog
import com.vault365.app.domain.model.PeriodSavingsBucket
import com.vault365.app.ui.viewmodel.VaultAppUiState
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

@Composable
fun AnalyticsScreen(state: VaultAppUiState) {
    val analytics = state.analytics ?: return
    val currency = state.activeChallenge?.currencyCode ?: "INR"

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Savings Analytics", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(
                text = "Calculated live from verified ledger entries",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Core KPI grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(
                        label = "Total Saved",
                        value = Iso4217CurrencyCatalog.formatWholeUnits(analytics.totalSavedUnits, currency),
                        sub = "${analytics.completedCount} / 365 numbers",
                        modifier = Modifier.weight(1f),
                    )
                    StatCard(
                        label = "Remaining Target",
                        value = Iso4217CurrencyCatalog.formatWholeUnits(analytics.remainingUnits, currency),
                        sub = "${analytics.remainingCount} open",
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(
                        label = "Largest Completed",
                        value = analytics.largestCompletedNumber?.let {
                            Iso4217CurrencyCatalog.formatWholeUnits(it.toLong(), currency)
                        } ?: "—",
                        sub = String.format(Locale.US, "%.1f%% overall", analytics.completionPercent),
                        modifier = Modifier.weight(1f),
                    )
                    StatCard(
                        label = "Avg. Payment",
                        value = if (analytics.totalPaymentTransactions > 0) {
                            Iso4217CurrencyCatalog.formatExactDecimal(
                                BigDecimal.valueOf(analytics.averageTransactionUnits).setScale(2, RoundingMode.HALF_UP),
                                currency,
                            )
                        } else "—",
                        sub = "${analytics.totalPaymentTransactions} payment(s) · ${analytics.activeSavingDays} active day(s)",
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(
                        label = "Active Saving Days",
                        value = "${analytics.activeSavingDays}",
                        sub = if (analytics.savedToday) "Saved today" else "Not saved today",
                        modifier = Modifier.weight(1f),
                    )
                    StatCard(
                        label = "Missing Days",
                        value = "${analytics.missingDaysCount}",
                        sub = "Out of ${analytics.daysSinceStart} day(s)",
                        modifier = Modifier.weight(1f),
                    )
                }
                if (analytics.missingDateLabels.isNotEmpty()) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Missed Saving Days", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = analytics.missingDateLabels.take(15).joinToString(" · ") +
                                    if (analytics.missingDateLabels.size > 15) " (+${analytics.missingDateLabels.size - 15} more)" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                analytics.averageDaysBetweenPayments?.let { avgDays ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Payment Frequency", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = String.format(Locale.US, "Every %.1f day(s)", avgDays),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }

        // Milestones (25%, 50%, 75%, 100%)
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Completion Milestones", style = MaterialTheme.typography.titleMedium)
                    analytics.milestones.forEach { milestone ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = if (milestone.achieved) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                                tint = if (milestone.achieved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${milestone.percentTarget}% Milestone (${milestone.numbersRequired} numbers)", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        text = if (milestone.achieved) "Achieved" else "${milestone.currentNumbers}/${milestone.numbersRequired}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (milestone.achieved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { (milestone.currentNumbers.toFloat() / milestone.numbersRequired.toFloat()).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Monthly Savings
        item {
            BucketSection(
                title = "Monthly Savings",
                buckets = analytics.monthlySavings,
                currencyCode = currency,
            )
        }

        // Weekly Savings
        item {
            BucketSection(
                title = "Weekly Savings",
                buckets = analytics.weeklySavings,
                currencyCode = currency,
            )
        }

        // Daily Payment Activity
        item {
            BucketSection(
                title = "Daily Payment Activity (Recent)",
                buckets = analytics.dailyActivity,
                currencyCode = currency,
            )
        }
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier,
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier,
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun BucketSection(
    title: String,
    buckets: List<PeriodSavingsBucket>,
    currencyCode: String,
) {
    val maxUnits = buckets.maxOfOrNull { it.amountUnits }?.coerceAtLeast(1L) ?: 1L
    Card(
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (buckets.isEmpty()) {
                Text(
                    "No completed numbers recorded yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                buckets.forEach { bucket ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "${bucket.label} · ${bucket.numbersCompleted} num(s)",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                Iso4217CurrencyCatalog.formatWholeUnits(bucket.amountUnits, currencyCode),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (bucket.amountUnits.toFloat() / maxUnits.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
