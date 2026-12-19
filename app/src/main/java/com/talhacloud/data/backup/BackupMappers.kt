package com.talhacloud.data.backup

import com.talhacloud.core.database.entity.BackupFileEntity
import com.talhacloud.core.database.entity.BackupHistoryEntity
import com.talhacloud.core.database.entity.BackupJobEntity
import com.talhacloud.core.database.entity.BackupSourceEntity
import com.talhacloud.domain.backup.BackupJobSummary
import com.talhacloud.domain.backup.BackupSource
import com.talhacloud.domain.backup.FileBackupStatus
import com.talhacloud.domain.backup.HistoryEntry
import com.talhacloud.domain.backup.TrackedFile
import com.talhacloud.domain.model.BackupCategoryType

/** Returns null for an unknown category name so a bad row can never crash the app. */
fun BackupFileEntity.toTracked(): TrackedFile? = BackupCategoryType.fromName(category)?.let {
    TrackedFile(
        id = id, uri = uri, category = it, name = fileName, mimeType = mimeType, size = size,
        lastModified = lastModified, itemCount = itemCount, sha256 = sha256, driveFileId = driveFileId,
        status = FileBackupStatus.fromName(status), errorMessage = errorMessage, excluded = excluded,
        backedUpSize = backedUpSize, backedUpModified = backedUpModified, lastBackupAt = lastBackupAt,
    )
}

fun BackupSourceEntity.toDomain(): BackupSource? = BackupCategoryType.fromName(category)?.let {
    BackupSource(id = id, category = it, uri = uri, isTree = isTree, displayName = displayName)
}

fun BackupJobEntity.toSummary() = BackupJobSummary(
    id = id, startedAt = startedAt, finishedAt = finishedAt, state = state, totalFiles = totalFiles,
    uploadedCount = uploadedCount, skippedCount = skippedCount, failedCount = failedCount, totalBytes = totalBytes,
)

fun BackupHistoryEntity.toDomain() = HistoryEntry(
    id = id, jobId = jobId, timestamp = timestamp, category = BackupCategoryType.fromName(category),
    fileName = fileName, status = status, message = message, bytes = bytes,
)
