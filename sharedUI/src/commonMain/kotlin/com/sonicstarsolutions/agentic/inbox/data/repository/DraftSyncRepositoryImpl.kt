package com.sonicstarsolutions.agentic.inbox.data.repository

import com.sonicstarsolutions.agentic.inbox.data.network.AgenticInboxApi
import com.sonicstarsolutions.agentic.inbox.data.network.dto.DraftRequestDto
import com.sonicstarsolutions.agentic.inbox.data.network.safeApiCall
import com.sonicstarsolutions.agentic.inbox.domain.model.Draft
import com.sonicstarsolutions.agentic.inbox.domain.repository.DraftSyncRepository

class DraftSyncRepositoryImpl(
    private val api: AgenticInboxApi,
) : DraftSyncRepository {

    override suspend fun create(mailboxId: String, draft: Draft): Result<Unit> {
        draft.attachmentSyncError()?.let { return it }
        return safeApiCall { api.createDraft(mailboxId, draft.toRequestDto(includeDraftId = true)) }.map {}
    }

    override suspend fun update(mailboxId: String, draft: Draft): Result<Unit> {
        draft.attachmentSyncError()?.let { return it }
        return safeApiCall { api.updateDraft(mailboxId, draft.id, draft.toRequestDto(includeDraftId = false)) }.map {}
    }

    override suspend fun delete(mailboxId: String, draftId: String): Result<Unit> =
        safeApiCall { api.deleteEmail(mailboxId, draftId) }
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

/** Only reply-shaped drafts carry threading fields; a forwarded draft is a fresh compose. */
private fun Draft.toRequestDto(includeDraftId: Boolean): DraftRequestDto {
    val isReply = mode == "REPLY" || mode == "REPLY_ALL" || mode == "EDIT_DRAFT"
    return DraftRequestDto(
        to = to.trim().ifBlank { null },
        cc = cc.trim().ifBlank { null },
        bcc = bcc.trim().ifBlank { null },
        subject = subject,
        body = body,
        inReplyTo = originalEmailId?.trim()?.takeIf { isReply && it.isNotBlank() },
        threadId = threadId?.trim()?.takeIf { isReply && it.isNotBlank() },
        draftId = id.takeIf { includeDraftId },
    )
}
