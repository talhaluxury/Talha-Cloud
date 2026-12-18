package com.talhacloud.data.repository

import com.talhacloud.core.database.dao.BackupCategoryDao
import com.talhacloud.core.database.dao.BackupRecordDao
import com.talhacloud.core.database.entity.BackupCategoryEntity
import com.talhacloud.core.preferences.UserPreferencesDataSource
import com.talhacloud.data.local.toDomain
import com.talhacloud.data.local.toEntity
import com.talhacloud.domain.model.BackupCategoryInfo
import com.talhacloud.domain.model.BackupCategoryType
import com.talhacloud.domain.model.BackupRecord
import com.talhacloud.domain.model.UserSettings
import com.talhacloud.domain.repository.BackupCategoryRepository
import com.talhacloud.domain.repository.BackupRecordRepository
import com.talhacloud.domain.repository.SettingsRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val dataSource: UserPreferencesDataSource,
) : SettingsRepository {
    override val settings: Flow<UserSettings> = dataSource.settings
    override suspend fun setCategoryEnabled(type: BackupCategoryType, enabled: Boolean) =
        dataSource.setCategoryEnabled(type, enabled)

    override suspend fun setAutoBackupEnabled(enabled: Boolean) = dataSource.setAutoBackup(enabled)
    override suspend fun setWifiOnly(enabled: Boolean) = dataSource.setWifiOnly(enabled)
}

@Singleton
class BackupRecordRepositoryImpl @Inject constructor(
    private val dao: BackupRecordDao,
) : BackupRecordRepository {
    override fun observeAll(): Flow<List<BackupRecord>> = dao.observeAll().map { list -> list.map { it.toDomain() } }
    override fun observeRecent(limit: Int): Flow<List<BackupRecord>> =
        dao.observeRecent(limit).map { list -> list.map { it.toDomain() } }

    override suspend fun save(record: BackupRecord): Long = dao.insert(record.toEntity())
    override suspend fun delete(id: Long) {
        dao.deleteById(id)
    }
}

@Singleton
class BackupCategoryRepositoryImpl @Inject constructor(
    private val dao: BackupCategoryDao,
) : BackupCategoryRepository {
    override fun observeCategories(): Flow<List<BackupCategoryInfo>> =
        dao.observeAll().map { list -> list.mapNotNull { it.toDomain() } }

    override suspend fun seedDefaults() {
        BackupCategoryType.entries.forEach {
            dao.insertIgnore(BackupCategoryEntity(categoryName = it.name, enabled = true, lastBackupAt = null))
        }
    }

    override suspend fun setLastBackupAt(type: BackupCategoryType, timestamp: Long?) {
        dao.setLastBackupAt(type.name, timestamp)
    }
}
