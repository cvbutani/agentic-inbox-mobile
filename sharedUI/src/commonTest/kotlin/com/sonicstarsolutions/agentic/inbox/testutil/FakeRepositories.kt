package com.sonicstarsolutions.agentic.inbox.testutil

import com.sonicstarsolutions.agentic.inbox.domain.model.BulkAction
import com.sonicstarsolutions.agentic.inbox.domain.model.BulkOutcome
import com.sonicstarsolutions.agentic.inbox.domain.model.ComposeEmailRequest
import com.sonicstarsolutions.agentic.inbox.domain.model.Credentials
import com.sonicstarsolutions.agentic.inbox.domain.model.EmailDetail
import com.sonicstarsolutions.agentic.inbox.domain.model.EmailPage
import com.sonicstarsolutions.agentic.inbox.domain.model.Folder
import com.sonicstarsolutions.agentic.inbox.domain.model.Contact
import com.sonicstarsolutions.agentic.inbox.domain.model.Label
import com.sonicstarsolutions.agentic.inbox.domain.model.LiveScope
import com.sonicstarsolutions.agentic.inbox.domain.model.ScheduleKind
import com.sonicstarsolutions.agentic.inbox.domain.model.ScheduledEmail
import com.sonicstarsolutions.agentic.inbox.domain.model.Mailbox
import com.sonicstarsolutions.agentic.inbox.domain.model.DomainSettings
import com.sonicstarsolutions.agentic.inbox.domain.model.MailboxSettings
import com.sonicstarsolutions.agentic.inbox.domain.model.SearchQuery
import com.sonicstarsolutions.agentic.inbox.domain.model.SystemFolders
import com.sonicstarsolutions.agentic.inbox.domain.repository.ConnectionRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.CredentialsRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.EmailRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.FolderRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.ContactRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.LabelRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.LiveUpdates
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onStart
import com.sonicstarsolutions.agentic.inbox.domain.repository.ScheduleRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.MailboxRepository
import com.sonicstarsolutions.agentic.inbox.domain.repository.ThreadRepository
import com.sonicstarsolutions.agentic.inbox.domain.model.ImapConnection
import com.sonicstarsolutions.agentic.inbox.domain.model.ImportStatus
import com.sonicstarsolutions.agentic.inbox.domain.model.ProbeResult
import com.sonicstarsolutions.agentic.inbox.domain.repository.ImportRepository
import kotlinx.coroutines.CompletableDeferred
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import com.sonicstarsolutions.agentic.inbox.domain.model.EmailAttachment
import com.sonicstarsolutions.agentic.inbox.domain.repository.AttachmentRepository
import com.sonicstarsolutions.agentic.inbox.platform.AttachmentOpener
import kotlinx.coroutines.flow.asStateFlow

/** In-memory test double: separates "persisted" storage from the observable [state], the way the
 * real KSafe-backed repository does (state only reflects storage after [loadIntoState]). */
class FakeCredentialsRepository(
    var stored: Credentials = Credentials(),
) : CredentialsRepository {
    private val _state = MutableStateFlow(Credentials())
    override val state: StateFlow<Credentials> = _state.asStateFlow()

    val stageCalls = mutableListOf<Credentials>()

    override suspend fun stage(credentials: Credentials) {
        stageCalls += credentials
        _state.value = credentials
    }

    override suspend fun save(credentials: Credentials) {
        stored = credentials
        _state.value = credentials
    }

    override suspend fun clear() {
        stored = Credentials()
        _state.value = Credentials()
    }

    override suspend fun loadIntoState() {
        _state.value = stored
    }
}

class FakeConnectionRepository(
    var result: Result<Unit> = Result.success(Unit),
) : ConnectionRepository {
    override suspend fun validate(): Result<Unit> = result
}

