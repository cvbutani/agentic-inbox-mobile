package com.sonicstarsolutions.agentic.inbox.ui.inbox

import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.error_failed_to_load
import agentic_inbox.sharedui.generated.resources.error_failed_to_load_more
import agentic_inbox.sharedui.generated.resources.error_failed_to_refresh
import agentic_inbox.sharedui.generated.resources.error_failed_to_update_star
import agentic_inbox.sharedui.generated.resources.failed_to_update_emails
import agentic_inbox.sharedui.generated.resources.inbox_error_archive
import agentic_inbox.sharedui.generated.resources.inbox_error_conversation_update
import agentic_inbox.sharedui.generated.resources.inbox_error_delete
import agentic_inbox.sharedui.generated.resources.inbox_error_create_label
import agentic_inbox.sharedui.generated.resources.inbox_error_delete_label
import agentic_inbox.sharedui.generated.resources.inbox_error_update_label
import agentic_inbox.sharedui.generated.resources.inbox_folder_error_create
import agentic_inbox.sharedui.generated.resources.inbox_folder_error_delete
import agentic_inbox.sharedui.generated.resources.inbox_folder_error_rename
import agentic_inbox.sharedui.generated.resources.inbox_folder_error_required
import agentic_inbox.sharedui.generated.resources.inbox_folder_error_system_delete
import agentic_inbox.sharedui.generated.resources.inbox_folder_error_system_rename
import agentic_inbox.sharedui.generated.resources.inbox_label_name_required
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sonicstarsolutions.agentic.inbox.ui.UiMessage
import com.sonicstarsolutions.agentic.inbox.ui.toUiMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import com.sonicstarsolutions.agentic.inbox.domain.model.BulkAction
import com.sonicstarsolutions.agentic.inbox.domain.model.BulkOutcome
import com.sonicstarsolutions.agentic.inbox.domain.model.Draft
import com.sonicstarsolutions.agentic.inbox.domain.model.EmailSummary
import com.sonicstarsolutions.agentic.inbox.domain.model.EmailPage
import com.sonicstarsolutions.agentic.inbox.domain.model.Folder
import com.sonicstarsolutions.agentic.inbox.domain.model.Label
import com.sonicstarsolutions.agentic.inbox.domain.model.isConversation
import com.sonicstarsolutions.agentic.inbox.domain.model.LiveScope
import com.sonicstarsolutions.agentic.inbox.domain.model.OutboxMessage
import com.sonicstarsolutions.agentic.inbox.domain.model.SystemFolders
import com.sonicstarsolutions.agentic.inbox.domain.usecase.BulkUpdateEmailsUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.DeleteOutboxMessageUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ObserveOutboxUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ProcessOutboxUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.CreateFolderUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.CreateLabelUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.DeleteLabelUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetEmailsByLabelUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetLabelsUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.UpdateLabelUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.DeleteDraftUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetDomainEmailsUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetDomainFoldersUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ObserveDomainLiveUpdatesUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.DeleteEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.DeleteFolderUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetEmailsUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetFoldersUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.MarkInboxSeenUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.MoveEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ObserveDraftsUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ObserveLiveUpdatesUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.RenameFolderUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.SetEmailStarredUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.SyncDraftUseCase
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** An email swiped away but not yet archived or deleted server-side — held for
 * [InboxViewModel.UNDO_WINDOW_MILLIS] so "Undo" can put it back at [originalIndex] without the
 * action ever having reached the server. [archive] tells Archive apart from Delete when it commits. */
data class PendingDelete(
    val email: EmailSummary,
    val originalIndex: Int,
    val archive: Boolean = false,
)

