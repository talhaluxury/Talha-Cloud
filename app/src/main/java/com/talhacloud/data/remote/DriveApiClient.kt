package com.talhacloud.data.remote

import com.talhacloud.domain.model.DriveError
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Drive API v3 over HttpURLConnection (no extra dependencies, no Google API client library).
 * This class never logs. Tokens only appear in the Authorization header / revoke request body.
 */
@Singleton
class DriveApiClient @Inject constructor() : DriveApiService {

    override suspend fun getAbout(accessToken: String): DriveAboutResponse {
        val body = request("GET", "$BASE/about?fields=${enc("user(displayName,emailAddress),storageQuota(limit,usage)")}", accessToken)
        return parse { DriveJsonParser.parseAbout(body) }
    }

    override suspend fun listFolders(accessToken: String, name: String): List<DriveFileResponse> {
        val q = "mimeType='$FOLDER_MIME' and name='${name.replace("\\", "\\\\").replace("'", "\\'")}' and 'root' in parents and trashed=false"
        val url = "$BASE/files?q=${enc(q)}&spaces=drive&orderBy=createdTime&pageSize=10" +
            "&fields=${enc("files(id,name,mimeType,trashed)")}"
        return parse { DriveJsonParser.parseFileList(request("GET", url, accessToken)) }
    }

    override suspend fun getFile(accessToken: String, fileId: String): DriveFileResponse? {
        val url = "$BASE/files/${enc(fileId)}?fields=${enc("id,name,mimeType,trashed")}"
        return try {
            parse { DriveJsonParser.parseFile(request("GET", url, accessToken, allowNotFound = true)) }
        } catch (e: NotFound) {
            null
        }
    }

    override suspend fun createFolder(accessToken: String, name: String): DriveFileResponse {
        val payload = JSONObject().put("name", name).put("mimeType", FOLDER_MIME).toString()
        val url = "$BASE/files?fields=${enc("id,name,mimeType,trashed")}"
        return parse { DriveJsonParser.parseFile(request("POST", url, accessToken, payload)) }
    }

    override suspend fun revokeToken(accessToken: String) {
        withContext(Dispatchers.IO) {
            val connection = open("https://oauth2.googleapis.com/revoke?token=${enc(accessToken)}", "POST")
            try {
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                connection.doOutput = true
                connection.outputStream.use { it.write(ByteArray(0)) }
                val status = connection.responseCode
                if (status !in 200..299) throw DriveException(DriveErrorMapper.fromHttp(status, null))
            } catch (e: DriveException) {
                throw e
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                throw DriveException(DriveError.NetworkUnavailable, e)
            } finally {
                connection.disconnect()
            }
        }
    }

    private class NotFound : Exception()

    private inline fun <T> parse(block: () -> T): T = try {
        block()
    } catch (e: org.json.JSONException) {
        throw DriveException(DriveError.Unknown, e)
    }

    private suspend fun request(method: String, url: String, accessToken: String, jsonBody: String? = null, allowNotFound: Boolean = false): String =
        withContext(Dispatchers.IO) {
            val connection = open(url, method)
            try {
                connection.setRequestProperty("Authorization", "Bearer $accessToken")
                connection.setRequestProperty("Accept", "application/json")
                if (jsonBody != null) {
                    connection.doOutput = true
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    connection.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
                }
                val status = connection.responseCode
                if (status in 200..299) {
                    connection.inputStream.bufferedReader().use { it.readText() }
                } else {
                    val errorBody = connection.errorStream?.bufferedReader()?.use { it.readText() }
                    if (status == 404 && allowNotFound) throw NotFound()
                    throw DriveException(DriveErrorMapper.fromHttp(status, DriveJsonParser.parseErrorReason(errorBody)))
                }
            } catch (e: DriveException) {
                throw e
            } catch (e: NotFound) {
                throw e
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                throw DriveException(DriveError.NetworkUnavailable, e)
            } finally {
                connection.disconnect()
            }
        }

    private fun open(url: String, method: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 30_000
        }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private companion object {
        const val BASE = "https://www.googleapis.com/drive/v3"
        const val FOLDER_MIME = "application/vnd.google-apps.folder"
    }
}
