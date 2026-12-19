package com.talhacloud.data.mydrive

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import com.talhacloud.data.remote.AuthorizerStep
import com.talhacloud.data.remote.DriveErrorMapper
import com.talhacloud.data.remote.GoogleAuthorizer
import com.talhacloud.data.remote.IntentSenderConsentRequest
import com.talhacloud.domain.model.ConsentResponse
import com.talhacloud.domain.model.DRIVE_READONLY_SCOPE
import com.talhacloud.domain.model.DriveError
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine

/** Marker type so Hilt can bind the read-only authorizer separately from the backup authorizer. */
interface MyDriveAuthorizer : GoogleAuthorizer

/**
 * Second, independent Google authorization that asks only for drive.readonly.
 * It is called only after the user taps "Allow read-only access" in My Google Drive; the backup
 * authorizer (drive.file) is untouched. Google shows its own consent screen for the new scope.
 */
@Singleton
class GmsReadonlyAuthorizer @Inject constructor(
    @ApplicationContext private val context: Context,
) : MyDriveAuthorizer {

    private val client get() = Identity.getAuthorizationClient(context)

    private val request: AuthorizationRequest = AuthorizationRequest.builder()
        .setRequestedScopes(listOf(Scope(DRIVE_READONLY_SCOPE)))
        .build()

    override suspend fun authorize(): AuthorizerStep = guarded { toStep(client.authorize(request).await()) }

    override suspend fun completeConsent(response: ConsentResponse): AuthorizerStep {
        if (response.resultCode != Activity.RESULT_OK) return AuthorizerStep.Cancelled
        val intent = response.payload as? Intent ?: return AuthorizerStep.Failed(DriveError.Unknown)
        return guarded { toStep(client.getAuthorizationResultFromIntent(intent)) }
    }

    private fun toStep(result: AuthorizationResult): AuthorizerStep {
        if (result.hasResolution()) {
            val pending = result.pendingIntent ?: return AuthorizerStep.Failed(DriveError.Unknown)
            return AuthorizerStep.ConsentRequired(IntentSenderConsentRequest(pending))
        }
        val token = result.accessToken ?: return AuthorizerStep.Failed(DriveError.Unknown)
        if (DRIVE_READONLY_SCOPE !in result.grantedScopes) return AuthorizerStep.Denied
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
