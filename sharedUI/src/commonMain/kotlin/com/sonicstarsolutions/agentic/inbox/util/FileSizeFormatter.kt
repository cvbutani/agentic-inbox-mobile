package com.sonicstarsolutions.agentic.inbox.util

/** "2.8 MB", "412 KB", "96 B" — the one human-readable size format, used by thread attachment
 * chips and the composer's pending-attachment chips alike. */
fun formatFileSize(bytes: Long): String = when {
    bytes >= 10 * 1024 * 1024 -> "${bytes / (1024 * 1024)} MB"
    bytes >= 1024 * 1024 -> {
        val tenths = bytes * 10 / (1024 * 1024)
        "${tenths / 10}.${tenths % 10} MB"
    }
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

/** "1 attachment (2.8 MB)" etc., or null when there are no files. */
fun formatAttachmentSummary(count: Int, totalBytes: Long): String? = when {
    count <= 0 -> null
    count == 1 -> "1 attachment (${formatFileSize(totalBytes)})"
    else -> "$count attachments (${formatFileSize(totalBytes)})"
}