class FakeFolderRepository(
    var result: Result<List<Folder>> = Result.success(SystemFolders.defaults),
    var createResult: (String) -> Result<Folder> = { name -> Result.success(Folder(id = name.lowercase(), name = name, isSystem = false)) },
    var renameResult: (String, String) -> Result<Folder> = { folderId, name -> Result.success(Folder(id = folderId, name = name, isSystem = false)) },
    var deleteResult: Result<Unit> = Result.success(Unit),
) : FolderRepository {
    val createCalls = mutableListOf<Pair<String, String>>()
    val renameCalls = mutableListOf<Triple<String, String, String>>()
    val deleteCalls = mutableListOf<Pair<String, String>>()

    /** When set, [createFolder]/[renameFolder]/[deleteFolder] suspend here until completed —
     * lets tests hold a call "in flight" to exercise concurrency guards on InboxViewModel. */
    var createGate: CompletableDeferred<Unit>? = null
    var renameGate: CompletableDeferred<Unit>? = null
    var deleteGate: CompletableDeferred<Unit>? = null

    var getFoldersCalls = 0

    /** Optional per-mailbox handler; when set it overrides [result]. */
    var handler: ((String) -> Result<List<Folder>>)? = null

    var domainResult: Result<List<Folder>> = Result.success(SystemFolders.defaults)
    var getDomainFoldersCalls = 0

    override suspend fun getDomainFolders(domain: String): Result<List<Folder>> {
        getDomainFoldersCalls++
        return domainResult
    }

    override suspend fun getFolders(mailboxId: String): Result<List<Folder>> {
        getFoldersCalls++
        return handler?.invoke(mailboxId) ?: result
    }

    override suspend fun createFolder(mailboxId: String, name: String): Result<Folder> {
        createCalls += mailboxId to name
        createGate?.await()
        return createResult(name)
    }

    override suspend fun renameFolder(mailboxId: String, folderId: String, name: String): Result<Folder> {
        renameCalls += Triple(mailboxId, folderId, name)
        renameGate?.await()
        return renameResult(folderId, name)
    }

    override suspend fun deleteFolder(mailboxId: String, folderId: String): Result<Unit> {
        deleteCalls += mailboxId to folderId
        deleteGate?.await()
        return deleteResult
    }

    var clearCacheCalled: Boolean = false

    override suspend fun clearCache() {
        clearCacheCalled = true
    }
}

class FakeMailboxRepository(
    var result: Result<List<Mailbox>> = Result.success(emptyList()),
    var createResult: (String, String) -> Result<Mailbox> =
        { email, name -> Result.success(Mailbox(id = email.substringBefore("@"), email = email, name = name)) },
    var allowedDomainsResult: Result<List<String>> = Result.success(emptyList()),
) : MailboxRepository {
    data class CreateCall(val email: String, val name: String)

    val createCalls = mutableListOf<CreateCall>()

    /** When set, [createMailbox] suspends here until completed — lets tests hold a call "in
     * flight" to exercise concurrency guards (e.g. MailboxPickerViewModel.createMailbox). */
    var createGate: CompletableDeferred<Unit>? = null

    override suspend fun getMailboxes(): Result<List<Mailbox>> = result

    override suspend fun createMailbox(email: String, name: String): Result<Mailbox> {
        createCalls += CreateCall(email, name)
        createGate?.await()
        return createResult(email, name)
    }

    override suspend fun getAllowedDomains(): Result<List<String>> = allowedDomainsResult

    var getMailboxResult: (String) -> Result<Mailbox> =
        { id -> Result.success(Mailbox(id = id, email = "$id@example.dev", name = "Mailbox $id")) }

    override suspend fun getMailbox(mailboxId: String): Result<Mailbox> = getMailboxResult(mailboxId)

    var settingsResult: Result<MailboxSettings> = Result.success(MailboxSettings())
    var settingsLoads: Int = 0

    override suspend fun getMailboxSettings(mailboxId: String): Result<MailboxSettings> {
        settingsLoads++
        return settingsResult
    }

    /** Defaults to echoing what was saved, like the real Worker. */
    var updateSettingsResult: (MailboxSettings) -> Result<MailboxSettings> = { Result.success(it) }
    val updateSettingsCalls = mutableListOf<MailboxSettings>()

    /** Holds [updateMailboxSettings] in flight, like [createGate]. */
    var updateSettingsGate: CompletableDeferred<Unit>? = null

    override suspend fun updateMailboxSettings(mailboxId: String, settings: MailboxSettings): Result<MailboxSettings> {
        updateSettingsCalls += settings
        updateSettingsGate?.await()
        return updateSettingsResult(settings)
    }

    var deleteResult: Result<Unit> = Result.success(Unit)
    val deleteCalls = mutableListOf<String>()

    /** Same idea as [createGate], for [deleteMailbox] — e.g. MailboxPickerViewModel.deleteMailbox
     * ignoring a second tap while one is already in flight. */
    var deleteGate: CompletableDeferred<Unit>? = null

    override suspend fun deleteMailbox(mailboxId: String): Result<Unit> {
        deleteCalls += mailboxId
        deleteGate?.await()
        return deleteResult
    }

    var domainSettingsResult: Result<DomainSettings> = Result.success(DomainSettings(domain = "example.dev", retentionDays = 30))
    val domainSettingsCalls = mutableListOf<String>()

    override suspend fun getDomainSettings(domain: String): Result<DomainSettings> {
        domainSettingsCalls += domain
        return domainSettingsResult
    }

    /** Defaults to echoing what was saved, like the real Worker. */
    var updateDomainResult: (String, Int) -> Result<DomainSettings> = { domain, days -> Result.success(DomainSettings(domain, days)) }
    val updateDomainCalls = mutableListOf<Pair<String, Int>>()

    override suspend fun updateDomainSettings(domain: String, retentionDays: Int): Result<DomainSettings> {
        updateDomainCalls += domain to retentionDays
        return updateDomainResult(domain, retentionDays)
    }

    var clearCacheCalled: Boolean = false

    override suspend fun clearCache() {
        clearCacheCalled = true
    }
}

