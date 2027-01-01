package com.vault365.app.di

import android.content.Context
import androidx.room.Room
import com.vault365.app.data.local.VaultDatabase
import com.vault365.app.data.local.VaultMigrations
import com.vault365.app.data.repository.BackupRepositoryImpl
import com.vault365.app.data.repository.ChallengeRepositoryImpl
import com.vault365.app.data.repository.PreferencesRepositoryImpl
import com.vault365.app.data.repository.ReminderRepositoryImpl
import com.vault365.app.domain.repository.BackupRepository
import com.vault365.app.domain.repository.ChallengeRepository
import com.vault365.app.domain.repository.PreferencesRepository
import com.vault365.app.domain.repository.ReminderRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideVaultDatabase(
        @ApplicationContext context: Context,
    ): VaultDatabase {
        return Room.databaseBuilder(
            context,
            VaultDatabase::class.java,
            "vault_365.db",
        )
            .addMigrations(*VaultMigrations.ALL)
            .build()
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindChallengeRepository(impl: ChallengeRepositoryImpl): ChallengeRepository

    @Binds
    @Singleton
    abstract fun bindReminderRepository(impl: ReminderRepositoryImpl): ReminderRepository

    @Binds
    @Singleton
    abstract fun bindPreferencesRepository(impl: PreferencesRepositoryImpl): PreferencesRepository

    @Binds
    @Singleton
    abstract fun bindBackupRepository(impl: BackupRepositoryImpl): BackupRepository
}
