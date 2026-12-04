package com.sonicstarsolutions.agentic.inbox.domain.repository

interface NewMailStateRepository {
    suspend fun watermark(mailboxId: String): Long?
    suspend fun lastCheckedAt(mailboxId: String): Long?

    /** Sets the watermark, or moves it forward. It never moves back. */
    suspend fun advanceWatermark(mailboxId: String, receivedAt: Long)

    suspend fun recordCheck(mailboxId: String, at: Long)
    suspend fun forget(mailboxId: String)
    suspend fun clear()
}
