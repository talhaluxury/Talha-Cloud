package com.talhacloud.domain.backup

import com.talhacloud.core.common.ApplicationScope
import com.talhacloud.core.common.IoDispatcher
import com.talhacloud.domain.model.BackupCategoryType
import com.talhacloud.domain.model.DriveConnectionState
import com.talhacloud.domain.repository.BackupCategoryRepository
import com.talhacloud.domain.repository.DriveRepository
import com.talhacloud.domain.repository.SettingsRepository
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The backup engine. One job at a time, started only by an explicit user action.
 *
 * Per file: skip if unchanged since the last backup (size + modified time), otherwise hash the real
 * bytes (SHA-256), skip if the same content is already in Drive, otherwise upload (resumable) and
 * record the Drive file id. Progress is published after real work only.
 */
@Singleton
class BackupEngine @Inject constructor(
    private val source: FileSource,
    private val store: FileStore,
    private val uploader: BackupUploader,
    private val categoryRepository: BackupCategoryRepository,
    private val settingsRepository: SettingsRepository,
    private val driveRepository: DriveRepository,
    private val connectivity: ConnectivityChecker,
    private val clock: BackupClock,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    @ApplicationScope private val scope: CoroutineScope,
) : BackupController {

    private val _progress = MutableStateFlow(BackupProgress())
    override val progress: StateFlow<BackupProgress> = _progress.asStateFlow()

    private val running = AtomicBoolean(false)
    private val paused = MutableStateFlow(false)

    @Volatile
    private var job: Job? = null

    override suspend fun start(categories: Set<BackupCategoryType>, onlyFailed: Boolean): StartBackupResult {
        if (running.get()) return StartBackupResult.AlreadyRunning
        val settings = settingsRepository.settings.first()
        val selected = BackupCategoryType.entries.filter { it in categories && it in settings.enabledCategories }
        if (selected.isEmpty()) return StartBackupResult.NothingSelected
        if (driveRepository.connectionState.value !is DriveConnectionState.Connected) return StartBackupResult.NotConnected
        if (!connectivity.isOnline()) return StartBackupResult.NoInternet
        if (settings.wifiOnly && !connectivity.isUnmetered()) return StartBackupResult.WifiOnlyBlocked
        if (!running.compareAndSet(false, true)) return StartBackupResult.AlreadyRunning
        paused.value = false
        _progress.value = BackupProgress(state = BackupJobState.SCANNING, phase = ProgressPhase.SCANNING)
        job = scope.launch {
            try {
                runJob(selected, onlyFailed)
            } finally {
                running.set(false)
            }
        }
        return StartBackupResult.Started
    }

    override fun pause() {
        if (!running.get()) return
        paused.value = true
        _progress.update { if (it.state == BackupJobState.RUNNING) it.copy(state = BackupJobState.PAUSED) else it }
    }

    override fun resume() {
        paused.value = false
        _progress.update { if (it.state == BackupJobState.PAUSED) it.copy(state = BackupJobState.RUNNING) else it }
    }

    override fun cancel() {
        job?.cancel()
    }

    private class Totals {
        var uploaded = 0
        var skipped = 0
        var failed = 0
        var doneBytes = 0L
        val failedByCategory = mutableMapOf<BackupCategoryType, Int>()
    }

    private suspend fun runJob(categories: List<BackupCategoryType>, onlyFailed: Boolean) {
        val startedAt = clock.nowMillis()
        var jobId = 0L
        var finalState = BackupJobState.COMPLETED
        var abortError: BackupError? = null
        var abortDetail: String? = null
        val totals = Totals()
        val scanFailed = mutableSetOf<BackupCategoryType>()
        try {
            store.recoverInterrupted()
            uploader.beginJob()
            jobId = store.createJob(categories, startedAt)
            _progress.update { it.copy(jobId = jobId) }

            if (!onlyFailed) {
                for (category in categories) {
                    currentCoroutineContext().ensureActive()
                    _progress.update { it.copy(currentCategory = category, phase = ProgressPhase.SCANNING) }
                    try {
                        store.syncCategory(category, source.scan(category))
                    } catch (e: BackupException) {
                        scanFailed += category
                        store.addHistory(jobId, clock.nowMillis(), category, category.name, "FAILED", e.error.name, 0)
                        if (e.error.stopsJob) throw e
                    }
                }
            }

            val selected = store.selectedFiles(categories.toSet()).filter { it.category !in scanFailed }
            val toSkip = selected.filter { !onlyFailed && DuplicateDetector.isUnchanged(it) }
            val toProcess = if (onlyFailed) selected.filter { it.status == FileBackupStatus.FAILED }
            else selected.filterNot { DuplicateDetector.isUnchanged(it) }
            totals.skipped = toSkip.size

            _progress.update {
                it.copy(
                    state = BackupJobState.RUNNING,
                    totalFiles = toProcess.size,
                    totalBytes = toProcess.sumOf { f -> f.size },
                    skippedCount = totals.skipped,
                    phase = null,
                )
            }

            for (file in toProcess) {
                checkpoint()
                val baseBytes = totals.doneBytes
                _progress.update {
                    it.copy(
                        currentCategory = file.category, currentFileName = file.name, phase = ProgressPhase.CHECKING,
                        currentFileBytes = 0, currentFileSize = file.size,
                    )
                }
                val control = object : UploadControl {
                    override suspend fun checkpoint() = this@BackupEngine.checkpoint()
                    override fun onBytesUploaded(bytes: Long) {
                        _progress.update { it.copy(currentFileBytes = bytes, doneBytes = baseBytes + bytes) }
                    }
                }
                try {
                    val outcome = processFile(jobId, file, control)
                    if (outcome == Outcome.UPLOADED) totals.uploaded++ else totals.skipped++
                    totals.doneBytes += file.size
                } catch (e: BackupException) {
                    totals.failed++
                    totals.failedByCategory[file.category] = (totals.failedByCategory[file.category] ?: 0) + 1
                    val now = clock.nowMillis()
                    store.markFailed(file, e.error, e.detail, now)
                    store.addHistory(jobId, now, file.category, file.name, "FAILED", e.error.name + (e.detail?.let { ": $it" } ?: ""), file.size)
                    _progress.update { it.copy(error = e.error, errorDetail = e.detail) }
                    if (e.error.stopsJob) {
                        abortError = e.error
                        abortDetail = e.detail
                        finalState = BackupJobState.FAILED
                    }
                }
                publishTotals(totals, baseBytes)
                if (abortError != null) break
            }

            if (finalState != BackupJobState.FAILED) {
                finalState = if (totals.failed > 0 || scanFailed.isNotEmpty()) BackupJobState.COMPLETED_WITH_ERRORS else BackupJobState.COMPLETED
            }
            val now = clock.nowMillis()
            if (abortError == null) {
                for (category in categories) {
                    val clean = category !in scanFailed && (totals.failedByCategory[category] ?: 0) == 0
                    if (clean) categoryRepository.setLastBackupAt(category, now)
                }
            }
        } catch (e: CancellationException) {
            finalState = BackupJobState.CANCELLED
            throw e
        } catch (e: BackupException) {
            finalState = BackupJobState.FAILED
            abortError = e.error
            abortDetail = e.detail
        } catch (e: Exception) {
            finalState = BackupJobState.FAILED
            abortError = BackupError.UNKNOWN
        } finally {
            withContext(NonCancellable) {
                val end = _progress.updateAndGetFinal(finalState, abortError, abortDetail)
                if (jobId != 0L) {
                    runCatching { store.finishJob(jobId, finalState, clock.nowMillis(), end) }
                }
            }
        }
    }

    private fun MutableStateFlow<BackupProgress>.updateAndGetFinal(
        state: BackupJobState,
        error: BackupError?,
        detail: String?,
    ): BackupProgress {
        update { it.copy(state = state, phase = null, currentFileName = null, error = error ?: it.error, errorDetail = detail ?: it.errorDetail) }
        return value
    }

    private fun publishTotals(totals: Totals, baseBytes: Long) {
        _progress.update {
            it.copy(
                uploadedCount = totals.uploaded, skippedCount = totals.skipped, failedCount = totals.failed,
                doneBytes = totals.doneBytes.coerceAtLeast(baseBytes), currentFileBytes = 0, phase = null,
            )
        }
    }

    private enum class Outcome { UPLOADED, SKIPPED }

    private suspend fun processFile(jobId: Long, file: TrackedFile, control: UploadControl): Outcome {
        store.markUploading(file)
        val hash = hashFile(file)
        val now = clock.nowMillis()
        val sameElsewhere = store.findBackedUpByHash(hash.sha256, file.id)
        val references = file.driveFileId?.let { store.countDriveReferences(it) } ?: 0
        when (val decision = DuplicateDetector.decide(file, hash.sha256, sameElsewhere, references)) {
            is DuplicateDetector.Decision.UnchangedContent -> {
                store.markUnchanged(file, hash.sha256, hash.bytes, now)
                store.addHistory(jobId, now, file.category, file.name, "SKIPPED_UNCHANGED", null, hash.bytes)
                return Outcome.SKIPPED
            }
            is DuplicateDetector.Decision.DuplicateOf -> {
                store.markDuplicate(file, hash.sha256, hash.bytes, decision.driveFileId, now)
                store.addHistory(jobId, now, file.category, file.name, "SKIPPED_DUPLICATE", null, hash.bytes)
                return Outcome.SKIPPED
            }
            is DuplicateDetector.Decision.Upload -> {
                val driveId = uploadWithRetry(UploadRequest(file, hash.bytes, hash.sha256, decision.updateDriveFileId), control)
                val done = clock.nowMillis()
                store.markUploaded(file, hash.sha256, hash.bytes, driveId, done)
                store.addHistory(jobId, done, file.category, file.name, "COMPLETED", null, hash.bytes)
                return Outcome.UPLOADED
            }
        }
    }

    private suspend fun hashFile(file: TrackedFile): HashResult {
        val coroutineJob = currentCoroutineContext()[Job]
        try {
            return withContext(ioDispatcher) {
                source.open(file.uri).use { input -> Sha256.digest(input) { coroutineJob?.ensureActive() } }
            }
        } catch (e: FileNotFoundException) {
            throw BackupException(BackupError.FILE_UNAVAILABLE, "File no longer available", e)
        } catch (e: SecurityException) {
            throw BackupException(BackupError.PERMISSION_DENIED, null, e)
        } catch (e: IOException) {
            throw BackupException(BackupError.FILE_UNAVAILABLE, e.message, e)
        }
    }

    private suspend fun uploadWithRetry(request: UploadRequest, control: UploadControl): String {
        var attempt = 0
        while (true) {
            attempt++
            _progress.update { it.copy(phase = ProgressPhase.UPLOADING, currentFileSize = request.size, currentFileBytes = 0) }
            try {
                return uploader.upload(request, control)
            } catch (e: BackupException) {
                if (!RetryPolicy.shouldRetry(e.error, attempt)) throw e
                _progress.update { it.copy(phase = ProgressPhase.RETRYING, error = e.error) }
                delay(RetryPolicy.delayMillis(attempt))
                checkpoint()
            }
        }
    }

    /** Waits while paused; throws if cancelled. */
    private suspend fun checkpoint() {
        currentCoroutineContext().ensureActive()
        if (paused.value) {
            _progress.update { if (it.state == BackupJobState.RUNNING) it.copy(state = BackupJobState.PAUSED) else it }
            paused.first { !it }
            _progress.update { if (it.state == BackupJobState.PAUSED) it.copy(state = BackupJobState.RUNNING) else it }
        }
        currentCoroutineContext().ensureActive()
    }
}
