package com.sonicstarsolutions.agentic.inbox.data.repository

import com.sonicstarsolutions.agentic.inbox.data.network.AgenticInboxApi
import com.sonicstarsolutions.agentic.inbox.data.network.dto.ImapConnectionDto
import com.sonicstarsolutions.agentic.inbox.data.network.dto.ImapImportStatusDto
import com.sonicstarsolutions.agentic.inbox.data.network.dto.ProbeResultDto
import com.sonicstarsolutions.agentic.inbox.data.network.dto.RetryFailedImportDto
import com.sonicstarsolutions.agentic.inbox.data.network.dto.StartImapImportDto
import com.sonicstarsolutions.agentic.inbox.data.network.safeApiCall
import com.sonicstarsolutions.agentic.inbox.domain.model.ImapConnection
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportCounts
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportFailure
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportJobStatus
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportRetry
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportSecurity
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportSource
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportStatus
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportTotals
import com.sonicstarsolutions.agentic.inbox.domain.model.ProbeFolder
import com.sonicstarsolutions.agentic.inbox.domain.model.ProbeResult
import com.sonicstarsolutions.agentic.inbox.domain.repository.ImportRepository

class ImportRepositoryImpl(
    private val api: AgenticInboxApi,
) : ImportRepository {

    override suspend fun testConnection(mailboxId: String, connection: ImapConnection): Result<ProbeResult> =
        safeApiCall {
            api.testImapConnection(mailboxId, connection.toDto()).toDomain()
        }

    override suspend fun startImport(
        mailboxId: String,
        connection: ImapConnection,
        folderMap: Map<String, String?>,
    ): Result<ImportStatus> =
        safeApiCall {
            api.startImapImport(mailboxId, connection.toStartDto(folderMap)).toDomain()
        }

    override suspend fun getStatus(mailboxId: String): Result<ImportStatus> =
        safeApiCall { api.getImapImportStatus(mailboxId).toDomain() }

    override suspend fun cancelImport(mailboxId: String): Result<ImportStatus> =
        safeApiCall { api.cancelImapImport(mailboxId).toDomain() }

    override suspend fun retryFailed(mailboxId: String, password: String): Result<ImportStatus> =
        safeApiCall { api.retryFailedImapImport(mailboxId, RetryFailedImportDto(password)).toDomain() }

    override suspend fun dismissFailures(mailboxId: String): Result<ImportStatus> =
        safeApiCall { api.dismissImapImportFailures(mailboxId).toDomain() }
}

private fun ImapConnection.toDto(): ImapConnectionDto =
    ImapConnectionDto(
        host = host,
        port = port,
        security = security.wire,
        username = username,
        password = password,
    )

private fun ImapConnection.toStartDto(folderMap: Map<String, String?>): StartImapImportDto =
    StartImapImportDto(
        host = host,
        port = port,
        security = security.wire,
        username = username,
        password = password,
        folderMap = folderMap,
    )

private fun ProbeResultDto.toDomain(): ProbeResult =
    ProbeResult(
        folders = folders.map {
            ProbeFolder(
                path = it.path,
                name = it.name,
                messages = it.messages,
                suggested = it.suggested,
            )
        },
        totalMessages = totalMessages,
    )

private fun ImapImportStatusDto.toDomain(): ImportStatus =
    ImportStatus(
        status = ImportJobStatus.fromWire(status),
        source = source?.let {
            ImportSource(
                host = it.host,
                port = it.port,
                security = ImportSecurity.fromWire(it.security),
                username = it.username,
            )
        },
        startedBy = startedBy,
        currentFolder = currentFolder,
        totals = ImportTotals(folders = totals.folders, messages = totals.messages),
        folderIndex = folderIndex,
        counts = ImportCounts(
            imported = counts.imported,
            skipped = counts.skipped,
            failed = counts.failed,
        ),
        failures = failures.map {
            ImportFailure(
                folder = it.folder,
                path = it.path,
                uid = it.uid,
                uidValidity = it.uidValidity,
                reason = it.reason,
            )
        },
        failureCount = failureCount,
        error = error,
        retry = retry?.let { ImportRetry(attempt = it.attempt, nextAttemptAt = it.nextAttemptAt) },
        startedAt = startedAt,
        updatedAt = updatedAt,
        finishedAt = finishedAt,
    )
