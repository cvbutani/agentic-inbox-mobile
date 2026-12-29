package com.sonicstarsolutions.agentic.inbox.ui.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.InsertLink
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.action_cancel
import agentic_inbox.sharedui.generated.resources.action_discard
import agentic_inbox.sharedui.generated.resources.action_keep
import agentic_inbox.sharedui.generated.resources.action_more_actions
import agentic_inbox.sharedui.generated.resources.action_send
import agentic_inbox.sharedui.generated.resources.compose_attach_file
import agentic_inbox.sharedui.generated.resources.compose_bcc
import agentic_inbox.sharedui.generated.resources.compose_body_placeholder
import agentic_inbox.sharedui.generated.resources.compose_cc
import agentic_inbox.sharedui.generated.resources.compose_cc_bcc
import agentic_inbox.sharedui.generated.resources.compose_choose_sender
import agentic_inbox.sharedui.generated.resources.compose_format_bold
import agentic_inbox.sharedui.generated.resources.compose_format_bulleted_list
import agentic_inbox.sharedui.generated.resources.compose_format_insert_link
import agentic_inbox.sharedui.generated.resources.compose_format_italic
import agentic_inbox.sharedui.generated.resources.compose_format_quote
import agentic_inbox.sharedui.generated.resources.compose_from
import agentic_inbox.sharedui.generated.resources.compose_remove_attachment
import agentic_inbox.sharedui.generated.resources.compose_send_from
import agentic_inbox.sharedui.generated.resources.compose_send_later_menu
import agentic_inbox.sharedui.generated.resources.compose_subject
import agentic_inbox.sharedui.generated.resources.compose_title_edit_draft
import agentic_inbox.sharedui.generated.resources.compose_title_forward
import agentic_inbox.sharedui.generated.resources.compose_title_new
import agentic_inbox.sharedui.generated.resources.compose_title_reply
import agentic_inbox.sharedui.generated.resources.compose_title_reply_all
import agentic_inbox.sharedui.generated.resources.compose_to
import agentic_inbox.sharedui.generated.resources.discard_draft_message
import agentic_inbox.sharedui.generated.resources.discard_draft_title
import agentic_inbox.sharedui.generated.resources.selected
import com.sonicstarsolutions.agentic.inbox.domain.model.Contact
import com.sonicstarsolutions.agentic.inbox.ui.asStringOrNull
import com.sonicstarsolutions.agentic.inbox.util.RichTextAction
import com.sonicstarsolutions.agentic.inbox.util.RichTextEditing
import com.sonicstarsolutions.agentic.inbox.ui.components.ErrorBanner
import com.sonicstarsolutions.agentic.inbox.theme.ListRowDimens
import com.sonicstarsolutions.agentic.inbox.ui.components.InitialsAvatar
import com.sonicstarsolutions.agentic.inbox.ui.components.SkeletonEmailRow
import com.sonicstarsolutions.agentic.inbox.ui.components.TopBarWithBand
import com.sonicstarsolutions.agentic.inbox.util.formatFileSize
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import com.sonicstarsolutions.agentic.inbox.ui.safeStringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComposeScreen(
    mailboxId: String,
    mode: ComposeMode,
    emailId: String?,
    threadId: String?,
    draftId: String? = null,
    /** Non-null when composing from the domain-wide "All inboxes": the sender is chosen from the domain's mailboxes. */
    domain: String? = null,
    /** Token for text and files shared from another app; the ViewModel collects and applies it once. */
    shareId: String? = null,
    modifier: Modifier = Modifier,
    onDone: () -> Unit = {},
    onCancel: () -> Unit = {},
    viewModel: ComposeViewModel = koinViewModel {
        parametersOf(mailboxId, mode, emailId, threadId, draftId, domain, shareId)
    },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showCcBcc by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var showSendLater by remember { mutableStateOf(false) }
    if (showSendLater) {
        SendLaterDialog(
            onDismiss = { showSendLater = false },
            onPick = { at ->
                showSendLater = false
                viewModel.scheduleSend(at)
            },
            attachmentCount = state.attachments.size,
            attachmentTotalBytes = state.attachments.sumOf { it.bytes.size.toLong() },
        )
    }

    // Reveal Cc/Bcc automatically if Reply All prefilled either of them — hiding fields that
    // already have recipients in them would be confusing, not tidy.
    LaunchedEffect(state.loading) {
        if (!state.loading && (state.cc.isNotBlank() || state.bcc.isNotBlank())) {
            showCcBcc = true
        }
    }

    LaunchedEffect(state.sent) {
        if (state.sent) onDone()
    }

    LaunchedEffect(state.discarded) {
        if (state.discarded) onCancel()
    }

    // Closing the composer keeps what was written. DisposableEffect rather than a callback on the
    // Close button, so backing out — gesture, hardware key, or button — all save alike.
    DisposableEffect(Unit) {
        onDispose { viewModel.saveDraftNow() }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(safeStringResource(Res.string.discard_draft_title)) },
            text = { Text(safeStringResource(Res.string.discard_draft_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardDialog = false
                        viewModel.discardDraft()
                    },
                ) {
                    Text(safeStringResource(Res.string.action_discard), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) { Text(safeStringResource(Res.string.action_keep)) }
            },
        )
    }

    // Errors render as a persistent inline banner above the fields (the app's form-error
    // convention) rather than a snackbar that vanishes while the user is still reading it.
    Scaffold(
        modifier = modifier,
        topBar = {
            // The airmail band slides under the bar while the message is on its way out.
            TopBarWithBand(bandActive = state.sending) {
                TopAppBar(
                    title = {
                        Text(
                            text = titleFor(mode),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onCancel) {
                            Icon(Icons.Default.Close, contentDescription = safeStringResource(Res.string.action_cancel))
                        }
                    },
                    actions = {
                        val pickFiles = rememberAttachmentPicker(onFilePicked = viewModel::addAttachment)
                        IconButton(onClick = pickFiles, enabled = !state.sending) {
                            Icon(Icons.Default.AttachFile, contentDescription = safeStringResource(Res.string.compose_attach_file))
                        }
                        // Send is the screen's labeled floating action, so the bar keeps Attach
                        // and an overflow.
                        var showMenu by remember { mutableStateOf(false) }
                        Box {
                            IconButton(onClick = { showMenu = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = safeStringResource(Res.string.action_more_actions))
                            }
                            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                DropdownMenuItem(
                                    leadingIcon = { Icon(Icons.Default.Schedule, contentDescription = null) },
                                    text = { Text(safeStringResource(Res.string.compose_send_later_menu)) },
                                    enabled = !state.sending,
                                    onClick = { showMenu = false; showSendLater = true },
                                )
                                // Only offered once there's actually a draft to throw away.
                                if (state.draftId != null) {
                                    DropdownMenuItem(
                                        leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null) },
                                        text = { Text(safeStringResource(Res.string.discard_draft_title)) },
                                        enabled = !state.sending,
                                        onClick = { showMenu = false; showDiscardDialog = true },
                                    )
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                )
            }
        },
        floatingActionButton = {
            if (!state.loading) {
                SendButton(
                    sending = state.sending,
                    onClick = viewModel::send,
                    // Rides above the keyboard instead of hiding behind it.
                    modifier = Modifier.imePadding(),
                )
            }
        },
    ) { paddingValues ->
        if (state.loading) {
            // Skeleton rows on the 72dp grid, not a centered spinner: the screen looks like
            // itself while the reply or draft is prefilled.
            Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
                repeat(3) {
                    SkeletonEmailRow()
                    HorizontalDivider(
                        modifier = Modifier.padding(start = ListRowDimens.textEdge),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        } else {
            val focusManager = LocalFocusManager.current
            val toFocusRequester = remember { FocusRequester() }
            // A brand-new message starts at the To field; replies and drafts already have
            // recipients, so the user's next act there is reading or writing, not addressing.
            LaunchedEffect(Unit) {
                if (mode == ComposeMode.NEW) toFocusRequester.requestFocus()
            }

            val addressKeyboard = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next,
            )
            val nextField = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) })
            var bodyField by remember { mutableStateOf(TextFieldValue(state.body)) }
            // Values the editor has handed to the ViewModel but whose state echo may not have
            // arrived yet. A state value equal to one of these is an echo, not an external change.
            val emittedBodies = remember { ArrayDeque<String>() }
            // External body changes (prefill arriving, sender signature swap) replace the editor
            // text; ordinary typing echoes are ignored so fast typing never loses characters or
            // jumps the cursor to the end.
            LaunchedEffect(state.body) {
                val current = state.body
                val emittedIndex = emittedBodies.indexOf(current)
                if (emittedIndex >= 0) {
                    emittedBodies.removeAt(emittedIndex)
                } else if (bodyField.text != current) {
                    emittedBodies.clear()
                    bodyField = TextFieldValue(current, selection = TextRange(current.length))
                }
            }
            val applyFormatting: (RichTextAction) -> Unit = { action ->
                val result = RichTextEditing.apply(
                    action,
                    bodyField.text,
                    bodyField.selection.start,
                    bodyField.selection.end,
                )
                bodyField = TextFieldValue(result.text, TextRange(result.selectionStart, result.selectionEnd))
                emittedBodies.addLast(result.text)
                while (emittedBodies.size > 32) emittedBodies.removeFirst()
                viewModel.onBodyChanged(result.text)
            }

            // Capped and centered on wide windows - full-bleed single-line fields on a tablet
            // read as a stretched phone layout, not a composer.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    // The scaffold already pads for the system bars; only the keyboard's extra
                    // height is added, so the body shrinks to the space above it.
                    .consumeWindowInsets(paddingValues)
                    .imePadding(),
                contentAlignment = Alignment.TopCenter,
            ) {
            // Borderless rows split by hairline dividers — the mail-composer convention.
            // Outlined boxes around every field read as a settings form, not a message.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = FORM_MAX_WIDTH),
            ) {
                val errorText = state.errorMessage.asStringOrNull()
                if (errorText != null) {
                    ErrorBanner(errorText, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }

                if (state.fromAddress.isNotBlank()) {
                    FromRow(
                        fromAddress = state.fromAddress,
                        options = state.fromOptions,
                        selected = state.selectedFrom,
                        enabled = !state.sending,
                        onSelected = viewModel::onFromSelected,
                        senderMailboxes = state.senderMailboxes,
                        selectedMailboxId = state.selectedMailboxId,
                        onMailboxSelected = viewModel::onSenderMailboxSelected,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                ComposeFieldRow(
                    value = state.to,
                    onValueChange = viewModel::onToChanged,
                    prefixLabel = safeStringResource(Res.string.compose_to),
                    keyboardOptions = addressKeyboard,
                    keyboardActions = nextField,
                    trailing = if (!showCcBcc) {
                        {
                            TextButton(onClick = { showCcBcc = true }) { Text(safeStringResource(Res.string.compose_cc_bcc)) }
                        }
                    } else {
                        null
                    },
                    modifier = Modifier.focusRequester(toFocusRequester),
                    onFocusLost = viewModel::dismissSuggestions,
                )
                SuggestionList(state.suggestions.takeIf { state.suggestionsFor == ComposeField.TO }.orEmpty(), viewModel::onSuggestionPicked)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                if (showCcBcc) {
                    ComposeFieldRow(
                        value = state.cc,
                        onValueChange = viewModel::onCcChanged,
                        prefixLabel = safeStringResource(Res.string.compose_cc),
                        keyboardOptions = addressKeyboard,
                        keyboardActions = nextField,
                        onFocusLost = viewModel::dismissSuggestions,
                    )
                    SuggestionList(state.suggestions.takeIf { state.suggestionsFor == ComposeField.CC }.orEmpty(), viewModel::onSuggestionPicked)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ComposeFieldRow(
                        value = state.bcc,
                        onValueChange = viewModel::onBccChanged,
                        prefixLabel = safeStringResource(Res.string.compose_bcc),
                        keyboardOptions = addressKeyboard,
                        keyboardActions = nextField,
                        onFocusLost = viewModel::dismissSuggestions,
                    )
                    SuggestionList(state.suggestions.takeIf { state.suggestionsFor == ComposeField.BCC }.orEmpty(), viewModel::onSuggestionPicked)
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                ComposeFieldRow(
                    value = state.subject,
                    onValueChange = viewModel::onSubjectChanged,
                    placeholder = safeStringResource(Res.string.compose_subject),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = nextField,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                if (state.attachments.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        itemsIndexed(state.attachments) { index, attachment ->
                            InputChip(
                                selected = false,
                                onClick = { viewModel.removeAttachment(index) },
                                label = { Text("${attachment.filename} · ${formatFileSize(attachment.bytes.size.toLong())}") },
                                trailingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = safeStringResource(Res.string.compose_remove_attachment),
                                        modifier = Modifier.size(InputChipDefaults.IconSize),
                                    )
                                },
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                RichTextToolbar(
                    enabled = !state.sending,
                    onAction = applyFormatting,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                TextField(
                    value = bodyField,
                    onValueChange = { value ->
                        bodyField = value
                        if (value.text != state.body) {
                            emittedBodies.addLast(value.text)
                            while (emittedBodies.size > 32) emittedBodies.removeFirst()
                            viewModel.onBodyChanged(value.text)
                        }
                    },
                    placeholder = { Text(safeStringResource(Res.string.compose_body_placeholder)) },
                    colors = borderlessFieldColors(),
                    // Stops above the Send button, so its last line is never underneath it.
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(bottom = SEND_BUTTON_CLEARANCE),
                )
            }
            }
        }
    }
}

/** Formatting controls for the markdown-style body editor. Each button works on the current
 * selection (wrapping it, toggling a line prefix, or inserting a link). */
@Composable
private fun RichTextToolbar(
    enabled: Boolean,
    onAction: (RichTextAction) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FormatButton(
            Icons.Default.FormatBold,
            safeStringResource(Res.string.compose_format_bold),
            RichTextAction.BOLD,
            enabled,
            onAction,
        )
        FormatButton(
            Icons.Default.FormatItalic,
            safeStringResource(Res.string.compose_format_italic),
            RichTextAction.ITALIC,
            enabled,
            onAction,
        )
        FormatButton(
            Icons.AutoMirrored.Filled.FormatListBulleted,
            safeStringResource(Res.string.compose_format_bulleted_list),
            RichTextAction.BULLET_LIST,
            enabled,
            onAction,
        )
        FormatButton(
            Icons.Default.FormatQuote,
            safeStringResource(Res.string.compose_format_quote),
            RichTextAction.QUOTE,
            enabled,
            onAction,
        )
        FormatButton(
            Icons.Default.InsertLink,
            safeStringResource(Res.string.compose_format_insert_link),
            RichTextAction.LINK,
            enabled,
            onAction,
        )
    }
}

@Composable
private fun FormatButton(
    icon: ImageVector,
    description: String,
    action: RichTextAction,
    enabled: Boolean,
    onAction: (RichTextAction) -> Unit,
) {
    IconButton(onClick = { onAction(action) }, enabled = enabled) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(20.dp))
    }
}

