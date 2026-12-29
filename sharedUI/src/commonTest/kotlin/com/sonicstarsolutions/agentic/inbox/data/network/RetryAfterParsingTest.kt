package com.sonicstarsolutions.agentic.inbox.data.network

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RetryAfterParsingTest {

    /** A fixed "now" in 2026, so the fifty-year RFC 850 boundary is deterministic. */
    private val nowMillis = 1_798_588_800_000L

    @Test
    fun `numeric Retry-After seconds are parsed as seconds`() {
        val parsed = parseRetryAfter("30", nowMillis)
        assertEquals(30, parsed.seconds)
        assertNull(parsed.atEpochMillis)
    }

    @Test
    fun `an RFC 850 date older than fifty years maps to the past century`() {
        val parsed = parseRetryAfter("Sunday, 06-Nov-94 08:49:37 GMT", nowMillis)
        assertNull(parsed.seconds)
        assertEquals(784_111_777_000L, parsed.atEpochMillis)
    }

    @Test
    fun `an RFC 850 date inside the next fifty years maps to this century`() {
        val parsed = parseRetryAfter("Sunday, 09-Nov-70 08:49:37 GMT", nowMillis)
        assertNull(parsed.seconds)
        assertEquals(3_182_748_577_000L, parsed.atEpochMillis)
    }

    @Test
    fun `the RFC 850 fifty-year boundary is inclusive on the future side`() {
        assertEquals(2076, expandRfc850Year(76, nowMillis))
        assertEquals(1977, expandRfc850Year(77, nowMillis))
    }
}
