package com.talhacloud.core.database.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** One file tracked for backup. Holds no credentials or tokens. */
@Entity(tableName = "backup_records", indices = [Index(value = ["backupStatus"])])
data class BackupRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    val fileType: String,
    val fileSize: Long,
    val localUri: String,
    val cloudFileId: String? = null,
    val backupStatus: String,
    val createdAt: Long,
    val updatedAt: Long,
)

/**
 * Per-category state. Note: the user's category selection lives in DataStore (source of truth);
 * [enabled] is reserved for the Part 4 backup engine.
 */
@Entity(tableName = "backup_categories", indices = [Index(value = ["categoryName"], unique = true)])
data class BackupCategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val categoryName: String,
    val enabled: Boolean,
    val lastBackupAt: Long? = null,
)
