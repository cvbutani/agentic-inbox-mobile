package com.sonicstarsolutions.agentic.inbox.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface OutboxDao {
    @Upsert
    suspend fun upsert(message: OutboxEntity)

    @Query("SELECT * FROM outbox WHERE mailboxId = :mailboxId ORDER BY createdAt ASC")
    fun observeForMailbox(mailboxId: String): Flow<List<OutboxEntity>>

    @Query("SELECT * FROM outbox ORDER BY createdAt ASC")
    suspend fun getAll(): List<OutboxEntity>

    @Query("SELECT * FROM outbox WHERE id = :id")
    suspend fun getById(id: String): OutboxEntity?

    @Query("DELETE FROM outbox WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE outbox SET lastError = :error, failedPermanently = :permanent, retryAtEpochMillis = :retryAtEpochMillis WHERE id = :id")
    suspend fun markFailure(id: String, error: String?, permanent: Boolean, retryAtEpochMillis: Long?)

    @Query("UPDATE outbox SET sendSucceeded = 1, failedPermanently = 0, lastError = :error, retryAtEpochMillis = :retryAtEpochMillis WHERE id = :id")
    suspend fun markAwaitingCleanup(id: String, error: String?, retryAtEpochMillis: Long?)
}
