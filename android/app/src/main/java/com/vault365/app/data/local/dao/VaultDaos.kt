package com.vault365.app.data.local.dao

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import com.vault365.app.data.local.entity.ChallengeNumberEntity
import com.vault365.app.data.local.entity.ChallengeSettingsEntity
import com.vault365.app.data.local.entity.ReminderSettingsEntity
import com.vault365.app.data.local.entity.SavingsChallengeEntity
import com.vault365.app.data.local.entity.SavingsTransactionEntity
import com.vault365.app.data.local.entity.SavingsTransactionNumberEntity
import com.vault365.app.data.local.entity.UserPreferencesEntity
import kotlinx.coroutines.flow.Flow

data class TransactionWithNumbersPojo(
    @Embedded val transaction: SavingsTransactionEntity,
    @Relation(
        parentColumn = "transactionId",
        entityColumn = "transactionId",
    )
    val numbers: List<SavingsTransactionNumberEntity>,
)

@Dao
interface ChallengeDao {
    @Query("SELECT * FROM savings_challenges ORDER BY createdAtEpochMs DESC")
    fun observeAllChallenges(): Flow<List<SavingsChallengeEntity>>

    @Query("SELECT * FROM savings_challenges ORDER BY createdAtEpochMs DESC")
    suspend fun getAllChallengesOnce(): List<SavingsChallengeEntity>

    @Query("SELECT * FROM savings_challenges WHERE id = :challengeId LIMIT 1")
    fun observeChallenge(challengeId: String): Flow<SavingsChallengeEntity?>

    @Query("SELECT * FROM savings_challenges WHERE id = :challengeId LIMIT 1")
    suspend fun getChallengeById(challengeId: String): SavingsChallengeEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertChallenge(challenge: SavingsChallengeEntity)

    @Update
    suspend fun updateChallenge(challenge: SavingsChallengeEntity)

    @Query("UPDATE savings_challenges SET isCurrencyLocked = 1 WHERE id = :challengeId")
    suspend fun lockCurrency(challengeId: String)

    @Query("UPDATE savings_challenges SET currencyCode = :currencyCode WHERE id = :challengeId AND isCurrencyLocked = 0")
    suspend fun updateUnlockedCurrency(challengeId: String, currencyCode: String): Int

    @Query("DELETE FROM savings_challenges WHERE id = :challengeId")
    suspend fun deleteChallengeById(challengeId: String)

    @Query("DELETE FROM savings_challenges")
    suspend fun deleteAllChallenges()
}

@Dao
interface NumberDao {
    @Query("SELECT * FROM challenge_numbers WHERE challengeId = :challengeId ORDER BY numberValue ASC")
    fun observeNumbersForChallenge(challengeId: String): Flow<List<ChallengeNumberEntity>>

    @Query("SELECT * FROM challenge_numbers ORDER BY challengeId, numberValue ASC")
    fun observeAllNumbers(): Flow<List<ChallengeNumberEntity>>

    @Query("SELECT * FROM challenge_numbers WHERE challengeId = :challengeId ORDER BY numberValue ASC")
    suspend fun getNumbersForChallengeOnce(challengeId: String): List<ChallengeNumberEntity>

    @Query("SELECT * FROM challenge_numbers WHERE challengeId = :challengeId AND numberValue IN (:values)")
    suspend fun getNumbersByValues(challengeId: String, values: List<Int>): List<ChallengeNumberEntity>

    @Query("SELECT COUNT(*) FROM challenge_numbers WHERE challengeId = :challengeId AND isPaid = 1")
    suspend fun countPaidNumbers(challengeId: String): Int

    @Query("SELECT numberValue FROM challenge_numbers WHERE challengeId = :challengeId AND isPaid = 0 ORDER BY numberValue ASC LIMIT 1")
    suspend fun getLowestUnpaidNumber(challengeId: String): Int?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertNumbers(numbers: List<ChallengeNumberEntity>)

    @Query(
        """
        UPDATE challenge_numbers
        SET isPaid = 1, paidAtEpochMs = :paidAtEpochMs, currentTransactionId = :transactionId
        WHERE challengeId = :challengeId AND numberValue IN (:values) AND isPaid = 0
        """
    )
    suspend fun markNumbersPaidIfUnpaid(
        challengeId: String,
        values: List<Int>,
        paidAtEpochMs: Long,
        transactionId: String,
    ): Int

