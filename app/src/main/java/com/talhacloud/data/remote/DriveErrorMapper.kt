package com.talhacloud.data.remote

import com.talhacloud.domain.model.DriveError

/** Maps HTTP statuses and Google status codes to [DriveError]. Pure, so it can be unit tested. */
object DriveErrorMapper {

    fun fromHttp(status: Int, reason: String?): DriveError = when {
        status == 401 -> DriveError.AuthExpired
        status == 403 && reason in API_DISABLED_REASONS -> DriveError.ApiNotEnabled
        status == 403 && reason in RATE_LIMIT_REASONS -> DriveError.RateLimited
        status == 403 -> DriveError.PermissionDenied
        status == 429 -> DriveError.RateLimited
        status in 500..599 -> DriveError.ServiceUnavailable
        else -> DriveError.Unknown
    }

    /** Status codes returned by the Google Identity authorization API (`ApiException.statusCode`). */
    fun fromAuthStatusCode(statusCode: Int): DriveError = when (statusCode) {
        CommonStatus.DEVELOPER_ERROR -> DriveError.ConfigurationError
        CommonStatus.NETWORK_ERROR, CommonStatus.TIMEOUT -> DriveError.NetworkUnavailable
        CommonStatus.SIGN_IN_REQUIRED -> DriveError.AuthExpired
        else -> DriveError.Unknown
    }

    /** Numeric values of com.google.android.gms.common.api.CommonStatusCodes, duplicated so this stays JVM-testable. */
    object CommonStatus {
        const val SIGN_IN_REQUIRED = 4
        const val NETWORK_ERROR = 7
        const val DEVELOPER_ERROR = 10
        const val TIMEOUT = 15
    }

    private val API_DISABLED_REASONS = setOf("accessNotConfigured", "serviceDisabled")
    private val RATE_LIMIT_REASONS = setOf("rateLimitExceeded", "userRateLimitExceeded", "dailyLimitExceeded")
}
