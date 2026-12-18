package com.talhacloud.data.remote

import com.talhacloud.domain.model.DriveError

/** Subset of Drive v3 `about` we ask for (`fields=user,storageQuota`). */
data class DriveAboutResponse(
    val userEmail: String?,
    val userDisplayName: String?,
    val storageQuota: StorageQuotaResponse?,
)

/** Drive returns these as decimal strings; [limit] is absent for unlimited plans. */
data class StorageQuotaResponse(val limit: Long?, val usage: Long?)

data class DriveFileResponse(
    val id: String,
    val name: String,
    val mimeType: String?,
    val trashed: Boolean,
)

/** Thrown by the remote layer. Carries only a [DriveError]; never a token or raw response body. */
class DriveException(val error: DriveError, cause: Throwable? = null) : Exception(error.toString(), cause)
