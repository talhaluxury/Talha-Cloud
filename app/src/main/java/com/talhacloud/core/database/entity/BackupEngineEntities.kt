package com.talhacloud.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One scanned file and its backup state. Holds no credentials or tokens.
 * [size]/[lastModified] describe the file now; [backedUpSize]/[backedUpModified] describe the version
 * that was last uploaded, so changes are detected without re-hashing.
 */
@Entity(
    tableName = "backup_files",
    indices = [
        Index(value = ["uri"], unique = true),
        Index(value = ["category"]),
        Index(value = ["sha256"]),
        Index(value = ["status"]),
    ],
)
data class BackupFileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,
    val category: String,
    val fileName: String,
    val mimeType: String,
    val size: Long,
    val lastModified: Long,
    val itemCount: Int = 1,
    val sha256: String? = null,
    val driveFileId: String? = null,
    val status: String,
    val errorMessage: String? = null,
    val excluded: Boolean = false,
    val backedUpSize: Long? = null,
    val backedUpModified: Long? = null,
    val lastBackupAt: Long? = null,
    val updatedAt: Long,
)

@Entity(tableName = "backup_jobs")
data class BackupJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val finishedAt: Long? = null,
    val state: String,
    val categories: String,
    val totalFiles: Int = 0,
    val uploadedCount: Int = 0,
    val skippedCount: Int = 0,
    val failedCount: Int = 0,
    val totalBytes: Long = 0,
    val doneBytes: Long = 0,
    val errorMessage: String? = null,
)

@Entity(tableName = "backup_history", indices = [Index(value = ["jobId"])])
data class BackupHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val jobId: Long,
    val timestamp: Long,
    val category: String,
    val fileName: String,
    val status: String,
    val message: String? = null,
    val bytes: Long = 0,
)

/** A file or folder the user picked with the Storage Access Framework. */
@Entity(
    tableName = "backup_sources",
    indices = [Index(value = ["uri"], unique = true), Index(value = ["category"])],
)
data class BackupSourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String,
    val uri: String,
    val isTree: Boolean,
    val displayName: String,
    val addedAt: Long,
)

/** Aggregates for one category (not an entity). */
data class CategoryStatsRow(
    val category: String,
    val fileCount: Int,
    val totalBytes: Long,
    val itemCount: Int,
    val failedCount: Int,
    val backedUpCount: Int,
)
