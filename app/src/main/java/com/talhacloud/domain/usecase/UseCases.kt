package com.talhacloud.domain.usecase

import com.talhacloud.domain.model.AuthorizationOutcome
import com.talhacloud.domain.model.BackupCategoryInfo
import com.talhacloud.domain.model.BackupCategoryType
import com.talhacloud.domain.model.BackupRecord
import com.talhacloud.domain.model.ConsentResponse
import com.talhacloud.domain.model.DisconnectResult
import com.talhacloud.domain.model.DriveConnectionState
import com.talhacloud.domain.model.DriveStorageState
import com.talhacloud.domain.model.StartBackupResult
import com.talhacloud.domain.model.UserSettings
import com.talhacloud.domain.repository.BackupCategoryRepository
import com.talhacloud.domain.repository.BackupRecordRepository
import com.talhacloud.domain.repository.DriveRepository
import com.talhacloud.domain.repository.SettingsRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine

class ObserveUserSettingsUseCase @Inject constructor(private val repository: SettingsRepository) {
    operator fun invoke(): Flow<UserSettings> = repository.settings
}

/**
 * Always returns all six categories in display order. "Enabled" comes from user settings
 * (DataStore is the source of truth); last-backup time comes from Room.
 */
class ObserveBackupCategoriesUseCase @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val categoryRepository: BackupCategoryRepository,
) {
    operator fun invoke(): Flow<List<BackupCategoryInfo>> =
        combine(settingsRepository.settings, categoryRepository.observeCategories()) { settings, stored ->
            val lastBackup = stored.associate { it.type to it.lastBackupAt }
            BackupCategoryType.entries.map { type ->
                BackupCategoryInfo(
                    type = type,
                    enabled = type in settings.enabledCategories,
                    lastBackupAt = lastBackup[type],
                )
            }
        }
}

class SetCategoryEnabledUseCase @Inject constructor(private val repository: SettingsRepository) {
    suspend operator fun invoke(type: BackupCategoryType, enabled: Boolean) =
        repository.setCategoryEnabled(type, enabled)
}

class SetAutoBackupEnabledUseCase @Inject constructor(private val repository: SettingsRepository) {
    suspend operator fun invoke(enabled: Boolean) = repository.setAutoBackupEnabled(enabled)
}

class SetWifiOnlyUseCase @Inject constructor(private val repository: SettingsRepository) {
    suspend operator fun invoke(enabled: Boolean) = repository.setWifiOnly(enabled)
}

class ObserveRecentActivityUseCase @Inject constructor(private val repository: BackupRecordRepository) {
    operator fun invoke(limit: Int = 5): Flow<List<BackupRecord>> = repository.observeRecent(limit)
}

/**
 * Extension point for Part 4. Part 1 has no backup engine, so this honestly reports that
 * and never touches any files.
 */
class StartBackupUseCase @Inject constructor() {
    operator fun invoke(): StartBackupResult = StartBackupResult.EngineUnavailable
}

class ObserveDriveConnectionUseCase @Inject constructor(private val repository: DriveRepository) {
    operator fun invoke(): StateFlow<DriveConnectionState> = repository.connectionState
}

class ObserveDriveStorageUseCase @Inject constructor(private val repository: DriveRepository) {
    operator fun invoke(): StateFlow<DriveStorageState> = repository.storageState
}

class ConnectGoogleDriveUseCase @Inject constructor(private val repository: DriveRepository) {
    suspend operator fun invoke(): AuthorizationOutcome = repository.authorize()
}

class CompleteDriveAuthorizationUseCase @Inject constructor(private val repository: DriveRepository) {
    suspend operator fun invoke(response: ConsentResponse): AuthorizationOutcome = repository.completeAuthorization(response)
}

class RefreshDriveUseCase @Inject constructor(private val repository: DriveRepository) {
    suspend operator fun invoke() = repository.refresh()
}

class DisconnectGoogleDriveUseCase @Inject constructor(private val repository: DriveRepository) {
    suspend operator fun invoke(): DisconnectResult = repository.disconnect()
}