class FakeEmailRepository(
    var handler: (mailboxId: String, folder: String, page: Int, limit: Int) -> Result<EmailPage> =
        { _, _, _, _ -> Result.success(EmailPage(emptyList(), 0)) },
    var searchHandler: (mailboxId: String, query: SearchQuery, page: Int, limit: Int) -> Result<EmailPage> =
        { _, _, _, _ -> Result.success(EmailPage(emptyList(), 0)) },
    var moveResult: Result<Unit> = Result.success(Unit),
    var deleteResult: Result<Unit> = Result.success(Unit),
    var setReadResult: Result<Unit> = Result.success(Unit),
    var setStarredResult: Result<Unit> = Result.success(Unit),
    var markThreadReadResult: Result<Unit> = Result.success(Unit),
    var sendResult: Result<Unit> = Result.success(Unit),
    var replyResult: Result<Unit> = Result.success(Unit),
    var forwardResult: Result<Unit> = Result.success(Unit),
    var labelPageHandler: (labelId: String, page: Int, limit: Int) -> Result<EmailPage> =
        { _, _, _ -> Result.success(EmailPage(emptyList(), 0)) },
    var domainHandler: (domain: String, folder: String, cursor: String?, limit: Int) -> Result<EmailPage> =
        { _, _, _, _ -> Result.success(EmailPage(emptyList(), 0)) },
    var domainSearchHandler: (domain: String, query: SearchQuery, cursor: String?, limit: Int) -> Result<EmailPage> =
        { _, _, _, _ -> Result.success(EmailPage(emptyList(), 0)) },
    /** Decides each [bulkUpdate] outcome; by default every id succeeds. */
    var bulkHandler: (action: BulkAction, ids: Collection<String>) -> BulkOutcome =
        { _, ids -> BulkOutcome(succeeded = ids.toSet(), failed = emptySet()) },
) : EmailRepository {
    data class Call(val mailboxId: String, val folder: String, val page: Int, val limit: Int)
    data class SearchCall(val mailboxId: String, val query: SearchQuery, val page: Int, val limit: Int)
    data class DomainCall(val domain: String, val folder: String, val cursor: String?, val limit: Int)
    data class DomainSearchCall(val domain: String, val query: SearchQuery, val cursor: String?, val limit: Int)
    data class MoveCall(val mailboxId: String, val emailId: String, val folderId: String)
    data class DeleteCall(val mailboxId: String, val emailId: String)
    data class BulkCall(
        val mailboxId: String,
        val action: BulkAction,
        val ids: Set<String>,
        val folderId: String?,
        val labelId: String? = null,
        val conversations: Map<String, String> = emptyMap(),
        val folder: String? = null,
    )
    data class LabelPageCall(val mailboxId: String, val labelId: String, val page: Int, val limit: Int)
    data class SetReadCall(val mailboxId: String, val emailId: String, val read: Boolean)
    data class SetStarredCall(val mailboxId: String, val emailId: String, val starred: Boolean)
    data class MarkThreadReadCall(val mailboxId: String, val threadId: String)
    data class SendCall(val mailboxId: String, val request: ComposeEmailRequest, val idempotencyKey: String? = null)
    data class ReplyCall(val mailboxId: String, val emailId: String, val request: ComposeEmailRequest, val idempotencyKey: String? = null)
    data class ForwardCall(val mailboxId: String, val emailId: String, val request: ComposeEmailRequest, val idempotencyKey: String? = null)

    val calls = mutableListOf<Call>()
    val searchCalls = mutableListOf<SearchCall>()
    val domainCalls = mutableListOf<DomainCall>()
    val domainSearchCalls = mutableListOf<DomainSearchCall>()
    val moveCalls = mutableListOf<MoveCall>()
    val deleteCalls = mutableListOf<DeleteCall>()
    val bulkCalls = mutableListOf<BulkCall>()
    val labelPageCalls = mutableListOf<LabelPageCall>()
    val setReadCalls = mutableListOf<SetReadCall>()
    val setStarredCalls = mutableListOf<SetStarredCall>()
    val markThreadReadCalls = mutableListOf<MarkThreadReadCall>()
    val sendCalls = mutableListOf<SendCall>()
    val replyCalls = mutableListOf<ReplyCall>()
    val forwardCalls = mutableListOf<ForwardCall>()

    /** When set, [sendEmail]/[replyEmail]/[forwardEmail] suspend here until completed — lets
     * tests hold a send "in flight" to exercise ComposeViewModel's concurrency guard. */
    var sendGate: CompletableDeferred<Unit>? = null

    /** When set, [getEmails] suspends here until completed — lets tests hold a call "in flight"
     * to exercise concurrency guards (e.g. InboxViewModel.onRefresh ignoring a second call). */
    var gate: CompletableDeferred<Unit>? = null

    /** Same idea as [gate], for [moveEmail] — e.g. ThreadViewModel.archive() ignoring a second tap. */
    var moveGate: CompletableDeferred<Unit>? = null

    /** Same idea as [gate], for [search] — e.g. SearchViewModel.search() ignoring a second tap. */
    var searchGate: CompletableDeferred<Unit>? = null

    override suspend fun getEmails(mailboxId: String, folder: String, page: Int, limit: Int): Result<EmailPage> {
        calls += Call(mailboxId, folder, page, limit)
        gate?.await()
        return handler(mailboxId, folder, page, limit)
    }

    override suspend fun getDomainEmails(domain: String, folder: String, cursor: String?, limit: Int): Result<EmailPage> {
        domainCalls += DomainCall(domain, folder, cursor, limit)
        gate?.await()
        return domainHandler(domain, folder, cursor, limit)
    }

    override suspend fun searchDomain(domain: String, query: SearchQuery, cursor: String?, limit: Int): Result<EmailPage> {
        domainSearchCalls += DomainSearchCall(domain, query, cursor, limit)
        searchGate?.await()
        return domainSearchHandler(domain, query, cursor, limit)
    }

    override suspend fun search(mailboxId: String, query: SearchQuery, page: Int, limit: Int): Result<EmailPage> {
        searchCalls += SearchCall(mailboxId, query, page, limit)
        searchGate?.await()
        return searchHandler(mailboxId, query, page, limit)
    }

    override suspend fun moveEmail(mailboxId: String, emailId: String, folderId: String): Result<Unit> {
        moveCalls += MoveCall(mailboxId, emailId, folderId)
        moveGate?.await()
        return moveResult
    }

    override suspend fun getEmailsByLabel(mailboxId: String, labelId: String, page: Int, limit: Int): Result<EmailPage> {
        labelPageCalls += LabelPageCall(mailboxId, labelId, page, limit)
        return labelPageHandler(labelId, page, limit)
    }

    override suspend fun bulkUpdate(
        mailboxId: String,
        action: BulkAction,
        emailIds: Collection<String>,
        folderId: String?,
        labelId: String?,
        conversations: Map<String, String>,
        folder: String?,
    ): BulkOutcome {
        bulkCalls += BulkCall(mailboxId, action, emailIds.toSet(), folderId, labelId, conversations, folder)
        return bulkHandler(action, emailIds)
    }

    override suspend fun deleteEmail(mailboxId: String, emailId: String): Result<Unit> {
        deleteCalls += DeleteCall(mailboxId, emailId)
        return deleteResult
    }

    override suspend fun setRead(mailboxId: String, emailId: String, read: Boolean): Result<Unit> {
        setReadCalls += SetReadCall(mailboxId, emailId, read)
        return setReadResult
    }

    override suspend fun setStarred(mailboxId: String, emailId: String, starred: Boolean): Result<Unit> {
        setStarredCalls += SetStarredCall(mailboxId, emailId, starred)
        return setStarredResult
    }

    override suspend fun markThreadRead(mailboxId: String, threadId: String): Result<Unit> {
        markThreadReadCalls += MarkThreadReadCall(mailboxId, threadId)
        return markThreadReadResult
    }

    override suspend fun sendEmail(mailboxId: String, request: ComposeEmailRequest, idempotencyKey: String?): Result<Unit> {
        sendCalls += SendCall(mailboxId, request, idempotencyKey)
        sendGate?.await()
        return sendResult
    }

    override suspend fun replyEmail(mailboxId: String, emailId: String, request: ComposeEmailRequest, idempotencyKey: String?): Result<Unit> {
        replyCalls += ReplyCall(mailboxId, emailId, request, idempotencyKey)
        sendGate?.await()
        return replyResult
    }

    override suspend fun forwardEmail(mailboxId: String, emailId: String, request: ComposeEmailRequest, idempotencyKey: String?): Result<Unit> {
        forwardCalls += ForwardCall(mailboxId, emailId, request, idempotencyKey)
        sendGate?.await()
        return forwardResult
    }

    data class LocalActionCall(
        val mailboxId: String,
        val emailId: String,
        val action: com.sonicstarsolutions.agentic.inbox.domain.model.NewMailAction,
        val threadId: String? = null,
        val isConversation: Boolean = false,
    )

    val localActionCalls = mutableListOf<LocalActionCall>()

    override suspend fun applyLocalAction(
        mailboxId: String,
        emailId: String,
        action: com.sonicstarsolutions.agentic.inbox.domain.model.NewMailAction,
        threadId: String?,
        isConversation: Boolean,
    ) {
        localActionCalls += LocalActionCall(mailboxId, emailId, action, threadId, isConversation)
    }

    var clearCacheCalled: Boolean = false

    override suspend fun clearCache() {
        clearCacheCalled = true
    }
}

