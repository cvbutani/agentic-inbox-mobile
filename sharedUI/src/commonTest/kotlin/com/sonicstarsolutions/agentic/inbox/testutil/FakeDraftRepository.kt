package com.sonicstarsolutions.agentic.inbox.testutil

import com.sonicstarsolutions.agentic.inbox.domain.model.Draft
import com.sonicstarsolutions.agentic.inbox.domain.model.PendingDraftDeletion
import com.sonicstarsolutions.agentic.inbox.domain.repository.DraftRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeDraftRepository(
    initial: List<Draft> = emptyList(),
) : DraftRepository {
    private val rows = MutableStateFlow(initial)

    val saved: List<Draft> get() = rows.value
    val saveCalls = mutableListOf<Draft>()
    val deleteCalls = mutableListOf<String>()

    /** When set, [save] suspends here before recording — models the real DAO's write actually
     * taking time, which is what lets a test hold one save in flight while another starts. */
    var saveGate: CompletableDeferred<Unit>? = null

    override suspend fun save(draft: Draft) {
        saveCalls += draft
        saveGate?.await()
        rows.value = rows.value.filterNot { it.id == draft.id } + draft
    }

    override suspend fun get(id: String): Draft? = rows.value.firstOrNull { it.id == id }

    override fun observe(mailboxId: String): Flow<List<Draft>> =
        rows.map { list -> list.filter { it.mailboxId == mailboxId }.sortedByDescending { it.updatedAt } }

    override suspend fun delete(id: String) {
        deleteCalls += id
        rows.value = rows.value.filterNot { it.id == id }
    }

    val markSyncedCalls = mutableListOf<Pair<String, Long>>()
    val markConflictCalls = mutableListOf<Pair<String, Long>>()

    override suspend fun pendingForMailbox(mailboxId: String): List<Draft> =
        rows.value.filter { it.mailboxId == mailboxId && it.pendingSync && !it.syncConflict }.sortedBy { it.updatedAt }

    override suspend fun pendingForSync(): List<Draft> =
        rows.value.filter { it.pendingSync && !it.syncConflict }.sortedBy { it.updatedAt }

    override suspend fun markSynced(id: String, updatedAt: Long) {
        markSyncedCalls += id to updatedAt
        rows.value = rows.value.map { draft ->
            if (draft.id == id && draft.updatedAt <= updatedAt) {
                draft.copy(pendingSync = false, serverSynced = true, syncConflict = false)
            } else {
                draft
            }
        }
    }

    override suspend fun markSyncConflict(id: String, updatedAt: Long) {
        markConflictCalls += id to updatedAt
        rows.value = rows.value.map { draft ->
            if (draft.id == id && draft.updatedAt == updatedAt) {
                draft.copy(pendingSync = false, syncConflict = true)
            } else {
                draft
            }
        }
    }

    private val deletions = MutableStateFlow<List<PendingDraftDeletion>>(emptyList())
    val queueDeletionCalls = mutableListOf<Pair<String, String>>()

    override suspend fun queueDeletion(mailboxId: String, draftId: String) {
        queueDeletionCalls += mailboxId to draftId
        deletions.value = deletions.value.filterNot { it.draftId == draftId } + PendingDraftDeletion(mailboxId, draftId)
    }

    override suspend fun clearDeletion(draftId: String) {
        deletions.value = deletions.value.filterNot { it.draftId == draftId }
    }

    override suspend fun pendingDeletions(mailboxId: String): List<PendingDraftDeletion> =
        deletions.value.filter { it.mailboxId == mailboxId }

    override suspend fun allPendingDeletions(): List<PendingDraftDeletion> = deletions.value.toList()

    override suspend fun isDeletionQueued(draftId: String): Boolean =
        deletions.value.any { it.draftId == draftId }
}
