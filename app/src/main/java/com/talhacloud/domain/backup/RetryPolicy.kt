package com.talhacloud.domain.backup

object RetryPolicy {
    const val MAX_ATTEMPTS = 3
    private const val BASE_DELAY_MS = 2_000L
    private const val MAX_DELAY_MS = 30_000L

    /** Exponential backoff: 2s, 4s, 8s ... capped at 30s. [attempt] starts at 1. */
    fun delayMillis(attempt: Int): Long {
        val shift = (attempt - 1).coerceIn(0, 10)
        return (BASE_DELAY_MS shl shift).coerceAtMost(MAX_DELAY_MS)
    }

    fun shouldRetry(error: BackupError, attempt: Int): Boolean = error.retryable && attempt < MAX_ATTEMPTS
}
