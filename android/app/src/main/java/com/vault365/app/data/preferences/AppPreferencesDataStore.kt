package com.vault365.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.vault365.app.domain.model.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.vaultDataStore: DataStore<Preferences> by preferencesDataStore(name = "vault_365_prefs")

@Singleton
class AppPreferencesDataStore @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private object Keys {
        val ACTIVE_CHALLENGE_ID = stringPreferencesKey("active_challenge_id")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val NOTIFICATION_PROMPTED = booleanPreferencesKey("notification_prompted")
    }

    val activeChallengeId: Flow<String?> = context.vaultDataStore.data.map { prefs ->
        prefs[Keys.ACTIVE_CHALLENGE_ID]
    }

    val themeMode: Flow<ThemeMode> = context.vaultDataStore.data.map { prefs ->
        runCatching { ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.name) }
            .getOrDefault(ThemeMode.SYSTEM)
    }

    val notificationPrompted: Flow<Boolean> = context.vaultDataStore.data.map { prefs ->
        prefs[Keys.NOTIFICATION_PROMPTED] ?: false
    }

    suspend fun setActiveChallengeId(id: String?) {
        context.vaultDataStore.edit { prefs ->
            if (id == null) prefs.remove(Keys.ACTIVE_CHALLENGE_ID)
            else prefs[Keys.ACTIVE_CHALLENGE_ID] = id
        }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.vaultDataStore.edit { prefs ->
            prefs[Keys.THEME_MODE] = mode.name
        }
    }

    suspend fun setNotificationPrompted(prompted: Boolean) {
        context.vaultDataStore.edit { prefs ->
            prefs[Keys.NOTIFICATION_PROMPTED] = prompted
        }
    }
}
