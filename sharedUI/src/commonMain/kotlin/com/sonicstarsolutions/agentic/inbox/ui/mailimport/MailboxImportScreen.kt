package com.sonicstarsolutions.agentic.inbox.ui.mailimport

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportJobStatus
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportProviders
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportSecurity
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportStatus
import com.sonicstarsolutions.agentic.inbox.domain.model.ProbeFolder
import com.sonicstarsolutions.agentic.inbox.domain.model.isMicrosoftMailHost
import com.sonicstarsolutions.agentic.inbox.ui.components.AppBarTitle
import com.sonicstarsolutions.agentic.inbox.ui.components.ErrorBanner
import com.sonicstarsolutions.agentic.inbox.ui.components.StatusPane
import com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings.ChoiceRow
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.time.Clock
import kotlin.time.Instant

/** Settings-column width so the form stays readable on tablets. */
private val CONTENT_MAX_WIDTH = 560.dp

private val PRIVACY_COPY =
    "Your password is kept only while the import runs and is deleted when it stops. " +
        "It is never shown again or stored anywhere else."

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MailboxImportScreen(
    mailboxId: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    viewModel: MailboxImportViewModel = koinViewModel { parametersOf(mailboxId) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val password by viewModel.password.collectAsStateWithLifecycle()
    val retryPassword by viewModel.retryPassword.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    // Polling only runs while this screen is in the foreground; the server job keeps going.
    LifecycleResumeEffect(viewModel) {
        viewModel.onScreenStarted()
        onPauseOrDispose { viewModel.onScreenStopped() }
    }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeMessage()
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { AppBarTitle("Import mail") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val status = state.status
            when {
                state.loading && status == null -> LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(padding),
                )

                status == null && state.loadError != null -> StatusPane(
                    icon = Icons.Default.ErrorOutline,
                    title = "Couldn't load import status",
                    detail = state.loadError,
                    action = { TextButton(onClick = viewModel::retry) { Text("Retry") } },
                )

                status == null -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

                else -> Column(
                    modifier = Modifier
                        .widthIn(max = CONTENT_MAX_WIDTH)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Copy mail from another provider into $mailboxId. " +
                            "Your old account is only read, never changed. Imported mail keeps its " +
                            "original date and never triggers the AI agent.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    when {
                        status.status == ImportJobStatus.RUNNING -> ProgressCard(
                            status = status,
                            cancelling = state.cancelling,
                            onCancel = viewModel::cancelImport,
                        )

                        status.status != ImportJobStatus.IDLE && !state.wizardOpen -> ResultCard(
                            status = status,
                            retryPassword = retryPassword,
                            retrying = state.retrying,
                            retryError = state.retryError,
                            dismissing = state.dismissing,
                            onRetryPasswordChanged = viewModel::onRetryPasswordChanged,
                            onRetryFailed = viewModel::retryFailed,
                            onDismissFailures = viewModel::dismissFailures,
                            onImportMore = viewModel::openWizard,
                        )

                        else -> WizardCard(
                            state = state,
                            status = status,
                            password = password,
                            mailboxId = mailboxId,
                            onProviderSelected = viewModel::selectProvider,
                            onHostChanged = viewModel::onHostChanged,
                            onPortChanged = viewModel::onPortChanged,
                            onSecurityChanged = viewModel::onSecurityChanged,
                            onUsernameChanged = viewModel::onUsernameChanged,
                            onPasswordChanged = viewModel::onPasswordChanged,
                            onTestConnection = viewModel::testConnection,
                            onBackToConnection = viewModel::onWizardBackToConnection,
                            onFolderTargetChanged = viewModel::onFolderTargetChanged,
                            onStartImport = viewModel::startImport,
                            onCloseWizard = viewModel::onWizardBack,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
private fun CardHeader(title: String, status: ImportJobStatus? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Default.Email,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.weight(1f),
        )
        if (status != null) StatusBadge(status)
    }
}

@Composable
private fun StatusBadge(status: ImportJobStatus) {
    val (container, content) = when (status) {
        ImportJobStatus.DONE ->
            MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        ImportJobStatus.ERROR ->
            MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        ImportJobStatus.RUNNING ->
            MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        ImportJobStatus.IDLE, ImportJobStatus.CANCELED ->
            MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(shape = RoundedCornerShape(50), color = container, contentColor = content) {
        Text(
            text = status.wire,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun WizardCard(
    state: MailboxImportUiState,
    status: ImportStatus,
    password: String,
    mailboxId: String,
    onProviderSelected: (String) -> Unit,
    onHostChanged: (String) -> Unit,
    onPortChanged: (String) -> Unit,
    onSecurityChanged: (ImportSecurity) -> Unit,
    onUsernameChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onTestConnection: () -> Unit,
    onBackToConnection: () -> Unit,
    onFolderTargetChanged: (String, String?) -> Unit,
    onStartImport: () -> Unit,
    onCloseWizard: () -> Unit,
) {
    val probe = state.probe
    ImportCard {
        CardHeader(if (probe != null) "Choose what to import" else "Connect to your old account")
        state.actionError?.let { ErrorBanner(it) }

        if (probe == null) {
            ConnectionForm(
                state = state,
                status = status,
                password = password,
                onProviderSelected = onProviderSelected,
                onHostChanged = onHostChanged,
                onPortChanged = onPortChanged,
                onSecurityChanged = onSecurityChanged,
                onUsernameChanged = onUsernameChanged,
                onPasswordChanged = onPasswordChanged,
                onTestConnection = onTestConnection,
                onCloseWizard = onCloseWizard,
            )
        } else {
            FolderMapping(
                state = state,
                probe = probe,
                mailboxId = mailboxId,
                onBackToConnection = onBackToConnection,
                onFolderTargetChanged = onFolderTargetChanged,
                onStartImport = onStartImport,
            )
        }
    }
}

@Suppress("LongMethod")
@Composable
private fun ConnectionForm(
    state: MailboxImportUiState,
    status: ImportStatus,
    password: String,
    onProviderSelected: (String) -> Unit,
    onHostChanged: (String) -> Unit,
    onPortChanged: (String) -> Unit,
    onSecurityChanged: (ImportSecurity) -> Unit,
    onUsernameChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onTestConnection: () -> Unit,
    onCloseWizard: () -> Unit,
) {
    val provider = state.provider
    val busy = state.testing || state.starting
    val uriHandler = LocalUriHandler.current

    ChoiceRow(
        label = "Provider",
        selectedText = provider.label,
        choices = ImportProviders.map { it.id to it.label },
        onSelected = onProviderSelected,
        enabled = !busy,
    )

    if (!provider.note.isNullOrBlank()) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = provider.note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            provider.helpUrl?.let { url ->
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button) { uriHandler.openUri(url) },
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = "How to set this up",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = state.host,
            onValueChange = onHostChanged,
            modifier = Modifier.weight(2f),
            label = { Text("IMAP server") },
            placeholder = { Text("imap.example.com") },
            singleLine = true,
            enabled = !busy,
        )
        OutlinedTextField(
            value = state.port,
            onValueChange = onPortChanged,
            modifier = Modifier.weight(1f),
            label = { Text("Port") },
            singleLine = true,
            enabled = !busy,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
    }

    if (provider.id == "other") {
        ChoiceRow<ImportSecurity>(
            label = "Connection security",
            selectedText = when (state.security) {
                ImportSecurity.TLS -> "SSL/TLS (usually port 993)"
                ImportSecurity.STARTTLS -> "STARTTLS (usually port 143)"
            },
            choices = listOf(
                ImportSecurity.TLS to "SSL/TLS (usually port 993)",
                ImportSecurity.STARTTLS to "STARTTLS (usually port 143)",
            ),
            onSelected = onSecurityChanged,
            enabled = !busy,
        )
    }

    if (isMicrosoftMailHost(state.host)) {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "Microsoft 365 and Outlook.com no longer allow password sign-in over IMAP, " +
                    "so this will not work. Export your mail to a file instead.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }
    }

    OutlinedTextField(
        value = state.username,
        onValueChange = onUsernameChanged,
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Username") },
        placeholder = { Text("you@example.com") },
        singleLine = true,
        enabled = !busy,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
    )
    OutlinedTextField(
        value = password,
        onValueChange = onPasswordChanged,
        modifier = Modifier.fillMaxWidth(),
        label = { Text("Password") },
        singleLine = true,
        enabled = !busy,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
    Text(
        text = PRIVACY_COPY,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (status.status != ImportJobStatus.IDLE) {
            TextButton(onClick = onCloseWizard, enabled = !busy) { Text("Back") }
            Spacer(Modifier.width(8.dp))
        }
        Button(
            onClick = onTestConnection,
            enabled = state.connectionComplete && password.isNotBlank() && !busy,
        ) {
            if (state.testing) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(if (state.testing) "Testing…" else "Test connection")
        }
    }
}

@Composable
private fun FolderMapping(
    state: MailboxImportUiState,
    probe: com.sonicstarsolutions.agentic.inbox.domain.model.ProbeResult,
    mailboxId: String,
    onBackToConnection: () -> Unit,
    onFolderTargetChanged: (String, String?) -> Unit,
    onStartImport: () -> Unit,
) {
    Text(
        text = "Signed in as ${state.username.trim()}. Pick where each folder's mail should go.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        probe.folders.forEachIndexed { index, folder ->
            FolderMappingRow(
                folder = folder,
                target = state.folderMap[folder.path],
                enabled = !state.starting,
                onTargetChanged = { target -> onFolderTargetChanged(folder.path, target) },
            )
            if (index < probe.folders.lastIndex) {
                HorizontalDivider()
            }
        }
    }

    val totals = state.selectedTotals
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = "${formatCount(totals.messages)} messages from ${totals.folders} " +
                "folder${if (totals.folders == 1) "" else "s"} will be added to $mailboxId. " +
                "Messages that are already here are skipped, so it is safe to run this again.",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onBackToConnection, enabled = !state.starting) { Text("Back") }
        Spacer(Modifier.width(8.dp))
        Button(
            onClick = onStartImport,
            enabled = totals.folders > 0 && !state.starting,
        ) {
            if (state.starting) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(if (state.starting) "Starting…" else "Start import")
        }
    }
}

@Composable
private fun FolderMappingRow(
    folder: ProbeFolder,
    target: String?,
    enabled: Boolean,
    onTargetChanged: (String?) -> Unit,
) {
    val choice = targetToChoice(target)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
    ) {
        Text(
            text = folder.name,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = "${formatCount(folder.messages)} messages",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ChoiceRow(
            label = "Destination",
            selectedText = targetChoiceLabel(choice, target),
            choices = buildList {
                ImportTargetOptions.forEach { add(it.value to it.label) }
                add(TARGET_CHOICE_NEW to targetChoiceLabel(TARGET_CHOICE_NEW, target))
                add(TARGET_CHOICE_SKIP to "Don't import")
            },
            onSelected = { selected -> onTargetChanged(choiceToTarget(selected, folder)) },
            enabled = enabled,
        )
    }
}

@Composable
private fun ProgressCard(
    status: ImportStatus,
    cancelling: Boolean,
    onCancel: () -> Unit,
) {
    var confirming by remember(status.status) { mutableStateOf(false) }
    val pct = percentDone(status)
    val done = processed(status)
    val nowMillis = Clock.System.now().toEpochMilliseconds()
    val remaining = estimateRemaining(status, nowMillis)

    ImportCard {
        CardHeader(
            title = status.source?.let { "Importing from ${it.host}" } ?: "Importing",
            status = ImportJobStatus.RUNNING,
        )

        if (pct == null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            LinearProgressIndicator(
                progress = { pct / 100f },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (status.totals.messages > 0) {
                    "${formatCount(done)} of ${formatCount(status.totals.messages)} messages" +
                        (pct?.let { " · $it%" } ?: "")
                } else {
                    "Getting ready…"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (remaining != null) {
                Text(
                    text = "About ${formatDuration(remaining)} left",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (status.currentFolder != null) {
                    Text(
                        text = "Folder ${minOf(status.folderIndex + 1, status.totals.folders)} of " +
                            "${status.totals.folders}: ${status.currentFolder}",
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                Text(
                    text = buildString {
                        append("Imported ${formatCount(status.counts.imported)}")
                        append(" · Already here ${formatCount(status.counts.skipped)}")
                        if (status.counts.failed > 0) {
                            append(" · Failed ${formatCount(status.counts.failed)}")
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                status.retry?.let { retry ->
                    Text(
                        text = "Lost the connection. Trying again (attempt ${retry.attempt}) at " +
                            formatRetryTime(retry.nextAttemptAt) + ".",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        Text(
            text = "You can close this page. The import keeps running" +
                (status.startedBy?.let { " (started by $it)" } ?: "") + ".",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (confirming) {
                TextButton(onClick = { confirming = false }, enabled = !cancelling) {
                    Text("Keep importing")
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onCancel,
                    enabled = !cancelling,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    if (cancelling) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("Stop import")
                }
            } else {
                TextButton(onClick = { confirming = true }, enabled = !cancelling) {
                    Text("Cancel import")
                }
            }
        }
    }
}

@Composable
private fun ResultCard(
    status: ImportStatus,
    retryPassword: String,
    retrying: Boolean,
    retryError: String?,
    dismissing: Boolean,
    onRetryPasswordChanged: (String) -> Unit,
    onRetryFailed: () -> Unit,
    onDismissFailures: () -> Unit,
    onImportMore: () -> Unit,
) {
    val title = when (status.status) {
        ImportJobStatus.DONE -> "Import finished"
        ImportJobStatus.CANCELED -> "Import stopped"
        else -> "Import failed"
    }
    val shown = status.failures.take(50)
    val retryable = status.failures.any { it.uid > 0 }

    ImportCard {
        CardHeader(title = title, status = status.status)

        status.error?.let { ErrorBanner(it) }

        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Imported ${formatCount(status.counts.imported)} · " +
                        "Already here ${formatCount(status.counts.skipped)} · " +
                        "Failed ${formatCount(status.counts.failed)}",
                    style = MaterialTheme.typography.bodySmall,
                )
                status.source?.let { source ->
                    Text(
                        text = "From ${source.username} on ${source.host}" +
                            (status.finishedAt?.let { " · ${formatFinishedTime(it)}" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (status.failureCount > 0) {
            Text(
                text = "Messages that could not be imported",
                style = MaterialTheme.typography.titleSmall,
            )
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    shown.forEach { failure ->
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = failure.folder + if (failure.uid > 0) " #${failure.uid}" else "",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                text = failure.reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            if (status.failureCount > shown.size) {
                Text(
                    text = "Showing ${shown.size} of ${formatCount(status.failureCount)}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (retryable) {
                Text(
                    text = "Your password was deleted when the import stopped. " +
                        "Enter it again to retry only these messages.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                retryError?.let { ErrorBanner(it) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = retryPassword,
                        onValueChange = onRetryPasswordChanged,
                        modifier = Modifier.weight(1f),
                        label = { Text("Password") },
                        singleLine = true,
                        enabled = !retrying,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    Button(
                        onClick = onRetryFailed,
                        enabled = retryPassword.isNotBlank() && !retrying,
                    ) {
                        if (retrying) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text("Retry failed")
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (status.failureCount > 0) {
                TextButton(onClick = onDismissFailures, enabled = !dismissing) {
                    if (dismissing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text("Dismiss failures")
                }
                Spacer(Modifier.width(8.dp))
            }
            Button(onClick = onImportMore) { Text("Import more mail") }
        }
    }
}

private fun formatRetryTime(nextAttemptAt: String): String = try {
    val local = Instant.parse(nextAttemptAt).toLocalDateTime(TimeZone.currentSystemDefault())
    val hour12 = when (val hour = local.hour % 12) { 0 -> 12; else -> hour }
    val minute = local.minute.toString().padStart(2, '0')
    "$hour12:$minute ${if (local.hour < 12) "AM" else "PM"}"
} catch (e: Exception) {
    nextAttemptAt
}

private fun formatFinishedTime(finishedAt: String): String = try {
    val local = Instant.parse(finishedAt).toLocalDateTime(TimeZone.currentSystemDefault())
    val month = listOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
    )[local.month.ordinal]
    "$month ${local.day}, ${local.year}"
} catch (e: Exception) {
    finishedAt
}
