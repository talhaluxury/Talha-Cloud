package com.talhacloud.feature

import com.talhacloud.domain.model.BackupCategoryType
import com.talhacloud.domain.model.BackupMode
import com.talhacloud.domain.usecase.ObserveBackupCategoriesUseCase
import com.talhacloud.domain.usecase.ObserveUserSettingsUseCase
import com.talhacloud.domain.usecase.SetAutoBackupEnabledUseCase
import com.talhacloud.domain.usecase.SetCategoryEnabledUseCase
import com.talhacloud.domain.usecase.StartBackupUseCase
import com.talhacloud.feature.backup.BackupMessage
import com.talhacloud.feature.backup.BackupViewModel
import com.talhacloud.testutil.FakeBackupCategoryRepository
import com.talhacloud.testutil.FakeSettingsRepository
import com.talhacloud.testutil.MainDispatcherRule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class BackupViewModelTest {
    @get:Rule val mainRule = MainDispatcherRule()

    private fun viewModel(): BackupViewModel {
        val settings = FakeSettingsRepository()
        return BackupViewModel(
            ObserveUserSettingsUseCase(settings),
            ObserveBackupCategoriesUseCase(settings, FakeBackupCategoryRepository()),
            SetCategoryEnabledUseCase(settings),
            SetAutoBackupEnabledUseCase(settings),
            StartBackupUseCase(),
        )
    }

    @Test
    fun initialState_sixEnabledCategories_manualMode_autoOff() = runTest {
        val state = viewModel().uiState.first { !it.isLoading }
        assertEquals(6, state.categories.size)
        assertTrue(state.categories.all { it.enabled })
        assertFalse(state.autoBackupEnabled)
        assertEquals(BackupMode.MANUAL, state.backupMode)
    }

    @Test
    fun startBackup_reportsEngineUnavailable_notSuccess() = runTest {
        val vm = viewModel()
        vm.onStartBackupClicked()
        val state = vm.uiState.first { it.message != null }
        assertEquals(BackupMessage.ENGINE_UNAVAILABLE, state.message)
    }

    @Test
    fun toggleCategory_updatesState() = runTest {
        val vm = viewModel()
        vm.onCategoryToggled(BackupCategoryType.PHOTOS, false)
        val state = vm.uiState.first { s -> s.categories.any { it.type == BackupCategoryType.PHOTOS && !it.enabled } }
        assertEquals(5, state.categories.count { it.enabled })
    }

    @Test
    fun enablingAutoBackup_switchesModeAndShowsHonestMessage() = runTest {
        val vm = viewModel()
        vm.onAutoBackupToggled(true)
        val state = vm.uiState.first { it.autoBackupEnabled }
        assertEquals(BackupMode.AUTOMATIC, state.backupMode)
        assertEquals(BackupMessage.AUTO_BACKUP_SAVED, state.message)
    }
}
