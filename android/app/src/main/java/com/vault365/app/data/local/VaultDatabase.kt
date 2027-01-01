package com.vault365.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.vault365.app.data.local.dao.ChallengeDao
import com.vault365.app.data.local.dao.NumberDao
import com.vault365.app.data.local.dao.SettingsDao
import com.vault365.app.data.local.dao.TransactionDao
import com.vault365.app.data.local.entity.ChallengeNumberEntity
import com.vault365.app.data.local.entity.ChallengeSettingsEntity
import com.vault365.app.data.local.entity.ReminderSettingsEntity
import com.vault365.app.data.local.entity.SavingsChallengeEntity
import com.vault365.app.data.local.entity.SavingsTransactionEntity
import com.vault365.app.data.local.entity.SavingsTransactionNumberEntity
import com.vault365.app.data.local.entity.UserPreferencesEntity

@Database(
    entities = [
        SavingsChallengeEntity::class,
        ChallengeNumberEntity::class,
        SavingsTransactionEntity::class,
        SavingsTransactionNumberEntity::class,
        ChallengeSettingsEntity::class,
        ReminderSettingsEntity::class,
        UserPreferencesEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class VaultDatabase : RoomDatabase() {
    abstract fun challengeDao(): ChallengeDao
    abstract fun numberDao(): NumberDao
    abstract fun transactionDao(): TransactionDao
    abstract fun settingsDao(): SettingsDao
}

object VaultMigrations {
    // Registry prepared for schema v1 -> v2+ migrations without destructive fallback
    val ALL: Array<Migration> = arrayOf(
        object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Reserved additive migration hook for future versions
            }
        }
    )
}
