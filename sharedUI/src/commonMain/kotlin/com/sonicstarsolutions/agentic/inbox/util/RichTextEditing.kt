package com.sonicstarsolutions.agentic.inbox.util

/** The formatting controls offered above the composer's body field. */
enum class RichTextAction { BOLD, ITALIC, BULLET_LIST, QUOTE, LINK }

/** Result of applying a formatting action: the new text and where the cursor/selection goes. */
data class RichTextEditResult(
    val text: String,
    val selectionStart: Int,
    val selectionEnd: Int,
)

/**
 * Pure selection-aware edits for the markdown-style composer. Kept out of the composable so the
 * wrapping, list/quote toggling and link insertion rules are unit-testable.
 */
object RichTextEditing {

    private val BULLET_PREFIX = Regex("""^(\s*)[-*+]\s+""")
    private val QUOTE_PREFIX = Regex("""^(\s*)>\s?""")

    fun apply(
        action: RichTextAction,
        text: String,
        selectionStart: Int,
        selectionEnd: Int,
    ): RichTextEditResult {
        val start = selectionStart.coerceIn(0, text.length)
        val end = selectionEnd.coerceIn(0, text.length)
        val from = minOf(start, end)
        val to = maxOf(start, end)
        return when (action) {
            RichTextAction.BOLD -> wrap(text, from, to, "**")
            RichTextAction.ITALIC -> wrap(text, from, to, "*")
            RichTextAction.BULLET_LIST -> toggleLinePrefix(text, from, to, BULLET_PREFIX, "- ")
            RichTextAction.QUOTE -> toggleLinePrefix(text, from, to, QUOTE_PREFIX, "> ")
            RichTextAction.LINK -> insertLink(text, from, to)
        }
    }

    private fun wrap(text: String, start: Int, end: Int, marker: String): RichTextEditResult {
        val m = marker.length
        if (start == end) {
            val newText = text.substring(0, start) + marker + marker + text.substring(start)
            return RichTextEditResult(newText, start + m, start + m)
        }
        val selected = text.substring(start, end)
        if (wrappedJustOutside(text, start, end, marker)) {
            val newText = text.substring(0, start - m) + selected + text.substring(end + m)
            return RichTextEditResult(newText, start - m, end - m)
        }
        if (selected.length >= 2 * m && selected.startsWith(marker) && selected.endsWith(marker)) {
            val inner = selected.substring(m, selected.length - m)
            val newText = text.substring(0, start) + inner + text.substring(end)
            return RichTextEditResult(newText, start, start + inner.length)
        }
        val newText = text.substring(0, start) + marker + selected + marker + text.substring(end)
        return RichTextEditResult(newText, start + m, end + m)
    }

    private fun wrappedJustOutside(text: String, start: Int, end: Int, marker: String): Boolean {
        val m = marker.length
        if (start < m || end + m > text.length) return false
        if (!text.startsWith(marker, start - m) || !text.startsWith(marker, end)) return false
        if (marker == "*") {
            // A single star inside "**" is bold syntax, not an italic wrapper.
            if (start >= 2 && text[start - 2] == '*') return false
            if (end + 1 < text.length && text[end + 1] == '*') return false
        }
        return true
    }

    private fun toggleLinePrefix(
        text: String,
        start: Int,
        end: Int,
        prefixPattern: Regex,
        prefix: String,
    ): RichTextEditResult {
        val previousBreak = if (start == 0) -1 else text.lastIndexOf('\n', start - 1)
        val lineStart = previousBreak + 1
        val nextBreak = text.indexOf('\n', end)
        val lineEnd = if (nextBreak < 0) text.length else nextBreak
        val block = text.substring(lineStart, lineEnd)
        val lines = block.split('\n')
        val contentLines = lines.filter { it.isNotBlank() }
        val allPrefixed = contentLines.isNotEmpty() && contentLines.all { prefixPattern.containsMatchIn(it) }
        val newLines = lines.map { line ->
            val match = prefixPattern.find(line)
            when {
                line.isBlank() -> line
                allPrefixed && match != null -> match.groupValues[1] + line.substring(match.range.last + 1)
                allPrefixed -> line
                match != null -> line
                else -> {
                    val indent = line.takeWhile { it == ' ' || it == '\t' }
                    indent + prefix + line.substring(indent.length)
                }
            }
        }
        val newBlock = newLines.joinToString("\n")
        val newText = text.substring(0, lineStart) + newBlock + text.substring(lineEnd)
        return RichTextEditResult(newText, lineStart, lineStart + newBlock.length)
    }

    private fun insertLink(text: String, start: Int, end: Int): RichTextEditResult {
        val hasLabel = end > start
        val label = if (hasLabel) text.substring(start, end) else "text"
        val url = "https://"
        val replacement = "[$label]($url)"
        val newText = text.substring(0, start) + replacement + text.substring(end)
        val urlStart = start + 1 + label.length + 2 // "[" + label + "]("
        return if (hasLabel) {
            RichTextEditResult(newText, urlStart, urlStart + url.length)
        } else {
            RichTextEditResult(newText, start + 1, start + 1 + label.length)
        }
    }
}
