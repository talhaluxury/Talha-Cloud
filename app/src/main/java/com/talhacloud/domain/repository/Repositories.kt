package com.talhacloud.domain.repository

import com.talhacloud.domain.model.BackupCategoryInfo
import com.talhacloud.domain.model.BackupCategoryType
import com.talhacloud.domain.model.BackupRecord
import com.talhacloud.domain.model.UserSettings
import com.talhacloud.domain.model.AuthorizationOutcome
import com.talhacloud.domain.model.ConsentResponse
import com.talhacloud.domain.model.DisconnectResult
import com.talhacloud.domain.model.DriveConnectionState
import com.talhacloud.domain.model.DriveStorageState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface SettingsRepository {
    val settings: Flow<UserSettings>
    suspend fun setCategoryEnabled(type: BackupCategoryType, enabled: Boolean)

    /** Also keeps backup mode in sync (AUTOMATIC when enabled, MANUAL otherwise). */
    suspend fun setAutoBackupEnabled(enabled: Boolean)
    suspend fun setWifiOnly(enabled: Boolean)
}

interface BackupRecordRepository {
    fun observeAll(): Flow<List<BackupRecord>>
    fun observeRecent(limit: Int): Flow<List<BackupRecord>>
    suspend fun save(record: BackupRecord): Long
    suspend fun delete(id: Long)
}

interface BackupCategoryRepository {
    fun observeCategories(): Flow<List<BackupCategoryInfo>>
    suspend fun seedDefaults()
    suspend fun setLastBackupAt(type: BackupCategoryType, timestamp: Long?)
}

interface DriveRepository {
    val connectionState: StateFlow<DriveConnectionState>
    val storageState: StateFlow<DriveStorageState>

    /** Starts authorization. Either succeeds silently, or returns [AuthorizationOutcome.ConsentRequired]. */
    suspend fun authorize(): AuthorizationOutcome

    /** Finishes a consent screen started after [AuthorizationOutcome.ConsentRequired]. */
    suspend fun completeAuthorization(response: ConsentResponse): AuthorizationOutcome

    /** Re-verifies saved connection details, quota and folder. Never shows UI. */
    suspend fun refresh()

    /** Revokes where possible and clears local account/folder data. Never deletes Drive files. */
    suspend fun disconnect(): DisconnectResult
}
