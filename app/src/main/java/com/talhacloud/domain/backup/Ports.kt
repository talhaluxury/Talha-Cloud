package com.talhacloud.domain.backup

import com.talhacloud.domain.model.BackupCategoryType
import java.io.InputStream
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** What the UI uses to run and control backups. */
interface BackupController {
    val progress: StateFlow<BackupProgress>

    /** Starts a backup of [categories] (only those the user has enabled). [onlyFailed] retries failed files only. */
    suspend fun start(categories: Set<BackupCategoryType>, onlyFailed: Boolean = false): StartBackupResult

    /** Pauses at the next chunk boundary. The upload session is kept so it resumes where it stopped. */
    fun pause()
    fun resume()
    fun cancel()
}

/** What the UI uses to read backup state and manage what is selected. */
interface BackupLibrary {
    fun observeOverview(): Flow<List<CategoryOverview>>
    fun observeFiles(category: BackupCategoryType): Flow<List<TrackedFile>>
    fun observeSources(category: BackupCategoryType): Flow<List<BackupSource>>
    fun observeFailed(): Flow<List<TrackedFile>>
    fun observeJobs(limit: Int): Flow<List<BackupJobSummary>>
    fun observeHistory(limit: Int): Flow<List<HistoryEntry>>

    /** Scans the category and syncs the tracking table. Reads contacts/media only if permission is granted. */
    suspend fun refresh(category: BackupCategoryType): RefreshResult
    suspend fun setExcluded(fileId: Long, excluded: Boolean)
    suspend fun setAllExcluded(category: BackupCategoryType, excluded: Boolean)
    suspend fun addSource(category: BackupCategoryType, uri: String, isTree: Boolean): Boolean
    suspend fun removeSource(sourceId: Long)
}

/** Finds files and opens them for reading. */
interface FileSource {
    /** Throws [BackupException] (PERMISSION_DENIED, INSUFFICIENT_STORAGE, ...). */
    suspend fun scan(category: BackupCategoryType): List<SourceFile>

    /** Throws FileNotFoundException / SecurityException / IOException. */
    fun open(uri: String): InputStream
}

/** Room-backed tracking of files, jobs and history. */
interface FileStore {
    suspend fun recoverInterrupted()
    suspend fun syncCategory(category: BackupCategoryType, scanned: List<SourceFile>)
    suspend fun selectedFiles(categories: Set<BackupCategoryType>): List<TrackedFile>
    suspend fun findBackedUpByHash(sha256: String, excludingId: Long): TrackedFile?
    suspend fun countDriveReferences(driveFileId: String): Int
    suspend fun markUploading(file: TrackedFile)
    suspend fun markUploaded(file: TrackedFile, sha256: String, size: Long, driveFileId: String, at: Long)
    suspend fun markUnchanged(file: TrackedFile, sha256: String, size: Long, at: Long)
    suspend fun markDuplicate(file: TrackedFile, sha256: String, size: Long, driveFileId: String, at: Long)
    suspend fun markFailed(file: TrackedFile, error: BackupError, detail: String?, at: Long)
    suspend fun createJob(categories: List<BackupCategoryType>, startedAt: Long): Long
    suspend fun finishJob(jobId: Long, state: BackupJobState, finishedAt: Long, progress: BackupProgress)
    suspend fun addHistory(jobId: Long, at: Long, category: BackupCategoryType?, fileName: String, status: String, message: String?, bytes: Long)
}

class UploadRequest(
    val file: TrackedFile,
    /** Exact byte count measured while hashing. */
    val size: Long,
    val sha256: String,
    /** Replace this Drive file's content instead of creating a new file. */
    val updateDriveFileId: String?,
)

interface UploadControl {
    /** Suspends while paused; throws CancellationException when cancelled. */
    suspend fun checkpoint()
    fun onBytesUploaded(bytes: Long)
}

interface BackupUploader {
    /** Call at the start of each job so Drive folder ids are looked up fresh. */
    fun beginJob()

    /** Uploads the real file bytes. Returns the Drive file id. Throws [BackupException]. */
    suspend fun upload(request: UploadRequest, control: UploadControl): String
}

interface ConnectivityChecker {
    fun isOnline(): Boolean
    fun isUnmetered(): Boolean
}

interface PermissionChecker {
    val sdkInt: Int
    fun isGranted(permission: String): Boolean
}

interface BackupClock {
    fun nowMillis(): Long
}
