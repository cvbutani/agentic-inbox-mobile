package com.sonicstarsolutions.agentic.inbox.ui.inbox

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
import androidx.compose.runtime.Composable
import com.sonicstarsolutions.agentic.inbox.domain.model.EmailSummary
import com.sonicstarsolutions.agentic.inbox.domain.model.SwipeAction
import org.jetbrains.compose.resources.StringResource
import com.sonicstarsolutions.agentic.inbox.ui.safeStringResource

/** The setting name in the swipe-actions picker. */
internal fun swipeActionSettingResource(action: SwipeAction): StringResource = when (action) {
    SwipeAction.Archive -> Res.string.swipe_action_archive
    SwipeAction.Delete -> Res.string.swipe_action_delete
    SwipeAction.ToggleRead -> Res.string.swipe_action_toggle_read
    SwipeAction.ToggleStar -> Res.string.swipe_action_toggle_star
    SwipeAction.None -> Res.string.swipe_action_none
}

/** The word shown behind a row while it is dragged; null for "Nothing". */
internal fun swipeActionResource(action: SwipeAction, unread: Boolean, starred: Boolean): StringResource? = when (action) {
    SwipeAction.Archive -> Res.string.action_archive
    SwipeAction.Delete -> Res.string.action_delete
    SwipeAction.ToggleRead -> if (unread) Res.string.action_mark_read else Res.string.action_mark_unread
    SwipeAction.ToggleStar -> if (starred) Res.string.action_unstar else Res.string.action_star
    SwipeAction.None -> null
}

@Composable
internal fun swipeActionSettingLabel(action: SwipeAction): String = safeStringResource(swipeActionSettingResource(action))

@Composable
internal fun swipeActionLabel(action: SwipeAction, email: EmailSummary): String {
    val resource = swipeActionResource(action, unread = email.isUnread(), starred = email.starred)
    return if (resource != null) safeStringResource(resource) else ""
}
