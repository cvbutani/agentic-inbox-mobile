package com.sonicstarsolutions.agentic.inbox.ui.mailimport

import com.sonicstarsolutions.agentic.inbox.domain.model.ImportCounts
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportJobStatus
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportStatus
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportTotals
import com.sonicstarsolutions.agentic.inbox.domain.model.ProbeFolder
import com.sonicstarsolutions.agentic.inbox.domain.model.SystemFolders
import kotlin.time.Instant

/** Pure helpers for the Import screen, mirroring app/lib/import-ui.ts on the backend. */

data class ImportTargetOption(val value: String, val label: String)

/** Targets accepted by the backend, excluding "draft" (drafts import as archived mail). */
val ImportTargetOptions: List<ImportTargetOption> = listOf(
    ImportTargetOption(SystemFolders.INBOX, "Inbox"),
    ImportTargetOption(SystemFolders.SENT, "Sent"),
    ImportTargetOption(SystemFolders.ARCHIVE, "Archive"),
    ImportTargetOption(SystemFolders.TRASH, "Trash"),
    ImportTargetOption(SystemFolders.SPAM, "Spam"),
)

const val TARGET_CHOICE_NEW = "new"
const val TARGET_CHOICE_SKIP = "skip"

/** The chooser value for a target: a system id, "new" (create a folder of the same name) or "skip". */
fun targetToChoice(target: String?): String = when {
    target == null -> TARGET_CHOICE_SKIP
    target.startsWith("new:") -> TARGET_CHOICE_NEW
    else -> target
}

/** Turn a chooser value back into a backend FolderTarget for this folder. */
fun choiceToTarget(choice: String, folder: ProbeFolder): String? = when (choice) {
    TARGET_CHOICE_SKIP -> null
    TARGET_CHOICE_NEW -> {
        // Keep the name the server suggested when it already was a custom folder.
        val suggested = folder.suggested
        if (suggested != null && suggested.startsWith("new:")) {
            suggested
        } else {
            val name = folder.name.replace("/", " / ").trim().take(80).ifEmpty { "Imported" }
            "new:$name"
        }
    }
    else -> choice
}

/** The label shown for a folder's current choice in the dropdown. */
fun targetChoiceLabel(choice: String, target: String?): String = when (choice) {
    TARGET_CHOICE_SKIP -> "Don't import"
    TARGET_CHOICE_NEW -> {
        val suffix = target?.takeIf { it.startsWith("new:") }?.removePrefix("new:")
        if (suffix.isNullOrBlank()) "New folder" else "New folder: $suffix"
    }
    else -> ImportTargetOptions.firstOrNull { it.value == choice }?.label ?: choice
}

/** What the user chose for every folder, starting from the server's suggestions. */
fun buildFolderMap(
    folders: List<ProbeFolder>,
    overrides: Map<String, String?>,
): Map<String, String?> {
    val map = LinkedHashMap<String, String?>(folders.size)
    for (folder in folders) {
        map[folder.path] = if (folder.path in overrides) overrides[folder.path] else folder.suggested
    }
    return map
}

/** How many folders and messages will actually be imported with [map]. */
fun countToImport(folders: List<ProbeFolder>, map: Map<String, String?>): ImportTotals {
    var folderCount = 0
    var messageCount = 0
    for (folder in folders) {
        val target = map[folder.path]
        if (target == null) continue
        folderCount++
        messageCount += folder.messages
    }
    return ImportTotals(folders = folderCount, messages = messageCount)
}

fun processed(status: ImportStatus): Int =
    status.counts.imported + status.counts.skipped + status.counts.failed

/** 0-100, or null when the total is not known. */
fun percentDone(status: ImportStatus): Int? {
    if (status.status == ImportJobStatus.DONE) return 100
    val total = status.totals.messages
    if (total <= 0) return null
    return minOf(99, (processed(status).toLong() * 100 / total).toInt())
}

fun formatDuration(durationMs: Long): String {
    val minutes = ((durationMs + 30_000) / 60_000).toInt()
    if (minutes < 1) return "under a minute"
    if (minutes < 60) return "$minutes min"
    val hours = minutes / 60
    val mins = minutes % 60
    return if (mins > 0) "$hours h $mins min" else "$hours h"
}

/** Time left, or null until there is enough progress to guess. */
fun estimateRemaining(status: ImportStatus, nowMillis: Long): Long? {
    if (status.status != ImportJobStatus.RUNNING) return null
    if (status.totals.messages <= 0) return null
    val startedAt = status.startedAt ?: return null
    val startMillis = try {
        Instant.parse(startedAt).toEpochMilliseconds()
    } catch (e: Exception) {
        return null
    }
    val done = processed(status)
    val elapsed = nowMillis - startMillis
    if (done < 20 || elapsed < 15_000) return null
    val left = (status.totals.messages - done).coerceAtLeast(0)
    return (left.toDouble() / done * elapsed).toLong()
}

/** Plain-language message for a failed test, start or control call. Never includes the password. */
fun connectionErrorMessage(code: String?, message: String?, providerId: String): String {
    val text = message?.takeIf { it.isNotBlank() }
    return when (code) {
        "auth" -> {
            val needsAppPassword = providerId in setOf("gmail", "icloud", "yahoo")
            if (needsAppPassword) {
                "Sign-in failed. This provider needs an app password, not your normal password. Check the username too."
            } else {
                "Sign-in failed. Check the username and password, and that IMAP access is turned on for the account."
            }
        }
        "connect" -> {
            val base = text ?: "Could not connect."
            if (base.contains("Check the server", ignoreCase = true)) base else "$base Check the server name and port."
        }
        "host" -> text ?: "That server address isn't allowed."
        "folderMap" -> text ?: "Choose a valid destination for every folder."
        "running" -> text ?: "An import is already running for this mailbox."
        "retry" -> text ?: "The failed messages couldn't be retried."
        else -> text ?: "Something went wrong."
    }
}

/** Comma-grouped counts, e.g. 1,234 messages. */
fun formatCount(value: Int): String {
    val digits = value.toString()
    if (digits.length <= 3) return digits
    val builder = StringBuilder()
    for ((index, ch) in digits.withIndex()) {
        if (index > 0 && (digits.length - index) % 3 == 0) builder.append(',')
        builder.append(ch)
    }
    return builder.toString()
}