    @Query(
        """
        UPDATE challenge_numbers
        SET isPaid = 0, paidAtEpochMs = NULL, currentTransactionId = NULL
        WHERE challengeId = :challengeId AND numberValue IN (:values) AND isPaid = 1 AND currentTransactionId = :expectedTransactionId
        """
    )
    suspend fun markNumbersUnpaidIfMatchesTransaction(
        challengeId: String,
        values: List<Int>,
        expectedTransactionId: String,
    ): Int

    @Query("UPDATE challenge_numbers SET currentTransactionId = NULL WHERE challengeId = :challengeId")
    suspend fun clearTransactionLinksForChallenge(challengeId: String)

    @Query("DELETE FROM challenge_numbers WHERE challengeId = :challengeId")
    suspend fun deleteNumbersForChallenge(challengeId: String)

    @Query("DELETE FROM challenge_numbers")
    suspend fun deleteAllNumbers()
}

@Dao
interface TransactionDao {
    @Transaction
    @Query("SELECT * FROM savings_transactions WHERE challengeId = :challengeId ORDER BY timestampEpochMs DESC")
    fun observeTransactionsWithNumbers(challengeId: String): Flow<List<TransactionWithNumbersPojo>>

    @Transaction
    @Query("SELECT * FROM savings_transactions ORDER BY timestampEpochMs DESC")
    suspend fun getAllTransactionsWithNumbersOnce(): List<TransactionWithNumbersPojo>

    @Transaction
    @Query("SELECT * FROM savings_transactions WHERE transactionId = :transactionId LIMIT 1")
    suspend fun getTransactionWithNumbers(transactionId: String): TransactionWithNumbersPojo?

    @Query("SELECT COUNT(*) FROM savings_transactions WHERE challengeId = :challengeId")
    suspend fun countTransactionsForChallenge(challengeId: String): Int

    @Query(
        """
        SELECT stn.numberValue
        FROM savings_transaction_numbers stn
        INNER JOIN savings_transactions st ON st.transactionId = stn.transactionId
        WHERE st.challengeId = :challengeId
          AND st.type = 'REVERSAL'
          AND st.reversedTransactionId = :originalTransactionId
        """
    )
    suspend fun getAlreadyReversedNumbersForTransaction(
        challengeId: String,
        originalTransactionId: String,
    ): List<Int>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransaction(transaction: SavingsTransactionEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransactionNumbers(links: List<SavingsTransactionNumberEntity>)

    @Query("UPDATE savings_transactions SET note = :note WHERE transactionId = :transactionId")
    suspend fun updateTransactionNote(transactionId: String, note: String?): Int

    @Query("DELETE FROM savings_transaction_numbers WHERE challengeId = :challengeId")
    suspend fun deleteTransactionNumbersForChallenge(challengeId: String)

    @Query("DELETE FROM savings_transactions WHERE challengeId = :challengeId")
    suspend fun deleteTransactionsForChallenge(challengeId: String)

    @Query("DELETE FROM savings_transaction_numbers")
    suspend fun deleteAllTransactionNumbers()

    @Query("DELETE FROM savings_transactions")
    suspend fun deleteAllTransactions()
}

@Dao
interface SettingsDao {
    @Query("SELECT * FROM challenge_settings WHERE challengeId = :challengeId LIMIT 1")
    fun observeChallengeSettings(challengeId: String): Flow<ChallengeSettingsEntity?>

    @Query("SELECT * FROM challenge_settings")
    suspend fun getAllChallengeSettingsOnce(): List<ChallengeSettingsEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChallengeSettings(settings: ChallengeSettingsEntity)

    @Query("DELETE FROM challenge_settings WHERE challengeId = :challengeId")
    suspend fun deleteChallengeSettings(challengeId: String)

    @Query("DELETE FROM challenge_settings")
    suspend fun deleteAllChallengeSettings()

    @Query("SELECT * FROM reminder_settings WHERE id = 1 LIMIT 1")
    fun observeReminderSettings(): Flow<ReminderSettingsEntity?>

    @Query("SELECT * FROM reminder_settings WHERE id = 1 LIMIT 1")
    suspend fun getReminderSettingsOnce(): ReminderSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReminderSettings(settings: ReminderSettingsEntity)

    @Query("SELECT * FROM user_preferences WHERE id = 1 LIMIT 1")
    fun observeUserPreferences(): Flow<UserPreferencesEntity?>

    @Query("SELECT * FROM user_preferences WHERE id = 1 LIMIT 1")
    suspend fun getUserPreferencesOnce(): UserPreferencesEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUserPreferences(prefs: UserPreferencesEntity)
}
