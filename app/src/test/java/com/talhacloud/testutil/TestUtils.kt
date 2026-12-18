package com.talhacloud.testutil

import com.talhacloud.domain.model.BackupCategoryInfo
import com.talhacloud.domain.model.BackupCategoryType
import com.talhacloud.domain.model.BackupRecord
import com.talhacloud.domain.model.BackupMode
import com.talhacloud.domain.model.UserSettings
import com.talhacloud.domain.repository.BackupCategoryRepository
import com.talhacloud.domain.repository.BackupRecordRepository
import com.talhacloud.domain.repository.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(private val dispatcher: TestDispatcher = UnconfinedTestDispatcher()) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(dispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}

class FakeSettingsRepository(initial: UserSettings = UserSettings()) : SettingsRepository {
    private val state = MutableStateFlow(initial)
    override val settings: Flow<UserSettings> = state

    override suspend fun setCategoryEnabled(type: BackupCategoryType, enabled: Boolean) =
        state.update { it.copy(enabledCategories = if (enabled) it.enabledCategories + type else it.enabledCategories - type) }

    override suspend fun setAutoBackupEnabled(enabled: Boolean) =
        state.update { it.copy(autoBackupEnabled = enabled, backupMode = if (enabled) BackupMode.AUTOMATIC else BackupMode.MANUAL) }

    override suspend fun setWifiOnly(enabled: Boolean) = state.update { it.copy(wifiOnly = enabled) }
}

class FakeBackupCategoryRepository : BackupCategoryRepository {
    val rows = MutableStateFlow<List<BackupCategoryInfo>>(emptyList())
    override fun observeCategories(): Flow<List<BackupCategoryInfo>> = rows
    override suspend fun seedDefaults() {
        rows.value = BackupCategoryType.entries.map { BackupCategoryInfo(it, true, null) }
    }

    override suspend fun setLastBackupAt(type: BackupCategoryType, timestamp: Long?) =
        rows.update { list -> list.map { if (it.type == type) it.copy(lastBackupAt = timestamp) else it } }
}

class FakeBackupRecordRepository : BackupRecordRepository {
    private val records = MutableStateFlow<List<BackupRecord>>(emptyList())
    override fun observeAll(): Flow<List<BackupRecord>> = records
    override fun observeRecent(limit: Int): Flow<List<BackupRecord>> = records.map { it.take(limit) }
    override suspend fun save(record: BackupRecord): Long {
        records.update { it + record }
        return record.id
    }

    override suspend fun delete(id: Long) = records.update { list -> list.filterNot { it.id == id } }
}
