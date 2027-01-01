package com.vault365.app.data.repository

import androidx.room.withTransaction
import com.vault365.app.data.backup.BackupChallenge
import com.vault365.app.data.backup.BackupChallengeNumber
import com.vault365.app.data.backup.BackupChallengeSettings
import com.vault365.app.data.backup.BackupReminderSettings
import com.vault365.app.data.backup.BackupSerializer
import com.vault365.app.data.backup.BackupTransaction
import com.vault365.app.data.backup.BackupUserPreferences
import com.vault365.app.data.backup.CsvExporter
import com.vault365.app.data.backup.VaultBackupPayload
import com.vault365.app.data.local.VaultDatabase
import com.vault365.app.data.local.entity.ChallengeNumberEntity
import com.vault365.app.data.local.entity.ChallengeSettingsEntity
import com.vault365.app.data.local.entity.ReminderSettingsEntity
import com.vault365.app.data.local.entity.SavingsChallengeEntity
import com.vault365.app.data.local.entity.SavingsTransactionEntity
import com.vault365.app.data.local.entity.SavingsTransactionNumberEntity
import com.vault365.app.data.local.entity.UserPreferencesEntity
import com.vault365.app.data.preferences.AppPreferencesDataStore
import com.vault365.app.domain.model.DomainResult
import com.vault365.app.domain.model.ThemeMode
import com.vault365.app.domain.repository.BackupPreview
import com.vault365.app.domain.repository.BackupRepository
import com.vault365.app.domain.repository.BackupRestoreReport
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BackupRepositoryImpl @Inject constructor(
    private val db: VaultDatabase,
    private val serializer: BackupSerializer,
    private val dataStore: AppPreferencesDataStore,
) : BackupRepository {

    private val challengeDao = db.challengeDao()
    private val numberDao = db.numberDao()
    private val transactionDao = db.transactionDao()
    private val settingsDao = db.settingsDao()

    override suspend fun exportJsonBackup(): DomainResult<String> = runCatching {
        val challenges = challengeDao.getAllChallengesOnce()
        val allTransactions = transactionDao.getAllTransactionsWithNumbersOnce()
            .groupBy { it.transaction.challengeId }
        val allSettings = settingsDao.getAllChallengeSettingsOnce().associateBy { it.challengeId }
        val reminder = settingsDao.getReminderSettingsOnce() ?: ReminderSettingsEntity()
        val prefs = settingsDao.getUserPreferencesOnce() ?: UserPreferencesEntity()
        val dsTheme = dataStore.themeMode.first()
        val dsActiveId = dataStore.activeChallengeId.first() ?: prefs.activeChallengeId

        val backupChallenges = challenges.map { ch ->
            val numbers = numberDao.getNumbersForChallengeOnce(ch.id).map { n ->
                BackupChallengeNumber(
                    numberValue = n.numberValue,
                    isPaid = n.isPaid,
                    paidAtEpochMs = n.paidAtEpochMs,
                    currentTransactionId = n.currentTransactionId,
                )
            }
            val txs = allTransactions[ch.id].orEmpty().map { pojo ->
                BackupTransaction(
                    transactionId = pojo.transaction.transactionId,
                    type = pojo.transaction.type,
                    numbers = pojo.numbers.map { it.numberValue }.sorted(),
                    totalAmountUnits = pojo.transaction.totalAmountUnits,
                    currencyCode = pojo.transaction.currencyCode,
                    timestampEpochMs = pojo.transaction.timestampEpochMs,
                    note = pojo.transaction.note,
                    reversedTransactionId = pojo.transaction.reversedTransactionId,
                )
            }
            val chSettings = allSettings[ch.id]
            BackupChallenge(
                id = ch.id,
                title = ch.title,
                currencyCode = ch.currencyCode,
                isCurrencyLocked = ch.isCurrencyLocked,
                status = ch.status,
                createdAtEpochMs = ch.createdAtEpochMs,
                archivedAtEpochMs = ch.archivedAtEpochMs,
                completedAtEpochMs = ch.completedAtEpochMs,
                numbers = numbers,
                transactions = txs,
                settings = BackupChallengeSettings(
                    defaultSort = chSettings?.defaultSort ?: "ASC",
                    showPaidDates = chSettings?.showPaidDates ?: true,
                ),
            )
        }

        val payload = VaultBackupPayload(
            schemaVersion = BackupSerializer.CURRENT_SCHEMA_VERSION,
            exportedAtEpochMs = System.currentTimeMillis(),
            challenges = backupChallenges,
            reminderSettings = BackupReminderSettings(
                enabled = reminder.enabled,
                hour = reminder.hour,
                minute = reminder.minute,
                lastNotifiedEpochDay = reminder.lastNotifiedEpochDay,
            ),
            userPreferences = BackupUserPreferences(
                defaultCurrencyCode = prefs.defaultCurrencyCode,
                themeMode = dsTheme.name,
                activeChallengeId = dsActiveId,
            ),
        )
        serializer.encode(payload)
    }.fold(
        onSuccess = { DomainResult.Success(it) },
        onFailure = { DomainResult.Error(it.message ?: "Failed to export backup.") },
    )

    override suspend fun validateJsonBackup(rawJson: String): DomainResult<BackupPreview> {
        return when (val result = serializer.decodeAndValidate(rawJson)) {
            is DomainResult.Success -> DomainResult.Success(result.data.second)
            is DomainResult.Error -> result
        }
    }

    override suspend fun restoreJsonBackup(
        rawJson: String,
        confirmOverwrite: Boolean,
    ): DomainResult<BackupRestoreReport> {
        if (!confirmOverwrite) {
            return DomainResult.Error("Confirmation is required before overwriting local data.")
        }
        val validated = when (val decoded = serializer.decodeAndValidate(rawJson)) {
            is DomainResult.Success -> decoded.data.first
            is DomainResult.Error -> return decoded
        }

        return runCatching {
            var restoredTxCount = 0
            db.withTransaction {
                // Ordered clean wipe respecting ON DELETE RESTRICT foreign keys
                transactionDao.deleteAllTransactionNumbers()
                for (ch in challengeDao.getAllChallengesOnce()) {
                    numberDao.clearTransactionLinksForChallenge(ch.id)
                }
                transactionDao.deleteAllTransactions()
                numberDao.deleteAllNumbers()
                settingsDao.deleteAllChallengeSettings()
                challengeDao.deleteAllChallenges()

                for (ch in validated.challenges) {
                    challengeDao.insertChallenge(
                        SavingsChallengeEntity(
                            id = ch.id,
                            title = ch.title,
                            currencyCode = ch.currencyCode,
                            isCurrencyLocked = ch.isCurrencyLocked,
                            status = ch.status,
                            createdAtEpochMs = ch.createdAtEpochMs,
                            archivedAtEpochMs = ch.archivedAtEpochMs,
                            completedAtEpochMs = ch.completedAtEpochMs,
                        )
                    )

                    // Insert transactions first so FK from challenge_numbers -> transactions (if used) & join rows resolve cleanly
                    for (tx in ch.transactions) {
                        transactionDao.insertTransaction(
                            SavingsTransactionEntity(
                                transactionId = tx.transactionId,
                                challengeId = ch.id,
                                type = tx.type,
                                totalAmountUnits = tx.totalAmountUnits,
                                currencyCode = tx.currencyCode,
                                timestampEpochMs = tx.timestampEpochMs,
                                note = tx.note,
                                reversedTransactionId = tx.reversedTransactionId,
                            )
                        )
                        restoredTxCount++
                    }

                    // Insert all 365 numbers and retrieve auto-generated IDs
                    val numberEntities = ch.numbers.sortedBy { it.numberValue }.map { n ->
                        ChallengeNumberEntity(
                            challengeId = ch.id,
                            numberValue = n.numberValue,
                            isPaid = n.isPaid,
                            paidAtEpochMs = n.paidAtEpochMs,
                            currentTransactionId = n.currentTransactionId,
                        )
                    }
                    numberDao.insertNumbers(numberEntities)
                    val insertedMap = numberDao.getNumbersForChallengeOnce(ch.id)
                        .associateBy { it.numberValue }

                    for (tx in ch.transactions) {
                        val joinRows = tx.numbers.map { numValue ->
                            val row = insertedMap[numValue]
                                ?: throw IllegalStateException("Missing restored number $numValue")
                            SavingsTransactionNumberEntity(
                                transactionId = tx.transactionId,
                                challengeNumberId = row.id,
                                challengeId = ch.id,
                                numberValue = numValue,
                            )
                        }
                        transactionDao.insertTransactionNumbers(joinRows)
                    }

                    settingsDao.upsertChallengeSettings(
                        ChallengeSettingsEntity(
                            challengeId = ch.id,
                            defaultSort = ch.settings.defaultSort,
                            showPaidDates = ch.settings.showPaidDates,
                        )
                    )
                }

                val targetActiveId = validated.userPreferences.activeChallengeId
                    ?.takeIf { id -> validated.challenges.any { it.id == id } }
                    ?: validated.challenges.first().id

                settingsDao.upsertReminderSettings(
                    ReminderSettingsEntity(
                        id = 1,
                        enabled = validated.reminderSettings.enabled,
                        hour = validated.reminderSettings.hour,
                        minute = validated.reminderSettings.minute,
                        lastNotifiedEpochDay = validated.reminderSettings.lastNotifiedEpochDay,
                        nextScheduledEpochMs = null,
                    )
                )

                settingsDao.upsertUserPreferences(
                    UserPreferencesEntity(
                        id = 1,
                        defaultCurrencyCode = validated.userPreferences.defaultCurrencyCode,
                        themeMode = validated.userPreferences.themeMode,
                        activeChallengeId = targetActiveId,
                        updatedAtEpochMs = System.currentTimeMillis(),
                    )
                )
            }

            val targetActiveId = validated.userPreferences.activeChallengeId
                ?.takeIf { id -> validated.challenges.any { it.id == id } }
                ?: validated.challenges.first().id
            dataStore.setActiveChallengeId(targetActiveId)
            dataStore.setThemeMode(
                runCatching { ThemeMode.valueOf(validated.userPreferences.themeMode) }
                    .getOrDefault(ThemeMode.SYSTEM)
            )

            BackupRestoreReport(
                challengesRestored = validated.challenges.size,
                transactionsRestored = restoredTxCount,
            )
        }.fold(
            onSuccess = { DomainResult.Success(it) },
            onFailure = { DomainResult.Error(it.message ?: "Restore failed.") },
        )
    }

    override suspend fun exportChallengeCsv(challengeId: String): DomainResult<String> {
        val challenge = challengeDao.getChallengeById(challengeId)
            ?: return DomainResult.Error("Challenge not found.")
        val transactions = transactionDao.getAllTransactionsWithNumbersOnce()
            .filter { it.transaction.challengeId == challengeId }
            .map { pojo -> pojo.toDomain(emptySet()) }
        return DomainResult.Success(CsvExporter.exportTransactionsCsv(challenge.title, transactions))
    }
}
