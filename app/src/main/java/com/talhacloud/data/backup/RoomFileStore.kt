package com.talhacloud.data.backup

import androidx.room.withTransaction
import com.talhacloud.core.database.TalhaDatabase
import com.talhacloud.core.database.dao.BackupFileDao
import com.talhacloud.core.database.dao.BackupHistoryDao
import com.talhacloud.core.database.dao.BackupJobDao
import com.talhacloud.core.database.dao.BackupRecordDao
import com.talhacloud.core.database.entity.BackupFileEntity
import com.talhacloud.core.database.entity.BackupHistoryEntity
import com.talhacloud.core.database.entity.BackupJobEntity
import com.talhacloud.core.database.entity.BackupRecordEntity
import com.talhacloud.domain.backup.BackupClock
import com.talhacloud.domain.backup.BackupError
import com.talhacloud.domain.backup.BackupJobState
import com.talhacloud.domain.backup.BackupProgress
import com.talhacloud.domain.backup.FileBackupStatus
import com.talhacloud.domain.backup.FileStore
import com.talhacloud.domain.backup.SourceFile
import com.talhacloud.domain.backup.TrackedFile
import com.talhacloud.domain.model.BackupCategoryType
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomFileStore @Inject constructor(
    private val db: TalhaDatabase,
    private val files: BackupFileDao,
    private val jobs: BackupJobDao,
    private val history: BackupHistoryDao,
    private val records: BackupRecordDao,
    private val clock: BackupClock,
) : FileStore {

    override suspend fun recoverInterrupted() {
        files.resetInterrupted()
    }

    override suspend fun syncCategory(category: BackupCategoryType, scanned: List<SourceFile>) {
        db.withTransaction {
            val existing = files.getAllForCategory(category.name).associateBy { it.uri }
            val now = clock.nowMillis()
            val inserts = ArrayList<BackupFileEntity>()
            val updates = ArrayList<BackupFileEntity>()
            val seen = HashSet<String>(scanned.size * 2)
            for (s in scanned) {
                if (!seen.add(s.uri)) continue
                val old = existing[s.uri]
                if (old == null) {
                    inserts += BackupFileEntity(
                        uri = s.uri, category = category.name, fileName = s.name, mimeType = s.mimeType, size = s.size,
                        lastModified = s.lastModified, itemCount = s.itemCount, status = FileBackupStatus.PENDING.name, updatedAt = now,
                    )
                } else if (old.fileName != s.name || old.mimeType != s.mimeType || old.size != s.size ||
                    old.lastModified != s.lastModified || old.itemCount != s.itemCount
                ) {
                    updates += old.copy(
                        fileName = s.name, mimeType = s.mimeType, size = s.size, lastModified = s.lastModified,
                        itemCount = s.itemCount, updatedAt = now,
                    )
                }
            }
            val removed = existing.values.filter { it.uri !in seen }.map { it.id }
            if (inserts.isNotEmpty()) files.insertAll(inserts)
            if (updates.isNotEmpty()) files.updateAll(updates)
            // Files that no longer exist are forgotten locally. Their copies in Drive are never touched.
            removed.chunked(500).forEach { files.deleteByIds(it) }
        }
    }

    override suspend fun selectedFiles(categories: Set<BackupCategoryType>): List<TrackedFile> =
        files.getSelected(categories.map { it.name }).mapNotNull { it.toTracked() }

    override suspend fun findBackedUpByHash(sha256: String, excludingId: Long): TrackedFile? =
        files.findBackedUpByHash(sha256, excludingId)?.toTracked()

    override suspend fun countDriveReferences(driveFileId: String): Int = files.countByDriveFileId(driveFileId)

    private suspend fun modify(id: Long, block: (BackupFileEntity) -> BackupFileEntity) {
        db.withTransaction { files.getById(id)?.let { files.update(block(it)) } }
    }

    override suspend fun markUploading(file: TrackedFile) =
        modify(file.id) { it.copy(status = FileBackupStatus.UPLOADING.name, errorMessage = null, updatedAt = clock.nowMillis()) }

    override suspend fun markUploaded(file: TrackedFile, sha256: String, size: Long, driveFileId: String, at: Long) {
        modify(file.id) {
            it.copy(
                status = FileBackupStatus.COMPLETED.name, sha256 = sha256, driveFileId = driveFileId, errorMessage = null,
                backedUpSize = it.size, backedUpModified = it.lastModified, lastBackupAt = at, updatedAt = at,
            )
        }
        records.insert(
            BackupRecordEntity(
                fileName = file.name, fileType = file.mimeType, fileSize = size, localUri = file.uri,
                cloudFileId = driveFileId, backupStatus = "COMPLETED", createdAt = at, updatedAt = at,
            ),
        )
    }

    override suspend fun markUnchanged(file: TrackedFile, sha256: String, size: Long, at: Long) =
        modify(file.id) {
            it.copy(
                status = FileBackupStatus.COMPLETED.name, sha256 = sha256, errorMessage = null,
                backedUpSize = it.size, backedUpModified = it.lastModified, lastBackupAt = at, updatedAt = at,
            )
        }

    override suspend fun markDuplicate(file: TrackedFile, sha256: String, size: Long, driveFileId: String, at: Long) =
        modify(file.id) {
            it.copy(
                status = FileBackupStatus.SKIPPED_DUPLICATE.name, sha256 = sha256, driveFileId = driveFileId, errorMessage = null,
                backedUpSize = it.size, backedUpModified = it.lastModified, lastBackupAt = at, updatedAt = at,
            )
        }

    override suspend fun markFailed(file: TrackedFile, error: BackupError, detail: String?, at: Long) {
        val message = error.name + (detail?.let { ": $it" } ?: "")
        modify(file.id) { it.copy(status = FileBackupStatus.FAILED.name, errorMessage = message, updatedAt = at) }
        records.insert(
            BackupRecordEntity(
                fileName = file.name, fileType = file.mimeType, fileSize = file.size, localUri = file.uri,
                cloudFileId = null, backupStatus = "FAILED", createdAt = at, updatedAt = at,
            ),
        )
    }

    override suspend fun createJob(categories: List<BackupCategoryType>, startedAt: Long): Long =
        jobs.insert(
            BackupJobEntity(startedAt = startedAt, state = BackupJobState.RUNNING.name, categories = categories.joinToString(",") { it.name }),
        )

    override suspend fun finishJob(jobId: Long, state: BackupJobState, finishedAt: Long, progress: BackupProgress) {
        val job = jobs.getById(jobId) ?: return
        jobs.update(
            job.copy(
                finishedAt = finishedAt, state = state.name, totalFiles = progress.totalFiles,
                uploadedCount = progress.uploadedCount, skippedCount = progress.skippedCount,
                failedCount = progress.failedCount, totalBytes = progress.totalBytes, doneBytes = progress.doneBytes,
                errorMessage = progress.error?.name,
            ),
        )
    }

    override suspend fun addHistory(
        jobId: Long, at: Long, category: BackupCategoryType?, fileName: String, status: String, message: String?, bytes: Long,
    ) {
        history.insert(
            BackupHistoryEntity(jobId = jobId, timestamp = at, category = category?.name ?: "", fileName = fileName, status = status, message = message, bytes = bytes),
        )
    }
}
