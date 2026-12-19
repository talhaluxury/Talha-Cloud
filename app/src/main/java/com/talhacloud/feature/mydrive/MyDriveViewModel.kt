package com.talhacloud.feature.mydrive

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.talhacloud.data.mydrive.ThumbnailLoader
import com.talhacloud.domain.model.ConsentRequest
import com.talhacloud.domain.model.ConsentResponse
import com.talhacloud.domain.mydrive.DriveItem
import com.talhacloud.domain.mydrive.MyDriveAuthOutcome
import com.talhacloud.domain.mydrive.MyDriveError
import com.talhacloud.domain.mydrive.MyDriveRepository
import com.talhacloud.domain.mydrive.MyDriveResult
import com.talhacloud.domain.mydrive.MyDriveSort
import com.talhacloud.domain.mydrive.PreviewFile
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MyDriveAccess { CHECKING, NOT_ALLOWED, ALLOWED }

data class Crumb(val id: String, val name: String)

data class PreviewUi(val item: DriveItem, val isLoading: Boolean = true, val file: PreviewFile? = null, val error: MyDriveError? = null)

data class DownloadUi(val fileName: String, val bytes: Long, val total: Long?)

enum class MyDriveMessage { DOWNLOADED, NO_PREVIEW, CANCELLED, DENIED, AUTH_FAILED }

data class MyDriveUiState(
    val access: MyDriveAccess = MyDriveAccess.CHECKING,
    val account: String? = null,
    val path: List<Crumb> = listOf(Crumb(ROOT_ID, "")),
    val items: List<DriveItem> = emptyList(),
    val nextPageToken: String? = null,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val query: String = "",
    val sort: MyDriveSort = MyDriveSort.NAME,
    val error: MyDriveError? = null,
    val preview: PreviewUi? = null,
    val download: DownloadUi? = null,
    val message: MyDriveMessage? = null,
) {
    val currentFolderId: String get() = path.last().id
    val isSearching: Boolean get() = query.isNotBlank()
}

const val ROOT_ID = "root"

sealed interface MyDriveEffect {
    data class LaunchConsent(val request: ConsentRequest) : MyDriveEffect
    data class PickDestination(val fileName: String, val mimeType: String) : MyDriveEffect
}

