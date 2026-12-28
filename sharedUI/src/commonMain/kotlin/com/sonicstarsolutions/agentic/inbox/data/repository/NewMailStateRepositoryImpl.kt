package com.sonicstarsolutions.agentic.inbox.data.repository

import com.sonicstarsolutions.agentic.inbox.data.local.NewMailStateStorage
import com.sonicstarsolutions.agentic.inbox.domain.model.NewMailState
import com.sonicstarsolutions.agentic.inbox.domain.repository.NewMailStateRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class NewMailStateRepositoryImpl(private val storage: NewMailStateStorage) : NewMailStateRepository {

    // The inbox on screen and a background check can both write; one read-modify-write at a time.
    private val writes = Mutex()

    override suspend fun watermark(mailboxId: String): Long? = storage.read().watermarks[mailboxId]

    override suspend fun lastCheckedAt(mailboxId: String): Long? = storage.read().lastCheckedAt[mailboxId]

    override suspend fun advanceWatermark(mailboxId: String, receivedAt: Long) = change { state ->
        val current = state.watermarks[mailboxId]
        if (current != null && current >= receivedAt) {
            state
        } else {
            state.copy(watermarks = state.watermarks + (mailboxId to receivedAt))
        }
    }

    override suspend fun recordCheck(mailboxId: String, at: Long) =
        change { it.copy(lastCheckedAt = it.lastCheckedAt + (mailboxId to at)) }

    override suspend fun unreadCounts(): Map<String, Int> = storage.read().unreadCounts

    override suspend fun setUnreadCount(mailboxId: String, count: Int) = change { state ->
        val clamped = count.coerceAtLeast(0)
        if (state.unreadCounts[mailboxId] == clamped) {
            state
        } else {
            state.copy(unreadCounts = state.unreadCounts + (mailboxId to clamped))
        }
    }

    override suspend fun adjustUnreadCount(mailboxId: String, delta: Int) = change { state ->
        val current = state.unreadCounts[mailboxId] ?: 0
        val updated = (current + delta).coerceAtLeast(0)
        if (updated == current && mailboxId in state.unreadCounts) {
            state
        } else {
            state.copy(unreadCounts = state.unreadCounts + (mailboxId to updated))
        }
    }

    override suspend fun authFailureCount(): Int = storage.read().authFailures

    override suspend fun recordAuthFailure() =
        change { it.copy(authFailures = it.authFailures + 1) }

    override suspend fun resetAuthFailures() = change { state ->
        if (state.authFailures == 0) state else state.copy(authFailures = 0)
    }

    override suspend fun forget(mailboxId: String) = change {
        it.copy(
            watermarks = it.watermarks - mailboxId,
            lastCheckedAt = it.lastCheckedAt - mailboxId,
            unreadCounts = it.unreadCounts - mailboxId,
        )
    }

    override suspend fun clear() = change { NewMailState() }

    private suspend fun change(transform: (NewMailState) -> NewMailState) = writes.withLock {
        val before = storage.read()
        val after = transform(before)
        if (after != before) storage.write(after)
    }
}
