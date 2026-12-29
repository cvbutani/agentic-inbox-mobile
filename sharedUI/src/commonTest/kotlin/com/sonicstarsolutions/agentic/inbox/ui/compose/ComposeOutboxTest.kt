package com.sonicstarsolutions.agentic.inbox.ui.compose

import com.sonicstarsolutions.agentic.inbox.data.network.ApiException
import com.sonicstarsolutions.agentic.inbox.domain.model.Draft
import com.sonicstarsolutions.agentic.inbox.domain.model.EmailDetail
import com.sonicstarsolutions.agentic.inbox.domain.model.Mailbox
import com.sonicstarsolutions.agentic.inbox.domain.model.OutboxKind
import com.sonicstarsolutions.agentic.inbox.ui.UiMessage
import com.sonicstarsolutions.agentic.inbox.domain.usecase.DeleteDraftUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.DeleteEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.EnqueueOutboxMessageUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ForwardEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetDraftUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetMailboxUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetMailboxesUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetThreadUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ProcessOutboxUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ReadAttachmentUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ReplyEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.SaveDraftUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ScheduleEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.SearchContactsUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.SendEmailUseCase
import com.sonicstarsolutions.agentic.inbox.testutil.FakeAttachmentRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeContactRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeDraftRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeEmailRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeLastSenderStore
import com.sonicstarsolutions.agentic.inbox.testutil.FakeMailboxRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeOutboxRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeScheduleRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeThreadRepository
import io.ktor.utils.io.errors.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
class ComposeOutboxTest {

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun original() = EmailDetail(
        id = "e1",
        subject = "Hello",
        sender = "Alice <alice@example.dev>",
        recipient = "me@example.dev",
        cc = null,
        bcc = null,
        date = "2026-07-16T00:00:00Z",
        read = true,
        starred = false,
        threadId = "t1",
        folderId = "inbox",
        body = "<p>Original</p>",
        attachments = emptyList(),
    )

    private fun draftMessage(id: String = "d1") = EmailDetail(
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
        folderId = "draft",
        body = "half-written draft",
        attachments = emptyList(),
        inReplyTo = null,
    )

    private fun TestScope.buildViewModel(
        mode: ComposeMode = ComposeMode.NEW,
        emailId: String? = null,
        threadId: String? = null,
        draftId: String? = null,
        emailRepository: FakeEmailRepository = FakeEmailRepository(),
        draftRepository: FakeDraftRepository = FakeDraftRepository(),
        outboxRepository: FakeOutboxRepository = FakeOutboxRepository(),
        threadRepository: FakeThreadRepository = FakeThreadRepository(result = Result.success(listOf(original()))),
        newIdempotencyKey: () -> String = { "key-1" },
    ): ComposeViewModel {
        val mailboxRepository = FakeMailboxRepository().apply {
            getMailboxResult = { Result.success(Mailbox(id = "mb1", email = "me@example.dev", name = "Me")) }
        }
        return ComposeViewModel(
            getMailbox = GetMailboxUseCase(mailboxRepository),
            getThread = GetThreadUseCase(threadRepository),
            sendEmailUseCase = SendEmailUseCase(emailRepository),
            replyEmailUseCase = ReplyEmailUseCase(emailRepository),
            forwardEmailUseCase = ForwardEmailUseCase(emailRepository),
            scheduleEmailUseCase = ScheduleEmailUseCase(FakeScheduleRepository()),
            searchContacts = SearchContactsUseCase(FakeContactRepository()),
            deleteEmailUseCase = DeleteEmailUseCase(emailRepository),
            saveDraftUseCase = SaveDraftUseCase(draftRepository),
            getDraftUseCase = GetDraftUseCase(draftRepository),
            deleteDraftUseCase = DeleteDraftUseCase(draftRepository),
            enqueueOutbox = EnqueueOutboxMessageUseCase(outboxRepository),
            getMailboxes = GetMailboxesUseCase(FakeMailboxRepository()),
            lastSenderStore = FakeLastSenderStore(),
            readAttachment = ReadAttachmentUseCase(FakeAttachmentRepository()),
            externalScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            mailboxId = "mb1",
            mode = mode,
            emailId = emailId,
            threadId = threadId,
            draftId = draftId,
            newIdempotencyKey = newIdempotencyKey,
        )
    }

