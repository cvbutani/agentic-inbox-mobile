package com.sonicstarsolutions.agentic.inbox.util

/**
 * Turns the composer's lightweight markdown into the HTML body sent with a message, and a clean
 * plain-text fallback alongside it.
 *
 * Supported formatting:
 * - `**bold**`
 * - `*italic*` and `_italic_`
 * - `[label](https://...)` links
 * - lines starting with `- ` / `* ` / `1. ` lists
 * - lines starting with `> ` quotes
 * - the quote header `---------- Original message ----------` and everything after it is wrapped
 *   in a `<blockquote>`
 *
 * A mailbox's stored HTML signature is inserted in place of the plain `-- \n<text>` block when it
 * matches the configured signature text, keeping the `-- ` separator visible in both parts.
 */
object ComposeRichText {

    internal const val QUOTE_HEADER = "---------- Original message ----------"
    internal const val SIGNATURE_MARKER_PREFIX = "-- \n"

    private val BULLET_LINE = Regex("""^\s*[-*+]\s+(.*)$""")
    private val NUMBERED_LINE = Regex("""^\s*\d+[.)]\s+(.*)$""")
    private val QUOTE_LINE = Regex("""^\s*>\s?(.*)$""")
    private val ITALIC_STAR = Regex("""\*[^*\s][^*\n]*\*""")
    private val ITALIC_UNDERSCORE = Regex("""(^|[^A-Za-z0-9_])_[^_\s][^_\n]*_($|[^A-Za-z0-9_])""")
    private val LINK = Regex("""\[[^\]]+\]\([^)]+\)""")

    private sealed interface Inline {
        data class Text(val value: String) : Inline
        data class Bold(val children: List<Inline>) : Inline
        data class Italic(val children: List<Inline>) : Inline
        data class Link(val url: String, val children: List<Inline>) : Inline
    }

    /**
     * The HTML body for [source], including [signatureHtml] when the body still holds the
     * configured [signatureText] block. Plain bodies with no markup keep the exact previous
     * escaped-line-break HTML, so untouched plain compose is unchanged.
     */
    fun toHtml(
        source: String,
        signatureHtml: String? = null,
        signatureText: String? = null,
    ): String {
        val normalized = source.replace("\r\n", "\n").replace('\r', '\n')
        val safeSignature = signatureHtml
            ?.takeIf { it.isNotBlank() }
            ?.let { OutboundHtmlSanitizer.sanitize(EmailHtmlSanitizer.sanitize(it, allowRemoteImages = true)) }
        val sigText = signatureText?.takeIf { it.isNotBlank() }
        val hasMarkup = containsMarkup(normalized)
        val hasQuote = normalized.lineSequence().any { it.trim() == QUOTE_HEADER }
        if (safeSignature == null && !hasMarkup && !hasQuote) {
            return EmailBodyHtml.fromPlainText(source)
        }

        val marker = if (safeSignature != null && sigText != null) SIGNATURE_MARKER_PREFIX + sigText else null
        val index = marker?.let { findAnchoredSignature(normalized, it) } ?: -1
        // A configured signature that isn't actually present in this body (edited/removed) leaves
        // ordinary plain text on the original plain HTML path, not the block renderer.
        if (index < 0 && !hasMarkup && !hasQuote) {
            return EmailBodyHtml.fromPlainText(source)
        }
        val body = if (index >= 0 && marker != null && safeSignature != null) {
            val before = renderBlocks(normalized.substring(0, index).trimEnd('\n'))
            val after = renderBlocks(normalized.substring(index + marker.length).trimStart('\n'))
            val signatureBlock = "<div>-- <br>$safeSignature</div>"
            listOf(before, signatureBlock, after).filter { it.isNotEmpty() }.joinToString("")
        } else {
            renderBlocks(normalized)
        }

        return OutboundHtmlSanitizer.sanitize(body).ifEmpty { EmailBodyHtml.fromPlainText("") }
    }

    /**
     * The plain-text part for [source]: inline markup markers are removed, links keep their URL
     * in parentheses, and line structure (including lists, quotes and the `-- ` signature marker)
     * is preserved. Text without markup is returned unchanged.
     */
    fun toPlainText(source: String): String {
        if (!containsMarkup(source)) return source
        val normalized = source.replace("\r\n", "\n").replace('\r', '\n')
        return normalized.lines().joinToString("\n") { line ->
            renderPlainInline(parseInline(line))
        }
    }

