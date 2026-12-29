package com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings

import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.mailbox_settings_retention_never
import agentic_inbox.sharedui.generated.resources.retention_days
import agentic_inbox.sharedui.generated.resources.retention_years
import com.sonicstarsolutions.agentic.inbox.ui.UiMessage
import kotlin.test.Test
import kotlin.test.assertEquals

class RetentionOptionsTest {

    @Test
    fun `days read as plural resources`() {
        assertEquals(UiMessage.Resource(Res.string.mailbox_settings_retention_never), retentionLabel(0))
        assertEquals(UiMessage.Plural(Res.plurals.retention_days, 1, listOf(1)), retentionLabel(1))
        assertEquals(UiMessage.Plural(Res.plurals.retention_days, 7, listOf(7)), retentionLabel(7))
        assertEquals(UiMessage.Plural(Res.plurals.retention_days, 30, listOf(30)), retentionLabel(30))
        assertEquals(UiMessage.Plural(Res.plurals.retention_years, 1, listOf(1)), retentionLabel(365))
        assertEquals(UiMessage.Plural(Res.plurals.retention_years, 2, listOf(2)), retentionLabel(730))
        assertEquals(UiMessage.Plural(Res.plurals.retention_days, 400, listOf(400)), retentionLabel(400))
    }

    @Test
    fun `the presets run shortest to longest with never last`() {
        assertEquals(listOf(7, 30, 90, 180, 365, 0), retentionChoices(current = null))
    }

    @Test
    fun `a custom value set elsewhere is offered too so it never disappears from the list`() {
        assertEquals(listOf(7, 30, 45, 90, 180, 365, 0), retentionChoices(current = 45))
        assertEquals(listOf(7, 30, 90, 180, 365, 0), retentionChoices(current = 90))
    }
}
