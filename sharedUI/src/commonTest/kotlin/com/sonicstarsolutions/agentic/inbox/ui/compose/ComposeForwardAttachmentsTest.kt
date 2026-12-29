package com.sonicstarsolutions.agentic.inbox.ui.compose

import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.compose_error_attach_missing
import com.sonicstarsolutions.agentic.inbox.domain.model.EmailAttachment
import com.sonicstarsolutions.agentic.inbox.ui.UiMessage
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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ComposeForwardAttachmentsTest {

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
        subject = "Files",
        sender = "alice@example.dev",
        recipient = "me@example.dev",
        cc = null,
        bcc = null,
        date = "2026-07-16T00:00:00Z",
        read = true,
        starred = false,
        threadId = "t1",
        folderId = "inbox",
        body = "<p>See attached</p>",
        attachments = listOf(EmailAttachment(id = "a1", filename = "a.pdf", mimetype = "application/pdf", size = 3)),
    )

    private fun TestScope.buildViewModel(
        mode: ComposeMode,
        attachments: FakeAttachmentRepository,
        emails: FakeEmailRepository = FakeEmailRepository(),
        drafts: FakeDraftRepository = FakeDraftRepository(),
        draftId: String? = null,
    ): ComposeViewModel = ComposeViewModel(
        getMailbox = GetMailboxUseCase(
            FakeMailboxRepository().apply {
                getMailboxResult = { Result.success(Mailbox(id = "mb1", email = "me@example.dev", name = "Me")) }
            },
        ),
        getThread = GetThreadUseCase(FakeThreadRepository(result = Result.success(listOf(original)))),
        sendEmailUseCase = SendEmailUseCase(emails),
        replyEmailUseCase = ReplyEmailUseCase(emails),
        forwardEmailUseCase = ForwardEmailUseCase(emails),
        scheduleEmailUseCase = ScheduleEmailUseCase(FakeScheduleRepository()),
        searchContacts = SearchContactsUseCase(FakeContactRepository()),
        deleteEmailUseCase = DeleteEmailUseCase(emails),
        saveDraftUseCase = SaveDraftUseCase(drafts),
        getDraftUseCase = GetDraftUseCase(drafts),
        deleteDraftUseCase = DeleteDraftUseCase(drafts),
        getMailboxes = GetMailboxesUseCase(FakeMailboxRepository()),
        lastSenderStore = FakeLastSenderStore(),
        readAttachment = ReadAttachmentUseCase(attachments),
        externalScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        mailboxId = "mb1",
        mode = mode,
        emailId = "e1",
        threadId = "t1",
        draftId = draftId,
    )

    @Test
    fun `forwarding carries the original files along`() = runTest {
        val viewModel = buildViewModel(ComposeMode.FORWARD, FakeAttachmentRepository())

        val attached = viewModel.state.value.attachments.single()
        assertEquals("a.pdf", attached.filename)
        assertEquals("application/pdf", attached.mimeType)
        assertEquals(3, attached.bytes.size)
    }

    @Test
    fun `replying does not attach the original files`() = runTest {
        val viewModel = buildViewModel(ComposeMode.REPLY, FakeAttachmentRepository())

        assertTrue(viewModel.state.value.attachments.isEmpty())
    }

    @Test
    fun `a file that cannot be fetched is reported`() = runTest {
        val attachments = FakeAttachmentRepository().apply { bytesResult = Result.failure(IllegalStateException("offline")) }

        val viewModel = buildViewModel(ComposeMode.FORWARD, attachments)

        assertEquals(
            UiMessage.Resource(Res.string.compose_error_attach_missing, listOf("a.pdf")),
            viewModel.state.value.errorMessage,
        )
    }

    @Test
    fun `resuming a forward whose attachments were all removed keeps them removed`() = runTest {
        val drafts = FakeDraftRepository()
        val first = buildViewModel(ComposeMode.FORWARD, FakeAttachmentRepository(), drafts = drafts)
        assertEquals(listOf("a.pdf"), first.state.value.attachments.map { it.filename })

        first.removeAttachment(0)
        first.saveDraftNow()
        advanceUntilIdle()
        val draftId = assertNotNull(first.state.value.draftId)

        val resumed = buildViewModel(ComposeMode.FORWARD, FakeAttachmentRepository(), drafts = drafts, draftId = draftId)
        advanceUntilIdle()

        assertTrue(
            resumed.state.value.attachments.isEmpty(),
            "attachments the user removed must not be re-fetched from the original",
        )
    }

    @Test
    fun `sending waits for the original files`() = runTest {
        val emails = FakeEmailRepository()
        val attachments = FakeAttachmentRepository().apply { gate = CompletableDeferred() }
        val viewModel = buildViewModel(ComposeMode.FORWARD, attachments, emails)
        viewModel.onToChanged("bob@example.dev")

        viewModel.send()

        assertEquals(false, viewModel.state.value.sent)
        assertTrue(viewModel.state.value.errorMessage != null)

        attachments.gate!!.complete(Unit)
        viewModel.send()

        assertEquals(true, viewModel.state.value.sent)
    }
}
