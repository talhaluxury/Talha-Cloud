package com.talhacloud.data

import com.talhacloud.data.remote.AuthorizerStep
import com.talhacloud.data.remote.DriveRemoteDataSource
import com.talhacloud.data.remote.StoredDriveSession
import com.talhacloud.data.repository.DriveRepositoryImpl
import com.talhacloud.domain.model.AuthorizationOutcome
import com.talhacloud.domain.model.ConsentResponse
import com.talhacloud.domain.model.DriveAccount
import com.talhacloud.domain.model.DriveConnectionState
import com.talhacloud.domain.model.DriveError
import com.talhacloud.domain.model.DriveFolder
import com.talhacloud.domain.model.DriveStorageState
import com.talhacloud.testutil.FakeConsentRequest
import com.talhacloud.testutil.FakeDriveApiService
import com.talhacloud.testutil.FakeDriveSessionStore
import com.talhacloud.testutil.FakeGoogleAuthorizer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveRepositoryImplTest {
    private val authorizer = FakeGoogleAuthorizer()
    private val api = FakeDriveApiService()
    private val store = FakeDriveSessionStore()
    private val repo = DriveRepositoryImpl(authorizer, DriveRemoteDataSource(api), store)

    private val consentResult = ConsentResponse(resultCode = -1, payload = null)

    // ---- authorization success / cancellation / denial / errors ----

    @Test fun initialState_isNotConnected() {
        assertEquals(DriveConnectionState.NotConnected, repo.connectionState.value)
        assertEquals(DriveStorageState.NotConnected, repo.storageState.value)
    }

    @Test fun authorizeSuccess_connectsWithAccountFolderAndQuota() = runTest {
        val outcome = repo.authorize()
        assertEquals(AuthorizationOutcome.Connected(), outcome)
        val state = repo.connectionState.value as DriveConnectionState.Connected
        assertEquals("me@example.com", state.account.email)
        assertEquals("Talha Cloud Backups", state.folder?.name)
        val storage = repo.storageState.value as DriveStorageState.Available
        assertEquals(25, storage.quota.percent)
    }

    @Test fun authorizeSuccess_savesAccountAndFolder_inSessionStore() = runTest {
        repo.authorize()
        val saved = store.session
        assertEquals("me@example.com", saved.account?.email)
        assertEquals(1, api.createCalls)
        assertEquals(saved.folder?.id, (repo.connectionState.value as DriveConnectionState.Connected).folder?.id)
    }

    @Test fun savedSession_neverContainsToken() = runTest {
        repo.authorize()
        val dump = store.session.toString()
        assertFalse(dump.contains("test-token"))
    }

    @Test fun tokenStep_toString_hidesTheToken() {
        assertEquals("Token(***)", AuthorizerStep.Token("secret-value").toString())
    }

    @Test fun consentRequired_returnsRequest_andIsNotConnected() = runTest {
        authorizer.authorizeSteps = mutableListOf(AuthorizerStep.ConsentRequired(FakeConsentRequest))
        val outcome = repo.authorize()
        assertTrue(outcome is AuthorizationOutcome.ConsentRequired)
        assertEquals(DriveConnectionState.NotConnected, repo.connectionState.value)
        assertEquals(0, api.aboutCalls)
    }

    @Test fun completeAuthorization_success_connects() = runTest {
        authorizer.completeStep = AuthorizerStep.Token("t2")
        val outcome = repo.completeAuthorization(consentResult)
        assertEquals(AuthorizationOutcome.Connected(), outcome)
        assertTrue(repo.connectionState.value is DriveConnectionState.Connected)
    }

    @Test fun completeAuthorization_cancelled_staysNotConnected() = runTest {
        authorizer.completeStep = AuthorizerStep.Cancelled
        val outcome = repo.completeAuthorization(ConsentResponse(0, null))
        assertEquals(AuthorizationOutcome.Cancelled, outcome)
        assertEquals(DriveConnectionState.NotConnected, repo.connectionState.value)
        assertEquals(0, api.createCalls)
    }

    @Test fun completeAuthorization_denied_staysNotConnected() = runTest {
        authorizer.completeStep = AuthorizerStep.Denied
        assertEquals(AuthorizationOutcome.Denied, repo.completeAuthorization(consentResult))
        assertEquals(DriveConnectionState.NotConnected, repo.connectionState.value)
    }

    @Test fun authorizeFailure_isReportedAndNeverConnects() = runTest {
        authorizer.authorizeSteps = mutableListOf(AuthorizerStep.Failed(DriveError.ConfigurationError))
        val outcome = repo.authorize()
        assertEquals(AuthorizationOutcome.Failed(DriveError.ConfigurationError), outcome)
        assertEquals(DriveConnectionState.NotConnected, repo.connectionState.value)
    }

    // ---- error handling after authorization ----

    @Test fun networkErrorReadingAbout_failsAndDoesNotConnect() = runTest {
        api.aboutError = DriveError.NetworkUnavailable
        val outcome = repo.authorize()
        assertEquals(AuthorizationOutcome.Failed(DriveError.NetworkUnavailable), outcome)
        assertEquals(DriveConnectionState.NotConnected, repo.connectionState.value)
        assertTrue(store.session.isEmpty)
    }

    @Test fun apiNotEnabled_isSurfacedAsTypedError() = runTest {
        api.aboutError = DriveError.ApiNotEnabled
        assertEquals(AuthorizationOutcome.Failed(DriveError.ApiNotEnabled), repo.authorize())
    }

    @Test fun folderCreationFails_staysConnectedWithoutFolder_andReportsError() = runTest {
        api.createError = DriveError.ServiceUnavailable
        val outcome = repo.authorize()
        assertEquals(AuthorizationOutcome.Connected(folderError = DriveError.ServiceUnavailable), outcome)
        val state = repo.connectionState.value as DriveConnectionState.Connected
        assertNull(state.folder)
        assertNull(store.session.folder)
    }

    // ---- folder logic through the repository ----

    @Test fun existingFolderInDrive_isReused_notCreatedAgain() = runTest {
        api.addFolder("existing")
        repo.authorize()
        assertEquals(0, api.createCalls)
        assertEquals("existing", (repo.connectionState.value as DriveConnectionState.Connected).folder?.id)
    }

    @Test fun connectingTwice_createsFolderOnce() = runTest {
        repo.authorize()
        repo.authorize()
        assertEquals(1, api.createCalls)
    }

    // ---- storage information ----

    @Test fun permissionDeniedForAbout_isHonestlyUnavailable_butStillConnected() = runTest {
        api.aboutError = DriveError.PermissionDenied
        val outcome = repo.authorize()
        assertEquals(AuthorizationOutcome.Connected(), outcome)
        assertEquals(DriveStorageState.Unavailable(DriveError.PermissionDenied), repo.storageState.value)
        val state = repo.connectionState.value as DriveConnectionState.Connected
        assertNull(state.account.email)
    }

    @Test fun aboutWithoutQuota_isUnavailableWithNoReason() = runTest {
        api.about = api.about.copy(storageQuota = null)
        repo.authorize()
        assertEquals(DriveStorageState.Unavailable(null), repo.storageState.value)
    }

    // ---- refresh / expired tokens ----

    @Test fun refresh_withNothingSaved_staysNotConnected() = runTest {
        repo.refresh()
        assertEquals(DriveConnectionState.NotConnected, repo.connectionState.value)
        assertEquals(0, authorizer.authorizeCalls)
    }

    @Test fun refresh_savedSession_silentTokenOk_becomesConnected() = runTest {
        store.session = StoredDriveSession(DriveAccount("me@example.com", null), DriveFolder("f1", "Talha Cloud Backups"))
        api.addFolder("f1")
        repo.refresh()
        assertTrue(repo.connectionState.value is DriveConnectionState.Connected)
        assertEquals(0, api.createCalls)
    }

    @Test fun refresh_consentNeeded_marksNeedsAuthorization_notConnected() = runTest {
        store.session = StoredDriveSession(DriveAccount("me@example.com", null), DriveFolder("f1", "x"))
        authorizer.authorizeSteps = mutableListOf(AuthorizerStep.ConsentRequired(FakeConsentRequest))
        repo.refresh()
        assertTrue(repo.connectionState.value is DriveConnectionState.NeedsAuthorization)
        assertEquals(DriveStorageState.Unavailable(DriveError.AuthExpired), repo.storageState.value)
    }

    @Test fun refresh_expiredToken_requestsAnotherTokenOnce_thenSucceeds() = runTest {
        store.session = StoredDriveSession(DriveAccount("me@example.com", null), DriveFolder("f1", "x"))
        api.addFolder("f1")
        api.aboutErrorQueue += DriveError.AuthExpired
        authorizer.authorizeSteps = mutableListOf(AuthorizerStep.Token("old"), AuthorizerStep.Token("new"))
        repo.refresh()
        assertTrue(repo.connectionState.value is DriveConnectionState.Connected)
        assertEquals(2, authorizer.authorizeCalls)
    }

    @Test fun refresh_tokenStaysExpired_needsAuthorization() = runTest {
        store.session = StoredDriveSession(DriveAccount("me@example.com", null), DriveFolder("f1", "x"))
        api.aboutError = DriveError.AuthExpired
        repo.refresh()
        assertTrue(repo.connectionState.value is DriveConnectionState.NeedsAuthorization)
    }

    @Test fun refresh_offline_isUnverified_notConnected() = runTest {
        store.session = StoredDriveSession(DriveAccount("me@example.com", null), DriveFolder("f1", "x"))
        api.aboutError = DriveError.NetworkUnavailable
        repo.refresh()
        val state = repo.connectionState.value as DriveConnectionState.Unverified
        assertEquals(DriveError.NetworkUnavailable, state.error)
    }

    // ---- disconnect ----

    @Test fun disconnect_clearsLocalState_revokes_andNeverDeletesFiles() = runTest {
        repo.authorize()
        val filesBefore = api.files.keys.toSet()
        val result = repo.disconnect()
        assertTrue(result.revokedAtGoogle)
        assertEquals(listOf("test-token"), api.revokedTokens)
        assertEquals(DriveConnectionState.NotConnected, repo.connectionState.value)
        assertEquals(DriveStorageState.NotConnected, repo.storageState.value)
        assertTrue(store.session.isEmpty)
        assertEquals(filesBefore, api.files.keys.toSet())
    }

    @Test fun disconnect_whenRevokeFails_stillClearsLocalData_andReportsIt() = runTest {
        repo.authorize()
        api.revokeError = DriveError.NetworkUnavailable
        val result = repo.disconnect()
        assertFalse(result.revokedAtGoogle)
        assertEquals(DriveConnectionState.NotConnected, repo.connectionState.value)
        assertTrue(store.session.isEmpty)
    }

    @Test fun disconnect_withoutToken_andConsentNeeded_clearsLocalOnly() = runTest {
        store.session = StoredDriveSession(DriveAccount("me@example.com", null), DriveFolder("f1", "x"))
        authorizer.authorizeSteps = mutableListOf(AuthorizerStep.ConsentRequired(FakeConsentRequest))
        val result = repo.disconnect()
        assertFalse(result.revokedAtGoogle)
        assertTrue(store.session.isEmpty)
        assertTrue(api.revokedTokens.isEmpty())
    }

    @Test fun afterDisconnect_connectingAgainWorks() = runTest {
        repo.authorize()
        repo.disconnect()
        repo.authorize()
        assertTrue(repo.connectionState.value is DriveConnectionState.Connected)
    }
}
