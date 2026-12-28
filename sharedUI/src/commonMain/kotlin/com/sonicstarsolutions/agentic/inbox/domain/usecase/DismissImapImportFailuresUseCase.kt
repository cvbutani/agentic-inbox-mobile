package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.domain.model.ImportStatus
import com.sonicstarsolutions.agentic.inbox.domain.repository.ImportRepository

class DismissImapImportFailuresUseCase(
    private val repository: ImportRepository,
) {
    suspend operator fun invoke(mailboxId: String): Result<ImportStatus> =
        repository.dismissFailures(mailboxId)
}
