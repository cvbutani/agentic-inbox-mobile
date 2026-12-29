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
import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.action_cancel
import agentic_inbox.sharedui.generated.resources.action_open_system_settings
import agentic_inbox.sharedui.generated.resources.action_set
import agentic_inbox.sharedui.generated.resources.notifications_blocked
import agentic_inbox.sharedui.generated.resources.notifications_check_every
import agentic_inbox.sharedui.generated.resources.notifications_new_mail
import agentic_inbox.sharedui.generated.resources.notifications_new_mail_supporting
import agentic_inbox.sharedui.generated.resources.notifications_quiet_from
import agentic_inbox.sharedui.generated.resources.notifications_quiet_hours
import agentic_inbox.sharedui.generated.resources.notifications_quiet_hours_supporting
import agentic_inbox.sharedui.generated.resources.notifications_quiet_same_time
import agentic_inbox.sharedui.generated.resources.notifications_quiet_until
import agentic_inbox.sharedui.generated.resources.notifications_sign_in_problem
import agentic_inbox.sharedui.generated.resources.notifications_title
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationIntervals
import com.sonicstarsolutions.agentic.inbox.domain.model.formatMinuteOfDay
import com.sonicstarsolutions.agentic.inbox.ui.asString
import com.sonicstarsolutions.agentic.inbox.ui.asStringOrNull
import com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings.ChoiceRow
import com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings.SectionLabel
import com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings.SwitchRow
import com.sonicstarsolutions.agentic.inbox.ui.safeStringResource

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
    SectionLabel(safeStringResource(Res.string.notifications_title))
    SwitchRow(
        label = safeStringResource(Res.string.notifications_new_mail),
        supporting = safeStringResource(Res.string.notifications_new_mail_supporting),
        checked = state.enabled,
        onCheckedChange = onEnabledChanged,
    )
    if (state.blockedBySystem) {
        Text(
            text = safeStringResource(Res.string.notifications_blocked),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        TextButton(onClick = onOpenSystemSettings) { Text(safeStringResource(Res.string.action_open_system_settings)) }
    }
    val choices = ArrayList<Pair<Int, String>>()
    for (minutes in NotificationIntervals.choices) {
        choices.add(minutes to intervalLabel(minutes).asString())
    }
    if (state.signInProblem) {
        Text(
            text = safeStringResource(Res.string.notifications_sign_in_problem),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
    }
    ChoiceRow(
        label = safeStringResource(Res.string.notifications_check_every),
        selectedText = intervalLabel(state.defaultIntervalMinutes).asString(),
        choices = choices,
        enabled = state.enabled,
        onSelected = onIntervalChosen,
    )
    val timingNote = state.timingNote.asStringOrNull()
    if (timingNote != null) {
        Text(
            text = timingNote,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    SwitchRow(
        label = safeStringResource(Res.string.notifications_quiet_hours),
        supporting = safeStringResource(Res.string.notifications_quiet_hours_supporting),
        checked = state.quietHoursEnabled,
        enabled = state.enabled,
        onCheckedChange = onQuietHoursEnabledChanged,
    )
    TimeRow(
        label = safeStringResource(Res.string.notifications_quiet_from),
        minuteOfDay = state.quietHoursStartMinute,
        enabled = state.enabled && state.quietHoursEnabled,
        onClick = { editing = QuietTimeField.START },
    )
    TimeRow(
        label = safeStringResource(Res.string.notifications_quiet_until),
        minuteOfDay = state.quietHoursEndMinute,
        enabled = state.enabled && state.quietHoursEnabled,
        onClick = { editing = QuietTimeField.END },
    )
    if (state.quietHoursEnabled && state.quietHoursStartMinute == state.quietHoursEndMinute) {
        Text(
            text = safeStringResource(Res.string.notifications_quiet_same_time),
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
            title = {
                Text(
                    safeStringResource(
                        if (field == QuietTimeField.START) Res.string.notifications_quiet_from
                        else Res.string.notifications_quiet_until,
                    ),
                )
            },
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
                ) { Text(safeStringResource(Res.string.action_set)) }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text(safeStringResource(Res.string.action_cancel)) } },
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
