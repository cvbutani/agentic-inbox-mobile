package com.sonicstarsolutions.agentic.inbox.ui.compose

import com.sonicstarsolutions.agentic.inbox.domain.model.Draft
import com.sonicstarsolutions.agentic.inbox.domain.model.EmailDetail
import com.sonicstarsolutions.agentic.inbox.domain.model.Mailbox
import com.sonicstarsolutions.agentic.inbox.domain.model.SystemFolders
import com.sonicstarsolutions.agentic.inbox.domain.usecase.DeleteDraftUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.DeleteEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.EnqueueOutboxMessageUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ForwardEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetDraftUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetMailboxUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetMailboxesUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetThreadUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ReadAttachmentUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ReplyEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.SaveDraftUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ScheduleEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.SearchContactsUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.SendEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.SyncDraftUseCase
import com.sonicstarsolutions.agentic.inbox.testutil.FakeAttachmentRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeContactRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeDraftRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeDraftSyncRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeEmailRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeLastSenderStore
import com.sonicstarsolutions.agentic.inbox.testutil.FakeMailboxRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeOutboxRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeScheduleRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeThreadRepository
import io.ktor.utils.io.errors.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ComposeDraftSyncTest {

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun draftMessage(
        id: String = "server-draft-1",
        inReplyTo: String? = "orig1",
        body: String = "half-written reply",
    ) = EmailDetail(
        id = id,
        subject = "Re: Hello",
        sender = "me@example.dev",
        recipient = "bob@example.dev",
        cc = null,
        bcc = null,
        date = "2026-07-17T00:00:00Z",
        read = true,
        starred = false,
        threadId = "t1",
        folderId = SystemFolders.DRAFT,
        body = body,
        attachments = emptyList(),
        inReplyTo = inReplyTo,
    )

    private fun TestScope.buildViewModel(
        mode: ComposeMode = ComposeMode.NEW,
        emailId: String? = null,
        threadId: String? = null,
        draftId: String? = null,
        drafts: FakeDraftRepository,
        remote: FakeDraftSyncRepository,
        emailRepository: FakeEmailRepository = FakeEmailRepository(),
        outboxRepository: FakeOutboxRepository? = null,
        threadRepository: FakeThreadRepository = FakeThreadRepository(),
        newDraftId: () -> String = { "draft-1" },
        clock: (() -> Long)? = null,
        syncOut: ((SyncDraftUseCase) -> Unit)? = null,
    ): ComposeViewModel {
        val mailboxRepository = FakeMailboxRepository().apply {
            getMailboxResult = { Result.success(Mailbox(id = "mb1", email = "me@example.dev", name = "Me")) }
        }
        val sync = SyncDraftUseCase(drafts, remote)
        syncOut?.invoke(sync)
        var updatedAt = 100L
        val nowProvider = clock ?: { updatedAt++ }
        return ComposeViewModel(
            getMailbox = GetMailboxUseCase(mailboxRepository),
            getThread = GetThreadUseCase(threadRepository),
            sendEmailUseCase = SendEmailUseCase(emailRepository),
            replyEmailUseCase = ReplyEmailUseCase(emailRepository),
            forwardEmailUseCase = ForwardEmailUseCase(emailRepository),
            scheduleEmailUseCase = ScheduleEmailUseCase(FakeScheduleRepository()),
            searchContacts = SearchContactsUseCase(FakeContactRepository()),
            deleteEmailUseCase = DeleteEmailUseCase(emailRepository),
            saveDraftUseCase = SaveDraftUseCase(drafts),
            getDraftUseCase = GetDraftUseCase(drafts),
            deleteDraftUseCase = DeleteDraftUseCase(drafts, sync),
            enqueueOutbox = outboxRepository?.let { EnqueueOutboxMessageUseCase(it) },
            syncDraft = sync,
            getMailboxes = GetMailboxesUseCase(FakeMailboxRepository()),
            lastSenderStore = FakeLastSenderStore(),
            readAttachment = ReadAttachmentUseCase(FakeAttachmentRepository()),
            externalScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            mailboxId = "mb1",
            mode = mode,
            emailId = emailId,
            threadId = threadId,
            draftId = draftId,
            newDraftId = newDraftId,
            now = nowProvider,
        )
    }

    @Test
    fun `a draft autosaved on mobile is created on the server with the same id`() = runTest {
        val drafts = FakeDraftRepository()
        val remote = FakeDraftSyncRepository()
        val viewModel = buildViewModel(drafts = drafts, remote = remote)

        viewModel.onToChanged("bob@example.dev")
        viewModel.onSubjectChanged("Lunch")
        viewModel.onBodyChanged("Hello there")
        advanceTimeBy(ComposeViewModel.AUTOSAVE_DEBOUNCE_MILLIS + 1)
        advanceUntilIdle()

        val (mailboxId, pushed) = remote.createCalls.single()
        assertEquals("mb1", mailboxId)
        assertEquals("draft-1", pushed.id)
        assertEquals("bob@example.dev", pushed.to)
        assertEquals("Lunch", pushed.subject)
        assertEquals("Hello there", pushed.body)
        assertFalse(pushed.serverSynced, "creation is the first time the server learns this draft id")

        val stored = drafts.get("draft-1")!!
        assertTrue(stored.serverSynced)
        assertFalse(stored.pendingSync)
        assertTrue(remote.updateCalls.isEmpty())
    }

    @Test
    fun `a legacy resumed EDIT_DRAFT self-reference is ignored when sending`() = runTest {
        val legacy = Draft(
            id = "d1",
            mailboxId = "mb1",
            to = "bob@example.dev",
            subject = "Re: Hello",
            body = "edited draft",
            mode = "EDIT_DRAFT",
            originalEmailId = "d1",
            threadId = "t1",
            updatedAt = 10L,
            serverSynced = true,
            pendingSync = true,
        )
        val drafts = FakeDraftRepository(initial = listOf(legacy))
        val remote = FakeDraftSyncRepository()
        val emails = FakeEmailRepository()
        val viewModel = buildViewModel(
            mode = ComposeMode.EDIT_DRAFT,
            emailId = "d1",
            threadId = "t1",
            draftId = "d1",
            drafts = drafts,
            remote = remote,
            emailRepository = emails,
        )
        advanceUntilIdle()

        viewModel.send()
        advanceUntilIdle()

        assertTrue(emails.replyCalls.isEmpty())
        assertEquals(1, emails.sendCalls.size)
    }

    @Test
    fun `reopening a synced draft refreshes it from the server so web edits are not overwritten`() = runTest {
        val stale = Draft(
            id = "d1",
            mailboxId = "mb2",
            to = "bob@example.dev",
            subject = "Old subject",
            body = "old body",
            mode = "NEW",
            updatedAt = 50L,
            serverSynced = true,
            pendingSync = false,
        )
        val drafts = FakeDraftRepository(initial = listOf(stale))
        val remote = FakeDraftSyncRepository()
        val threadRepository = FakeThreadRepository(
            result = Result.success(
                listOf(
                    draftMessage(id = "d1", inReplyTo = null, body = "web body").copy(
                        subject = "Web subject",
                        recipient = "carol@example.dev",
                        cc = "dave@example.dev",
                    ),
                ),
            ),
        )
        val viewModel = buildViewModel(
            mode = ComposeMode.NEW,
            draftId = "d1",
            drafts = drafts,
            remote = remote,
            threadRepository = threadRepository,
        )
        advanceUntilIdle()

        assertEquals("web body", viewModel.state.value.body)
        assertEquals("Web subject", viewModel.state.value.subject)
        assertEquals("carol@example.dev", viewModel.state.value.to)
        assertEquals("dave@example.dev", viewModel.state.value.cc)
        assertEquals("mb2", threadRepository.calls.single().mailboxId)
        assertEquals("d1", threadRepository.calls.single().emailId)
        assertTrue(threadRepository.calls.single().threadId == null)
        val refreshed = drafts.get("d1")!!
        assertEquals("web body", refreshed.body)
        assertFalse(refreshed.pendingSync)
        assertTrue(refreshed.serverSynced)

        viewModel.onBodyChanged("web body + mobile edit")
        advanceTimeBy(ComposeViewModel.AUTOSAVE_DEBOUNCE_MILLIS + 1)
        advanceUntilIdle()

        assertTrue(remote.createCalls.isEmpty())
        val pushed = remote.updateCalls.single().second
        assertEquals("web body + mobile edit", pushed.body)
        assertEquals("carol@example.dev", pushed.to)
        assertEquals("Web subject", pushed.subject)
    }


    @Test
    fun `queuing an EDIT_DRAFT send offline leaves the server draft for outbox cleanup`() = runTest {
        val drafts = FakeDraftRepository()
        val remote = FakeDraftSyncRepository()
        val emails = FakeEmailRepository(
            sendResult = Result.failure(IOException("offline")),
            replyResult = Result.failure(IOException("offline")),
        )
        val outbox = FakeOutboxRepository()
        val viewModel = buildViewModel(
            mode = ComposeMode.EDIT_DRAFT,
            emailId = "server-draft-1",
            threadId = "t1",
            drafts = drafts,
            remote = remote,
            emailRepository = emails,
            outboxRepository = outbox,
            threadRepository = FakeThreadRepository(result = Result.success(listOf(draftMessage()))),
        )
        advanceUntilIdle()

        viewModel.send()
        advanceUntilIdle()

        assertEquals("server-draft-1", outbox.getAll().single().sourceDraftId)
        assertTrue(remote.deleteCalls.isEmpty(), "outbox owns the server draft cleanup after send succeeds")
        assertTrue(drafts.pendingDeletions("mb1").isEmpty(), "no tombstone may be queued for an outbox-owned draft")
    }

    @Test
    fun `refreshing a synced draft whose id became a sent message keeps the local copy as a conflict`() = runTest {
        val stale = Draft(
            id = "d1",
            mailboxId = "mb1",
            to = "bob@example.dev",
            subject = "Draft",
            body = "local draft body",
            mode = "EDIT_DRAFT",
            originalEmailId = "orig1",
            threadId = "t1",
            updatedAt = 50L,
            serverSynced = true,
            pendingSync = false,
        )
        val drafts = FakeDraftRepository(initial = listOf(stale))
        val remote = FakeDraftSyncRepository()
        val viewModel = buildViewModel(
            mode = ComposeMode.EDIT_DRAFT,
            emailId = "d1",
            threadId = "t1",
            draftId = "d1",
            drafts = drafts,
            remote = remote,
            threadRepository = FakeThreadRepository(
                result = Result.success(
                    listOf(draftMessage(id = "d1", inReplyTo = "orig1", body = "sent message body").copy(folderId = SystemFolders.SENT)),
                ),
            ),
        )
        advanceUntilIdle()

        assertEquals("local draft body", viewModel.state.value.body)
        val stored = drafts.get("d1")!!
        assertTrue(stored.syncConflict)
        assertFalse(stored.pendingSync)
        assertEquals("local draft body", stored.body)
    }

    @Test
    fun `an offline autosave stays queued and a later edit syncs it`() = runTest {
        val drafts = FakeDraftRepository()
        val remote = FakeDraftSyncRepository().apply {
            createResult = { Result.failure(IllegalStateException("offline")) }
        }
        val viewModel = buildViewModel(drafts = drafts, remote = remote)

        viewModel.onToChanged("bob@example.dev")
        viewModel.onBodyChanged("first")
        advanceTimeBy(ComposeViewModel.AUTOSAVE_DEBOUNCE_MILLIS + 1)
        advanceUntilIdle()

        assertEquals("first", drafts.get("draft-1")!!.body)
        assertTrue(drafts.get("draft-1")!!.pendingSync)
        assertFalse(drafts.get("draft-1")!!.serverSynced)

        remote.createResult = { Result.success(Unit) }
        viewModel.onBodyChanged("first, then online")
        advanceTimeBy(ComposeViewModel.AUTOSAVE_DEBOUNCE_MILLIS + 1)
        advanceUntilIdle()

        assertEquals(2, remote.createCalls.size)
        assertEquals("first, then online", remote.createCalls.last().second.body)
        assertTrue(drafts.get("draft-1")!!.serverSynced)
        assertFalse(drafts.get("draft-1")!!.pendingSync)
    }

    @Test
    fun `editing a server draft updates the same draft id instead of creating a new one`() = runTest {
        val drafts = FakeDraftRepository()
        val remote = FakeDraftSyncRepository()
        val threadRepository = FakeThreadRepository(result = Result.success(listOf(draftMessage())))
        val viewModel = buildViewModel(
            mode = ComposeMode.EDIT_DRAFT,
            emailId = "server-draft-1",
            threadId = "t1",
            drafts = drafts,
            remote = remote,
            threadRepository = threadRepository,
        )
        advanceUntilIdle()
        assertEquals("server-draft-1", viewModel.state.value.draftId)

        viewModel.onBodyChanged("edited reply")
        advanceTimeBy(ComposeViewModel.AUTOSAVE_DEBOUNCE_MILLIS + 1)
        advanceUntilIdle()

        assertTrue(remote.createCalls.isEmpty())
        val (_, pushed) = remote.updateCalls.single()
        assertEquals("server-draft-1", pushed.id)
        assertEquals("edited reply", pushed.body)
        assertEquals("orig1", pushed.originalEmailId)
        assertEquals("t1", pushed.threadId)
        assertTrue(pushed.serverSynced)

        val stored = drafts.get("server-draft-1")!!
        assertEquals("edited reply", stored.body)
        assertFalse(stored.pendingSync)
    }

    @Test
    fun `offline edits to a server draft are queued and pushed when the draft is reopened`() = runTest {
        val drafts = FakeDraftRepository()
        val remote = FakeDraftSyncRepository().apply {
            updateResult = { Result.failure(IllegalStateException("offline")) }
        }
        val first = buildViewModel(
            mode = ComposeMode.EDIT_DRAFT,
            emailId = "server-draft-1",
            threadId = "t1",
            drafts = drafts,
            remote = remote,
            threadRepository = FakeThreadRepository(result = Result.success(listOf(draftMessage()))),
        )
        advanceUntilIdle()

        first.onBodyChanged("written on a plane")
        advanceTimeBy(ComposeViewModel.AUTOSAVE_DEBOUNCE_MILLIS + 1)
        advanceUntilIdle()

        val queued = drafts.get("server-draft-1")!!
        assertEquals("written on a plane", queued.body)
        assertTrue(queued.pendingSync)

        remote.updateResult = { Result.success(Unit) }
        val second = buildViewModel(
            mode = ComposeMode.EDIT_DRAFT,
            emailId = "server-draft-1",
            threadId = "t1",
            drafts = drafts,
            remote = remote,
            threadRepository = FakeThreadRepository(result = Result.failure(RuntimeException("should not fetch"))),
        )
        advanceUntilIdle()

        assertEquals("written on a plane", second.state.value.body)
        assertFalse(drafts.get("server-draft-1")!!.pendingSync)
        assertEquals("written on a plane", remote.updateCalls.last().second.body)
    }

    @Test
    fun `discarding a synced draft deletes it from the server`() = runTest {
        val drafts = FakeDraftRepository()
        val remote = FakeDraftSyncRepository()
        val viewModel = buildViewModel(drafts = drafts, remote = remote)
        viewModel.onToChanged("bob@example.dev")
        viewModel.onBodyChanged("discard me")
        advanceTimeBy(ComposeViewModel.AUTOSAVE_DEBOUNCE_MILLIS + 1)
        advanceUntilIdle()

        viewModel.discardDraft()
        advanceUntilIdle()

        assertEquals(listOf("mb1" to "draft-1"), remote.deleteCalls)
        assertEquals(null, drafts.get("draft-1"))
    }

    @Test
    fun `discard waits for an in-flight save then deletes the server draft without recreating it`() = runTest {
        val drafts = FakeDraftRepository()
        val gate = CompletableDeferred<Unit>()
        val remote = FakeDraftSyncRepository().apply { this.gate = gate }
        val viewModel = buildViewModel(drafts = drafts, remote = remote)
        viewModel.onToChanged("bob@example.dev")
        viewModel.onBodyChanged("discard while saving")

        // saveDraftNow runs on the app-lifetime scope, so discard cannot simply cancel it.
        viewModel.saveDraftNow()
        advanceUntilIdle()
        assertEquals(1, remote.createCalls.size, "precondition: create is in flight")
        assertTrue(remote.deleteCalls.isEmpty())

        viewModel.discardDraft()
        advanceUntilIdle()
        assertTrue(remote.deleteCalls.isEmpty(), "delete must wait for the in-flight create")

        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, remote.createCalls.size)
        assertTrue(remote.updateCalls.isEmpty())
        assertEquals(listOf("mb1" to "draft-1"), remote.deleteCalls)
        assertEquals(null, drafts.get("draft-1"))
        assertTrue(drafts.pendingDeletions("mb1").isEmpty())
    }

    @Test
    fun `clearing a draft releases the composer to retype while its server delete waits`() = runTest {
        val other = Draft(
            id = "other",
            mailboxId = "mb1",
            to = "dave@example.dev",
            body = "other draft",
            mode = "NEW",
            updatedAt = 1L,
            pendingSync = true,
        )
        val drafts = FakeDraftRepository(initial = listOf(other))
        val remote = FakeDraftSyncRepository()
        var nextId = 0
        var sync: SyncDraftUseCase? = null
        val viewModel = buildViewModel(
            drafts = drafts,
            remote = remote,
            newDraftId = { "draft-${++nextId}" },
            syncOut = { sync = it },
        )
        viewModel.onToChanged("bob@example.dev")
        viewModel.onBodyChanged("first draft")
        viewModel.saveDraftNow()
        advanceUntilIdle()
        assertEquals("draft-1", viewModel.state.value.draftId)

        // Hold the network lock behind another draft's slow push.
        val gate = CompletableDeferred<Unit>()
        remote.gate = gate
        val createsBefore = remote.createCalls.size
        val otherPush = launch { sync!!(drafts.get("other")!!) }
        testScheduler.runCurrent()
        assertEquals(createsBefore + 1, remote.createCalls.size, "precondition: the other push holds the network lock")
        assertEquals("other", remote.createCalls.last().second.id)

        viewModel.onToChanged("")
        viewModel.onBodyChanged("")
        viewModel.saveDraftNow()
        assertNull(viewModel.state.value.draftId, "clearing the draft must release the composer immediately")

        viewModel.onToChanged("carol@example.dev")
        viewModel.onBodyChanged("retyped while delete waits")
        viewModel.saveDraftNow()
        assertEquals("draft-2", viewModel.state.value.draftId)
        assertEquals("retyped while delete waits", drafts.get("draft-2")?.body)

        gate.complete(Unit)
        otherPush.join()
        advanceUntilIdle()

        assertEquals("draft-2", viewModel.state.value.draftId)
        assertNull(drafts.get("draft-1"))
        assertEquals(listOf("mb1" to "draft-1"), remote.deleteCalls)
        assertTrue(remote.createCalls.any { it.second.id == "draft-2" })
    }

    @Test
    fun `send cleanup waits for an in-flight save then deletes the server draft`() = runTest {
        val drafts = FakeDraftRepository()
        val gate = CompletableDeferred<Unit>()
        val remote = FakeDraftSyncRepository().apply { this.gate = gate }
        val emails = FakeEmailRepository()
        val viewModel = buildViewModel(drafts = drafts, remote = remote, emailRepository = emails)
        viewModel.onToChanged("bob@example.dev")
        viewModel.onBodyChanged("send while saving")

        viewModel.saveDraftNow()
        advanceUntilIdle()
        assertEquals(1, remote.createCalls.size, "precondition: create is in flight")

        viewModel.send()
        advanceUntilIdle()
        assertTrue(remote.deleteCalls.isEmpty(), "cleanup must wait for the in-flight create")
        assertTrue(emails.sendCalls.isNotEmpty())

        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(1, remote.createCalls.size)
        assertEquals(listOf("mb1" to "draft-1"), remote.deleteCalls)
        assertEquals(null, drafts.get("draft-1"))
        assertTrue(viewModel.state.value.sent)
        assertFalse(viewModel.state.value.sending)
    }

    @Test
    fun `discarding an edited server draft deletes it through the sync boundary`() = runTest {
        val drafts = FakeDraftRepository()
        val gate = CompletableDeferred<Unit>()
        val remote = FakeDraftSyncRepository().apply { this.gate = gate }
        val viewModel = buildViewModel(
            mode = ComposeMode.EDIT_DRAFT,
            emailId = "server-draft-1",
            threadId = "t1",
            drafts = drafts,
            remote = remote,
            threadRepository = FakeThreadRepository(result = Result.success(listOf(draftMessage()))),
        )
        advanceUntilIdle()
        viewModel.onBodyChanged("edited then discarded")
        viewModel.saveDraftNow()
        advanceUntilIdle()
        assertEquals(1, remote.updateCalls.size, "precondition: update is in flight")

        viewModel.discardDraft()
        advanceUntilIdle()
        assertTrue(remote.deleteCalls.isEmpty())

        gate.complete(Unit)
        advanceUntilIdle()

        assertTrue(remote.createCalls.isEmpty())
        assertEquals(1, remote.updateCalls.size)
        assertEquals(listOf("mb1" to "server-draft-1"), remote.deleteCalls)
        assertEquals(null, drafts.get("server-draft-1"))
        assertTrue(drafts.pendingDeletions("mb1").isEmpty())
    }

    @Test
    fun `discard during a blocked local save leaves the row deleted and never recreated`() = runTest {
        val drafts = FakeDraftRepository()
        val gate = CompletableDeferred<Unit>()
        drafts.saveGate = gate
        val remote = FakeDraftSyncRepository()
        var sync: SyncDraftUseCase? = null
        val viewModel = buildViewModel(drafts = drafts, remote = remote, syncOut = { sync = it })
        viewModel.onToChanged("bob@example.dev")
        viewModel.onBodyChanged("saved while discarding")

        viewModel.saveDraftNow()
        advanceUntilIdle()
        assertEquals(1, drafts.saveCalls.size, "precondition: local save is blocked")
        assertNull(drafts.get("draft-1"))

        viewModel.discardDraft()
        advanceUntilIdle()
        assertTrue(remote.deleteCalls.isEmpty(), "delete waits for the save holding the mutex")

        gate.complete(Unit)
        advanceUntilIdle()

        assertNull(drafts.get("draft-1"))
        assertTrue(remote.createCalls.isEmpty(), "a stale save must not push a create after discard")
        assertTrue(remote.updateCalls.isEmpty(), "a stale save must not push an update after discard")
        assertEquals(listOf("mb1" to "draft-1"), remote.deleteCalls)
        assertTrue(drafts.pendingDeletions("mb1").isEmpty())
        val creates = remote.createCalls.size
        val updates = remote.updateCalls.size
        val deletes = remote.deleteCalls.size

        sync!!.syncPending("mb1")
        advanceUntilIdle()

        assertNull(drafts.get("draft-1"))
        assertEquals(creates, remote.createCalls.size, "a retry must not recreate the draft")
        assertEquals(updates, remote.updateCalls.size)
        assertEquals(deletes, remote.deleteCalls.size, "cleanup already succeeded; no extra retry")
    }

    @Test
    fun `send cleanup during a blocked local save leaves the row deleted and never recreated`() = runTest {
        val drafts = FakeDraftRepository()
        val gate = CompletableDeferred<Unit>()
        drafts.saveGate = gate
        val remote = FakeDraftSyncRepository()
        var sync: SyncDraftUseCase? = null
        val viewModel = buildViewModel(
            drafts = drafts,
            remote = remote,
            emailRepository = FakeEmailRepository(),
            syncOut = { sync = it },
        )
        viewModel.onToChanged("bob@example.dev")
        viewModel.onBodyChanged("sent while saving")

        viewModel.saveDraftNow()
        advanceUntilIdle()
        assertEquals(1, drafts.saveCalls.size, "precondition: local save is blocked")

        viewModel.send()
        advanceUntilIdle()
        assertTrue(remote.deleteCalls.isEmpty(), "cleanup waits for the save holding the mutex")

        gate.complete(Unit)
        advanceUntilIdle()

        assertNull(drafts.get("draft-1"))
        assertTrue(viewModel.state.value.sent)
        assertTrue(remote.createCalls.isEmpty(), "a stale save must not push a create after send")
        assertTrue(remote.updateCalls.isEmpty(), "a stale save must not push an update after send")
        assertEquals(listOf("mb1" to "draft-1"), remote.deleteCalls)
        assertTrue(drafts.pendingDeletions("mb1").isEmpty())
        val creates = remote.createCalls.size
        val updates = remote.updateCalls.size
        val deletes = remote.deleteCalls.size

        sync!!.syncPending("mb1")
        advanceUntilIdle()

        assertNull(drafts.get("draft-1"))
        assertEquals(creates, remote.createCalls.size)
        assertEquals(updates, remote.updateCalls.size)
        assertEquals(deletes, remote.deleteCalls.size)
    }

    @Test
    fun `consecutive saves get strictly increasing timestamps even with a frozen clock`() = runTest {
        val drafts = FakeDraftRepository()
        val remote = FakeDraftSyncRepository()
        val viewModel = buildViewModel(drafts = drafts, remote = remote, clock = { 1_000L })
        viewModel.onToChanged("bob@example.dev")
        viewModel.onBodyChanged("first")
        viewModel.saveDraftNow()
        advanceUntilIdle()
        viewModel.onBodyChanged("second")
        viewModel.saveDraftNow()
        advanceUntilIdle()

        assertEquals(listOf(1_000L, 1_001L), drafts.saveCalls.map { it.updatedAt })
        assertFalse(drafts.get("draft-1")!!.pendingSync)
        assertEquals("second", remote.updateCalls.last().second.body)
    }
}
