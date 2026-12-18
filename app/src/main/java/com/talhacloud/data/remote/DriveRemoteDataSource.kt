package com.talhacloud.data.remote

import com.talhacloud.domain.model.BACKUP_FOLDER_NAME
import com.talhacloud.domain.model.DriveAccount
import com.talhacloud.domain.model.DriveFolder
import com.talhacloud.domain.model.DriveStorageQuota
import javax.inject.Inject
import javax.inject.Singleton

/** What Drive told us about the signed-in account. [quota] is null if Google did not return quota data. */
data class DriveAboutInfo(val account: DriveAccount, val quota: DriveStorageQuota?)

/** Maps Drive responses to domain models and holds the find-or-create folder logic. */
@Singleton
class DriveRemoteDataSource @Inject constructor(
    private val api: DriveApiService,
) {
    suspend fun fetchAbout(accessToken: String): DriveAboutInfo {
        val about = api.getAbout(accessToken)
        val quotaResponse = about.storageQuota
        val used = quotaResponse?.usage
        val quota = if (quotaResponse != null && used != null) DriveStorageQuota(used, quotaResponse.limit) else null
        return DriveAboutInfo(DriveAccount(about.userEmail, about.userDisplayName), quota)
    }

    /**
     * Returns the visible "Talha Cloud Backups" folder, creating it only if no usable one exists:
     * 1. the saved folder id, if it still exists and is not trashed;
     * 2. otherwise the oldest matching app-visible folder in My Drive;
     * 3. otherwise a new folder (normal visible folder, never appDataFolder).
     */
    suspend fun ensureBackupFolder(accessToken: String, savedFolderId: String?): DriveFolder {
        if (savedFolderId != null) {
            val saved = api.getFile(accessToken, savedFolderId)
            if (saved != null && !saved.trashed && saved.mimeType == FOLDER_MIME) {
                return DriveFolder(saved.id, saved.name.ifBlank { BACKUP_FOLDER_NAME })
            }
        }
        val existing = api.listFolders(accessToken, BACKUP_FOLDER_NAME).firstOrNull { !it.trashed }
        if (existing != null) return DriveFolder(existing.id, existing.name.ifBlank { BACKUP_FOLDER_NAME })
        val created = api.createFolder(accessToken, BACKUP_FOLDER_NAME)
        return DriveFolder(created.id, created.name.ifBlank { BACKUP_FOLDER_NAME })
    }

    suspend fun revoke(accessToken: String) = api.revokeToken(accessToken)

    private companion object {
        const val FOLDER_MIME = "application/vnd.google-apps.folder"
    }
}
