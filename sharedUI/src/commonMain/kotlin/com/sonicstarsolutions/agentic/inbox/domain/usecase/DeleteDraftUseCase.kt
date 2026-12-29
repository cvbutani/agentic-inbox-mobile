package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.domain.repository.DraftRepository

/**
 * Removes a draft locally and cleans up its server row through [SyncDraftUseCase] so deletion and
 * in-flight pushes share the same synchronization boundary. The optional [mailboxId] covers a
 * server draft that was opened and deleted without ever having a local Room row.
 */
class DeleteDraftUseCase(
    private val repository: DraftRepository,
    private val sync: SyncDraftUseCase? = null,
) {
    suspend operator fun invoke(id: String, mailboxId: String? = null) {
        if (sync != null) {
            sync.delete(id, mailboxId)
        } else {
            repository.delete(id)
        }
    }

    /** Removes only the local row; the server copy is left untouched (Outbox owns its cleanup). */
    suspend fun deleteLocalOnly(id: String) {
        if (sync != null) {
            sync.deleteLocal(id)
        } else {
            repository.delete(id)
        }
    }
}