data class InboxUiState(
    val loading: Boolean = false,
    val refreshing: Boolean = false,
    val emails: List<EmailSummary> = emptyList(),
    val totalCount: Int = 0,
    val page: Int = 1,
    val errorMessage: UiMessage? = null,
    val currentMailboxName: String = "Inbox",
    val folders: List<Folder> = SystemFolders.defaults,
    val currentFolder: Folder = SystemFolders.defaults.first { it.id == SystemFolders.INBOX },
    val creatingFolder: Boolean = false,
    val folderActionError: UiMessage? = null,
    val folderCreated: Boolean = false,
    val renamingFolder: Boolean = false,
    val folderRenamed: Boolean = false,
    val deletingFolder: Boolean = false,
    val folderDeleted: Boolean = false,
    val selectionMode: Boolean = false,
    val selectedEmailIds: Set<String> = emptySet(),
    val labels: List<Label> = emptyList(),
    /** When set, the list shows this label's emails (across folders) instead of [currentFolder]. */
    val currentLabel: Label? = null,
    val labelActionError: UiMessage? = null,
    /** Pulses true when a create/edit succeeded so the dialog can close (same pattern as folderCreated). */
    val labelSaved: Boolean = false,
    /** A swiped row waiting for the user to confirm its delete. */
    val confirmingDelete: EmailSummary? = null,
    val pendingDelete: PendingDelete? = null,
    /** Locally saved drafts for this mailbox. Always observed, but only surfaced in the Drafts
     * folder - see [showingDrafts]. */
    val drafts: List<Draft> = emptyList(),
    /** Sends waiting locally to go out; shown as the Outbox pseudo-folder. */
    val outbox: List<OutboxMessage> = emptyList(),
    /** Set when this list is the domain-wide "All inboxes" view rather than one mailbox. */
    val domain: String? = null,
    /** Domain-wide lists page by cursor, not page number: where the next page starts, or null
     * when the last page has been loaded. */
    val nextCursor: String? = null,
    /** Local filter: show only unread rows of what is loaded. Never changes what is fetched. */
    val unreadOnly: Boolean = false,
    /** Local filter: show only rows carrying this label, within the folder being listed. */
    val labelFilter: Label? = null,
) {
    /** True while either local filter hides rows. */
    val filtering: Boolean get() = unreadOnly || labelFilter != null

    /** [emails] after the local filters - what the list actually draws. In the Drafts folder,
     * server rows whose id matches a local draft are hidden because the local row is the same
     * draft (the Room copy is what carries offline edits and resumes the composer). */
    val visibleEmails: List<EmailSummary>
        get() {
            val base = if (!filtering) emails else emails.filter { email ->
                (!unreadOnly || email.isUnread()) && (labelFilter == null || email.labels.any { it.id == labelFilter.id })
            }
            if (!showingDrafts || drafts.isEmpty()) return base
            val localIds = drafts.mapTo(mutableSetOf()) { it.id }
            return base.filterNot { it.id in localIds }
        }

    /** In the Drafts folder the list shows local drafts above whatever the server reports for
     * that folder; the server rows for the same ids are filtered out of [visibleEmails]. */
    val showingDrafts: Boolean
        get() = currentFolder.id == SystemFolders.DRAFT

    /** True while the list shows the local Outbox of queued sends. */
    val showingOutbox: Boolean
        get() = currentLabel == null && currentFolder.id == SystemFolders.OUTBOX

    /** Folders plus the client-only Outbox row when there is something queued. */
    val displayFolders: List<Folder>
        get() {
            if (domain != null || outbox.isEmpty()) return folders
            val outboxFolder = Folder(id = SystemFolders.OUTBOX, name = "Outbox", unreadCount = outbox.size, isSystem = true)
            val draftIndex = folders.indexOfFirst { it.id == SystemFolders.DRAFT }
            if (draftIndex < 0) return listOf(outboxFolder) + folders
            return folders.toMutableList().apply { add(draftIndex + 1, outboxFolder) }
        }

    /** How many of the selected emails carry [labelId]: drives the tri-state box in the label picker. */
    fun labelCheck(labelId: String): LabelCheck {
        val selected = emails.filter { it.id in selectedEmailIds }
        val carrying = selected.count { email -> email.labels.any { it.id == labelId } }
        return when {
            carrying == 0 -> LabelCheck.NONE
            carrying == selected.size -> LabelCheck.ALL
            else -> LabelCheck.SOME
        }
    }
}

/** Whether none, some or all of the selected emails carry a label. */
enum class LabelCheck { NONE, SOME, ALL }

