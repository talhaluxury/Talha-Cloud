package com.talhacloud.feature.backup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.talhacloud.domain.backup.BackupController
import com.talhacloud.domain.backup.BackupLibrary
import com.talhacloud.domain.backup.BackupPermissions
import com.talhacloud.domain.backup.BackupProgress
import com.talhacloud.domain.backup.CategoryOverview
import com.talhacloud.domain.backup.PermissionChecker
import com.talhacloud.domain.backup.StartBackupResult
import com.talhacloud.domain.model.BackupCategoryType
import com.talhacloud.domain.model.BackupMode
import com.talhacloud.domain.model.DriveConnectionState
import com.talhacloud.domain.usecase.ObserveDriveConnectionUseCase
import com.talhacloud.domain.usecase.ObserveUserSettingsUseCase
import com.talhacloud.domain.usecase.SetAutoBackupEnabledUseCase
import com.talhacloud.domain.usecase.SetCategoryEnabledUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One-shot messages shown as a snackbar. */
enum class BackupMessage {
    AUTO_BACKUP_SAVED, SAVE_FAILED, PERMISSION_DENIED, CONTACTS_PERMISSION_DENIED, NOT_CONNECTED, NO_INTERNET,
    WIFI_ONLY, ALREADY_RUNNING, NOTHING_SELECTED, STARTED,
}

sealed interface BackupEffect {
    data class RequestPermissions(val permissions: List<String>) : BackupEffect
}

data class BackupUiState(
    val isLoading: Boolean = true,
    val categories: List<CategoryOverview> = emptyList(),
    val autoBackupEnabled: Boolean = false,
    val backupMode: BackupMode = BackupMode.MANUAL,
    val progress: BackupProgress = BackupProgress(),
    val driveConnected: Boolean = false,
    val message: BackupMessage? = null,
    val hasError: Boolean = false,
) {
    val failedCount: Int get() = categories.sumOf { it.failedCount }
}

