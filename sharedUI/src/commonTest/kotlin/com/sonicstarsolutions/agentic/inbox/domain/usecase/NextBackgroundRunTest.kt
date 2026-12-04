package com.sonicstarsolutions.agentic.inbox.domain.usecase

import kotlin.test.Test
import kotlin.test.assertEquals

/** iOS replaces a pending request on every submit, so the start time must not drift forward. */
class NextBackgroundRunTest {

    private val minute = 60_000L
    private val now = 1_800_000_000_000L

    @Test
    fun `the first request starts one interval from now`() {
        assertEquals(now + 30 * minute, nextRunNotBefore(now, 30, previousIntervalMinutes = null, previous = null))
    }

    @Test
    fun `submitting again keeps the pending start, so opening the app never postpones the check`() {
        val pending = now + 10 * minute

        assertEquals(pending, nextRunNotBefore(now, 30, previousIntervalMinutes = 30, previous = pending))
    }

    @Test
    fun `a start that has passed is replaced`() {
        assertEquals(now + 30 * minute, nextRunNotBefore(now, 30, previousIntervalMinutes = 30, previous = now - minute))
    }

    @Test
    fun `a new interval starts afresh`() {
        assertEquals(now + 15 * minute, nextRunNotBefore(now, 15, previousIntervalMinutes = 240, previous = now + 200 * minute))
    }
}