/** One borderless single-line field row: an optional muted prefix label ("To"), the input, and
 * an optional trailing control - the shape every recipient/subject row shares. */
@Composable
private fun ComposeFieldRow(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    prefixLabel: String? = null,
    placeholder: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailing: (@Composable () -> Unit)? = null,
    /** Called when the field loses focus — lets recipient fields close their suggestion list. */
    onFocusLost: (() -> Unit)? = null,
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        prefix = prefixLabel?.let {
            {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(end = 12.dp),
                )
            }
        },
        placeholder = placeholder?.let { { Text(it) } },
        trailingIcon = trailing,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        colors = borderlessFieldColors(),
        modifier = modifier
            .fillMaxWidth()
            .let { base ->
                if (onFocusLost == null) base else base.onFocusChanged { focus -> if (!focus.isFocused) onFocusLost() }
            },
    )
}

@Composable
private fun borderlessFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    disabledContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
)

/** Fields stay readable up to roughly this width; past it a composer is just stretched. */
private val FORM_MAX_WIDTH = 720.dp

/** The Send button's 56dp height plus its 16dp margin: the body field keeps this much clear. */
private val SEND_BUTTON_CLEARANCE = 72.dp

/**
 * The composer's one primary action, labeled. While sending it stays put but stops responding and
 * swaps its icon for a small progress indicator, so a second tap can't send twice.
 */
