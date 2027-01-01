package com.vault365.app.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vault365.app.domain.currency.Iso4217Currency
import com.vault365.app.domain.model.ReminderStatus
import com.vault365.app.domain.model.ThemeMode
import com.vault365.app.ui.components.CurrencyPickerDialog
import com.vault365.app.ui.viewmodel.VaultAppUiState
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: VaultAppUiState,
    currencies: List<Iso4217Currency>,
    onChangeUnlockedCurrency: (String) -> Unit,
    onCreateNewCurrencyChallenge: (String, String) -> Unit,
    onUpdateReminder: (Boolean, Int, Int) -> Unit,
    onTestNotification: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onExportJsonBackup: () -> Unit,
    onPickRestoreJson: () -> Unit,
    onExportCsv: () -> Unit,
    onConfirmRestore: () -> Unit,
    onCancelRestore: () -> Unit,
) {
    val challenge = state.activeChallenge ?: return
    val reminder = state.reminderSettings

    var showCurrencyPicker by remember { mutableStateOf(false) }
    var lockedCurrencyCandidate by remember { mutableStateOf<Iso4217Currency?>(null) }
    var showTimePicker by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            onUpdateReminder(true, reminder.hour, reminder.minute)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }

        // Currency Section
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Challenge Currency (ISO 4217)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (challenge.isCurrencyLocked) {
                            Icon(Icons.Default.Lock, contentDescription = "Locked", modifier = Modifier.size(18.dp))
                        }
                    }
                    Text(
                        text = if (challenge.isCurrencyLocked) {
                            "Active currency ${challenge.currencyCode} is locked because payments exist on '${challenge.title}'. Existing savings are never silently converted."
                        } else {
                            "Active currency: ${challenge.currencyCode}. You can change it freely before recording your first payment."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedButton(
                        onClick = { showCurrencyPicker = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            if (challenge.isCurrencyLocked) {
                                "Start New Challenge in Another Currency"
                            } else {
                                "Change Currency (${challenge.currencyCode})"
                            }
                        )
                    }
                }
            }
        }

        // Daily Reminders Section
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text("Daily Reminder", style = MaterialTheme.typography.titleMedium)
                        }
                        Switch(
                            checked = reminder.enabled,
                            onCheckedChange = { enabled ->
                                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    state.reminderStatus == ReminderStatus.PermissionDenied
                                ) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onUpdateReminder(enabled, reminder.hour, reminder.minute)
                                }
                            },
                        )
                    }

                    val timeFormatted = String.format(
                        Locale.US,
                        "%02d:%02d (%s)",
                        if (reminder.hour % 12 == 0) 12 else reminder.hour % 12,
                        reminder.minute,
                        if (reminder.hour >= 12) "PM" else "AM",
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Reminder Time: $timeFormatted", style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(onClick = { showTimePicker = true }) {
                            Text("Change Time")
                        }
                    }

                    if (state.reminderStatus == ReminderStatus.PermissionDenied &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                    ) {
                        Button(
                            onClick = {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Grant Notification Permission")
                        }
                    } else if (state.reminderStatus == ReminderStatus.SystemNotificationsDisabled) {
                        Text(
                            text = "Notifications are disabled in Android system settings for 365 Days Money Saving Challenge.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    Text(
                        text = "Auto-reminds daily without showing any monetary amount. Reminders run via Android WorkManager and automatically adjust for timezones, device reboots, and Daylight Saving shifts. Device Doze mode and OEM battery savers may delay delivery.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    OutlinedButton(
                        onClick = onTestNotification,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Send Test Notification")
                    }
                }
            }
        }

        // Theme Section
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Appearance", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = state.userPreferences.themeMode == mode,
                                onClick = { onSetThemeMode(mode) },
                                label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) },
                            )
                        }
                    }
                }
            }
        }

        // Backup & Restore Section
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Data Backup & Export", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "JSON backups preserve all challenges, 365 entries, timestamps, reversals, and reminder preferences (Schema v1).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = onExportJsonBackup, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Export Full JSON Backup")
                    }
                    OutlinedButton(onClick = onPickRestoreJson, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Restore from JSON Backup")
                    }
                    OutlinedButton(onClick = onExportCsv, modifier = Modifier.fillMaxWidth()) {
                        Text("Export Active Challenge CSV")
                    }
                }
            }
        }
    }

    if (showCurrencyPicker) {
        CurrencyPickerDialog(
            currencies = currencies,
            selectedCode = challenge.currencyCode,
            onSelect = { selected ->
                showCurrencyPicker = false
                if (selected.code != challenge.currencyCode) {
                    if (challenge.isCurrencyLocked) {
                        lockedCurrencyCandidate = selected
                    } else {
                        onChangeUnlockedCurrency(selected.code)
                    }
                }
            },
            onDismiss = { showCurrencyPicker = false },
        )
    }

    lockedCurrencyCandidate?.let { candidate ->
        AlertDialog(
            onDismissRequest = { lockedCurrencyCandidate = null },
            title = { Text("Currency Locked for '${challenge.title}'") },
            text = {
                Text(
                    "Payments already exist in ${challenge.currencyCode}. To preserve exact historical accounting without exchange-rate conversion, start a new independent challenge in ${candidate.code} (${candidate.displayName})."
                )
            },
            confirmButton = {
                Button(onClick = {
                    onCreateNewCurrencyChallenge("365 Days Money Saving Challenge (${candidate.code})", candidate.code)
                    lockedCurrencyCandidate = null
                }) {
                    Text("Start New ${candidate.code} Challenge")
                }
            },
            dismissButton = {
                TextButton(onClick = { lockedCurrencyCandidate = null }) { Text("Keep ${challenge.currencyCode}") }
            },
        )
    }

    if (showTimePicker) {
        val timePickerState = rememberTimePickerState(
            initialHour = reminder.hour,
            initialMinute = reminder.minute,
            is24Hour = false,
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Set Daily Reminder Time") },
            text = { TimePicker(state = timePickerState) },
            confirmButton = {
                Button(onClick = {
                    onUpdateReminder(true, timePickerState.hour, timePickerState.minute)
                    showTimePicker = false
                }) {
                    Text("Save Time")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Cancel") }
            },
        )
    }

    state.pendingBackupPreview?.let { preview ->
        AlertDialog(
            onDismissRequest = onCancelRestore,
            title = { Text("Confirm Backup Restore") },
            text = {
                Text(
                    "Validated Schema v${preview.schemaVersion} backup containing ${preview.challengeCount} challenge(s), ${preview.totalPaidNumbers} paid number(s), and ${preview.totalTransactions} transaction(s).\n\nRestoring will overwrite all current local data on this device."
                )
            },
            confirmButton = {
                Button(
                    onClick = onConfirmRestore,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Overwrite & Restore")
                }
            },
            dismissButton = {
                TextButton(onClick = onCancelRestore) { Text("Cancel") }
            },
        )
    }
}
