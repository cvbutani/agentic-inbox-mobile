package com.sonicstarsolutions.agentic.inbox.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface DraftDao {
    @Upsert
    suspend fun upsert(draft: DraftEntity)

    @Query("SELECT * FROM drafts WHERE id = :id")
    suspend fun getById(id: String): DraftEntity?

    /** Observed rather than fetched: the Drafts folder updates live while the composer autosaves. */
    @Query("SELECT * FROM drafts WHERE mailboxId = :mailboxId ORDER BY updatedAt DESC")
    fun observeForMailbox(mailboxId: String): Flow<List<DraftEntity>>

    /** Local drafts with changes not yet accepted by the server, oldest first. */
    @Query("SELECT * FROM drafts WHERE mailboxId = :mailboxId AND pendingSync = 1 AND syncConflict = 0 ORDER BY updatedAt ASC")
    suspend fun pendingForMailbox(mailboxId: String): List<DraftEntity>

    /** Every pending local draft across all mailboxes, oldest first. */
    @Query("SELECT * FROM drafts WHERE pendingSync = 1 AND syncConflict = 0 ORDER BY updatedAt ASC")
    suspend fun pendingForSync(): List<DraftEntity>

    /** Marks the row synced only if it has not been edited again while the request was in flight. */
    @Query("UPDATE drafts SET pendingSync = 0, serverSynced = 1, syncConflict = 0 WHERE id = :id AND updatedAt <= :updatedAt")
    suspend fun markSynced(id: String, updatedAt: Long)

    /** Stops retrying a row whose server id is no longer a draft (HTTP 409), keeping it locally. */
    @Query("UPDATE drafts SET pendingSync = 0, syncConflict = 1 WHERE id = :id AND updatedAt = :updatedAt")
    suspend fun markSyncConflict(id: String, updatedAt: Long)

    @Query("DELETE FROM drafts WHERE id = :id")
    suspend fun deleteById(id: String)
}
