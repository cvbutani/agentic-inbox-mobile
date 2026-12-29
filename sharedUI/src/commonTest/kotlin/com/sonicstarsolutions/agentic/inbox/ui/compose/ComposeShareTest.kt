package com.sonicstarsolutions.agentic.inbox.ui.compose

import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.compose_error_file_too_large
import agentic_inbox.sharedui.generated.resources.compose_error_nothing_to_share
import agentic_inbox.sharedui.generated.resources.compose_error_total_too_large
import com.sonicstarsolutions.agentic.inbox.domain.model.Mailbox
import com.sonicstarsolutions.agentic.inbox.domain.model.SharePayload
import com.sonicstarsolutions.agentic.inbox.domain.model.SharedFile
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
import com.sonicstarsolutions.agentic.inbox.ui.UiMessage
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ComposeShareTest {

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.buildViewModel(
        sharedContent: SharePayload?,
        mailbox: Mailbox = Mailbox(id = "mb1", email = "me@example.dev", name = "Me"),
        mailboxRepository: FakeMailboxRepository = FakeMailboxRepository().apply {
            getMailboxResult = { Result.success(mailbox) }
        },
        domain: String? = null,
        takeSharedContent: (suspend () -> SharePayload?)? = null,
    ): ComposeViewModel = ComposeViewModel(
        getMailbox = GetMailboxUseCase(mailboxRepository),
        getThread = GetThreadUseCase(FakeThreadRepository()),
        sendEmailUseCase = SendEmailUseCase(FakeEmailRepository()),
        replyEmailUseCase = ReplyEmailUseCase(FakeEmailRepository()),
        forwardEmailUseCase = ForwardEmailUseCase(FakeEmailRepository()),
        scheduleEmailUseCase = ScheduleEmailUseCase(FakeScheduleRepository()),
        searchContacts = SearchContactsUseCase(FakeContactRepository()),
        deleteEmailUseCase = DeleteEmailUseCase(FakeEmailRepository()),
        saveDraftUseCase = SaveDraftUseCase(FakeDraftRepository()),
        getDraftUseCase = GetDraftUseCase(FakeDraftRepository()),
        deleteDraftUseCase = DeleteDraftUseCase(FakeDraftRepository()),
        getMailboxes = GetMailboxesUseCase(mailboxRepository),
        lastSenderStore = FakeLastSenderStore(),
        readAttachment = ReadAttachmentUseCase(FakeAttachmentRepository()),
        externalScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        mailboxId = if (domain == null) mailbox.id else "",
        mode = ComposeMode.NEW,
        emailId = null,
        threadId = null,
        domain = domain,
        sharedContent = sharedContent,
        takeSharedContent = takeSharedContent,
    )

    @Test
    fun `a restored composer loads its one-shot shared payload once`() = runTest {
        var loads = 0
        val viewModel = buildViewModel(
            sharedContent = null,
            takeSharedContent = {
                loads += 1
                SharePayload(text = "restored share", subject = "Restored")
            },
        )
        advanceUntilIdle()

        assertEquals(1, loads)
        assertEquals("Restored", viewModel.state.value.subject)
        assertEquals("restored share", viewModel.state.value.body)
    }

    @Test
    fun `shared text, subject and multiple files prefill a new message`() = runTest {
        val viewModel = buildViewModel(
            SharePayload(
                text = "See the attached report",
                subject = "Quarterly report",
                files = listOf(
                    SharedFile("report.pdf", "application/pdf", byteArrayOf(1, 2, 3)),
                    SharedFile("notes.txt", "text/plain", byteArrayOf(4, 5)),
                ),
            ),
        )

        val state = viewModel.state.value
        assertFalse(state.loading)
        assertEquals("Quarterly report", state.subject)
        assertEquals("See the attached report", state.body)
        assertEquals(listOf("report.pdf", "notes.txt"), state.attachments.map { it.filename })
        assertEquals(listOf("application/pdf", "text/plain"), state.attachments.map { it.mimeType })
        assertTrue(state.attachments[0].bytes.contentEquals(byteArrayOf(1, 2, 3)))
        assertTrue(state.attachments[1].bytes.contentEquals(byteArrayOf(4, 5)))
        assertNull(state.errorMessage)
    }

    @Test
    fun `shared text sits above the mailbox signature`() = runTest {
        val viewModel = buildViewModel(
            sharedContent = SharePayload(text = "Hello"),
            mailbox = Mailbox(
                id = "mb1",
                email = "me@example.dev",
                name = "Me",
                signatureEnabled = true,
                signatureText = "Cheers",
            ),
        )

        assertEquals("Hello\n\n-- \nCheers", viewModel.state.value.body)
    }

    @Test
    fun `files without text attach and leave the subject and body alone`() = runTest {
        val viewModel = buildViewModel(
            SharePayload(files = listOf(SharedFile("photo.jpg", "image/jpeg", byteArrayOf(9)))),
        )

        val state = viewModel.state.value
        assertEquals("", state.subject)
        assertEquals("", state.body)
        assertEquals(listOf("photo.jpg"), state.attachments.map { it.filename })
        assertNull(state.errorMessage)
    }

    @Test
    fun `shared text alone fills the body with no attachments`() = runTest {
        val viewModel = buildViewModel(SharePayload(text = "Just text"))

        assertEquals("Just text", viewModel.state.value.body)
        assertTrue(viewModel.state.value.attachments.isEmpty())
        assertNull(viewModel.state.value.errorMessage)
    }

    @Test
    fun `an oversize shared file is rejected with an error while valid files stay attached`() = runTest {
        val viewModel = buildViewModel(
            SharePayload(
                files = listOf(
                    SharedFile("huge.zip", "application/zip", ByteArray(ComposeViewModel.MAX_ATTACHMENT_BYTES + 1)),
                    SharedFile("ok.txt", "text/plain", byteArrayOf(1)),
                ),
            ),
        )

        val state = viewModel.state.value
        assertEquals(listOf("ok.txt"), state.attachments.map { it.filename })
        assertEquals(
            UiMessage.Resource(Res.string.compose_error_file_too_large, listOf("huge.zip")),
            assertNotNull(state.errorMessage),
        )
    }

    @Test
    fun `shared files beyond the 25 MB total cap are rejected with an error`() = runTest {
        val chunk = 10 * 1024 * 1024
        val viewModel = buildViewModel(
            SharePayload(
                files = listOf(
                    SharedFile("one.bin", "application/octet-stream", ByteArray(chunk)),
                    SharedFile("two.bin", "application/octet-stream", ByteArray(chunk)),
                    SharedFile("three.bin", "application/octet-stream", ByteArray(chunk)),
                ),
            ),
        )

        val state = viewModel.state.value
        assertEquals(listOf("one.bin", "two.bin"), state.attachments.map { it.filename })
        assertEquals(UiMessage.Resource(Res.string.compose_error_total_too_large), state.errorMessage)
    }

    @Test
    fun `read errors from the platform are shown next to the content that did arrive`() = runTest {
        val viewModel = buildViewModel(
            SharePayload(
                files = listOf(SharedFile("ok.txt", "text/plain", byteArrayOf(1))),
                errors = listOf("Couldn't attach \"locked.pdf\""),
            ),
        )

        val state = viewModel.state.value
        assertEquals(listOf("ok.txt"), state.attachments.map { it.filename })
        assertEquals(UiMessage.Text("Couldn't attach \"locked.pdf\""), state.errorMessage)
    }

    @Test
    fun `switching sender mailboxes keeps shared text`() = runTest {
        val alice = Mailbox(id = "alice@example.com", email = "alice@example.com", name = "Alice", signatureEnabled = true, signatureText = "Alice")
        val bob = Mailbox(id = "bob@example.com", email = "bob@example.com", name = "Bob", signatureEnabled = true, signatureText = "Bob")
        val mailboxes = FakeMailboxRepository(result = Result.success(listOf(alice, bob))).apply {
            getMailboxResult = { id -> Result.success(listOf(alice, bob).first { it.id == id }) }
        }
        val viewModel = buildViewModel(
            sharedContent = SharePayload(text = "Shared words"),
            mailboxRepository = mailboxes,
            domain = "example.com",
        )
        advanceUntilIdle()
        assertTrue(viewModel.state.value.body.contains("Shared words"))

        viewModel.onSenderMailboxSelected("bob@example.com")
        advanceUntilIdle()

        assertEquals("bob@example.com", viewModel.state.value.selectedMailboxId)
        assertTrue(
            viewModel.state.value.body.contains("Shared words"),
            "shared text must survive switching the sender mailbox",
        )
    }

    @Test
    fun `an empty share opens with an error rather than crashing`() = runTest {
        val viewModel = buildViewModel(SharePayload())

        val state = viewModel.state.value
        assertTrue(state.attachments.isEmpty())
        assertFalse(state.loading)
        assertEquals(UiMessage.Resource(Res.string.compose_error_nothing_to_share), state.errorMessage)
    }
}
