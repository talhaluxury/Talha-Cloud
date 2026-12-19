package com.talhacloud.feature

import com.talhacloud.backup.FakePermissions
import com.talhacloud.domain.backup.BackupController
import com.talhacloud.domain.backup.BackupJobSummary
import com.talhacloud.domain.backup.BackupLibrary
import com.talhacloud.domain.backup.BackupPermissions
import com.talhacloud.domain.backup.BackupProgress
import com.talhacloud.domain.backup.BackupSource
import com.talhacloud.domain.backup.CategoryOverview
import com.talhacloud.domain.backup.HistoryEntry
import com.talhacloud.domain.backup.RefreshResult
import com.talhacloud.domain.backup.StartBackupResult
import com.talhacloud.domain.backup.TrackedFile
import com.talhacloud.domain.model.BackupCategoryType
import com.talhacloud.domain.model.BackupMode
import com.talhacloud.domain.usecase.ObserveDriveConnectionUseCase
import com.talhacloud.domain.usecase.ObserveUserSettingsUseCase
import com.talhacloud.domain.usecase.SetAutoBackupEnabledUseCase
import com.talhacloud.domain.usecase.SetCategoryEnabledUseCase
import com.talhacloud.feature.backup.BackupEffect
import com.talhacloud.feature.backup.BackupMessage
import com.talhacloud.feature.backup.BackupViewModel
import com.talhacloud.testutil.FakeDriveRepository
import com.talhacloud.testutil.FakeSettingsRepository
import com.talhacloud.testutil.MainDispatcherRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

private class FakeLibrary(private val settings: FakeSettingsRepository) : BackupLibrary {
    val refreshed = mutableListOf<BackupCategoryType>()
    override fun observeOverview(): Flow<List<CategoryOverview>> = settings.settings.let { s ->
        combine(s, flowOf(Unit)) { st, _ ->
            BackupCategoryType.entries.map { CategoryOverview(it, it in st.enabledCategories, null, 0, 0, 0, 0, 0, 0) }
        }
    }
    override fun observeFiles(category: BackupCategoryType): Flow<List<TrackedFile>> = flowOf(emptyList())
    override fun observeSources(category: BackupCategoryType): Flow<List<BackupSource>> = flowOf(emptyList())
    override fun observeFailed(): Flow<List<TrackedFile>> = flowOf(emptyList())
    override fun observeJobs(limit: Int): Flow<List<BackupJobSummary>> = flowOf(emptyList())
    override fun observeHistory(limit: Int): Flow<List<HistoryEntry>> = flowOf(emptyList())
    override suspend fun refresh(category: BackupCategoryType): RefreshResult { refreshed += category; return RefreshResult.Success }
    override suspend fun setExcluded(fileId: Long, excluded: Boolean) = Unit
    override suspend fun setAllExcluded(category: BackupCategoryType, excluded: Boolean) = Unit
    override suspend fun addSource(category: BackupCategoryType, uri: String, isTree: Boolean) = true
    override suspend fun removeSource(sourceId: Long) = Unit
}

private class FakeController : BackupController {
    override val progress: StateFlow<BackupProgress> = MutableStateFlow(BackupProgress())
    val started = mutableListOf<Set<BackupCategoryType>>()
    var result: StartBackupResult = StartBackupResult.Started
    override suspend fun start(categories: Set<BackupCategoryType>, onlyFailed: Boolean): StartBackupResult {
        started += categories
        return result
    }
    override fun pause() = Unit
    override fun resume() = Unit
    override fun cancel() = Unit
}

class BackupViewModelTest {
    @get:Rule val mainRule = MainDispatcherRule()

    private val settings = FakeSettingsRepository()
    private val library = FakeLibrary(settings)
    private val controller = FakeController()
    private val permissions = FakePermissions(sdkInt = 34)

    private fun viewModel() = BackupViewModel(
        library, controller, ObserveUserSettingsUseCase(settings), SetCategoryEnabledUseCase(settings),
        SetAutoBackupEnabledUseCase(settings), ObserveDriveConnectionUseCase(FakeDriveRepository()), permissions,
    )

    @Test
    fun initialState_sixEnabledCategories_manualMode_autoOff() = runTest {
        val state = viewModel().uiState.first { !it.isLoading }
        assertEquals(6, state.categories.size)
        assertTrue(state.categories.all { it.enabled })
        assertFalse(state.autoBackupEnabled)
        assertEquals(BackupMode.MANUAL, state.backupMode)
    }

    @Test
    fun toggleCategory_updatesState() = runTest {
        val vm = viewModel()
        vm.onCategoryToggled(BackupCategoryType.PHOTOS, false)
        val state = vm.uiState.first { s -> s.categories.any { it.type == BackupCategoryType.PHOTOS && !it.enabled } }
        assertEquals(5, state.categories.count { it.enabled })
    }

    @Test
    fun enablingContacts_withoutPermission_asksForReadContacts_andStaysOff() = runTest {
        val vm = viewModel()
        vm.onCategoryToggled(BackupCategoryType.CONTACTS, false)
        vm.uiState.first { s -> s.categories.any { it.type == BackupCategoryType.CONTACTS && !it.enabled } }
        vm.onCategoryToggled(BackupCategoryType.CONTACTS, true)
        val effect = vm.effects.first()
        assertEquals(BackupEffect.RequestPermissions(listOf(BackupPermissions.READ_CONTACTS)), effect)
        assertFalse(vm.uiState.value.categories.first { it.type == BackupCategoryType.CONTACTS }.enabled)
        vm.onPermissionResult()   // still not granted
        assertEquals(BackupMessage.CONTACTS_PERMISSION_DENIED, vm.uiState.first { it.message != null }.message)
    }

    @Test
    fun backup_requestsMissingPermission_beforeStarting() = runTest {
        val vm = viewModel()
        vm.onBackupCategory(BackupCategoryType.PHOTOS)
        val effect = vm.effects.first() as BackupEffect.RequestPermissions
        assertTrue(BackupPermissions.READ_MEDIA_IMAGES in effect.permissions)
        assertTrue(controller.started.isEmpty())
    }

    @Test
    fun backup_documents_needsNoPermission_andStartsEngine() = runTest {
        val vm = viewModel()
        vm.onBackupCategory(BackupCategoryType.DOCUMENTS)
        assertEquals(BackupMessage.STARTED, vm.uiState.first { it.message != null }.message)
        assertEquals(listOf(setOf(BackupCategoryType.DOCUMENTS)), controller.started)
    }

    @Test
    fun engineRefusal_isShownHonestly() = runTest {
        controller.result = StartBackupResult.NotConnected
        val vm = viewModel()
        vm.onBackupCategory(BackupCategoryType.DOCUMENTS)
        assertEquals(BackupMessage.NOT_CONNECTED, vm.uiState.first { it.message != null }.message)
    }
}
