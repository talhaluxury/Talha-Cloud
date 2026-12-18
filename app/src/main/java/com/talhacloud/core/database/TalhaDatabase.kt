package com.talhacloud.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.talhacloud.core.database.dao.BackupCategoryDao
import com.talhacloud.core.database.dao.BackupRecordDao
import com.talhacloud.core.database.entity.BackupCategoryEntity
import com.talhacloud.core.database.entity.BackupRecordEntity

@Database(
    entities = [BackupRecordEntity::class, BackupCategoryEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class TalhaDatabase : RoomDatabase() {
    abstract fun backupRecordDao(): BackupRecordDao
    abstract fun backupCategoryDao(): BackupCategoryDao

    companion object {
        const val NAME = "talha_cloud.db"
    }
}
