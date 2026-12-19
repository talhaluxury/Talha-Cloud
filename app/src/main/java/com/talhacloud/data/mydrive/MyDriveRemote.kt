package com.talhacloud.data.mydrive

import com.talhacloud.data.remote.DriveJsonParser
import com.talhacloud.domain.mydrive.DriveItem
import com.talhacloud.domain.mydrive.DrivePage
import com.talhacloud.domain.mydrive.MyDriveError
import com.talhacloud.domain.mydrive.MyDriveSort
import java.io.IOException
import java.io.OutputStream
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

class MyDriveHttpException(val status: Int, val reason: String?) : Exception("HTTP $status")
class MyDriveTooLargeException : Exception("too large")

/** Network seam so the repository is unit tested without HTTP. */
interface MyDriveRemote {
    suspend fun accountEmail(token: String): String?
    suspend fun list(token: String, folderId: String, search: String?, sort: MyDriveSort, pageToken: String?): DrivePage

    /** Streams a file (or its export) into [out]. Throws [MyDriveTooLargeException] above [maxBytes]. */
    suspend fun download(token: String, fileId: String, exportMime: String?, out: OutputStream, maxBytes: Long?, onBytes: (Long) -> Unit)
}

object MyDriveQueryBuilder {
    fun escape(v: String): String = v.replace("\\", "\\\\").replace("'", "\\'")

    /** Browsing shows one folder; a search looks across the whole Drive. Trashed files are never shown. */
    fun query(folderId: String, search: String?): String =
        if (search.isNullOrBlank()) "'${escape(folderId)}' in parents and trashed = false"
        else "name contains '${escape(search.trim())}' and trashed = false"

    fun orderBy(sort: MyDriveSort): String = when (sort) {
        MyDriveSort.NAME -> "folder,name_natural"
        MyDriveSort.MODIFIED -> "folder,modifiedTime desc"
        MyDriveSort.SIZE -> "folder,quotaBytesUsed desc"
    }
}

object MyDriveParser {
    fun parseList(body: String): DrivePage {
        val json = JSONObject(body)
        val files = json.optJSONArray("files")
        val items = buildList {
            if (files != null) for (i in 0 until files.length()) {
                val f = files.getJSONObject(i)
                add(
                    DriveItem(
                        id = f.getString("id"),
                        name = f.optString("name", ""),
                        mimeType = f.optString("mimeType", "application/octet-stream"),
                        sizeBytes = f.optString("size").toLongOrNull(),
                        modifiedAtMillis = f.optString("modifiedTime").takeIf { it.isNotBlank() }?.let {
                            runCatching { Instant.parse(it).toEpochMilli() }.getOrNull()
                        },
                        thumbnailUrl = f.optString("thumbnailLink").takeIf { it.isNotBlank() },
                    ),
                )
            }
        }
        return DrivePage(items, json.optString("nextPageToken").takeIf { it.isNotBlank() })
    }

    fun parseEmail(body: String): String? =
        JSONObject(body).optJSONObject("user")?.optString("emailAddress")?.takeIf { it.isNotBlank() }
}

object MyDriveErrorMapper {
    fun fromHttp(status: Int, reason: String?): MyDriveError = when {
        status == 401 -> MyDriveError.AUTH_EXPIRED
        status == 403 && reason in setOf("downloadRestricted", "cannotDownloadFile", "fileNotDownloadable") -> MyDriveError.NOT_DOWNLOADABLE
        status == 403 && reason == "exportSizeLimitExceeded" -> MyDriveError.TOO_LARGE
        status == 403 && reason in setOf("insufficientPermissions", "forbidden", "appNotAuthorizedToFile") -> MyDriveError.NOT_AUTHORIZED
        status == 403 && reason in setOf("rateLimitExceeded", "userRateLimitExceeded", "dailyLimitExceeded") -> MyDriveError.SERVER
        status == 404 -> MyDriveError.NOT_FOUND
        status == 408 || status == 429 || status in 500..599 -> MyDriveError.SERVER
        else -> MyDriveError.UNKNOWN
    }

    fun fromIo(e: IOException): MyDriveError = when (e) {
        is UnknownHostException, is ConnectException, is NoRouteToHostException, is SocketTimeoutException -> MyDriveError.NO_INTERNET
        else -> MyDriveError.SERVER
    }
}

/** Drive v3 over HttpURLConnection. Only GET requests: this client cannot change or delete anything. */
@Singleton
class MyDriveClient @Inject constructor() : MyDriveRemote {

    override suspend fun accountEmail(token: String): String? = withContext(Dispatchers.IO) {
        val conn = open("$API/about?fields=${enc("user(emailAddress)")}", token)
        try {
            val (status, body) = read(conn)
            if (status !in 200..299) throw MyDriveHttpException(status, DriveJsonParser.parseErrorReason(body))
            MyDriveParser.parseEmail(body.orEmpty())
        } finally {
            conn.disconnect()
        }
    }

    override suspend fun list(token: String, folderId: String, search: String?, sort: MyDriveSort, pageToken: String?): DrivePage =
        withContext(Dispatchers.IO) {
            val fields = "nextPageToken,files(id,name,mimeType,size,modifiedTime,thumbnailLink)"
            val url = buildString {
                append("$API/files?spaces=drive&pageSize=$PAGE_SIZE")
                append("&q=").append(enc(MyDriveQueryBuilder.query(folderId, search)))
                append("&orderBy=").append(enc(MyDriveQueryBuilder.orderBy(sort)))
                append("&fields=").append(enc(fields))
                if (pageToken != null) append("&pageToken=").append(enc(pageToken))
            }
            val conn = open(url, token)
            try {
                val (status, body) = read(conn)
                if (status !in 200..299) throw MyDriveHttpException(status, DriveJsonParser.parseErrorReason(body))
                MyDriveParser.parseList(body.orEmpty())
            } finally {
                conn.disconnect()
            }
        }

    override suspend fun download(
        token: String, fileId: String, exportMime: String?, out: OutputStream, maxBytes: Long?, onBytes: (Long) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val job = currentCoroutineContext()[Job]
        val url = if (exportMime == null) "$API/files/${enc(fileId)}?alt=media"
        else "$API/files/${enc(fileId)}/export?mimeType=${enc(exportMime)}"
        val conn = open(url, token)
        try {
            val status = conn.responseCode
            if (status !in 200..299) {
                val body = conn.errorStream?.bufferedReader()?.use { it.readText() }
                throw MyDriveHttpException(status, DriveJsonParser.parseErrorReason(body))
            }
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            conn.inputStream.use { input ->
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    if (maxBytes != null && total > maxBytes) throw MyDriveTooLargeException()
                    out.write(buffer, 0, n)
                    job?.ensureActive()
                    onBytes(total)
                }
            }
            out.flush()
        } finally {
            conn.disconnect()
        }
    }

    private fun read(conn: HttpURLConnection): Pair<Int, String?> {
        val status = conn.responseCode
        val stream = if (status in 200..299) conn.inputStream else conn.errorStream
        return status to stream?.bufferedReader()?.use { it.readText() }
    }

    private fun open(url: String, token: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20_000
            readTimeout = 60_000
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Accept", "application/json")
        }

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")

    private companion object {
        const val API = "https://www.googleapis.com/drive/v3"
        const val PAGE_SIZE = 50
    }
}
