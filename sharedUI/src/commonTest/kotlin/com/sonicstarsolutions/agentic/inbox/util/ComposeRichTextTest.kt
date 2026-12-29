package com.sonicstarsolutions.agentic.inbox.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ComposeRichTextTest {

    @Test
    fun `plain text keeps the existing escaped-line-break html`() {
        val source = "Hello\nworld & friends"
        assertEquals(EmailBodyHtml.fromPlainText(source), ComposeRichText.toHtml(source))
    }

    @Test
    fun `plain text fallback is untouched when there is no markup`() {
        val source = "Hello\n\n-- \nAlex"
        assertEquals(source, ComposeRichText.toPlainText(source))
    }

    @Test
    fun `bold italic and links become html and a clean plain-text fallback`() {
        val source = "**Hi** and *there* [site](https://example.dev)"

        val html = ComposeRichText.toHtml(source)

        assertTrue(html.contains("<strong>Hi</strong>"), html)
        assertTrue(html.contains("<em>there</em>"), html)
        assertTrue(html.contains("<a href=\"https://example.dev\">site</a>"), html)
        assertEquals("Hi and there site (https://example.dev)", ComposeRichText.toPlainText(source))
    }

    @Test
    fun `underscore italics are supported without touching snake case words`() {
        assertEquals("<p><em>hi</em></p>", ComposeRichText.toHtml("_hi_"))
        val snake = "not_a_link value"
        assertEquals(EmailBodyHtml.fromPlainText(snake), ComposeRichText.toHtml(snake))
    }

    @Test
    fun `user text is escaped rather than interpreted as html`() {
        val html = ComposeRichText.toHtml("5 < 6 & **7 > 2**")

        assertTrue(html.contains("5 &lt; 6 &amp; <strong>7 &gt; 2</strong>"), html)
    }

    @Test
    fun `bullet and numbered lines become lists`() {
        val bullets = ComposeRichText.toHtml("- one\n- two")
        val numbered = ComposeRichText.toHtml("1. first\n2. second")

        assertEquals("<ul><li>one</li><li>two</li></ul>", bullets)
        assertEquals("<ol><li>first</li><li>second</li></ol>", numbered)
        assertEquals("- one\n- two", ComposeRichText.toPlainText("- one\n- two"))
    }

    @Test
    fun `quote lines become a blockquote`() {
        val html = ComposeRichText.toHtml("> quoted text")

        assertEquals("<blockquote><p>quoted text</p></blockquote>", html)
    }

    @Test
    fun `a reply body keeps the original message in a sanitized blockquote`() {
        val source = "My reply\n\n---------- Original message ----------\nFrom: Alice <alice@example.dev>\n\nHi there"

        val html = ComposeRichText.toHtml(source)

        assertTrue(html.startsWith("<p>My reply</p><blockquote>"), html)
        assertTrue(html.contains("---------- Original message ----------"), html)
        assertTrue(html.contains("From: Alice &lt;alice@example.dev&gt;"), html)
        assertTrue(html.contains("Hi there"), html)
        assertFalse(html.contains("<alice@example.dev>"), html)
    }

    @Test
    fun `unsafe link schemes are not turned into anchors`() {
        val html = ComposeRichText.toHtml("[click](javascript:alert(1))")

        assertFalse(html.contains("<a "), html)
        assertFalse(html.contains("href"), html)
        assertTrue(html.contains("click (javascript:alert(1))"), html)
    }

    @Test
    fun `looks-like-markup labels on unsafe links stay escaped`() {
        val html = ComposeRichText.toHtml("[<b>](javascript:x)")

        assertFalse(html.contains("<b>"), html)
        assertTrue(html.contains("&lt;b&gt;"), html)
        assertFalse(html.contains("<a "), html)
    }

    @Test
    fun `an html signature replaces the text signature block and keeps the separator`() {
        val source = "Hello\n\n-- \nAlex"
        val signatureHtml = "<b>Alex</b><script>alert(1)</script>"

        val html = ComposeRichText.toHtml(source, signatureHtml = signatureHtml, signatureText = "Alex")

        assertTrue(html.contains("<p>Hello</p>"), html)
        assertTrue(html.contains("<div>-- <br><b>Alex</b></div>"), html)
        assertFalse(html.contains("<script"), html)
        assertFalse(html.contains("-- \nAlex"), html)
        // The plain-text fallback still carries the standard "-- " separator and text signature.
        assertEquals("Hello\n\n-- \nAlex", ComposeRichText.toPlainText(source))
    }

    @Test
    fun `an html signature is not injected once the user removed the signature text`() {
        val html = ComposeRichText.toHtml("Hello\nworld", signatureHtml = "<b>Alex</b>", signatureText = "Alex")

        assertEquals(EmailBodyHtml.fromPlainText("Hello\nworld"), html)
        assertFalse(html.contains("Alex"), html)
    }

    @Test
    fun `an html signature is only replaced at the end of the body`() {
        val html = ComposeRichText.toHtml(
            "Hello\n\n-- \nAlex\nMore text",
            signatureHtml = "<b>Alex</b>",
            signatureText = "Alex",
        )

        assertFalse(html.contains("<b>Alex</b>"), html)
        assertTrue(html.contains("More text"), html)
    }

    @Test
    fun `an html signature in a reply is replaced before the quoted original`() {
        val source = "-- \nAlex\n\n---------- Original message ----------\nFrom: Bob <bob@example.dev>\n\nHi"
        val html = ComposeRichText.toHtml(source, signatureHtml = "<b>Alex</b>", signatureText = "Alex")

        assertTrue(html.startsWith("<div>-- <br><b>Alex</b></div><blockquote>"), html)
        assertTrue(html.contains("From: Bob &lt;bob@example.dev&gt;"), html)
    }

    @Test
    fun `a matching marker inside the quoted original is left alone`() {
        val source = "My reply\n\n---------- Original message ----------\nFrom: Alex <alex@example.dev>\n\nOld body\n\n-- \nAlex"
        val html = ComposeRichText.toHtml(source, signatureHtml = "<b>Alex</b>", signatureText = "Alex")

        assertFalse(html.contains("<b>Alex</b>"), html)
        assertTrue(html.contains("Old body"), html)
    }

    @Test
    fun `outbound sanitizer strips scripts handlers and unsafe urls while keeping formatting`() {
        val dirty = """
            <b>Hi</b><script>alert(1)</script>
            <a href="javascript:alert(2)" onclick="evil()">bad</a>
            <a href="https://example.dev" style="color: red">good</a>
            <img src="data:image/png;base64,AA" onerror="evil()">
            <img src="data:image/svg+xml;base64,PHN2Zz48c2NyaXB0PjE8L3NjcmlwdD48L3N2Zz4=">
            <iframe src="https://evil.dev"></iframe>
            <span style="background: url(javascript:alert(3))">styled</span>
        """.trimIndent()

        val clean = OutboundHtmlSanitizer.sanitize(dirty)

        assertTrue(clean.contains("<b>Hi</b>"), clean)
        assertFalse(clean.contains("<script"), clean)
        assertFalse(clean.contains("alert(1)"), clean)
        assertFalse(clean.contains("onclick"), clean)
        assertFalse(clean.contains("javascript:"), clean)
        assertFalse(clean.contains("onerror"), clean)
        assertFalse(clean.contains("<iframe"), clean)
        assertTrue(clean.contains("<a href=\"https://example.dev\" style=\"color: red\">good</a>"), clean)
        assertTrue(clean.contains("<img src=\"data:image/png;base64,AA\">"), clean)
        assertFalse(clean.contains("svg+xml"), clean)
    }
}
