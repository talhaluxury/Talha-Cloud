package com.talhacloud.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.talhacloud.core.database.entity.BackupCategoryEntity
import com.talhacloud.core.database.entity.BackupRecordEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface BackupRecordDao {
    @Query("SELECT * FROM backup_records ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<BackupRecordEntity>>

    @Query("SELECT * FROM backup_records ORDER BY updatedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<BackupRecordEntity>>

    @Query("SELECT * FROM backup_records WHERE backupStatus = :status ORDER BY updatedAt DESC")
    fun observeByStatus(status: String): Flow<List<BackupRecordEntity>>

    @Query("SELECT * FROM backup_records WHERE id = :id")
    suspend fun getById(id: Long): BackupRecordEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: BackupRecordEntity): Long

    @Update
    suspend fun update(entity: BackupRecordEntity): Int

    @Query("DELETE FROM backup_records WHERE id = :id")
    suspend fun deleteById(id: Long): Int
}

@Dao
interface BackupCategoryDao {
    @Query("SELECT * FROM backup_categories ORDER BY id ASC")
    fun observeAll(): Flow<List<BackupCategoryEntity>>

    @Query("SELECT * FROM backup_categories WHERE categoryName = :name")
    suspend fun getByName(name: String): BackupCategoryEntity?

    /** Returns -1 when the category already exists (IGNORE), so seeding is idempotent. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: BackupCategoryEntity): Long

    @Query("UPDATE backup_categories SET enabled = :enabled WHERE categoryName = :name")
    suspend fun setEnabled(name: String, enabled: Boolean): Int

    @Query("UPDATE backup_categories SET lastBackupAt = :timestamp WHERE categoryName = :name")
    suspend fun setLastBackupAt(name: String, timestamp: Long?): Int
}
