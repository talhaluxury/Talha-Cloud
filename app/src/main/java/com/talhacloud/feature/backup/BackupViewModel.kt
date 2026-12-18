package com.talhacloud.feature.backup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.talhacloud.domain.model.BackupCategoryType
import com.talhacloud.domain.model.BackupMode
import com.talhacloud.domain.model.StartBackupResult
import com.talhacloud.domain.usecase.ObserveBackupCategoriesUseCase
import com.talhacloud.domain.usecase.ObserveUserSettingsUseCase
import com.talhacloud.domain.usecase.SetAutoBackupEnabledUseCase
import com.talhacloud.domain.usecase.SetCategoryEnabledUseCase
import com.talhacloud.domain.usecase.StartBackupUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class BackupCategoryItem(val type: BackupCategoryType, val enabled: Boolean, val lastBackupAt: Long?)

/** One-shot messages shown as a snackbar. */
enum class BackupMessage { ENGINE_UNAVAILABLE, AUTO_BACKUP_SAVED, SAVE_FAILED }

/** Progress shape for the future backup engine (Part 4). Always [Idle] today. */
sealed interface BackupProgressUi {
    data object Idle : BackupProgressUi
    data class Running(val fraction: Float) : BackupProgressUi
}

data class BackupUiState(
    val isLoading: Boolean = true,
    val categories: List<BackupCategoryItem> = emptyList(),
    val autoBackupEnabled: Boolean = false,
    val backupMode: BackupMode = BackupMode.MANUAL,
    val progress: BackupProgressUi = BackupProgressUi.Idle,
    val message: BackupMessage? = null,
    val hasError: Boolean = false,
)

@HiltViewModel
class BackupViewModel @Inject constructor(
    observeSettings: ObserveUserSettingsUseCase,
    observeCategories: ObserveBackupCategoriesUseCase,
    private val setCategoryEnabled: SetCategoryEnabledUseCase,
    private val setAutoBackupEnabled: SetAutoBackupEnabledUseCase,
    private val startBackup: StartBackupUseCase,
) : ViewModel() {

    private val message = MutableStateFlow<BackupMessage?>(null)

    val uiState: StateFlow<BackupUiState> = combine(observeSettings(), observeCategories(), message) { settings, categories, msg ->
        BackupUiState(
            isLoading = false,
            categories = categories.map { BackupCategoryItem(it.type, it.enabled, it.lastBackupAt) },
            autoBackupEnabled = settings.autoBackupEnabled,
            backupMode = settings.backupMode,
            message = msg,
        )
    }
        .catch { emit(BackupUiState(isLoading = false, hasError = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BackupUiState())

    fun onCategoryToggled(type: BackupCategoryType, enabled: Boolean) = persist { setCategoryEnabled(type, enabled) }

    fun onAutoBackupToggled(enabled: Boolean) = persist {
        setAutoBackupEnabled(enabled)
        if (enabled) message.value = BackupMessage.AUTO_BACKUP_SAVED
    }

    /** Part 1: the engine does not exist, so we report that honestly and never fake an upload. */
    fun onStartBackupClicked() {
        when (startBackup()) {
            StartBackupResult.EngineUnavailable -> message.value = BackupMessage.ENGINE_UNAVAILABLE
        }
    }

    fun onMessageShown() {
        message.value = null
    }

    private fun persist(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                message.value = BackupMessage.SAVE_FAILED
            }
        }
    }
}
