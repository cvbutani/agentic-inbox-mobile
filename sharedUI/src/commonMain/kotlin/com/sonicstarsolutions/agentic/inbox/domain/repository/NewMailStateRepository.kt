package com.sonicstarsolutions.agentic.inbox.domain.repository

interface NewMailStateRepository {
    suspend fun watermark(mailboxId: String): Long?
    suspend fun lastCheckedAt(mailboxId: String): Long?

    /** Sets the watermark, or moves it forward. It never moves back. */
    suspend fun advanceWatermark(mailboxId: String, receivedAt: Long)

    suspend fun recordCheck(mailboxId: String, at: Long)

    /** Last known unread Inbox count per mailbox. */
    suspend fun unreadCounts(): Map<String, Int>

    /** Replaces one mailbox's known unread count, e.g. from a fresh Inbox page. */
    suspend fun setUnreadCount(mailboxId: String, count: Int)

    /** Nudges one mailbox's unread count by [delta], never below zero. */
    suspend fun adjustUnreadCount(mailboxId: String, delta: Int)

    /** How many background runs in a row failed to authenticate. */
    suspend fun authFailureCount(): Int
    suspend fun recordAuthFailure()
    suspend fun resetAuthFailures()

    suspend fun forget(mailboxId: String)
    suspend fun clear()
}
