package com.sonicstarsolutions.agentic.inbox.ui.mailbox.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.action_add
import agentic_inbox.sharedui.generated.resources.action_back
import agentic_inbox.sharedui.generated.resources.action_cancel
import agentic_inbox.sharedui.generated.resources.action_retry
import agentic_inbox.sharedui.generated.resources.action_save
import agentic_inbox.sharedui.generated.resources.import_mail
import agentic_inbox.sharedui.generated.resources.mailbox_settings_add_address
import agentic_inbox.sharedui.generated.resources.mailbox_settings_add_signature
import agentic_inbox.sharedui.generated.resources.mailbox_settings_aliases_description
import agentic_inbox.sharedui.generated.resources.mailbox_settings_auto_delete_description
import agentic_inbox.sharedui.generated.resources.mailbox_settings_default_for_domain
import agentic_inbox.sharedui.generated.resources.mailbox_settings_default_interval
import agentic_inbox.sharedui.generated.resources.mailbox_settings_delete_after
import agentic_inbox.sharedui.generated.resources.mailbox_settings_deletes_older_than
import agentic_inbox.sharedui.generated.resources.mailbox_settings_domain_default
import agentic_inbox.sharedui.generated.resources.mailbox_settings_domain_default_description
import agentic_inbox.sharedui.generated.resources.mailbox_settings_error_load
import agentic_inbox.sharedui.generated.resources.mailbox_settings_import_mail_supporting
import agentic_inbox.sharedui.generated.resources.mailbox_settings_keeps_forever
import agentic_inbox.sharedui.generated.resources.mailbox_settings_moving_in
import agentic_inbox.sharedui.generated.resources.mailbox_settings_name_label
import agentic_inbox.sharedui.generated.resources.mailbox_settings_notifications_disabled_hint
import agentic_inbox.sharedui.generated.resources.mailbox_settings_notifications_saved_hint
import agentic_inbox.sharedui.generated.resources.mailbox_settings_notify_me
import agentic_inbox.sharedui.generated.resources.mailbox_settings_remove_alias
import agentic_inbox.sharedui.generated.resources.mailbox_settings_section_aliases
import agentic_inbox.sharedui.generated.resources.mailbox_settings_section_auto_delete
import agentic_inbox.sharedui.generated.resources.mailbox_settings_section_display_name
import agentic_inbox.sharedui.generated.resources.mailbox_settings_section_signature
import agentic_inbox.sharedui.generated.resources.mailbox_settings_signature_label
import agentic_inbox.sharedui.generated.resources.notifications_check_every
import agentic_inbox.sharedui.generated.resources.notifications_title
import agentic_inbox.sharedui.generated.resources.settings_title
import com.sonicstarsolutions.agentic.inbox.domain.model.DEFAULT_RETENTION_DAYS
import com.sonicstarsolutions.agentic.inbox.ui.UiMessage
import com.sonicstarsolutions.agentic.inbox.ui.asString
import com.sonicstarsolutions.agentic.inbox.ui.asStringOrNull
import com.sonicstarsolutions.agentic.inbox.ui.components.AppBarTitle
import com.sonicstarsolutions.agentic.inbox.ui.components.InitialsAvatar
import com.sonicstarsolutions.agentic.inbox.ui.components.StatusPane
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import com.sonicstarsolutions.agentic.inbox.ui.safeStringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MailboxSettingsScreen(
    mailboxId: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onOpenImport: () -> Unit = {},
    viewModel: MailboxSettingsViewModel = koinViewModel { parametersOf(mailboxId) },
    notificationsViewModel: MailboxNotificationsViewModel = koinViewModel { parametersOf(mailboxId) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val notifications by notificationsViewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    val messageText = state.message.asStringOrNull()
    LaunchedEffect(state.message) {
        val message = messageText ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeMessage()
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { AppBarTitle(safeStringResource(Res.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = safeStringResource(Res.string.action_back))
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            // The one primary action, offered only once there is something to save.
            AnimatedVisibility(visible = state.dirty, enter = fadeIn(), exit = fadeOut()) {
                ExtendedFloatingActionButton(
                    onClick = viewModel::save,
                    icon = {
                        if (state.saving) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Save, contentDescription = null)
                        }
                    },
                    text = { Text(safeStringResource(Res.string.action_save)) },
                )
            }
        },
    ) { padding ->
        when {
            state.loading -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(padding))

            state.loadError != null -> StatusPane(
                icon = Icons.Default.ErrorOutline,
                title = safeStringResource(Res.string.mailbox_settings_error_load),
                detail = state.loadError.asStringOrNull(),
                modifier = Modifier.padding(padding),
                action = { TextButton(onClick = viewModel::retry) { Text(safeStringResource(Res.string.action_retry)) } },
            )

            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    // Keeps the last field clear of the floating Save button.
                    .padding(bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SectionLabel(safeStringResource(Res.string.mailbox_settings_section_display_name))
                OutlinedTextField(
                    value = state.form.fromName,
                    onValueChange = viewModel::onFromNameChanged,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(safeStringResource(Res.string.mailbox_settings_name_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )

                // One divider in the screen: between the profile (name, signature) and the aliases.
                Spacer(Modifier.height(8.dp))
                SectionLabel(safeStringResource(Res.string.mailbox_settings_section_signature))
                SwitchRow(
                    label = safeStringResource(Res.string.mailbox_settings_add_signature),
                    checked = state.form.signatureEnabled,
                    onCheckedChange = viewModel::onSignatureEnabledChanged,
                )
                AnimatedVisibility(
                    visible = state.form.signatureEnabled,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    OutlinedTextField(
                        value = state.form.signatureText,
                        onValueChange = viewModel::onSignatureTextChanged,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(safeStringResource(Res.string.mailbox_settings_signature_label)) },
                        minLines = 3,
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                AliasesSection(
                    aliases = state.form.aliases,
                    error = state.aliasError,
                    onAdd = viewModel::onAliasAdded,
                    onRemove = viewModel::onAliasRemoved,
                    // True once the entry was accepted, so the field can empty itself.
                    wasAccepted = { viewModel.state.value.aliasError == null },
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                AutoDeleteSection(
                    domain = state.domain,
                    mailboxDays = state.form.retentionDays,
                    domainDays = state.domainRetentionDays,
                    effectiveDays = state.effectiveRetentionDays,
                    savingDomain = state.savingDomain,
                    onMailboxChanged = viewModel::onRetentionChanged,
                    onDomainChosen = viewModel::onDomainRetentionChosen,
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                MailboxNotificationsSection(
                    state = notifications,
                    onEnabledChanged = notificationsViewModel::onEnabledChanged,
                    onIntervalChosen = notificationsViewModel::onIntervalChosen,
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                SectionLabel(safeStringResource(Res.string.mailbox_settings_moving_in))
                ImportMailRow(onClick = onOpenImport)
            }
        }
    }
}

/** Opens the IMAP import screen — copy mail in from Gmail, iCloud or any IMAP account. */
@Composable
private fun ImportMailRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = safeStringResource(Res.string.import_mail), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = safeStringResource(Res.string.mailbox_settings_import_mail_supporting),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

/** The whole row toggles, not just the switch — the touch target is the full 56dp+ row. */
@Composable
internal fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    supporting: String? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (supporting != null) {
                Text(
                    text = supporting,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // The Row handles the click; the Switch is purely a visual of that state.
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/**
 * How long the server keeps this mailbox's mail before its daily cleanup deletes it for good. The
 * mailbox's own choice is part of Save like every other field; the domain default is a different
 * setting (it reaches every mailbox on the domain), so it applies the moment it is chosen.
 */
@Composable
private fun AutoDeleteSection(
    domain: String,
    mailboxDays: Int?,
    domainDays: Int?,
    effectiveDays: Int,
    savingDomain: Boolean,
    onMailboxChanged: (Int?) -> Unit,
    onDomainChosen: (Int) -> Unit,
) {
    SectionLabel(safeStringResource(Res.string.mailbox_settings_section_auto_delete))
    Text(
        text = safeStringResource(Res.string.mailbox_settings_auto_delete_description),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val inherited = if (domainDays != null) {
        retentionLabel(domainDays).asString()
    } else {
        retentionLabel(DEFAULT_RETENTION_DAYS).asString()
    }
    val defaultLabel = safeStringResource(Res.string.mailbox_settings_domain_default, inherited)
    val selectedRetention = if (mailboxDays != null) {
        retentionLabel(mailboxDays).asString()
    } else {
        defaultLabel
    }
    val retentionChoiceList = ArrayList<Pair<Int?, String>>()
    retentionChoiceList.add(null to defaultLabel)
    for (days in retentionChoices(mailboxDays)) {
        retentionChoiceList.add(days to retentionLabel(days).asString())
    }
    ChoiceRow(
        label = safeStringResource(Res.string.mailbox_settings_delete_after),
        selectedText = selectedRetention,
        choices = retentionChoiceList,
        onSelected = onMailboxChanged,
    )
    val effectiveText = if (effectiveDays == 0) {
        safeStringResource(Res.string.mailbox_settings_keeps_forever)
    } else {
        safeStringResource(Res.string.mailbox_settings_deletes_older_than, retentionLabel(effectiveDays).asString())
    }
    Text(
        text = effectiveText,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (domain.isNotBlank()) {
        val domainSelected = if (domainDays != null) retentionLabel(domainDays).asString() else "…"
        val domainChoices = ArrayList<Pair<Int?, String>>()
        for (days in retentionChoices(domainDays)) {
            domainChoices.add(days to retentionLabel(days).asString())
        }
        ChoiceRow(
            label = safeStringResource(Res.string.mailbox_settings_default_for_domain, domain),
            selectedText = domainSelected,
            choices = domainChoices,
            enabled = !savingDomain,
            onSelected = { days -> if (days != null) onDomainChosen(days) },
        )
        Text(
            text = safeStringResource(Res.string.mailbox_settings_domain_default_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A label with its current value; tapping opens a menu of [choices] (value to text). */
@Composable
internal fun <T> ChoiceRow(
    label: String,
    selectedText: String,
    choices: List<Pair<T, String>>,
    onSelected: (T) -> Unit,
    enabled: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = enabled, role = Role.DropdownList) { expanded = true }
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(
                text = selectedText,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            choices.forEach { (value, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        expanded = false
                        onSelected(value)
                    },
                )
            }
        }
    }
}

/**
 * Extra addresses the mailbox answers to and can send from. Entries are added and removed in the
 * form like every other field; Save writes them. Each row's remove button keeps the 48dp floor.
 */
@Composable
private fun AliasesSection(
    aliases: List<String>,
    error: UiMessage?,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
    wasAccepted: () -> Boolean,
) {
    var entry by rememberSaveable { mutableStateOf("") }
    val errorText = error.asStringOrNull()
    val submit = {
        onAdd(entry)
        if (wasAccepted()) entry = ""
    }

    SectionLabel(safeStringResource(Res.string.mailbox_settings_section_aliases))
    Text(
        text = safeStringResource(Res.string.mailbox_settings_aliases_description),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    aliases.forEach { alias ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InitialsAvatar(name = alias, modifier = Modifier.size(32.dp))
            Text(
                text = alias,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { onRemove(alias) }) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = safeStringResource(Res.string.mailbox_settings_remove_alias, alias),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = entry,
            onValueChange = { entry = it },
            modifier = Modifier.weight(1f),
            label = { Text(safeStringResource(Res.string.mailbox_settings_add_address)) },
            singleLine = true,
            isError = error != null,
            supportingText = if (errorText != null) {
                { Text(errorText) }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { submit() }),
        )
        TextButton(onClick = submit, enabled = entry.isNotBlank(), modifier = Modifier.padding(top = 8.dp)) {
            Text(safeStringResource(Res.string.action_add))
        }
    }
}
