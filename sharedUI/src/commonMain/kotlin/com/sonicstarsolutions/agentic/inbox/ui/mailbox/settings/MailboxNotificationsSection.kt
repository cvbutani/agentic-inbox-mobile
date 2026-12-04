package com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationIntervals
import com.sonicstarsolutions.agentic.inbox.ui.settings.intervalLabel

@Composable
internal fun MailboxNotificationsSection(
    state: MailboxNotificationsUiState,
    onEnabledChanged: (Boolean) -> Unit,
    onIntervalChosen: (Int?) -> Unit,
) {
    SectionLabel("Notifications")
    Text(
        text = if (state.available) {
            "Saved on this device only. Changes apply at once."
        } else {
            "Turn on notifications in the app's Settings to use this."
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    SwitchRow(
        label = "Notify me about new mail",
        checked = state.enabled,
        enabled = state.available,
        onCheckedChange = onEnabledChanged,
    )
    val default = "Default (${intervalLabel(state.defaultIntervalMinutes)})"
    ChoiceRow(
        label = "Check every",
        selectedText = state.intervalMinutes?.let(::intervalLabel) ?: default,
        choices = buildList<Pair<Int?, String>> {
            add(null to default)
            NotificationIntervals.choices.forEach { add(it to intervalLabel(it)) }
        },
        enabled = state.available && state.enabled,
        onSelected = onIntervalChosen,
    )
}
