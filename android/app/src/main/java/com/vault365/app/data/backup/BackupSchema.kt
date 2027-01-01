package com.vault365.app.data.backup

import kotlinx.serialization.Serializable

@Serializable
data class VaultBackupPayload(
    val schemaVersion: Int,
    val exportedAtEpochMs: Long,
    val challenges: List<BackupChallenge>,
    val reminderSettings: BackupReminderSettings,
    val userPreferences: BackupUserPreferences,
)

@Serializable
data class BackupChallenge(
    val id: String,
    val title: String,
    val currencyCode: String,
    val isCurrencyLocked: Boolean,
    val status: String,
    val createdAtEpochMs: Long,
    val archivedAtEpochMs: Long? = null,
    val completedAtEpochMs: Long? = null,
    val numbers: List<BackupChallengeNumber>,
    val transactions: List<BackupTransaction>,
    val settings: BackupChallengeSettings,
)

@Serializable
data class BackupChallengeNumber(
    val numberValue: Int,
    val isPaid: Boolean,
    val paidAtEpochMs: Long? = null,
    val currentTransactionId: String? = null,
)

@Serializable
data class BackupTransaction(
    val transactionId: String,
    val type: String,
    val numbers: List<Int>,
    val totalAmountUnits: Long,
    val currencyCode: String,
    val timestampEpochMs: Long,
    val note: String? = null,
    val reversedTransactionId: String? = null,
)

@Serializable
data class BackupChallengeSettings(
    val defaultSort: String = "ASC",
    val showPaidDates: Boolean = true,
)

@Serializable
data class BackupReminderSettings(
    val enabled: Boolean = true,
    val hour: Int = 20,
    val minute: Int = 0,
    val lastNotifiedEpochDay: Long? = null,
)

@Serializable
data class BackupUserPreferences(
    val defaultCurrencyCode: String = "INR",
    val themeMode: String = "SYSTEM",
    val activeChallengeId: String? = null,
)
