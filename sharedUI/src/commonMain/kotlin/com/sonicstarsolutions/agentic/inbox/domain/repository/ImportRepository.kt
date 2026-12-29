package com.sonicstarsolutions.agentic.inbox.domain.repository

import com.sonicstarsolutions.agentic.inbox.domain.model.ImapConnection
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportStatus
import com.sonicstarsolutions.agentic.inbox.domain.model.ProbeResult

/**
 * IMAP import backend endpoints. Nothing here persists the password: it is passed straight through
 * on test/start/retry and never stored in Room, Settings or DataStore.
 */
interface ImportRepository {
    /** Sign in and list folders with counts; imports nothing. */
    suspend fun testConnection(mailboxId: String, connection: ImapConnection): Result<ProbeResult>

    suspend fun startImport(
        mailboxId: String,
        connection: ImapConnection,
        folderMap: Map<String, String?>,
    ): Result<ImportStatus>

    suspend fun getStatus(mailboxId: String): Result<ImportStatus>

    suspend fun cancelImport(mailboxId: String): Result<ImportStatus>

    /** Backend requires the password again; it was dropped from the job as soon as it stopped. */
    suspend fun retryFailed(mailboxId: String, password: String): Result<ImportStatus>

    suspend fun dismissFailures(mailboxId: String): Result<ImportStatus>
}
