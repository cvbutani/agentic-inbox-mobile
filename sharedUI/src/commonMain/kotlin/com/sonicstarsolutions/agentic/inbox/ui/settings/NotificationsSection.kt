package com.sonicstarsolutions.agentic.inbox.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationIntervals
import com.sonicstarsolutions.agentic.inbox.domain.model.formatMinuteOfDay
import com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings.ChoiceRow
import com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings.SectionLabel
import com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings.SwitchRow

private enum class QuietTimeField { START, END }

/** New-mail notifications for the whole app; one mailbox can differ in its own settings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NotificationsSection(
    state: NotificationsUiState,
    onEnabledChanged: (Boolean) -> Unit,
    onIntervalChosen: (Int) -> Unit,
    onOpenSystemSettings: () -> Unit,
    onQuietHoursEnabledChanged: (Boolean) -> Unit,
    onQuietHoursStartChanged: (Int) -> Unit,
    onQuietHoursEndChanged: (Int) -> Unit,
) {
    var editing by remember { mutableStateOf<QuietTimeField?>(null) }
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
    if (state.signInProblem) {
        Text(
            text = "Background checks can't sign in. Check your Access credentials.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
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
    SwitchRow(
        label = "Quiet hours",
        supporting = "New mail still arrives silently and is never lost.",
        checked = state.quietHoursEnabled,
        enabled = state.enabled,
        onCheckedChange = onQuietHoursEnabledChanged,
    )
    TimeRow(
        label = "Quiet from",
        minuteOfDay = state.quietHoursStartMinute,
        enabled = state.enabled && state.quietHoursEnabled,
        onClick = { editing = QuietTimeField.START },
    )
    TimeRow(
        label = "Quiet until",
        minuteOfDay = state.quietHoursEndMinute,
        enabled = state.enabled && state.quietHoursEnabled,
        onClick = { editing = QuietTimeField.END },
    )
    if (state.quietHoursEnabled && state.quietHoursStartMinute == state.quietHoursEndMinute) {
        Text(
            text = "Start and end are the same, so quiet hours are off.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    val field = editing
    if (field != null) {
        val initial = if (field == QuietTimeField.START) state.quietHoursStartMinute else state.quietHoursEndMinute
        val picker = rememberTimePickerState(
            initialHour = initial / 60,
            initialMinute = initial % 60,
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (field == QuietTimeField.START) "Quiet from" else "Quiet until") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    TimePicker(state = picker)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val minute = picker.hour * 60 + picker.minute
                        if (field == QuietTimeField.START) onQuietHoursStartChanged(minute) else onQuietHoursEndChanged(minute)
                        editing = null
                    },
                ) { Text("Set") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun TimeRow(
    label: String,
    minuteOfDay: Int,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = formatMinuteOfDay(minuteOfDay),
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
