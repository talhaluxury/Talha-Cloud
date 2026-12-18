package com.talhacloud.data.remote

/**
 * Thin client for the Drive v3 endpoints this part needs. Every method throws [DriveException].
 * Tokens are passed per call and never stored here.
 */
interface DriveApiService {
    suspend fun getAbout(accessToken: String): DriveAboutResponse

    /** Non-trashed folders named [name] in My Drive that this app can see (drive.file limits this to app-created ones). */
    suspend fun listFolders(accessToken: String, name: String): List<DriveFileResponse>

    /** Returns null when the file does not exist (404). */
    suspend fun getFile(accessToken: String, fileId: String): DriveFileResponse?

    suspend fun createFolder(accessToken: String, name: String): DriveFileResponse

    /** Asks Google to revoke [accessToken]. Throws [DriveException] if Google cannot be reached or refuses. */
    suspend fun revokeToken(accessToken: String)
}
