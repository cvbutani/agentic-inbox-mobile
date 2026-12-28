package com.sonicstarsolutions.agentic.inbox.platform

import com.sonicstarsolutions.agentic.inbox.domain.model.NewMailBatch

/** Shows and removes new-mail notifications. */
interface NewMailNotifier {
    suspend fun notify(batch: NewMailBatch)
    fun clear(mailboxId: String)

    /** Removes the notification for one message only, leaving the mailbox's other notices. */
    fun dismiss(mailboxId: String, emailId: String)

    fun clearAll()
}

/** Schedules the one periodic background check. */
interface NewMailScheduler {
    /** Replaces any existing schedule with one at [intervalMinutes]. */
    fun schedule(intervalMinutes: Int)
    fun cancel()
}

/** Sets the app icon's unread badge, respecting the OS's notification/badge permission. */
interface AppBadge {
    /** Shows [count] on the icon, or clears the badge when [count] is zero or less. */
    suspend fun setCount(count: Int)
    suspend fun clear()
}
