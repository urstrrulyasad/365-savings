package com.vault365.app.domain.repository

import com.vault365.app.domain.model.BoardSortOrder
import com.vault365.app.domain.model.ChallengeNumber
import com.vault365.app.domain.model.ChallengeSettings
import com.vault365.app.domain.model.ChallengeSummary
import com.vault365.app.domain.model.DomainResult
import com.vault365.app.domain.model.ReminderSettings
import com.vault365.app.domain.model.SavingsChallenge
import com.vault365.app.domain.model.SavingsTransaction
import com.vault365.app.domain.model.ThemeMode
import com.vault365.app.domain.model.UserPreferences
import kotlinx.coroutines.flow.Flow

interface ChallengeRepository {
    fun observeAllChallenges(): Flow<List<SavingsChallenge>>
    fun observeActiveChallenge(): Flow<SavingsChallenge?>
    fun observeChallengeNumbers(challengeId: String): Flow<List<ChallengeNumber>>
    fun observeChallengeTransactions(challengeId: String): Flow<List<SavingsTransaction>>
    fun observeChallengeSettings(challengeId: String): Flow<ChallengeSettings>
    fun observeAllChallengeSummaries(): Flow<List<ChallengeSummary>>

    suspend fun ensureInitialChallengeExists(): SavingsChallenge
    suspend fun createChallenge(title: String, currencyCode: String, makeActive: Boolean = true): DomainResult<SavingsChallenge>
    suspend fun switchActiveChallenge(challengeId: String): DomainResult<Unit>
    suspend fun archiveChallenge(challengeId: String): DomainResult<Unit>
    suspend fun reopenChallenge(challengeId: String): DomainResult<Unit>
    suspend fun deleteChallengePermanently(challengeId: String, allowAuditedPurge: Boolean): DomainResult<Unit>

    suspend fun updateChallengeCurrencyBeforeFirstPayment(challengeId: String, newCurrencyCode: String): DomainResult<Unit>
    suspend fun updateChallengeSort(challengeId: String, sortOrder: BoardSortOrder)

    suspend fun recordPayment(
        challengeId: String,
        selectedNumbers: List<Int>,
        note: String?,
        timestampEpochMs: Long = System.currentTimeMillis(),
    ): DomainResult<SavingsTransaction>

    suspend fun reversePaymentNumbers(
        challengeId: String,
        originalTransactionId: String,
        numbersToReverse: List<Int>,
        reasonNote: String?,
        timestampEpochMs: Long = System.currentTimeMillis(),
    ): DomainResult<SavingsTransaction>

    suspend fun updateTransactionNote(transactionId: String, note: String?): DomainResult<Unit>
}

interface ReminderRepository {
    fun observeReminderSettings(): Flow<ReminderSettings>
    suspend fun getReminderSettingsOnce(): ReminderSettings
    suspend fun updateReminderSchedule(enabled: Boolean, hour: Int, minute: Int): ReminderSettings
    suspend fun markNotifiedToday(epochDay: Long, nextScheduledEpochMs: Long?)
    suspend fun updateNextScheduledTime(nextScheduledEpochMs: Long?)
}

interface PreferencesRepository {
    fun observeUserPreferences(): Flow<UserPreferences>
    suspend fun updateThemeMode(themeMode: ThemeMode)
    suspend fun updateDefaultCurrency(currencyCode: String)
    suspend fun setActiveChallengeId(challengeId: String?)
    suspend fun setNotificationPrompted(prompted: Boolean)
    fun observeNotificationPrompted(): Flow<Boolean>
}

interface BackupRepository {
    suspend fun exportJsonBackup(): DomainResult<String>
    suspend fun validateJsonBackup(rawJson: String): DomainResult<BackupPreview>
    suspend fun restoreJsonBackup(rawJson: String, confirmOverwrite: Boolean): DomainResult<BackupRestoreReport>
    suspend fun exportChallengeCsv(challengeId: String): DomainResult<String>
}

data class BackupPreview(
    val schemaVersion: Int,
    val exportedAtEpochMs: Long,
    val challengeCount: Int,
    val totalPaidNumbers: Int,
    val totalTransactions: Int,
)

data class BackupRestoreReport(
    val challengesRestored: Int,
    val transactionsRestored: Int,
)