class InboxViewModel(
    private val getEmails: GetEmailsUseCase,
    private val getFolders: GetFoldersUseCase,
    private val createFolderUseCase: CreateFolderUseCase,
    private val renameFolderUseCase: RenameFolderUseCase,
    private val deleteFolderUseCase: DeleteFolderUseCase,
    private val setEmailStarredUseCase: SetEmailStarredUseCase,
    private val moveEmailUseCase: MoveEmailUseCase,
    private val deleteEmailUseCase: DeleteEmailUseCase,
    private val bulkUpdateEmails: BulkUpdateEmailsUseCase,
    private val getEmailsByLabel: GetEmailsByLabelUseCase,
    private val getLabels: GetLabelsUseCase,
    private val createLabelUseCase: CreateLabelUseCase,
    private val updateLabelUseCase: UpdateLabelUseCase,
    private val deleteLabelUseCase: DeleteLabelUseCase,
    private val observeLiveUpdates: ObserveLiveUpdatesUseCase,
    private val observeDraftsUseCase: ObserveDraftsUseCase,
    private val deleteDraftUseCase: DeleteDraftUseCase,
    private val observeOutbox: ObserveOutboxUseCase? = null,
    private val processOutbox: ProcessOutboxUseCase? = null,
    private val deleteOutbox: DeleteOutboxMessageUseCase? = null,
    /** Retries drafts whose autosave happened offline; null in local-only tests. */
    private val syncPendingDrafts: SyncDraftUseCase? = null,
    private val getDomainEmails: GetDomainEmailsUseCase,
    private val getDomainFolders: GetDomainFoldersUseCase,
    private val observeDomainLiveUpdates: ObserveDomainLiveUpdatesUseCase,
    private val markInboxSeen: MarkInboxSeenUseCase,
    /**
     * Outlives this ViewModel. A staged delete has already been reported to the user as done, so
     * its commit must not be cancelled just because the screen went away inside the undo
     * window — on [viewModelScope] the row would quietly come back on the next load.
     */
    private val externalScope: CoroutineScope,
    /** The mailbox this screen shows. Blank in the domain-wide view, where every row names its own. */
    private val mailboxId: String,
    private val mailboxName: String = "Inbox",
    /** Non-null for the domain-wide "All inboxes" view: the list, counts and live updates then
     * span every mailbox on this domain, and each action goes to the mailbox the row is in. */
    private val domain: String? = null,
) : ViewModel() {

    private val _state = MutableStateFlow(InboxUiState(currentMailboxName = mailboxName, domain = domain))

    /** Where an action on [email] must go: its own mailbox, which in a single-mailbox list is this one. */
    private fun mailboxOf(email: EmailSummary): String = email.mailboxId.ifBlank { mailboxId }
    val state: StateFlow<InboxUiState> = _state.asStateFlow()

    private var pendingDeleteJob: Job? = null

    init {
        loadFirstPage()
        loadFolders()
        loadLabels()
        observeDrafts()
        observeOutboxMessages()
        syncDrafts()
    }

    private fun observeOutboxMessages() {
        if (domain != null) return
        val observe = observeOutbox ?: return
        viewModelScope.launch {
            observe(mailboxId).collect { list ->
                _state.update { it.copy(outbox = list) }
                // The pseudo-folder disappears with its last item; return to Inbox if it was open.
                if (list.isEmpty() && _state.value.currentFolder.id == SystemFolders.OUTBOX) {
                    selectFolder(SystemFolders.defaults.first { it.id == SystemFolders.INBOX })
                }
            }
        }
    }

    /**
     * Pushes draft edits queued while offline across every mailbox, including while browsing the
     * merged All inboxes view. Safe to call often: failures stay queued.
     */
    private fun syncDrafts() {
        val sync = syncPendingDrafts ?: return
        viewModelScope.launch { sync.syncAllPending() }
    }

    /** [requestPage], and when it is the top of the Inbox, record that the user has now seen it. */
    private suspend fun fetchPage(page: Int): Result<EmailPage> {
        val isTopOfInbox = page == 1 &&
            _state.value.currentLabel == null &&
            _state.value.currentFolder.id == SystemFolders.INBOX
        val result = requestPage(page)
        if (isTopOfInbox) result.onSuccess { markInboxSeen(mailboxId, it.emails) }
        return result
    }

    /** One page of whatever the list is showing: the open label's emails, else the current folder's. */
    private suspend fun requestPage(page: Int): Result<EmailPage> {
        domain?.let { domain ->
            // Page 1 is always the start; after that the server's cursor says where to continue.
            val cursor = if (page == 1) null else _state.value.nextCursor
            return getDomainEmails(domain, _state.value.currentFolder.id, cursor, PAGE_SIZE)
        }
        val label = _state.value.currentLabel
        return if (label != null) {
            getEmailsByLabel(mailboxId, label.id, page = page, limit = PAGE_SIZE)
        } else {
            getEmails(mailboxId, folder = _state.value.currentFolder.id, page = page, limit = PAGE_SIZE)
        }
    }

    /** Collected for the ViewModel's whole life, not just while the Drafts folder is open, so
     * switching to it shows what's there immediately. */
    private fun observeDrafts() {
        // Local drafts are kept per mailbox; the domain-wide Drafts folder shows only the server's.
        if (domain != null) return
        viewModelScope.launch {
            observeDraftsUseCase(mailboxId).collect { list -> _state.update { it.copy(drafts = list) } }
        }
    }

    fun deleteDraft(draftId: String) {
        viewModelScope.launch { deleteDraftUseCase(draftId) }
    }

    /** Attempts one queued message immediately (the Retry button in the Outbox). */
    fun retryOutbox(message: OutboxMessage) {
        val process = processOutbox ?: return
        viewModelScope.launch {
            try {
                val result = process.send(message)
                if (result.isFailure) {
                    val failure = result.exceptionOrNull()
                    _state.update { it.copy(errorMessage = UiMessage.Text(failure?.message ?: failure?.let { it::class.simpleName } ?: "Retry failed")) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(errorMessage = UiMessage.Text(e.message ?: e::class.simpleName ?: "Retry failed")) }
            }
        }
    }

    /** Deletes a queued send without ever attempting it. */
    fun deleteOutbox(message: OutboxMessage) {
        val remove = deleteOutbox ?: return
        viewModelScope.launch {
            try {
                remove(message.id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(errorMessage = UiMessage.Text(e.message ?: e::class.simpleName ?: "Failed to delete queued message")) }
            }
        }
    }

    companion object {
        /**
         * How long "Undo" stays available after a swipe-delete. Deliberately longer than the
         * Snackbar's own `SnackbarDuration.Short` (~4s): if the two expired together, a tap on
         * Undo in the Snackbar's last moments could land after the delete had already been sent,
         * and the row the user just rescued would vanish anyway.
         */
        const val UNDO_WINDOW_MILLIS: Long = 6_000

        private const val PAGE_SIZE = 50

        /** Rows a filtered list should hold before it stops fetching more pages on its own. */
        private const val FILTERED_MIN_ROWS = 15

        /** Notices tend to arrive in bursts (a bulk action touches many rows); one reload per burst. */
        const val LIVE_DEBOUNCE_MILLIS: Long = 400
    }

    fun loadFirstPage() {
        _state.update { it.copy(loading = true, errorMessage = null) }
        viewModelScope.launch {
            fetchPage(page = 1)
                .onSuccess { page ->
                    _state.update { it.copy(loading = false, emails = page.emails, totalCount = page.totalCount, nextCursor = page.nextCursor, page = 1) }
                    fillFilteredList()
                }
                .onFailure { t ->
                    _state.update { it.copy(loading = false, errorMessage = t.toUiMessage(Res.string.error_failed_to_load)) }
                }
        }
    }

    private fun loadFolders() {
        viewModelScope.launch {
            // Failure is non-fatal: the initial state already seeds the system-folder defaults,
            // so the drawer still works — it just won't have unread counts or custom folders yet.
            val result = domain?.let { getDomainFolders(it) } ?: getFolders(mailboxId)
            result.onSuccess { list ->
                _state.update { current ->
                    val stillSelected = list.firstOrNull { it.id == current.currentFolder.id } ?: current.currentFolder
                    current.copy(folders = list, currentFolder = stillSelected)
                }
            }
        }
    }

    fun onRefresh() {
        if (_state.value.refreshing) return
        // The Outbox is client-only: refresh retries queued sends, never a server folder fetch.
        if (_state.value.showingOutbox) {
            val process = processOutbox
            _state.update { it.copy(refreshing = true, errorMessage = null) }
            viewModelScope.launch {
                try {
                    process?.processAll()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _state.update { it.copy(errorMessage = UiMessage.Text(e.message ?: e::class.simpleName.toString())) }
                } finally {
                    _state.update { it.copy(refreshing = false) }
                }
            }
            return
        }
        // A reload would otherwise bring a swiped-away row straight back from the server.
        commitPendingDelete()
        processOutbox?.let { process ->
            viewModelScope.launch {
                try {
                    process.processAll()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _state.update { it.copy(errorMessage = UiMessage.Text(e.message ?: e::class.simpleName.toString())) }
                }
            }
        }
        syncDrafts()
        _state.update { it.copy(refreshing = true, errorMessage = null) }
        // The drawer's counts are as stale as the list is, so a refresh reloads both.
        loadFolders()
        loadLabels()
        viewModelScope.launch {
            fetchPage(page = 1)
                .onSuccess { page ->
                    _state.update { it.copy(refreshing = false, emails = page.emails, totalCount = page.totalCount, nextCursor = page.nextCursor, page = 1) }
                    fillFilteredList()
                }
                .onFailure { t ->
                    _state.update { it.copy(refreshing = false, errorMessage = t.toUiMessage(Res.string.error_failed_to_refresh)) }
                }
        }
    }

    fun loadMore() {
        val currentState = _state.value
        val exhausted = if (domain != null) currentState.nextCursor == null else currentState.emails.size >= currentState.totalCount
        if (currentState.loading || exhausted) return
        val nextPage = currentState.page + 1
        _state.update { it.copy(loading = true, errorMessage = null) }
        viewModelScope.launch {
            fetchPage(page = nextPage)
                .onSuccess { page ->
                    _state.update { it.copy(loading = false, emails = (it.emails + page.emails).distinctBy { e -> e.mailboxId to e.id }, totalCount = page.totalCount, nextCursor = page.nextCursor, page = nextPage) }
                    fillFilteredList()
                }
                .onFailure { t ->
                    _state.update { it.copy(loading = false, errorMessage = t.toUiMessage(Res.string.error_failed_to_load_more)) }
                }
        }
    }

    // --- local filters ------------------------------------------------------------------------

    /** Hides read rows among those already loaded. */
    fun setUnreadOnly(enabled: Boolean) {
        _state.update { it.copy(unreadOnly = enabled) }
        fillFilteredList()
    }

    /** Narrows the listed folder to rows carrying [label]; null shows them all again. */
    fun setLabelFilter(label: Label?) {
        _state.update { it.copy(labelFilter = label) }
        fillFilteredList()
    }

    /**
     * A local filter can leave a nearly empty screen while more pages wait on the server, and an
     * empty list never scrolls far enough to ask for them — so keep fetching until the filtered
     * list has a screenful or the server has nothing left.
     */
    private fun fillFilteredList() {
        val current = _state.value
        if (current.filtering && current.visibleEmails.size < FILTERED_MIN_ROWS) loadMore()
    }

    fun selectFolder(folder: Folder) {
        if (folder.id == _state.value.currentFolder.id && _state.value.currentLabel == null) return
        commitPendingDelete()
        if (folder.id == SystemFolders.OUTBOX) {
            // Client-only folder: its rows come from Room, never the network.
            _state.update {
                it.copy(
                    currentFolder = folder,
                    currentLabel = null,
                    emails = emptyList(),
                    totalCount = it.outbox.size,
                    page = 1,
                    loading = false,
                    errorMessage = null,
                    selectionMode = false,
                    selectedEmailIds = emptySet(),
                )
            }
            return
        }
        _state.update {
            it.copy(
                currentFolder = folder,
                currentLabel = null,
                emails = emptyList(),
                totalCount = 0,
                page = 1,
                loading = true,
                errorMessage = null,
            )
        }
        loadFolders()
        viewModelScope.launch {
            fetchPage(page = 1)
                .onSuccess { page ->
                    _state.update { it.copy(loading = false, emails = page.emails, totalCount = page.totalCount, nextCursor = page.nextCursor, page = 1) }
                    fillFilteredList()
                }
                .onFailure { t ->
                    _state.update { it.copy(loading = false, errorMessage = t.toUiMessage(Res.string.error_failed_to_load)) }
                }
        }
    }

    fun createFolder(name: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) {
            _state.update { it.copy(folderActionError = UiMessage.Resource(Res.string.inbox_folder_error_required)) }
            return
        }
        if (_state.value.creatingFolder) return
        _state.update { it.copy(creatingFolder = true, folderActionError = null) }
        viewModelScope.launch {
            createFolderUseCase(mailboxId, trimmed)
                .onSuccess { folder ->
                    _state.update { it.copy(creatingFolder = false, folders = it.folders + folder, folderCreated = true) }
                }
                .onFailure { t ->
                    _state.update {
                        it.copy(creatingFolder = false, folderActionError = t.toUiMessage(Res.string.inbox_folder_error_create))
                    }
                }
        }
    }

    fun consumeFolderCreated() {
        _state.update { it.copy(folderCreated = false) }
    }

    fun consumeFolderActionError() {
        _state.update { it.copy(folderActionError = null) }
    }

    fun renameFolder(folder: Folder, name: String) {
        if (folder.isSystem) {
            _state.update { it.copy(folderActionError = UiMessage.Resource(Res.string.inbox_folder_error_system_rename)) }
            return
        }
        val trimmed = name.trim()
        if (trimmed.isBlank()) {
            _state.update { it.copy(folderActionError = UiMessage.Resource(Res.string.inbox_folder_error_required)) }
            return
        }
        if (_state.value.renamingFolder) return
        _state.update { it.copy(renamingFolder = true, folderActionError = null) }
        viewModelScope.launch {
            renameFolderUseCase(mailboxId, folder.id, trimmed)
                .onSuccess { renamed ->
                    // Only the name changed server-side — keep the locally known unreadCount
                    // rather than trusting the rename response for fields it isn't authoritative on.
                    val updated = folder.copy(name = renamed.name)
                    _state.update { current ->
                        current.copy(
                            renamingFolder = false,
                            folders = current.folders.map { f -> if (f.id == folder.id) updated else f },
                            currentFolder = if (current.currentFolder.id == folder.id) updated else current.currentFolder,
                            folderRenamed = true,
                        )
                    }
                }
                .onFailure { t ->
                    _state.update {
                        it.copy(renamingFolder = false, folderActionError = t.toUiMessage(Res.string.inbox_folder_error_rename))
                    }
                }
        }
    }

    fun consumeFolderRenamed() {
        _state.update { it.copy(folderRenamed = false) }
    }

    fun deleteFolder(folder: Folder) {
        if (folder.isSystem) {
            _state.update { it.copy(folderActionError = UiMessage.Resource(Res.string.inbox_folder_error_system_delete)) }
            return
        }
        if (_state.value.deletingFolder) return
        _state.update { it.copy(deletingFolder = true, folderActionError = null) }
        viewModelScope.launch {
            deleteFolderUseCase(mailboxId, folder.id)
                .onSuccess {
                    _state.update {
                        it.copy(deletingFolder = false, folders = it.folders.filterNot { f -> f.id == folder.id }, folderDeleted = true)
                    }
                    if (_state.value.currentFolder.id == folder.id) {
                        val inbox = SystemFolders.defaults.first { it.id == SystemFolders.INBOX }
                        selectFolder(inbox)
                    }
                }
                .onFailure { t ->
                    _state.update {
                        it.copy(deletingFolder = false, folderActionError = t.toUiMessage(Res.string.inbox_folder_error_delete))
                    }
                }
        }
    }

    fun consumeFolderDeleted() {
        _state.update { it.copy(folderDeleted = false) }
    }

    fun toggleStarred(email: EmailSummary) {
        val newStarred = !email.starred
        _state.update { current ->
            current.copy(emails = current.emails.map { if (it.id == email.id) it.copy(starred = newStarred) else it })
        }
        viewModelScope.launch {
            setEmailStarredUseCase(mailboxOf(email), email.id, newStarred)
                .onFailure { t ->
                    _state.update { current ->
                        current.copy(
                            emails = current.emails.map { if (it.id == email.id) it.copy(starred = email.starred) else it },
                            errorMessage = t.toUiMessage(Res.string.error_failed_to_update_star),
                        )
                    }
                }
        }
    }

    /**
     * Flips one row between read and unread — the swipe action. A conversation is flipped as a
     * whole, and a row is unread while any message in it is, so that is what "toggle" reverses.
     */
    fun toggleRead(email: EmailSummary) {
        val markRead = email.isUnread()
        viewModelScope.launch {
            val failure = bulkOne(if (markRead) BulkAction.READ else BulkAction.UNREAD, email)
            if (failure == null) {
                _state.update { current ->
                    current.copy(
                        emails = current.emails.map {
                            if (it.id == email.id) it.copy(read = markRead, threadUnreadCount = if (markRead) 0 else it.threadUnreadCount) else it
                        },
                    )
                }
                loadFolders()
            } else {
                _state.update { it.copy(errorMessage = failure) }
            }
        }
    }

    /** Swipe-archive is staged like delete: the row leaves at once and the move waits out the
     * undo window, so Undo can take it back without any server call. */
    fun archiveEmail(email: EmailSummary) = stagePending(email, archive = true)

    /** Deleting is permanent, so a swipe only asks; [confirmDelete] does it. */
    fun requestDelete(email: EmailSummary) {
        _state.update { it.copy(confirmingDelete = email) }
    }

    fun confirmDelete() {
        val asked = _state.value.confirmingDelete ?: return
        cancelDelete()
        // By id: a live refresh may have changed the row while the dialog was open.
        _state.value.emails
            .firstOrNull { it.id == asked.id && it.mailboxId == asked.mailboxId }
            ?.let(::deleteEmail)
    }

    fun cancelDelete() {
        _state.update { it.copy(confirmingDelete = null) }
    }

    /**
     * Stages a delete instead of performing one: the row leaves the list immediately, but the
     * server call is deferred by [UNDO_WINDOW_MILLIS] so [undoPendingDelete] can take it back.
     * Only one delete is ever pending — starting another lands the previous one first.
     */
    fun deleteEmail(email: EmailSummary) = stagePending(email, archive = false)

    /** Drops [email] from the list and holds the server action for the undo window. Only one
     * action is ever pending — starting another lands the previous one first. */
    private fun stagePending(email: EmailSummary, archive: Boolean) {
        commitPendingDelete()
        val originalIndex = _state.value.emails.indexOf(email)
        if (originalIndex < 0) return
        _state.update { current ->
            current.copy(
                emails = current.emails.filterNot { it.id == email.id },
                totalCount = (current.totalCount - 1).coerceAtLeast(0),
                pendingDelete = PendingDelete(email, originalIndex, archive = archive),
            )
        }
        pendingDeleteJob = externalScope.launch {
            delay(UNDO_WINDOW_MILLIS)
            commitPendingDelete()
        }
    }

    /** Puts the staged email back where it was. Nothing ever reached the server, so there's
     * nothing to roll back. */
    fun undoPendingDelete() {
        pendingDeleteJob?.cancel()
        pendingDeleteJob = null
        val pending = _state.value.pendingDelete ?: return
        _state.update { current ->
            val restored = current.emails.toMutableList()
                .apply { add(pending.originalIndex.coerceAtMost(size), pending.email) }
            current.copy(
                emails = restored,
                totalCount = current.totalCount + 1,
                pendingDelete = null,
            )
        }
    }

    /** Sends the staged delete now. Called when the undo window expires, when another delete
     * starts, and before any list reload that would otherwise resurrect the row. */
    fun commitPendingDelete() {
        pendingDeleteJob?.cancel()
        pendingDeleteJob = null
        val pending = _state.value.pendingDelete ?: return
        // Snapshot the view the action was staged from: the coroutine runs after this call, and
        // the user may switch folders or labels before it starts.
        val wasInboxView = _state.value.currentLabel == null
        val committedFolder = folderScope()
        _state.update { it.copy(pendingDelete = null) }
        externalScope.launch {
            val isBulkConversation = pending.email.isConversation && wasInboxView
            val bulkFailure = when {
                pending.archive && isBulkConversation -> bulkOne(
                    BulkAction.MOVE,
                    pending.email,
                    SystemFolders.ARCHIVE,
                    inboxView = wasInboxView,
                    folder = committedFolder,
                )
                !pending.archive && isBulkConversation ->
                    bulkOne(BulkAction.DELETE, pending.email, inboxView = wasInboxView, folder = committedFolder)
                else -> null
            }
            val singleResult = when {
                pending.archive && !isBulkConversation ->
                    moveEmailUseCase(mailboxOf(pending.email), pending.email.id, SystemFolders.ARCHIVE)
                !pending.archive && !isBulkConversation ->
                    deleteEmailUseCase(mailboxOf(pending.email), pending.email.id)
                else -> null
            }
            val failure = bulkFailure ?: singleResult?.exceptionOrNull()?.toUiMessage(
                if (pending.archive) Res.string.inbox_error_archive else Res.string.inbox_error_delete,
            )
            if (failure == null) {
                loadFolders()
            } else {
                _state.update { current ->
                    val restored = current.emails.toMutableList()
                        .apply { add(pending.originalIndex.coerceAtMost(size), pending.email) }
                    current.copy(
                        emails = restored,
                        totalCount = current.totalCount + 1,
                        errorMessage = failure,
                    )
                }
            }
        }
    }

    // --- conversations ------------------------------------------------------------------------

    /**
     * Row id → thread id for the rows among [rows] that stand for a whole conversation, so a
     * bulk action reaches every message in it and not just the row's latest. Rows from a label
     * view are single messages, so they never count.
     */
    private fun conversationsAmong(rows: Collection<EmailSummary>): Map<String, String> =
        if (_state.value.currentLabel != null) {
            emptyMap()
        } else {
            rows.filter { it.isConversation }.associate { it.id to it.threadId!! }
        }

    /** The folder being listed, which scopes a thread target; null in a label view. */
    private fun folderScope(): String? = _state.value.currentFolder.id.takeIf { _state.value.currentLabel == null }

    /**
     * Applies [action] to the rows with [ids], one bulk request per mailbox they are in (a single
     * request in a single-mailbox list). Outcomes are merged, so a failure in one mailbox leaves
     * only that mailbox's rows marked as failed.
     */
    private suspend fun bulkAcrossMailboxes(
        action: BulkAction,
        ids: Collection<String>,
        folderId: String? = null,
        conversations: Map<String, String>,
        folder: String?,
    ): BulkOutcome {
        val byId = _state.value.emails.associateBy { it.id }
        val outcomes = ids.groupBy { id -> byId[id]?.let(::mailboxOf) ?: mailboxId }.map { (mailbox, group) ->
            bulkUpdateEmails(mailbox, action, group, folderId, conversations = conversations.filterKeys { it in group }, folder = folder)
        }
        return BulkOutcome(
            succeeded = outcomes.flatMapTo(mutableSetOf()) { it.succeeded },
            failed = outcomes.flatMapTo(mutableSetOf()) { it.failed },
        )
    }

    /**
     * Applies [action] to one row, as its whole conversation when it is one. [inboxView] and
     * [folder] default to the current list context, but a deferred action passes the context it
     * was staged in so a folder or label switch cannot retarget it.
     */
    private suspend fun bulkOne(
        action: BulkAction,
        email: EmailSummary,
        folderId: String? = null,
        inboxView: Boolean = _state.value.currentLabel == null,
        folder: String? = folderScope(),
    ): UiMessage? {
        val conversations = if (inboxView && email.isConversation) mapOf(email.id to email.threadId!!) else emptyMap()
        val outcome = bulkUpdateEmails(
            mailboxOf(email), action, listOf(email.id), folderId,
            conversations = conversations,
            folder = folder,
        )
        return if (outcome.failed.isEmpty()) null else UiMessage.Resource(Res.string.inbox_error_conversation_update)
    }

    // --- live updates -------------------------------------------------------------------------

    /**
     * Keeps the list current while the screen is on show. Runs until cancelled, so the screen
     * ties it to its lifecycle: the server connection is open only while the inbox is visible, and
     * each time it is reopened this first catches up on whatever changed in between.
     */
    @OptIn(FlowPreview::class)
    suspend fun keepLive() {
        refreshQuietly()
        (domain?.let { observeDomainLiveUpdates(it) } ?: observeLiveUpdates(mailboxId))
            .filter { it != LiveScope.SCHEDULED }
            .debounce(LIVE_DEBOUNCE_MILLIS)
            .collect { refreshQuietly() }
    }

    /**
     * Reloads what the user is looking at without any spinner or error: the first page, the
     * folder counts and the label counts. It leaves the list alone when that would cost the user
     * something — a swiped delete still waiting out its undo window, a load already in flight, or
     * more pages scrolled through than a reload of page one would keep.
     */
    private suspend fun refreshQuietly() {
        val current = _state.value
        if (current.loading || current.refreshing || current.pendingDelete != null) return
        loadFolders()
        loadLabels()
        if (current.page != 1) return
        fetchPage(page = 1).onSuccess { page ->
            // Only if nothing took over the list while the request was out.
            _state.update { latest ->
                if (latest.page == 1 && latest.pendingDelete == null && !latest.loading) {
                    latest.copy(emails = page.emails, totalCount = page.totalCount, nextCursor = page.nextCursor)
                } else {
                    latest
                }
            }
        }
    }

    // --- labels -------------------------------------------------------------------------------

    private fun loadLabels() {
        // Labels belong to one mailbox each, so the domain-wide view has none.
        if (domain != null) return
        viewModelScope.launch {
            // Non-fatal like folders: without labels the drawer just has no Labels section.
            getLabels(mailboxId).onSuccess { list -> _state.update { it.copy(labels = list) } }
        }
    }

    /** Shows [label]'s emails (across folders) in place of the current folder's. */
    fun selectLabel(label: Label) {
        if (_state.value.currentLabel?.id == label.id) return
        commitPendingDelete()
        _state.update {
            it.copy(
                currentLabel = label,
                labelFilter = null,
                emails = emptyList(),
                totalCount = 0,
                page = 1,
                loading = true,
                errorMessage = null,
                selectionMode = false,
                selectedEmailIds = emptySet(),
            )
        }
        reloadFirstPage()
    }

    private fun reloadFirstPage() {
        viewModelScope.launch {
            fetchPage(page = 1)
                .onSuccess { page ->
                    _state.update { it.copy(loading = false, emails = page.emails, totalCount = page.totalCount, nextCursor = page.nextCursor, page = 1) }
                    fillFilteredList()
                }
                .onFailure { t ->
                    _state.update { it.copy(loading = false, errorMessage = t.toUiMessage(Res.string.error_failed_to_load)) }
                }
        }
    }

    private fun leaveLabel() {
        _state.update {
            it.copy(currentLabel = null, emails = emptyList(), totalCount = 0, page = 1, loading = true, errorMessage = null)
        }
        reloadFirstPage()
    }

    fun createLabel(name: String, color: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) {
            _state.update { it.copy(labelActionError = UiMessage.Resource(Res.string.inbox_label_name_required)) }
            return
        }
        _state.update { it.copy(labelActionError = null) }
        viewModelScope.launch {
            createLabelUseCase(mailboxId, trimmed, color)
                .onSuccess { label ->
                    _state.update { it.copy(labels = (it.labels + label).sortedBy { l -> l.name.lowercase() }, labelSaved = true) }
                }
                .onFailure { t ->
                    _state.update { it.copy(labelActionError = t.toUiMessage(Res.string.inbox_error_create_label)) }
                }
        }
    }

    fun updateLabel(label: Label, name: String, color: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) {
            _state.update { it.copy(labelActionError = UiMessage.Resource(Res.string.inbox_label_name_required)) }
            return
        }
        val newName = trimmed.takeIf { it != label.name }
        val newColor = color.takeIf { it != label.color }
        if (newName == null && newColor == null) {
            _state.update { it.copy(labelSaved = true) }
            return
        }
        _state.update { it.copy(labelActionError = null) }
        viewModelScope.launch {
            updateLabelUseCase(mailboxId, label.id, newName, newColor)
                .onSuccess { updated ->
                    val renamed = updated.copy(count = label.count)
                    _state.update { current ->
                        current.copy(
                            labels = current.labels.map { if (it.id == label.id) renamed else it }.sortedBy { it.name.lowercase() },
                            currentLabel = if (current.currentLabel?.id == label.id) renamed else current.currentLabel,
                            labelFilter = if (current.labelFilter?.id == label.id) renamed else current.labelFilter,
                            emails = current.emails.map { email ->
                                email.copy(labels = email.labels.map { if (it.id == label.id) renamed.copy(count = 0) else it })
                            },
                            labelSaved = true,
                        )
                    }
                }
                .onFailure { t ->
                    _state.update { it.copy(labelActionError = t.toUiMessage(Res.string.inbox_error_update_label)) }
                }
        }
    }

    fun deleteLabel(label: Label) {
        viewModelScope.launch {
            deleteLabelUseCase(mailboxId, label.id)
                .onSuccess {
                    val wasOpen = _state.value.currentLabel?.id == label.id
                    _state.update { current ->
                        current.copy(
                            labels = current.labels.filterNot { it.id == label.id },
                            labelFilter = current.labelFilter?.takeUnless { it.id == label.id },
                            emails = current.emails.map { e -> e.copy(labels = e.labels.filterNot { it.id == label.id }) },
                        )
                    }
                    if (wasOpen) leaveLabel()
                }
                .onFailure { t ->
                    _state.update { it.copy(labelActionError = t.toUiMessage(Res.string.inbox_error_delete_label)) }
                }
        }
    }

    fun consumeLabelSaved() {
        _state.update { it.copy(labelSaved = false) }
    }

    fun consumeLabelActionError() {
        _state.update { it.copy(labelActionError = null) }
    }

    /**
     * Applies the label picker's result to the selection: each entry says whether that label
     * should now be on the selected emails (true) or off them (false). Labels the user left
     * untouched aren't in [changes], so a mixed state stays mixed.
     */
    fun applyLabelChanges(changes: Map<String, Boolean>) {
        val ids = _state.value.selectedEmailIds
        if (ids.isEmpty()) return
        val conversations = conversationsAmong(_state.value.emails.filter { it.id in ids })
        val folder = folderScope()
        if (changes.isEmpty()) {
            clearSelection()
            return
        }
        viewModelScope.launch {
            val results = changes.map { (labelId, add) ->
                val action = if (add) BulkAction.LABEL else BulkAction.UNLABEL
                LabelChangeResult(labelId, add, bulkUpdateEmails(mailboxId, action, ids, labelId = labelId, conversations = conversations, folder = folder))
            }
            _state.update { current ->
                val known = current.labels.associateBy { it.id }
                var emails = current.emails
                for (result in results) {
                    val label = known[result.labelId] ?: Label(id = result.labelId, name = result.labelId)
                    emails = emails.map { email ->
                        if (email.id !in result.outcome.succeeded) {
                            email
                        } else {
                            val others = email.labels.filterNot { it.id == result.labelId }
                            email.copy(labels = if (result.add) others + label.copy(count = 0) else others)
                        }
                    }
                }
                // Taking the open label off an email means it no longer belongs in this list.
                val open = current.currentLabel
                val dropped = results
                    .filter { !it.add && it.labelId == open?.id }
                    .flatMap { it.outcome.succeeded }
                    .toSet()
                val failed = results.flatMap { it.outcome.failed }.toSet()
                current.copy(
                    emails = emails.filterNot { it.id in dropped },
                    totalCount = (current.totalCount - dropped.count { id -> current.emails.any { it.id == id } }).coerceAtLeast(0),
                    selectionMode = false,
                    selectedEmailIds = emptySet(),
                    errorMessage = failureMessage(failed.size),
                )
            }
        }
    }

    private class LabelChangeResult(val labelId: String, val add: Boolean, val outcome: BulkOutcome)

    fun enterSelectionMode(emailId: String) {
        _state.update { it.copy(selectionMode = true, selectedEmailIds = setOf(emailId)) }
    }

    fun toggleSelection(emailId: String) {
        _state.update { current ->
            val updated = if (emailId in current.selectedEmailIds) current.selectedEmailIds - emailId else current.selectedEmailIds + emailId
            current.copy(selectionMode = updated.isNotEmpty(), selectedEmailIds = updated)
        }
    }

    fun selectAll() {
        _state.update { it.copy(selectedEmailIds = it.visibleEmails.map { email -> email.id }.toSet()) }
    }

    fun clearSelection() {
        _state.update { it.copy(selectionMode = false, selectedEmailIds = emptySet()) }
    }

    fun batchArchive() = batchRemove(BulkAction.MOVE, folderId = SystemFolders.ARCHIVE)

    fun batchDelete() = batchRemove(BulkAction.DELETE)

    fun batchMarkAsRead() = batchMarkRead(true)

    fun batchMarkAsUnread() = batchMarkRead(false)

    /** Applies [action] to the whole selection in one bulk request, drops the emails that were
     * updated from the list, and always exits selection mode — used for archive/delete where the
     * row leaves the list either way once the operation has been attempted. */
    private fun batchRemove(action: BulkAction, folderId: String? = null) {
        val ids = _state.value.selectedEmailIds
        if (ids.isEmpty()) return
        val conversations = conversationsAmong(_state.value.emails.filter { it.id in ids })
        val folder = folderScope()
        viewModelScope.launch {
            val outcome = bulkAcrossMailboxes(action, ids, folderId, conversations, folder)
            _state.update { current ->
                current.copy(
                    emails = current.emails.filterNot { it.id in outcome.succeeded },
                    totalCount = (current.totalCount - outcome.succeeded.size).coerceAtLeast(0),
                    selectionMode = false,
                    selectedEmailIds = emptySet(),
                    errorMessage = failureMessage(outcome),
                )
            }
            loadFolders()
        }
    }

    private fun batchMarkRead(read: Boolean) {
        val ids = _state.value.selectedEmailIds
        if (ids.isEmpty()) return
        val conversations = conversationsAmong(_state.value.emails.filter { it.id in ids })
        val folder = folderScope()
        viewModelScope.launch {
            val outcome = bulkAcrossMailboxes(if (read) BulkAction.READ else BulkAction.UNREAD, ids, conversations = conversations, folder = folder)
            _state.update { current ->
                current.copy(
                    emails = current.emails.map { if (it.id in outcome.succeeded) it.copy(read = read) else it },
                    selectionMode = false,
                    selectedEmailIds = emptySet(),
                    errorMessage = failureMessage(outcome),
                )
            }
            loadFolders()
        }
    }

    private fun failureMessage(outcome: BulkOutcome): UiMessage? = failureMessage(outcome.failed.size)

    private fun failureMessage(failedCount: Int): UiMessage? =
        if (failedCount > 0) {
            UiMessage.Plural(Res.plurals.failed_to_update_emails, failedCount, listOf(failedCount))
        } else {
            null
        }
}
