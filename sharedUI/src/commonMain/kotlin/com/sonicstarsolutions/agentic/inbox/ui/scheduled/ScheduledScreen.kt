package com.sonicstarsolutions.agentic.inbox.ui.scheduled

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.action_back
import agentic_inbox.sharedui.generated.resources.action_keep
import agentic_inbox.sharedui.generated.resources.action_retry
import agentic_inbox.sharedui.generated.resources.inbox_scheduled
import agentic_inbox.sharedui.generated.resources.scheduled_cancel_confirm
import agentic_inbox.sharedui.generated.resources.scheduled_cancel_message
import agentic_inbox.sharedui.generated.resources.scheduled_cancel_title
import agentic_inbox.sharedui.generated.resources.scheduled_empty_detail
import agentic_inbox.sharedui.generated.resources.scheduled_empty_title
import agentic_inbox.sharedui.generated.resources.scheduled_failed_was_due
import agentic_inbox.sharedui.generated.resources.scheduled_load_error
import agentic_inbox.sharedui.generated.resources.scheduled_no_recipient
import agentic_inbox.sharedui.generated.resources.scheduled_no_subject
import agentic_inbox.sharedui.generated.resources.scheduled_sending_now
import agentic_inbox.sharedui.generated.resources.scheduled_sends
import com.sonicstarsolutions.agentic.inbox.domain.model.ScheduledEmail
import com.sonicstarsolutions.agentic.inbox.domain.model.ScheduledStatus
import com.sonicstarsolutions.agentic.inbox.theme.ListRowDimens
import com.sonicstarsolutions.agentic.inbox.ui.asStringOrNull
import com.sonicstarsolutions.agentic.inbox.ui.components.AppBarTitle
import com.sonicstarsolutions.agentic.inbox.ui.components.Postmark
import com.sonicstarsolutions.agentic.inbox.ui.components.StatusPane
import com.sonicstarsolutions.agentic.inbox.ui.rememberScheduleTimeLabels
import com.sonicstarsolutions.agentic.inbox.util.EmailDayGrouper
import com.sonicstarsolutions.agentic.inbox.util.ScheduleTimeFormatter
import com.sonicstarsolutions.agentic.inbox.ui.attachmentSummaryLabel
import com.sonicstarsolutions.agentic.inbox.util.ScheduleTimeLabels
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import com.sonicstarsolutions.agentic.inbox.ui.safeStringResource

/** Messages queued with "Send later", on the shared 72dp list grid. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduledScreen(
    mailboxId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ScheduledViewModel = koinViewModel { parametersOf(mailboxId) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Live updates run only while the screen is visible: the socket opens on start, closes on stop.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.keepLive() }
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val messageText = state.message.asStringOrNull()
    var toCancel by remember { mutableStateOf<ScheduledEmail?>(null) }

    LaunchedEffect(state.message) {
        messageText?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.consumeMessage()
        }
    }

    toCancel?.let { item ->
        AlertDialog(
            onDismissRequest = { toCancel = null },
            title = { Text(safeStringResource(Res.string.scheduled_cancel_title)) },
            text = { Text(safeStringResource(Res.string.scheduled_cancel_message)) },
            confirmButton = {
                TextButton(onClick = { toCancel = null; viewModel.cancel(item) }) {
                    Text(safeStringResource(Res.string.scheduled_cancel_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { toCancel = null }) { Text(safeStringResource(Res.string.action_keep)) }
            },
        )
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { AppBarTitle(safeStringResource(Res.string.inbox_scheduled)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = safeStringResource(Res.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        when {
            state.loading -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(padding))

            state.loadError != null -> StatusPane(
                icon = Icons.Default.ErrorOutline,
                title = safeStringResource(Res.string.scheduled_load_error),
                detail = state.loadError.asStringOrNull(),
                modifier = Modifier.padding(padding),
                action = { TextButton(onClick = viewModel::retry) { Text(safeStringResource(Res.string.action_retry)) } },
            )

            state.items.isEmpty() -> StatusPane(
                icon = Icons.Default.Schedule,
                title = safeStringResource(Res.string.scheduled_empty_title),
                detail = safeStringResource(Res.string.scheduled_empty_detail),
                modifier = Modifier.padding(padding),
            )

            else -> LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
                items(state.items, key = { it.id }) { item ->
                    ScheduledRow(item = item, onCancel = { toCancel = item })
                    HorizontalDivider(modifier = Modifier.padding(start = ListRowDimens.textEdge))
                }
            }
        }
    }
}

@Composable
private fun ScheduledRow(item: ScheduledEmail, onCancel: () -> Unit) {
    val failed = item.status == ScheduledStatus.FAILED
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ListRowDimens.horizontalPadding, vertical = ListRowDimens.verticalPadding),
        horizontalArrangement = Arrangement.spacedBy(ListRowDimens.contentGap),
        verticalAlignment = Alignment.Top,
    ) {
        // The postmark carries the day this message will be posted.
        val sendDay = remember(item.sendAt) {
            EmailDayGrouper.instantOrEpoch(item.sendAt).toLocalDateTime(TimeZone.currentSystemDefault()).date
        }
        Postmark(sendDay)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ListRowDimens.lineGap)) {
            Text(
                text = item.to.ifBlank { safeStringResource(Res.string.scheduled_no_recipient) },
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.subject.ifBlank { safeStringResource(Res.string.scheduled_no_subject) },
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            attachmentSummaryLabel(item.attachmentCount, item.attachmentSizeBytes)?.let { summary ->
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusChip(item)
            if (failed && !item.error.isNullOrBlank()) {
                Text(
                    text = item.error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // A message that is mid-send can't be cancelled, so it gets no button.
        if (item.status != ScheduledStatus.SENDING) {
            IconButton(onClick = onCancel) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = safeStringResource(Res.string.scheduled_cancel_title),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/** Where the message stands: amber for waiting on its time, red only for a failed send, and plain
 * navy text while it is going out right now. Always text, never color alone. */
@Composable
private fun StatusChip(item: ScheduledEmail) {
    val timeLabels = rememberScheduleTimeLabels()
    val text = statusLine(item, timeLabels)
    if (item.status == ScheduledStatus.SENDING) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        return
    }
    val failed = item.status == ScheduledStatus.FAILED
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (failed) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.tertiaryContainer,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = if (failed) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun statusLine(item: ScheduledEmail, labels: ScheduleTimeLabels): String {
    val time = ScheduleTimeFormatter.format(item.sendAt, labels = labels)
    return when (item.status) {
        ScheduledStatus.PENDING -> safeStringResource(Res.string.scheduled_sends, time)
        ScheduledStatus.SENDING -> safeStringResource(Res.string.scheduled_sending_now)
        ScheduledStatus.FAILED -> safeStringResource(Res.string.scheduled_failed_was_due, time)
    }
}
