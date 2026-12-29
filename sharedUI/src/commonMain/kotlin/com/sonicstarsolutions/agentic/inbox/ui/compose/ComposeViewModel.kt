package com.sonicstarsolutions.agentic.inbox.ui.compose

import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.compose_error_attach_missing
import agentic_inbox.sharedui.generated.resources.compose_error_each_attachment_too_large
import agentic_inbox.sharedui.generated.resources.compose_error_file_too_large
import agentic_inbox.sharedui.generated.resources.compose_error_nothing_to_share
import agentic_inbox.sharedui.generated.resources.compose_error_original_attach_failed
import agentic_inbox.sharedui.generated.resources.compose_error_recipient_required
import agentic_inbox.sharedui.generated.resources.compose_error_scheduled_total_too_large
import agentic_inbox.sharedui.generated.resources.compose_error_still_attaching
import agentic_inbox.sharedui.generated.resources.compose_error_total_too_large
import agentic_inbox.sharedui.generated.resources.error_failed_to_load
import agentic_inbox.sharedui.generated.resources.error_failed_to_save_outbox
import agentic_inbox.sharedui.generated.resources.error_failed_to_schedule
import agentic_inbox.sharedui.generated.resources.error_failed_to_send
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sonicstarsolutions.agentic.inbox.domain.model.ComposeAttachment
import com.sonicstarsolutions.agentic.inbox.ui.UiMessage
import com.sonicstarsolutions.agentic.inbox.ui.toUiMessage
import org.jetbrains.compose.resources.StringResource
import com.sonicstarsolutions.agentic.inbox.domain.model.ComposeEmailRequest
import com.sonicstarsolutions.agentic.inbox.domain.model.Contact
import com.sonicstarsolutions.agentic.inbox.domain.model.Draft
import com.sonicstarsolutions.agentic.inbox.domain.model.EmailDetail
import com.sonicstarsolutions.agentic.inbox.domain.model.OutboxKind
import com.sonicstarsolutions.agentic.inbox.domain.model.OutboxMessage
import com.sonicstarsolutions.agentic.inbox.domain.model.ScheduleKind
import com.sonicstarsolutions.agentic.inbox.domain.model.SharePayload
import com.sonicstarsolutions.agentic.inbox.domain.model.SystemFolders
import com.sonicstarsolutions.agentic.inbox.domain.model.displayName
import com.sonicstarsolutions.agentic.inbox.domain.usecase.DeleteDraftUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.DeleteEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.EnqueueOutboxMessageUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ForwardEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.isQueueableSendFailure
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ScheduleEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.SearchContactsUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetDraftUseCase
import com.sonicstarsolutions.agentic.inbox.domain.repository.LastSenderStore
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetMailboxUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetMailboxesUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetThreadUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ReadAttachmentUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ReplyEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.SaveDraftUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.SendEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.SyncDraftUseCase
import com.sonicstarsolutions.agentic.inbox.util.ComposeRichText
import com.sonicstarsolutions.agentic.inbox.util.EmailAddressUtils
import com.sonicstarsolutions.agentic.inbox.util.HtmlTextExtractor
import com.sonicstarsolutions.agentic.inbox.util.RecipientTokens
import com.sonicstarsolutions.agentic.inbox.util.SendLater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlin.time.Instant
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

enum class ComposeMode {
    NEW, REPLY, REPLY_ALL, FORWARD,

    /**
     * Resumes a draft that's a real row on the server (sitting in the `draft` folder — see
     * [com.sonicstarsolutions.agentic.inbox.domain.model.EmailDetail.inReplyTo]), reached from
     * ThreadScreen. Distinct from the app's own local-only Draft (Room) feature, which resumes via
     * [draftId] on the other modes instead.
     */
    EDIT_DRAFT,
}

data class ComposeUiState(
    val loading: Boolean = true,
    /** The sending mailbox's address, for the composer's read-only From row — in a
     * multi-mailbox app the sender identity shouldn't be a mystery. */
    val fromAddress: String = "",
    /** The addresses the message may be sent from — the mailbox, then its aliases. Empty until
     * the mailbox loads; the picker is only offered when there is more than one. */
    val fromOptions: List<String> = emptyList(),
    val selectedFrom: String = "",
    /** Composing from the domain-wide "All inboxes": the mailboxes the message can go out from.
     * Empty when the composer belongs to one mailbox. */
    val senderMailboxes: List<SenderMailbox> = emptyList(),
    val selectedMailboxId: String = "",
    /** Contacts matching the address being typed, shown under [suggestionsFor]. */
    val suggestions: List<Contact> = emptyList(),
    val suggestionsFor: ComposeField? = null,
    val to: String = "",
    val cc: String = "",
    val bcc: String = "",
    val subject: String = "",
    val body: String = "",
    val sending: Boolean = false,
    val errorMessage: UiMessage? = null,
    val sent: Boolean = false,
    /** True when the send failed offline/5xx and was saved to the Outbox instead of erroring. */
    val queued: Boolean = false,
    /** Files to send with this message. Not persisted with drafts (v1 limitation): a resumed
     * draft that silently lost its files would be worse than re-attaching. */
    val attachments: List<ComposeAttachment> = emptyList(),
    /** Non-null once this composer has a draft — either resumed from one or after its first
     * autosave. Drives whether the screen offers "Discard draft". */
    val draftId: String? = null,
    val discarded: Boolean = false,
)

