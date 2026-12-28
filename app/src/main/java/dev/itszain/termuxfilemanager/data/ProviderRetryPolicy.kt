package dev.itszain.termuxfilemanager.data

import kotlinx.coroutines.CancellationException
import java.util.Locale
import kotlin.math.max

/**
 * Retries only failures that are likely to clear without changing the user's request.
 * Tool execution is deliberately outside this policy and is never replayed here.
 */
object ProviderRetryPolicy {
    const val MAX_RETRIES = 10

    private val transientHttpStatuses = setOf(408, 425, 429, 500, 502, 503, 504, 529)

    fun shouldRetry(error: Throwable): Boolean {
        val chain = generateSequence(error) { it.cause }.take(8).toList()
        if (chain.any { it is CancellationException }) return false

        if (chain.any(::isConnectionFailure)) return true

        val apiFailure = chain.filterIsInstance<ApiFailure>().firstOrNull()
        if (apiFailure != null && apiFailure.status in transientHttpStatuses) return true

        val details = chain.mapNotNull { it.message }
            .joinToString(" ")
            .lowercase(Locale.ROOT)

        return listOf(
            "high demand",
            "temporarily unavailable",
            "service unavailable",
            "resource_exhausted",
            "unavailable",
            "overloaded",
            "rate limit",
            "try again later",
            "server error",
            "internal error",
            "deadline exceeded",
            "empty_response",
            "returned no text",
            "no candidates"
        ).any(details::contains)
    }

    internal fun isConnectionFailure(error: Throwable): Boolean =
        error is java.net.SocketException || error is java.net.SocketTimeoutException ||
            error is java.net.UnknownHostException || error is java.io.EOFException ||
            error.message == "chatgpt_incomplete"

    /**
     * retryNumber is one-based: the first retry waits 3 seconds, then 6, then 12.
     * A provider Retry-After header and the app's configured request gap can extend it.
     */
    fun delayMillis(
        error: Throwable,
        retryNumber: Int,
        minimumGapSeconds: Int,
        baseDelaySeconds: Int = 3
    ): Long? {
        if (!shouldRetry(error) || retryNumber !in 1..MAX_RETRIES) return null

        val backoffSeconds = baseDelaySeconds.coerceIn(1, 300).toLong() * (1L shl (retryNumber - 1).coerceAtMost(4))
        val retryAfterSeconds = generateSequence(error) { it.cause }
            .filterIsInstance<ApiFailure>()
            .firstOrNull()
            ?.retryAfter
            ?.trim()
            ?.toLongOrNull()
            ?.coerceIn(0, 3600)
            ?: 0L
        val configuredGap = minimumGapSeconds.coerceIn(0, 3600).toLong()

        return max(backoffSeconds, max(retryAfterSeconds, configuredGap)) * 1_000L
    }
}
