package com.talhacloud.data.remote

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.talhacloud.domain.model.DriveAccount
import com.talhacloud.domain.model.DriveFolder
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first

/** Saved connection details. Contains no tokens. */
data class StoredDriveSession(val account: DriveAccount?, val folder: DriveFolder?) {
    val isEmpty: Boolean get() = account == null && folder == null
}

interface DriveSessionStore {
    suspend fun read(): StoredDriveSession
    suspend fun saveAccount(account: DriveAccount)
    suspend fun saveFolder(folder: DriveFolder)
    suspend fun clear()
}

/** Stores the Google account email/name and backup folder id in DataStore. Never tokens, never Room. */
@Singleton
class DataStoreDriveSessionStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : DriveSessionStore {

    override suspend fun read(): StoredDriveSession {
        val prefs = dataStore.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }.first()
        val email = prefs[EMAIL]
        val name = prefs[NAME]
        val folderId = prefs[FOLDER_ID]
        return StoredDriveSession(
            account = if (email != null || name != null || folderId != null) DriveAccount(email, name) else null,
            folder = folderId?.let { DriveFolder(it, prefs[FOLDER_NAME] ?: "") },
        )
    }

    override suspend fun saveAccount(account: DriveAccount) {
        dataStore.edit { prefs ->
            val email = account.email
            val name = account.displayName
            if (email != null) prefs[EMAIL] = email else prefs.remove(EMAIL)
            if (name != null) prefs[NAME] = name else prefs.remove(NAME)
        }
    }

    override suspend fun saveFolder(folder: DriveFolder) {
        dataStore.edit {
            it[FOLDER_ID] = folder.id
            it[FOLDER_NAME] = folder.name
        }
    }

    override suspend fun clear() {
        dataStore.edit {
            it.remove(EMAIL)
            it.remove(NAME)
            it.remove(FOLDER_ID)
            it.remove(FOLDER_NAME)
        }
    }

    private companion object {
        val EMAIL = stringPreferencesKey("drive_account_email")
        val NAME = stringPreferencesKey("drive_account_name")
        val FOLDER_ID = stringPreferencesKey("drive_folder_id")
        val FOLDER_NAME = stringPreferencesKey("drive_folder_name")
    }
}