/** One mailbox a message can be sent from, for the domain-wide composer's picker. */
data class SenderMailbox(val id: String, val email: String, val name: String)

@OptIn(ExperimentalUuidApi::class)
class ComposeViewModel(
    private val getMailbox: GetMailboxUseCase,
    private val getThread: GetThreadUseCase,
    private val sendEmailUseCase: SendEmailUseCase,
    private val replyEmailUseCase: ReplyEmailUseCase,
    private val forwardEmailUseCase: ForwardEmailUseCase,
    private val scheduleEmailUseCase: ScheduleEmailUseCase,
    private val searchContacts: SearchContactsUseCase,
    /** Server-side cleanup after an EDIT_DRAFT send — distinct from [deleteDraftUseCase], which
     * only ever touches this app's own local Room-backed drafts. */
    private val deleteEmailUseCase: DeleteEmailUseCase,
    private val saveDraftUseCase: SaveDraftUseCase,
    private val getDraftUseCase: GetDraftUseCase,
    private val deleteDraftUseCase: DeleteDraftUseCase,
    /** Queues a failed offline/5xx send; null in tests that do not exercise the Outbox. */
    private val enqueueOutbox: EnqueueOutboxMessageUseCase? = null,
    /** Pushes local drafts to the server; null in tests that only exercise local drafts. */
    private val syncDraft: SyncDraftUseCase? = null,
    private val getMailboxes: GetMailboxesUseCase,
    private val lastSenderStore: LastSenderStore,
    private val readAttachment: ReadAttachmentUseCase,
    /**
     * Outlives this ViewModel. Saving a draft happens exactly when the composer is going away, so
     * a [viewModelScope] job would be cancelled before it could write — the text the user typed
     * would be lost precisely in the case autosave exists to cover.
     */
    private val externalScope: CoroutineScope,
    private val mailboxId: String,
    private val mode: ComposeMode,
    private val emailId: String?,
    private val threadId: String?,
    private val draftId: String? = null,
    /** Non-null when composing from the domain-wide "All inboxes": [mailboxId] is then blank and
     * the sending mailbox is chosen from this domain's mailboxes. */
    private val domain: String? = null,
    /** Content shared from another app, applied as prefill once the sender is loaded. */
    private val sharedContent: SharePayload? = null,
    /** Loads the one-shot shared payload for a restored composer (reads secure storage off-main). */
    private val takeSharedContent: (suspend () -> SharePayload?)? = null,
    private val newDraftId: () -> String = { Uuid.random().toString() },
    private val newIdempotencyKey: () -> String = { Uuid.random().toString() },
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val prefillStrings: ComposePrefillStrings = ComposePrefillStrings.English,
) : ViewModel() {

    private val _state = MutableStateFlow(ComposeUiState(draftId = draftId))
    val state: StateFlow<ComposeUiState> = _state.asStateFlow()

    /** The mailbox the message goes out from. Fixed for one mailbox; chosen by the user in the domain-wide composer. */
    private var currentMailboxId: String = mailboxId
    private var fromEmail: String = ""
    private var fromName: String = ""
    private var aliases: List<String> = emptyList()
    private var suggestJob: Job? = null
    private var mailboxFromDisplay: String = ""
    private var signatureText: String? = null
    private var signatureHtml: String? = null
    private var autosaveJob: Job? = null

    /** True while a forward is still fetching the original's files — sending now would drop them. */
    private var fetchingOriginalFiles = false

    /** Set while loading an EDIT_DRAFT message — the id of the message *that draft* was replying
     * to (not the draft's own id), which is what actually decides the send path. Null means this
     * was a from-scratch compose saved as a draft, so sending falls back to a plain send. */
    private var editDraftInReplyTo: String? = null
    private var editDraftThreadId: String? = null

    /** True once this draft's id is known to exist on the server (updates use PUT). */
    private var serverDraftExists: Boolean = false

    /** Set synchronously when discard/send takes ownership of cleanup, so a queued save can't resurrect it. */
    private var draftAbandoned: Boolean = false

    /** Last draft revision timestamp; saves are strictly increasing even with a coarse clock. */
    private var lastDraftTimestamp: Long = 0L

    /** Only user edits mark the composer dirty. Prefilled reply/forward text doesn't, so opening
     * a reply and backing straight out leaves no draft behind. */
    private var dirty: Boolean = false

    companion object {
        /** Quiet period after the last keystroke before an autosave fires. Long enough that
         * ordinary typing doesn't hit the database on every character. */
        const val AUTOSAVE_DEBOUNCE_MILLIS: Long = 2_000

        /** Pause after the last keystroke before contacts are looked up — short, so the list
         * feels live, but long enough that fast typing makes one request, not one per letter. */
        const val SUGGEST_DEBOUNCE_MILLIS: Long = 250
        private const val SUGGESTION_LIMIT = 6

        /** Caps chosen for the transport: the whole message travels as one JSON body with
         * base64 (~4/3 inflation) to the Worker, and mail providers reject ~25MB anyway.
         * Refusing here beats timing out mid-send. */
        const val MAX_ATTACHMENT_BYTES: Int = 15 * 1024 * 1024
        const val MAX_TOTAL_ATTACHMENT_BYTES: Int = 25 * 1024 * 1024
    }

    init {
        viewModelScope.launch {
            if (domain != null && mailboxId.isBlank()) chooseSenderFor(domain)
            loadSender(currentMailboxId)
            // Opening a server draft from its thread uses the cached row only when it still has
            // offline edits to push; otherwise the server's current copy is loaded. A synced
            // draft opened by id is refreshed from the server for the same reason: so a newer
            // web/agent edit wins instead of being overwritten by the stale Room copy.
            val cachedId = draftId ?: emailId?.takeIf { mode == ComposeMode.EDIT_DRAFT }
            val cached = cachedId?.let { getDraftUseCase(it) }
                ?.takeIf { draftId != null || it.pendingSync }
            val resumed = cached?.let { refreshSyncedDraft(it) }
            if (resumed != null) {
                serverDraftExists = resumed.serverSynced
                lastDraftTimestamp = resumed.updatedAt
                if (mode == ComposeMode.EDIT_DRAFT) {
                    // Legacy rows stored the draft's own id as originalEmailId; that is never a
                    // real in-reply-to target.
                    editDraftInReplyTo = resumed.originalEmailId?.takeIf { it != resumed.id }
                    editDraftThreadId = resumed.threadId
                }
                _state.update {
                    it.copy(
                        loading = false,
                        to = resumed.to,
                        cc = resumed.cc,
                        bcc = resumed.bcc,
                        subject = resumed.subject,
                        body = editableBody(resumed.body),
                        draftId = resumed.id,
                        attachments = resumed.attachments,
                    )
                }
                if (resumed.pendingSync) {
                    syncDraft?.invoke(resumed)?.onSuccess { serverDraftExists = true }
                }
                // Drafts store their files now; only a draft from before that (attachments unknown,
                // not just empty) re-fetches a forward's originals.
                if (mode == ComposeMode.FORWARD && emailId != null && !resumed.attachmentsPersisted) {
                    getThread(currentMailboxId, emailId, threadId)
                        .onSuccess { messages -> messages.firstOrNull { it.id == emailId }?.let { attachFilesOf(it) } }
                        .onFailure {
                            _state.update {
                                it.copy(errorMessage = UiMessage.Resource(Res.string.compose_error_original_attach_failed))
                            }
                        }
                }
            } else {
                loadOriginalIfNeeded()
                val shared = sharedContent ?: takeSharedContent?.invoke()
                if (shared != null) applySharedContent(shared)
            }
        }
    }

    /**
     * A draft that is already synced and has no pending offline edits may have been changed on
     * the web or by the agent since the mobile copy was saved. Pull the server copy before
     * showing/editing it so the next autosave updates the newest text instead of overwriting it.
     * Offline or deleted-on-server keeps the cached row (a later save recreates it on 404).
     */
    private suspend fun refreshSyncedDraft(draft: Draft): Draft {
        if (!draft.serverSynced || draft.pendingSync || draft.syncConflict) return draft
        val remote = getThread(draft.mailboxId.ifBlank { currentMailboxId }, draft.id, null).getOrNull()
            ?.firstOrNull { it.id == draft.id }
            ?: return draft
        if (remote.folderId != SystemFolders.DRAFT) {
            // The id now belongs to a sent/moved message, not a draft. Keep the local copy and
            // mark it conflicted instead of overwriting it with that other message's content.
            val conflicted = draft.copy(pendingSync = false, syncConflict = true)
            saveDraftUseCase(conflicted)
            return conflicted
        }
        val refreshed = draft.copy(
            to = remote.recipient,
            cc = remote.cc.orEmpty(),
            bcc = remote.bcc.orEmpty(),
            subject = remote.subject,
            body = editableBody(remote.body ?: draft.body),
            originalEmailId = remote.inReplyTo?.takeIf { it != draft.id }
                ?: draft.originalEmailId?.takeIf { it != draft.id },
            threadId = remote.threadId ?: draft.threadId,
        )
        saveDraftUseCase(refreshed)
        return refreshed
    }

    /**
     * Puts shared text into the body, files into attachments and any read problems into the
     * error banner. Size limits come from [addAttachment] so a share gets exactly the same
     * per-file and total cap as the attachment picker.
     */
    private fun applySharedContent(shared: SharePayload) {
        val problems = shared.errors.mapTo(mutableListOf<UiMessage>()) { UiMessage.Text(it) }
        val subject = shared.subject?.trim().orEmpty()
        val sharedText = shared.text?.trim().orEmpty()
        if (subject.isNotEmpty() || sharedText.isNotEmpty()) {
            // Through edit(): shared content is the user's message already, so switching the
            // sender mailbox must keep it instead of replacing the body with a new signature.
            edit { state ->
                state.copy(
                    subject = subject.ifEmpty { state.subject },
                    body = if (sharedText.isNotEmpty()) {
                        val signature = if (!signatureText.isNullOrBlank()) "\n\n-- \n$signatureText" else ""
                        sharedText + signature
                    } else {
                        state.body
                    },
                )
            }
        }
        shared.files.forEach { file ->
            val before = _state.value.attachments.size
            addAttachment(file.filename, file.mimeType, file.bytes)
            if (_state.value.attachments.size == before) {
                // addAttachment records why it refused; keep it even if a later file clears the banner.
                _state.value.errorMessage?.let(problems::add)
            }
        }
        if (shared.hasNoContent && shared.errors.isEmpty()) {
            problems += UiMessage.Resource(Res.string.compose_error_nothing_to_share)
        }
        val distinct = problems.distinct()
        if (distinct.isNotEmpty()) {
            _state.update {
                it.copy(
                    errorMessage = if (distinct.size == 1) distinct.single() else UiMessage.Combined(distinct),
                )
            }
        }
    }

    /** Lists the domain's mailboxes as sender choices and picks the starting one. */
    private suspend fun chooseSenderFor(domain: String) {
        val mailboxes = getMailboxes().getOrNull().orEmpty()
            .filter { it.email.substringAfter('@').equals(domain, ignoreCase = true) }
            .sortedBy { it.email.lowercase() }
        currentMailboxId = ComposeFrom.defaultMailbox(mailboxes.map { it.id }, lastSenderStore.lastMailbox(domain)).orEmpty()
        _state.update {
            it.copy(
                senderMailboxes = mailboxes.map { m -> SenderMailbox(m.id, m.email, m.displayName) },
                selectedMailboxId = currentMailboxId,
            )
        }
    }

    /** Reads the sending mailbox's address, aliases and signature. Ignored if the user has since chosen another. */
    private suspend fun loadSender(forMailboxId: String) {
        getMailbox(forMailboxId).onSuccess { mailbox ->
            if (forMailboxId != currentMailboxId) return@onSuccess
            fromEmail = mailbox.email
            fromName = mailbox.displayName
            aliases = mailbox.aliases
            val fromDisplay = if (mailbox.fromName.isNullOrBlank()) mailbox.email else "${mailbox.fromName} <${mailbox.email}>"
            mailboxFromDisplay = fromDisplay
            _state.update {
                it.copy(
                    fromAddress = fromDisplay,
                    fromOptions = ComposeFrom.choices(mailbox.email, aliases),
                    selectedFrom = mailbox.email,
                )
            }
            val enabled = mailbox.signatureEnabled
            val html = mailbox.signatureHtml?.takeIf { enabled && it.isNotBlank() }
            val text = mailbox.signatureText?.takeIf { it.isNotBlank() }
                ?: html?.let { HtmlTextExtractor.toEditableText(it) }?.takeIf { it.isNotBlank() }
            signatureHtml = html
            signatureText = text.takeIf { enabled }
        }
    }

    /**
     * Switches the sending mailbox in the domain-wide composer. The message then goes out through
     * that mailbox, with its aliases and signature. An untouched body takes the new signature; text
     * the user has written is never rewritten.
     */
    fun onSenderMailboxSelected(mailboxId: String) {
        if (_state.value.senderMailboxes.none { it.id == mailboxId } || mailboxId == currentMailboxId) return
        currentMailboxId = mailboxId
        _state.update { it.copy(selectedMailboxId = mailboxId) }
        viewModelScope.launch {
            loadSender(mailboxId)
            if (!dirty && mailboxId == currentMailboxId) {
                val initialBody = if (!signatureText.isNullOrBlank()) "\n\n-- \n$signatureText" else ""
                _state.update { it.copy(body = initialBody) }
            }
        }
    }

    private suspend fun loadOriginalIfNeeded() {
        if (mode == ComposeMode.NEW || emailId == null) {
            val initialBody = if (!signatureText.isNullOrBlank()) "\n\n-- \n$signatureText" else ""
            _state.update { it.copy(loading = false, body = it.body.ifEmpty { initialBody }) }
            return
        }
        getThread(currentMailboxId, emailId, threadId)
            .onSuccess { messages ->
                // Reply/Forward/Reply-all all target the specific message the user acted from
                // (the one they had expanded in ThreadScreen) — falling back to the thread's
                // last message only if that id somehow isn't in the response.
                val original = messages.firstOrNull { it.id == emailId } ?: messages.lastOrNull()
                if (original == null) {
                    _state.update { it.copy(loading = false) }
                } else {
                    if (mode == ComposeMode.REPLY || mode == ComposeMode.REPLY_ALL || mode == ComposeMode.FORWARD) {
                        // Answer from the address the sender actually wrote to.
                        val addressedTo = EmailAddressUtils.parseAddressList(original.recipient) +
                            EmailAddressUtils.parseAddressList(original.cc.orEmpty())
                        val from = ComposeFrom.defaultFor(fromEmail, aliases, addressedTo)
                        _state.update { it.copy(selectedFrom = from, fromAddress = fromDisplayFor(from)) }
                    }
                    val prefillLabels = when (mode) {
                        ComposeMode.REPLY, ComposeMode.REPLY_ALL, ComposeMode.FORWARD -> prefillStrings.load()
                        ComposeMode.NEW, ComposeMode.EDIT_DRAFT -> ComposePrefillLabels.English
                    }
                    val fields = when (mode) {
                        ComposeMode.REPLY -> ComposePrefill.forReply(
                            original, replyAll = false, ownEmail = fromEmail, aliases = aliases,
                            signature = signatureText, labels = prefillLabels,
                        )
                        ComposeMode.REPLY_ALL -> ComposePrefill.forReply(
                            original, replyAll = true, ownEmail = fromEmail, aliases = aliases,
                            signature = signatureText, labels = prefillLabels,
                        )
                        ComposeMode.FORWARD -> ComposePrefill.forForward(
                            original, signature = signatureText, labels = prefillLabels,
                        )
                        ComposeMode.NEW -> PrefilledFields(to = "", cc = "", subject = "", body = if (!signatureText.isNullOrBlank()) "\n\n-- \n$signatureText" else "")
                        ComposeMode.EDIT_DRAFT -> {
                            // Continuing an existing draft, not deriving a fresh reply/forward - its
                            // own current fields are the whole message, not a starting point to
                            // quote or re-prefix. The body still converts to editable text: server
                            // drafts (the Worker's AI writes these) are HTML, and the composer is
                            // a plain TextField - raw markup would make the user edit angle brackets.
                            editDraftInReplyTo = original.inReplyTo?.takeIf { it != original.id }
                            editDraftThreadId = original.threadId ?: threadId
                            serverDraftExists = true
                            PrefilledFields(
                                to = original.recipient,
                                cc = original.cc.orEmpty(),
                                bcc = original.bcc.orEmpty(),
                                subject = original.subject,
                                body = editableBody(original.body.orEmpty()),
                            )
                        }
                    }
                    _state.update {
                        it.copy(
                            loading = false,
                            to = fields.to,
                            cc = fields.cc,
                            bcc = fields.bcc,
                            subject = fields.subject,
                            body = fields.body,
                            // An existing server draft keeps its own id while being edited, so
                            // autosave updates that same row instead of creating a second one.
                            draftId = if (mode == ComposeMode.EDIT_DRAFT) emailId else it.draftId,
                        )
                    }
                    if (mode == ComposeMode.FORWARD) attachFilesOf(original)
                }
            }
            .onFailure { t ->
                _state.update { it.copy(loading = false, errorMessage = t.toUiMessage(Res.string.error_failed_to_load)) }
            }
    }

    /** A forwarded message takes its files with it; each can still be removed before sending. */
    private suspend fun attachFilesOf(original: EmailDetail) {
        if (original.attachments.isEmpty()) return
        fetchingOriginalFiles = true
        val missing = mutableListOf<String>()
        original.attachments.forEach { file ->
            readAttachment(currentMailboxId, original.id, file)
                .onSuccess { bytes -> addAttachment(file.filename, file.mimetype, bytes) }
                .onFailure { missing += file.filename }
        }
        fetchingOriginalFiles = false
        if (missing.isNotEmpty()) {
            _state.update {
                it.copy(errorMessage = UiMessage.Resource(Res.string.compose_error_attach_missing, listOf(missing.joinToString())))
            }
        }
    }

    /** HTML bodies (server drafts, legacy autosaves of them) become editable plain text;
     * bodies that are already plain pass through byte-for-byte. */
    private fun editableBody(body: String): String =
        if (HtmlTextExtractor.containsHtml(body)) HtmlTextExtractor.toEditableText(body) else body

    // Attachments are saved with the draft (bytes included), so changing them marks the draft
    // dirty and schedules an autosave like any other edit.
    fun addAttachment(filename: String, mimeType: String, bytes: ByteArray) {
        if (bytes.size > MAX_ATTACHMENT_BYTES) {
            _state.update {
                it.copy(errorMessage = UiMessage.Resource(Res.string.compose_error_file_too_large, listOf(filename)))
            }
            return
        }
        // Same overflow-safe Long cap check as the schedule path; keep its per-file vs total message.
        val sizesWithNew = _state.value.attachments.map { it.bytes.size.toLong() } + bytes.size.toLong()
        scheduledAttachmentError(sizesWithNew)?.let { message ->
            // Keep the generic wording for immediate sends; only scheduling says "Scheduled".
            val immediate = when (message) {
                AttachmentLimitError.EACH_FILE_TOO_LARGE ->
                    UiMessage.Resource(Res.string.compose_error_each_attachment_too_large)
                AttachmentLimitError.SCHEDULED_TOTAL_TOO_LARGE ->
                    UiMessage.Resource(Res.string.compose_error_total_too_large)
            }
            _state.update { it.copy(errorMessage = immediate) }
            return
        }
        edit {
            it.copy(attachments = it.attachments + ComposeAttachment(filename, mimeType, bytes), errorMessage = null)
        }
    }

    fun removeAttachment(index: Int) {
        if (index !in _state.value.attachments.indices) return
        edit {
            it.copy(attachments = it.attachments.filterIndexed { i, _ -> i != index })
        }
    }

    fun onToChanged(value: String) {
        edit { it.copy(to = value, errorMessage = null) }
        requestSuggestions(ComposeField.TO, value)
    }
    fun onCcChanged(value: String) {
        edit { it.copy(cc = value) }
        requestSuggestions(ComposeField.CC, value)
    }
    fun onBccChanged(value: String) {
        edit { it.copy(bcc = value) }
        requestSuggestions(ComposeField.BCC, value)
    }
    fun onSubjectChanged(value: String) = edit { it.copy(subject = value) }

    private fun textOf(field: ComposeField): String = when (field) {
        ComposeField.TO -> _state.value.to
        ComposeField.CC -> _state.value.cc
        ComposeField.BCC -> _state.value.bcc
    }

    /**
     * Looks up contacts for the address being typed in [field], after a short pause. A lookup
     * that fails, or that comes back after the user has typed on, is dropped silently: suggestions
     * are a convenience and must never produce an error or show stale results.
     */
    private fun requestSuggestions(field: ComposeField, text: String) {
        suggestJob?.cancel()
        val word = RecipientTokens.current(text)
        if (word.isBlank()) {
            clearSuggestions()
            return
        }
        suggestJob = viewModelScope.launch {
            delay(SUGGEST_DEBOUNCE_MILLIS)
            searchContacts(currentMailboxId, word, SUGGESTION_LIMIT)
                .onSuccess { found ->
                    val now = textOf(field)
                    if (RecipientTokens.current(now) != word) return@onSuccess
                    val taken = (EmailAddressUtils.parseAddressList(now) + _state.value.fromOptions + fromEmail)
                        .map { it.lowercase() }
                        .toSet()
                    val list = found.filterNot { it.address.lowercase() in taken }
                    _state.update { it.copy(suggestions = list, suggestionsFor = field.takeIf { list.isNotEmpty() }) }
                }
                .onFailure { clearSuggestions() }
        }
    }

    private fun clearSuggestions() {
        _state.update { if (it.suggestions.isEmpty() && it.suggestionsFor == null) it else it.copy(suggestions = emptyList(), suggestionsFor = null) }
    }

    /** Completes the address being typed with [contact]. */
    fun onSuggestionPicked(contact: Contact) {
        val field = _state.value.suggestionsFor ?: return
        suggestJob?.cancel()
        val completed = RecipientTokens.replaceCurrent(textOf(field), contact.address)
        edit {
            when (field) {
                ComposeField.TO -> it.copy(to = completed, errorMessage = null)
                ComposeField.CC -> it.copy(cc = completed)
                ComposeField.BCC -> it.copy(bcc = completed)
            }.copy(suggestions = emptyList(), suggestionsFor = null)
        }
    }

    fun dismissSuggestions() {
        suggestJob?.cancel()
        clearSuggestions()
    }

    /** Picks which of the mailbox's addresses to send from; an address that isn't one of them is ignored. */
    fun onFromSelected(address: String) {
        val choice = _state.value.fromOptions.firstOrNull { it.equals(address, ignoreCase = true) } ?: return
        _state.update { it.copy(selectedFrom = choice, fromAddress = fromDisplayFor(choice)) }
    }

    /** The mailbox shows with its display name; an alias shows as just the address. */
    private fun fromDisplayFor(address: String): String =
if (address.equals(fromEmail, ignoreCase = true)) mailboxFromDisplay else address
    fun onBodyChanged(value: String) = edit { it.copy(body = value) }

    private fun edit(update: (ComposeUiState) -> ComposeUiState) {
        _state.update(update)
        dirty = true
        // The id is claimed here, on the first edit, rather than inside persistDraft: a debounced
        // autosave and a saveDraftNow racing each other would otherwise both see a null draftId
        // and mint one id each, leaving two rows in the Drafts folder for one message.
        if (_state.value.draftId == null) {
            draftAbandoned = false
            _state.update { it.copy(draftId = newDraftId()) }
        }
        scheduleAutosave()
    }

    private fun scheduleAutosave() {
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(AUTOSAVE_DEBOUNCE_MILLIS)
            persistDraft()
        }
    }

    /** Saves right now instead of waiting out the debounce — for when the composer is closing and
     * the coroutine that owns the pending autosave is about to go away with it. */
    fun saveDraftNow() {
        autosaveJob?.cancel()
        autosaveJob = null
        externalScope.launch { persistDraft() }
    }

    private suspend fun persistDraft() {
        if (!dirty || _state.value.discarded || _state.value.sent) return
        val current = _state.value
        // Non-null in practice: edit() claims the id, and dirty is only set there.
        val id = current.draftId ?: return
        val timestamp = maxOf(now(), lastDraftTimestamp + 1)
        val draft = Draft(
            id = id,
            mailboxId = currentMailboxId,
            to = current.to,
            cc = current.cc,
            bcc = current.bcc,
            subject = current.subject,
            body = current.body,
            mode = mode.name,
            originalEmailId = if (mode == ComposeMode.EDIT_DRAFT) editDraftInReplyTo else emailId,
            threadId = if (mode == ComposeMode.EDIT_DRAFT) editDraftThreadId ?: threadId else threadId,
            updatedAt = timestamp,
            attachments = current.attachments,
            attachmentsPersisted = true,
            serverSynced = serverDraftExists,
            pendingSync = true,
        )
        if (draft.isEmpty) {
            // Everything's been cleared out - drop the draft rather than keep an empty row.
            // Release the composer's draft id before awaiting cleanup so the next edit can claim
            // a fresh draft while a slow server DELETE finishes in the background.
            draftAbandoned = true
            serverDraftExists = false
            val abandonedId = current.draftId
            _state.update { it.copy(draftId = null) }
            abandonedId?.let { deleteDraftSafely(it) }
            return
        }
        lastDraftTimestamp = timestamp
        // Local save and network push share the sync mutex with delete. The save is dropped if
        // discard/send cleanup ran, or if the composer moved on to a newer draft id, while it was
        // waiting for its turn.
        val shouldSave = {
            !draftAbandoned &&
                _state.value.draftId == id &&
                !_state.value.discarded &&
                !_state.value.sent
        }
        val sync = syncDraft
        if (sync != null) {
            val result = sync.saveAndSync(draft, shouldSave)
            if (shouldSave()) {
                if (result.isSuccess) serverDraftExists = true
                _state.update { it.copy(draftId = id) }
            }
        } else if (shouldSave()) {
            saveDraftUseCase(draft)
            if (shouldSave()) {
                _state.update { it.copy(draftId = id) }
            } else {
                // The draft was cleared/replaced while the write was in flight; don't leave a
                // resurrected stale row behind.
                deleteDraftUseCase.deleteLocalOnly(id)
            }
        }
    }

    fun discardDraft() {
        autosaveJob?.cancel()
        autosaveJob = null
        val id = _state.value.draftId
        draftAbandoned = true
        _state.update { it.copy(discarded = true) }
        // Also external: discarding navigates away, taking viewModelScope with it.
        externalScope.launch {
            id?.let { deleteDraftSafely(it) }
        }
    }

    fun consumeError() = _state.update { it.copy(errorMessage = null) }

    fun send() {
        val toList = recipientsOrError() ?: return
        if (_state.value.sending || stillFetchingFiles()) return
        beginSending()
        viewModelScope.launch {
            val request = buildRequest(toList)
            // Reused if this attempt has to be queued, so a retry cannot deliver twice.
            val idempotencyKey = newIdempotencyKey()
            val result = when (mode) {
                ComposeMode.NEW -> sendEmailUseCase(currentMailboxId, request, idempotencyKey)
                ComposeMode.REPLY, ComposeMode.REPLY_ALL -> replyEmailUseCase(currentMailboxId, emailId!!, request, idempotencyKey)
                ComposeMode.FORWARD -> forwardEmailUseCase(currentMailboxId, emailId!!, request, idempotencyKey)
                // The draft's own inReplyTo (not emailId, which is the draft's own id) decides the
                // path - the server derives correct threading headers from whatever message that
                // id points to, matching workers/routes/reply-forward.ts in cloudflare/agentic-inbox.
                ComposeMode.EDIT_DRAFT -> editDraftInReplyTo
                    ?.let { originalEmailId -> replyEmailUseCase(currentMailboxId, originalEmailId, request, idempotencyKey) }
                    ?: sendEmailUseCase(currentMailboxId, request, idempotencyKey)
            }
            val failure = result.exceptionOrNull()
            if (failure != null && enqueueOutbox != null && failure.isQueueableSendFailure()) {
                val (kind, originalId) = when (mode) {
                    ComposeMode.NEW -> OutboxKind.SEND to null
                    ComposeMode.REPLY, ComposeMode.REPLY_ALL -> OutboxKind.REPLY to emailId
                    ComposeMode.FORWARD -> OutboxKind.FORWARD to emailId
                    ComposeMode.EDIT_DRAFT -> if (editDraftInReplyTo != null) OutboxKind.REPLY to editDraftInReplyTo else OutboxKind.SEND to null
                }
                var enqueueFailure: Throwable? = null
                val enqueued =
                    try {
                        enqueueOutbox(
                            OutboxMessage(
                                id = idempotencyKey,
                                mailboxId = currentMailboxId,
                                kind = kind,
                                originalEmailId = originalId,
                                request = request,
                                idempotencyKey = idempotencyKey,
                                createdAt = now(),
                                sourceDraftId = if (mode == ComposeMode.EDIT_DRAFT) emailId else null,
                                lastError = failure.message ?: failure::class.simpleName,
                            ),
                        )
                        true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        enqueueFailure = e
                        println("[Compose] outbox enqueue failed: ${e.message ?: e::class.simpleName}")
                        false
                    }
                if (enqueued) {
                    // The message now lives in the Outbox; its composer draft has served its purpose.
                    // Cleanup goes through the sync boundary so an in-flight or queued save can't
                    // recreate the draft. EDIT_DRAFT's server row is cleaned by the Outbox after
                    // send succeeds, so don't touch it when there was no local draft row.
                    draftAbandoned = true
                    _state.value.draftId?.let {
                        deleteDraftSafely(it, serverRowHandledElsewhere = mode == ComposeMode.EDIT_DRAFT)
                    }
                    serverDraftExists = false
                    if (domain != null && currentMailboxId.isNotBlank()) lastSenderStore.remember(domain, currentMailboxId)
                    _state.update { it.copy(sending = false, sent = true, queued = true, draftId = null) }
                    return@launch
                }
                enqueueFailure?.let { error ->
                    finishSending(Result.failure(error), failureFallback = Res.string.error_failed_to_save_outbox)
                    return@launch
                }
            }
            finishSending(result, failureFallback = Res.string.error_failed_to_send)
        }
    }

    /**
     * Queues the message to go out at [sendAt] instead of now. The server holds it and sends it
     * even if this device is off, so on success the composer closes exactly as it does after a
     * send. Attachments take the same send path as an immediate send and the server keeps their
     * bytes until the scheduled time.
     */
    fun scheduleSend(sendAt: Instant, now: Instant = Clock.System.now()) {
        val toList = recipientsOrError() ?: return
        if (_state.value.sending || stillFetchingFiles()) return
        // The composer refuses oversized files on add, but a draft saved before that cap (or
        // built with a different one) must still fail before the request leaves the device.
        scheduledAttachmentError(_state.value.attachments.map { it.bytes.size.toLong() })?.let { error ->
            val message = when (error) {
                AttachmentLimitError.EACH_FILE_TOO_LARGE ->
                    UiMessage.Resource(Res.string.compose_error_each_attachment_too_large)
                AttachmentLimitError.SCHEDULED_TOTAL_TOO_LARGE ->
                    UiMessage.Resource(Res.string.compose_error_scheduled_total_too_large)
            }
            _state.update { it.copy(errorMessage = message) }
            return
        }
        SendLater.problemWith(sendAt, now)?.let { problem ->
            _state.update { it.copy(errorMessage = problem.toUiMessage()) }
            return
        }
        beginSending()
        viewModelScope.launch {
            val request = buildRequest(toList)
            // The same rule as send(): an edited reply-draft is a reply, anything else a compose.
            val (kind, originalId) = when (mode) {
                ComposeMode.REPLY, ComposeMode.REPLY_ALL -> ScheduleKind.REPLY to emailId
                ComposeMode.EDIT_DRAFT -> editDraftInReplyTo?.let { ScheduleKind.REPLY to it } ?: (ScheduleKind.COMPOSE to null)
                ComposeMode.NEW, ComposeMode.FORWARD -> ScheduleKind.COMPOSE to null
            }
            finishSending(scheduleEmailUseCase(currentMailboxId, request, kind, originalId, sendAt), failureFallback = Res.string.error_failed_to_schedule)
        }
    }

    private fun stillFetchingFiles(): Boolean {
        if (fetchingOriginalFiles) {
            _state.update { it.copy(errorMessage = UiMessage.Resource(Res.string.compose_error_still_attaching)) }
        }
        return fetchingOriginalFiles
    }

    /** The parsed To list, or null after flagging that there isn't one. */
    private fun recipientsOrError(): List<String>? {
        val toList = EmailAddressUtils.parseAddressList(_state.value.to)
        if (toList.isEmpty()) {
            _state.update { it.copy(errorMessage = UiMessage.Resource(Res.string.compose_error_recipient_required)) }
            return null
        }
        return toList
    }

    private fun beginSending() {
        autosaveJob?.cancel()
        autosaveJob = null
        _state.update { it.copy(sending = true, errorMessage = null) }
    }

    /**
     * Removes a draft through the sync boundary when present, passing the mailbox so cleanup can
     * still delete a server row when the local row was already dropped. Tests without a sync use
     * case fall back to local delete plus the explicit email delete for EDIT_DRAFT. Failures are
     * logged instead of crashing the composer.
     */
    private suspend fun deleteDraftSafely(id: String, serverRowHandledElsewhere: Boolean = false) {
        try {
            if (serverRowHandledElsewhere) {
                deleteDraftUseCase.deleteLocalOnly(id)
            } else if (syncDraft != null) {
                deleteDraftUseCase(id, currentMailboxId)
            } else {
                deleteDraftUseCase(id)
                if (mode == ComposeMode.EDIT_DRAFT) deleteEmailUseCase(currentMailboxId, id)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            println("[Compose] draft cleanup failed: ${e.message ?: e::class.simpleName}")
        }
    }

    private fun buildRequest(toList: List<String>): ComposeEmailRequest {
        val source = _state.value.body
        return ComposeEmailRequest(
            fromEmail = _state.value.selectedFrom.ifBlank { fromEmail },
            fromName = fromName,
            to = toList,
            cc = EmailAddressUtils.parseAddressList(_state.value.cc),
            bcc = EmailAddressUtils.parseAddressList(_state.value.bcc),
            subject = _state.value.subject.trim(),
            body = ComposeRichText.toPlainText(source),
            htmlBody = ComposeRichText.toHtml(source, signatureHtml = signatureHtml, signatureText = signatureText),
            attachments = _state.value.attachments,
        )
    }

    private suspend fun finishSending(result: Result<Unit>, failureFallback: StringResource) {
        val draftOwnId = _state.value.draftId ?: if (mode == ComposeMode.EDIT_DRAFT) emailId else null
        result
            .onSuccess {
                // The message is out (or queued); its draft has served its purpose. A send that
                // failed keeps the draft, so nothing the user wrote is lost. Cleanup goes through
                // the draft sync boundary so an in-flight or queued save can't recreate the draft.
                draftAbandoned = true
                if (draftOwnId != null) {
                    deleteDraftSafely(draftOwnId)
                }
                // Next time, All inboxes starts from the mailbox that was just used.
                if (domain != null && currentMailboxId.isNotBlank()) lastSenderStore.remember(domain, currentMailboxId)
                serverDraftExists = false
                _state.update { it.copy(sending = false, sent = true, draftId = null) }
            }
            .onFailure { t ->
                _state.update { it.copy(sending = false, errorMessage = t.toUiMessage(failureFallback)) }
            }
    }
}

/** The recipient fields that offer contact suggestions. */
enum class ComposeField { TO, CC, BCC }

/** Which attachment cap a size check tripped; resolved to localized copy by the callers. */
internal enum class AttachmentLimitError {
    EACH_FILE_TOO_LARGE,
    SCHEDULED_TOTAL_TOO_LARGE,
}

/**
 * Validation before scheduling attachments. Uses Long sizes and a subtraction comparison so a
 * large list of files cannot overflow the total-size check and slip past the cap.
 */
internal fun scheduledAttachmentError(attachmentSizes: List<Long>): AttachmentLimitError? {
    if (attachmentSizes.any { it > ComposeViewModel.MAX_ATTACHMENT_BYTES.toLong() }) {
        return AttachmentLimitError.EACH_FILE_TOO_LARGE
    }
    val cap = ComposeViewModel.MAX_TOTAL_ATTACHMENT_BYTES.toLong()
    var total = 0L
    for (size in attachmentSizes) {
        // Check against the remaining room instead of summing first, which is overflow-safe.
        if (size > cap - total) return AttachmentLimitError.SCHEDULED_TOTAL_TOO_LARGE
        total += size
    }
    return null
}
