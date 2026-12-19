package com.talhacloud.feature.backup

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.talhacloud.domain.backup.BackupController
import com.talhacloud.domain.backup.BackupJobSummary
import com.talhacloud.domain.backup.BackupLibrary
import com.talhacloud.domain.backup.BackupProgress
import com.talhacloud.domain.backup.BackupSource
import com.talhacloud.domain.backup.HistoryEntry
import com.talhacloud.domain.backup.StartBackupResult
import com.talhacloud.domain.backup.TrackedFile
import com.talhacloud.domain.model.BackupCategoryType
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// ---- File selection ---------------------------------------------------------------------------

data class FileSelectionUiState(
    val category: BackupCategoryType = BackupCategoryType.PHOTOS,
    val files: List<TrackedFile> = emptyList(),
    val sources: List<BackupSource> = emptyList(),
    val message: BackupMessage? = null,
    val sourceFailed: Boolean = false,
) {
    val selectedCount: Int get() = files.count { !it.excluded }
    val usesPicker: Boolean
        get() = category == BackupCategoryType.DOCUMENTS || category == BackupCategoryType.DOWNLOADS ||
            category == BackupCategoryType.SELECTED_FOLDERS
}

@HiltViewModel
class FileSelectionViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val library: BackupLibrary,
    private val controller: BackupController,
) : ViewModel() {

    val category: BackupCategoryType = savedStateHandle.get<String>("category")?.let { BackupCategoryType.fromName(it) } ?: BackupCategoryType.PHOTOS
    private val extra = MutableStateFlow(Pair<BackupMessage?, Boolean>(null, false))

    val uiState: StateFlow<FileSelectionUiState> = combine(
        library.observeFiles(category), library.observeSources(category), extra,
    ) { files, sources, (msg, failed) ->
        FileSelectionUiState(category, files, sources, msg, failed)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FileSelectionUiState(category))

    fun onShown() {
        viewModelScope.launch { library.refresh(category) }
    }

    fun onFileToggled(file: TrackedFile) {
        viewModelScope.launch { library.setExcluded(file.id, !file.excluded) }
    }

    fun onSelectAll(all: Boolean) {
        viewModelScope.launch { library.setAllExcluded(category, !all) }
    }

    fun onSourcesPicked(uris: List<String>, isTree: Boolean) {
        viewModelScope.launch {
            val ok = uris.map { library.addSource(category, it, isTree) }.all { it }
            extra.value = null to !ok
            library.refresh(category)
        }
    }

    fun onRemoveSource(id: Long) {
        viewModelScope.launch {
            library.removeSource(id)
            library.refresh(category)
        }
    }

    fun onBackup() {
        viewModelScope.launch {
            val msg = when (controller.start(setOf(category))) {
                StartBackupResult.Started -> BackupMessage.STARTED
                StartBackupResult.AlreadyRunning -> BackupMessage.ALREADY_RUNNING
                StartBackupResult.NothingSelected -> BackupMessage.NOTHING_SELECTED
                StartBackupResult.NotConnected -> BackupMessage.NOT_CONNECTED
                StartBackupResult.NoInternet -> BackupMessage.NO_INTERNET
                StartBackupResult.WifiOnlyBlocked -> BackupMessage.WIFI_ONLY
            }
            extra.value = msg to false
        }
    }

    fun onMessageShown() {
        extra.value = null to false
    }
}

// ---- Progress ---------------------------------------------------------------------------------

@HiltViewModel
class BackupProgressViewModel @Inject constructor(private val controller: BackupController) : ViewModel() {
    val progress: StateFlow<BackupProgress> = controller.progress
    fun onPause() = controller.pause()
    fun onResume() = controller.resume()
    fun onCancel() = controller.cancel()
    fun onRetryFailed() {
        viewModelScope.launch { controller.start(BackupCategoryType.entries.toSet(), onlyFailed = true) }
    }
}

// ---- History and failed -----------------------------------------------------------------------

data class HistoryUiState(val jobs: List<BackupJobSummary> = emptyList(), val entries: List<HistoryEntry> = emptyList())

@HiltViewModel
class BackupHistoryViewModel @Inject constructor(library: BackupLibrary) : ViewModel() {
    val uiState: StateFlow<HistoryUiState> = combine(library.observeJobs(20), library.observeHistory(300)) { jobs, entries ->
        HistoryUiState(jobs, entries)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())
}

@HiltViewModel
class FailedBackupsViewModel @Inject constructor(
    library: BackupLibrary,
    private val controller: BackupController,
) : ViewModel() {
    val files: StateFlow<List<TrackedFile>> = library.observeFailed()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val progress: StateFlow<BackupProgress> = controller.progress

    fun onRetryAll() {
        viewModelScope.launch { controller.start(BackupCategoryType.entries.toSet(), onlyFailed = true) }
    }
}
