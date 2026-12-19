package com.talhacloud.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.talhacloud.core.database.entity.BackupFileEntity
import com.talhacloud.core.database.entity.BackupHistoryEntity
import com.talhacloud.core.database.entity.BackupJobEntity
import com.talhacloud.core.database.entity.BackupSourceEntity
import com.talhacloud.core.database.entity.CategoryStatsRow
import kotlinx.coroutines.flow.Flow

@Dao
interface BackupFileDao {
    @Query("SELECT * FROM backup_files WHERE category = :category ORDER BY fileName COLLATE NOCASE ASC")
    fun observeByCategory(category: String): Flow<List<BackupFileEntity>>

    @Query("SELECT * FROM backup_files WHERE status = 'FAILED' ORDER BY updatedAt DESC")
    fun observeFailed(): Flow<List<BackupFileEntity>>

    @Query(
        """SELECT category,
            COUNT(*) AS fileCount,
            COALESCE(SUM(size), 0) AS totalBytes,
            COALESCE(SUM(itemCount), 0) AS itemCount,
            COALESCE(SUM(CASE WHEN status = 'FAILED' THEN 1 ELSE 0 END), 0) AS failedCount,
            COALESCE(SUM(CASE WHEN status IN ('COMPLETED', 'SKIPPED_DUPLICATE') AND driveFileId IS NOT NULL
                AND backedUpSize = size AND backedUpModified = lastModified THEN 1 ELSE 0 END), 0) AS backedUpCount
        FROM backup_files WHERE excluded = 0 GROUP BY category""",
    )
    fun observeStats(): Flow<List<CategoryStatsRow>>

    @Query("SELECT * FROM backup_files WHERE category IN (:categories) AND excluded = 0")
    suspend fun getSelected(categories: List<String>): List<BackupFileEntity>

    @Query("SELECT * FROM backup_files WHERE id = :id")
    suspend fun getById(id: Long): BackupFileEntity?

    @Query("SELECT * FROM backup_files WHERE category = :category")
    suspend fun getAllForCategory(category: String): List<BackupFileEntity>

    @Query("SELECT * FROM backup_files WHERE sha256 = :sha256 AND status = 'COMPLETED' AND driveFileId IS NOT NULL AND id != :excludingId LIMIT 1")
    suspend fun findBackedUpByHash(sha256: String, excludingId: Long): BackupFileEntity?

    @Query("SELECT COUNT(*) FROM backup_files WHERE driveFileId = :driveFileId")
    suspend fun countByDriveFileId(driveFileId: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(files: List<BackupFileEntity>): List<Long>

    @Update
    suspend fun update(file: BackupFileEntity): Int

    @Update
    suspend fun updateAll(files: List<BackupFileEntity>): Int

    @Query("DELETE FROM backup_files WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>): Int

    @Query("UPDATE backup_files SET excluded = :excluded WHERE id = :id")
    suspend fun setExcluded(id: Long, excluded: Boolean): Int

    @Query("UPDATE backup_files SET excluded = :excluded WHERE category = :category")
    suspend fun setAllExcluded(category: String, excluded: Boolean): Int

    /** A crash or kill mid-upload leaves UPLOADING rows behind; they are simply pending again. */
    @Query("UPDATE backup_files SET status = 'PENDING' WHERE status = 'UPLOADING'")
    suspend fun resetInterrupted(): Int
}

@Dao
interface BackupJobDao {
    @Insert
    suspend fun insert(job: BackupJobEntity): Long

    @Update
    suspend fun update(job: BackupJobEntity): Int

    @Query("SELECT * FROM backup_jobs WHERE id = :id")
    suspend fun getById(id: Long): BackupJobEntity?

    @Query("SELECT * FROM backup_jobs ORDER BY startedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<BackupJobEntity>>
}

@Dao
interface BackupHistoryDao {
    @Insert
    suspend fun insert(entry: BackupHistoryEntity): Long

    @Query("SELECT * FROM backup_history ORDER BY timestamp DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<BackupHistoryEntity>>
}

@Dao
interface BackupSourceDao {
    @Query("SELECT * FROM backup_sources ORDER BY addedAt ASC")
    fun observeAll(): Flow<List<BackupSourceEntity>>

    @Query("SELECT * FROM backup_sources WHERE category = :category ORDER BY addedAt ASC")
    fun observeByCategory(category: String): Flow<List<BackupSourceEntity>>

    @Query("SELECT * FROM backup_sources WHERE category = :category ORDER BY addedAt ASC")
    suspend fun getByCategory(category: String): List<BackupSourceEntity>

    @Query("SELECT * FROM backup_sources WHERE id = :id")
    suspend fun getById(id: Long): BackupSourceEntity?

    @Query("SELECT COUNT(*) FROM backup_sources WHERE uri = :uri")
    suspend fun countByUri(uri: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(source: BackupSourceEntity): Long

    @Query("DELETE FROM backup_sources WHERE id = :id")
    suspend fun deleteById(id: Long): Int
}
