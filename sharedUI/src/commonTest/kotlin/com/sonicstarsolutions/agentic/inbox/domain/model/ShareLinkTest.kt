package com.sonicstarsolutions.agentic.inbox.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ShareLinkTest {

    @Test
    fun `parses text, subject and repeated file paths`() {
        val parsed = ShareLink.parse(
            "agenticinbox://compose?body=Hello%20there&subject=Report&file=%2Ftmp%2Fa.pdf&file=%2Ftmp%2Fb.txt",
        )

        val link = assertNotNull(parsed)
        assertEquals("Hello there", link.text)
        assertEquals("Report", link.subject)
        assertEquals(listOf("/tmp/a.pdf", "/tmp/b.txt"), link.files)
    }

    @Test
    fun `accepts text as an alias for body and decodes UTF-8`() {
        val parsed = assertNotNull(
            ShareLink.parse("agenticinbox://compose/?text=Hi%20%E2%9C%93%0Athere"),
        )

        assertEquals("Hi \u2713\nthere", parsed.text)
    }

    @Test
    fun `plus signs stay literal rather than becoming spaces`() {
        val parsed = assertNotNull(ShareLink.parse("agenticinbox://compose?body=a+b"))

        assertEquals("a+b", parsed.text)
    }

    @Test
    fun `an empty compose URL parses with no content`() {
        val parsed = assertNotNull(ShareLink.parse("agenticinbox://compose"))

        assertNull(parsed.text)
        assertNull(parsed.subject)
        assertEquals(emptyList(), parsed.files)
    }

    @Test
    fun `unrelated or lookalike URLs are rejected`() {
        assertNull(ShareLink.parse("https://example.dev/compose?body=hi"))
        assertNull(ShareLink.parse("agenticinbox://composer?body=hi"))
        assertNull(ShareLink.parse("agenticinbox://other?body=hi"))
        assertNull(ShareLink.parse(""))
    }

    @Test
    fun `parses failed file names reported by the share extension`() {
        val link = assertNotNull(
            ShareLink.parse("agenticinbox://compose?body=Hi&failed=one.pdf&failed=two%20words.txt"),
        )

        assertEquals(listOf("one.pdf", "two words.txt"), link.failures)
    }

    @Test
    fun `malformed percent escapes are left as written`() {
        val parsed = assertNotNull(ShareLink.parse("agenticinbox://compose?body=100%ZZ"))

        assertEquals("100%ZZ", parsed.text)
    }
}
