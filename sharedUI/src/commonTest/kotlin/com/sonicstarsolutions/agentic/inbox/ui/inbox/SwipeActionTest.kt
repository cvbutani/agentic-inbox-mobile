package com.sonicstarsolutions.agentic.inbox.ui.inbox

import androidx.compose.material3.SwipeToDismissBoxValue
import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.action_archive
import agentic_inbox.sharedui.generated.resources.action_delete
import agentic_inbox.sharedui.generated.resources.action_mark_read
import agentic_inbox.sharedui.generated.resources.action_mark_unread
import agentic_inbox.sharedui.generated.resources.action_star
import agentic_inbox.sharedui.generated.resources.action_unstar
import agentic_inbox.sharedui.generated.resources.swipe_action_archive
import agentic_inbox.sharedui.generated.resources.swipe_action_delete
import agentic_inbox.sharedui.generated.resources.swipe_action_none
import agentic_inbox.sharedui.generated.resources.swipe_action_toggle_read
import agentic_inbox.sharedui.generated.resources.swipe_action_toggle_star
import com.sonicstarsolutions.agentic.inbox.domain.model.EmailSummary
import com.sonicstarsolutions.agentic.inbox.domain.model.SwipeAction
import com.sonicstarsolutions.agentic.inbox.domain.model.SwipeSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SwipeActionTest {

    private fun email(read: Boolean = false, starred: Boolean = false) = EmailSummary(
        id = "e1",
        subject = "Subject",
        sender = "a@example.dev",
        recipient = "b@example.dev",
        date = "2026-07-16T00:00:00Z",
        read = read,
        starred = starred,
        threadId = null,
        folderId = "inbox",
        snippet = null,
    )

    @Test
    fun `by default right archives and left deletes`() {
        val settings = SwipeSettings()

        assertEquals(SwipeAction.Archive, settings.actionFor(SwipeToDismissBoxValue.StartToEnd))
        assertEquals(SwipeAction.Delete, settings.actionFor(SwipeToDismissBoxValue.EndToStart))
    }

    @Test
    fun `no swipe has no action`() {
        assertNull(SwipeSettings().actionFor(SwipeToDismissBoxValue.Settled))
    }

    @Test
    fun `each direction follows its own configured action`() {
        val settings = SwipeSettings(swipeRight = SwipeAction.ToggleRead, swipeLeft = SwipeAction.ToggleStar)

        assertEquals(SwipeAction.ToggleRead, settings.actionFor(SwipeToDismissBoxValue.StartToEnd))
        assertEquals(SwipeAction.ToggleStar, settings.actionFor(SwipeToDismissBoxValue.EndToStart))
    }

    @Test
    fun `a direction set to None reports None rather than no swipe`() {
        val settings = SwipeSettings(swipeRight = SwipeAction.None)

        assertEquals(SwipeAction.None, settings.actionFor(SwipeToDismissBoxValue.StartToEnd))
    }

    @Test
    fun `archive and delete take the row out of the list`() {
        assertTrue(SwipeAction.Archive.removesRow)
        assertTrue(SwipeAction.Delete.removesRow)
    }

    @Test
    fun `in-place actions keep the row so it must spring back`() {
        assertFalse(SwipeAction.ToggleRead.removesRow)
        assertFalse(SwipeAction.ToggleStar.removesRow)
        assertFalse(SwipeAction.None.removesRow)
    }

    @Test
    fun `fixed actions are labelled by what they do`() {
        assertEquals(Res.string.action_archive, swipeActionResource(SwipeAction.Archive, unread = false, starred = false))
        assertEquals(Res.string.action_delete, swipeActionResource(SwipeAction.Delete, unread = false, starred = false))
        assertNull(swipeActionResource(SwipeAction.None, unread = false, starred = false))
    }

    @Test
    fun `the read toggle names the change it will make`() {
        assertEquals(Res.string.action_mark_read, swipeActionResource(SwipeAction.ToggleRead, unread = true, starred = false))
        assertEquals(Res.string.action_mark_unread, swipeActionResource(SwipeAction.ToggleRead, unread = false, starred = false))
    }

    @Test
    fun `the star toggle names the change it will make`() {
        assertEquals(Res.string.action_star, swipeActionResource(SwipeAction.ToggleStar, unread = false, starred = false))
        assertEquals(Res.string.action_unstar, swipeActionResource(SwipeAction.ToggleStar, unread = false, starred = true))
    }

    @Test
    fun `the setting labels are resource keys`() {
        assertEquals(Res.string.swipe_action_archive, swipeActionSettingResource(SwipeAction.Archive))
        assertEquals(Res.string.swipe_action_delete, swipeActionSettingResource(SwipeAction.Delete))
        assertEquals(Res.string.swipe_action_toggle_read, swipeActionSettingResource(SwipeAction.ToggleRead))
        assertEquals(Res.string.swipe_action_toggle_star, swipeActionSettingResource(SwipeAction.ToggleStar))
        assertEquals(Res.string.swipe_action_none, swipeActionSettingResource(SwipeAction.None))
    }
}
