package com.talhacloud.feature

import com.talhacloud.domain.model.AuthorizationOutcome
import com.talhacloud.domain.model.ConsentResponse
import com.talhacloud.domain.model.DisconnectResult
import com.talhacloud.domain.model.DriveConnectionState
import com.talhacloud.domain.model.DriveError
import com.talhacloud.domain.usecase.CompleteDriveAuthorizationUseCase
import com.talhacloud.domain.usecase.ConnectGoogleDriveUseCase
import com.talhacloud.domain.usecase.DisconnectGoogleDriveUseCase
import com.talhacloud.domain.usecase.ObserveDriveConnectionUseCase
import com.talhacloud.domain.usecase.ObserveDriveStorageUseCase
import com.talhacloud.domain.usecase.RefreshDriveUseCase
import com.talhacloud.feature.drive.DriveMessage
import com.talhacloud.feature.drive.DriveViewModel
import com.talhacloud.testutil.FakeConsentRequest
import com.talhacloud.testutil.FakeDriveRepository
import com.talhacloud.testutil.MainDispatcherRule
import kotlinx.coroutines.Job
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DriveViewModelTest {
    @get:Rule val mainRule = MainDispatcherRule()

    private val repo = FakeDriveRepository()

    /** Subscribes so the WhileSubscribed StateFlow actually runs; cancelled automatically when the test ends. */
    private fun TestScope.collectState(vm: DriveViewModel): Job =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect { } }

    private fun viewModel() = DriveViewModel(
        ObserveDriveConnectionUseCase(repo),
        ObserveDriveStorageUseCase(repo),
        ConnectGoogleDriveUseCase(repo),
        CompleteDriveAuthorizationUseCase(repo),
        DisconnectGoogleDriveUseCase(repo),
        RefreshDriveUseCase(repo),
    )

    @Test fun initialState_isNotConnected_noMessage() = runTest {
        val state = viewModel().uiState.value
        assertEquals(DriveConnectionState.NotConnected, state.connection)
        assertFalse(state.isBusy)
        assertEquals(null, state.message)
    }

    @Test fun connectClick_whenConsentNeeded_emitsConsentRequest() = runTest {
        val vm = viewModel()
        var received: Any? = null
        val job = launch { received = vm.consentRequests.first() }
        vm.onConnectClicked()
        job.join()
        assertEquals(FakeConsentRequest, received)
    }

    @Test fun consentSuccess_connects_andShowsConnectedMessage() = runTest {
        val vm = viewModel()
        val collector = collectState(vm)
        vm.onConsentResult(ConsentResponse(-1, null))
        val state = vm.uiState.value
        assertTrue(state.connection is DriveConnectionState.Connected)
        assertEquals(DriveMessage.Connected, state.message)
        collector.cancel()
    }

    @Test fun consentCancelled_showsCancelledMessage_notConnected() = runTest {
        repo.completeResult = AuthorizationOutcome.Cancelled
        val vm = viewModel()
        val collector = collectState(vm)
        vm.onConsentResult(ConsentResponse(0, null))
        assertEquals(DriveMessage.Cancelled, vm.uiState.value.message)
        assertEquals(DriveConnectionState.NotConnected, vm.uiState.value.connection)
        collector.cancel()
    }

    @Test fun consentDenied_showsDeniedMessage() = runTest {
        repo.completeResult = AuthorizationOutcome.Denied
        val vm = viewModel()
        val collector = collectState(vm)
        vm.onConsentResult(ConsentResponse(-1, null))
        assertEquals(DriveMessage.Denied, vm.uiState.value.message)
        collector.cancel()
    }

    @Test fun failure_showsTypedError() = runTest {
        repo.authorizeResult = AuthorizationOutcome.Failed(DriveError.ConfigurationError)
        val vm = viewModel()
        val collector = collectState(vm)
        vm.onConnectClicked()
        assertEquals(DriveMessage.Failed(DriveError.ConfigurationError), vm.uiState.value.message)
        collector.cancel()
    }

    @Test fun folderFailure_isReportedHonestly() = runTest {
        repo.authorizeResult = AuthorizationOutcome.Connected(folderError = DriveError.PermissionDenied)
        val vm = viewModel()
        val collector = collectState(vm)
        vm.onConnectClicked()
        assertEquals(DriveMessage.ConnectedWithoutFolder(DriveError.PermissionDenied), vm.uiState.value.message)
        collector.cancel()
    }

    @Test fun disconnect_resetsState_andExplainsBackupsAreKept() = runTest {
        val vm = viewModel()
        val collector = collectState(vm)
        vm.onConsentResult(ConsentResponse(-1, null))
        vm.onDisconnectConfirmed()
        val state = vm.uiState.value
        assertEquals(DriveConnectionState.NotConnected, state.connection)
        assertEquals(DriveMessage.Disconnected(revokedAtGoogle = true), state.message)
        collector.cancel()
    }

    @Test fun disconnect_whenGoogleUnreachable_saysSo() = runTest {
        repo.disconnectResult = DisconnectResult(revokedAtGoogle = false)
        val vm = viewModel()
        val collector = collectState(vm)
        vm.onDisconnectConfirmed()
        assertEquals(DriveMessage.Disconnected(revokedAtGoogle = false), vm.uiState.value.message)
        collector.cancel()
    }

    @Test fun messageShown_clearsMessage() = runTest {
        repo.completeResult = AuthorizationOutcome.Cancelled
        val vm = viewModel()
        val collector = collectState(vm)
        vm.onConsentResult(ConsentResponse(0, null))
        vm.onMessageShown()
        assertEquals(null, vm.uiState.value.message)
        collector.cancel()
    }

    @Test fun retry_callsRefresh() = runTest {
        val vm = viewModel()
        vm.onRetryClicked()
        assertEquals(1, repo.refreshCalls)
    }
}
