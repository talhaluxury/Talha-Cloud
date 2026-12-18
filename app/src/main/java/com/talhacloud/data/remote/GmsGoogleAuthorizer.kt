package com.talhacloud.data.remote

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import com.talhacloud.domain.model.ConsentRequest
import com.talhacloud.domain.model.ConsentResponse
import com.talhacloud.domain.model.DRIVE_FILE_SCOPE
import com.talhacloud.domain.model.DriveError
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine

/** Holds the PendingIntent for Google's consent screen. Launched via the Activity Result API in the UI layer. */
class IntentSenderConsentRequest(val pendingIntent: PendingIntent) : ConsentRequest

/**
 * Google Identity Services AuthorizationClient (not the deprecated Google Sign-In, no WebView).
 * Requests only the drive.file scope. No client secret or client id appears in the app:
 * the Android OAuth client is matched by package name + signing certificate on Google's side.
 */
@Singleton
class GmsGoogleAuthorizer @Inject constructor(
    @ApplicationContext private val context: Context,
) : GoogleAuthorizer {

    private val client get() = Identity.getAuthorizationClient(context)

    private val request: AuthorizationRequest = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
        .build()

    override suspend fun authorize(): AuthorizerStep = guarded { toStep(client.authorize(request).await()) }

    override suspend fun completeConsent(response: ConsentResponse): AuthorizerStep {
        if (response.resultCode != Activity.RESULT_OK) return AuthorizerStep.Cancelled
        val resultIntent = response.payload as? Intent ?: return AuthorizerStep.Failed(DriveError.Unknown)
        return guarded { toStep(client.getAuthorizationResultFromIntent(resultIntent)) }
    }

    private fun toStep(result: AuthorizationResult): AuthorizerStep {
        if (result.hasResolution()) {
            val pendingIntent = result.pendingIntent ?: return AuthorizerStep.Failed(DriveError.Unknown)
            return AuthorizerStep.ConsentRequired(IntentSenderConsentRequest(pendingIntent))
        }
        val token = result.accessToken ?: return AuthorizerStep.Failed(DriveError.Unknown)
        if (DRIVE_FILE_SCOPE !in result.grantedScopes) return AuthorizerStep.Denied
        return AuthorizerStep.Token(token)
    }

    private suspend fun guarded(block: suspend () -> AuthorizerStep): AuthorizerStep = try {
        block()
    } catch (e: ApiException) {
        AuthorizerStep.Failed(DriveErrorMapper.fromAuthStatusCode(e.statusCode))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AuthorizerStep.Failed(DriveError.Unknown)
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { continuation ->
    addOnSuccessListener { continuation.resume(it) }
    addOnFailureListener { continuation.resumeWithException(it) }
    addOnCanceledListener { continuation.cancel() }
}
