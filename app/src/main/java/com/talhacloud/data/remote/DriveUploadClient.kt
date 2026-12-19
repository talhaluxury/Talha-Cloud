package com.talhacloud.data.remote

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

class UploadHttpException(val status: Int, val reason: String?) : Exception("HTTP $status")

sealed interface ChunkResult {
    data class Complete(val fileId: String) : ChunkResult
    data class Incomplete(val nextOffset: Long) : ChunkResult
}

/**
 * Drive v3 folder lookup and resumable uploads over HttpURLConnection (same approach as [DriveApiClient]).
 * Never logs. Access tokens only appear in the Authorization header. Network failures surface as IOException.
 */
@Singleton
class DriveUploadClient @Inject constructor() {

    private class Response(val status: Int, val body: String?, val range: String?, val location: String?)

    suspend fun findFolder(token: String, parentId: String, name: String): String? = withContext(Dispatchers.IO) {
        val q = "mimeType='$FOLDER_MIME' and name='${escape(name)}' and '${escape(parentId)}' in parents and trashed=false"
        val url = "$FILES?q=${enc(q)}&spaces=drive&orderBy=createdTime&pageSize=5&fields=${enc("files(id)")}"
        val conn = open(url, "GET", token)
        val resp = execute(conn)
        ensureOk(resp)
        JSONObject(resp.body ?: "{}").optJSONArray("files")?.optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() }
    }

    suspend fun createFolder(token: String, parentId: String, name: String): String = withContext(Dispatchers.IO) {
        val body = JSONObject().put("name", name).put("mimeType", FOLDER_MIME).put("parents", org.json.JSONArray().put(parentId)).toString()
        val conn = open("$FILES?fields=id", "POST", token)
        writeJson(conn, body)
        val resp = execute(conn)
        ensureOk(resp)
        JSONObject(resp.body ?: "{}").getString("id")
    }

    /** Starts a resumable session and returns its URL. With [updateFileId] the existing file's content is replaced. */
    suspend fun startSession(
        token: String, name: String, parentId: String?, mimeType: String, size: Long, updateFileId: String?,
    ): String = withContext(Dispatchers.IO) {
        val url = if (updateFileId == null) "$UPLOAD?uploadType=resumable&fields=id"
        else "$UPLOAD/${enc(updateFileId)}?uploadType=resumable&fields=id"
        val conn = open(url, "POST", token)
        if (updateFileId != null) conn.setRequestProperty("X-HTTP-Method-Override", "PATCH")
        conn.setRequestProperty("X-Upload-Content-Type", mimeType)
        conn.setRequestProperty("X-Upload-Content-Length", size.toString())
        val meta = JSONObject().put("name", name)
        if (updateFileId == null && parentId != null) meta.put("parents", org.json.JSONArray().put(parentId))
        writeJson(conn, meta.toString())
        val resp = execute(conn)
        ensureOk(resp)
        resp.location ?: throw UploadHttpException(500, null)
    }

    /** Sends bytes [0, length) of [buffer] as the part of the file starting at [offset]. */
    suspend fun putChunk(
        session: String, buffer: ByteArray, length: Int, offset: Long, total: Long, onSent: (Long) -> Unit,
    ): ChunkResult = withContext(Dispatchers.IO) {
        val job = currentCoroutineContext()[Job]
        val conn = open(session, "PUT", token = null)
        conn.doOutput = true
        conn.setFixedLengthStreamingMode(length.toLong())
        conn.setRequestProperty("Content-Range", "bytes $offset-${offset + length - 1}/$total")
        try {
            conn.outputStream.use { out ->
                var written = 0
                while (written < length) {
                    val n = minOf(BLOCK, length - written)
                    out.write(buffer, written, n)
                    written += n
                    job?.ensureActive()
                    onSent(offset + written)
                }
            }
            toChunkResult(execute(conn, alreadyOpen = true))
        } finally {
            conn.disconnect()
        }
    }

    suspend fun putEmpty(session: String): ChunkResult = withContext(Dispatchers.IO) {
        val conn = open(session, "PUT", token = null)
        conn.doOutput = true
        conn.setFixedLengthStreamingMode(0L)
        try {
            conn.outputStream.close()
            toChunkResult(execute(conn, alreadyOpen = true))
        } finally {
            conn.disconnect()
        }
    }

    /** Asks Google how many bytes of the session it has received (used after an interruption). */
    suspend fun queryOffset(session: String, total: Long): ChunkResult = withContext(Dispatchers.IO) {
        val conn = open(session, "PUT", token = null)
        conn.doOutput = true
        conn.setFixedLengthStreamingMode(0L)
        conn.setRequestProperty("Content-Range", "bytes */$total")
        try {
            conn.outputStream.close()
            toChunkResult(execute(conn, alreadyOpen = true))
        } finally {
            conn.disconnect()
        }
    }

    private fun toChunkResult(resp: Response): ChunkResult = when (resp.status) {
        200, 201 -> ChunkResult.Complete(JSONObject(resp.body ?: "{}").getString("id"))
        308 -> ChunkResult.Incomplete(resp.range?.substringAfter('-', "")?.trim()?.toLongOrNull()?.plus(1) ?: 0L)
        else -> throw UploadHttpException(resp.status, DriveJsonParser.parseErrorReason(resp.body))
    }

    private fun ensureOk(resp: Response) {
        if (resp.status !in 200..299) throw UploadHttpException(resp.status, DriveJsonParser.parseErrorReason(resp.body))
    }

    private fun writeJson(conn: HttpURLConnection, json: String) {
        conn.doOutput = true
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
    }

    private fun execute(conn: HttpURLConnection, alreadyOpen: Boolean = false): Response {
        try {
            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }
            return Response(status, body, conn.getHeaderField("Range"), conn.getHeaderField("Location"))
        } finally {
            if (!alreadyOpen) conn.disconnect()
        }
    }

    private fun open(url: String, method: String, token: String?): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            instanceFollowRedirects = false
            connectTimeout = 20_000
            readTimeout = 60_000
            if (token != null) setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
        }

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")
    private fun escape(v: String): String = v.replace("\\", "\\\\").replace("'", "\\'")

    private companion object {
        const val FILES = "https://www.googleapis.com/drive/v3/files"
        const val UPLOAD = "https://www.googleapis.com/upload/drive/v3/files"
        const val FOLDER_MIME = "application/vnd.google-apps.folder"
        const val BLOCK = 64 * 1024
    }
}
