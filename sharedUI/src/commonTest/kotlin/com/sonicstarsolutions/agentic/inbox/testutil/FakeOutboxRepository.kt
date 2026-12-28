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

    override suspend fun enqueue(message: OutboxMessage) {
        enqueued += message
        rows.value = rows.value.filterNot { it.id == message.id } + message
    }

    override fun observeForMailbox(mailboxId: String): Flow<List<OutboxMessage>> =
        rows.map { list -> list.filter { it.mailboxId == mailboxId } }

    override suspend fun getAll(): List<OutboxMessage> = rows.value.toList()

    override suspend fun get(id: String): OutboxMessage? = rows.value.firstOrNull { it.id == id }

    override suspend fun delete(id: String) {
        deleted += id
        rows.value = rows.value.filterNot { it.id == id }
    }

    override suspend fun markFailure(id: String, error: String?, permanent: Boolean) {
        failures += Triple(id, error, permanent)
        rows.value = rows.value.map { row ->
            if (row.id == id) row.copy(lastError = error, failedPermanently = permanent) else row
        }
    }
}
