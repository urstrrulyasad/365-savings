package com.vault365.app.data.repository

import androidx.room.withTransaction
import com.vault365.app.data.local.VaultDatabase
import com.vault365.app.data.local.dao.TransactionWithNumbersPojo
import com.vault365.app.data.local.entity.ChallengeNumberEntity
import com.vault365.app.data.local.entity.ChallengeSettingsEntity
import com.vault365.app.data.local.entity.ReminderSettingsEntity
import com.vault365.app.data.local.entity.SavingsChallengeEntity
import com.vault365.app.data.local.entity.SavingsTransactionEntity
import com.vault365.app.data.local.entity.SavingsTransactionNumberEntity
import com.vault365.app.data.local.entity.UserPreferencesEntity
import com.vault365.app.data.preferences.AppPreferencesDataStore
import com.vault365.app.domain.currency.Iso4217CurrencyCatalog
import com.vault365.app.domain.model.BoardSortOrder
import com.vault365.app.domain.model.ChallengeNumber
import com.vault365.app.domain.model.ChallengeSettings
import com.vault365.app.domain.model.ChallengeStatus
import com.vault365.app.domain.model.ChallengeSummary
import com.vault365.app.domain.model.DomainResult
import com.vault365.app.domain.model.ReminderSettings
import com.vault365.app.domain.model.SavingsChallenge
import com.vault365.app.domain.model.SavingsTransaction
import com.vault365.app.domain.model.ThemeMode
import com.vault365.app.domain.model.TransactionType
import com.vault365.app.domain.model.UserPreferences
import com.vault365.app.domain.repository.ChallengeRepository
import com.vault365.app.domain.repository.PreferencesRepository
import com.vault365.app.domain.repository.ReminderRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChallengeRepositoryImpl @Inject constructor(
    private val db: VaultDatabase,
    private val dataStore: AppPreferencesDataStore,
) : ChallengeRepository {

    private val writeMutex = Mutex()
    private val challengeDao = db.challengeDao()
    private val numberDao = db.numberDao()
    private val transactionDao = db.transactionDao()
    private val settingsDao = db.settingsDao()

    override fun observeAllChallenges(): Flow<List<SavingsChallenge>> =
        challengeDao.observeAllChallenges().map { list -> list.map { it.toDomain() } }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeActiveChallenge(): Flow<SavingsChallenge?> =
        combine(
            challengeDao.observeAllChallenges(),
            settingsDao.observeUserPreferences(),
            dataStore.activeChallengeId,
        ) { challenges, prefs, dsActiveId ->
            val targetId = dsActiveId ?: prefs?.activeChallengeId
            val matched = challenges.firstOrNull { it.id == targetId }
                ?: challenges.firstOrNull { it.status == ChallengeStatus.ACTIVE.name }
                ?: challenges.firstOrNull()
            matched?.toDomain()
        }

    override fun observeChallengeNumbers(challengeId: String): Flow<List<ChallengeNumber>> =
        numberDao.observeNumbersForChallenge(challengeId).map { list -> list.map { it.toDomain() } }

    override fun observeChallengeTransactions(challengeId: String): Flow<List<SavingsTransaction>> =
        transactionDao.observeTransactionsWithNumbers(challengeId).map { rows ->
            val reversalsByOriginal = rows
                .filter { it.transaction.type == TransactionType.REVERSAL.name && it.transaction.reversedTransactionId != null }
                .groupBy { it.transaction.reversedTransactionId!! }
                .mapValues { (_, list) -> list.flatMap { pojo -> pojo.numbers.map { it.numberValue } }.toSet() }

            rows.map { pojo ->
                val txId = pojo.transaction.transactionId
                pojo.toDomain(reversedNumbers = reversalsByOriginal[txId].orEmpty())
            }
        }

    override fun observeChallengeSettings(challengeId: String): Flow<ChallengeSettings> =
        settingsDao.observeChallengeSettings(challengeId).map { entity ->
            entity?.toDomain() ?: ChallengeSettings(challengeId = challengeId)
        }

    override fun observeAllChallengeSummaries(): Flow<List<ChallengeSummary>> =
        combine(
            observeAllChallenges(),
            numberDao.observeAllNumbers(),
        ) { challenges, allNumbers ->
            val grouped = allNumbers.groupBy { it.challengeId }
            challenges.map { ch ->
                val nums = grouped[ch.id].orEmpty().map { it.toDomain() }
                ChallengeSummary.fromNumbers(ch, nums)
            }
        }

    override suspend fun ensureInitialChallengeExists(): SavingsChallenge = writeMutex.withLock {
        val existing = challengeDao.getAllChallengesOnce()
        if (existing.isNotEmpty()) {
            val prefs = settingsDao.getUserPreferencesOnce()
            val active = existing.firstOrNull { it.id == prefs?.activeChallengeId } ?: existing.first()
            if (prefs == null) {
                settingsDao.upsertUserPreferences(
                    UserPreferencesEntity(
                        defaultCurrencyCode = active.currencyCode,
                        activeChallengeId = active.id,
                        updatedAtEpochMs = System.currentTimeMillis(),
                    )
                )
            }
            if (settingsDao.getReminderSettingsOnce() == null) {
                settingsDao.upsertReminderSettings(ReminderSettingsEntity())
            }
            dataStore.setActiveChallengeId(active.id)
            return@withLock active.toDomain()
        }

        val defaultCurrency = settingsDao.getUserPreferencesOnce()?.defaultCurrencyCode ?: "INR"
        val created = createChallengeInternal(
            title = "365 Days Money Saving Challenge",
            currencyCode = defaultCurrency,
            makeActive = true,
        )
        if (settingsDao.getReminderSettingsOnce() == null) {
            settingsDao.upsertReminderSettings(ReminderSettingsEntity())
        }
        created
    }

    override suspend fun createChallenge(
        title: String,
        currencyCode: String,
        makeActive: Boolean,
    ): DomainResult<SavingsChallenge> = writeMutex.withLock {
        if (!Iso4217CurrencyCatalog.isValidIso4217(currencyCode)) {
            return@withLock DomainResult.Error("Invalid ISO 4217 currency code: $currencyCode")
        }
        val created = createChallengeInternal(title, currencyCode.uppercase(), makeActive)
        DomainResult.Success(created)
    }

    private suspend fun createChallengeInternal(
        title: String,
        currencyCode: String,
        makeActive: Boolean,
    ): SavingsChallenge {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val entity = SavingsChallengeEntity(
            id = id,
            title = title.trim().ifBlank { "365 Days Money Saving Challenge" },
            currencyCode = currencyCode,
            isCurrencyLocked = false,
            status = ChallengeStatus.ACTIVE.name,
            createdAtEpochMs = now,
        )
        val entries = (1..365).map { number ->
            ChallengeNumberEntity(
                challengeId = id,
                numberValue = number,
                isPaid = false,
            )
        }
        db.withTransaction {
            challengeDao.insertChallenge(entity)
            numberDao.insertNumbers(entries)
            settingsDao.upsertChallengeSettings(ChallengeSettingsEntity(challengeId = id))
            val prefs = settingsDao.getUserPreferencesOnce() ?: UserPreferencesEntity()
            if (makeActive || prefs.activeChallengeId == null) {
                settingsDao.upsertUserPreferences(
                    prefs.copy(
                        activeChallengeId = id,
                        defaultCurrencyCode = currencyCode,
                        updatedAtEpochMs = now,
                    )
                )
            }
        }
        if (makeActive) {
            dataStore.setActiveChallengeId(id)
        }
        return entity.toDomain()
    }

    override suspend fun switchActiveChallenge(challengeId: String): DomainResult<Unit> = writeMutex.withLock {
        val challenge = challengeDao.getChallengeById(challengeId)
            ?: return@withLock DomainResult.Error("Challenge not found.")
        val now = System.currentTimeMillis()
        db.withTransaction {
            val prefs = settingsDao.getUserPreferencesOnce() ?: UserPreferencesEntity()
            settingsDao.upsertUserPreferences(
                prefs.copy(
                    activeChallengeId = challenge.id,
                    updatedAtEpochMs = now,
                )
            )
        }
        dataStore.setActiveChallengeId(challenge.id)
        DomainResult.Success(Unit)
    }

    override suspend fun archiveChallenge(challengeId: String): DomainResult<Unit> = writeMutex.withLock {
        val challenge = challengeDao.getChallengeById(challengeId)
            ?: return@withLock DomainResult.Error("Challenge not found.")
        if (challenge.status == ChallengeStatus.ARCHIVED.name) {
            return@withLock DomainResult.Success(Unit)
        }
        val now = System.currentTimeMillis()
        db.withTransaction {
            challengeDao.updateChallenge(
                challenge.copy(
                    status = ChallengeStatus.ARCHIVED.name,
                    archivedAtEpochMs = now,
                )
            )
        }
        DomainResult.Success(Unit)
    }

    override suspend fun reopenChallenge(challengeId: String): DomainResult<Unit> = writeMutex.withLock {
        val challenge = challengeDao.getChallengeById(challengeId)
            ?: return@withLock DomainResult.Error("Challenge not found.")
        val paidCount = numberDao.countPaidNumbers(challengeId)
        val restoredStatus = if (paidCount >= 365) ChallengeStatus.COMPLETED else ChallengeStatus.ACTIVE
        db.withTransaction {
            challengeDao.updateChallenge(
                challenge.copy(
                    status = restoredStatus.name,
                    archivedAtEpochMs = null,
                )
            )
            val prefs = settingsDao.getUserPreferencesOnce() ?: UserPreferencesEntity()
            settingsDao.upsertUserPreferences(
                prefs.copy(
                    activeChallengeId = challenge.id,
                    updatedAtEpochMs = System.currentTimeMillis(),
                )
            )
        }
        dataStore.setActiveChallengeId(challenge.id)
        DomainResult.Success(Unit)
    }

    override suspend fun deleteChallengePermanently(
        challengeId: String,
        allowAuditedPurge: Boolean,
    ): DomainResult<Unit> = writeMutex.withLock {
        val challenge = challengeDao.getChallengeById(challengeId)
            ?: return@withLock DomainResult.Error("Challenge not found.")
        val allChallenges = challengeDao.getAllChallengesOnce()
        if (allChallenges.size <= 1) {
            return@withLock DomainResult.Error("At least one challenge must remain. Create another challenge before deleting this one.")
        }
        val txCount = transactionDao.countTransactionsForChallenge(challengeId)
        if (txCount > 0 && !allowAuditedPurge) {
            return@withLock DomainResult.Error("This challenge has financial audit history. Archive it instead, or confirm permanent audit deletion.")
        }

        val nextActiveId = allChallenges.firstOrNull { it.id != challengeId && it.status != ChallengeStatus.ARCHIVED.name }?.id
            ?: allChallenges.first { it.id != challengeId }.id

        db.withTransaction {
            // Ordered purge respecting ON DELETE RESTRICT constraints
            transactionDao.deleteTransactionNumbersForChallenge(challengeId)
            numberDao.clearTransactionLinksForChallenge(challengeId)
            transactionDao.deleteTransactionsForChallenge(challengeId)
            numberDao.deleteNumbersForChallenge(challengeId)
            settingsDao.deleteChallengeSettings(challengeId)
            challengeDao.deleteChallengeById(challengeId)

            val prefs = settingsDao.getUserPreferencesOnce() ?: UserPreferencesEntity()
            if (prefs.activeChallengeId == challengeId) {
                settingsDao.upsertUserPreferences(
                    prefs.copy(
                        activeChallengeId = nextActiveId,
                        updatedAtEpochMs = System.currentTimeMillis(),
                    )
                )
            }
        }
        dataStore.setActiveChallengeId(nextActiveId)
        DomainResult.Success(Unit)
    }

    override suspend fun updateChallengeCurrencyBeforeFirstPayment(
        challengeId: String,
        newCurrencyCode: String,
    ): DomainResult<Unit> = writeMutex.withLock {
        val normalized = newCurrencyCode.trim().uppercase()
        if (!Iso4217CurrencyCatalog.isValidIso4217(normalized)) {
            return@withLock DomainResult.Error("Unsupported currency code: $newCurrencyCode")
        }
        val challenge = challengeDao.getChallengeById(challengeId)
            ?: return@withLock DomainResult.Error("Challenge not found.")
        val txCount = transactionDao.countTransactionsForChallenge(challengeId)
        if (challenge.isCurrencyLocked || txCount > 0) {
            return@withLock DomainResult.Error("Currency is locked after the first recorded payment. Start a new challenge to use $normalized.")
        }
        val updated = challengeDao.updateUnlockedCurrency(challengeId, normalized)
        if (updated == 0) {
            return@withLock DomainResult.Error("Currency could not be updated because payments already exist.")
        }
        val prefs = settingsDao.getUserPreferencesOnce() ?: UserPreferencesEntity()
        settingsDao.upsertUserPreferences(
            prefs.copy(defaultCurrencyCode = normalized, updatedAtEpochMs = System.currentTimeMillis())
        )
        DomainResult.Success(Unit)
    }

    override suspend fun updateChallengeSort(challengeId: String, sortOrder: BoardSortOrder) {
        writeMutex.withLock {
            val current = settingsDao.getAllChallengeSettingsOnce().firstOrNull { it.challengeId == challengeId }
                ?: ChallengeSettingsEntity(challengeId = challengeId)
            settingsDao.upsertChallengeSettings(current.copy(defaultSort = sortOrder.name))
        }
    }

    override suspend fun recordPayment(
        challengeId: String,
        selectedNumbers: List<Int>,
        note: String?,
        timestampEpochMs: Long,
    ): DomainResult<SavingsTransaction> = writeMutex.withLock {
        val distinct = selectedNumbers.distinct().sorted()
        if (distinct.isEmpty()) {
            return@withLock DomainResult.Error("No numbers selected.")
        }
        if (distinct.any { it !in 1..365 }) {
            return@withLock DomainResult.Error("All numbers must be between 1 and 365.")
        }

        val challenge = challengeDao.getChallengeById(challengeId)
            ?: return@withLock DomainResult.Error("Challenge not found.")
        if (challenge.status == ChallengeStatus.ARCHIVED.name) {
            return@withLock DomainResult.Error("Archived challenges are read-only. Reopen the challenge to record payments.")
        }

        val txId = UUID.randomUUID().toString()
        val totalUnits = distinct.sumOf { it.toLong() }

        return@withLock runCatching {
            db.withTransaction {
                val rows = numberDao.getNumbersByValues(challengeId, distinct)
                if (rows.size != distinct.size) {
                    throw IllegalStateException("One or more challenge numbers do not exist.")
                }
                val alreadyPaid = rows.filter { it.isPaid }.map { it.numberValue }
                if (alreadyPaid.isNotEmpty()) {
                    throw IllegalStateException("Already paid: ${alreadyPaid.joinToString(", ")}. Each number can be paid only once.")
                }

                val txEntity = SavingsTransactionEntity(
                    transactionId = txId,
                    challengeId = challengeId,
                    type = TransactionType.PAYMENT.name,
                    totalAmountUnits = totalUnits,
                    currencyCode = challenge.currencyCode,
                    timestampEpochMs = timestampEpochMs,
                    note = note?.trim()?.ifBlank { null },
                    reversedTransactionId = null,
                )
                transactionDao.insertTransaction(txEntity)

                val joinRows = rows.map { row ->
                    SavingsTransactionNumberEntity(
                        transactionId = txId,
                        challengeNumberId = row.id,
                        challengeId = challengeId,
                        numberValue = row.numberValue,
                    )
                }
                transactionDao.insertTransactionNumbers(joinRows)

                val updatedCount = numberDao.markNumbersPaidIfUnpaid(
                    challengeId = challengeId,
                    values = distinct,
                    paidAtEpochMs = timestampEpochMs,
                    transactionId = txId,
                )
                if (updatedCount != distinct.size) {
                    throw IllegalStateException("Concurrent update conflict: payment aborted atomically.")
                }

                challengeDao.lockCurrency(challengeId)
                val paidCount = numberDao.countPaidNumbers(challengeId)
                if (paidCount >= 365) {
                    val fresh = challengeDao.getChallengeById(challengeId)!!
                    challengeDao.updateChallenge(
                        fresh.copy(
                            status = ChallengeStatus.COMPLETED.name,
                            isCurrencyLocked = true,
                            completedAtEpochMs = timestampEpochMs,
                        )
                    )
                }

                SavingsTransaction(
                    transactionId = txId,
                    challengeId = challengeId,
                    type = TransactionType.PAYMENT,
                    numbers = distinct,
                    totalAmountUnits = totalUnits,
                    currencyCode = challenge.currencyCode,
                    timestampEpochMs = timestampEpochMs,
                    note = txEntity.note,
                )
            }
        }.fold(
            onSuccess = { DomainResult.Success(it) },
            onFailure = { DomainResult.Error(it.message ?: "Payment failed.") },
        )
    }

    override suspend fun reversePaymentNumbers(
        challengeId: String,
        originalTransactionId: String,
        numbersToReverse: List<Int>,
        reasonNote: String?,
        timestampEpochMs: Long,
    ): DomainResult<SavingsTransaction> = writeMutex.withLock {
        val distinct = numbersToReverse.distinct().sorted()
        if (distinct.isEmpty()) {
            return@withLock DomainResult.Error("Select at least one number to reverse.")
        }

        val challenge = challengeDao.getChallengeById(challengeId)
            ?: return@withLock DomainResult.Error("Challenge not found.")
        if (challenge.status == ChallengeStatus.ARCHIVED.name) {
            return@withLock DomainResult.Error("Reopen this archived challenge before making a reversal.")
        }

        val reversalTxId = UUID.randomUUID().toString()
        val reversalUnits = distinct.sumOf { it.toLong() }

        return@withLock runCatching {
            db.withTransaction {
                val original = transactionDao.getTransactionWithNumbers(originalTransactionId)
                    ?: throw IllegalStateException("Original payment transaction not found.")
                if (original.transaction.challengeId != challengeId) {
                    throw IllegalStateException("Transaction does not belong to the active challenge.")
                }
                if (original.transaction.type != TransactionType.PAYMENT.name) {
                    throw IllegalStateException("Only PAYMENT transactions can be reversed.")
                }

                val originalNumbers = original.numbers.map { it.numberValue }.toSet()
                val notInOriginal = distinct.filterNot { it in originalNumbers }
                if (notInOriginal.isNotEmpty()) {
                    throw IllegalStateException("Numbers ${notInOriginal.joinToString(", ")} do not belong to the original payment.")
                }

                val alreadyReversed = transactionDao
                    .getAlreadyReversedNumbersForTransaction(challengeId, originalTransactionId)
                    .toSet()
                val duplicateReversals = distinct.filter { it in alreadyReversed }
                if (duplicateReversals.isNotEmpty()) {
                    throw IllegalStateException("Already reversed: ${duplicateReversals.joinToString(", ")}.")
                }

                val currentRows = numberDao.getNumbersByValues(challengeId, distinct)
                val invalidState = currentRows.filter {
                    !it.isPaid || it.currentTransactionId != originalTransactionId
                }.map { it.numberValue }
                if (currentRows.size != distinct.size || invalidState.isNotEmpty()) {
                    throw IllegalStateException("Selected numbers are not currently paid against the original transaction.")
                }

                val reversalEntity = SavingsTransactionEntity(
                    transactionId = reversalTxId,
                    challengeId = challengeId,
                    type = TransactionType.REVERSAL.name,
                    totalAmountUnits = reversalUnits,
                    currencyCode = original.transaction.currencyCode,
                    timestampEpochMs = timestampEpochMs,
                    note = reasonNote?.trim()?.ifBlank { null } ?: "Reversal of payment ${originalTransactionId.take(8)}",
                    reversedTransactionId = originalTransactionId,
                )
                transactionDao.insertTransaction(reversalEntity)

                val joinRows = currentRows.map { row ->
                    SavingsTransactionNumberEntity(
                        transactionId = reversalTxId,
                        challengeNumberId = row.id,
                        challengeId = challengeId,
                        numberValue = row.numberValue,
                    )
                }
                transactionDao.insertTransactionNumbers(joinRows)

                val reverted = numberDao.markNumbersUnpaidIfMatchesTransaction(
                    challengeId = challengeId,
                    values = distinct,
                    expectedTransactionId = originalTransactionId,
                )
                if (reverted != distinct.size) {
                    throw IllegalStateException("Concurrent reversal conflict: operation aborted atomically.")
                }

                val fresh = challengeDao.getChallengeById(challengeId)!!
                if (fresh.status == ChallengeStatus.COMPLETED.name) {
                    challengeDao.updateChallenge(
                        fresh.copy(
                            status = ChallengeStatus.ACTIVE.name,
                            completedAtEpochMs = null,
                        )
                    )
                }

                SavingsTransaction(
                    transactionId = reversalTxId,
                    challengeId = challengeId,
                    type = TransactionType.REVERSAL,
                    numbers = distinct,
                    totalAmountUnits = reversalUnits,
                    currencyCode = original.transaction.currencyCode,
                    timestampEpochMs = timestampEpochMs,
                    note = reversalEntity.note,
                    reversedTransactionId = originalTransactionId,
                )
            }
        }.fold(
            onSuccess = { DomainResult.Success(it) },
            onFailure = { DomainResult.Error(it.message ?: "Reversal failed.") },
        )
    }

    override suspend fun updateTransactionNote(transactionId: String, note: String?): DomainResult<Unit> =
        writeMutex.withLock {
            val updated = transactionDao.updateTransactionNote(transactionId, note?.trim()?.ifBlank { null })
            if (updated == 0) DomainResult.Error("Transaction not found.")
            else DomainResult.Success(Unit)
        }
}

