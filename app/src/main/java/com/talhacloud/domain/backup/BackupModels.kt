package com.talhacloud.domain.backup

import com.talhacloud.domain.model.BackupCategoryType

/** Per-file state stored in Room. [SKIPPED_DUPLICATE] means identical content was already backed up. */
enum class FileBackupStatus {
    PENDING, UPLOADING, COMPLETED, FAILED, SKIPPED_DUPLICATE;

    companion object {
        fun fromName(name: String): FileBackupStatus = entries.firstOrNull { it.name == name } ?: PENDING
    }
}

/** A file found by a scan. [lastModified] is epoch millis. [itemCount] is 1 except for the contacts VCF. */
data class SourceFile(
    val uri: String,
    val category: BackupCategoryType,
    val name: String,
    val mimeType: String,
    val size: Long,
    val lastModified: Long,
    val itemCount: Int = 1,
)

/** A scanned file together with what we know about its backup. */
data class TrackedFile(
    val id: Long,
    val uri: String,
    val category: BackupCategoryType,
    val name: String,
    val mimeType: String,
    val size: Long,
    val lastModified: Long,
    val itemCount: Int = 1,
    val sha256: String? = null,
    val driveFileId: String? = null,
    val status: FileBackupStatus = FileBackupStatus.PENDING,
    val errorMessage: String? = null,
    val excluded: Boolean = false,
    val backedUpSize: Long? = null,
    val backedUpModified: Long? = null,
    val lastBackupAt: Long? = null,
) {
    /** True when the last successful backup matches the file as it is now (same size and modified time). */
    val isUpToDate: Boolean
        get() = (status == FileBackupStatus.COMPLETED || status == FileBackupStatus.SKIPPED_DUPLICATE) &&
            driveFileId != null && backedUpSize == size && backedUpModified == lastModified
}

enum class BackupJobState { IDLE, SCANNING, RUNNING, PAUSED, COMPLETED, COMPLETED_WITH_ERRORS, CANCELLED, FAILED }

enum class ProgressPhase { SCANNING, CHECKING, UPLOADING, RETRYING }

/** Live engine progress. Every number comes from real work; nothing is estimated or simulated. */
data class BackupProgress(
    val state: BackupJobState = BackupJobState.IDLE,
    val jobId: Long = 0,
    val currentCategory: BackupCategoryType? = null,
    val currentFileName: String? = null,
    val phase: ProgressPhase? = null,
    val currentFileBytes: Long = 0,
    val currentFileSize: Long = 0,
    val totalFiles: Int = 0,
    val uploadedCount: Int = 0,
    val skippedCount: Int = 0,
    val failedCount: Int = 0,
    val totalBytes: Long = 0,
    /** Bytes uploaded or skipped (already in Drive) so far. */
    val doneBytes: Long = 0,
    val error: BackupError? = null,
    val errorDetail: String? = null,
) {
    val processedFiles: Int get() = uploadedCount + skippedCount + failedCount
    val remainingFiles: Int get() = (totalFiles - processedFiles).coerceAtLeast(0)
    val isActive: Boolean
        get() = state == BackupJobState.SCANNING || state == BackupJobState.RUNNING || state == BackupJobState.PAUSED
    val fraction: Float
        get() = when {
            totalBytes > 0 -> (doneBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
            totalFiles > 0 -> (processedFiles.toFloat() / totalFiles).coerceIn(0f, 1f)
            else -> 0f
        }
}

/** Why something failed. [retryable] errors are retried automatically a few times. */
enum class BackupError(val retryable: Boolean, val stopsJob: Boolean) {
    NOT_CONNECTED(false, true),
    NO_INTERNET(true, true),
    WIFI_ONLY(false, true),
    QUOTA_EXCEEDED(false, true),
    PERMISSION_DENIED(false, false),
    FILE_UNAVAILABLE(false, false),
    AUTH_EXPIRED(false, true),
    INTERRUPTED(true, false),
    SERVER(true, false),
    INSUFFICIENT_STORAGE(false, true),
    UNKNOWN(false, false),
}

class BackupException(val error: BackupError, val detail: String? = null, cause: Throwable? = null) :
    Exception(error.name + (detail?.let { ": $it" } ?: ""), cause)

sealed interface StartBackupResult {
    data object Started : StartBackupResult
    data object AlreadyRunning : StartBackupResult
    data object NothingSelected : StartBackupResult
    data object NotConnected : StartBackupResult
    data object NoInternet : StartBackupResult
    data object WifiOnlyBlocked : StartBackupResult
}

/** Everything the category screen shows for one category. */
data class CategoryOverview(
    val type: BackupCategoryType,
    val enabled: Boolean,
    val lastBackupAt: Long?,
    /** Selected (not excluded) files found by the last scan. */
    val fileCount: Int,
    /** Contacts count for CONTACTS, otherwise equal to [fileCount]. */
    val itemCount: Int,
    val totalBytes: Long,
    val backedUpCount: Int,
    val failedCount: Int,
    /** SAF categories only: number of files/folders the user picked. */
    val sourceCount: Int,
) {
    val pendingCount: Int get() = (fileCount - backedUpCount - failedCount).coerceAtLeast(0)
}

data class BackupSource(val id: Long, val category: BackupCategoryType, val uri: String, val isTree: Boolean, val displayName: String)

data class BackupJobSummary(
    val id: Long,
    val startedAt: Long,
    val finishedAt: Long?,
    val state: String,
    val totalFiles: Int,
    val uploadedCount: Int,
    val skippedCount: Int,
    val failedCount: Int,
    val totalBytes: Long,
)

data class HistoryEntry(
    val id: Long,
    val jobId: Long,
    val timestamp: Long,
    val category: BackupCategoryType?,
    val fileName: String,
    val status: String,
    val message: String?,
    val bytes: Long,
)

sealed interface RefreshResult {
    data object Success : RefreshResult
    data object PermissionMissing : RefreshResult
    data class Failed(val error: BackupError) : RefreshResult
}

/** Hash plus the exact number of bytes read. */
data class HashResult(val sha256: String, val bytes: Long)
