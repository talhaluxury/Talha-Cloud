package com.talhacloud.testutil

import com.talhacloud.data.remote.AuthorizerStep
import com.talhacloud.data.remote.DriveAboutResponse
import com.talhacloud.data.remote.DriveApiService
import com.talhacloud.data.remote.DriveException
import com.talhacloud.data.remote.DriveFileResponse
import com.talhacloud.data.remote.DriveSessionStore
import com.talhacloud.data.remote.GoogleAuthorizer
import com.talhacloud.data.remote.StorageQuotaResponse
import com.talhacloud.data.remote.StoredDriveSession
import com.talhacloud.domain.model.AuthorizationOutcome
import com.talhacloud.domain.model.ConsentRequest
import com.talhacloud.domain.model.ConsentResponse
import com.talhacloud.domain.model.DisconnectResult
import com.talhacloud.domain.model.DriveAccount
import com.talhacloud.domain.model.DriveConnectionState
import com.talhacloud.domain.model.DriveError
import com.talhacloud.domain.model.DriveFolder
import com.talhacloud.domain.model.DriveStorageState
import com.talhacloud.domain.repository.DriveRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Test-only consent handle. Production uses a real PendingIntent wrapper. */
object FakeConsentRequest : ConsentRequest

/** Scripted authorizer: each call pops the next step (the last one repeats). Test double only. */
class FakeGoogleAuthorizer(
    var authorizeSteps: MutableList<AuthorizerStep> = mutableListOf(AuthorizerStep.Token("test-token")),
    var completeStep: AuthorizerStep = AuthorizerStep.Token("test-token"),
) : GoogleAuthorizer {
    var authorizeCalls = 0
    var completeCalls = 0

    override suspend fun authorize(): AuthorizerStep {
        authorizeCalls++
        return if (authorizeSteps.size > 1) authorizeSteps.removeAt(0) else authorizeSteps.first()
    }

    override suspend fun completeConsent(response: ConsentResponse): AuthorizerStep {
        completeCalls++
        return completeStep
    }
}

class FakeDriveSessionStore(var session: StoredDriveSession = StoredDriveSession(null, null)) : DriveSessionStore {
    override suspend fun read(): StoredDriveSession = session
    override suspend fun saveAccount(account: DriveAccount) {
        session = session.copy(account = account)
    }

    override suspend fun saveFolder(folder: DriveFolder) {
        session = session.copy(folder = folder)
    }

    override suspend fun clear() {
        session = StoredDriveSession(null, null)
    }
}

/** In-memory Drive. Records calls so tests can assert "created once" / "reused". */
class FakeDriveApiService : DriveApiService {
    var about: DriveAboutResponse = DriveAboutResponse(
        userEmail = "me@example.com",
        userDisplayName = "Me",
        storageQuota = StorageQuotaResponse(limit = 100L, usage = 25L),
    )
    var aboutError: DriveError? = null
    var listError: DriveError? = null
    var createError: DriveError? = null
    var revokeError: DriveError? = null
    /** Errors thrown (in order) by getAbout before it starts succeeding. */
    val aboutErrorQueue = mutableListOf<DriveError>()

    val files = mutableMapOf<String, DriveFileResponse>()
    var createCalls = 0
    var listCalls = 0
    var aboutCalls = 0
    val revokedTokens = mutableListOf<String>()
    private var nextId = 1

    fun addFolder(id: String, name: String = "Talha Cloud Backups", trashed: Boolean = false) {
        files[id] = DriveFileResponse(id, name, FOLDER, trashed)
    }

    override suspend fun getAbout(accessToken: String): DriveAboutResponse {
        aboutCalls++
        if (aboutErrorQueue.isNotEmpty()) throw DriveException(aboutErrorQueue.removeAt(0))
        aboutError?.let { throw DriveException(it) }
        return about
    }

    override suspend fun listFolders(accessToken: String, name: String): List<DriveFileResponse> {
        listCalls++
        listError?.let { throw DriveException(it) }
        return files.values.filter { it.mimeType == FOLDER && it.name == name && !it.trashed }
    }

    override suspend fun getFile(accessToken: String, fileId: String): DriveFileResponse? = files[fileId]

    override suspend fun createFolder(accessToken: String, name: String): DriveFileResponse {
        createCalls++
        createError?.let { throw DriveException(it) }
        val created = DriveFileResponse("folder-${nextId++}", name, FOLDER, false)
        files[created.id] = created
        return created
    }

    override suspend fun revokeToken(accessToken: String) {
        revokeError?.let { throw DriveException(it) }
        revokedTokens += accessToken
    }

    companion object {
        const val FOLDER = "application/vnd.google-apps.folder"
    }
}

/** Scripted repository for ViewModel tests. */
class FakeDriveRepository : DriveRepository {
    val connection = MutableStateFlow<DriveConnectionState>(DriveConnectionState.NotConnected)
    val storage = MutableStateFlow<DriveStorageState>(DriveStorageState.NotConnected)
    override val connectionState: StateFlow<DriveConnectionState> = connection
    override val storageState: StateFlow<DriveStorageState> = storage

    var authorizeResult: AuthorizationOutcome = AuthorizationOutcome.ConsentRequired(FakeConsentRequest)
    var completeResult: AuthorizationOutcome = AuthorizationOutcome.Connected()
    var disconnectResult = DisconnectResult(revokedAtGoogle = true)
    var refreshCalls = 0

    override suspend fun authorize(): AuthorizationOutcome = authorizeResult

    override suspend fun completeAuthorization(response: ConsentResponse): AuthorizationOutcome {
        if (completeResult is AuthorizationOutcome.Connected) {
            connection.value = DriveConnectionState.Connected(DriveAccount("me@example.com", "Me"), DriveFolder("f1", "Talha Cloud Backups"))
        }
        return completeResult
    }

    override suspend fun refresh() {
        refreshCalls++
    }

    override suspend fun disconnect(): DisconnectResult {
        connection.value = DriveConnectionState.NotConnected
        storage.value = DriveStorageState.NotConnected
        return disconnectResult
    }
}
