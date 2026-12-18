package com.talhacloud.feature.files

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.ViewModel
import com.talhacloud.R
import com.talhacloud.domain.model.DriveConnectionState
import com.talhacloud.domain.usecase.ObserveDriveConnectionUseCase
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

enum class FilesCategory(@StringRes val labelRes: Int, val icon: ImageVector) {
    ALL(R.string.files_all, Icons.Rounded.GridView),
    PHOTOS(R.string.category_photos_title, Icons.Rounded.Image),
    VIDEOS(R.string.category_videos_title, Icons.Rounded.Videocam),
    DOCUMENTS(R.string.category_documents_title, Icons.Rounded.Description),
    CONTACTS(R.string.category_contacts_title, Icons.Rounded.Contacts),
    DOWNLOADS(R.string.category_downloads_title, Icons.Rounded.Download),
}

/** Extension point for Part 3/6: a file that exists in the cloud. */
data class CloudFileItem(
    val id: String,
    val name: String,
    val category: FilesCategory = FilesCategory.DOCUMENTS,
    val sizeBytes: Long? = null,
)

data class FilesUiState(
    val isLoading: Boolean = false,
    val query: String = "",
    val selectedCategory: FilesCategory = FilesCategory.ALL,
    val files: List<CloudFileItem> = emptyList(),
    val isDriveConnected: Boolean = false,
    /** Name of the Drive backup folder once it exists; null if not connected or not created yet. */
    val backupFolderName: String? = null,
    val needsAuthorization: Boolean = false,
) {
    /** Files after applying the category filter and search query. */
    val visibleFiles: List<CloudFileItem>
        get() = files.filter { file ->
            (selectedCategory == FilesCategory.ALL || file.category == selectedCategory) &&
                (query.isBlank() || file.name.contains(query.trim(), ignoreCase = true))
        }
}

/**
 * Part 3: shows the real Drive connection and backup-folder status. There is still no cloud file
 * listing (that arrives with the backup engine / restore parts), so the list stays empty: no fake files.
 */
@HiltViewModel
class FilesViewModel @Inject constructor(
    observeDriveConnection: ObserveDriveConnectionUseCase,
) : ViewModel() {
    private val local = MutableStateFlow(FilesUiState())

    val uiState: StateFlow<FilesUiState> = combine(local, observeDriveConnection()) { ui, connection ->
        ui.copy(
            isDriveConnected = connection is DriveConnectionState.Connected,
            backupFolderName = (connection as? DriveConnectionState.Connected)?.folder?.name,
            needsAuthorization = connection is DriveConnectionState.NeedsAuthorization,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FilesUiState())

    fun onQueryChanged(query: String) = local.update { it.copy(query = query) }
    fun onCategorySelected(category: FilesCategory) = local.update { it.copy(selectedCategory = category) }
}