class FakeThreadRepository(
    var result: Result<List<EmailDetail>> = Result.success(emptyList()),
) : ThreadRepository {
    data class GetThreadCall(val mailboxId: String, val emailId: String, val threadId: String?)

    val calls = mutableListOf<GetThreadCall>()

    override suspend fun getThread(mailboxId: String, emailId: String, threadId: String?): Result<List<EmailDetail>> {
        calls += GetThreadCall(mailboxId, emailId, threadId)
        return result
    }
}

class FakeAttachmentRepository(
    var result: Result<String> = Result.success("/cache/attachments/a1/file.pdf"),
) : AttachmentRepository {
    data class DownloadCall(val mailboxId: String, val emailId: String, val attachment: EmailAttachment)

    val calls = mutableListOf<DownloadCall>()

    /** When set, [download] suspends here until completed — lets tests hold a download in flight. */
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun download(mailboxId: String, emailId: String, attachment: EmailAttachment): Result<String> {
        calls += DownloadCall(mailboxId, emailId, attachment)
        gate?.await()
        return result
    }

    var bytesResult: Result<ByteArray> = Result.success(byteArrayOf(1, 2, 3))

    override suspend fun read(mailboxId: String, emailId: String, attachment: EmailAttachment): Result<ByteArray> {
        gate?.await()
        return bytesResult
    }
}

