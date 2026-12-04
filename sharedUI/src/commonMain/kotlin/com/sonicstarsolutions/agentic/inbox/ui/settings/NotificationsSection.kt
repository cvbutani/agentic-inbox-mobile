package com.sonicstarsolutions.agentic.inbox.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationIntervals
import com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings.ChoiceRow
import com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings.SectionLabel
import com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings.SwitchRow

/** New-mail notifications for the whole app; one mailbox can differ in its own settings. */
@Composable
internal fun NotificationsSection(
    state: NotificationsUiState,
    onEnabledChanged: (Boolean) -> Unit,
    onIntervalChosen: (Int) -> Unit,
    onOpenSystemSettings: () -> Unit,
) {
    SectionLabel("Notifications")
    SwitchRow(
        label = "New mail notifications",
        supporting = "This device checks your server in the background. Each mailbox can change this in its own settings.",
        checked = state.enabled,
        onCheckedChange = onEnabledChanged,
    )
    if (state.blockedBySystem) {
        Text(
            text = "Notifications are blocked for this app.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        TextButton(onClick = onOpenSystemSettings) { Text("Open system settings") }
    }
    ChoiceRow(
        label = "Check every",
        selectedText = intervalLabel(state.defaultIntervalMinutes),
        choices = NotificationIntervals.choices.map { it to intervalLabel(it) },
        enabled = state.enabled,
        onSelected = onIntervalChosen,
    )
    state.timingNote?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