@HiltViewModel
class BackupViewModel @Inject constructor(
    private val library: BackupLibrary,
    private val controller: BackupController,
    private val observeSettings: ObserveUserSettingsUseCase,
    private val setCategoryEnabled: SetCategoryEnabledUseCase,
    private val setAutoBackupEnabled: SetAutoBackupEnabledUseCase,
    observeDrive: ObserveDriveConnectionUseCase,
    private val permissions: PermissionChecker,
) : ViewModel() {

    private sealed interface Pending {
        data class Start(val types: Set<BackupCategoryType>) : Pending
        data object EnableContacts : Pending
    }

    private val message = MutableStateFlow<BackupMessage?>(null)
    private val effectChannel = Channel<BackupEffect>(Channel.BUFFERED)
    val effects = effectChannel.receiveAsFlow()
    private var pending: Pending? = null

    val uiState: StateFlow<BackupUiState> = combine(
        observeSettings(), library.observeOverview(), controller.progress, observeDrive(), message,
    ) { settings, overview, progress, drive, msg ->
        BackupUiState(
            isLoading = false,
            categories = overview,
            autoBackupEnabled = settings.autoBackupEnabled,
            backupMode = settings.backupMode,
            progress = progress,
            driveConnected = drive is DriveConnectionState.Connected,
            message = msg,
        )
    }
        .catch { emit(BackupUiState(isLoading = false, hasError = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BackupUiState())

    private fun hasAccess(type: BackupCategoryType) =
        BackupPermissions.isSatisfied(type, permissions.sdkInt, permissions::isGranted)

    /** Rescans enabled categories that we are allowed to read. Contacts are only read when enabled and granted. */
    fun refreshAll() {
        viewModelScope.launch {
            val enabled = observeSettings().first().enabledCategories
            BackupCategoryType.entries.filter { it in enabled && hasAccess(it) }.forEach { library.refresh(it) }
        }
    }

    fun onCategoryToggled(type: BackupCategoryType, enabled: Boolean) {
        viewModelScope.launch {
            if (enabled && type == BackupCategoryType.CONTACTS && !hasAccess(type)) {
                pending = Pending.EnableContacts
                effectChannel.send(BackupEffect.RequestPermissions(BackupPermissions.toRequest(type, permissions.sdkInt)))
                return@launch
            }
            persist { setCategoryEnabled(type, enabled) }
            if (enabled && hasAccess(type)) library.refresh(type)
        }
    }

    fun onAutoBackupToggled(enabled: Boolean) {
        viewModelScope.launch {
            persist {
                setAutoBackupEnabled(enabled)
                if (enabled) message.value = BackupMessage.AUTO_BACKUP_SAVED
            }
        }
    }

    fun onBackupCategory(type: BackupCategoryType) = requestStart(setOf(type))

    fun onBackupAll() {
        viewModelScope.launch { requestStartNow(observeSettings().first().enabledCategories) }
    }

    private fun requestStart(types: Set<BackupCategoryType>) {
        viewModelScope.launch { requestStartNow(types) }
    }

    private suspend fun requestStartNow(types: Set<BackupCategoryType>) {
        val enabled = types.intersect(observeSettings().first().enabledCategories)
        val missing = BackupPermissions.toRequest(enabled, permissions.sdkInt, permissions::isGranted)
        if (missing.isNotEmpty()) {
            pending = Pending.Start(enabled)
            effectChannel.send(BackupEffect.RequestPermissions(missing))
            return
        }
        begin(enabled)
    }

    fun onPermissionResult() {
        viewModelScope.launch {
            when (val p = pending) {
                is Pending.Start -> {
                    pending = null
                    val usable = p.types.filter { hasAccess(it) }.toSet()
                    if (usable.size < p.types.size) message.value = BackupMessage.PERMISSION_DENIED
                    if (usable.isNotEmpty()) begin(usable)
                }
                Pending.EnableContacts -> {
                    pending = null
                    if (hasAccess(BackupCategoryType.CONTACTS)) {
                        persist { setCategoryEnabled(BackupCategoryType.CONTACTS, true) }
                        library.refresh(BackupCategoryType.CONTACTS)
                    } else {
                        message.value = BackupMessage.CONTACTS_PERMISSION_DENIED
                    }
                }
                null -> Unit
            }
        }
    }

    private suspend fun begin(types: Set<BackupCategoryType>) {
        message.value = when (controller.start(types)) {
            StartBackupResult.Started -> BackupMessage.STARTED
            StartBackupResult.AlreadyRunning -> BackupMessage.ALREADY_RUNNING
            StartBackupResult.NothingSelected -> BackupMessage.NOTHING_SELECTED
            StartBackupResult.NotConnected -> BackupMessage.NOT_CONNECTED
            StartBackupResult.NoInternet -> BackupMessage.NO_INTERNET
            StartBackupResult.WifiOnlyBlocked -> BackupMessage.WIFI_ONLY
        }
    }

    fun onPause() = controller.pause()
    fun onResume() = controller.resume()
    fun onCancel() = controller.cancel()

    fun onRetryFailed() {
        viewModelScope.launch {
            message.value = when (controller.start(BackupCategoryType.entries.toSet(), onlyFailed = true)) {
                StartBackupResult.Started -> BackupMessage.STARTED
                StartBackupResult.AlreadyRunning -> BackupMessage.ALREADY_RUNNING
                StartBackupResult.NothingSelected -> BackupMessage.NOTHING_SELECTED
                StartBackupResult.NotConnected -> BackupMessage.NOT_CONNECTED
                StartBackupResult.NoInternet -> BackupMessage.NO_INTERNET
                StartBackupResult.WifiOnlyBlocked -> BackupMessage.WIFI_ONLY
            }
        }
    }

    fun onMessageShown() {
        message.value = null
    }

    private suspend fun persist(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            message.value = BackupMessage.SAVE_FAILED
        }
    }
}
