package com.talhacloud.feature

import com.talhacloud.domain.model.DriveStorageQuota
import com.talhacloud.domain.model.DriveStorageState
import com.talhacloud.feature.drive.DriveUiState
import com.talhacloud.feature.files.FilesUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Part3UiStateTest {
    @Test fun defaultDriveUiState_hasNoStorageNumbers() {
        assertEquals(DriveStorageState.NotConnected, DriveUiState().storage)
    }

    @Test fun quota_percentUsedAndAvailable() {
        val quota = DriveStorageQuota(usedBytes = 3, totalBytes = 12)
        assertEquals(25, quota.percent)
        assertEquals(9L, quota.availableBytes)
    }

    @Test fun quota_usedAboveTotal_isClamped() {
        val quota = DriveStorageQuota(usedBytes = 20, totalBytes = 10)
        assertEquals(100, quota.percent)
        assertEquals(0L, quota.availableBytes)
    }

    @Test fun quota_unlimited_hasNoPercent() {
        val quota = DriveStorageQuota(usedBytes = 20, totalBytes = null)
        assertNull(quota.percent)
        assertNull(quota.availableBytes)
    }

    @Test fun storageUnavailable_keepsReasonHonest() {
        assertEquals(null, (DriveStorageState.Unavailable(null)).reason)
    }

    @Test fun filesDefault_hasNoFolderAndNoFiles() {
        val state = FilesUiState()
        assertNull(state.backupFolderName)
        assertEquals(0, state.files.size)
    }
}
