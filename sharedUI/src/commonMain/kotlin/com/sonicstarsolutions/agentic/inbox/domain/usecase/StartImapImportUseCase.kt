package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.domain.model.ImapConnection
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportStatus
import com.sonicstarsolutions.agentic.inbox.domain.repository.ImportRepository

class StartImapImportUseCase(
    private val repository: ImportRepository,
) {
    suspend operator fun invoke(
        mailboxId: String,
        connection: ImapConnection,
        folderMap: Map<String, String?>,
    ): Result<ImportStatus> = repository.startImport(mailboxId, connection, folderMap)
}
