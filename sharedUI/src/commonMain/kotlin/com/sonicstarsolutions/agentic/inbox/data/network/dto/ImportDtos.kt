package com.sonicstarsolutions.agentic.inbox.data.network.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Body of POST .../import/imap/test. The password is sent once and redacted from toString. */
@Serializable
data class ImapConnectionDto(
    @SerialName("host") val host: String,
    @SerialName("port") val port: Int,
    @SerialName("security") val security: String,
    @SerialName("username") val username: String,
    @SerialName("password") val password: String,
) {
    override fun toString(): String =
        "ImapConnectionDto(host=$host, port=$port, security=$security, username=$username, password=***)"
}

/** Body of POST .../import/imap/start: a connection plus the folder mapping. */
@Serializable
data class StartImapImportDto(
    @SerialName("host") val host: String,
    @SerialName("port") val port: Int,
    @SerialName("security") val security: String,
    @SerialName("username") val username: String,
    @SerialName("password") val password: String,
    /** Source folder path -> system folder id, "new:<Name>", or null to skip. */
    @SerialName("folderMap") val folderMap: Map<String, String?>? = null,
) {
    override fun toString(): String =
        "StartImapImportDto(host=$host, port=$port, security=$security, username=$username, password=***, folderMap=$folderMap)"
}

/** Body of POST .../import/imap/retry-failed. */
@Serializable
data class RetryFailedImportDto(
    @SerialName("password") val password: String,
) {
    override fun toString(): String = "RetryFailedImportDto(password=***)"
}

@Serializable
data class ProbeFolderDto(
    @SerialName("path") val path: String,
    @SerialName("name") val name: String,
    @SerialName("messages") val messages: Int = 0,
    @SerialName("suggested") val suggested: String? = null,
)

@Serializable
data class ProbeResultDto(
    @SerialName("folders") val folders: List<ProbeFolderDto> = emptyList(),
    @SerialName("totalMessages") val totalMessages: Int = 0,
)

@Serializable
data class ImportSourceDto(
    @SerialName("host") val host: String,
    @SerialName("port") val port: Int,
    @SerialName("security") val security: String,
    @SerialName("username") val username: String,
)

@Serializable
data class ImportFailureDto(
    @SerialName("folder") val folder: String,
    @SerialName("path") val path: String,
    @SerialName("uid") val uid: Int = 0,
    @SerialName("uidValidity") val uidValidity: Long = 0,
    @SerialName("reason") val reason: String,
)

@Serializable
data class ImportTotalsDto(
    @SerialName("folders") val folders: Int = 0,
    @SerialName("messages") val messages: Int = 0,
)

@Serializable
data class ImportCountsDto(
    @SerialName("imported") val imported: Int = 0,
    @SerialName("skipped") val skipped: Int = 0,
    @SerialName("failed") val failed: Int = 0,
)

@Serializable
data class ImportRetryDto(
    @SerialName("attempt") val attempt: Int = 0,
    @SerialName("nextAttemptAt") val nextAttemptAt: String,
)

/** Response of GET .../import/imap/status and of every job-control POST. */
@Serializable
data class ImapImportStatusDto(
    @SerialName("status") val status: String,
    @SerialName("source") val source: ImportSourceDto? = null,
    @SerialName("startedBy") val startedBy: String? = null,
    @SerialName("currentFolder") val currentFolder: String? = null,
    @SerialName("totals") val totals: ImportTotalsDto = ImportTotalsDto(),
    @SerialName("folderIndex") val folderIndex: Int = 0,
    @SerialName("counts") val counts: ImportCountsDto = ImportCountsDto(),
    @SerialName("failures") val failures: List<ImportFailureDto> = emptyList(),
    @SerialName("failureCount") val failureCount: Int = 0,
    @SerialName("error") val error: String? = null,
    @SerialName("retry") val retry: ImportRetryDto? = null,
    @SerialName("startedAt") val startedAt: String? = null,
    @SerialName("updatedAt") val updatedAt: String? = null,
    @SerialName("finishedAt") val finishedAt: String? = null,
)
