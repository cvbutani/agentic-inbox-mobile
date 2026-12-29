package com.sonicstarsolutions.agentic.inbox.util

/**
 * Allowlist sanitizer for HTML the app is about to send (rich compose bodies and stored HTML
 * signatures). Everything the composer generates is safe by construction; stored signatures come
 * from mailbox settings (potentially written by another client), so scripts, event handlers and
 * unsafe URLs are stripped before they can reach an outgoing message.
 */
object OutboundHtmlSanitizer {

    private val DANGEROUS_BLOCKS = Regex(
        """(?is)<(script|style|iframe|object|embed|form|meta|link|base|svg|math)\b[^>]*>.*?</\1\s*>""",
    )
    private val DANGEROUS_VOID = Regex(
        """(?is)<(script|style|iframe|object|embed|form|meta|link|base|svg|math)\b[^>]*/?>""",
    )
    private val COMMENT = Regex("""(?s)<!--.*?-->""")
    private val TAG = Regex("""(?is)</?([a-zA-Z][a-zA-Z0-9]*)((?:\s+[^<>]*?)?)\s*/?>""")
    private val ATTR = Regex("""(?is)([a-zA-Z_:][-a-zA-Z0-9_:.]*)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))""")

    private val ALLOWED_TAGS = setOf(
        "a", "b", "strong", "i", "em", "u", "s", "strike", "br", "p", "div", "span",
        "ul", "ol", "li", "blockquote", "h1", "h2", "h3", "h4", "h5", "h6", "img",
        "hr", "table", "thead", "tbody", "tfoot", "tr", "td", "th",
    )

    private val ATTRS_BY_TAG = mapOf(
        "a" to setOf("href", "title", "style"),
        "img" to setOf("src", "alt", "title", "width", "height", "style"),
        "td" to setOf("colspan", "rowspan", "style"),
        "th" to setOf("colspan", "rowspan", "style"),
    )
    private val COMMON_ATTRS = setOf("style", "title")

    private val UNSAFE_STYLE = listOf(
        "expression", "javascript:", "vbscript:", "url(", "behavior", "-moz-binding", "@import",
    )

    fun sanitize(html: String): String {
        var out = COMMENT.replace(html, "")
        out = DANGEROUS_BLOCKS.replace(out, "")
        out = DANGEROUS_VOID.replace(out, "")
        out = TAG.replace(out) { match ->
            val name = match.groupValues[1].lowercase()
            if (name !in ALLOWED_TAGS) return@replace ""
            if (match.value.startsWith("</")) return@replace "</$name>"
            val attrs = sanitizeAttributes(name, match.groupValues[2])
            "<$name$attrs>"
        }
        return out
    }

    private fun sanitizeAttributes(tag: String, raw: String): String {
        if (raw.isBlank()) return ""
        val allowed = COMMON_ATTRS + ATTRS_BY_TAG[tag].orEmpty()
        val out = StringBuilder()
        for (match in ATTR.findAll(raw)) {
            val name = match.groupValues[1].lowercase()
            if (name !in allowed) continue
            val value = match.groupValues[2].ifEmpty {
                match.groupValues[3].ifEmpty { match.groupValues[4] }
            }
            val safeValue = when (name) {
                "href" -> safeUrl(value, allowMailto = true, allowCid = false, allowDataImage = false) ?: continue
                "src" -> safeUrl(value, allowMailto = false, allowCid = true, allowDataImage = true) ?: continue
                "style" -> safeStyle(value) ?: continue
                else -> value
            }
            val escaped = safeValue
                .replace("\"", "&quot;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
            out.append(' ').append(name).append("=\"").append(escaped).append('"')
        }
        return out.toString()
    }

    private fun safeStyle(value: String): String? {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase()
        if (UNSAFE_STYLE.any { lower.contains(it) }) return null
        return trimmed
    }

    private fun safeUrl(
        value: String,
        allowMailto: Boolean,
        allowCid: Boolean,
        allowDataImage: Boolean,
    ): String? {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) return null
        // Control characters can hide a scheme from a naive check.
        if (trimmed.any { it.code < 0x20 && it != '\t' }) return null
        val lower = trimmed.lowercase()
        return when {
            lower.startsWith("http://") || lower.startsWith("https://") -> trimmed
            allowMailto && lower.startsWith("mailto:") -> trimmed
            allowCid && lower.startsWith("cid:") -> trimmed
            allowDataImage && lower.startsWith("data:image/png;") -> trimmed
            allowDataImage && lower.startsWith("data:image/jpeg;") -> trimmed
            allowDataImage && lower.startsWith("data:image/gif;") -> trimmed
            allowDataImage && lower.startsWith("data:image/webp;") -> trimmed
            else -> null
        }
    }
}
