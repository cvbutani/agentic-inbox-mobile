package com.sonicstarsolutions.agentic.inbox.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FileSizeFormatterTest {

    @Test
    fun `attachment summary is null when there are no files`() {
        assertNull(formatAttachmentSummary(0, 0))
    }

    @Test
    fun `attachment summary is hidden when either metadata field is unknown`() {
        assertNull(formatAttachmentSummary(null, 1024))
        assertNull(formatAttachmentSummary(1, null))
        assertNull(formatAttachmentSummary(null, null))
    }

    @Test
    fun `attachment summary uses the singular for one file`() {
        assertEquals("1 attachment (2.0 MB)", formatAttachmentSummary(1, 2 * 1024 * 1024))
    }

    @Test
    fun `attachment summary lists the count and total size`() {
        assertEquals("3 attachments (2 KB)", formatAttachmentSummary(3, 2048))
    }
}
