package com.talhacloud.data.remote

import com.talhacloud.domain.backup.BackupError
import com.talhacloud.domain.backup.BackupException
import com.talhacloud.domain.backup.BackupUploader
import com.talhacloud.domain.backup.FileSource
import com.talhacloud.domain.backup.RetryPolicy
import com.talhacloud.domain.backup.UploadControl
import com.talhacloud.domain.backup.UploadRequest
import com.talhacloud.domain.model.BackupCategoryType
import com.talhacloud.domain.model.DriveError
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException

/**
 * Uploads real file bytes to the signed-in user's own Google Drive with resumable uploads.
 *
 * Folder layout (created once, then reused; never duplicated):
 *   Talha Cloud Backups / Photos | Videos | Documents | Contacts | Downloads | Selected Folders
 *
 * Only the drive.file scope is used, so the app can only touch files and folders it created itself.
 */
@Singleton
class DriveBackupUploader @Inject constructor(
    private val client: DriveUploadClient,
    private val tokens: DriveTokenProvider,
    private val remote: DriveRemoteDataSource,
    private val sessionStore: DriveSessionStore,
    private val source: FileSource,
) : BackupUploader {

    private val folderIds = ConcurrentHashMap<BackupCategoryType, String>()
    private val folderMutex = Mutex()

    override fun beginJob() {
        folderIds.clear()
    }

    override suspend fun upload(request: UploadRequest, control: UploadControl): String = try {
        doUpload(request, control)
    } catch (e: CancellationException) {
        throw e
    } catch (e: BackupException) {
        throw e
    } catch (e: UploadHttpException) {
        throw BackupException(UploadErrorMapper.fromHttp(e.status, e.reason))
    } catch (e: DriveException) {
        throw BackupException(mapDriveError(e.error))
    } catch (e: FileNotFoundException) {
        throw BackupException(BackupError.FILE_UNAVAILABLE, null, e)
    } catch (e: IOException) {
        throw BackupException(UploadErrorMapper.fromIo(e), null, e)
    } catch (e: JSONException) {
        throw BackupException(BackupError.UNKNOWN, null, e)
    } catch (e: SecurityException) {
        throw BackupException(BackupError.PERMISSION_DENIED, null, e)
    }

    private suspend fun doUpload(request: UploadRequest, control: UploadControl): String {
        val file = request.file
        val parent = folderFor(file.category)
        val mime = file.mimeType.ifBlank { "application/octet-stream" }
        val session = withToken { token ->
            try {
                client.startSession(token, file.name, parent, mime, request.size, request.updateDriveFileId)
            } catch (e: UploadHttpException) {
                // The Drive copy we meant to replace was deleted: upload a fresh one instead.
                if (request.updateDriveFileId != null && e.status == 404) {
                    client.startSession(token, file.name, parent, mime, request.size, null)
                } else throw e
            }
        }
        if (request.size == 0L) return completeOrFail(client.putEmpty(session))
        return withContext(Dispatchers.IO) { streamUpload(session, request, control) }
    }

    private fun completeOrFail(result: ChunkResult): String = when (result) {
        is ChunkResult.Complete -> result.fileId
        is ChunkResult.Incomplete -> throw BackupException(BackupError.INTERRUPTED)
    }

    private suspend fun streamUpload(session: String, request: UploadRequest, control: UploadControl): String {
        val size = request.size
        val uri = request.file.uri
        val buffer = ByteArray(minOf(CHUNK_BYTES.toLong(), size).toInt())
        var offset = 0L
        var input: InputStream = openAt(uri, 0L)
        var failures = 0
        var needSync = false
        try {
            while (true) {
                control.checkpoint()
                val failure: Throwable? = try {
                    if (needSync) {
                        when (val r = client.queryOffset(session, size)) {
                            is ChunkResult.Complete -> return r.fileId
                            is ChunkResult.Incomplete -> {
                                runCatching { input.close() }
                                input = openAt(uri, r.nextOffset)
                                offset = r.nextOffset
                            }
                        }
                        needSync = false
                    }
                    if (offset >= size) throw BackupException(BackupError.INTERRUPTED, "Upload session out of sync")
                    val len = minOf(buffer.size.toLong(), size - offset).toInt()
                    readFully(input, buffer, len)
                    when (val r = client.putChunk(session, buffer, len, offset, size) { control.onBytesUploaded(it) }) {
                        is ChunkResult.Complete -> {
                            control.onBytesUploaded(size)
                            return r.fileId
                        }
                        is ChunkResult.Incomplete -> {
                            if (r.nextOffset != offset + len) {
                                runCatching { input.close() }
                                input = openAt(uri, r.nextOffset)
                            }
                            offset = r.nextOffset
                            control.onBytesUploaded(offset)
                        }
                    }
                    failures = 0
                    null
                } catch (e: IOException) {
                    e
                } catch (e: UploadHttpException) {
                    if (UploadErrorMapper.isTransient(e.status)) e else throw e
                }
                if (failure != null) {
                    failures++
                    if (failures > MAX_CHUNK_FAILURES) throw failure
                    delay(RetryPolicy.delayMillis(failures))
                    needSync = true
                }
            }
        } finally {
            runCatching { input.close() }
        }
    }

    private fun openAt(uri: String, offset: Long): InputStream {
        val stream = try {
            source.open(uri)
        } catch (e: FileNotFoundException) {
            throw BackupException(BackupError.FILE_UNAVAILABLE, "File no longer available", e)
        } catch (e: SecurityException) {
            throw BackupException(BackupError.PERMISSION_DENIED, null, e)
        } catch (e: IOException) {
            throw BackupException(BackupError.FILE_UNAVAILABLE, e.message, e)
        }
        try {
            var remaining = offset
            while (remaining > 0) {
                val skipped = stream.skip(remaining)
                if (skipped > 0) remaining -= skipped
                else if (stream.read() < 0) throw BackupException(BackupError.FILE_UNAVAILABLE, "File changed during upload")
                else remaining--
            }
        } catch (e: IOException) {
            runCatching { stream.close() }
            throw BackupException(BackupError.FILE_UNAVAILABLE, e.message, e)
        }
        return stream
    }

    private fun readFully(input: InputStream, buffer: ByteArray, length: Int) {
        var read = 0
        try {
            while (read < length) {
                val n = input.read(buffer, read, length - read)
                if (n < 0) throw BackupException(BackupError.FILE_UNAVAILABLE, "File changed during upload")
                read += n
            }
        } catch (e: IOException) {
            throw BackupException(BackupError.FILE_UNAVAILABLE, e.message, e)
        }
    }

    // ---- Drive folders and auth ---------------------------------------------------------------

    private suspend fun folderFor(category: BackupCategoryType): String {
        folderIds[category]?.let { return it }
        return folderMutex.withLock {
            folderIds[category] ?: withToken { token ->
                val saved = sessionStore.read().folder?.id
                val root = remote.ensureBackupFolder(token, saved)
                if (root.id != saved) sessionStore.saveFolder(root)
                val name = folderName(category)
                client.findFolder(token, root.id, name) ?: client.createFolder(token, root.id, name)
            }.also { folderIds[category] = it }
        }
    }

    private suspend fun <T> withToken(block: suspend (String) -> T): T {
        var refreshed = false
        while (true) {
            val token = when (val result = tokens.currentToken()) {
                is TokenResult.Ok -> result.token
                TokenResult.NeedsConsent -> throw BackupException(BackupError.AUTH_EXPIRED)
                is TokenResult.Failed -> throw BackupException(mapDriveError(result.error))
            }
            try {
                return block(token)
            } catch (e: UploadHttpException) {
                if (e.status == 401 && !refreshed) {
                    tokens.invalidateToken()
                    refreshed = true
                } else throw e
            } catch (e: DriveException) {
                if (e.error == DriveError.AuthExpired && !refreshed) {
                    tokens.invalidateToken()
                    refreshed = true
                } else throw e
            }
        }
    }

    private fun mapDriveError(error: DriveError): BackupError = when (error) {
        DriveError.NetworkUnavailable -> BackupError.NO_INTERNET
        DriveError.AuthExpired -> BackupError.AUTH_EXPIRED
        DriveError.PermissionDenied -> BackupError.PERMISSION_DENIED
        DriveError.RateLimited, DriveError.ServiceUnavailable -> BackupError.SERVER
        DriveError.ConfigurationError, DriveError.ApiNotEnabled -> BackupError.NOT_CONNECTED
        DriveError.Unknown -> BackupError.UNKNOWN
    }

    companion object {
        /** Must be a multiple of 256 KiB (Drive requirement). 4 MiB keeps memory use low. */
        const val CHUNK_BYTES = 4 * 1024 * 1024
        private const val MAX_CHUNK_FAILURES = 5

        fun folderName(category: BackupCategoryType): String = when (category) {
            BackupCategoryType.PHOTOS -> "Photos"
            BackupCategoryType.VIDEOS -> "Videos"
            BackupCategoryType.DOCUMENTS -> "Documents"
            BackupCategoryType.CONTACTS -> "Contacts"
            BackupCategoryType.DOWNLOADS -> "Downloads"
            BackupCategoryType.SELECTED_FOLDERS -> "Selected Folders"
        }
    }
}
