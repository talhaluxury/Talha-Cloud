package com.talhacloud.domain.model

/** Name of the visible folder created in the user's My Drive. */
const val BACKUP_FOLDER_NAME = "Talha Cloud Backups"

/** The minimum Drive scope: per-file access to files this app creates. */
const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"

/** Restricted scope. Used only by My Google Drive, never by backups, and only after the user taps Allow. */
const val DRIVE_READONLY_SCOPE = "https://www.googleapis.com/auth/drive.readonly"

/** Account details as reported by Google. Never contains tokens. Fields are null when Google did not provide them. */
data class DriveAccount(val email: String?, val displayName: String?)

data class DriveFolder(val id: String, val name: String)

/** [totalBytes] is null when Google reports no limit (unlimited storage plans). */
data class DriveStorageQuota(val usedBytes: Long, val totalBytes: Long?) {
    val availableBytes: Long? get() = totalBytes?.let { (it - usedBytes).coerceAtLeast(0L) }
    val fraction: Float? get() = totalBytes?.takeIf { it > 0L }?.let { (usedBytes.toFloat() / it).coerceIn(0f, 1f) }
    val percent: Int? get() = fraction?.let { (it * 100).toInt() }
}

/** Why a Drive or authorization operation failed. Never carries tokens or raw server responses. */
sealed interface DriveError {
    data object NetworkUnavailable : DriveError
    /** OAuth client not set up for this package + signing certificate (Google status DEVELOPER_ERROR). */
    data object ConfigurationError : DriveError
    /** Token missing, expired or revoked: authorization must be requested again. */
    data object AuthExpired : DriveError
    data object ApiNotEnabled : DriveError
    data object PermissionDenied : DriveError
    data object RateLimited : DriveError
    data object ServiceUnavailable : DriveError
    data object Unknown : DriveError
}

sealed interface DriveConnectionState {
    data object NotConnected : DriveConnectionState
    data object Connecting : DriveConnectionState

    /** Verified: a real access token was obtained and Drive answered. [folder] is null if folder setup failed. */
    data class Connected(val account: DriveAccount, val folder: DriveFolder?) : DriveConnectionState

    /** Saved connection details exist but Google must be asked again (token expired, revoked or consent needed). */
    data class NeedsAuthorization(val account: DriveAccount?, val folder: DriveFolder?) : DriveConnectionState

    /** Saved connection details exist but could not be verified right now (for example offline). */
    data class Unverified(val account: DriveAccount?, val folder: DriveFolder?, val error: DriveError) : DriveConnectionState
}

sealed interface DriveStorageState {
    data object NotConnected : DriveStorageState
    data object Loading : DriveStorageState
    data class Available(val quota: DriveStorageQuota) : DriveStorageState

    /** [reason] null means Google answered without quota information. */
    data class Unavailable(val reason: DriveError?) : DriveStorageState
}

/** Opaque handle for a Google consent screen. Only the data layer knows what is inside. */
interface ConsentRequest

/** What the Activity Result API returned for a consent screen. [payload] is opaque to the domain. */
class ConsentResponse(val resultCode: Int, val payload: Any?)

sealed interface AuthorizationOutcome {
    /** Authorization succeeded and the account was reached. [folderError] is set if only the folder step failed. */
    data class Connected(val folderError: DriveError? = null) : AuthorizationOutcome
    data class ConsentRequired(val request: ConsentRequest) : AuthorizationOutcome
    data object Cancelled : AuthorizationOutcome
    /** The user finished the consent flow without granting the Drive permission. */
    data object Denied : AuthorizationOutcome
    data class Failed(val error: DriveError) : AuthorizationOutcome
}

/** [revokedAtGoogle] is false if Google could not be reached to revoke; local data is cleared either way. */
data class DisconnectResult(val revokedAtGoogle: Boolean)
