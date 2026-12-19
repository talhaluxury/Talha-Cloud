package com.talhacloud.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.talhacloud.core.database.dao.BackupCategoryDao
import com.talhacloud.core.database.dao.BackupFileDao
import com.talhacloud.core.database.dao.BackupHistoryDao
import com.talhacloud.core.database.dao.BackupJobDao
import com.talhacloud.core.database.dao.BackupRecordDao
import com.talhacloud.core.database.dao.BackupSourceDao
import com.talhacloud.core.database.entity.BackupCategoryEntity
import com.talhacloud.core.database.entity.BackupFileEntity
import com.talhacloud.core.database.entity.BackupHistoryEntity
import com.talhacloud.core.database.entity.BackupJobEntity
import com.talhacloud.core.database.entity.BackupRecordEntity
import com.talhacloud.core.database.entity.BackupSourceEntity

@Database(
    entities = [
        BackupRecordEntity::class,
        BackupCategoryEntity::class,
        BackupFileEntity::class,
        BackupJobEntity::class,
        BackupHistoryEntity::class,
        BackupSourceEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class TalhaDatabase : RoomDatabase() {
    abstract fun backupRecordDao(): BackupRecordDao
    abstract fun backupCategoryDao(): BackupCategoryDao
    abstract fun backupFileDao(): BackupFileDao
    abstract fun backupJobDao(): BackupJobDao
    abstract fun backupHistoryDao(): BackupHistoryDao
    abstract fun backupSourceDao(): BackupSourceDao

    companion object {
        const val NAME = "talha_cloud.db"

        /** Part 4: adds the backup engine tables. Existing tables and rows are not touched. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `backup_files` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`uri` TEXT NOT NULL, `category` TEXT NOT NULL, `fileName` TEXT NOT NULL, `mimeType` TEXT NOT NULL, " +
                        "`size` INTEGER NOT NULL, `lastModified` INTEGER NOT NULL, `itemCount` INTEGER NOT NULL, " +
                        "`sha256` TEXT, `driveFileId` TEXT, `status` TEXT NOT NULL, `errorMessage` TEXT, " +
                        "`excluded` INTEGER NOT NULL, `backedUpSize` INTEGER, `backedUpModified` INTEGER, " +
                        "`lastBackupAt` INTEGER, `updatedAt` INTEGER NOT NULL)",
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_backup_files_uri` ON `backup_files` (`uri`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_backup_files_category` ON `backup_files` (`category`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_backup_files_sha256` ON `backup_files` (`sha256`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_backup_files_status` ON `backup_files` (`status`)")

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `backup_jobs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`startedAt` INTEGER NOT NULL, `finishedAt` INTEGER, `state` TEXT NOT NULL, `categories` TEXT NOT NULL, " +
                        "`totalFiles` INTEGER NOT NULL, `uploadedCount` INTEGER NOT NULL, `skippedCount` INTEGER NOT NULL, " +
                        "`failedCount` INTEGER NOT NULL, `totalBytes` INTEGER NOT NULL, `doneBytes` INTEGER NOT NULL, " +
                        "`errorMessage` TEXT)",
                )

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `backup_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`jobId` INTEGER NOT NULL, `timestamp` INTEGER NOT NULL, `category` TEXT NOT NULL, " +
                        "`fileName` TEXT NOT NULL, `status` TEXT NOT NULL, `message` TEXT, `bytes` INTEGER NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_backup_history_jobId` ON `backup_history` (`jobId`)")

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `backup_sources` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`category` TEXT NOT NULL, `uri` TEXT NOT NULL, `isTree` INTEGER NOT NULL, " +
                        "`displayName` TEXT NOT NULL, `addedAt` INTEGER NOT NULL)",
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_backup_sources_uri` ON `backup_sources` (`uri`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_backup_sources_category` ON `backup_sources` (`category`)")
            }
        }
    }
}
