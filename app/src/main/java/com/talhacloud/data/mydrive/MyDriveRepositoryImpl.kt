package com.talhacloud.data.mydrive

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import com.talhacloud.data.remote.AuthorizerStep
import com.talhacloud.domain.model.ConsentResponse
import com.talhacloud.domain.mydrive.DriveItem
import com.talhacloud.domain.mydrive.DrivePage
import com.talhacloud.domain.mydrive.MyDriveAccessStore
import com.talhacloud.domain.mydrive.MyDriveFiles
import com.talhacloud.domain.mydrive.MyDriveAuthOutcome
import com.talhacloud.domain.mydrive.MyDriveError
import com.talhacloud.domain.mydrive.MyDriveRepository
import com.talhacloud.domain.mydrive.MyDriveResult
import com.talhacloud.domain.mydrive.MyDriveSort
import com.talhacloud.domain.mydrive.PreviewFile
import com.talhacloud.domain.mydrive.PreviewKind
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import org.json.JSONException

@Singleton
class DataStoreMyDriveAccessStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : MyDriveAccessStore {
    private val key = booleanPreferencesKey("my_drive_enabled")

    override suspend fun isEnabled(): Boolean =
        dataStore.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }.first()[key] ?: false

    override suspend fun setEnabled(enabled: Boolean) {
        dataStore.edit { if (enabled) it[key] = true else it.remove(key) }
    }
}

/**
 * My Google Drive. The drive.readonly access token lives only in memory and is separate from the
 * backup token. Nothing is requested from Google until the user taps Allow, and only GET requests
 * are ever sent, so this feature cannot modify or delete anything in the user's Drive.
 */
@Singleton
class MyDriveRepositoryImpl @Inject constructor(
    private val files: MyDriveFiles,
    private val authorizer: MyDriveAuthorizer,
    private val remote: MyDriveRemote,
    private val store: MyDriveAccessStore,
) : MyDriveRepository {

    @Volatile
    private var token: String? = null

    private val previewDir get() = files.previewDir()

    override suspend fun isEnabled(): Boolean = store.isEnabled()

    override suspend fun authorize(): MyDriveAuthOutcome = handle(authorizer.authorize())

    override suspend fun completeAuthorization(response: ConsentResponse): MyDriveAuthOutcome =
        handle(authorizer.completeConsent(response))

    private suspend fun handle(step: AuthorizerStep): MyDriveAuthOutcome = when (step) {
        is AuthorizerStep.Token -> {
            token = step.value
            store.setEnabled(true)
            MyDriveAuthOutcome.Granted
        }
        is AuthorizerStep.ConsentRequired -> MyDriveAuthOutcome.ConsentRequired(step.request)
        AuthorizerStep.Cancelled -> MyDriveAuthOutcome.Cancelled
        AuthorizerStep.Denied -> MyDriveAuthOutcome.Denied
        is AuthorizerStep.Failed -> MyDriveAuthOutcome.Failed(step.error)
    }

    /** Memory token, or a quiet (no UI) check with Google. Never launches consent. Only after opt-in. */
    private suspend fun currentToken(): String? {
        token?.let { return it }
        if (!store.isEnabled()) return null
        val step = authorizer.authorize()
        return (step as? AuthorizerStep.Token)?.value?.also { token = it }
    }

    private suspend fun <T> authed(block: suspend (String) -> T): MyDriveResult<T> {
        var retried = false
        while (true) {
            val t = currentToken() ?: return MyDriveResult.Failure(MyDriveError.NOT_AUTHORIZED)
            try {
                return MyDriveResult.Success(block(t))
            } catch (e: CancellationException) {
                throw e
            } catch (e: MyDriveHttpException) {
                if (e.status == 401 && !retried) {
                    token = null
                    retried = true
                    continue
                }
                if (e.status == 401) token = null
                return MyDriveResult.Failure(MyDriveErrorMapper.fromHttp(e.status, e.reason))
            } catch (e: MyDriveTooLargeException) {
                return MyDriveResult.Failure(MyDriveError.TOO_LARGE)
            } catch (e: IOException) {
                return MyDriveResult.Failure(MyDriveErrorMapper.fromIo(e))
            } catch (e: JSONException) {
                return MyDriveResult.Failure(MyDriveError.UNKNOWN)
            }
        }
    }

    override suspend fun checkAccess(): MyDriveResult<String?> = authed { remote.accountEmail(it) }

    override suspend fun list(folderId: String, search: String?, sort: MyDriveSort, pageToken: String?): MyDriveResult<DrivePage> =
        authed { remote.list(it, folderId, search, sort, pageToken) }

    override suspend fun fetchPreview(item: DriveItem): MyDriveResult<PreviewFile> {
        val kind = when {
            item.kind == com.talhacloud.domain.mydrive.DriveKind.IMAGE -> PreviewKind.IMAGE
            item.kind == com.talhacloud.domain.mydrive.DriveKind.PDF -> PreviewKind.PDF
            else -> return MyDriveResult.Failure(MyDriveError.NOT_DOWNLOADABLE)
        }
        if ((item.sizeBytes ?: 0L) > MAX_PREVIEW_BYTES) return MyDriveResult.Failure(MyDriveError.TOO_LARGE)
        previewDir.mkdirs()
        val file = File(previewDir, item.id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(64) + if (kind == PreviewKind.PDF) ".pdf" else ".img")
        val result = authed { t -> file.outputStream().use { out -> remote.download(t, item.id, null, out, MAX_PREVIEW_BYTES) {} } }
        return when (result) {
            is MyDriveResult.Success -> MyDriveResult.Success(PreviewFile(file.absolutePath, kind))
            is MyDriveResult.Failure -> { file.delete(); result }
        }
    }

    override suspend fun downloadTo(item: DriveItem, destinationUri: String, onProgress: (Long) -> Unit): MyDriveResult<Unit> {
        if (!item.isDownloadable) return MyDriveResult.Failure(MyDriveError.NOT_DOWNLOADABLE)
        val result = authed { t ->
            val out = files.openOutput(destinationUri) ?: throw IOException("cannot open destination")
            out.use { remote.download(t, item.id, item.exportMimeType, it, null, onProgress) }
        }
        if (result is MyDriveResult.Failure) {
            // Do not leave a half-written file behind.
            runCatching { files.deleteDocument(destinationUri) }
        }
        return result
    }

    override suspend fun turnOff() {
        token = null
        store.setEnabled(false)
        clearPreviewCache()
    }

    override fun clearPreviewCache() {
        runCatching { previewDir.deleteRecursively() }
    }

    private companion object {
        const val MAX_PREVIEW_BYTES = 30L * 1024 * 1024
    }
}

@Singleton
class AndroidMyDriveFiles @Inject constructor(
    @ApplicationContext private val context: Context,
) : MyDriveFiles {
    override fun previewDir(): File = File(context.cacheDir, "mydrive_preview")
    override fun openOutput(uri: String) = context.contentResolver.openOutputStream(Uri.parse(uri), "w")
    override fun deleteDocument(uri: String) {
        DocumentsContract.deleteDocument(context.contentResolver, Uri.parse(uri))
    }
}
