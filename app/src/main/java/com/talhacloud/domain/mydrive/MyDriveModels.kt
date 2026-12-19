package com.talhacloud.domain.mydrive

import com.talhacloud.domain.model.ConsentRequest
import com.talhacloud.domain.model.ConsentResponse
import com.talhacloud.domain.model.DriveError

enum class DriveKind { FOLDER, IMAGE, PDF, VIDEO, AUDIO, DOC, SHEET, SLIDES, OTHER }

/** One real entry from the user's Google Drive. Nothing here is generated locally. */
data class DriveItem(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long?,
    val modifiedAtMillis: Long?,
    val thumbnailUrl: String?,
) {
    val isFolder: Boolean get() = mimeType == FOLDER_MIME
    val isGoogleApp: Boolean get() = mimeType.startsWith("application/vnd.google-apps.") && !isFolder
    val kind: DriveKind
        get() = when {
            isFolder -> DriveKind.FOLDER
            mimeType.startsWith("image/") -> DriveKind.IMAGE
            mimeType == "application/pdf" -> DriveKind.PDF
            mimeType.startsWith("video/") -> DriveKind.VIDEO
            mimeType.startsWith("audio/") -> DriveKind.AUDIO
            mimeType == "application/vnd.google-apps.document" -> DriveKind.DOC
            mimeType == "application/vnd.google-apps.spreadsheet" -> DriveKind.SHEET
            mimeType == "application/vnd.google-apps.presentation" -> DriveKind.SLIDES
            else -> DriveKind.OTHER
        }
    val isPreviewable: Boolean get() = kind == DriveKind.IMAGE || kind == DriveKind.PDF

    /** Google Docs/Sheets/Slides have no bytes of their own; they are exported (to PDF). */
    val exportMimeType: String?
        get() = when (mimeType) {
            "application/vnd.google-apps.document", "application/vnd.google-apps.spreadsheet",
            "application/vnd.google-apps.presentation" -> "application/pdf"
            "application/vnd.google-apps.drawing" -> "image/png"
            else -> null
        }
    val isDownloadable: Boolean get() = !isFolder && (!isGoogleApp || exportMimeType != null)

    val downloadFileName: String
        get() = when (exportMimeType) {
            "application/pdf" -> if (name.endsWith(".pdf", true)) name else "$name.pdf"
            "image/png" -> if (name.endsWith(".png", true)) name else "$name.png"
            else -> name
        }
    val downloadMimeType: String get() = exportMimeType ?: mimeType.ifBlank { "application/octet-stream" }

    companion object {
        const val FOLDER_MIME = "application/vnd.google-apps.folder"
    }
}

data class DrivePage(val items: List<DriveItem>, val nextPageToken: String?)

enum class MyDriveSort { NAME, MODIFIED, SIZE }

enum class MyDriveError { NOT_AUTHORIZED, AUTH_EXPIRED, NO_INTERNET, NOT_FOUND, NOT_DOWNLOADABLE, TOO_LARGE, SERVER, UNKNOWN }

sealed interface MyDriveResult<out T> {
    data class Success<T>(val value: T) : MyDriveResult<T>
    data class Failure(val error: MyDriveError) : MyDriveResult<Nothing>
}

sealed interface MyDriveAuthOutcome {
    data object Granted : MyDriveAuthOutcome
    data class ConsentRequired(val request: ConsentRequest) : MyDriveAuthOutcome
    data object Cancelled : MyDriveAuthOutcome
    data object Denied : MyDriveAuthOutcome
    data class Failed(val error: DriveError) : MyDriveAuthOutcome
}

enum class PreviewKind { IMAGE, PDF }
class PreviewFile(val path: String, val kind: PreviewKind)

/** Read-only access to the user's whole Google Drive. Separate from backups (which use drive.file). */
interface MyDriveRepository {
    /** True once the user has tapped Allow. Nothing is requested from Google before that. */
    suspend fun isEnabled(): Boolean

    /** User-initiated. May return [MyDriveAuthOutcome.ConsentRequired] for Google's consent screen. */
    suspend fun authorize(): MyDriveAuthOutcome
    suspend fun completeAuthorization(response: ConsentResponse): MyDriveAuthOutcome

    /** Quiet check (no UI). Returns the Google account email when known. */
    suspend fun checkAccess(): MyDriveResult<String?>
    suspend fun list(folderId: String, search: String?, sort: MyDriveSort, pageToken: String?): MyDriveResult<DrivePage>
    suspend fun fetchPreview(item: DriveItem): MyDriveResult<PreviewFile>
    suspend fun downloadTo(item: DriveItem, destinationUri: String, onProgress: (Long) -> Unit): MyDriveResult<Unit>

    /** Forgets the in-memory token, the saved opt-in and any cached previews. */
    suspend fun turnOff()
    fun clearPreviewCache()
}

interface MyDriveAccessStore {
    suspend fun isEnabled(): Boolean
    suspend fun setEnabled(enabled: Boolean)
}

/** Local file access for previews and downloads, so the repository can be tested without Android. */
interface MyDriveFiles {
    fun previewDir(): java.io.File
    fun openOutput(uri: String): java.io.OutputStream?
    fun deleteDocument(uri: String)
}
