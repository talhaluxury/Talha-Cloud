package com.talhacloud.core.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.talhacloud.domain.model.BackupCategoryType
import com.talhacloud.domain.model.BackupMode
import com.talhacloud.domain.model.ThemePreference
import com.talhacloud.domain.model.UserSettings
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/** Reads and writes user settings in DataStore Preferences. Absent keys fall back to [UserSettings] defaults. */
@Singleton
class UserPreferencesDataSource @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val settings: Flow<UserSettings> = dataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { it.toSettings() }

    suspend fun setCategoryEnabled(type: BackupCategoryType, enabled: Boolean) {
        dataStore.edit { prefs ->
            val current = prefs.enabledCategories()
            prefs[Keys.CATEGORIES] = (if (enabled) current + type else current - type).map { it.name }.toSet()
        }
    }

    /** Writes auto-backup flag and backup mode together in one atomic edit. */
    suspend fun setAutoBackup(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.AUTO_BACKUP] = enabled
            prefs[Keys.BACKUP_MODE] = (if (enabled) BackupMode.AUTOMATIC else BackupMode.MANUAL).name
        }
    }

    suspend fun setWifiOnly(enabled: Boolean) {
        dataStore.edit { it[Keys.WIFI_ONLY] = enabled }
    }

    private fun Preferences.enabledCategories(): Set<BackupCategoryType> =
        this[Keys.CATEGORIES]?.mapNotNull { BackupCategoryType.fromName(it) }?.toSet()
            ?: UserSettings().enabledCategories

    private fun Preferences.toSettings(): UserSettings {
        val defaults = UserSettings()
        return UserSettings(
            enabledCategories = enabledCategories(),
            autoBackupEnabled = this[Keys.AUTO_BACKUP] ?: defaults.autoBackupEnabled,
            backupMode = BackupMode.fromName(this[Keys.BACKUP_MODE]),
            wifiOnly = this[Keys.WIFI_ONLY] ?: defaults.wifiOnly,
            theme = ThemePreference.fromName(this[Keys.THEME]),
        )
    }

    private object Keys {
        val CATEGORIES = stringSetPreferencesKey("backup_categories")
        val AUTO_BACKUP = booleanPreferencesKey("auto_backup_enabled")
        val BACKUP_MODE = stringPreferencesKey("backup_mode")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val THEME = stringPreferencesKey("theme")
    }
}
