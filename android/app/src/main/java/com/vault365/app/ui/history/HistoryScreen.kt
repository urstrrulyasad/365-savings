package com.vault365.app.ui.history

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vault365.app.domain.currency.Iso4217CurrencyCatalog
import com.vault365.app.domain.model.ChallengeStatus
import com.vault365.app.domain.model.SavingsTransaction
import com.vault365.app.domain.model.TransactionType
import com.vault365.app.ui.components.ReversalConfirmationDialog
import com.vault365.app.ui.viewmodel.VaultAppUiState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun HistoryScreen(
    state: VaultAppUiState,
    onReverseTransaction: (originalTxId: String, numbers: List<Int>, reason: String?) -> Unit,
    onUpdateNote: (txId: String, note: String?) -> Unit,
    onExportCsv: () -> Unit,
) {
    val challenge = state.activeChallenge ?: return
    val isArchived = challenge.status == ChallengeStatus.ARCHIVED
    var pendingUndoTx by remember { mutableStateOf<SavingsTransaction?>(null) }
    var editingNoteTx by remember { mutableStateOf<SavingsTransaction?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text("Transaction History", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Immutable payments & reversal audit trail",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = onExportCsv, enabled = state.transactions.isNotEmpty()) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("CSV")
                }
            }
        }

        if (state.transactions.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Text("No Transactions Yet", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Select any unpaid number from Home or the Number Board to record your first payment.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(state.transactions, key = { it.transactionId }) { tx ->
                val isReversal = tx.type == TransactionType.REVERSAL
                val activeRemaining = tx.activeUnreversedNumbers
                val formattedDate = Instant.ofEpochMilli(tx.timestampEpochMs)
                    .atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofPattern("dd MMM yyyy · hh:mm a"))

                Card(
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (isReversal) {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer
                                },
                            ) {
                                Text(
                                    text = if (isReversal) "REVERSAL" else "PAYMENT",
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isReversal) {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                                )
                            }
                            Text(
                                text = (if (isReversal) "-" else "+") +
                                    Iso4217CurrencyCatalog.formatWholeUnits(tx.totalAmountUnits, tx.currencyCode),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isReversal) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                            )
                        }

                        Text(
                            text = "Numbers: ${tx.numbers.joinToString(", ")}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )

                        Text(
                            text = "$formattedDate · ID ${tx.transactionId.take(8)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        if (tx.reversedTransactionId != null) {
                            Text(
                                text = "Reverses original tx ${tx.reversedTransactionId.take(8)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        } else if (tx.reversedNumbersSoFar.isNotEmpty()) {
                            Text(
                                text = "Partially/fully reversed: ${tx.reversedNumbersSoFar.sorted().joinToString(", ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }

                        if (!tx.note.isNullOrBlank()) {
                            Text(
                                text = "Note: ${tx.note}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = { editingNoteTx = tx }) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit note", modifier = Modifier.size(18.dp))
                            }
                            if (!isArchived && !isReversal && activeRemaining.isNotEmpty()) {
                                TextButton(onClick = { pendingUndoTx = tx }) {
                                    Icon(Icons.Default.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Undo (${activeRemaining.size})")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingUndoTx?.let { tx ->
        val reversible = tx.activeUnreversedNumbers
        if (reversible.isNotEmpty()) {
            ReversalConfirmationDialog(
                currencyCode = tx.currencyCode,
                numbers = reversible,
                paidTimestampMs = tx.timestampEpochMs,
                onConfirm = { reason ->
                    onReverseTransaction(tx.transactionId, reversible, reason)
                    pendingUndoTx = null
                },
                onDismiss = { pendingUndoTx = null },
            )
        }
    }

    editingNoteTx?.let { tx ->
        var draft by remember(tx.transactionId) { mutableStateOf(tx.note.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editingNoteTx = null },
            title = { Text("Edit Transaction Note") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("Note") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateNote(tx.transactionId, draft)
                    editingNoteTx = null
                }) {
                    Text("Save Note")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingNoteTx = null }) { Text("Cancel") }
            },
        )
    }
}