class FakeAttachmentOpener : AttachmentOpener {
    data class OpenCall(val path: String, val mimeType: String)

    val openCalls = mutableListOf<OpenCall>()
    val shareCalls = mutableListOf<OpenCall>()
    var openResult: Result<Unit> = Result.success(Unit)

    override fun open(path: String, mimeType: String): Result<Unit> {
        openCalls += OpenCall(path, mimeType)
        return openResult
    }

    override fun share(path: String, mimeType: String): Result<Unit> {
        shareCalls += OpenCall(path, mimeType)
        return Result.success(Unit)
    }
}

class FakeLabelRepository(
    var labelsResult: Result<List<Label>> = Result.success(emptyList()),
    var createResult: (name: String, color: String) -> Result<Label> =
        { name, color -> Result.success(Label(id = name.lowercase(), name = name, color = color)) },
    var updateResult: (id: String, name: String?, color: String?) -> Result<Label> =
        { id, name, color -> Result.success(Label(id = id, name = name ?: id, color = color ?: "slate")) },
    var deleteResult: Result<Unit> = Result.success(Unit),
) : LabelRepository {
    val createCalls = mutableListOf<Pair<String, String>>()
    val updateCalls = mutableListOf<Triple<String, String?, String?>>()
    val deleteCalls = mutableListOf<String>()

    var getLabelsCalls = 0

    override suspend fun getLabels(mailboxId: String): Result<List<Label>> {
        getLabelsCalls++
        return labelsResult
    }

    override suspend fun createLabel(mailboxId: String, name: String, color: String): Result<Label> {
        createCalls += name to color
        return createResult(name, color)
    }

    override suspend fun updateLabel(mailboxId: String, labelId: String, name: String?, color: String?): Result<Label> {
        updateCalls += Triple(labelId, name, color)
        return updateResult(labelId, name, color)
    }

    override suspend fun deleteLabel(mailboxId: String, labelId: String): Result<Unit> {
        deleteCalls += labelId
        return deleteResult
    }
}

