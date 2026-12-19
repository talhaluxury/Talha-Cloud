package com.talhacloud.data.repository

import com.talhacloud.data.remote.AuthorizerStep
import com.talhacloud.data.remote.DriveAboutInfo
import com.talhacloud.data.remote.DriveException
import com.talhacloud.data.remote.DriveRemoteDataSource
import com.talhacloud.data.remote.DriveSessionStore
import com.talhacloud.data.remote.DriveTokenProvider
import com.talhacloud.data.remote.TokenResult
import com.talhacloud.data.remote.GoogleAuthorizer
import com.talhacloud.data.remote.StoredDriveSession
import com.talhacloud.domain.model.AuthorizationOutcome
import com.talhacloud.domain.model.ConsentResponse
import com.talhacloud.domain.model.DisconnectResult
import com.talhacloud.domain.model.DriveAccount
import com.talhacloud.domain.model.DriveConnectionState
import com.talhacloud.domain.model.DriveError
import com.talhacloud.domain.model.DriveFolder
import com.talhacloud.domain.model.DriveStorageState
import com.talhacloud.domain.repository.DriveRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Google Drive connection.
 *
 * Token handling: the access token lives only in [accessToken] (process memory). It is never
 * written to DataStore, Room, files or logs. Tokens are short-lived; when Drive answers 401 or
 * the token is missing, authorization is requested again through Google Identity Services.
 * There is no home-made refresh-token system.
 */
