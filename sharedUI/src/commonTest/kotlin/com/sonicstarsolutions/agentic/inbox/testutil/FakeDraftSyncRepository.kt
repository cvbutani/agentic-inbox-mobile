package com.sonicstarsolutions.agentic.inbox.testutil

import com.sonicstarsolutions.agentic.inbox.domain.model.Draft
import com.sonicstarsolutions.agentic.inbox.domain.repository.DraftSyncRepository
import kotlinx.coroutines.CompletableDeferred

class FakeDraftSyncRepository : DraftSyncRepository {
    val createCalls = mutableListOf<Pair<String, Draft>>()
    val updateCalls = mutableListOf<Pair<String, Draft>>()
    val deleteCalls = mutableListOf<Pair<String, String>>()

    var createResult: (Draft) -> Result<Unit> = { Result.success(Unit) }
    var updateResult: (Draft) -> Result<Unit> = { Result.success(Unit) }
    var deleteResult: (String, String) -> Result<Unit> = { _, _ -> Result.success(Unit) }

    /** When set, create/update suspend here until completed, to hold a sync in flight. */
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun create(mailboxId: String, draft: Draft): Result<Unit> {
        createCalls += mailboxId to draft
        gate?.await()
        return createResult(draft)
    }

    override suspend fun update(mailboxId: String, draft: Draft): Result<Unit> {
        updateCalls += mailboxId to draft
        gate?.await()
        return updateResult(draft)
    }

    override suspend fun delete(mailboxId: String, draftId: String): Result<Unit> {
        deleteCalls += mailboxId to draftId
        return deleteResult(mailboxId, draftId)
    }
}
