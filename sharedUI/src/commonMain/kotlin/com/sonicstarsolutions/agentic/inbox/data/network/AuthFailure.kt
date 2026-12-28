package com.sonicstarsolutions.agentic.inbox.data.network

import io.ktor.client.plugins.ResponseException
import io.ktor.http.HttpHeaders

private val AUTH_STATUSES = setOf(401, 403)

/**
 * True when the server rejected the stored credentials: HTTP 401/403, or Cloudflare Access
 * redirecting to its sign-in page. Such failures are not hidden behind the offline cache, so
 * background checks can tell "offline" from "sign in again".
 */
fun Throwable.isAuthenticationFailure(): Boolean {
    var current: Throwable? = this
    val seen = mutableSetOf<Throwable>()
    while (current != null && seen.add(current)) {
        if (current is ApiException && current.status in AUTH_STATUSES) return true
        if (current is ResponseException) {
            val status = current.response.status.value
            if (status in AUTH_STATUSES) return true
            val location = current.response.headers[HttpHeaders.Location].orEmpty()
            if (status in 300..399 && location.contains("cloudflareaccess.com", ignoreCase = true)) return true
        }
        current = current.cause
    }
    return false
}
