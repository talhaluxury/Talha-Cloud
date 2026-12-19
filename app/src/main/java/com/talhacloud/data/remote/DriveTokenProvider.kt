package com.talhacloud.data.remote

import com.talhacloud.domain.model.DriveError

sealed interface TokenResult {
    /** A real short-lived access token. [toString] never prints it. */
    class Ok(val token: String) : TokenResult {
        override fun toString(): String = "Ok(***)"
    }

    /** The user must grant Drive access again (shown on the Settings / Drive screen). */
    data object NeedsConsent : TokenResult
    data class Failed(val error: DriveError) : TokenResult
}

/** Hands the backup engine the existing Drive session's access token. Tokens are never stored. */
interface DriveTokenProvider {
    suspend fun currentToken(): TokenResult

    /** Call after Drive answered 401 so the next [currentToken] asks Google for a fresh token. */
    fun invalidateToken()
}