@Composable
private fun SendButton(
    sending: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ExtendedFloatingActionButton(
        onClick = { if (!sending) onClick() },
        modifier = modifier.semantics { if (sending) disabled() },
        containerColor = if (sending) {
            MaterialTheme.colorScheme.surfaceContainerHigh
        } else {
            MaterialTheme.colorScheme.primaryContainer
        },
        contentColor = if (sending) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer
        },
        icon = {
            if (sending) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null)
            }
        },
        text = { Text(safeStringResource(Res.string.action_send)) },
    )
}

@Composable
private fun titleFor(mode: ComposeMode): String = when (mode) {
    ComposeMode.NEW -> safeStringResource(Res.string.compose_title_new)
    ComposeMode.REPLY -> safeStringResource(Res.string.compose_title_reply)
    ComposeMode.REPLY_ALL -> safeStringResource(Res.string.compose_title_reply_all)
    ComposeMode.FORWARD -> safeStringResource(Res.string.compose_title_forward)
    ComposeMode.EDIT_DRAFT -> safeStringResource(Res.string.compose_title_edit_draft)
}

/**
 * The read-only "From" row — or, when the mailbox has aliases, a row that opens a menu of the
 * addresses the message can go out from. The row is the whole tap target (48dp+), so the small
 * chevron never has to be hit on its own.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FromRow(
    fromAddress: String,
    options: List<String>,
    selected: String,
    enabled: Boolean,
    onSelected: (String) -> Unit,
    /** Set for the domain-wide composer: pick the mailbox itself, in a sheet. Empty for one mailbox. */
    senderMailboxes: List<SenderMailbox> = emptyList(),
    selectedMailboxId: String = "",
    onMailboxSelected: (String) -> Unit = {},
) {
    val pickFromMailboxes = senderMailboxes.isNotEmpty()
    val canChoose = pickFromMailboxes || options.size > 1
    var expanded by remember { mutableStateOf(false) }
    if (pickFromMailboxes && expanded) {
        // A sheet rather than a menu: every choice needs a name and an address, and a domain can
        // have several mailboxes each with aliases — a popup would truncate and crowd them.
        ModalBottomSheet(onDismissRequest = { expanded = false }) {
            Column(modifier = Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
                Text(
                    text = safeStringResource(Res.string.compose_send_from),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
                senderMailboxes.forEach { mailbox ->
                    val isCurrent = mailbox.id == selectedMailboxId
                    SenderChoiceRow(
                        title = mailbox.name,
                        subtitle = mailbox.email.takeIf { !it.equals(mailbox.name, ignoreCase = true) },
                        selected = isCurrent && selected.equals(mailbox.email, ignoreCase = true),
                        indent = false,
                        onClick = {
                            expanded = false
                            // The mailbox that is already open keeps its alias list: choosing it
                            // again means "back to its own address".
                            if (isCurrent) onSelected(mailbox.email) else onMailboxSelected(mailbox.id)
                        },
                    )
                    if (isCurrent) {
                        options.filterNot { it.equals(mailbox.email, ignoreCase = true) }.forEach { alias ->
                            SenderChoiceRow(
                                title = alias,
                                subtitle = null,
                                selected = alias.equals(selected, ignoreCase = true),
                                indent = true,
                                onClick = {
                                    expanded = false
                                    onSelected(alias)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (canChoose && enabled) Modifier.clickable { expanded = true } else Modifier)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = safeStringResource(Res.string.compose_from),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = fromAddress,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (canChoose) {
                Icon(
                    imageVector = Icons.Default.ArrowDropDown,
                    contentDescription = safeStringResource(Res.string.compose_choose_sender),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        DropdownMenu(expanded = expanded && !pickFromMailboxes, onDismissRequest = { expanded = false }) {
            options.forEach { address ->
                DropdownMenuItem(
                    text = { Text(address) },
                    trailingIcon = {
                        if (address.equals(selected, ignoreCase = true)) {
                            Icon(Icons.Default.Check, contentDescription = safeStringResource(Res.string.selected))
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelected(address)
                    },
                )
            }
        }
    }
}

/**
 * Contacts matching the address being typed, listed directly under its field. Each row is the
 * whole tap target (48dp+) and reuses the inbox's avatar so identities look the same everywhere.
 */
@Composable
private fun SuggestionList(contacts: List<Contact>, onPick: (Contact) -> Unit) {
    if (contacts.isEmpty()) return
    Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        contacts.forEach { contact ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { onPick(contact) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                InitialsAvatar(name = contact.address, modifier = Modifier.size(32.dp))
                Text(
                    text = contact.address,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** One choice in the "Send from" sheet; aliases sit indented under their mailbox. */
@Composable
private fun SenderChoiceRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    indent: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = if (indent) 56.dp else 24.dp, end = 24.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) Icon(Icons.Default.Check, contentDescription = safeStringResource(Res.string.selected))
    }
}
