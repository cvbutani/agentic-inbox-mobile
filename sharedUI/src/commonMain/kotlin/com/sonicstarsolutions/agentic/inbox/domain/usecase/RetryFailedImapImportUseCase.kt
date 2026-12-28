package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.domain.model.ImportStatus
import com.sonicstarsolutions.agentic.inbox.domain.repository.ImportRepository

class RetryFailedImapImportUseCase(
    private val repository: ImportRepository,
) {
    suspend operator fun invoke(mailboxId: String, password: String): Result<ImportStatus> =
        repository.retryFailed(mailboxId, password)
}
