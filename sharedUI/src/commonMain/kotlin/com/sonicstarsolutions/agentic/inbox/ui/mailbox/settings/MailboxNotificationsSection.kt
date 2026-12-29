package com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.mailbox_settings_default_interval
import agentic_inbox.sharedui.generated.resources.mailbox_settings_notifications_disabled_hint
import agentic_inbox.sharedui.generated.resources.mailbox_settings_notifications_saved_hint
import agentic_inbox.sharedui.generated.resources.mailbox_settings_notify_me
import agentic_inbox.sharedui.generated.resources.notifications_check_every
import agentic_inbox.sharedui.generated.resources.notifications_title
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationIntervals
import com.sonicstarsolutions.agentic.inbox.ui.asString
import com.sonicstarsolutions.agentic.inbox.ui.settings.intervalLabel
import com.sonicstarsolutions.agentic.inbox.ui.safeStringResource

@Composable
internal fun MailboxNotificationsSection(
    state: MailboxNotificationsUiState,
    onEnabledChanged: (Boolean) -> Unit,
    onIntervalChosen: (Int?) -> Unit,
) {
    SectionLabel(safeStringResource(Res.string.notifications_title))
    Text(
        text = safeStringResource(
            if (state.available) {
                Res.string.mailbox_settings_notifications_saved_hint
            } else {
                Res.string.mailbox_settings_notifications_disabled_hint
            },
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    SwitchRow(
        label = safeStringResource(Res.string.mailbox_settings_notify_me),
        checked = state.enabled,
        enabled = state.available,
        onCheckedChange = onEnabledChanged,
    )
    val default = safeStringResource(
        Res.string.mailbox_settings_default_interval,
        intervalLabel(state.defaultIntervalMinutes).asString(),
    )
    val selected = if (state.intervalMinutes != null) {
        intervalLabel(state.intervalMinutes).asString()
    } else {
        default
    }
    val choices = ArrayList<Pair<Int?, String>>()
    choices.add(null to default)
    for (minutes in NotificationIntervals.choices) {
        choices.add(minutes to intervalLabel(minutes).asString())
    }
    ChoiceRow(
        label = safeStringResource(Res.string.notifications_check_every),
        selectedText = selected,
        choices = choices,
        enabled = state.available && state.enabled,
        onSelected = onIntervalChosen,
    )
}
