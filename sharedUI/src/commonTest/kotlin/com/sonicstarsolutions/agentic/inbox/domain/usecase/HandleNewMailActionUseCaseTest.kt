package com.sonicstarsolutions.agentic.inbox.domain.usecase

import com.sonicstarsolutions.agentic.inbox.data.repository.NewMailStateRepositoryImpl
import com.sonicstarsolutions.agentic.inbox.domain.model.BulkAction
import com.sonicstarsolutions.agentic.inbox.domain.model.Credentials
import com.sonicstarsolutions.agentic.inbox.domain.model.MailTarget
import com.sonicstarsolutions.agentic.inbox.domain.model.NewMailAction
import com.sonicstarsolutions.agentic.inbox.domain.model.NotificationSettings
import com.sonicstarsolutions.agentic.inbox.domain.model.SystemFolders
import com.sonicstarsolutions.agentic.inbox.testutil.FakeAppBadge
import com.sonicstarsolutions.agentic.inbox.testutil.FakeCredentialsRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeEmailRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeFolderRepository
import com.sonicstarsolutions.agentic.inbox.testutil.FakeNewMailNotifier
import com.sonicstarsolutions.agentic.inbox.testutil.FakeNotificationSettingsRepository
import com.sonicstarsolutions.agentic.inbox.testutil.InMemoryNewMailStateStorage
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HandleNewMailActionUseCaseTest {

    private val credentials = FakeCredentialsRepository(
        stored = Credentials(baseUrl = "https://mail.example.dev", clientId = "id", clientSecret = "secret"),
    )
    private val emails = FakeEmailRepository()
    private var inboxUnread = 1
    private val folders = FakeFolderRepository().apply {
        handler = {
            Result.success(
                SystemFolders.defaults.map { folder ->
                    if (folder.id == SystemFolders.INBOX) {
                        folder.copy(unreadCount = inboxUnread, unreadCountKnown = true)
                    } else {
                        folder
                    }
                },
            )
        }
    }
    private val state = NewMailStateRepositoryImpl(InMemoryNewMailStateStorage())
    private val notifier = FakeNewMailNotifier()
    private val badge = FakeAppBadge()
    private val settings = FakeNotificationSettingsRepository(NotificationSettings(enabled = true))
    private val handle = HandleNewMailActionUseCase(
        loadCredentials = LoadCredentialsUseCase(credentials),
        observeCredentials = ObserveCredentialsUseCase(credentials),
        bulkUpdateEmails = BulkUpdateEmailsUseCase(emails),
        moveEmail = MoveEmailUseCase(emails),
        emails = emails,
        folders = folders,
        state = state,
        notifier = notifier,
        refreshBadge = RefreshAppBadgeUseCase(settings, state, badge),
    )

    private val message = MailTarget(mailboxId = "a", mailboxName = "Work", emailId = "e1", threadId = "t1")

    @Test
    fun `mark as read updates the server, local cache, notification and badge`() = runTest {
        state.setUnreadCount("a", 2)

        val result = handle(NewMailAction.MARK_READ, message)

        assertTrue(result.isSuccess)
        assertEquals(setOf("e1"), emails.bulkCalls.single().ids)
        assertEquals(BulkAction.READ, emails.bulkCalls.single().action)
        val local = emails.localActionCalls.single()
        assertEquals("a", local.mailboxId)
        assertEquals("e1", local.emailId)
        assertEquals(NewMailAction.MARK_READ, local.action)
        assertEquals(listOf("a" to "e1"), notifier.dismissed)
        assertEquals(1, badge.count)
        assertEquals("https://mail.example.dev", credentials.state.value.baseUrl)
    }

    @Test
    fun `mark as read on a conversation acts on its thread`() = runTest {
        handle(NewMailAction.MARK_READ, message.copy(isConversation = true, unreadCount = 3))

        val call = emails.bulkCalls.single()
        assertEquals(mapOf("e1" to "t1"), call.conversations)
        assertEquals(SystemFolders.INBOX, call.folder)
        val local = emails.localActionCalls.single()
        assertEquals("t1", local.threadId)
        assertEquals(true, local.isConversation)
    }

    @Test
    fun `a conversation action sets the badge to the refreshed inbox total`() = runTest {
        state.setUnreadCount("a", 5)
        inboxUnread = 2 // the conversation had three unread messages

        val result = handle(NewMailAction.MARK_READ, message.copy(isConversation = true))

        assertTrue(result.isSuccess)
        assertEquals(2, state.unreadCounts()["a"])
        assertEquals(2, badge.count)
    }

    @Test
    fun `conversation fallback subtracts the thread's unread count when folders cannot be read`() = runTest {
        state.setUnreadCount("a", 5)
        folders.handler = { Result.failure(RuntimeException("offline")) }

        val result = handle(
            NewMailAction.MARK_READ,
            message.copy(isConversation = true, unreadCount = 3),
        )

        assertTrue(result.isSuccess)
        assertEquals(2, state.unreadCounts()["a"])
        assertEquals(2, badge.count)
    }

    @Test
    fun `single-message fallback subtracts one when folders cannot be read`() = runTest {
        state.setUnreadCount("a", 3)
        folders.handler = { Result.failure(RuntimeException("offline")) }

        val result = handle(NewMailAction.MARK_READ, message)

        assertTrue(result.isSuccess)
        assertEquals(2, state.unreadCounts()["a"])
        assertEquals(2, badge.count)
    }

    @Test
    fun `archive moves a single message to the archive folder`() = runTest {
        val result = handle(NewMailAction.ARCHIVE, message)

        assertTrue(result.isSuccess)
        assertEquals("e1", emails.moveCalls.single().emailId)
        assertEquals(SystemFolders.ARCHIVE, emails.moveCalls.single().folderId)
        assertEquals(listOf("a" to "e1"), notifier.dismissed)
    }

    @Test
    fun `archive on a conversation moves the whole thread out of the inbox`() = runTest {
        val result = handle(NewMailAction.ARCHIVE, message.copy(isConversation = true))

        assertTrue(result.isSuccess)
        val call = emails.bulkCalls.single()
        assertEquals(BulkAction.MOVE, call.action)
        assertEquals(SystemFolders.ARCHIVE, call.folderId)
        assertEquals(mapOf("e1" to "t1"), call.conversations)
        assertEquals(SystemFolders.INBOX, call.folder)
    }

    @Test
    fun `a server failure leaves the notification and badge alone`() = runTest {
        emails.moveResult = Result.failure(RuntimeException("offline"))
        state.setUnreadCount("a", 1)

        val result = handle(NewMailAction.ARCHIVE, message)

        assertTrue(result.isFailure)
        assertTrue(notifier.dismissed.isEmpty())
        assertTrue(emails.localActionCalls.isEmpty())
        assertTrue(badge.calls.isEmpty())
    }

    @Test
    fun `does nothing when signed out`() = runTest {
        credentials.stored = Credentials()

        val result = handle(NewMailAction.MARK_READ, message)

        assertTrue(result.isFailure)
        assertTrue(emails.bulkCalls.isEmpty())
    }
}