    private fun containsMarkup(text: String): Boolean {
        if (text.contains("**")) return true
        if (ITALIC_STAR.containsMatchIn(text)) return true
        if (ITALIC_UNDERSCORE.containsMatchIn(text)) return true
        if (LINK.containsMatchIn(text)) return true
        return text.lineSequence().any {
            BULLET_LINE.matches(it) || NUMBERED_LINE.matches(it) || QUOTE_LINE.matches(it)
        }
    }

    /**
     * The configured signature block is either at the end of the composer (new messages) or,
     * for replies/forwards, right before the quoted original message. A `-- \n<text>` sequence
     * in the middle of the user's own prose is not a signature and stays untouched.
     */
    private fun findAnchoredSignature(source: String, marker: String): Int {
        var from = 0
        while (true) {
            val index = source.indexOf(marker, from)
            if (index < 0) return -1
            if (isAnchoredSignature(source, index, marker)) return index
            from = index + 1
        }
    }

    private fun isAnchoredSignature(source: String, index: Int, marker: String): Boolean {
        if (index > 0 && source[index - 1] != '\n') return false
        val remainder = source.substring(index + marker.length).trimStart('\n', '\r', ' ', '\t')
        if (remainder == QUOTE_HEADER || remainder.startsWith("$QUOTE_HEADER\n") || remainder.startsWith("$QUOTE_HEADER\r")) {
            return true
        }
        if (remainder.isNotEmpty()) return false
        // At the end of the body only counts as the composer's signature when it isn't the
        // signature of a quoted original message.
        val quoteIndex = source.indexOf(QUOTE_HEADER)
        return quoteIndex < 0 || index < quoteIndex
    }

    private fun renderBlocks(text: String): String {
        if (text.isBlank()) return ""
        val lines = text.split('\n')
        val quoteIndex = lines.indexOfFirst { it.trim() == QUOTE_HEADER }
        if (quoteIndex >= 0) {
            val before = renderRegularBlocks(lines.subList(0, quoteIndex))
            val quoted = renderRegularBlocks(lines.subList(quoteIndex, lines.size))
            return before + "<blockquote>$quoted</blockquote>"
        }
        return renderRegularBlocks(lines)
    }

    private fun renderRegularBlocks(lines: List<String>): String {
        val out = StringBuilder()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.isBlank()) {
                i++
                continue
            }
            if (BULLET_LINE.matches(line)) {
                val items = mutableListOf<String>()
                while (i < lines.size) {
                    val match = BULLET_LINE.matchEntire(lines[i]) ?: break
                    items += match.groupValues[1]
                    i++
                }
                out.append("<ul>")
                items.forEach { item ->
                    out.append("<li>").append(renderHtmlInline(parseInline(item))).append("</li>")
                }
                out.append("</ul>")
                continue
            }
            if (NUMBERED_LINE.matches(line)) {
                val items = mutableListOf<String>()
                while (i < lines.size) {
                    val match = NUMBERED_LINE.matchEntire(lines[i]) ?: break
                    items += match.groupValues[1]
                    i++
                }
                out.append("<ol>")
                items.forEach { item ->
                    out.append("<li>").append(renderHtmlInline(parseInline(item))).append("</li>")
                }
                out.append("</ol>")
                continue
            }
            if (QUOTE_LINE.matches(line)) {
                val quotedLines = mutableListOf<String>()
                while (i < lines.size) {
                    val match = QUOTE_LINE.matchEntire(lines[i]) ?: break
                    quotedLines += match.groupValues[1]
                    i++
                }
                out.append("<blockquote>")
                out.append(renderRegularBlocks(quotedLines))
                out.append("</blockquote>")
                continue
            }

