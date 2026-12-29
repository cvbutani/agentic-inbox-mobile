package com.sonicstarsolutions.agentic.inbox.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ShareTextTest {

    @Test
    fun `the primary extra text wins over clip items`() {
        assertEquals("extra", sharedTextOrNull("extra", listOf("clip")))
    }

    @Test
    fun `clip data text is used when the extra is absent or blank`() {
        assertEquals("clip", sharedTextOrNull(null, listOf("clip")))
        assertEquals("clip", sharedTextOrNull("   ", listOf("clip")))
    }

    @Test
    fun `multiple clip text items are combined and blanks skipped`() {
        assertEquals("one\ntwo", sharedTextOrNull(null, listOf("one", "  ", "two")))
    }

    @Test
    fun `no text at all stays null`() {
        assertNull(sharedTextOrNull(null, emptyList()))
        assertNull(sharedTextOrNull("  ", listOf("", null)))
    }
}