@Singleton
class ReminderRepositoryImpl @Inject constructor(
    private val db: VaultDatabase,
) : ReminderRepository {
    private val settingsDao = db.settingsDao()

    override fun observeReminderSettings(): Flow<ReminderSettings> =
        settingsDao.observeReminderSettings().map { entity ->
            entity?.toDomain() ?: ReminderSettings()
        }

    override suspend fun getReminderSettingsOnce(): ReminderSettings =
        settingsDao.getReminderSettingsOnce()?.toDomain() ?: ReminderSettings()

    override suspend fun updateReminderSchedule(enabled: Boolean, hour: Int, minute: Int): ReminderSettings {
        val current = settingsDao.getReminderSettingsOnce() ?: ReminderSettingsEntity()
        val updated = current.copy(
            enabled = enabled,
            hour = hour.coerceIn(0, 23),
            minute = minute.coerceIn(0, 59),
        )
        settingsDao.upsertReminderSettings(updated)
        return updated.toDomain()
    }

    override suspend fun markNotifiedToday(epochDay: Long, nextScheduledEpochMs: Long?) {
        val current = settingsDao.getReminderSettingsOnce() ?: ReminderSettingsEntity()
        settingsDao.upsertReminderSettings(
            current.copy(
                lastNotifiedEpochDay = epochDay,
                nextScheduledEpochMs = nextScheduledEpochMs,
            )
        )
    }

    override suspend fun updateNextScheduledTime(nextScheduledEpochMs: Long?) {
        val current = settingsDao.getReminderSettingsOnce() ?: ReminderSettingsEntity()
        settingsDao.upsertReminderSettings(current.copy(nextScheduledEpochMs = nextScheduledEpochMs))
    }
}

