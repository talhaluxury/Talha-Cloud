package com.talhacloud

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.talhacloud.core.database.TalhaDatabase
import com.talhacloud.core.database.entity.BackupCategoryEntity
import com.talhacloud.core.database.entity.BackupRecordEntity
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
class RoomDatabaseTest {
    private lateinit var db: TalhaDatabase

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, TalhaDatabase::class.java).build()
    }

    @After fun tearDown() = db.close()

    private fun record(name: String, status: String = "PENDING") =
        BackupRecordEntity(fileName = name, fileType = "image/jpeg", fileSize = 10, localUri = "content://x/$name", backupStatus = status, createdAt = 1, updatedAt = 1)

    @Test fun insertReadUpdateDelete_record() = runTest {
        val dao = db.backupRecordDao()
        val id = dao.insert(record("a.jpg"))
        val saved = dao.getById(id)
        assertNotNull(saved)
        assertNull(saved!!.cloudFileId)

        dao.update(saved.copy(backupStatus = "COMPLETED", cloudFileId = "drive123", updatedAt = 2))
        assertEquals("COMPLETED", dao.getById(id)!!.backupStatus)
        assertEquals(1, dao.observeByStatus("COMPLETED").first().size)

        dao.deleteById(id)
        assertNull(dao.getById(id))
    }

    @Test fun recentQuery_respectsLimit() = runTest {
        val dao = db.backupRecordDao()
        repeat(7) { dao.insert(record("f$it")) }
        assertEquals(5, dao.observeRecent(5).first().size)
    }

    @Test fun categorySeeding_isIdempotent() = runTest {
        val dao = db.backupCategoryDao()
        repeat(2) { dao.insertIgnore(BackupCategoryEntity(categoryName = "PHOTOS", enabled = true)) }
        assertEquals(1, dao.observeAll().first().size)
        dao.setLastBackupAt("PHOTOS", 99L)
        assertEquals(99L, dao.getByName("PHOTOS")!!.lastBackupAt)
    }
}
