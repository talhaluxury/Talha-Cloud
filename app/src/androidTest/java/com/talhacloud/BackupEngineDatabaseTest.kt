package com.talhacloud

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.talhacloud.core.database.TalhaDatabase
import com.talhacloud.core.database.entity.BackupFileEntity
import com.talhacloud.core.database.entity.BackupHistoryEntity
import com.talhacloud.core.database.entity.BackupJobEntity
import com.talhacloud.core.database.entity.BackupSourceEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BackupEngineDatabaseTest {
    private lateinit var db: TalhaDatabase

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, TalhaDatabase::class.java).build()
    }

    @After fun tearDown() = db.close()

    private fun file(uri: String, category: String = "DOCUMENTS", status: String = "PENDING", sha: String? = null, drive: String? = null,
                     size: Long = 10, modified: Long = 5, bSize: Long? = null, bMod: Long? = null, excluded: Boolean = false) =
        BackupFileEntity(uri = uri, category = category, fileName = uri.substringAfterLast('/'), mimeType = "text/plain",
            size = size, lastModified = modified, sha256 = sha, driveFileId = drive, status = status, excluded = excluded,
            backedUpSize = bSize, backedUpModified = bMod, updatedAt = 1)

    @Test fun uriIsUnique_insertIgnoresDuplicates() = runTest {
        val dao = db.backupFileDao()
        dao.insertAll(listOf(file("content://a")))
        dao.insertAll(listOf(file("content://a")))
        assertEquals(1, dao.getAllForCategory("DOCUMENTS").size)
    }

    @Test fun stats_countOnlySelectedFiles_andBackedUpMeansSameSizeAndModified() = runTest {
        val dao = db.backupFileDao()
        dao.insertAll(listOf(
            file("content://done", status = "COMPLETED", drive = "d1", bSize = 10, bMod = 5),
            file("content://changed", status = "COMPLETED", drive = "d2", bSize = 10, bMod = 4),
            file("content://failed", status = "FAILED"),
            file("content://skipped", excluded = true),
        ))
        val row = dao.observeStats().first().single { it.category == "DOCUMENTS" }
        assertEquals(3, row.fileCount)
        assertEquals(30L, row.totalBytes)
        assertEquals(1, row.backedUpCount)
        assertEquals(1, row.failedCount)
    }

    @Test fun findByHash_ignoresFailedAndSelf_countsDriveReferences() = runTest {
        val dao = db.backupFileDao()
        dao.insertAll(listOf(file("content://a", status = "COMPLETED", sha = "h", drive = "d"), file("content://b", status = "FAILED", sha = "h")))
        val a = dao.getAllForCategory("DOCUMENTS").first { it.uri == "content://a" }
        assertNull(dao.findBackedUpByHash("h", a.id))
        assertNotNull(dao.findBackedUpByHash("h", -1))
        assertEquals(1, dao.countByDriveFileId("d"))
    }

    @Test fun interruptedUploadsBecomePendingAgain() = runTest {
        val dao = db.backupFileDao()
        dao.insertAll(listOf(file("content://a", status = "UPLOADING")))
        dao.resetInterrupted()
        assertEquals("PENDING", dao.getAllForCategory("DOCUMENTS").single().status)
    }

    @Test fun exclusionToggles() = runTest {
        val dao = db.backupFileDao()
        dao.insertAll(listOf(file("content://a"), file("content://b")))
        dao.setAllExcluded("DOCUMENTS", true)
        assertEquals(0, dao.getSelected(listOf("DOCUMENTS")).size)
    }

    @Test fun jobsHistoryAndSources_roundTrip() = runTest {
        val jobId = db.backupJobDao().insert(BackupJobEntity(startedAt = 1, state = "RUNNING", categories = "DOCUMENTS"))
        db.backupHistoryDao().insert(BackupHistoryEntity(jobId = jobId, timestamp = 2, category = "DOCUMENTS", fileName = "a", status = "COMPLETED"))
        db.backupSourceDao().insert(BackupSourceEntity(category = "DOCUMENTS", uri = "content://tree", isTree = true, displayName = "Docs", addedAt = 1))
        assertEquals(1, db.backupJobDao().observeRecent(5).first().size)
        assertEquals(1, db.backupHistoryDao().observeRecent(5).first().size)
        assertEquals(1, db.backupSourceDao().getByCategory("DOCUMENTS").size)
        db.backupSourceDao().insert(BackupSourceEntity(category = "DOCUMENTS", uri = "content://tree", isTree = true, displayName = "Dup", addedAt = 2))
        assertEquals(1, db.backupSourceDao().getByCategory("DOCUMENTS").size)
    }

    /** Builds a version-1 database by hand, adds a row, then opens it with Room and the real migration. */
    @Test fun migration1to2_keepsExistingData_andCreatesNewTables() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "migration_test.db"
        context.deleteDatabase(name)
        val path = context.getDatabasePath(name).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(path, null).use { old ->
            old.execSQL("CREATE TABLE IF NOT EXISTS `backup_records` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `fileName` TEXT NOT NULL, `fileType` TEXT NOT NULL, `fileSize` INTEGER NOT NULL, `localUri` TEXT NOT NULL, `cloudFileId` TEXT, `backupStatus` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)")
            old.execSQL("CREATE INDEX IF NOT EXISTS `index_backup_records_backupStatus` ON `backup_records` (`backupStatus`)")
            old.execSQL("CREATE TABLE IF NOT EXISTS `backup_categories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `categoryName` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `lastBackupAt` INTEGER)")
            old.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_backup_categories_categoryName` ON `backup_categories` (`categoryName`)")
            old.execSQL("INSERT INTO backup_records (fileName, fileType, fileSize, localUri, backupStatus, createdAt, updatedAt) VALUES ('keep.jpg','image/jpeg',1,'content://keep','COMPLETED',1,1)")
            old.version = 1
        }
        val migrated = Room.databaseBuilder(context, TalhaDatabase::class.java, name).addMigrations(TalhaDatabase.MIGRATION_1_2).build()
        try {
            assertEquals("keep.jpg", migrated.backupRecordDao().getById(1L)!!.fileName)
            migrated.backupFileDao().insertAll(listOf(file("content://new")))
            assertEquals(1, migrated.backupFileDao().getAllForCategory("DOCUMENTS").size)
        } finally {
            migrated.close()
            context.deleteDatabase(name)
        }
    }
}
