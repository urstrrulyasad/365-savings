package com.vault365.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vault365.app.domain.currency.Iso4217Currency
import com.vault365.app.domain.currency.Iso4217CurrencyCatalog
import com.vault365.app.domain.model.CashMatcherResult
import com.vault365.app.domain.model.ChallengeStatus
import com.vault365.app.domain.model.ChallengeSummary
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun CurrencyPickerDialog(
    currencies: List<Iso4217Currency>,
    selectedCode: String,
    onSelect: (Iso4217Currency) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(currencies, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) currencies
        else currencies.filter {
            it.code.lowercase().contains(q) ||
                it.displayName.lowercase().contains(q) ||
                it.symbol.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select ISO 4217 Currency") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("Search code or currency name") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                )
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 340.dp),
                ) {
                    items(filtered, key = { it.code }) { currency ->
                        val isSelected = currency.code.equals(selectedCode, ignoreCase = true)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(currency) }
                                .padding(vertical = 10.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${currency.code} · ${currency.symbol}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                )
                                Text(
                                    text = "${currency.displayName} (${currency.defaultFractionDigits} decimals)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CashMatcherSheet(
    currencyCode: String,
    remainingTargetUnits: Long,
    inputAmount: String,
    isSearching: Boolean,
    result: CashMatcherResult?,
    onInputChange: (String) -> Unit,
    onSearch: () -> Unit,
    onSelectCombination: (List<Int>) -> Unit,
    onPayImmediately: (List<Int>) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Cash Matcher", style = MaterialTheme.typography.titleLarge)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close")
                }
            }
            Text(
                text = "Enter the exact cash you have available. Matches only currently unpaid numbers totaling that exact amount (max unpaid: ${Iso4217CurrencyCatalog.formatWholeUnits(remainingTargetUnits, currencyCode)}).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = inputAmount,
                    onValueChange = onInputChange,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text("Available cash ($currencyCode)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Button(
                    onClick = onSearch,
                    enabled = inputAmount.isNotBlank() && !isSearching,
                    modifier = Modifier.height(54.dp),
                ) {
                    if (isSearching) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text("Find Exact")
                    }
                }
            }
            Spacer(Modifier.height(14.dp))

            when (result) {
                null -> Unit
                is CashMatcherResult.InvalidAmount -> {
                    Text(result.message, color = MaterialTheme.colorScheme.error)
                }
                is CashMatcherResult.NoExactCombination -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text("No Exact Match Possible", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(result.reason, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                is CashMatcherResult.BudgetExhausted -> {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text("Search Budget Reached", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(result.reason, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                is CashMatcherResult.ExactMatches,
                is CashMatcherResult.PartialMatches -> {
                    val solutions = when (result) {
                        is CashMatcherResult.ExactMatches -> result.solutions
                        is CashMatcherResult.PartialMatches -> result.solutions
                        else -> emptyList()
                    }
                    if (result is CashMatcherResult.PartialMatches) {
                        Text(
                            text = "Showing ${solutions.size} exact match(es) found before the search budget completed.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(solutions, key = { it.id }) { option ->
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            ) {
                                Column(Modifier.padding(14.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = option.strategyLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        Text(
                                            text = Iso4217CurrencyCatalog.formatWholeUnits(option.totalUnits, currencyCode),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        option.numbers.take(18).forEach { num ->
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                            ) {
                                                Text(
                                                    text = Iso4217CurrencyCatalog.formatWholeUnits(num.toLong(), currencyCode),
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                )
                                            }
                                        }
                                        if (option.numbers.size > 18) {
                                            Text(
                                                text = "+${option.numbers.size - 18} more",
                                                style = MaterialTheme.typography.labelMedium,
                                                modifier = Modifier.align(Alignment.CenterVertically),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        OutlinedButton(
                                            onClick = { onSelectCombination(option.numbers) },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Text("Review on Board")
                                        }
                                        Button(
                                            onClick = { onPayImmediately(option.numbers) },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Text("Pay Exact")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChallengeManagerSheet(
    summaries: List<ChallengeSummary>,
    activeChallengeId: String?,
    availableCurrencies: List<Iso4217Currency>,
    onSwitchChallenge: (String) -> Unit,
    onCreateChallenge: (String, String) -> Unit,
    onArchiveChallenge: (String) -> Unit,
    onReopenChallenge: (String) -> Unit,
    onDeleteChallenge: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var showCreateForm by remember { mutableStateOf(false) }
    var newTitle by remember { mutableStateOf("") }
    var newCurrencyCode by remember { mutableStateOf("INR") }
    var showCurrencyPicker by remember { mutableStateOf(false) }
    var pendingDeleteSummary by remember { mutableStateOf<ChallengeSummary?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Challenges", style = MaterialTheme.typography.titleLarge)
                Button(onClick = { showCreateForm = !showCreateForm }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (showCreateForm) "Cancel" else "New Challenge")
                }
            }

            if (showCreateForm) {
                Spacer(Modifier.height(12.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = newTitle,
                            onValueChange = { newTitle = it },
                            label = { Text("Challenge Title") },
                            placeholder = { Text("e.g. Emergency Fund 2027") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedButton(
                            onClick = { showCurrencyPicker = true },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Currency: $newCurrencyCode (Tap to choose)")
                        }
                        Button(
                            onClick = {
                                onCreateChallenge(newTitle.ifBlank { "365 Days Money Saving Challenge ($newCurrencyCode)" }, newCurrencyCode)
                                newTitle = ""
                                showCreateForm = false
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Create 365-Number Challenge")
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            LazyColumn(
                modifier = Modifier.heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(summaries, key = { it.challenge.id }) { item ->
                    val ch = item.challenge
                    val isActive = ch.id == activeChallengeId
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(
                            width = if (isActive) 2.dp else 1.dp,
                            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        ),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.clickable {
                            onSwitchChallenge(ch.id)
                            onDismiss()
                        },
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ch.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = "${ch.currencyCode} · ${ch.status.name} · ${item.paidCount}/365 paid",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (ch.isCurrencyLocked) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = "Currency locked",
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Saved ${Iso4217CurrencyCatalog.formatWholeUnits(item.totalSavedUnits, ch.currencyCode)} of ${Iso4217CurrencyCatalog.formatWholeUnits(item.targetUnits, ch.currencyCode)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (ch.status == ChallengeStatus.ARCHIVED) {
                                    OutlinedButton(onClick = { onReopenChallenge(ch.id) }) {
                                        Icon(Icons.Default.Unarchive, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Reopen")
                                    }
                                } else {
                                    OutlinedButton(onClick = { onArchiveChallenge(ch.id) }) {
                                        Icon(Icons.Default.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Archive")
                                    }
                                }
                                if (summaries.size > 1) {
                                    TextButton(
                                        onClick = { pendingDeleteSummary = item },
                                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                    ) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Delete")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCurrencyPicker) {
        CurrencyPickerDialog(
            currencies = availableCurrencies,
            selectedCode = newCurrencyCode,
            onSelect = {
                newCurrencyCode = it.code
                showCurrencyPicker = false
            },
            onDismiss = { showCurrencyPicker = false },
        )
    }

    pendingDeleteSummary?.let { target ->
        val hasAuditHistory = target.paidCount > 0 || target.challenge.isCurrencyLocked
        AlertDialog(
            onDismissRequest = { pendingDeleteSummary = null },
            title = { Text("Delete '${target.challenge.title}'?") },
            text = {
                Text(
                    if (hasAuditHistory) {
                        "This challenge has financial audit records (${target.paidCount} paid numbers). Archiving is strongly recommended to preserve audit history. Permanent deletion will irreversibly destroy all 365 numbers and transaction/reversal logs for this challenge."
                    } else {
                        "This unused challenge has no payments yet and will be permanently removed."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteChallenge(target.challenge.id, hasAuditHistory)
                        pendingDeleteSummary = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(if (hasAuditHistory) "Permanently Purge Audit" else "Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSummary = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
fun ReversalConfirmationDialog(
    currencyCode: String,
    numbers: List<Int>,
    paidTimestampMs: Long?,
    onConfirm: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var note by remember { mutableStateOf("") }
    val totalUnits = numbers.sumOf { it.toLong() }
    val dateLabel = paidTimestampMs?.let {
        Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a"))
    } ?: "Recorded payment"

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Reverse Payment?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "An immutable REVERSAL audit entry will be added and ${numbers.size} number(s) (${numbers.joinToString(", ")}) totaling ${Iso4217CurrencyCatalog.formatWholeUnits(totalUnits, currencyCode)} will return to UNPAID.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "Original date: $dateLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Reason (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(note.ifBlank { null }) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary),
            ) {
                Text("Confirm Reversal")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
