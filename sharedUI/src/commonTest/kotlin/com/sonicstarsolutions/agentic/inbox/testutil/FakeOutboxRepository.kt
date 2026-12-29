package com.sonicstarsolutions.agentic.inbox.testutil

import com.sonicstarsolutions.agentic.inbox.domain.model.OutboxMessage
import com.sonicstarsolutions.agentic.inbox.domain.repository.OutboxRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeOutboxRepository(
    initial: List<OutboxMessage> = emptyList(),
) : OutboxRepository {
    private val rows = MutableStateFlow(initial)

    val enqueued = mutableListOf<OutboxMessage>()
    val deleted = mutableListOf<String>()
    val failures = mutableListOf<Triple<String, String?, Boolean>>()
    val retryDeadlines = mutableListOf<Pair<String, Long?>>()
    val awaitingCleanup = mutableListOf<String>()

    /** When set, [enqueue] throws here instead of persisting the message. */
    var enqueueThrows: (() -> Exception)? = null

    /** When set, [getAll] throws here to simulate a Room failure. */
    var getAllThrows: Exception? = null

    /** When set, [get] throws here to simulate a Room failure during retry. */
    var getThrows: Exception? = null

    /** When set, [delete] throws here to simulate a Room failure during manual delete. */
    var deleteThrows: Exception? = null

    override suspend fun enqueue(message: OutboxMessage) {
        enqueueThrows?.invoke()?.let { throw it }
        enqueued += message
        rows.value = rows.value.filterNot { it.id == message.id } + message
    }

    override fun observeForMailbox(mailboxId: String): Flow<List<OutboxMessage>> =
        rows.map { list -> list.filter { it.mailboxId == mailboxId } }

    override suspend fun getAll(): List<OutboxMessage> {
        getAllThrows?.let { throw it }
        return rows.value.toList()
    }

    override suspend fun get(id: String): OutboxMessage? {
        getThrows?.let { throw it }
        return rows.value.firstOrNull { it.id == id }
    }

    override suspend fun delete(id: String) {
        deleteThrows?.let { throw it }
        deleted += id
        rows.value = rows.value.filterNot { it.id == id }
    }

    override suspend fun markFailure(id: String, error: String?, permanent: Boolean, retryAtEpochMillis: Long?) {
        failures += Triple(id, error, permanent)
        retryDeadlines += id to retryAtEpochMillis
        rows.value = rows.value.map { row ->
            if (row.id == id) {
                row.copy(lastError = error, failedPermanently = permanent, retryAtEpochMillis = retryAtEpochMillis)
            } else {
                row
            }
        }
    }

    override suspend fun markAwaitingCleanup(id: String, error: String?, retryAtEpochMillis: Long?) {
        awaitingCleanup += id
        rows.value = rows.value.map { row ->
            if (row.id == id) {
                row.copy(
                    sendSucceeded = true,
                    failedPermanently = false,
                    lastError = error,
                    retryAtEpochMillis = retryAtEpochMillis,
                )
            } else {
                row
            }
        }
    }
}
