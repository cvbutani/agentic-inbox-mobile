package com.sonicstarsolutions.agentic.inbox.data.local

import com.sonicstarsolutions.agentic.inbox.domain.model.SharePayload
import com.sonicstarsolutions.agentic.inbox.domain.model.SharedFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SharePayloadStoreTest {

    @Test
    fun `persisted share keeps text small files and errors but drops oversize file bytes`() {
        val payload = SharePayload(
            text = "See attached",
            subject = "Report",
            files = listOf(
                SharedFile("small.txt", "text/plain", ByteArray(10) { 1 }),
                SharedFile("huge.bin", "application/octet-stream", ByteArray(MAX_PERSISTED_SHARE_FILE_BYTES + 1)),
            ),
            errors = listOf("Couldn't attach \"other.pdf\""),
        )

        val raw = encodeStoredShare(payload, maxFileBytes = MAX_PERSISTED_SHARE_FILE_BYTES)
        val decoded = assertNotNull(decodeStoredShare(raw))

        assertEquals("See attached", decoded.text)
        assertEquals("Report", decoded.subject)
        assertEquals(listOf("small.txt"), decoded.files.map { it.filename })
        assertTrue(decoded.files.single().bytes.contentEquals(ByteArray(10) { 1 }))
        assertTrue("Couldn't attach \"other.pdf\"" in decoded.errors)
        assertTrue(decoded.errors.any { "huge.bin" in it }, "an omitted attachment is reported after restore")
        assertTrue(raw.length < MAX_PERSISTED_SHARE_FILE_BYTES, "the persisted payload stays small")
    }

    @Test
    fun `small files within the budget round-trip completely`() {
        val payload = SharePayload(
            files = listOf(SharedFile("a.pdf", "application/pdf", byteArrayOf(1, 2, 3))),
        )

        val decoded = assertNotNull(decodeStoredShare(encodeStoredShare(payload)))

        assertEquals(listOf("a.pdf"), decoded.files.map { it.filename })
        assertTrue(decoded.files.single().bytes.contentEquals(byteArrayOf(1, 2, 3)))
        assertTrue(decoded.errors.isEmpty())
    }

    @Test
    fun `malformed stored data decodes as null`() {
        assertEquals(null, decodeStoredShare("not json"))
        assertEquals(null, decodeStoredShare(""))
    }
}
