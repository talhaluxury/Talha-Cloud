package com.talhacloud.feature.drive

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.talhacloud.domain.model.AuthorizationOutcome
import com.talhacloud.domain.model.ConsentRequest
import com.talhacloud.domain.model.ConsentResponse
import com.talhacloud.domain.model.DriveConnectionState
import com.talhacloud.domain.model.DriveError
import com.talhacloud.domain.model.DriveStorageState
import com.talhacloud.domain.usecase.CompleteDriveAuthorizationUseCase
import com.talhacloud.domain.usecase.ConnectGoogleDriveUseCase
import com.talhacloud.domain.usecase.DisconnectGoogleDriveUseCase
import com.talhacloud.domain.usecase.ObserveDriveConnectionUseCase
import com.talhacloud.domain.usecase.ObserveDriveStorageUseCase
import com.talhacloud.domain.usecase.RefreshDriveUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** One-shot results shown as a snackbar. */
sealed interface DriveMessage {
    data object Connected : DriveMessage
    data class ConnectedWithoutFolder(val error: DriveError) : DriveMessage
    data object Cancelled : DriveMessage
    data object Denied : DriveMessage
    data class Failed(val error: DriveError) : DriveMessage
    data class Disconnected(val revokedAtGoogle: Boolean) : DriveMessage
}

data class DriveUiState(
    val connection: DriveConnectionState = DriveConnectionState.NotConnected,
    val storage: DriveStorageState = DriveStorageState.NotConnected,
    val isBusy: Boolean = false,
    val message: DriveMessage? = null,
)

/** Shared by Home and Settings. All state comes from the real [DriveRepository]; nothing is simulated. */
@HiltViewModel
class DriveViewModel @Inject constructor(
    observeConnection: ObserveDriveConnectionUseCase,
    observeStorage: ObserveDriveStorageUseCase,
    private val connect: ConnectGoogleDriveUseCase,
    private val completeAuthorization: CompleteDriveAuthorizationUseCase,
    private val disconnect: DisconnectGoogleDriveUseCase,
    private val refresh: RefreshDriveUseCase,
) : ViewModel() {

    private val busy = MutableStateFlow(false)
    private val message = MutableStateFlow<DriveMessage?>(null)
    private val consent = Channel<ConsentRequest>(Channel.BUFFERED)

    /** Emits when Google needs to show its consent screen. The UI launches it with the Activity Result API. */
    val consentRequests: Flow<ConsentRequest> = consent.receiveAsFlow()

    val uiState: StateFlow<DriveUiState> = combine(observeConnection(), observeStorage(), busy, message) { connection, storage, isBusy, msg ->
        DriveUiState(connection, storage, isBusy, msg)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DriveUiState())

    fun onConnectClicked() {
        if (busy.value) return
        viewModelScope.launch { runBusy { handle(connect()) } }
    }

    fun onConsentResult(response: ConsentResponse) {
        viewModelScope.launch { runBusy { handle(completeAuthorization(response)) } }
    }

    fun onRetryClicked() {
        if (busy.value) return
        viewModelScope.launch { runBusy { refresh() } }
    }

    fun onDisconnectConfirmed() {
        if (busy.value) return
        viewModelScope.launch {
            runBusy {
                val result = disconnect()
                message.value = DriveMessage.Disconnected(result.revokedAtGoogle)
            }
        }
    }

    fun onMessageShown() {
        message.value = null
    }

    private fun handle(outcome: AuthorizationOutcome) {
        when (outcome) {
            is AuthorizationOutcome.Connected -> message.value =
                outcome.folderError?.let { DriveMessage.ConnectedWithoutFolder(it) } ?: DriveMessage.Connected
            is AuthorizationOutcome.ConsentRequired -> consent.trySend(outcome.request)
            AuthorizationOutcome.Cancelled -> message.value = DriveMessage.Cancelled
            AuthorizationOutcome.Denied -> message.value = DriveMessage.Denied
            is AuthorizationOutcome.Failed -> message.value = DriveMessage.Failed(outcome.error)
        }
    }

    private suspend fun runBusy(block: suspend () -> Unit) {
        busy.value = true
        try {
            block()
        } finally {
            busy.value = false
        }
    }
}
