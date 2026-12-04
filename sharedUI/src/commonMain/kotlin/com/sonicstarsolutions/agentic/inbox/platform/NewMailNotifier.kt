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

/** Stands in until the platform's own notifications exist. */
object NoOpNewMailNotifier : NewMailNotifier {
    override suspend fun notify(batch: NewMailBatch) = Unit
    override fun clear(mailboxId: String) = Unit
    override fun clearAll() = Unit
}

/** Stands in until the platform's own background scheduling exists. */
object NoOpNewMailScheduler : NewMailScheduler {
    override fun schedule(intervalMinutes: Int) = Unit
    override fun cancel() = Unit
}