    @Test
    fun `an offline send is queued with its request and idempotency key and closes the composer`() = runTest {
        val outbox = FakeOutboxRepository()
        val emails = FakeEmailRepository(sendResult = Result.failure(IOException("offline")))
        val viewModel = buildViewModel(emailRepository = emails, outboxRepository = outbox)
        viewModel.onToChanged("bob@example.dev")
        viewModel.onSubjectChanged("Lunch")
        viewModel.onBodyChanged("See you")
        viewModel.addAttachment("a.txt", "text/plain", "hi".encodeToByteArray())

        viewModel.send()

        val queued = outbox.getAll().single()
        assertEquals("key-1", queued.id)
        assertEquals("mb1", queued.mailboxId)
        assertEquals(OutboxKind.SEND, queued.kind)
        assertNull(queued.originalEmailId)
        assertEquals("key-1", queued.idempotencyKey)
        assertEquals(listOf("bob@example.dev"), queued.request.to)
        assertEquals("Lunch", queued.request.subject)
        assertEquals("See you", queued.request.body)
        assertEquals("a.txt", queued.request.attachments.single().filename)
        assertEquals("offline", queued.lastError)
        assertFalse(queued.failedPermanently)

        assertEquals("key-1", emails.sendCalls.single().idempotencyKey)
        val state = viewModel.state.value
        assertTrue(state.sent)
        assertTrue(state.queued)
        assertFalse(state.sending)
        assertNull(state.errorMessage)
    }

    @Test
    fun `a permanent 4xx failure is shown immediately instead of queued`() = runTest {
        val outbox = FakeOutboxRepository()
        val emails = FakeEmailRepository(sendResult = Result.failure(ApiException(400, "Bad recipient")))
        val viewModel = buildViewModel(emailRepository = emails, outboxRepository = outbox)
        viewModel.onToChanged("bad@example.dev")

        viewModel.send()

        assertTrue(outbox.getAll().isEmpty())
        val state = viewModel.state.value
        assertFalse(state.sent)
        assertFalse(state.queued)
        assertEquals(UiMessage.Text("Bad recipient"), state.errorMessage)
    }

    @Test
    fun `an unexpected local error is surfaced instead of queued`() = runTest {
        val outbox = FakeOutboxRepository()
        val emails = FakeEmailRepository(sendResult = Result.failure(IllegalStateException("serialization bug")))
        val viewModel = buildViewModel(emailRepository = emails, outboxRepository = outbox)
        viewModel.onToChanged("bob@example.dev")

        viewModel.send()

        assertTrue(outbox.getAll().isEmpty())
        val state = viewModel.state.value
        assertFalse(state.sent)
        assertFalse(state.queued)
        assertEquals(UiMessage.Text("serialization bug"), state.errorMessage)
    }

    @Test
    fun `a 5xx failure is queued so it can retry`() = runTest {
        val outbox = FakeOutboxRepository()
        val emails = FakeEmailRepository(sendResult = Result.failure(ApiException(502, "Delivery failed")))
        val viewModel = buildViewModel(emailRepository = emails, outboxRepository = outbox)
        viewModel.onToChanged("bob@example.dev")

        viewModel.send()

        assertEquals("Delivery failed", outbox.getAll().single().lastError)
        assertTrue(viewModel.state.value.queued)
    }

    @Test
    fun `an enqueue failure shows the error instead of leaving the composer stuck sending`() = runTest {
        val outbox = FakeOutboxRepository().apply { enqueueThrows = { IOException("disk full") } }
        val emails = FakeEmailRepository(sendResult = Result.failure(IOException("offline")))
        val viewModel = buildViewModel(emailRepository = emails, outboxRepository = outbox)
        viewModel.onToChanged("bob@example.dev")

        viewModel.send()

        assertTrue(outbox.getAll().isEmpty())
        val state = viewModel.state.value
        assertFalse(state.sent)
        assertFalse(state.queued)
        assertFalse(state.sending)
        assertEquals(UiMessage.Text("disk full"), state.errorMessage)
    }

