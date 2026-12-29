package com.sonicstarsolutions.agentic.inbox.ui.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.action_back
import agentic_inbox.sharedui.generated.resources.action_cancel
import agentic_inbox.sharedui.generated.resources.send_later_next
import agentic_inbox.sharedui.generated.resources.send_later_pick_date_time
import agentic_inbox.sharedui.generated.resources.send_later_schedule
import agentic_inbox.sharedui.generated.resources.send_later_time_title
import agentic_inbox.sharedui.generated.resources.send_later_title
import com.sonicstarsolutions.agentic.inbox.ui.asString
import com.sonicstarsolutions.agentic.inbox.ui.rememberScheduleTimeLabels
import com.sonicstarsolutions.agentic.inbox.util.ScheduleTimeFormatter
import com.sonicstarsolutions.agentic.inbox.util.SendLater
import com.sonicstarsolutions.agentic.inbox.ui.attachmentSummaryLabel
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.Instant
import com.sonicstarsolutions.agentic.inbox.ui.safeStringResource

private enum class Step { PRESETS, DATE, TIME }

/**
 * "Send later": quick picks (each showing when it lands) and a "Pick date & time" route through
 * the platform date and time pickers. A time the server would refuse is reported in the dialog
 * instead of closing it, so the user fixes it in place.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SendLaterDialog(
    onDismiss: () -> Unit,
    onPick: (Instant) -> Unit,
    attachmentCount: Int = 0,
    attachmentTotalBytes: Long = 0,
    now: Instant = Clock.System.now(),
    zone: TimeZone = TimeZone.currentSystemDefault(),
) {
    var step by remember { mutableStateOf(Step.PRESETS) }
    var pickedDay by remember { mutableStateOf<Long?>(null) }
    var problem by remember { mutableStateOf<SendLater.Problem?>(null) }
    val attachmentSummary = attachmentSummaryLabel(attachmentCount, attachmentTotalBytes)
    val timeLabels = rememberScheduleTimeLabels()
    val problemMessage = problem
    val problemText = if (problemMessage != null) problemMessage.toUiMessage().asString() else null

    fun choose(at: Instant) {
        val issue = SendLater.problemWith(at, now)
        if (issue == null) onPick(at) else problem = issue
    }

    when (step) {
        Step.PRESETS -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(safeStringResource(Res.string.send_later_title)) },
            text = {
                Column {
                    attachmentSummary?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 8.dp),
                        )
                    }
                    SendLater.presets(now, zone).forEach { option ->
                        PresetRow(
                            label = option.preset.label(),
                            detail = ScheduleTimeFormatter.format(option.at.toString(), now, zone, labels = timeLabels),
                            onClick = { choose(option.at) },
                        )
                    }
                    PresetRow(
                        label = safeStringResource(Res.string.send_later_pick_date_time),
                        detail = null,
                        onClick = { step = Step.DATE },
                    )
                    if (problemText != null) {
                        Text(problemText, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = onDismiss) { Text(safeStringResource(Res.string.action_cancel)) } },
        )

        Step.DATE -> {
            val state = rememberDatePickerState(initialSelectedDateMillis = now.toEpochMilliseconds())
            DatePickerDialog(
                onDismissRequest = onDismiss,
                confirmButton = {
                    TextButton(
                        enabled = state.selectedDateMillis != null,
                        onClick = { pickedDay = state.selectedDateMillis; step = Step.TIME },
                    ) { Text(safeStringResource(Res.string.send_later_next)) }
                },
                dismissButton = { TextButton(onClick = onDismiss) { Text(safeStringResource(Res.string.action_cancel)) } },
            ) { DatePicker(state = state) }
        }

        Step.TIME -> {
            val state = rememberTimePickerState(initialHour = 9, initialMinute = 0, is24Hour = false)
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(safeStringResource(Res.string.send_later_time_title)) },
                text = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        attachmentSummary?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                        TimePicker(state = state)
                        if (problemText != null) {
                            Text(problemText, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = { pickedDay?.let { choose(SendLater.combine(it, state.hour, state.minute, zone)) } },
                    ) { Text(safeStringResource(Res.string.send_later_schedule)) }
                },
                dismissButton = {
                    TextButton(onClick = { step = Step.DATE }) { Text(safeStringResource(Res.string.action_back)) }
                },
            )
        }
    }
}

/** A full-width row - the whole row taps, and it is never shorter than 48dp. The time sits under
 * the label: side by side they don't fit a phone dialog and the time wraps. */
@Composable
private fun PresetRow(label: String, detail: String?, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        if (detail != null) {
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
