package com.sonicstarsolutions.agentic.inbox.data.repository

import com.sonicstarsolutions.agentic.inbox.data.network.AgenticInboxApi
import com.sonicstarsolutions.agentic.inbox.data.network.safeApiCall
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Whether the deployment offers optional endpoints beyond the core mail routes. */
fun interface DraftSyncCapability {
    suspend fun draftsSupported(): Boolean
}

/**
 * Discovers deployment capabilities from `GET /api/v1/config` and caches them for the session.
 * A failed config call is not cached, so a later sync can retry discovery; until it succeeds
 * draft pushes are skipped rather than sent to an endpoint the Worker may not expose.
 */
class ServerCapabilities(
    private val api: AgenticInboxApi,
) : DraftSyncCapability {
    private val mutex = Mutex()
    private var drafts: Boolean? = null

    override suspend fun draftsSupported(): Boolean {
        drafts?.let { return it }
        return mutex.withLock {
            drafts?.let { return@withLock it }
            val config = safeApiCall { api.getConfig() }.getOrNull() ?: return@withLock false
            config.draftsSupported.also { drafts = it }
        }
    }
}
