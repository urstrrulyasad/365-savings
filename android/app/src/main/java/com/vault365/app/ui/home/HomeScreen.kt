package com.vault365.app.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsPaused
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vault365.app.domain.currency.Iso4217CurrencyCatalog
import com.vault365.app.domain.model.ChallengeStatus
import com.vault365.app.domain.model.ReminderStatus
import com.vault365.app.ui.viewmodel.VaultAppUiState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    state: VaultAppUiState,
    onOpenBoard: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenCashMatcher: () -> Unit,
    onOpenChallengeSwitcher: () -> Unit,
    onQuickPayNumbers: (List<Int>, String?) -> Unit,
) {
    val summary = state.summary
    val challenge = state.activeChallenge
    if (summary == null || challenge == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val currency = challenge.currencyCode
    val unpaidNumbers = remember(state.numbers) {
        state.numbers.filterNot { it.isPaid }.map { it.numberValue }
    }
    val quickSuggestions = remember(unpaidNumbers) {
        if (unpaidNumbers.isEmpty()) emptyList()
        else {
            val candidates = listOfNotNull(
                unpaidNumbers.firstOrNull(),
                unpaidNumbers.firstOrNull { it >= 10 },
                unpaidNumbers.firstOrNull { it >= 50 },
                unpaidNumbers.firstOrNull { it >= 100 },
                unpaidNumbers.lastOrNull(),
            ).distinct().take(5)
            candidates
        }
    }

    var selectedQuickNumber by remember(unpaidNumbers) {
        mutableStateOf(quickSuggestions.firstOrNull())
    }
    var customQuickInput by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Challenge Header & Status
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = challenge.title,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${challenge.currencyCode} · Status: ${challenge.status.name.lowercase().replaceFirstChar { it.uppercase() }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = onOpenChallengeSwitcher) {
                    Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Challenges")
                }
            }
        }

        // Hero Progress Card
        item {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = "Total Saved",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                            )
                            Text(
                                text = Iso4217CurrencyCatalog.formatWholeUnits(summary.totalSavedUnits, currency),
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                progress = { (summary.completionPercent / 100.0).toFloat().coerceIn(0f, 1f) },
                                modifier = Modifier.size(64.dp),
                                strokeWidth = 6.dp,
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.15f),
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f%%", summary.completionPercent),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    LinearProgressIndicator(
                        progress = { (summary.completionPercent / 100.0).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.15f),
                    )
                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        MetricColumn(
                            label = "Target",
                            value = Iso4217CurrencyCatalog.formatWholeUnits(summary.targetUnits, currency),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        MetricColumn(
                            label = "Remaining",
                            value = Iso4217CurrencyCatalog.formatWholeUnits(summary.remainingUnits, currency),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        MetricColumn(
                            label = "Completed",
                            value = "${summary.paidCount}/365",
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        MetricColumn(
                            label = "Left",
                            value = "${summary.remainingCount}",
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                }
            }
        }

        // Quick Number Selection & Minimal-Tap Payment
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Quick Add Savings", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (challenge.status == ChallengeStatus.ARCHIVED) {
                            "Archived challenge is read-only. Reopen it from Challenges to save."
                        } else if (unpaidNumbers.isEmpty()) {
                            "All 365 numbers are completed!"
                        } else {
                            "Tap an unpaid number or type an exact unpaid number (1–365) to record immediately."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (challenge.status != ChallengeStatus.ARCHIVED && unpaidNumbers.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            quickSuggestions.forEach { num ->
                                FilterChip(
                                    selected = selectedQuickNumber == num && customQuickInput.isBlank(),
                                    onClick = {
                                        customQuickInput = ""
                                        selectedQuickNumber = num
                                    },
                                    label = {
                                        Text(Iso4217CurrencyCatalog.formatWholeUnits(num.toLong(), currency))
                                    },
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        val typedNumber = customQuickInput.toIntOrNull()
                        val targetQuickNumber = typedNumber ?: selectedQuickNumber
                        val isTargetAvailable = targetQuickNumber != null && targetQuickNumber in unpaidNumbers

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = customQuickInput,
                                onValueChange = { raw ->
                                    customQuickInput = raw.filter { it.isDigit() }.take(3)
                                },
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                label = { Text("Exact number (1–365)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                isError = typedNumber != null && !isTargetAvailable,
                            )
                            Button(
                                onClick = {
                                    targetQuickNumber?.let { num ->
                                        onQuickPayNumbers(listOf(num), "Quick save #$num")
                                        customQuickInput = ""
                                    }
                                },
                                enabled = isTargetAvailable && !state.isMutating,
                                modifier = Modifier.height(54.dp),
                            ) {
                                Text(
                                    if (isTargetAvailable && targetQuickNumber != null) {
                                        "Save ${Iso4217CurrencyCatalog.formatWholeUnits(targetQuickNumber.toLong(), currency)}"
                                    } else {
                                        "Save"
                                    }
                                )
                            }
                        }
                        if (typedNumber != null && !isTargetAvailable) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (typedNumber !in 1..365) {
                                    "Enter a number between 1 and 365."
                                } else {
                                    "#$typedNumber is already paid. Use Cash Matcher to combine other unpaid numbers."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }

        // Quick Actions Grid (2x2)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Quick Actions", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ActionTile(
                        title = "Add Savings",
                        subtitle = "Pick numbers",
                        icon = Icons.Default.AddCircleOutline,
                        onClick = onOpenBoard,
                        modifier = Modifier.weight(1f),
                    )
                    ActionTile(
                        title = "Cash Matcher",
                        subtitle = "Exact combos",
                        icon = Icons.Default.AutoAwesome,
                        onClick = onOpenCashMatcher,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ActionTile(
                        title = "Number Board",
                        subtitle = "All 365 tiles",
                        icon = Icons.Default.GridView,
                        onClick = onOpenBoard,
                        modifier = Modifier.weight(1f),
                    )
                    ActionTile(
                        title = "History",
                        subtitle = "${state.transactions.size} entries",
                        icon = Icons.Default.History,
                        onClick = onOpenHistory,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Missing Days & Daily Consistency Card
        item {
            val analytics = state.analytics
            val missingCount = analytics?.missingDaysCount ?: 0
            val savedToday = analytics?.savedToday ?: false
            val missingDates = analytics?.missingDateLabels.orEmpty()
            Card(
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(
                    containerColor = if (missingCount > 0) {
                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Missing Days & Consistency", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (savedToday) "Saved today" else "Not saved today",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (savedToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                        )
                    }
                    Text(
                        text = if (missingCount == 0) {
                            "0 missed days since challenge start (${analytics?.activeSavingDays ?: 0} active day(s))."
                        } else {
                            "$missingCount missed day(s) since challenge start with no recorded payment."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (missingDates.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            missingDates.take(8).forEach { dateLabel ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                ) {
                                    Text(
                                        text = dateLabel,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                            if (missingDates.size > 8) {
                                Text(
                                    text = "+${missingDates.size - 8} more",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.align(Alignment.CenterVertically),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Next Reminder Card (amount-free daily auto reminder)
        item {
            val statusLabel = when (val st = state.reminderStatus) {
                is ReminderStatus.Active -> {
                    val formatted = Instant.ofEpochMilli(st.nextTriggerEpochMs)
                        .atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("EEE, dd MMM · hh:mm a"))
                    "Auto-reminds daily without amount · Next: $formatted"
                }
                ReminderStatus.Paused -> "Paused · Daily reminders are turned off"
                ReminderStatus.PermissionDenied -> "Action needed · Notification permission denied"
                ReminderStatus.SystemNotificationsDisabled -> "Action needed · System notifications disabled"
            }
            Card(
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (state.reminderStatus is ReminderStatus.Active) {
                            Icons.Default.NotificationsActive
                        } else {
                            Icons.Default.NotificationsPaused
                        },
                        contentDescription = null,
                        tint = if (state.reminderStatus is ReminderStatus.Active) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Daily Reminder", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = onOpenSettings) {
                        Text("Configure")
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricColumn(
    label: String,
    value: String,
    color: androidx.compose.ui.graphics.Color,
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color.copy(alpha = 0.75f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = color,
        )
    }
}

@Composable
private fun ActionTile(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
