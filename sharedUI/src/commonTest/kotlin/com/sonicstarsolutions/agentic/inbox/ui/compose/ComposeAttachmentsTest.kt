package com.sonicstarsolutions.agentic.inbox.ui.compose

import agentic_inbox.sharedui.generated.resources.Res
import agentic_inbox.sharedui.generated.resources.compose_error_each_attachment_too_large
import agentic_inbox.sharedui.generated.resources.compose_error_scheduled_total_too_large
import agentic_inbox.sharedui.generated.resources.compose_error_total_too_large
import com.sonicstarsolutions.agentic.inbox.domain.model.ComposeAttachment
import com.sonicstarsolutions.agentic.inbox.domain.model.Draft
import com.sonicstarsolutions.agentic.inbox.domain.model.Mailbox
import com.sonicstarsolutions.agentic.inbox.domain.usecase.DeleteDraftUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.DeleteEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ForwardEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetDraftUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetMailboxUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.GetThreadUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ReplyEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.SaveDraftUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.ScheduleEmailUseCase
import com.sonicstarsolutions.agentic.inbox.domain.usecase.SearchContactsUseCase
import com.sonicstarsolutions.agentic.inbox.testutil.FakeContactRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeScheduleRepository
import com.sonicstarsolutions.agentic.inbox.domain.usecase.SendEmailUseCase
import com.sonicstarsolutions.agentic.inbox.testutil.FakeDraftRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeEmailRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeMailboxRepository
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ComposeAttachmentsTest {

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.buildViewModel(
        emailRepository: FakeEmailRepository = FakeEmailRepository(),
        scheduleRepository: FakeScheduleRepository = FakeScheduleRepository(),
        contactRepository: FakeContactRepository = FakeContactRepository(),
        draftRepository: FakeDraftRepository = FakeDraftRepository(),
        draftId: String? = null,
    ): ComposeViewModel = ComposeViewModel(
        getMailbox = GetMailboxUseCase(
            FakeMailboxRepository().apply {
                getMailboxResult = { Result.success(Mailbox(id = "mb1", email = "me@example.dev", name = "Me")) }
            },
        ),
        getThread = GetThreadUseCase(FakeThreadRepository()),
        sendEmailUseCase = SendEmailUseCase(emailRepository),
        replyEmailUseCase = ReplyEmailUseCase(emailRepository),
        forwardEmailUseCase = ForwardEmailUseCase(emailRepository),
        scheduleEmailUseCase = ScheduleEmailUseCase(scheduleRepository),
        searchContacts = SearchContactsUseCase(contactRepository),
        deleteEmailUseCase = DeleteEmailUseCase(emailRepository),
        saveDraftUseCase = SaveDraftUseCase(draftRepository),
        getDraftUseCase = GetDraftUseCase(draftRepository),
        deleteDraftUseCase = DeleteDraftUseCase(draftRepository),
        getMailboxes = com.sonicstarsolutions.agentic.inbox.domain.usecase.GetMailboxesUseCase(com.sonicstarsolutions.agentic.inbox.testutil.FakeMailboxRepository()),
        lastSenderStore = com.sonicstarsolutions.agentic.inbox.testutil.FakeLastSenderStore(),
        readAttachment = com.sonicstarsolutions.agentic.inbox.domain.usecase.ReadAttachmentUseCase(com.sonicstarsolutions.agentic.inbox.testutil.FakeAttachmentRepository()),
        externalScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        mailboxId = "mb1",
        mode = ComposeMode.NEW,
        emailId = null,
        threadId = null,
        draftId = draftId,
    )

    @Test
    fun `an added attachment appears in state`() = runTest {
        val viewModel = buildViewModel()

        viewModel.addAttachment("photo.jpg", "image/jpeg", ByteArray(1024))

        val attachment = viewModel.state.value.attachments.single()
        assertEquals("photo.jpg", attachment.filename)
        assertEquals("image/jpeg", attachment.mimeType)
        assertEquals(1024, attachment.bytes.size)
    }

    @Test
    fun `a file over the per-attachment cap is rejected with an error`() = runTest {
        val viewModel = buildViewModel()

        viewModel.addAttachment("huge.zip", "application/zip", ByteArray(ComposeViewModel.MAX_ATTACHMENT_BYTES + 1))

        assertTrue(viewModel.state.value.attachments.isEmpty())
        assertNotNull(viewModel.state.value.errorMessage)
    }

    @Test
    fun `attachments beyond the total cap are rejected with an error`() = runTest {
        val viewModel = buildViewModel()
        val chunk = 10 * 1024 * 1024 // 10 MB: two fit under the 25 MB total, a third does not

        viewModel.addAttachment("one.bin", "application/octet-stream", ByteArray(chunk))
        viewModel.addAttachment("two.bin", "application/octet-stream", ByteArray(chunk))
        assertEquals(2, viewModel.state.value.attachments.size)

        viewModel.addAttachment("three.bin", "application/octet-stream", ByteArray(chunk))

        assertEquals(2, viewModel.state.value.attachments.size, "the third chunk crosses the 25 MB total")
        assertEquals(UiMessage.Resource(Res.string.compose_error_total_too_large), viewModel.state.value.errorMessage)
    }

    @Test
    fun `a removed attachment leaves the rest in order`() = runTest {
        val viewModel = buildViewModel()
        viewModel.addAttachment("a.txt", "text/plain", ByteArray(1))
        viewModel.addAttachment("b.txt", "text/plain", ByteArray(1))
        viewModel.addAttachment("c.txt", "text/plain", ByteArray(1))

        viewModel.removeAttachment(1)

        assertEquals(listOf("a.txt", "c.txt"), viewModel.state.value.attachments.map { it.filename })
    }

    @Test
    fun `send carries the pending attachments in the request`() = runTest {
        val emailRepository = FakeEmailRepository()
        val viewModel = buildViewModel(emailRepository)
        viewModel.onToChanged("bob@example.dev")
        viewModel.addAttachment("photo.jpg", "image/jpeg", byteArrayOf(1, 2, 3))

        viewModel.send()

        val request = emailRepository.sendCalls.single().request
        val attachment = request.attachments.single()
        assertEquals("photo.jpg", attachment.filename)
        assertEquals("image/jpeg", attachment.mimeType)
        assertTrue(attachment.bytes.contentEquals(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun `adding an attachment alone saves the draft with its bytes and resume restores them`() = runTest {
        val drafts = FakeDraftRepository()
        val viewModel = buildViewModel(draftRepository = drafts)

        viewModel.addAttachment("photo.jpg", "image/jpeg", byteArrayOf(1, 2, 3))

        val draftId = viewModel.state.value.draftId
        assertNotNull(draftId, "an attachment is draft content and claims a draft id")
        viewModel.saveDraftNow()
        advanceUntilIdle()
        val saved = drafts.get(draftId)
        assertNotNull(saved)
        val attachment = saved.attachments.single()
        assertEquals("photo.jpg", attachment.filename)
        assertTrue(attachment.bytes.contentEquals(byteArrayOf(1, 2, 3)))

        val resumed = buildViewModel(draftRepository = drafts, draftId = draftId)
        advanceUntilIdle()

        assertEquals(listOf("photo.jpg"), resumed.state.value.attachments.map { it.filename })
        assertTrue(resumed.state.value.attachments.single().bytes.contentEquals(byteArrayOf(1, 2, 3)))
        assertTrue(resumed.state.value.attachments.single().mimeType == "image/jpeg")
    }

    @Test
    fun `removing the last attachment autosaves the draft without files`() = runTest {
        val drafts = FakeDraftRepository()
        val viewModel = buildViewModel(draftRepository = drafts)
        viewModel.addAttachment("photo.jpg", "image/jpeg", byteArrayOf(1, 2, 3))
        val draftId = viewModel.state.value.draftId!!

        viewModel.removeAttachment(0)
        viewModel.saveDraftNow()
        advanceUntilIdle()

        assertTrue(drafts.get(draftId)?.attachments.orEmpty().isEmpty())
    }

    @Test
    fun `adding to a draft with a legacy oversized attachment reports the per-file message`() = runTest {
        val drafts = FakeDraftRepository(
            initial = listOf(
                Draft(
                    id = "d1",
                    mailboxId = "mb1",
                    to = "bob@example.dev",
                    mode = ComposeMode.NEW.name,
                    updatedAt = 1L,
                    attachments = listOf(
                        ComposeAttachment(
                            "huge.bin",
                            "application/octet-stream",
                            ByteArray(ComposeViewModel.MAX_ATTACHMENT_BYTES + 1),
                        ),
                    ),
                    attachmentsPersisted = true,
                ),
            ),
        )
        val viewModel = buildViewModel(draftRepository = drafts, draftId = "d1")
        advanceUntilIdle()

        viewModel.addAttachment("small.txt", "text/plain", byteArrayOf(1))

        assertEquals(UiMessage.Resource(Res.string.compose_error_each_attachment_too_large), viewModel.state.value.errorMessage)
        assertEquals(1, viewModel.state.value.attachments.size)
    }

    @Test
    fun `the scheduled attachment total guard is overflow-safe across many files`() {
        val fifteenMb = 15L * 1024 * 1024
        assertEquals(
            AttachmentLimitError.SCHEDULED_TOTAL_TOO_LARGE,
            scheduledAttachmentError(List(200) { fifteenMb }),
        )
        assertNull(scheduledAttachmentError(listOf(1024L, 2048L)))
    }

    @Test
    fun `scheduling refuses a saved draft whose attachments exceed the total cap`() = runTest {
        val chunk = ByteArray(13 * 1024 * 1024)
        val oversized = listOf(
            ComposeAttachment("one.bin", "application/octet-stream", chunk),
            ComposeAttachment("two.bin", "application/octet-stream", chunk),
        )
        val drafts = FakeDraftRepository(
            initial = listOf(
                Draft(
                    id = "d1",
                    mailboxId = "mb1",
                    to = "bob@example.dev",
                    body = "Body",
                    mode = ComposeMode.NEW.name,
                    updatedAt = 1L,
                    attachments = oversized,
                    attachmentsPersisted = true,
                ),
            ),
        )
        val schedule = FakeScheduleRepository()
        val viewModel = buildViewModel(draftRepository = drafts, scheduleRepository = schedule, draftId = "d1")
        advanceUntilIdle()

        viewModel.scheduleSend(
            kotlin.time.Instant.parse("2026-11-19T08:00:00Z"),
            kotlin.time.Instant.parse("2026-11-18T09:00:00Z"),
        )

        assertTrue(schedule.scheduleCalls.isEmpty())
        assertEquals(UiMessage.Resource(Res.string.compose_error_scheduled_total_too_large), viewModel.state.value.errorMessage)
    }
}
