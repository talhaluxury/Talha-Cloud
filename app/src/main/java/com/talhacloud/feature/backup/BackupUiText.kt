package com.talhacloud.feature.backup

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.talhacloud.R
import com.talhacloud.domain.backup.BackupError
import com.talhacloud.domain.backup.BackupJobState
import com.talhacloud.domain.backup.ProgressPhase

@Composable
fun BackupError.text(): String = stringResource(
    when (this) {
        BackupError.NOT_CONNECTED -> R.string.err_not_connected
        BackupError.NO_INTERNET -> R.string.err_no_internet
        BackupError.WIFI_ONLY -> R.string.err_wifi_only
        BackupError.QUOTA_EXCEEDED -> R.string.err_quota
        BackupError.PERMISSION_DENIED -> R.string.err_permission
        BackupError.FILE_UNAVAILABLE -> R.string.err_file_unavailable
        BackupError.AUTH_EXPIRED -> R.string.err_auth
        BackupError.INTERRUPTED -> R.string.err_interrupted
        BackupError.SERVER -> R.string.err_server
        BackupError.INSUFFICIENT_STORAGE -> R.string.err_storage
        BackupError.UNKNOWN -> R.string.err_unknown
    },
)

/** Stored error messages look like "QUOTA_EXCEEDED: detail". Shows the friendly text for the code. */
@Composable
fun storedErrorText(stored: String?): String {
    val code = stored?.substringBefore(':')?.trim()
    val error = BackupError.entries.firstOrNull { it.name == code }
    return error?.text() ?: stringResource(R.string.err_unknown)
}

@Composable
fun BackupJobState.text(): String = stringResource(
    when (this) {
        BackupJobState.SCANNING -> R.string.job_state_scanning
        BackupJobState.RUNNING -> R.string.job_state_running
        BackupJobState.PAUSED -> R.string.job_state_paused
        BackupJobState.COMPLETED -> R.string.job_state_completed
        BackupJobState.COMPLETED_WITH_ERRORS -> R.string.job_state_completed_errors
        BackupJobState.CANCELLED -> R.string.job_state_cancelled
        BackupJobState.FAILED -> R.string.job_state_failed
        BackupJobState.IDLE -> R.string.job_state_idle
    },
)

@Composable
fun ProgressPhase.text(): String = stringResource(
    when (this) {
        ProgressPhase.SCANNING -> R.string.phase_scanning
        ProgressPhase.CHECKING -> R.string.phase_checking
        ProgressPhase.UPLOADING -> R.string.phase_uploading
        ProgressPhase.RETRYING -> R.string.phase_retrying
    },
)