            val paragraph = mutableListOf<String>()
            while (i < lines.size) {
                val current = lines[i]
                if (
                    current.isBlank() ||
                    BULLET_LINE.matches(current) ||
                    NUMBERED_LINE.matches(current) ||
                    QUOTE_LINE.matches(current)
                ) {
                    break
                }
                paragraph += current
                i++
            }
            out.append("<p>")
            paragraph.forEachIndexed { index, text ->
                if (index > 0) out.append("<br>")
                out.append(renderHtmlInline(parseInline(text)))
            }
            out.append("</p>")
        }
        return out.toString()
    }

    private fun parseInline(text: String): List<Inline> {
        val nodes = mutableListOf<Inline>()
        val plain = StringBuilder()
        fun flush() {
            if (plain.isNotEmpty()) {
                nodes += Inline.Text(plain.toString())
                plain.clear()
            }
        }

        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '[') {
                val closeLabel = text.indexOf(']', i + 1)
                if (
                    closeLabel > i + 1 &&
                    closeLabel + 1 < text.length &&
                    text[closeLabel + 1] == '('
                ) {
                    val closeUrl = text.indexOf(')', closeLabel + 2)
                    if (closeUrl > closeLabel + 2) {
                        val label = text.substring(i + 1, closeLabel)
                        val url = text.substring(closeLabel + 2, closeUrl).trim()
                        if (url.isNotEmpty()) {
                            flush()
                            nodes += Inline.Link(url, parseInline(label))
                            i = closeUrl + 1
                            continue
                        }
                    }
                }
            }
            if (c == '*' && i + 1 < text.length) {
                if (text.startsWith("**", i)) {
                    val close = text.indexOf("**", i + 2)
                    if (close > i + 2) {
                        flush()
                        nodes += Inline.Bold(parseInline(text.substring(i + 2, close)))
                        i = close + 2
                        continue
                    }
                } else if (!text[i + 1].isWhitespace()) {
                    val close = findSingleStarClose(text, i + 1)
                    if (close > i + 1) {
                        flush()
                        nodes += Inline.Italic(parseInline(text.substring(i + 1, close)))
                        i = close + 1
                        continue
                    }
                }
            }
            if (
                c == '_' &&
                (i == 0 || !text[i - 1].isLetterOrDigit()) &&
                i + 1 < text.length &&
                !text[i + 1].isWhitespace()
            ) {
                val close = text.indexOf('_', i + 1)
                if (
                    close > i + 1 &&
                    (close + 1 == text.length || !text[close + 1].isLetterOrDigit()) &&
                    !text[close - 1].isWhitespace()
                ) {
                    flush()
                    nodes += Inline.Italic(parseInline(text.substring(i + 1, close)))
                    i = close + 1
                    continue
                }
            }
            plain.append(c)
            i++
        }
        flush()
        return nodes
    }

    private fun findSingleStarClose(text: String, from: Int): Int {
        var i = from
        while (i < text.length) {
            if (text[i] == '*') {
                val doubledBefore = i > 0 && text[i - 1] == '*'
                val doubledAfter = i + 1 < text.length && text[i + 1] == '*'
                if (!doubledBefore && !doubledAfter && i > from && !text[i - 1].isWhitespace()) return i
            }
            i++
        }
        return -1
    }

    private fun renderHtmlInline(nodes: List<Inline>): String = buildString {
        nodes.forEach { node ->
            when (node) {
                is Inline.Text -> append(escapeHtml(node.value))
                is Inline.Bold -> append("<strong>").append(renderHtmlInline(node.children)).append("</strong>")
                is Inline.Italic -> append("<em>").append(renderHtmlInline(node.children)).append("</em>")
                is Inline.Link -> {
                    if (isSafeLinkUrl(node.url)) {
                        append("<a href=\"")
                            .append(escapeAttribute(node.url))
                            .append("\">")
                            .append(renderHtmlInline(node.children))
                            .append("</a>")
                    } else {
                        append(renderPlainInline(node.children))
                        append(" (").append(escapeHtml(node.url)).append(")")
                    }
                }
            }
        }
    }

    private fun renderPlainInline(nodes: List<Inline>): String = buildString {
        nodes.forEach { node ->
            when (node) {
                is Inline.Text -> append(node.value)
                is Inline.Bold -> append(renderPlainInline(node.children))
                is Inline.Italic -> append(renderPlainInline(node.children))
                is Inline.Link -> {
                    val label = renderPlainInline(node.children).trim()
                    when {
                        label.isEmpty() || label == node.url -> append(node.url)
                        else -> append(label).append(" (").append(node.url).append(")")
                    }
                }
            }
        }
    }

    private fun isSafeLinkUrl(url: String): Boolean {
        val lower = url.trim().lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("mailto:")
    }

    private fun escapeHtml(value: String): String = buildString(value.length) {
        value.forEach { c ->
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                else -> append(c)
            }
        }
    }

    private fun escapeAttribute(value: String): String =
        escapeHtml(value.trim()).replace("'", "&#39;")
}
