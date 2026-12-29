package com.sonicstarsolutions.agentic.inbox.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class UiMessageFormatTest {

    @Test
    fun `user content containing percent signs is inserted verbatim`() {
        assertEquals(
            "Archived \"50% off %s\"",
            formatStringTemplate("Archived \"%1\$s\"", listOf("50% off %s")),
        )
    }

    @Test
    fun `numbered placeholders are substituted by position`() {
        assertEquals(
            "3 mailboxes on example.dev",
            formatStringTemplate("%1\$d mailboxes on %2\$s", listOf(3, "example.dev")),
        )
    }

    @Test
    fun `a template without placeholders stays unchanged`() {
        assertEquals("Hello", formatStringTemplate("Hello", listOf("unused")))
    }

    @Test
    fun `plural templates substitute user content verbatim too`() {
        assertEquals(
            "1 mailbox on 50%off.example.dev",
            formatStringTemplate("%1\$d mailbox on %2\$s", listOf(1, "50%off.example.dev")),
        )
    }
}
