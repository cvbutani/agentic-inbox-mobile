package com.sonicstarsolutions.agentic.inbox.util

/**
 * Bodies are stored and shown as HTML, but the composer (and plenty of senders) produce plain
 * text, whose line breaks HTML would collapse into spaces.
 */
object EmailBodyHtml {

    /** Plain text as HTML, escaped and with its line breaks kept. Never empty, so the server
     * accepts a message with nothing written in it. */
    fun fromPlainText(text: String): String {
        val escaped = text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\r\n", "\n")
            .replace("\n", "<br>")
        return "<div style=\"white-space:pre-wrap\">$escaped</div>"
    }

    /** A stored body as the message view should render it. */
    fun forDisplay(body: String): String =
        if (body.isBlank() || HtmlTextExtractor.containsHtml(body)) body else fromPlainText(body)
}