@Singleton
class DriveRepositoryImpl @Inject constructor(
    private val authorizer: GoogleAuthorizer,
    private val remote: DriveRemoteDataSource,
    private val store: DriveSessionStore,
) : DriveRepository, DriveTokenProvider {

    private val _connectionState = MutableStateFlow<DriveConnectionState>(DriveConnectionState.NotConnected)
    private val _storageState = MutableStateFlow<DriveStorageState>(DriveStorageState.NotConnected)
    override val connectionState: StateFlow<DriveConnectionState> = _connectionState.asStateFlow()
    override val storageState: StateFlow<DriveStorageState> = _storageState.asStateFlow()

    private val mutex = Mutex()

    @Volatile
    private var accessToken: String? = null

    override suspend fun authorize(): AuthorizationOutcome = mutex.withLock {
        val previous = _connectionState.value
        _connectionState.value = DriveConnectionState.Connecting
        handle(authorizer.authorize(), previous)
    }

    override suspend fun completeAuthorization(response: ConsentResponse): AuthorizationOutcome = mutex.withLock {
        val previous = idleStateFromStore()
        _connectionState.value = DriveConnectionState.Connecting
        handle(authorizer.completeConsent(response), previous)
    }

    private suspend fun handle(step: AuthorizerStep, previous: DriveConnectionState): AuthorizationOutcome =
        when (step) {
            is AuthorizerStep.Token -> {
                accessToken = step.value
                setUp(step.value)
            }
            is AuthorizerStep.ConsentRequired -> {
                // Nothing is connected yet; the UI launches Google's consent screen.
                _connectionState.value = settled(previous)
                AuthorizationOutcome.ConsentRequired(step.request)
            }
            AuthorizerStep.Cancelled -> {
                _connectionState.value = settled(previous)
                AuthorizationOutcome.Cancelled
            }
            AuthorizerStep.Denied -> {
                _connectionState.value = settled(previous)
                AuthorizationOutcome.Denied
            }
            is AuthorizerStep.Failed -> {
                _connectionState.value = settled(previous)
                AuthorizationOutcome.Failed(step.error)
            }
        }

    /** After a failed or cancelled attempt, never leave the UI stuck on "Connecting". */
    private fun settled(previous: DriveConnectionState): DriveConnectionState =
        if (previous is DriveConnectionState.Connecting) DriveConnectionState.NotConnected else previous

    private suspend fun idleStateFromStore(): DriveConnectionState {
        val saved = store.read()
        return if (saved.isEmpty) DriveConnectionState.NotConnected
        else DriveConnectionState.NeedsAuthorization(saved.account, saved.folder)
    }

    /** Fresh authorization succeeded: read account + quota, then find or create the backup folder. */
    private suspend fun setUp(token: String): AuthorizationOutcome {
        _storageState.value = DriveStorageState.Loading
        val saved = store.read()

        val about = try {
            remote.fetchAbout(token)
        } catch (e: DriveException) {
            if (e.error == DriveError.PermissionDenied) {
                // Quota/email are not permitted for this authorization: honest "unavailable", but still connected.
                null.also { _storageState.value = DriveStorageState.Unavailable(DriveError.PermissionDenied) }
            } else {
                accessToken = null
                _storageState.value = DriveStorageState.NotConnected
                _connectionState.value = idleStateFromStore()
                return AuthorizationOutcome.Failed(e.error)
            }
        }

        val account = about?.account ?: DriveAccount(null, null)
        if (about != null) applyAbout(about)
        store.saveAccount(account)

        return try {
            val folder = remote.ensureBackupFolder(token, saved.folder?.id)
            store.saveFolder(folder)
            _connectionState.value = DriveConnectionState.Connected(account, folder)
            AuthorizationOutcome.Connected()
        } catch (e: DriveException) {
            // Authorized, but the folder step failed. Honest state: connected without a folder.
            _connectionState.value = DriveConnectionState.Connected(account, saved.folder)
            AuthorizationOutcome.Connected(folderError = e.error)
        }
    }

    private fun applyAbout(about: DriveAboutInfo) {
        _storageState.value = about.quota?.let { DriveStorageState.Available(it) }
            ?: DriveStorageState.Unavailable(null)
    }

    override suspend fun refresh() {
        mutex.withLock {
            val saved = store.read()
            if (saved.isEmpty && accessToken == null) {
                _connectionState.value = DriveConnectionState.NotConnected
                _storageState.value = DriveStorageState.NotConnected
                return
            }
            var retried = false
            while (true) {
                val token = accessToken ?: when (val step = authorizer.authorize()) {
                    is AuthorizerStep.Token -> step.value.also { accessToken = it }
                    is AuthorizerStep.Failed -> {
                        markUnverified(saved, step.error)
                        return
                    }
                    else -> {
                        // Consent needed again (or revoked): ask the user, never fake a connection.
                        markNeedsAuthorization(saved)
                        return
                    }
                }
                try {
                    verify(token, saved)
                    return
                } catch (e: DriveException) {
                    if (e.error == DriveError.AuthExpired && !retried) {
                        accessToken = null
                        retried = true
                        continue
                    }
                    if (e.error == DriveError.AuthExpired) markNeedsAuthorization(saved) else markUnverified(saved, e.error)
                    return
                }
            }
        }
    }

    private suspend fun verify(token: String, saved: StoredDriveSession) {
        val about = try {
            remote.fetchAbout(token)
        } catch (e: DriveException) {
            if (e.error != DriveError.PermissionDenied) throw e
            _storageState.value = DriveStorageState.Unavailable(DriveError.PermissionDenied)
            null
        }
        val account = about?.account ?: saved.account ?: DriveAccount(null, null)
        if (about != null) {
            applyAbout(about)
            store.saveAccount(account)
        }
        val folder = try {
            remote.ensureBackupFolder(token, saved.folder?.id).also { store.saveFolder(it) }
        } catch (e: DriveException) {
            if (e.error == DriveError.AuthExpired) throw e
            saved.folder
        }
        _connectionState.value = DriveConnectionState.Connected(account, folder)
    }

    private fun markNeedsAuthorization(saved: StoredDriveSession) {
        accessToken = null
        _connectionState.value = DriveConnectionState.NeedsAuthorization(saved.account, saved.folder)
        _storageState.value = DriveStorageState.Unavailable(DriveError.AuthExpired)
    }

    private fun markUnverified(saved: StoredDriveSession, error: DriveError) {
        _connectionState.value = DriveConnectionState.Unverified(saved.account, saved.folder, error)
        _storageState.value = DriveStorageState.Unavailable(error)
    }

    /** Used by the backup engine. Returns the in-memory token, or asks Google (no UI) for a fresh one. */
    override suspend fun currentToken(): TokenResult {
        accessToken?.let { return TokenResult.Ok(it) }
        return when (val step = authorizer.authorize()) {
            is AuthorizerStep.Token -> {
                accessToken = step.value
                TokenResult.Ok(step.value)
            }
            is AuthorizerStep.Failed -> TokenResult.Failed(step.error)
            else -> TokenResult.NeedsConsent
        }
    }

    override fun invalidateToken() {
        accessToken = null
    }

    override suspend fun disconnect(): DisconnectResult = mutex.withLock {
        // Revoke at Google when we can get a token without showing any UI. Backups in Drive are never touched.
        val token = accessToken ?: (authorizer.authorize() as? AuthorizerStep.Token)?.value
        val revoked = token != null && try {
            remote.revoke(token)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        accessToken = null
        store.clear()
        _connectionState.value = DriveConnectionState.NotConnected
        _storageState.value = DriveStorageState.NotConnected
        DisconnectResult(revokedAtGoogle = revoked)
    }
}
