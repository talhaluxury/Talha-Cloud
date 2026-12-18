package com.talhacloud.data

import com.talhacloud.data.remote.DriveException
import com.talhacloud.data.remote.DriveRemoteDataSource
import com.talhacloud.domain.model.BACKUP_FOLDER_NAME
import com.talhacloud.domain.model.DriveError
import com.talhacloud.testutil.FakeDriveApiService
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DriveRemoteDataSourceTest {
    private val api = FakeDriveApiService()
    private val remote = DriveRemoteDataSource(api)

    @Test fun noExistingFolder_createsExactlyOne_namedTalhaCloudBackups() = runTest {
        val folder = remote.ensureBackupFolder("t", savedFolderId = null)
        assertEquals(BACKUP_FOLDER_NAME, folder.name)
        assertEquals(1, api.createCalls)
        assertEquals(1, api.listCalls)
    }

    @Test fun existingFolder_isReused_notDuplicated() = runTest {
        api.addFolder("existing-1")
        val folder = remote.ensureBackupFolder("t", savedFolderId = null)
        assertEquals("existing-1", folder.id)
        assertEquals(0, api.createCalls)
    }

    @Test fun savedFolderId_stillValid_skipsSearchAndCreate() = runTest {
        api.addFolder("saved-1")
        val folder = remote.ensureBackupFolder("t", savedFolderId = "saved-1")
        assertEquals("saved-1", folder.id)
        assertEquals(0, api.listCalls)
        assertEquals(0, api.createCalls)
    }

    @Test fun savedFolderTrashed_fallsBackToSearch_thenCreates() = runTest {
        api.addFolder("saved-1", trashed = true)
        val folder = remote.ensureBackupFolder("t", savedFolderId = "saved-1")
        assertEquals(1, api.createCalls)
        assertTrue(folder.id != "saved-1")
    }

    @Test fun savedFolderDeleted_reusesAnotherMatchingFolder() = runTest {
        api.addFolder("other-1")
        val folder = remote.ensureBackupFolder("t", savedFolderId = "gone")
        assertEquals("other-1", folder.id)
        assertEquals(0, api.createCalls)
    }

    @Test fun calledTwice_createsOnlyOnce() = runTest {
        val first = remote.ensureBackupFolder("t", null)
        val second = remote.ensureBackupFolder("t", first.id)
        assertEquals(first.id, second.id)
        assertEquals(1, api.createCalls)
    }

    @Test fun createFailure_propagatesTypedError() = runTest {
        api.createError = DriveError.PermissionDenied
        try {
            remote.ensureBackupFolder("t", null)
            fail("expected DriveException")
        } catch (e: DriveException) {
            assertEquals(DriveError.PermissionDenied, e.error)
        }
    }

    @Test fun fetchAbout_mapsAccountAndQuota() = runTest {
        val info = remote.fetchAbout("t")
        assertEquals("me@example.com", info.account.email)
        assertEquals(25L, info.quota?.usedBytes)
        assertEquals(100L, info.quota?.totalBytes)
        assertEquals(25, info.quota?.percent)
        assertEquals(75L, info.quota?.availableBytes)
    }

    @Test fun fetchAbout_unlimitedPlan_hasNoTotal() = runTest {
        api.about = api.about.copy(storageQuota = com.talhacloud.data.remote.StorageQuotaResponse(limit = null, usage = 10L))
        val quota = remote.fetchAbout("t").quota
        assertNull(quota?.totalBytes)
        assertNull(quota?.percent)
        assertNull(quota?.availableBytes)
    }

    @Test fun fetchAbout_withoutQuotaBlock_returnsNullQuota() = runTest {
        api.about = api.about.copy(storageQuota = null)
        assertNull(remote.fetchAbout("t").quota)
    }
}
