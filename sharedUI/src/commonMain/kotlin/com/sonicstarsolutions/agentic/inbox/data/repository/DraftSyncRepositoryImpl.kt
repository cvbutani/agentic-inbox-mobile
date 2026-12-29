package com.sonicstarsolutions.agentic.inbox.data.repository

import com.sonicstarsolutions.agentic.inbox.data.network.AgenticInboxApi
import com.sonicstarsolutions.agentic.inbox.data.network.ApiException
import com.sonicstarsolutions.agentic.inbox.data.network.dto.DraftRequestDto
import com.sonicstarsolutions.agentic.inbox.data.network.safeApiCall
import com.sonicstarsolutions.agentic.inbox.domain.model.Draft
import com.sonicstarsolutions.agentic.inbox.domain.repository.DraftSyncRepository
import io.ktor.client.plugins.ResponseException

class DraftSyncRepositoryImpl(
    private val api: AgenticInboxApi,
    private val capabilities: DraftSyncCapability,
) : DraftSyncRepository {

    private suspend fun unsupported(): Result<Unit>? =
        if (capabilities.draftsSupported()) {
            null
        } else {
            Result.failure(IllegalStateException("Server doesn't support draft sync yet"))
        }

    override suspend fun create(mailboxId: String, draft: Draft): Result<Unit> {
        draft.attachmentSyncError()?.let { return it }
        unsupported()?.let { return it }
        return safeApiCall { api.createDraft(mailboxId, draft.toRequestDto(includeDraftId = true)) }.map {}
    }

    override suspend fun update(mailboxId: String, draft: Draft): Result<Unit> {
        draft.attachmentSyncError()?.let { return it }
        unsupported()?.let { return it }
        val updated = safeApiCall { api.updateDraft(mailboxId, draft.id, draft.toRequestDto(includeDraftId = false)) }
        // 404: the server draft was deleted on the web (or by the agent) while this device held
        // offline edits. Recreate it through the idempotent POST upsert instead of retrying a
        // dead id forever.
        if (updated.exceptionOrNull()?.isNotFound() == true) return create(mailboxId, draft)
        return updated.map {}
    }

    override suspend fun delete(mailboxId: String, draftId: String): Result<Unit> {
        // Verify the id still refers to a draft before using the general email DELETE: if the
        // draft was sent from the web it now belongs to a sent message we must not remove.
        val current = safeApiCall { api.getEmail(mailboxId, draftId) }
        val email = current.getOrNull()
        if (email == null) {
            return if (current.exceptionOrNull()?.isNotFound() == true) {
                Result.success(Unit)
            } else {
                current.map {}
            }
        }
        if (email.folderId != DRAFT_FOLDER) return Result.success(Unit)
        return safeApiCall { api.deleteEmail(mailboxId, draftId) }
    }
}

/**
 * The Worker's DraftBody has no attachment fields yet. Pushing only the text would overwrite the
 * server draft with a lossy copy, so drafts carrying files stay pending locally until the server
 * supports draft attachments.
 */
private fun Draft.attachmentSyncError(): Result<Unit>? =
    if (attachments.isNotEmpty()) {
        Result.failure(IllegalStateException("Server drafts don't support attachments yet"))
    } else {
        null
    }

/** Server folder id for drafts; only rows still in this folder may be deleted as draft cleanup. */
private const val DRAFT_FOLDER = "draft"

/** 404 is mapped to [ApiException] only when the server sends its JSON error body; a bare 404
 * stays a Ktor [ResponseException]. Treat both as "the server draft no longer exists". */
private fun Throwable.isNotFound(): Boolean =
    (this is ApiException && status == 404) ||
        (this is ResponseException && response.status.value == 404)

/** Only reply-shaped drafts carry threading fields; a forwarded draft is a fresh compose. */
private fun Draft.toRequestDto(includeDraftId: Boolean): DraftRequestDto {
    val isReply = mode == "REPLY" || mode == "REPLY_ALL" || mode == "EDIT_DRAFT"
    return DraftRequestDto(
        to = to.trim().ifBlank { null },
        cc = cc.trim().ifBlank { null },
        bcc = bcc.trim().ifBlank { null },
        subject = subject,
        body = body,
        // Legacy EDIT_DRAFT rows stored the draft's own id here; never send a self-reference.
        inReplyTo = originalEmailId?.trim()?.takeIf { isReply && it.isNotBlank() && it != id },
        threadId = threadId?.trim()?.takeIf { isReply && it.isNotBlank() },
        draftId = id.takeIf { includeDraftId },
    )
}
