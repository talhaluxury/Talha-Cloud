package com.talhacloud.domain

import com.talhacloud.domain.model.BackupCategoryType
import com.talhacloud.domain.model.BackupMode
import com.talhacloud.domain.model.ThemePreference
import com.talhacloud.domain.model.UserSettings
import com.talhacloud.domain.usecase.ObserveBackupCategoriesUseCase
import com.talhacloud.testutil.FakeBackupCategoryRepository
import com.talhacloud.testutil.FakeSettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCategoryDefaultsTest {
    @Test
    fun defaultSettings_matchPart1Requirements() {
        val s = UserSettings()
        assertEquals(6, s.enabledCategories.size)
        assertEquals(BackupCategoryType.entries.toSet(), s.enabledCategories)
        assertFalse(s.autoBackupEnabled)
        assertEquals(BackupMode.MANUAL, s.backupMode)
        assertTrue(s.wifiOnly)
        assertEquals(ThemePreference.DARK, s.theme)
    }

    @Test
    fun observeCategories_returnsAllSixEnabled_evenBeforeRoomIsSeeded() = runTest {
        val useCase = ObserveBackupCategoriesUseCase(FakeSettingsRepository(), FakeBackupCategoryRepository())
        val list = useCase().first()
        assertEquals(BackupCategoryType.entries, list.map { it.type })
        assertTrue(list.all { it.enabled })
        assertTrue(list.all { it.lastBackupAt == null })
    }

    @Test
    fun observeCategories_reflectsDisabledCategory() = runTest {
        val settings = FakeSettingsRepository()
        settings.setCategoryEnabled(BackupCategoryType.VIDEOS, false)
        val list = ObserveBackupCategoriesUseCase(settings, FakeBackupCategoryRepository())().first()
        assertFalse(list.first { it.type == BackupCategoryType.VIDEOS }.enabled)
        assertNull(list.first { it.type == BackupCategoryType.VIDEOS }.lastBackupAt)
    }
}