    @Test
    fun `a rate-limited send is queued rather than treated as permanent`() = runTest {
        val outbox = FakeOutboxRepository()
        val emails = FakeEmailRepository(sendResult = Result.failure(ApiException(429, "Try again in 30 seconds", retryAfterSeconds = 30)))
        val viewModel = buildViewModel(emailRepository = emails, outboxRepository = outbox)
        viewModel.onToChanged("bob@example.dev")

        viewModel.send()

        val queued = outbox.getAll().single()
        assertEquals("Try again in 30 seconds", queued.lastError)
        assertFalse(queued.failedPermanently)
        assertTrue(viewModel.state.value.queued)
    }

    @Test
    fun `a queued reply remembers which message it answers`() = runTest {
        val outbox = FakeOutboxRepository()
        val emails = FakeEmailRepository(replyResult = Result.failure(IOException("offline")))
        val viewModel = buildViewModel(
            mode = ComposeMode.REPLY,
            emailId = "e1",
            threadId = "t1",
            emailRepository = emails,
            outboxRepository = outbox,
        )

        viewModel.send()

        val queued = outbox.getAll().single()
        assertEquals(OutboxKind.REPLY, queued.kind)
        assertEquals("e1", queued.originalEmailId)
        assertEquals("key-1", emails.replyCalls.single().idempotencyKey)
        assertTrue(viewModel.state.value.queued)
    }

    @Test
    fun `queuing removes the local composer draft without marking it for server deletion`() = runTest {
        val drafts = FakeDraftRepository(
            initial = listOf(
                Draft(
                    id = "draft-1",
                    mailboxId = "mb1",
                    to = "bob@example.dev",
                    subject = "Draft",
                    body = "Hello",
                    mode = ComposeMode.NEW.name,
                    updatedAt = 1L,
                ),
            ),
        )
        val outbox = FakeOutboxRepository()
        val emails = FakeEmailRepository(sendResult = Result.failure(IOException("offline")))
        val viewModel = buildViewModel(
            draftId = "draft-1",
            emailRepository = emails,
            draftRepository = drafts,
            outboxRepository = outbox,
        )
        advanceUntilIdle()

        viewModel.send()

        val queued = outbox.getAll().single()
        assertNull(queued.sourceDraftId, "a local draft id must never be sent to the server delete endpoint")
        assertNull(drafts.get("draft-1"))
        assertNull(viewModel.state.value.draftId)
    }

    @Test
    fun `queuing an EDIT_DRAFT send records the server draft and deletes it after outbox succeeds`() = runTest {
        val outbox = FakeOutboxRepository()
        val emails = FakeEmailRepository(sendResult = Result.failure(IOException("offline")))
        val viewModel = buildViewModel(
            mode = ComposeMode.EDIT_DRAFT,
            emailId = "d1",
            threadId = "t1",
            emailRepository = emails,
            outboxRepository = outbox,
            threadRepository = FakeThreadRepository(result = Result.success(listOf(draftMessage("d1")))),
        )
        advanceUntilIdle()

        viewModel.send()

        val queued = outbox.getAll().single()
        assertEquals("d1", queued.sourceDraftId)
        assertEquals(OutboxKind.SEND, queued.kind)
        assertEquals("key-1", emails.sendCalls.single().idempotencyKey)

        emails.sendResult = Result.success(Unit)
        ProcessOutboxUseCase(
            outbox = outbox,
            sendEmail = SendEmailUseCase(emails),
            replyEmail = ReplyEmailUseCase(emails),
            forwardEmail = ForwardEmailUseCase(emails),
            deleteEmail = DeleteEmailUseCase(emails),
        ).processAll()

        assertTrue(outbox.getAll().isEmpty())
        assertEquals(listOf(FakeEmailRepository.DeleteCall("mb1", "d1")), emails.deleteCalls)
    }
}
