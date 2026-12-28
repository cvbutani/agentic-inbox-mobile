package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.data.network.ApiException
import io.ktor.client.plugins.ResponseException
import kotlinx.coroutines.CancellationException

/**
 * True when a failed send is safe to keep in the Outbox and retry later: connectivity failures,
 * timeouts, rate limiting (429, which carries Retry-After when known) and 5xx server errors.
 * Permanent 4xx responses (bad recipient, validation, conflict) surface immediately instead of
 * being queued.
 */
fun Throwable.isQueueableSendFailure(): Boolean {
    if (this is CancellationException) return false
    if (this is ApiException) return status >= 500 || status == 408 || status == 429
    if (this is ResponseException) {
        val status = response.status.value
        return status >= 500 || status == 408 || status == 429
    }
    // Ktor network/timeout failures and DNS/socket errors land here.
    return true
}
