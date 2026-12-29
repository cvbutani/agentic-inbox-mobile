package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.data.network.ApiException
import com.sonicstarsolutions.agentic.inbox.domain.model.Draft
import com.sonicstarsolutions.agentic.inbox.domain.model.PendingDraftDeletion
import com.sonicstarsolutions.agentic.inbox.domain.repository.DraftRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.DraftSyncRepository
import io.ktor.client.plugins.ResponseException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Pushes local drafts to the Worker and owns draft deletion. Local Room writes/deletes use a
 * short-lived [localMutex]; network pushes/deletes use a separate [networkMutex]. Keeping the
 * local write path off the network lock means a slow pending sync can never delay an autosave.
 * A discard/send cleanup writes a tombstone under [localMutex] before waiting for the network lock,
 * and pushes re-check tombstone/local state under [localMutex], so an in-flight push cannot
 * recreate or mark synced a deleted draft.
 */
class SyncDraftUseCase(
    private val drafts: DraftRepository,
    private val remote: DraftSyncRepository,
) {
    private val localMutex = Mutex()
    private val networkMutex = Mutex()

    suspend operator fun invoke(draft: Draft): Result<Unit> = networkMutex.withLock { pushLocked(draft) }

    /**
     * Writes [draft] to local Room before waiting for the network lock, so autosave persistence is
     * never blocked behind unrelated pending pushes. [shouldSave] is re-checked after the local
     * write; if discard/send won the race, the just-written row is removed without any network
     * request.
     */
    suspend fun saveAndSync(draft: Draft, shouldSave: () -> Boolean = { true }): Result<Unit> {
        val saved = localMutex.withLock {
            if (!shouldSave()) return@withLock false
            // A live composer save re-claims this id; a tombstone left by an earlier failed
            // discard must not silently drop the user's new edits. Stale pushes are still
            // rejected by the tombstone/ownership re-check in pushLocked.
            drafts.clearDeletion(draft.id)
            drafts.save(draft)
            if (!shouldSave()) {
                drafts.delete(draft.id)
                return@withLock false
            }
            true
        }
        if (!saved) return Result.success(Unit)
        return networkMutex.withLock { pushLocked(draft) }
    }

    /**
     * Deletes only the local Room row, without a tombstone or server delete. Used when an Outbox
     * send owns the server draft row and will clean it up only after the message actually sends.
     */
    suspend fun deleteLocal(draftId: String) {
        localMutex.withLock { drafts.delete(draftId) }
    }

    /**
     * Deletes [draftId] locally and on the server. The local row and tombstone are updated before
     * waiting for any in-flight push; the tombstone is cleared only after the server confirms the
     * delete (or says 404). A failed delete stays queued for retry.
     */
    suspend fun delete(draftId: String, mailboxId: String? = null) {
        val deletion = localMutex.withLock {
            val draft = drafts.get(draftId)
            // The row's own mailbox wins; the parameter is only a fallback for server drafts that
            // were never saved locally (and so have no row to say which mailbox they belong to).
            val resolvedMailbox = draft?.mailboxId?.takeIf { it.isNotBlank() } ?: mailboxId
            if (draft != null) drafts.delete(draftId)
            // A conflicted draft's server id now belongs to a non-draft message; never DELETE it.
            if (draft?.syncConflict == true) return@withLock null
            if (resolvedMailbox != null) {
                drafts.queueDeletion(resolvedMailbox, draftId)
                PendingDraftDeletion(resolvedMailbox, draftId)
            } else {
                null
            }
        }
        if (deletion != null) networkMutex.withLock { attemptDeletionLocked(deletion) }
    }

    /** Retries pending deletions first, then pushes pending drafts for [mailboxId]. */
    suspend fun syncPending(mailboxId: String) {
        val deletions = localMutex.withLock { drafts.pendingDeletions(mailboxId) }
        deletions.forEach { deletion -> networkMutex.withLock { attemptDeletionLocked(deletion) } }
        val pending = localMutex.withLock { drafts.pendingForMailbox(mailboxId) }
        pending.forEach { draft -> networkMutex.withLock { pushLocked(draft) } }
    }

    /**
     * Syncs every mailbox's pending drafts/deletions, including drafts created while offline in
     * mailboxes the user is no longer viewing (e.g. while browsing All inboxes).
     */
    suspend fun syncAllPending() {
        val deletions = localMutex.withLock { drafts.allPendingDeletions() }
        deletions.forEach { deletion -> networkMutex.withLock { attemptDeletionLocked(deletion) } }
        val pending = localMutex.withLock { drafts.pendingForSync() }
        pending.forEach { draft -> networkMutex.withLock { pushLocked(draft) } }
    }

    /** Pushes while [networkMutex] is held; re-validates local state under [localMutex] first. */
    private suspend fun pushLocked(draft: Draft): Result<Unit> {
        val proceed = localMutex.withLock {
            val current = drafts.get(draft.id)
            when {
                drafts.isDeletionQueued(draft.id) || current == null -> false
                current.updatedAt > draft.updatedAt -> false
                current.syncConflict -> false
                else -> true
            }
        }
        if (!proceed) return Result.success(Unit)
        val result = if (draft.serverSynced) {
            remote.update(draft.mailboxId, draft)
        } else {
            remote.create(draft.mailboxId, draft)
        }
        if (result.isSuccess) {
            localMutex.withLock { drafts.markSynced(draft.id, draft.updatedAt) }
        } else if (result.exceptionOrNull()?.isDraftConflict() == true) {
            // The id now belongs to a message that is no longer a draft (e.g. sent from web).
            // Keep the local copy as a terminal conflict instead of retrying forever.
            localMutex.withLock { drafts.markSyncConflict(draft.id, draft.updatedAt) }
        }
        return result
    }

    private suspend fun attemptDeletionLocked(deletion: PendingDraftDeletion) {
        // A save that re-claimed this id clears the tombstone; a stale queued deletion must not
        // delete the freshly recreated server draft.
        val stillQueued = localMutex.withLock { drafts.isDeletionQueued(deletion.draftId) }
        if (!stillQueued) return
        val result = remote.delete(deletion.mailboxId, deletion.draftId)
        // 404 means it never existed (or was already removed) - the cleanup is done either way.
        if (result.isSuccess || result.exceptionOrNull()?.isDraftDeleteNotFound() == true) {
            localMutex.withLock { drafts.clearDeletion(deletion.draftId) }
        }
    }
}

private fun Throwable.isDraftDeleteNotFound(): Boolean = when (this) {
    is ApiException -> status == 404
    is ResponseException -> response.status.value == 404
    else -> false
}

private fun Throwable.isDraftConflict(): Boolean = when (this) {
    is ApiException -> status == 409
    is ResponseException -> response.status.value == 409
    else -> false
}
