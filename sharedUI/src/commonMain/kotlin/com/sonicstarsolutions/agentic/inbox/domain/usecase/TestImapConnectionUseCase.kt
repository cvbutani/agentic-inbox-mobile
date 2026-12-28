package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.domain.model.ImapConnection
import com.sonicstarsolutions.agentic.inbox.domain.model.ProbeResult
import com.sonicstarsolutions.agentic.inbox.domain.repository.ImportRepository

class TestImapConnectionUseCase(
    private val repository: ImportRepository,
) {
    suspend operator fun invoke(mailboxId: String, connection: ImapConnection): Result<ProbeResult> =
        repository.testConnection(mailboxId, connection)
}
