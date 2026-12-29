package com.sonicstarsolutions.agentic.inbox.domain.model

/** Implicit TLS (usually port 993) or STARTTLS on a plain connection (usually port 143). */
enum class ImportSecurity(val wire: String) {
    TLS("tls"),
    STARTTLS("starttls");

    companion object {
        fun fromWire(value: String): ImportSecurity = entries.firstOrNull { it.wire == value } ?: TLS
    }
}

/** Connection details for the old IMAP account. Lives in memory only: never persisted or logged. */
data class ImapConnection(
    val host: String,
    val port: Int,
    val security: ImportSecurity,
    val username: String,
    val password: String,
) {
    // Redact the password so an accidental log or error trace can never carry it.
    override fun toString(): String =
        "ImapConnection(host=$host, port=$port, security=$security, username=$username, password=***)"
}

/** Provider presets shown on the Import screen, mirroring shared/import.ts in the backend. */
data class ImportProvider(
    val id: String,
    val label: String,
    val host: String,
    val port: Int,
    val security: ImportSecurity,
    /** Shown under the form when this provider is picked. */
    val note: String? = null,
    /** Where to create an app password, when the provider needs one. */
    val helpUrl: String? = null,
)

/** "Other" has no host and is filled in by hand. */
val ImportProviders: List<ImportProvider> = listOf(
    ImportProvider(
        id = "gmail",
        label = "Gmail / Google Workspace",
        host = "imap.gmail.com",
        port = 993,
        security = ImportSecurity.TLS,
        note = "Turn on 2-step verification, then create an app password and use it here instead of your normal password. IMAP must be enabled in Gmail settings.",
        helpUrl = "https://support.google.com/accounts/answer/185833",
    ),
    ImportProvider(
        id = "icloud",
        label = "iCloud Mail",
        host = "imap.mail.me.com",
        port = 993,
        security = ImportSecurity.TLS,
        note = "Use an app-specific password from appleid.apple.com, and your full iCloud address as the username.",
        helpUrl = "https://support.apple.com/en-us/102654",
    ),
    ImportProvider(
        id = "yahoo",
        label = "Yahoo Mail",
        host = "imap.mail.yahoo.com",
        port = 993,
        security = ImportSecurity.TLS,
        note = "Create an app password in Yahoo account security and use it here.",
        helpUrl = "https://help.yahoo.com/kb/SLN15241.html",
    ),
    ImportProvider(
        id = "fastmail",
        label = "Fastmail",
        host = "imap.fastmail.com",
        port = 993,
        security = ImportSecurity.TLS,
        note = "Use an app password with IMAP access.",
    ),
    ImportProvider(
        id = "purelymail",
        label = "Purelymail",
        host = "imap.purelymail.com",
        port = 993,
        security = ImportSecurity.TLS,
    ),
    ImportProvider(
        id = "zoho",
        label = "Zoho Mail",
        host = "imap.zoho.com",
        port = 993,
        security = ImportSecurity.TLS,
        note = "IMAP access must be enabled in Zoho Mail settings.",
    ),
    ImportProvider(
        id = "other",
        label = "Other (enter manually)",
        host = "",
        port = 993,
        security = ImportSecurity.TLS,
    ),
)

/** Hostnames that identify Microsoft's mail services, which no longer allow password IMAP. */
fun isMicrosoftMailHost(host: String): Boolean {
    val h = host.trim().lowercase()
    return h == "outlook.office365.com" ||
        h == "imap-mail.outlook.com" ||
        h.endsWith(".outlook.com") ||
        h.endsWith(".office365.com")
}

enum class ImportJobStatus(val wire: String) {
    IDLE("idle"),
    RUNNING("running"),
    DONE("done"),
    ERROR("error"),
    CANCELED("canceled");

    companion object {
        /** An unknown future state is treated as non-idle so the wizard isn't offered over an active job. */
        fun fromWire(value: String): ImportJobStatus = entries.firstOrNull { it.wire == value } ?: ERROR
    }
}

/**
 * Where a source folder's mail goes: a system folder id ("inbox", "sent", "archive",
 * "trash", "spam"), "new:<Name>" to create a custom folder, or null to skip the folder.
 */
typealias FolderTarget = String?

data class ProbeFolder(
    val path: String,
    val name: String,
    val messages: Int,
    val suggested: FolderTarget,
)

data class ProbeResult(
    val folders: List<ProbeFolder>,
    val totalMessages: Int,
)

data class ImportFailure(
    /** Readable folder name. */
    val folder: String,
    /** Folder name as the server wants it (used to retry). */
    val path: String,
    /** 0 when the whole folder could not be read. */
    val uid: Int,
    val uidValidity: Long,
    val reason: String,
)

data class ImportSource(
    val host: String,
    val port: Int,
    val security: ImportSecurity,
    val username: String,
)

data class ImportTotals(
    val folders: Int = 0,
    val messages: Int = 0,
)

data class ImportCounts(
    val imported: Int = 0,
    val skipped: Int = 0,
    val failed: Int = 0,
)

data class ImportRetry(
    val attempt: Int,
    val nextAttemptAt: String,
)

/** Shape of GET .../import/imap/status and the job-control responses. Never carries the password. */
data class ImportStatus(
    val status: ImportJobStatus = ImportJobStatus.IDLE,
    val source: ImportSource? = null,
    val startedBy: String? = null,
    val currentFolder: String? = null,
    val totals: ImportTotals = ImportTotals(),
    val folderIndex: Int = 0,
    val counts: ImportCounts = ImportCounts(),
    val failures: List<ImportFailure> = emptyList(),
    /** Failures beyond the stored cap are counted here but not listed. */
    val failureCount: Int = 0,
    val error: String? = null,
    /** Set while the job is waiting to reconnect after a dropped connection. */
    val retry: ImportRetry? = null,
    val startedAt: String? = null,
    val updatedAt: String? = null,
    val finishedAt: String? = null,
)