@Singleton
class PreferencesRepositoryImpl @Inject constructor(
    private val db: VaultDatabase,
    private val dataStore: AppPreferencesDataStore,
) : PreferencesRepository {
    private val settingsDao = db.settingsDao()

    override fun observeUserPreferences(): Flow<UserPreferences> =
        combine(
            settingsDao.observeUserPreferences(),
            dataStore.themeMode,
            dataStore.activeChallengeId,
        ) { entity, dsTheme, dsActive ->
            UserPreferences(
                defaultCurrencyCode = entity?.defaultCurrencyCode ?: "INR",
                themeMode = dsTheme,
                activeChallengeId = dsActive ?: entity?.activeChallengeId,
                updatedAtEpochMs = entity?.updatedAtEpochMs ?: 0L,
            )
        }

    override suspend fun updateThemeMode(themeMode: ThemeMode) {
        dataStore.setThemeMode(themeMode)
        val current = settingsDao.getUserPreferencesOnce() ?: UserPreferencesEntity()
        settingsDao.upsertUserPreferences(
            current.copy(themeMode = themeMode.name, updatedAtEpochMs = System.currentTimeMillis())
        )
    }

    override suspend fun updateDefaultCurrency(currencyCode: String) {
        val current = settingsDao.getUserPreferencesOnce() ?: UserPreferencesEntity()
        settingsDao.upsertUserPreferences(
            current.copy(defaultCurrencyCode = currencyCode.uppercase(), updatedAtEpochMs = System.currentTimeMillis())
        )
    }

    override suspend fun setActiveChallengeId(challengeId: String?) {
        dataStore.setActiveChallengeId(challengeId)
        val current = settingsDao.getUserPreferencesOnce() ?: UserPreferencesEntity()
        settingsDao.upsertUserPreferences(
            current.copy(activeChallengeId = challengeId, updatedAtEpochMs = System.currentTimeMillis())
        )
    }

    override suspend fun setNotificationPrompted(prompted: Boolean) =
        dataStore.setNotificationPrompted(prompted)

    override fun observeNotificationPrompted(): Flow<Boolean> =
        dataStore.notificationPrompted
}

