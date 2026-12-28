package com.sonicstarsolutions.agentic.inbox.ui.compose

import com.sonicstarsolutions.agentic.inbox.domain.model.EmailDetail
import com.sonicstarsolutions.agentic.inbox.domain.model.Mailbox
import com.sonicstarsolutions.agentic.inbox.domain.usecase.DeleteDraftUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.DeleteEmailUseCase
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
import com.sonicstarsolutions.agentic.inbox.testutil.FakeAttachmentRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeContactRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeDraftRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeEmailRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeLastSenderStore
import com.sonicstarsolutions.agentic.inbox.testutil.FakeMailboxRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeScheduleRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeThreadRepository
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
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ComposeRichSendTest {

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val original = EmailDetail(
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
        body = "<p>Original <b>body</b></p>",
        attachments = emptyList(),
    )

    private fun TestScope.buildViewModel(
        mailbox: Mailbox = Mailbox(id = "mb1", email = "me@example.dev", name = "Me"),
        emails: FakeEmailRepository = FakeEmailRepository(),
        thread: FakeThreadRepository = FakeThreadRepository(result = Result.success(listOf(original))),
        mode: ComposeMode = ComposeMode.NEW,
    ): ComposeViewModel = ComposeViewModel(
        getMailbox = GetMailboxUseCase(
            FakeMailboxRepository().apply { getMailboxResult = { Result.success(mailbox) } },
        ),
        getThread = GetThreadUseCase(thread),
        sendEmailUseCase = SendEmailUseCase(emails),
        replyEmailUseCase = ReplyEmailUseCase(emails),
        forwardEmailUseCase = ForwardEmailUseCase(emails),
        scheduleEmailUseCase = ScheduleEmailUseCase(FakeScheduleRepository()),
        searchContacts = SearchContactsUseCase(FakeContactRepository()),
        deleteEmailUseCase = DeleteEmailUseCase(emails),
        saveDraftUseCase = SaveDraftUseCase(FakeDraftRepository()),
        getDraftUseCase = GetDraftUseCase(FakeDraftRepository()),
        deleteDraftUseCase = DeleteDraftUseCase(FakeDraftRepository()),
        getMailboxes = GetMailboxesUseCase(FakeMailboxRepository()),
        lastSenderStore = FakeLastSenderStore(),
        readAttachment = ReadAttachmentUseCase(FakeAttachmentRepository()),
        externalScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        mailboxId = "mb1",
        mode = mode,
        emailId = if (mode == ComposeMode.NEW) null else "e1",
        threadId = if (mode == ComposeMode.NEW) null else "t1",
    )

    @Test
    fun `markdown formatting is sent as html with a plain-text fallback`() = runTest {
        val emails = FakeEmailRepository()
        val viewModel = buildViewModel(emails = emails)
        viewModel.onToChanged("bob@example.dev")
        viewModel.onSubjectChanged("Hi")
        viewModel.onBodyChanged("**Bold** and [site](https://example.dev)")

        viewModel.send()
        advanceUntilIdle()

        val request = emails.sendCalls.single().request
        assertEquals("Bold and site (https://example.dev)", request.body)
        assertTrue(request.htmlBody.orEmpty().contains("<strong>Bold</strong>"), request.htmlBody)
        assertTrue(request.htmlBody.orEmpty().contains("<a href=\"https://example.dev\">site</a>"), request.htmlBody)
    }

    @Test
    fun `an html signature is sent as rich html and keeps the separator in the text part`() = runTest {
        val emails = FakeEmailRepository()
        val mailbox = Mailbox(
            id = "mb1",
            email = "me@example.dev",
            name = "Me",
            signatureEnabled = true,
            signatureText = "Alex",
            signatureHtml = "<b>Alex</b> <a href=\"https://acme.dev\">Acme</a>",
        )
        val viewModel = buildViewModel(mailbox = mailbox, emails = emails)
        viewModel.onToChanged("bob@example.dev")
        viewModel.onSubjectChanged("Hi")
        viewModel.onBodyChanged("Hello" + viewModel.state.value.body)

        viewModel.send()
        advanceUntilIdle()

        val request = emails.sendCalls.single().request
        assertEquals("Hello\n\n-- \nAlex", request.body)
        val html = request.htmlBody.orEmpty()
        assertTrue(html.contains("<p>Hello</p>"), html)
        assertTrue(html.contains("<div>-- <br><b>Alex</b> <a href=\"https://acme.dev\">Acme</a></div>"), html)
        assertFalse(html.contains("-- \nAlex"), html)
    }

    @Test
    fun `an html-only signature still shows editable text and sends as html`() = runTest {
        val emails = FakeEmailRepository()
        val mailbox = Mailbox(
            id = "mb1",
            email = "me@example.dev",
            name = "Me",
            signatureEnabled = true,
            signatureText = null,
            signatureHtml = "<b>Alex</b>",
        )
        val viewModel = buildViewModel(mailbox = mailbox, emails = emails)
        assertTrue(viewModel.state.value.body.contains("Alex"), viewModel.state.value.body)
        viewModel.onToChanged("bob@example.dev")
        viewModel.onBodyChanged("Hello" + viewModel.state.value.body)

        viewModel.send()
        advanceUntilIdle()

        val request = emails.sendCalls.single().request
        assertTrue(request.body.contains("-- \nAlex"), request.body)
        assertTrue(request.htmlBody.orEmpty().contains("<div>-- <br><b>Alex</b></div>"), request.htmlBody)
    }

    @Test
    fun `a reply keeps the quoted original in html and escapes its angle brackets`() = runTest {
        val emails = FakeEmailRepository()
        val viewModel = buildViewModel(emails = emails, mode = ComposeMode.REPLY)
        viewModel.onSubjectChanged("Re: Hello")
        viewModel.onBodyChanged("Thanks" + viewModel.state.value.body)

        viewModel.send()
        advanceUntilIdle()

        val request = emails.replyCalls.single().request
        val html = request.htmlBody.orEmpty()
        assertTrue(html.contains("<p>Thanks</p>"), html)
        assertTrue(html.contains("<blockquote>"), html)
        assertTrue(html.contains("From: Alice &lt;alice@example.dev&gt;"), html)
        assertTrue(request.body.contains("Original body"), request.body)
    }
}
