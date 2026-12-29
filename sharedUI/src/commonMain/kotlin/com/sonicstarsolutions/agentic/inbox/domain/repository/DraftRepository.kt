package com.sonicstarsolutions.agentic.inbox.domain.repository

import com.sonicstarsolutions.agentic.inbox.domain.model.Draft
import com.sonicstarsolutions.agentic.inbox.domain.model.PendingDraftDeletion
import kotlinx.coroutines.flow.Flow

/**
 * Local Room cache/outbox for unsent messages. Network syncing is a separate concern
 * ([com.sonicstarsolutions.agentic.inbox.domain.repository.DraftSyncRepository]); this store never
 * returns [Result] because there's nothing to fail but the local database.
 */
interface DraftRepository {
    suspend fun save(draft: Draft)
    suspend fun get(id: String): Draft?
    fun observe(mailboxId: String): Flow<List<Draft>>
    suspend fun delete(id: String)

    /** Drafts for [mailboxId] with local changes not yet accepted by the server. */
    suspend fun pendingForMailbox(mailboxId: String): List<Draft>

    /** Every pending draft across all mailboxes, oldest first. */
    suspend fun pendingForSync(): List<Draft>

    /** Clears pending state only when the row still has [updatedAt] (not edited while in flight). */
    suspend fun markSynced(id: String, updatedAt: Long)

    /** Marks a row whose server id is no longer a draft (409) as a terminal local conflict. */
    suspend fun markSyncConflict(id: String, updatedAt: Long)

    /** Records a server draft delete (tombstone) that may need retrying after a failure. */
    suspend fun queueDeletion(mailboxId: String, draftId: String)

    suspend fun clearDeletion(draftId: String)

    suspend fun pendingDeletions(mailboxId: String): List<PendingDraftDeletion>

    /** Every pending server draft deletion across all mailboxes. */
    suspend fun allPendingDeletions(): List<PendingDraftDeletion>

    /** True while [draftId] is tombstoned; an in-flight push must not recreate it. */
    suspend fun isDeletionQueued(draftId: String): Boolean
}