internal fun SavingsChallengeEntity.toDomain() = SavingsChallenge(
    id = id,
    title = title,
    currencyCode = currencyCode,
    isCurrencyLocked = isCurrencyLocked,
    status = runCatching { ChallengeStatus.valueOf(status) }.getOrDefault(ChallengeStatus.ACTIVE),
    createdAtEpochMs = createdAtEpochMs,
    archivedAtEpochMs = archivedAtEpochMs,
    completedAtEpochMs = completedAtEpochMs,
)

internal fun ChallengeNumberEntity.toDomain() = ChallengeNumber(
    id = id,
    challengeId = challengeId,
    numberValue = numberValue,
    isPaid = isPaid,
    paidAtEpochMs = paidAtEpochMs,
    currentTransactionId = currentTransactionId,
)

internal fun TransactionWithNumbersPojo.toDomain(reversedNumbers: Set<Int>) = SavingsTransaction(
    transactionId = transaction.transactionId,
    challengeId = transaction.challengeId,
    type = runCatching { TransactionType.valueOf(transaction.type) }.getOrDefault(TransactionType.PAYMENT),
    numbers = numbers.map { it.numberValue }.sorted(),
    totalAmountUnits = transaction.totalAmountUnits,
    currencyCode = transaction.currencyCode,
    timestampEpochMs = transaction.timestampEpochMs,
    note = transaction.note,
    reversedTransactionId = transaction.reversedTransactionId,
    reversedNumbersSoFar = reversedNumbers,
)

internal fun ChallengeSettingsEntity.toDomain() = ChallengeSettings(
    challengeId = challengeId,
    defaultSort = runCatching { BoardSortOrder.valueOf(defaultSort) }.getOrDefault(BoardSortOrder.ASC),
    showPaidDates = showPaidDates,
)

internal fun ReminderSettingsEntity.toDomain() = ReminderSettings(
    enabled = enabled,
    hour = hour,
    minute = minute,
    lastNotifiedEpochDay = lastNotifiedEpochDay,
    nextScheduledEpochMs = nextScheduledEpochMs,
)
