package com.sonicstarsolutions.agentic.inbox.platform

import com.sonicstarsolutions.agentic.inbox.domain.model.NewMailBatch

/** Shows and removes new-mail notifications. */
interface NewMailNotifier {
    suspend fun notify(batch: NewMailBatch)
    fun clear(mailboxId: String)
    fun clearAll()
}

/** Schedules the one periodic background check. */
interface NewMailScheduler {
    /** Replaces any existing schedule with one at [intervalMinutes]. */
    fun schedule(intervalMinutes: Int)
    fun cancel()
}

