package com.talhacloud.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.talhacloud.domain.model.BackupStatus
import com.talhacloud.domain.usecase.ObserveRecentActivityUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class ActivityItem(val id: Long, val title: String, val status: BackupStatus, val timestamp: Long)

/** Real Drive quota with a known total, derived from the Drive repository in Part 3. Never fake values. */
data class StorageInfo(val usedBytes: Long, val totalBytes: Long) {
    val fraction: Float get() = if (totalBytes <= 0L) 0f else (usedBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
    val percent: Int get() = (fraction * 100).toInt()
    val availableBytes: Long get() = (totalBytes - usedBytes).coerceAtLeast(0L)
}

/** Immutable UI state for the Home dashboard. */
data class DashboardUiState(
    val isLoading: Boolean = true,
    val recentActivity: List<ActivityItem> = emptyList(),
    val lastBackupAt: Long? = null,
    val storage: StorageInfo? = null,
    val hasError: Boolean = false,
)

@HiltViewModel
class DashboardViewModel @Inject constructor(
    observeRecentActivity: ObserveRecentActivityUseCase,
) : ViewModel() {

    val uiState: StateFlow<DashboardUiState> = observeRecentActivity(limit = 5)
        .map { records ->
            DashboardUiState(
                isLoading = false,
                recentActivity = records.map { ActivityItem(it.id, it.fileName, it.status, it.updatedAt) },
                lastBackupAt = records.filter { it.status == BackupStatus.COMPLETED }.maxOfOrNull { it.updatedAt },
            )
        }
        .catch { emit(DashboardUiState(isLoading = false, hasError = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())
}
