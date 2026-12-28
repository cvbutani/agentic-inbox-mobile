package com.sonicstarsolutions.agentic.inbox.data.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.ResponseException
import io.ktor.client.request.get
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AuthFailureTest {

    private suspend fun failureFor(status: HttpStatusCode, location: String? = null): Throwable {
        val client = HttpClient(MockEngine { _ ->
            if (location == null) {
                respond(content = "", status = status)
            } else {
                respond(content = "", status = status, headers = headersOf(HttpHeaders.Location, location))
            }
        }) {
            expectSuccess = true
            followRedirects = false
        }
        return try {
            client.get("https://mail.example.dev/api/v1/config")
            error("expected the call to fail")
        } catch (e: ResponseException) {
            e
        }
    }

    @Test
    fun `401 and 403 are authentication failures`() = runTest {
        assertTrue(failureFor(HttpStatusCode.Unauthorized).isAuthenticationFailure())
        assertTrue(failureFor(HttpStatusCode.Forbidden).isAuthenticationFailure())
        assertTrue(ApiException(403, "denied").isAuthenticationFailure())
    }

    @Test
    fun `a Cloudflare Access sign-in redirect is an authentication failure`() = runTest {
        val failure = failureFor(
            HttpStatusCode.Found,
            "https://example.cloudflareaccess.com/cdn-cgi/access/login",
        )

        assertTrue(failure.isAuthenticationFailure())
    }

    @Test
    fun `other failures are not authentication failures`() = runTest {
        assertFalse(failureFor(HttpStatusCode.InternalServerError).isAuthenticationFailure())
        assertFalse(RuntimeException("offline").isAuthenticationFailure())
    }
}
