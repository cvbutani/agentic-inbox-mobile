package com.sonicstarsolutions.agentic.inbox.domain.usecase

/**
 * The earliest time (epoch millis) to ask the system for the next background run. A pending start
 * at the same interval is kept: submitting a request replaces the pending one, and counting from
 * now each time would postpone the check every time the app is opened.
 */
fun nextRunNotBefore(now: Long, intervalMinutes: Int, previousIntervalMinutes: Int?, previous: Long?): Long =
    if (previousIntervalMinutes == intervalMinutes && previous != null && previous > now) {
        previous
    } else {
        now + intervalMinutes * 60_000L
    }
