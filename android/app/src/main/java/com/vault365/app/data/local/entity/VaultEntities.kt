package com.vault365.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "savings_challenges")
data class SavingsChallengeEntity(
    @PrimaryKey val id: String,
    val title: String,
    val currencyCode: String,
    val isCurrencyLocked: Boolean,
    val status: String, // ACTIVE, COMPLETED, ARCHIVED
    val createdAtEpochMs: Long,
    val archivedAtEpochMs: Long? = null,
    val completedAtEpochMs: Long? = null,
)

@Entity(
    tableName = "challenge_numbers",
    foreignKeys = [
        ForeignKey(
            entity = SavingsChallengeEntity::class,
            parentColumns = ["id"],
            childColumns = ["challengeId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["challengeId", "numberValue"], unique = true),
        Index(value = ["challengeId", "isPaid"]),
        Index(value = ["currentTransactionId"]),
    ],
)
data class ChallengeNumberEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val challengeId: String,
    val numberValue: Int,
    val isPaid: Boolean,
    val paidAtEpochMs: Long? = null,
    val currentTransactionId: String? = null,
)

@Entity(
    tableName = "savings_transactions",
    foreignKeys = [
        ForeignKey(
            entity = SavingsChallengeEntity::class,
            parentColumns = ["id"],
            childColumns = ["challengeId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["challengeId", "timestampEpochMs"]),
        Index(value = ["reversedTransactionId"]),
    ],
)
data class SavingsTransactionEntity(
    @PrimaryKey val transactionId: String,
    val challengeId: String,
    val type: String, // PAYMENT, REVERSAL
    val totalAmountUnits: Long,
    val currencyCode: String,
    val timestampEpochMs: Long,
    val note: String? = null,
    val reversedTransactionId: String? = null,
)

@Entity(
    tableName = "savings_transaction_numbers",
    primaryKeys = ["transactionId", "challengeNumberId"],
    foreignKeys = [
        ForeignKey(
            entity = SavingsTransactionEntity::class,
            parentColumns = ["transactionId"],
            childColumns = ["transactionId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = ChallengeNumberEntity::class,
            parentColumns = ["id"],
            childColumns = ["challengeNumberId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = SavingsChallengeEntity::class,
            parentColumns = ["id"],
            childColumns = ["challengeId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["transactionId"]),
        Index(value = ["challengeNumberId"]),
        Index(value = ["challengeId", "numberValue"]),
    ],
)
data class SavingsTransactionNumberEntity(
    val transactionId: String,
    val challengeNumberId: Long,
    val challengeId: String,
    val numberValue: Int,
)

@Entity(
    tableName = "challenge_settings",
    foreignKeys = [
        ForeignKey(
            entity = SavingsChallengeEntity::class,
            parentColumns = ["id"],
            childColumns = ["challengeId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class ChallengeSettingsEntity(
    @PrimaryKey val challengeId: String,
    val defaultSort: String = "ASC",
    val showPaidDates: Boolean = true,
)

@Entity(tableName = "reminder_settings")
data class ReminderSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val enabled: Boolean = true,
    val hour: Int = 20,
    val minute: Int = 0,
    val lastNotifiedEpochDay: Long? = null,
    val nextScheduledEpochMs: Long? = null,
)

@Entity(tableName = "user_preferences")
data class UserPreferencesEntity(
    @PrimaryKey val id: Int = 1,
    val defaultCurrencyCode: String = "INR",
    val themeMode: String = "SYSTEM",
    val activeChallengeId: String? = null,
    val updatedAtEpochMs: Long = 0L,
)
