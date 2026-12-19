package com.talhacloud.backup

import com.talhacloud.domain.backup.BackupEngine
import com.talhacloud.domain.backup.BackupError
import com.talhacloud.domain.backup.BackupJobState
import com.talhacloud.domain.backup.FileBackupStatus
import com.talhacloud.domain.backup.Sha256
import com.talhacloud.domain.backup.StartBackupResult
import com.talhacloud.domain.model.BackupCategoryType
import com.talhacloud.domain.model.DriveConnectionState
import com.talhacloud.domain.model.UserSettings
import com.talhacloud.testutil.FakeBackupCategoryRepository
import com.talhacloud.testutil.FakeDriveRepository
import com.talhacloud.testutil.FakeSettingsRepository
import com.talhacloud.domain.model.DriveAccount
import com.talhacloud.domain.model.DriveFolder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BackupEngineTest {
    private val docs = BackupCategoryType.DOCUMENTS

    private class Rig(scope: TestScope, settings: UserSettings = UserSettings()) {
        // A normal (foreground) scope on the test scheduler: advanceUntilIdle() does not drive backgroundScope jobs.
        private val dispatcher = StandardTestDispatcher(scope.testScheduler)
        private val appScope = CoroutineScope(SupervisorJob() + dispatcher)
        val source = FakeFileSource()
        val store = FakeFileStore()
        val uploader = FakeUploader()
        val connectivity = FakeConnectivity()
        val drive = FakeDriveRepository().also {
            it.connection.value = DriveConnectionState.Connected(DriveAccount("me@example.com", "Me"), DriveFolder("root", "Talha Cloud Backups"))
        }
        val categories = FakeBackupCategoryRepository()
        val engine = BackupEngine(
            source, store, uploader, categories, FakeSettingsRepository(settings), drive, connectivity, FakeClock(),
            dispatcher, appScope,
        )
    }

    @Test
    fun uploadsRealFiles_andReportsExactCounts() = runTest {
        val rig = Rig(this)
        rig.source.add("content://docs/a.txt", "hello")
        rig.source.add("content://docs/b.txt", "world!")
        assertEquals(StartBackupResult.Started, rig.engine.start(setOf(docs)))
        advanceUntilIdle()
        val p = rig.engine.progress.value
        assertEquals(BackupJobState.COMPLETED, p.state)
        assertEquals(2, p.uploadedCount)
        assertEquals(0, p.failedCount)
        assertEquals(11L, p.doneBytes)
        assertEquals(1.0f, p.fraction, 0.0001f)
        assertEquals(Sha256.ofBytes("hello".toByteArray()), rig.uploader.uploaded.first().sha256)
        assertEquals(FileBackupStatus.COMPLETED, rig.store.row("content://docs/a.txt").status)
        assertEquals(listOf(BackupJobState.COMPLETED), rig.store.jobStates)
    }

    @Test
    fun unchangedFiles_areSkipped_onSecondRun() = runTest {
        val rig = Rig(this)
        rig.source.add("content://docs/a.txt", "hello")
        rig.engine.start(setOf(docs)); advanceUntilIdle()
        rig.engine.start(setOf(docs)); advanceUntilIdle()
        assertEquals(1, rig.uploader.uploaded.size)
        assertEquals(0, rig.engine.progress.value.totalFiles)
        assertEquals(1, rig.engine.progress.value.skippedCount)
    }

    @Test
    fun modifiedFile_isReuploaded_replacingTheSameDriveFile() = runTest {
        val rig = Rig(this)
        rig.source.add("content://docs/a.txt", "v1", modified = 1)
        rig.engine.start(setOf(docs)); advanceUntilIdle()
        val id = rig.store.row("content://docs/a.txt").driveFileId
        rig.source.add("content://docs/a.txt", "v2 changed", modified = 2)
        rig.engine.start(setOf(docs)); advanceUntilIdle()
        assertEquals(2, rig.uploader.uploaded.size)
        assertEquals(id, rig.uploader.uploaded.last().updateDriveFileId)
    }

    @Test
    fun sameContentDifferentName_isSkippedAsDuplicate_notUploaded() = runTest {
        val rig = Rig(this)
        rig.source.add("content://docs/a.txt", "same bytes")
        rig.source.add("content://docs/copy-of-a.txt", "same bytes")
        rig.engine.start(setOf(docs)); advanceUntilIdle()
        assertEquals(1, rig.uploader.uploaded.size)
        assertEquals(1, rig.engine.progress.value.skippedCount)
        assertEquals(FileBackupStatus.SKIPPED_DUPLICATE, rig.store.row("content://docs/copy-of-a.txt").status)
    }

    @Test
    fun sameNameDifferentContent_isNotADuplicate() = runTest {
        val rig = Rig(this)
        rig.source.add("content://one/report.txt", "first")
        rig.source.add("content://two/report.txt", "second")
        rig.engine.start(setOf(docs)); advanceUntilIdle()
        assertEquals(2, rig.uploader.uploaded.size)
    }

    @Test
    fun retryableError_isRetried_thenSucceeds() = runTest {
        val rig = Rig(this)
        rig.source.add("content://docs/a.txt", "hello")
        rig.uploader.errorFor = { _, attempt -> if (attempt < 3) BackupError.SERVER else null }
        rig.engine.start(setOf(docs)); advanceUntilIdle()
        assertEquals(BackupJobState.COMPLETED, rig.engine.progress.value.state)
        assertEquals(1, rig.engine.progress.value.uploadedCount)
    }

    @Test
    fun nonRetryableError_marksFailed_andContinuesWithNextFile() = runTest {
        val rig = Rig(this)
        rig.source.add("content://docs/a.txt", "aaa")
        rig.source.add("content://docs/b.txt", "bbb")
        rig.uploader.errorFor = { r, _ -> if (r.file.name == "a.txt") BackupError.FILE_UNAVAILABLE else null }
        rig.engine.start(setOf(docs)); advanceUntilIdle()
        val p = rig.engine.progress.value
        assertEquals(BackupJobState.COMPLETED_WITH_ERRORS, p.state)
        assertEquals(1, p.failedCount)
        assertEquals(1, p.uploadedCount)
        assertEquals(FileBackupStatus.FAILED, rig.store.row("content://docs/a.txt").status)
    }

    @Test
    fun quotaExceeded_stopsTheJob() = runTest {
        val rig = Rig(this)
        rig.source.add("content://docs/a.txt", "aaa")
        rig.source.add("content://docs/b.txt", "bbb")
        rig.uploader.errorFor = { _, _ -> BackupError.QUOTA_EXCEEDED }
        rig.engine.start(setOf(docs)); advanceUntilIdle()
        val p = rig.engine.progress.value
        assertEquals(BackupJobState.FAILED, p.state)
        assertEquals(BackupError.QUOTA_EXCEEDED, p.error)
        assertEquals(1, p.failedCount)   // b.txt was never attempted
        assertEquals(FileBackupStatus.PENDING, rig.store.row("content://docs/b.txt").status)
    }

    @Test
    fun retryFailed_uploadsOnlyFailedFiles() = runTest {
        val rig = Rig(this)
        rig.source.add("content://docs/a.txt", "aaa")
        rig.source.add("content://docs/b.txt", "bbb")
        rig.uploader.errorFor = { r, _ -> if (r.file.name == "a.txt") BackupError.FILE_UNAVAILABLE else null }
        rig.engine.start(setOf(docs)); advanceUntilIdle()
        rig.uploader.errorFor = { _, _ -> null }
        rig.engine.start(setOf(docs), onlyFailed = true); advanceUntilIdle()
        assertEquals(listOf("b.txt", "a.txt"), rig.uploader.uploaded.map { it.file.name })
        assertEquals(BackupJobState.COMPLETED, rig.engine.progress.value.state)
    }

    @Test
    fun fileDeletedBeforeUpload_failsWithFileUnavailable_andIsNotUploaded() = runTest {
        val rig = Rig(this)
        rig.source.add("content://docs/a.txt", "aaa")
        rig.source.unavailable += "content://docs/a.txt"
        rig.engine.start(setOf(docs)); advanceUntilIdle()
        assertEquals(0, rig.uploader.uploaded.size)
        assertEquals(FileBackupStatus.FAILED, rig.store.row("content://docs/a.txt").status)
        assertEquals(BackupJobState.COMPLETED_WITH_ERRORS, rig.engine.progress.value.state)
        assertEquals(BackupError.FILE_UNAVAILABLE, rig.engine.progress.value.error)
    }

    @Test
    fun cancel_endsInCancelledState() = runTest {
        val rig = Rig(this)
        rig.source.add("content://docs/a.txt", "aaa")
        val hold = CompletableDeferred<Unit>()
        rig.uploader.gate = { hold.await() }
        rig.engine.start(setOf(docs)); runCurrent()
        rig.engine.cancel(); advanceUntilIdle()
        assertEquals(BackupJobState.CANCELLED, rig.engine.progress.value.state)
        assertEquals(listOf(BackupJobState.CANCELLED), rig.store.jobStates)
    }

    @Test
    fun pause_holdsBeforeNextFile_resumeContinues() = runTest {
        val rig = Rig(this)
        rig.source.add("content://docs/a.txt", "aaa")
        rig.engine.start(setOf(docs))
        rig.engine.pause()
        advanceUntilIdle()
        assertEquals(BackupJobState.PAUSED, rig.engine.progress.value.state)
        assertEquals(0, rig.uploader.uploaded.size)
        rig.engine.resume(); advanceUntilIdle()
        assertEquals(BackupJobState.COMPLETED, rig.engine.progress.value.state)
        assertEquals(1, rig.uploader.uploaded.size)
    }

    @Test
    fun preflight_blocksWhenNotConnected_offline_wifiOnly_orNothingEnabled() = runTest {
        val rig = Rig(this)
        rig.source.add("content://docs/a.txt", "aaa")
        rig.connectivity.online = false
        assertEquals(StartBackupResult.NoInternet, rig.engine.start(setOf(docs)))
        rig.connectivity.online = true; rig.connectivity.unmetered = false
        assertEquals(StartBackupResult.WifiOnlyBlocked, rig.engine.start(setOf(docs)))
        rig.drive.connection.value = DriveConnectionState.NotConnected
        assertEquals(StartBackupResult.NotConnected, rig.engine.start(setOf(docs)))
        val off = Rig(this, UserSettings(enabledCategories = emptySet()))
        assertEquals(StartBackupResult.NothingSelected, off.engine.start(setOf(docs)))
        assertEquals(0, rig.uploader.uploaded.size)
    }

    @Test
    fun scanPermissionDenied_isReportedAndNothingUploadedForThatCategory() = runTest {
        val rig = Rig(this)
        rig.source.scanError = com.talhacloud.domain.backup.BackupException(BackupError.PERMISSION_DENIED)
        rig.engine.start(setOf(docs)); advanceUntilIdle()
        assertEquals(BackupJobState.COMPLETED_WITH_ERRORS, rig.engine.progress.value.state)
        assertEquals(0, rig.uploader.uploaded.size)
        assertNotNull(rig.store.history.firstOrNull { it.endsWith("FAILED") })
    }

    @Test
    fun secondStart_whileRunning_isRejected() = runTest {
        val rig = Rig(this)
        rig.source.add("content://docs/a.txt", "aaa")
        val hold = CompletableDeferred<Unit>()
        rig.uploader.gate = { hold.await() }
        assertEquals(StartBackupResult.Started, rig.engine.start(setOf(docs))); runCurrent()
        assertEquals(StartBackupResult.AlreadyRunning, rig.engine.start(setOf(docs)))
        assertTrue(rig.engine.progress.value.isActive)
        hold.complete(Unit); advanceUntilIdle()
    }
}