class FakeScheduleRepository(
    var scheduleResult: Result<Unit> = Result.success(Unit),
    var scheduledResult: Result<List<ScheduledEmail>> = Result.success(emptyList()),
    var cancelResult: Result<Unit> = Result.success(Unit),
) : ScheduleRepository {
    data class ScheduleCall(
        val mailboxId: String,
        val request: ComposeEmailRequest,
        val kind: ScheduleKind,
        val originalEmailId: String?,
        val sendAt: Instant,
    )

    val scheduleCalls = mutableListOf<ScheduleCall>()
    val cancelCalls = mutableListOf<String>()
    var getScheduledCalls = 0

    override suspend fun schedule(
        mailboxId: String,
        request: ComposeEmailRequest,
        kind: ScheduleKind,
        originalEmailId: String?,
        sendAt: Instant,
    ): Result<Unit> {
        scheduleCalls += ScheduleCall(mailboxId, request, kind, originalEmailId, sendAt)
        return scheduleResult
    }

    override suspend fun getScheduled(mailboxId: String): Result<List<ScheduledEmail>> {
        getScheduledCalls++
        return scheduledResult
    }

    override suspend fun cancel(mailboxId: String, scheduledId: String): Result<Unit> {
        cancelCalls += scheduledId
        return cancelResult
    }
}

