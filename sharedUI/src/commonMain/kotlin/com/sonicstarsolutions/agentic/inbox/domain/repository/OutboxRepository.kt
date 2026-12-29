package com.sonicstarsolutions.agentic.inbox.domain.repository

import com.sonicstarsolutions.agentic.inbox.domain.model.OutboxMessage
import kotlinx.coroutines.flow.Flow

/** Local persistent queue of sends waiting for connectivity or a server retry. */
interface OutboxRepository {
    suspend fun enqueue(message: OutboxMessage)
    fun observeForMailbox(mailboxId: String): Flow<List<OutboxMessage>>
    suspend fun getAll(): List<OutboxMessage>
    suspend fun get(id: String): OutboxMessage?
    suspend fun delete(id: String)

    suspend fun markFailure(id: String, error: String?, permanent: Boolean, retryAtEpochMillis: Long? = null)

    suspend fun markAwaitingCleanup(id: String, error: String?, retryAtEpochMillis: Long? = null)
}
