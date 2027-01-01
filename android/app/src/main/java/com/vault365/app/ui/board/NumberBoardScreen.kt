package com.vault365.app.ui.board

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vault365.app.domain.currency.Iso4217CurrencyCatalog
import com.vault365.app.domain.model.BoardSortOrder
import com.vault365.app.domain.model.ChallengeNumber
import com.vault365.app.domain.model.ChallengeStatus
import com.vault365.app.domain.model.NumberFilterStatus
import com.vault365.app.ui.components.ReversalConfirmationDialog
import com.vault365.app.ui.theme.VaultColors
import com.vault365.app.ui.viewmodel.VaultAppUiState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val BOARD_RANGES = listOf(
    "All" to (1..365),
    "1–100" to (1..100),
    "101–200" to (101..200),
    "201–300" to (201..300),
    "301–365" to (301..365),
)

@Composable
fun NumberBoardScreen(
    state: VaultAppUiState,
    onToggleSelect: (Int) -> Unit,
    onClearSelection: () -> Unit,
    onConfirmPayment: (String?) -> Unit,
    onReverseSingleNumber: (originalTxId: String, number: Int, reason: String?) -> Unit,
    onFilterStatusChange: (NumberFilterStatus) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onRangeChange: (IntRange) -> Unit,
    onToggleSort: () -> Unit,
    onOpenCashMatcher: () -> Unit,
) {
    val challenge = state.activeChallenge ?: return
    val currencyCode = challenge.currencyCode
    val isArchived = challenge.status == ChallengeStatus.ARCHIVED

    var inspectedPaidTile by remember { mutableStateOf<ChallengeNumber?>(null) }
    var pendingReverseTile by remember { mutableStateOf<ChallengeNumber?>(null) }
    var paymentNote by remember { mutableStateOf("") }

    val visibleNumbers = remember(
        state.numbers,
        state.filterStatus,
        state.searchQuery,
        state.rangeFilter,
        state.sortOrder,
    ) {
        val q = state.searchQuery.trim()
        state.numbers
            .asSequence()
            .filter { it.numberValue in state.rangeFilter }
            .filter {
                when (state.filterStatus) {
                    NumberFilterStatus.ALL -> true
                    NumberFilterStatus.UNPAID -> !it.isPaid
                    NumberFilterStatus.PAID -> it.isPaid
                }
            }
            .filter { q.isEmpty() || it.numberValue.toString().contains(q) }
            .let { seq ->
                if (state.sortOrder == BoardSortOrder.DESC) seq.sortedByDescending { it.numberValue }
                else seq.sortedBy { it.numberValue }
            }
            .toList()
    }

    val selectedSorted = remember(state.selectedNumbers) { state.selectedNumbers.sorted() }
    val selectedSum = remember(selectedSorted) { selectedSorted.sumOf { it.toLong() } }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = { raw -> onSearchQueryChange(raw.filter { it.isDigit() }.take(3)) },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("Find #1–365") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchQueryChange("") }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                    )
                    OutlinedButton(onClick = onOpenCashMatcher) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Matcher")
                    }
                    IconButton(onClick = onToggleSort) {
                        Icon(Icons.Default.SwapVert, contentDescription = "Toggle sort order")
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(NumberFilterStatus.entries) { filter ->
                        FilterChip(
                            selected = state.filterStatus == filter,
                            onClick = { onFilterStatusChange(filter) },
                            label = {
                                Text(
                                    when (filter) {
                                        NumberFilterStatus.ALL -> "All (365)"
                                        NumberFilterStatus.UNPAID -> "Open (${state.summary?.remainingCount ?: 0})"
                                        NumberFilterStatus.PAID -> "Paid (${state.summary?.paidCount ?: 0})"
                                    }
                                )
                            },
                        )
                    }
                    items(BOARD_RANGES) { (label, range) ->
                        FilterChip(
                            selected = state.rangeFilter == range,
                            onClick = { onRangeChange(range) },
                            label = { Text(label) },
                        )
                    }
                }

                // Multi-cue legend (not color-only)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LegendCue(color = VaultColors.EmeraldPrimary, icon = Icons.Default.Check, label = "Paid")
                    LegendCue(color = MaterialTheme.colorScheme.outline, icon = null, label = "Unpaid")
                    LegendCue(color = VaultColors.SelectionBlue, icon = Icons.Default.CheckCircle, label = "Selected")
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 68.dp),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = if (selectedSorted.isNotEmpty()) 168.dp else 20.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(visibleNumbers, key = { it.numberValue }) { entry ->
                    val isSelected = entry.numberValue in state.selectedNumbers
                    NumberTile(
                        entry = entry,
                        currencyCode = currencyCode,
                        isSelected = isSelected,
                        onClick = {
                            if (entry.isPaid) {
                                inspectedPaidTile = entry
                            } else if (!isArchived) {
                                onToggleSelect(entry.numberValue)
                            }
                        },
                    )
                }
            }
        }

        // Sticky Bottom Multi-Select Confirmation Panel
        AnimatedVisibility(
            visible = selectedSorted.isNotEmpty() && !isArchived,
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Surface(
                shadowElevation = 8.dp,
                tonalElevation = 4.dp,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${selectedSorted.size} selected · Exact total: ${Iso4217CurrencyCatalog.formatWholeUnits(selectedSum, currencyCode)}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Numbers: ${selectedSorted.take(10).joinToString(", ")}${if (selectedSorted.size > 10) " +${selectedSorted.size - 10} more" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TextButton(onClick = onClearSelection) { Text("Clear") }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = paymentNote,
                            onValueChange = { paymentNote = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            placeholder = { Text("Note (optional)") },
                        )
                        Button(
                            onClick = {
                                onConfirmPayment(paymentNote.ifBlank { null })
                                paymentNote = ""
                            },
                            enabled = !state.isMutating,
                            modifier = Modifier.height(52.dp),
                        ) {
                            Text("Confirm Payment")
                        }
                    }
                }
            }
        }
    }

    // Paid tile detail dialog (shows date, amount, and Undo/Reverse option)
    inspectedPaidTile?.let { tile ->
        val dateStr = tile.paidAtEpochMs?.let {
            Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a"))
        } ?: "Unknown date"

        AlertDialog(
            onDismissRequest = { inspectedPaidTile = null },
            title = { Text("Number #${tile.numberValue} · Paid") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Amount: ${Iso4217CurrencyCatalog.formatWholeUnits(tile.numberValue.toLong(), currencyCode)}")
                    Text("Paid Date: $dateStr")
                    Text(
                        text = "Transaction: ${tile.currentTransactionId?.take(12) ?: "-"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                if (!isArchived && tile.currentTransactionId != null) {
                    Button(
                        onClick = {
                            inspectedPaidTile = null
                            pendingReverseTile = tile
                        }
                    ) {
                        Text("Undo / Reverse")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { inspectedPaidTile = null }) { Text("Close") }
            },
        )
    }

    pendingReverseTile?.let { tile ->
        val txId = tile.currentTransactionId
        if (txId != null) {
            ReversalConfirmationDialog(
                currencyCode = currencyCode,
                numbers = listOf(tile.numberValue),
                paidTimestampMs = tile.paidAtEpochMs,
                onConfirm = { reason ->
                    onReverseSingleNumber(txId, tile.numberValue, reason)
                    pendingReverseTile = null
                },
                onDismiss = { pendingReverseTile = null },
            )
        }
    }
}

@Composable
private fun NumberTile(
    entry: ChallengeNumber,
    currencyCode: String,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val bgColor = when {
        entry.isPaid -> MaterialTheme.colorScheme.primaryContainer
        isSelected -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surface
    }
    val fgColor = when {
        entry.isPaid -> MaterialTheme.colorScheme.onPrimaryContainer
        isSelected -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val borderColor = when {
        entry.isPaid -> MaterialTheme.colorScheme.primary
        isSelected -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.outline
    }
    val stateLabel = when {
        entry.isPaid -> "Paid"
        isSelected -> "Selected"
        else -> "Open"
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bgColor,
        border = BorderStroke(if (isSelected || entry.isPaid) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier
            .height(64.dp)
            .semantics {
                contentDescription = "Number ${entry.numberValue}, $stateLabel"
            }
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stateLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = fgColor.copy(alpha = 0.75f),
                )
                if (entry.isPaid) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                } else if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
            Text(
                text = Iso4217CurrencyCatalog.formatWholeUnits(entry.numberValue.toLong(), currencyCode),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = fgColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LegendCue(
    color: androidx.compose.ui.graphics.Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    label: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .background(color, RoundedCornerShape(3.dp)),
        )
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(12.dp), tint = color)
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
