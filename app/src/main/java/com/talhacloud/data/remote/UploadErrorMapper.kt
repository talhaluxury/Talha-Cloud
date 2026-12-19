package com.talhacloud.data.remote

import com.talhacloud.domain.backup.BackupError
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Maps Drive HTTP statuses and network failures to [BackupError]. Pure, so it is unit tested. */
object UploadErrorMapper {
    private val quotaReasons = setOf("storageQuotaExceeded")
    private val rateReasons = setOf("rateLimitExceeded", "userRateLimitExceeded", "dailyLimitExceeded", "backendError")

    fun fromHttp(status: Int, reason: String?): BackupError = when {
        status == 401 -> BackupError.AUTH_EXPIRED
        status == 403 && reason in quotaReasons -> BackupError.QUOTA_EXCEEDED
        status == 403 && reason in rateReasons -> BackupError.SERVER
        status == 403 -> BackupError.PERMISSION_DENIED
        // 404/410 on an upload session means it expired: start a fresh one.
        status == 404 || status == 410 -> BackupError.INTERRUPTED
        status == 408 || status == 429 || status in 500..599 -> BackupError.SERVER
        else -> BackupError.UNKNOWN
    }

    fun fromIo(e: IOException): BackupError = when (e) {
        is UnknownHostException, is ConnectException, is NoRouteToHostException, is SocketTimeoutException -> BackupError.NO_INTERNET
        else -> BackupError.INTERRUPTED
    }

    /** Statuses where Google tells the client to resume the same upload session. */
    fun isTransient(status: Int): Boolean = status == 408 || status == 429 || status in 500..599
}
