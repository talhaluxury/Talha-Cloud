package com.talhacloud.data.remote

import com.talhacloud.domain.model.ConsentRequest
import com.talhacloud.domain.model.ConsentResponse
import com.talhacloud.domain.model.DriveError

/** Result of one step of the Google authorization flow. */
sealed interface AuthorizerStep {
    /** A real, short-lived access token. [toString] never prints it. */
    class Token(val value: String) : AuthorizerStep {
        override fun toString(): String = "Token(***)"
    }

    data class ConsentRequired(val request: ConsentRequest) : AuthorizerStep
    data object Cancelled : AuthorizerStep
    data object Denied : AuthorizerStep
    data class Failed(val error: DriveError) : AuthorizerStep
}

/** Seam over Google Identity Services so the repository can be unit tested without Google Play services. */
interface GoogleAuthorizer {
    /** Non-interactive: returns a token if consent already exists, otherwise [AuthorizerStep.ConsentRequired]. */
    suspend fun authorize(): AuthorizerStep

    /** Reads the result of a consent screen launched for a previous [AuthorizerStep.ConsentRequired]. */
    suspend fun completeConsent(response: ConsentResponse): AuthorizerStep
}