@HiltViewModel
class MyDriveViewModel @Inject constructor(
    private val repository: MyDriveRepository,
    private val thumbnails: ThumbnailLoader,
) : ViewModel() {

    private val _state = MutableStateFlow(MyDriveUiState())
    val uiState: StateFlow<MyDriveUiState> = _state.asStateFlow()

    private val effectChannel = Channel<MyDriveEffect>(Channel.BUFFERED)
    val effects = effectChannel.receiveAsFlow()

    private var listJob: Job? = null
    private var searchJob: Job? = null
    private var previewJob: Job? = null
    private var pendingDownload: DriveItem? = null

    init {
        viewModelScope.launch {
            if (repository.isEnabled()) checkAccess() else _state.update { it.copy(access = MyDriveAccess.NOT_ALLOWED) }
        }
    }

    private suspend fun checkAccess() {
        _state.update { it.copy(access = MyDriveAccess.CHECKING, error = null) }
        when (val r = repository.checkAccess()) {
            is MyDriveResult.Success -> {
                _state.update { it.copy(access = MyDriveAccess.ALLOWED, account = r.value) }
                reload()
            }
            is MyDriveResult.Failure -> when (r.error) {
                MyDriveError.NOT_AUTHORIZED, MyDriveError.AUTH_EXPIRED ->
                    _state.update { it.copy(access = MyDriveAccess.NOT_ALLOWED, error = r.error) }
                else -> {
                    _state.update { it.copy(access = MyDriveAccess.ALLOWED, error = r.error) }
                }
            }
        }
    }

    // ---- Authorization (only ever started by a tap) ---------------------------------------------

    fun onAllowClicked() {
        viewModelScope.launch { handleAuth(repository.authorize()) }
    }

    fun onConsentResult(response: ConsentResponse) {
        viewModelScope.launch { handleAuth(repository.completeAuthorization(response)) }
    }

    private suspend fun handleAuth(outcome: MyDriveAuthOutcome) {
        when (outcome) {
            MyDriveAuthOutcome.Granted -> checkAccess()
            is MyDriveAuthOutcome.ConsentRequired -> effectChannel.send(MyDriveEffect.LaunchConsent(outcome.request))
            MyDriveAuthOutcome.Cancelled -> _state.update { it.copy(message = MyDriveMessage.CANCELLED) }
            MyDriveAuthOutcome.Denied -> _state.update { it.copy(message = MyDriveMessage.DENIED) }
            is MyDriveAuthOutcome.Failed -> _state.update { it.copy(message = MyDriveMessage.AUTH_FAILED) }
        }
    }

    fun onTurnOff() {
        viewModelScope.launch {
            listJob?.cancel()
            repository.turnOff()
            thumbnails.clear()
            _state.value = MyDriveUiState(access = MyDriveAccess.NOT_ALLOWED)
        }
    }

    // ---- Browsing -------------------------------------------------------------------------------

    fun reload() {
        listJob?.cancel()
        val s = _state.value
        _state.update { it.copy(items = emptyList(), nextPageToken = null, isLoading = true, isLoadingMore = false, error = null) }
        listJob = viewModelScope.launch {
            when (val r = repository.list(s.currentFolderId, s.query.takeIf { it.isNotBlank() }, s.sort, null)) {
                is MyDriveResult.Success -> _state.update { it.copy(items = r.value.items, nextPageToken = r.value.nextPageToken, isLoading = false) }
                is MyDriveResult.Failure -> failList(r.error)
            }
        }
    }

    private fun failList(error: MyDriveError) {
        _state.update {
            if (error == MyDriveError.NOT_AUTHORIZED || error == MyDriveError.AUTH_EXPIRED) {
                it.copy(access = MyDriveAccess.NOT_ALLOWED, error = error, isLoading = false, isLoadingMore = false)
            } else it.copy(error = error, isLoading = false, isLoadingMore = false)
        }
    }

    fun loadMore() {
        val s = _state.value
        val token = s.nextPageToken ?: return
        if (s.isLoading || s.isLoadingMore) return
        _state.update { it.copy(isLoadingMore = true) }
        listJob = viewModelScope.launch {
            when (val r = repository.list(s.currentFolderId, s.query.takeIf { it.isNotBlank() }, s.sort, token)) {
                is MyDriveResult.Success -> _state.update {
                    val known = it.items.map { item -> item.id }.toSet()
                    it.copy(items = it.items + r.value.items.filter { item -> item.id !in known }, nextPageToken = r.value.nextPageToken, isLoadingMore = false)
                }
                is MyDriveResult.Failure -> failList(r.error)
            }
        }
    }

    fun onItemClicked(item: DriveItem) {
        when {
            item.isFolder -> {
                _state.update { it.copy(path = it.path + Crumb(item.id, item.name), query = "") }
                reload()
            }
            item.isPreviewable -> openPreview(item)
            else -> _state.update { it.copy(message = MyDriveMessage.NO_PREVIEW) }
        }
    }

    /** Returns true when the back press was used inside the screen. */
    fun onBack(): Boolean {
        val s = _state.value
        return when {
            s.preview != null -> { closePreview(); true }
            s.isSearching -> { onQueryChanged(""); true }
            s.path.size > 1 -> { _state.update { it.copy(path = it.path.dropLast(1)) }; reload(); true }
            else -> false
        }
    }

    fun onCrumbClicked(index: Int) {
        if (index >= _state.value.path.lastIndex) return
        _state.update { it.copy(path = it.path.take(index + 1)) }
        reload()
    }

    fun onQueryChanged(query: String) {
        _state.update { it.copy(query = query) }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            reload()
        }
    }

    fun onSortChanged(sort: MyDriveSort) {
        if (sort == _state.value.sort) return
        _state.update { it.copy(sort = sort) }
        reload()
    }

    // ---- Preview and download -------------------------------------------------------------------

    private fun openPreview(item: DriveItem) {
        previewJob?.cancel()
        _state.update { it.copy(preview = PreviewUi(item)) }
        previewJob = viewModelScope.launch {
            val r = repository.fetchPreview(item)
            _state.update {
                if (it.preview?.item?.id != item.id) it else when (r) {
                    is MyDriveResult.Success -> it.copy(preview = PreviewUi(item, false, r.value))
                    is MyDriveResult.Failure -> it.copy(preview = PreviewUi(item, false, null, r.error))
                }
            }
        }
    }

    fun closePreview() {
        previewJob?.cancel()
        _state.update { it.copy(preview = null) }
        repository.clearPreviewCache()
    }

    fun onDownloadClicked(item: DriveItem) {
        if (!item.isDownloadable) {
            _state.update { it.copy(error = MyDriveError.NOT_DOWNLOADABLE) }
            return
        }
        pendingDownload = item
        viewModelScope.launch { effectChannel.send(MyDriveEffect.PickDestination(item.downloadFileName, item.downloadMimeType)) }
    }

    fun onDestinationPicked(uri: String?) {
        val item = pendingDownload ?: return
        pendingDownload = null
        if (uri == null) return
        _state.update { it.copy(download = DownloadUi(item.downloadFileName, 0, item.sizeBytes)) }
        viewModelScope.launch {
            val r = repository.downloadTo(item, uri) { bytes -> _state.update { s -> s.copy(download = s.download?.copy(bytes = bytes)) } }
            _state.update {
                when (r) {
                    is MyDriveResult.Success -> it.copy(download = null, message = MyDriveMessage.DOWNLOADED)
                    is MyDriveResult.Failure -> it.copy(download = null, error = r.error)
                }
            }
        }
    }

    fun onMessageShown() = _state.update { it.copy(message = null) }
    fun onErrorDismissed() = _state.update { it.copy(error = null) }

    suspend fun thumbnail(url: String): Bitmap? = thumbnails.load(url)

    override fun onCleared() {
        repository.clearPreviewCache()
    }

    private companion object {
        const val SEARCH_DEBOUNCE_MS = 400L
    }
}
