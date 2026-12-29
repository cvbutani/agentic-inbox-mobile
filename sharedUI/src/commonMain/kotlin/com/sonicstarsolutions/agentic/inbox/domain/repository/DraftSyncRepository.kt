package com.sonicstarsolutions.agentic.inbox.domain.repository

import com.sonicstarsolutions.agentic.inbox.domain.model.Draft

/** The server side of drafts - the Worker's `POST /drafts` and `PUT /drafts/:id` endpoints. */
interface DraftSyncRepository {
    /** Creates the draft with [Draft.id] as its server id (idempotent upsert on the Worker). */
    suspend fun create(mailboxId: String, draft: Draft): Result<Unit>

    /** Replaces an existing server draft, keeping [Draft.id]. */
    suspend fun update(mailboxId: String, draft: Draft): Result<Unit>

    /** Best-effort removal of a server draft row (the same DELETE as any email). */
    suspend fun delete(mailboxId: String, draftId: String): Result<Unit>
}
