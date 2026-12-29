package com.sonicstarsolutions.agentic.inbox.ui.components

import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.unread_capped
import agentic_inbox.sharedui.generated.resources.unread_count
import com.sonicstarsolutions.agentic.inbox.ui.UiMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DayHeaderTest {

    @Test
    fun `no unread mail shows no count`() {
        assertNull(unreadLabel(0))
        assertNull(unreadLabel(-1))
    }

    @Test
    fun `a count shows as a plural resource`() {
        assertEquals(UiMessage.Plural(Res.plurals.unread_count, 1, listOf(1)), unreadLabel(1))
        assertEquals(UiMessage.Plural(Res.plurals.unread_count, 3, listOf(3)), unreadLabel(3))
        assertEquals(UiMessage.Plural(Res.plurals.unread_count, 99, listOf(99)), unreadLabel(99))
    }

    @Test
    fun `a count above 99 is capped`() {
        assertEquals(UiMessage.Resource(Res.string.unread_capped), unreadLabel(100))
        assertEquals(UiMessage.Resource(Res.string.unread_capped), unreadLabel(4200))
    }

    @Test
    fun `postmark month is three uppercase letters`() {
        assertEquals("JAN", postmarkMonth(kotlinx.datetime.LocalDate(2026, 1, 5)))
        assertEquals("DEC", postmarkMonth(kotlinx.datetime.LocalDate(2026, 12, 31)))
    }
}
