package com.talhacloud.feature

import com.talhacloud.core.common.formatBytes
import com.talhacloud.feature.dashboard.StorageInfo
import com.talhacloud.feature.files.CloudFileItem
import com.talhacloud.feature.files.FilesCategory
import com.talhacloud.feature.files.FilesUiState
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Part2UiStateTest {
    @Test fun storageInfo_computesPercentAndAvailable() {
        val info = StorageInfo(usedBytes = 25, totalBytes = 100)
        assertEquals(25, info.percent)
        assertEquals(75L, info.availableBytes)
    }

    @Test fun storageInfo_zeroTotalIsSafe() {
        assertEquals(0f, StorageInfo(10, 0).fraction, 0f)
    }

    @Test fun dashboardDefaultHasNoStorage() {
        assertNull(com.talhacloud.feature.dashboard.DashboardUiState().storage)
    }

    @Test fun formatBytes_scales() {
        assertEquals("1.5 KB", formatBytes(1536, Locale.US))
        assertEquals("512 B", formatBytes(512, Locale.US))
    }

    @Test fun filesFilter_appliesCategoryAndQuery() {
        val state = FilesUiState(
            files = listOf(
                CloudFileItem("1", "holiday.jpg", FilesCategory.PHOTOS),
                CloudFileItem("2", "report.pdf", FilesCategory.DOCUMENTS),
            ),
            selectedCategory = FilesCategory.PHOTOS,
        )
        assertEquals(listOf("1"), state.visibleFiles.map { it.id })
        assertEquals(emptyList<String>(), state.copy(query = "report").visibleFiles.map { it.id })
    }

    @Test fun filesDefaultIsEmptyAndDisconnected() {
        val state = FilesUiState()
        assertEquals(0, state.files.size)
        assertEquals(false, state.isDriveConnected)
    }
}
