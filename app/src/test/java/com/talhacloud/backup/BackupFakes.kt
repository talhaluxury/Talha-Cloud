package com.talhacloud.backup

import com.talhacloud.domain.backup.BackupClock
import com.talhacloud.domain.backup.BackupError
import com.talhacloud.domain.backup.BackupException
import com.talhacloud.domain.backup.BackupJobState
import com.talhacloud.domain.backup.BackupProgress
import com.talhacloud.domain.backup.BackupUploader
import com.talhacloud.domain.backup.ConnectivityChecker
import com.talhacloud.domain.backup.FileBackupStatus
import com.talhacloud.domain.backup.FileSource
import com.talhacloud.domain.backup.FileStore
import com.talhacloud.domain.backup.PermissionChecker
import com.talhacloud.domain.backup.SourceFile
import com.talhacloud.domain.backup.TrackedFile
import com.talhacloud.domain.backup.UploadControl
import com.talhacloud.domain.backup.UploadRequest
import com.talhacloud.domain.model.BackupCategoryType
import java.io.ByteArrayInputStream
import java.io.FileNotFoundException
import java.io.InputStream

class FakeClock(var now: Long = 1_000L) : BackupClock {
    override fun nowMillis(): Long = now++
}

class FakeConnectivity(var online: Boolean = true, var unmetered: Boolean = true) : ConnectivityChecker {
    override fun isOnline() = online
    override fun isUnmetered() = unmetered
}

class FakePermissions(var granted: Set<String> = emptySet(), override var sdkInt: Int = 34) : PermissionChecker {
    override fun isGranted(permission: String) = permission in granted
}

/** Content by uri; a missing uri behaves like a deleted file. */
class FakeFileSource : FileSource {
    val files = linkedMapOf<String, Pair<SourceFile, ByteArray>>()
    var scanError: BackupException? = null
    val unavailable = mutableSetOf<String>()

    fun add(uri: String, content: String, category: BackupCategoryType = BackupCategoryType.DOCUMENTS, modified: Long = 1L) {
        val bytes = content.toByteArray()
        files[uri] = SourceFile(uri, category, uri.substringAfterLast('/'), "text/plain", bytes.size.toLong(), modified) to bytes
    }

    override suspend fun scan(category: BackupCategoryType): List<SourceFile> {
        scanError?.let { throw it }
        return files.values.map { it.first }.filter { it.category == category }
    }

    override fun open(uri: String): InputStream =
        if (uri in unavailable) throw FileNotFoundException(uri)
        else ByteArrayInputStream((files[uri] ?: throw FileNotFoundException(uri)).second)
}

/** In-memory twin of RoomFileStore with the same rules. */
class FakeFileStore : FileStore {
    val rows = linkedMapOf<String, TrackedFile>()
    val history = mutableListOf<String>()
    val jobStates = mutableListOf<BackupJobState>()
    private var nextId = 1L
    var lastJobProgress: BackupProgress? = null

    fun row(uri: String) = rows.getValue(uri)
    private fun byId(id: Long) = rows.values.first { it.id == id }
    private fun put(f: TrackedFile) { rows[f.uri] = f }

    override suspend fun recoverInterrupted() {
        rows.values.filter { it.status == FileBackupStatus.UPLOADING }.forEach { put(it.copy(status = FileBackupStatus.PENDING)) }
    }

    override suspend fun syncCategory(category: BackupCategoryType, scanned: List<SourceFile>) {
        val seen = scanned.map { it.uri }.toSet()
        scanned.forEach { s ->
            val old = rows[s.uri]
            if (old == null) put(TrackedFile(nextId++, s.uri, category, s.name, s.mimeType, s.size, s.lastModified))
            else put(old.copy(size = s.size, lastModified = s.lastModified, name = s.name))
        }
        rows.values.filter { it.category == category && it.uri !in seen }.forEach { rows.remove(it.uri) }
    }

    override suspend fun selectedFiles(categories: Set<BackupCategoryType>) =
        rows.values.filter { it.category in categories && !it.excluded }

    override suspend fun findBackedUpByHash(sha256: String, excludingId: Long) =
        rows.values.firstOrNull { it.sha256 == sha256 && it.status == FileBackupStatus.COMPLETED && it.driveFileId != null && it.id != excludingId }

    override suspend fun countDriveReferences(driveFileId: String) = rows.values.count { it.driveFileId == driveFileId }

    override suspend fun markUploading(file: TrackedFile) = put(byId(file.id).copy(status = FileBackupStatus.UPLOADING))

    override suspend fun markUploaded(file: TrackedFile, sha256: String, size: Long, driveFileId: String, at: Long) {
        val c = byId(file.id)
        put(c.copy(status = FileBackupStatus.COMPLETED, sha256 = sha256, driveFileId = driveFileId, errorMessage = null,
            backedUpSize = c.size, backedUpModified = c.lastModified, lastBackupAt = at))
    }

    override suspend fun markUnchanged(file: TrackedFile, sha256: String, size: Long, at: Long) {
        val c = byId(file.id)
        put(c.copy(status = FileBackupStatus.COMPLETED, sha256 = sha256, backedUpSize = c.size, backedUpModified = c.lastModified, lastBackupAt = at))
    }

    override suspend fun markDuplicate(file: TrackedFile, sha256: String, size: Long, driveFileId: String, at: Long) {
        val c = byId(file.id)
        put(c.copy(status = FileBackupStatus.SKIPPED_DUPLICATE, sha256 = sha256, driveFileId = driveFileId,
            backedUpSize = c.size, backedUpModified = c.lastModified, lastBackupAt = at))
    }

    override suspend fun markFailed(file: TrackedFile, error: BackupError, detail: String?, at: Long) {
        put(byId(file.id).copy(status = FileBackupStatus.FAILED, errorMessage = error.name))
    }

    override suspend fun createJob(categories: List<BackupCategoryType>, startedAt: Long) = 1L

    override suspend fun finishJob(jobId: Long, state: BackupJobState, finishedAt: Long, progress: BackupProgress) {
        jobStates += state
        lastJobProgress = progress
    }

    override suspend fun addHistory(jobId: Long, at: Long, category: BackupCategoryType?, fileName: String, status: String, message: String?, bytes: Long) {
        history += "$fileName:$status"
    }
}

/** Records every request; behaviour per file name via [behaviour]. */
class FakeUploader : BackupUploader {
    val uploaded = mutableListOf<UploadRequest>()
    var counter = 0
    var behaviour: (UploadRequest, Int) -> String? = { _, _ -> null }   // return error code name to fail
    private val attempts = mutableMapOf<String, Int>()
    var errorFor: (UploadRequest, Int) -> BackupError? = { _, _ -> null }
    var gate: (suspend () -> Unit)? = null
    var begun = 0

    override fun beginJob() { begun++ }

    override suspend fun upload(request: UploadRequest, control: UploadControl): String {
        val attempt = (attempts[request.file.uri] ?: 0) + 1
        attempts[request.file.uri] = attempt
        control.checkpoint()
        gate?.invoke()
        errorFor(request, attempt)?.let { throw BackupException(it) }
        control.onBytesUploaded(request.size)
        uploaded += request
        return request.updateDriveFileId ?: "drive-${++counter}"
    }
}
