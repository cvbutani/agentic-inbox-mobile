package com.sonicstarsolutions.agentic.inbox.domain.model

/**
 * The text part of a share: the intent's primary extra wins, falling back to the text items
 * Android carries only in [android.content.ClipData]. Blank entries are ignored and multiple
 * items are joined on separate lines.
 */
fun sharedTextOrNull(extraText: String?, clipTexts: List<String?>): String? {
    extraText?.takeIf { it.isNotBlank() }?.let { return it }
    val parts = clipTexts.mapNotNull { it?.takeIf { value -> value.isNotBlank() } }.distinct()
    return parts.joinToString("\n").takeIf { it.isNotBlank() }
}

/** A file handed to the composer by another app, already read into memory. */
class SharedFile(
    val filename: String,
    val mimeType: String,
    val bytes: ByteArray,
)

/**
 * Content shared into the app from another app (Android `ACTION_SEND` or the iOS share URL).
 *
 * [errors] carries problems found while reading the share — an unreadable or oversize file, for
 * instance — so the composer can show them next to whatever did make it through instead of the
 * whole share failing.
 */
data class SharePayload(
    val text: String? = null,
    val subject: String? = null,
    val files: List<SharedFile> = emptyList(),
    val errors: List<String> = emptyList(),
) {
    /** True when there is nothing to put into the message (subject hints don't count). */
    val hasNoContent: Boolean
        get() = text.isNullOrBlank() && files.isEmpty()
}

/** The parts of an `agenticinbox://compose?...` URL, shared by the iOS app-side handler. */
data class ShareLinkContent(
    val text: String? = null,
    val subject: String? = null,
    /** File paths, in order; each `file=` query item contributes one. */
    val files: List<String> = emptyList(),
    /** Names of files the extension could not copy; each `failed=` query item contributes one. */
    val failures: List<String> = emptyList(),
)

/**
 * Parses the app's own compose-share URL:
 *
 * `agenticinbox://compose?body=<text>&subject=<subject>&file=<path>&file=<path>`
 *
 * `text` is accepted as an alias for `body`. Percent-encoded values are decoded as UTF-8.
 * Returns null for URLs that aren't a compose share.
 */
object ShareLink {
    private const val PREFIX = "agenticinbox://compose"

    fun parse(url: String): ShareLinkContent? {
        val trimmed = url.trim()
        if (!trimmed.startsWith(PREFIX, ignoreCase = true)) return null
        val rest = trimmed.substring(PREFIX.length)
        if (rest.isNotEmpty() && !rest.startsWith("?") && !rest.startsWith("/")) return null
        val query = rest.substringAfter('?', "")
        if (query.isEmpty()) return ShareLinkContent()

        var text: String? = null
        var subject: String? = null
        val files = mutableListOf<String>()
        val failures = mutableListOf<String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val key = percentDecode(pair.substringBefore('=')).lowercase()
            val value = percentDecode(pair.substringAfter('=', ""))
            when (key) {
                "body", "text" -> if (value.isNotBlank()) text = value
                "subject" -> if (value.isNotBlank()) subject = value
                "file" -> if (value.isNotBlank()) files += value
                "failed" -> if (value.isNotBlank()) failures += value
            }
        }
        return ShareLinkContent(text = text, subject = subject, files = files, failures = failures)
    }

    internal fun percentDecode(value: String): String {
        if ('%' !in value) return value
        val bytes = ArrayList<Byte>(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '%' && i + 2 < value.length) {
                val decoded = value.substring(i + 1, i + 3).toIntOrNull(16)
                if (decoded != null) {
                    bytes.add(decoded.toByte())
                    i += 3
                    continue
                }
            }
            c.toString().encodeToByteArray().forEach(bytes::add)
            i++
        }
        return bytes.toByteArray().decodeToString()
    }
}