class FakeContactRepository(
    var handler: (query: String) -> Result<List<Contact>> = { Result.success(emptyList()) },
) : ContactRepository {
    val queries = mutableListOf<String>()

    override suspend fun search(mailboxId: String, query: String, limit: Int): Result<List<Contact>> {
        queries += query
        return handler(query)
    }
}

/** Live updates the test drives by hand: [emit] sends a notice to whoever is collecting. */
class FakeLiveUpdates : LiveUpdates {
    private val flow = MutableSharedFlow<LiveScope>(extraBufferCapacity = 16)
    var collectors = 0
        private set

    override fun changes(mailboxId: String): Flow<LiveScope> = flow
        .onStart { collectors++ }

    suspend fun emit(scope: LiveScope) = flow.emit(scope)
}

class FakeImportRepository(
    var statusResult: Result<ImportStatus> = Result.success(ImportStatus()),
    var statusHandler: ((String) -> Result<ImportStatus>)? = null,
    var testResult: Result<ProbeResult> = Result.success(ProbeResult(emptyList(), 0)),
    var startResult: Result<ImportStatus> = Result.success(ImportStatus(status = com.sonicstarsolutions.agentic.inbox.domain.model.ImportJobStatus.RUNNING)),
    var cancelResult: Result<ImportStatus> = Result.success(ImportStatus(status = com.sonicstarsolutions.agentic.inbox.domain.model.ImportJobStatus.CANCELED)),
    var retryResult: Result<ImportStatus> = Result.success(ImportStatus(status = com.sonicstarsolutions.agentic.inbox.domain.model.ImportJobStatus.RUNNING)),
    var dismissResult: Result<ImportStatus> = Result.success(ImportStatus()),
) : ImportRepository {
    data class StartCall(
        val mailboxId: String,
        val connection: ImapConnection,
        val folderMap: Map<String, String?>,
    )

    val testCalls = mutableListOf<Pair<String, ImapConnection>>()
    val startCalls = mutableListOf<StartCall>()
    val statusCalls = mutableListOf<String>()
    val cancelCalls = mutableListOf<String>()
    val retryCalls = mutableListOf<Pair<String, String>>()
    val dismissCalls = mutableListOf<String>()

    var testGate: CompletableDeferred<Unit>? = null
    var startGate: CompletableDeferred<Unit>? = null
    var cancelGate: CompletableDeferred<Unit>? = null
    var retryGate: CompletableDeferred<Unit>? = null
    var dismissGate: CompletableDeferred<Unit>? = null
    var statusGate: CompletableDeferred<Unit>? = null

    override suspend fun testConnection(mailboxId: String, connection: ImapConnection): Result<ProbeResult> {
        testCalls += mailboxId to connection
        testGate?.await()
        return testResult
    }

    override suspend fun startImport(
        mailboxId: String,
        connection: ImapConnection,
        folderMap: Map<String, String?>,
    ): Result<ImportStatus> {
        startCalls += StartCall(mailboxId, connection, folderMap)
        startGate?.await()
        return startResult
    }

    override suspend fun getStatus(mailboxId: String): Result<ImportStatus> {
        statusCalls += mailboxId
        statusGate?.await()
        return statusHandler?.invoke(mailboxId) ?: statusResult
    }

    override suspend fun cancelImport(mailboxId: String): Result<ImportStatus> {
        cancelCalls += mailboxId
        cancelGate?.await()
        return cancelResult
    }

    override suspend fun retryFailed(mailboxId: String, password: String): Result<ImportStatus> {
        retryCalls += mailboxId to password
        retryGate?.await()
        return retryResult
    }

    override suspend fun dismissFailures(mailboxId: String): Result<ImportStatus> {
        dismissCalls += mailboxId
        dismissGate?.await()
        return dismissResult
    }
}

class FakeLastSenderStore(initial: Map<String, String> = emptyMap()) : com.sonicstarsolutions.agentic.inbox.domain.repository.LastSenderStore {
    val remembered = initial.toMutableMap()
    override suspend fun lastMailbox(domain: String): String? = remembered[domain.lowercase()]
    override suspend fun remember(domain: String, mailboxId: String) {
        remembered[domain.lowercase()] = mailboxId
    }
}
