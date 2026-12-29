package com.sonicstarsolutions.agentic.inbox.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface DraftDeletionDao {
    @Upsert
    suspend fun upsert(deletion: DraftDeletionEntity)

    @Query("SELECT * FROM draft_deletions WHERE mailboxId = :mailboxId ORDER BY draftId ASC")
    suspend fun getForMailbox(mailboxId: String): List<DraftDeletionEntity>

    @Query("SELECT * FROM draft_deletions ORDER BY draftId ASC")
    suspend fun getAll(): List<DraftDeletionEntity>

    @Query("SELECT COUNT(*) FROM draft_deletions WHERE draftId = :draftId")
    suspend fun countForDraft(draftId: String): Int

    @Query("DELETE FROM draft_deletions WHERE draftId = :draftId")
    suspend fun deleteById(draftId: String)
}
