package com.talhacloud.feature.drive

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.res.stringResource
import com.talhacloud.R
import com.talhacloud.data.remote.IntentSenderConsentRequest
import com.talhacloud.domain.model.ConsentResponse
import com.talhacloud.domain.model.DriveError

/**
 * Launches Google's consent screen whenever the ViewModel asks for it, using the modern
 * Activity Result API (StartIntentSenderForResult). Success, cancel and denial all come back
 * through [DriveViewModel.onConsentResult].
 */
@Composable
fun DriveConsentEffect(viewModel: DriveViewModel) {
    val currentViewModel by rememberUpdatedState(viewModel)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        currentViewModel.onConsentResult(ConsentResponse(result.resultCode, result.data))
    }
    LaunchedEffect(viewModel) {
        viewModel.consentRequests.collect { request ->
            val pendingIntent = (request as? IntentSenderConsentRequest)?.pendingIntent
            if (pendingIntent != null) {
                launcher.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
            }
        }
    }
}

/** Shows each one-shot [DriveMessage] once, then clears it. */
@Composable
fun DriveMessageEffect(state: DriveUiState, snackbarHostState: SnackbarHostState, onShown: () -> Unit) {
    val message = state.message
    val text = message?.let { driveMessageText(it) }
    LaunchedEffect(message) {
        if (text != null) {
            snackbarHostState.showSnackbar(text)
            onShown()
        }
    }
}

@Composable
fun driveMessageText(message: DriveMessage): String = when (message) {
    DriveMessage.Connected -> stringResource(R.string.drive_msg_connected)
    is DriveMessage.ConnectedWithoutFolder ->
        stringResource(R.string.drive_msg_connected_no_folder, driveErrorText(message.error))
    DriveMessage.Cancelled -> stringResource(R.string.drive_msg_cancelled)
    DriveMessage.Denied -> stringResource(R.string.drive_msg_denied)
    is DriveMessage.Failed -> driveErrorText(message.error)
    is DriveMessage.Disconnected -> stringResource(
        if (message.revokedAtGoogle) R.string.drive_msg_disconnected else R.string.drive_msg_disconnected_local,
    )
}

@Composable
fun driveErrorText(error: DriveError): String = stringResource(
    when (error) {
        DriveError.NetworkUnavailable -> R.string.drive_err_network
        DriveError.ConfigurationError -> R.string.drive_err_config
        DriveError.AuthExpired -> R.string.drive_err_auth_expired
        DriveError.ApiNotEnabled -> R.string.drive_err_api_disabled
        DriveError.PermissionDenied -> R.string.drive_err_permission
        DriveError.RateLimited -> R.string.drive_err_rate_limited
        DriveError.ServiceUnavailable -> R.string.drive_err_service
        DriveError.Unknown -> R.string.drive_err_unknown
    },
)
