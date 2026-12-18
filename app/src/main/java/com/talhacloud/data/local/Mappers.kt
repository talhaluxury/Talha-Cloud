package com.talhacloud.data.local

import com.talhacloud.core.database.entity.BackupCategoryEntity
import com.talhacloud.core.database.entity.BackupRecordEntity
import com.talhacloud.domain.model.BackupCategoryInfo
import com.talhacloud.domain.model.BackupCategoryType
import com.talhacloud.domain.model.BackupRecord
import com.talhacloud.domain.model.BackupStatus

fun BackupRecordEntity.toDomain() = BackupRecord(
    id = id, fileName = fileName, fileType = fileType, fileSize = fileSize, localUri = localUri,
    cloudFileId = cloudFileId, status = BackupStatus.fromName(backupStatus),
    createdAt = createdAt, updatedAt = updatedAt,
)

fun BackupRecord.toEntity() = BackupRecordEntity(
    id = id, fileName = fileName, fileType = fileType, fileSize = fileSize, localUri = localUri,
    cloudFileId = cloudFileId, backupStatus = status.name, createdAt = createdAt, updatedAt = updatedAt,
)

/** Returns null for unknown category names so a bad row can never crash the UI. */
fun BackupCategoryEntity.toDomain(): BackupCategoryInfo? =
    BackupCategoryType.fromName(categoryName)?.let {
        BackupCategoryInfo(type = it, enabled = enabled, lastBackupAt = lastBackupAt)
    }
