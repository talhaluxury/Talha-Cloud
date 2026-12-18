package com.talhacloud.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.talhacloud.BuildConfig
import com.talhacloud.domain.model.BackupMode
import com.talhacloud.domain.model.ThemePreference
import com.talhacloud.domain.usecase.ObserveUserSettingsUseCase
import com.talhacloud.domain.usecase.SetAutoBackupEnabledUseCase
import com.talhacloud.domain.usecase.SetWifiOnlyUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val isLoading: Boolean = true,
    val autoBackupEnabled: Boolean = false,
    val backupMode: BackupMode = BackupMode.MANUAL,
    val wifiOnly: Boolean = true,
    val theme: ThemePreference = ThemePreference.DARK,
    val appVersion: String = BuildConfig.VERSION_NAME,
    val saveFailed: Boolean = false,
    val hasError: Boolean = false,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    observeSettings: ObserveUserSettingsUseCase,
    private val setAutoBackupEnabled: SetAutoBackupEnabledUseCase,
    private val setWifiOnly: SetWifiOnlyUseCase,
) : ViewModel() {

    private val saveFailed = MutableStateFlow(false)

    val uiState: StateFlow<SettingsUiState> = combine(observeSettings(), saveFailed) { settings, failed ->
        SettingsUiState(
            isLoading = false,
            autoBackupEnabled = settings.autoBackupEnabled,
            backupMode = settings.backupMode,
            wifiOnly = settings.wifiOnly,
            theme = settings.theme,
            saveFailed = failed,
        )
    }
        .catch { emit(SettingsUiState(isLoading = false, hasError = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    fun onAutoBackupChanged(enabled: Boolean) = persist { setAutoBackupEnabled(enabled) }
    fun onWifiOnlyChanged(enabled: Boolean) = persist { setWifiOnly(enabled) }
    fun onSaveFailedShown() {
        saveFailed.value = false
    }

    private fun persist(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                saveFailed.value = true
            }
        }
    }
}
