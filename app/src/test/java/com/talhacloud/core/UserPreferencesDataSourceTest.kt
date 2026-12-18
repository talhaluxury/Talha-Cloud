package com.talhacloud.core

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.talhacloud.core.preferences.UserPreferencesDataSource
import com.talhacloud.domain.model.BackupCategoryType
import com.talhacloud.domain.model.BackupMode
import com.talhacloud.domain.model.UserSettings
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UserPreferencesDataSourceTest {
    @get:Rule val tmp = TemporaryFolder()
    private val scopes = mutableListOf<CoroutineScope>()

    @After fun tearDown() = scopes.forEach { it.cancel() }

    // DataStore requires the ".preferences_pb" extension.
    private fun dataSource(file: File): UserPreferencesDataSource {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob()).also { scopes += it }
        return UserPreferencesDataSource(PreferenceDataStoreFactory.create(scope = scope) { file })
    }

    @Test
    fun freshStore_returnsDefaults() = runTest {
        val settings = dataSource(File(tmp.root, "a.preferences_pb")).settings.first()
        assertEquals(UserSettings(), settings)
    }

    @Test
    fun changes_arePersistedToDisk() = runTest {
        val file = File(tmp.root, "b.preferences_pb")
        val writer = dataSource(file)
        writer.setCategoryEnabled(BackupCategoryType.VIDEOS, false)
        writer.setAutoBackup(true)
        writer.setWifiOnly(false)

        // A second DataStore over a copy of the file proves the data was written to disk
        // (two live DataStores for one file are not allowed in a process).
        val copy = File(tmp.root, "c.preferences_pb").also { file.copyTo(it) }
        val restored = dataSource(copy).settings.first()

        assertFalse(BackupCategoryType.VIDEOS in restored.enabledCategories)
        assertEquals(5, restored.enabledCategories.size)
        assertTrue(restored.autoBackupEnabled)
        assertEquals(BackupMode.AUTOMATIC, restored.backupMode)
        assertFalse(restored.wifiOnly)
    }

    @Test
    fun disablingAllCategories_isRemembered() = runTest {
        val ds = dataSource(File(tmp.root, "d.preferences_pb"))
        BackupCategoryType.entries.forEach { ds.setCategoryEnabled(it, false) }
        assertTrue(ds.settings.first().enabledCategories.isEmpty())
    }
}
